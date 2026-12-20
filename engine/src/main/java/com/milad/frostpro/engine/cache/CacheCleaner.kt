package com.milad.frostpro.engine.cache

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import com.milad.frostpro.data.HistoryEntry
import com.milad.frostpro.engine.StopEngine
import com.milad.frostpro.engine.Progress
import com.milad.frostpro.engine.RunControl
import com.milad.frostpro.engine.ScreenState
import com.milad.frostpro.engine.Source
import com.milad.frostpro.engine.TargetFilter
import com.milad.frostpro.engine.a11y.FrostAccessibilityService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Clear cache: scans every app's cache size and clears the chosen apps' caches through the accessibility service
 * (App info → Storage → Clear cache; never Clear data / Clear storage). FrostPro's own cache is always cleared directly. Runs under the freeze engine's lock, so a cache
 * clean never overlaps a freeze / Boost; uses the same progress, cancel and History plumbing.
 */
class CacheCleaner internal constructor(private val context: Context, private val engine: StopEngine) {
    private val settings get() = engine.data.settings

    private val _scan = MutableStateFlow<CacheScan?>(null)
    /** The last scan (null = not scanned yet in this process). */
    val scan: StateFlow<CacheScan?> = _scan.asStateFlow()
    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()
    /** 0..1 while scanning. */
    private val _scanProgress = MutableStateFlow(0f)
    val scanProgress: StateFlow<Float> = _scanProgress.asStateFlow()
    private val _lastReport = MutableStateFlow<CacheReport?>(null)
    val lastReport: StateFlow<CacheReport?> = _lastReport.asStateFlow()
    private val scanMutex = Mutex()

    fun policy() = CacheSelection.Policy(
        self = context.packageName,
        exclusions = settings.cacheExclusions.value,
        includeSystem = settings.cacheIncludeSystem.value,
        minBytes = settings.cacheMinMb.value.coerceAtLeast(0) * 1_000_000L,
        list = settings.cacheList.value,
    )

    /** Scans all apps that can run (no overlays / libraries), off the main thread. */
    suspend fun rescan(): CacheScan = scanMutex.withLock {
        withContext(Dispatchers.IO) {
            _scanning.value = true
            _scanProgress.value = 0f
            try {
                val pm = context.packageManager
                val launchable = runCatching {
                    pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                        .map { it.activityInfo.packageName }.toHashSet()
                }.getOrDefault(hashSetOf())
                @Suppress("DEPRECATION")
                val apps = runCatching { pm.getInstalledApplications(0) }.getOrDefault(emptyList())
                    .filter { it.packageName != context.packageName }
                    .filter { TargetFilter.eligible(TargetFilter.fromInfo(it, it.packageName in launchable), context.packageName) }
                val s = CacheStats.scan(context, apps, { ai -> engine.inspector.label(ai.packageName) }) { done, total ->
                    _scanProgress.value = if (total > 0) done.toFloat() / total else 1f
                }
                migrateCacheList(s)
                _scan.value = s
                s
            } finally {
                _scanning.value = false
            }
        }
    }

    /**
     * FrostPro 2 keeps one cache choice per app: ticked (cleaned) or not (in [com.milad.frostpro.data.FrostSettings.cacheExclusions]).
     * 1.2–1.3's "Cache list" (only these apps) becomes "every other scanned app is unticked", once.
     */
    private fun migrateCacheList(scan: CacheScan) {
        val list = settings.cacheList.value
        if (list.isEmpty()) return
        settings.cacheExclusions.value = settings.cacheExclusions.value + scan.items.map { it.pkg }.filter { it !in list }
        settings.cacheList.value = emptySet()
    }

    /** The user looked at the test run and said it was right: later Accessibility cleans run in full. */
    fun approveTrial() { settings.cacheA11yTrialOk.value = true; _lastReport.value = _lastReport.value?.copy(trialRemaining = emptyList(), trial = false) }

    /** The user stopped after the test run: forget the waiting apps (the next clean tests one app again). */
    fun dismissTrial() { _lastReport.value = _lastReport.value?.copy(trialRemaining = emptyList(), trial = false) }

    /** For screenshot tests / previews: show a prepared scan. */
    fun publish(scan: CacheScan?) { _scan.value = scan }

    /** The best way to clear other apps' caches right now. */
    suspend fun backend(): CacheBackend = withContext(Dispatchers.IO) {
        when {
            FrostAccessibilityService.instance != null || FrostAccessibilityService.isEnabled(context) -> CacheBackend.ACCESSIBILITY
            else -> CacheBackend.NONE
        }
    }

    /**
     * Clears [pkgs] (null = the automatic selection: [CacheSelection.autoTargets] of a fresh scan).
     * Never throws; cancellable between apps (RunControl / cover / notification).
     */
    suspend fun clean(pkgs: Collection<String>?, source: Source): CacheReport =
        engine.exclusive(Progress.Verb.CLEAN_CACHE) { withContext(Dispatchers.Default) { doClean(pkgs, source) } }

    private suspend fun doClean(requested: Collection<String>?, source: Source): CacheReport {
        val t0 = System.currentTimeMillis()
        val scan = if (requested == null || _scan.value == null) rescan() else _scan.value!!
        val sizes = scan.items.associate { it.pkg to it.cacheBytes }
        val wanted = requested ?: CacheSelection.autoTargets(scan.items, policy())
        val selfFreed = clearOwnCache()
        val installed = wanted.filter { it != context.packageName && engine.inspector.state(it).installed }
        val gone = wanted.filter { it != context.packageName && it !in installed }
        val allOrder = CacheSelection.runOrder(installed, sizes)
        val backend = backend()
        // Safety (1.2.0): the first Accessibility clean on this phone is a test run on ONE app. The others wait until
        // the user has looked at the result (and at that app's data) and said it looked right.
        val trial = backend == CacheBackend.ACCESSIBILITY && !settings.cacheA11yTrialOk.value && allOrder.isNotEmpty()
        // the test app: the biggest cache that Accessibility may actually work on
        val trialPkg = if (trial) CacheSelection.trialPick(allOrder, trialFacts(allOrder, sizes), a11yNever()) else null
        val order = if (trialPkg != null) listOf(trialPkg) else allOrder
        val trialRemaining = if (trialPkg != null) allOrder - trialPkg else emptyList()
        val results = ArrayList<CacheResult>()
        gone.forEach { results += CacheResult.Skipped(it, CacheText.NOT_INSTALLED) }
        val total = order.size
        fun progress(i: Int, pkg: String?) {
            engine.setProgress(Progress(total, i, pkg, pkg?.let { engine.inspector.label(it) }, backend.backendId, Progress.Verb.CLEAN_CACHE))
        }
        if (order.isNotEmpty()) when (backend) {
            CacheBackend.ACCESSIBILITY -> results += accessibility(order, ::progress)
            CacheBackend.NONE -> order.forEach { results += CacheResult.Skipped(it, CacheText.NEEDS_BACKEND) }
        }
        engine.setProgress(null)
        trialRemaining.forEach { results += CacheResult.Skipped(it, CacheText.TRIAL_WAIT) }
        val report = CacheReport(results, backend, System.currentTimeMillis() - t0, selfFreed, trialRemaining, trial)
        val seq = ++runSeq
        record(report, source)
        // 2.0.3: the list shows what Android reports now for every app that was worked on (2.0.2 subtracted the freed
        // bytes, so apps whose check failed kept their old size — the "5.8 GB still there" screenshot), and again later.
        val worked = report.results.filter { it !is CacheResult.Skipped }.map { it.pkg }.toSet()
        requery(worked)
        trackUnfreed(report, worked)
        _lastReport.value = report
        engine.notifyChanged()
        lateCheck(report, sizes, seq)
        return report
    }

    private val bg = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)
    private var lateJob: kotlinx.coroutines.Job? = null

    /** Re-reads the cache size of [pkgs] and puts it into the scan (no full rescan). */
    private fun requery(pkgs: Collection<String>) {
        if (pkgs.isEmpty()) return
        val now = pkgs.associateWith { CacheStats.cacheOf(context, it) }
        _scan.value = _scan.value?.let { sc -> sc.copy(items = sc.items.map { item -> now[item.pkg]?.let { item.copy(cacheBytes = it) } ?: item }) }
    }

    /**
     * 2.0.3: Android's StorageStats can report the old size for a while after a clear (SD Maid SE #2865: > 10 s on
     * Pixels). 20 s and 60 s after the run the apps that did not show a drop are read again: a drop now turns the result
     * into "cleared (Android updated the size later)" (and a History row), the list is refreshed either way.
     */
    private fun lateCheck(report: CacheReport, before: Map<String, Long>, seq: Int) {
        val open = report.results.filter { (it is CacheResult.Failed && (it.error == CacheText.NOT_FREED || it.error == CacheText.NOT_VERIFIED)) ||
            (it is CacheResult.Cleaned && it.note == CacheText.REBUILT) }.map { it.pkg }
        lateJob?.cancel()
        if (open.isEmpty()) return
        lateJob = bg.launch {
            for (wait in listOf(20_000L, 40_000L)) {
                delay(wait)
                val cur = _lastReport.value ?: return@launch
                if (seq != runSeq) return@launch // a newer run replaced it
                requery(open)
                val upgraded = HashMap<String, Long>()
                for (p in open) {
                    val b = before[p] ?: continue
                    val r = cur.results.firstOrNull { it.pkg == p } ?: continue
                    if (r is CacheResult.Cleaned && r.note != CacheText.REBUILT) continue
                    val a = CacheStats.cacheOf(context, p) ?: continue
                    val v = CacheVerify.verdict(b, a, final = false)
                    if (v is CacheVerify.Verdict.Ok && v.note == null) upgraded[p] = v.freed
                }
                if (upgraded.isEmpty()) continue
                val next = cur.copy(results = cur.results.map { r -> upgraded[r.pkg]?.let { CacheResult.Cleaned(r.pkg, it, CacheText.LATE) } ?: r })
                _lastReport.value = next
                settings.cacheUnfreed.value = settings.cacheUnfreed.value - upgraded.keys
                val t = System.currentTimeMillis()
                engine.data.history.add(upgraded.map { (p, f) ->
                    HistoryEntry(t, KIND, p, engine.inspector.label(p), cur.backend.key, METHOD, true, CacheText.freed(f) + " · " + CacheText.LATE)
                })
                settings.cacheLastFreed.value = next.freedBytes
                settings.cacheTotalFreed.value = settings.cacheTotalFreed.value + upgraded.values.sum()
                engine.notifyChanged()
            }
        }
    }

    @Volatile private var runSeq = 0

    /**
     * 2.0.3: apps whose Clear cache was confirmed but Android kept reporting the same size. With "untick apps Android
     * can't clear" on, an app that ends like this in two runs in a row is unticked (it stays listed, the user can tick it
     * again). Without the setting nothing is unticked automatically; the Cache tab offers it.
     */
    private fun trackUnfreed(report: CacheReport, worked: Set<String>) {
        val now = report.failed.filter { it.error == CacheText.NOT_FREED }.map { it.pkg }.toSet()
        val before = settings.cacheUnfreed.value
        if (settings.cacheAutoUntick.value) {
            val twice = now.filter { it in before }
            if (twice.isNotEmpty()) settings.cacheExclusions.value = settings.cacheExclusions.value + twice
        }
        settings.cacheUnfreed.value = (before - worked) + now
    }

    /** 2.0.3: the user tapped "Untick them" for apps whose cache Android could not clear. */
    fun untick(pkgs: Collection<String>) { settings.cacheExclusions.value = settings.cacheExclusions.value + pkgs }

    /** Never driven through App info by Accessibility: the apps that host App info / the screen itself. */
    private fun trialFacts(pkgs: List<String>, sizes: Map<String, Long>): Map<String, CacheSelection.TrialFacts> {
        val pm = context.packageManager
        return pkgs.mapNotNull { p ->
            runCatching {
                val ai = pm.getApplicationInfo(p, 0)
                CacheSelection.TrialFacts(p, sizes[p] ?: 0L, ai.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM != 0,
                    pm.getLaunchIntentForPackage(p) != null, !ai.manageSpaceActivityName.isNullOrBlank())
            }.getOrNull()?.let { p to it }
        }.toMap()
    }

    private fun a11yNever() = setOf("com.android.settings", "com.miui.securitycenter", "com.android.systemui", "android", context.packageName)

    private suspend fun accessibility(order: List<String>, progress: (Int, String?) -> Unit): List<CacheResult> {
        val svc = FrostAccessibilityService.awaitConnected(context)
            ?: return order.map {
                CacheResult.Failed(it, if (FrostAccessibilityService.isEnabled(context)) RunControl.A11Y_NOT_RUNNING else RunControl.A11Y_OFF)
            }
        if (!ScreenState.usable(context)) return order.map { CacheResult.Skipped(it, CacheText.SCREEN_OFF) }
        // 1.3.0: never over a call screen
        if (com.milad.frostpro.engine.CallGuard.inCall(context)) return order.map { CacheResult.Skipped(it, CacheText.IN_CALL) }
        // Never drive App info of the apps that host App info / the screen itself.
        val never = a11yNever()
        val (skip, run) = order.partition { it in never }
        val res = svc.clearCaches(run, engine.inspector, overlay = true, speed = "normal", finish = "back",
            sizeOf = { CacheStats.cacheOf(context, it) }, isCancelled = { RunControl.cancelled }, onEach = { i, pkg -> progress(i, pkg) })
        return run.map { res[it] ?: CacheResult.Skipped(it, CacheText.CANCELLED) } +
            skip.map { CacheResult.Skipped(it, "not touched by accessibility (system UI / launcher / keyboard / FrostPro)") }
    }

    /** One History row per app that was worked on, plus a summary row. */
    private fun record(r: CacheReport, source: Source) {
        val now = System.currentTimeMillis()
        val rows = ArrayList<HistoryEntry>()
        for (x in r.results) {
            val at = RunControl.stampOf(x.pkg) ?: now
            val label = engine.inspector.label(x.pkg)
            when (x) {
                is CacheResult.Cleaned -> if (x.note != CacheText.NOTHING || x.freedBytes > 0)
                    rows += HistoryEntry(at, KIND, x.pkg, label, r.backend.key, METHOD, true,
                        listOfNotNull(CacheText.freed(x.freedBytes).takeIf { x.freedBytes >= 0 }, x.note).joinToString(" · "))
                is CacheResult.Failed -> rows += HistoryEntry(at, "error", x.pkg, label, r.backend.key, METHOD, false, x.error)
                is CacheResult.Skipped -> {}
            }
        }
        val skippedWhy = r.skipped.map { it.reason }.firstOrNull { it == CacheText.NEEDS_BACKEND || it == CacheText.SCREEN_OFF }
        rows += HistoryEntry(now, KIND, "", "", r.backend.key, METHOD, r.failed.isEmpty() || r.cleaned.isNotEmpty(),
            listOfNotNull(CacheText.freed(r.freedBytes), "apps ${r.cleaned.count { it.freedBytes > 0 }}", skippedWhy,
                CacheText.CANCELLED.takeIf { r.cancelled }, CacheText.TRIAL_NOTE.takeIf { r.trial }).joinToString(" · "))
        engine.data.history.add(rows.sortedBy { it.time })
        if (source == Source.SCHEDULE || source == Source.AUTO) engine.data.history.countRun("auto")
        settings.cacheLastCleaned.value = now
        settings.cacheLastFreed.value = r.freedBytes
        settings.cacheTotalFreed.value = settings.cacheTotalFreed.value + r.freedBytes
    }

    /**
     * FrostPro's own cache (cache dir + external cache dir). Kept: code_cache, and the "share" (a log being shared)
     * and "update" (a downloaded update being installed) folders.
     */
    fun clearOwnCache(): Long = listOfNotNull(context.cacheDir, context.externalCacheDir).sumOf { d ->
        d.listFiles().orEmpty().filter { it.name !in KEEP_OWN }.sumOf { f ->
            if (f.isDirectory) emptyOwn(f).also { runCatching { f.delete() } }
            else { val n = f.length(); if (runCatching { f.delete() }.getOrDefault(false)) n else 0L }
        }
    }

    private fun emptyOwn(dir: File): Long = runCatching {
        var bytes = 0L
        java.nio.file.Files.walkFileTree(dir.toPath(), object : java.nio.file.SimpleFileVisitor<java.nio.file.Path>() {
            override fun visitFile(file: java.nio.file.Path, attrs: java.nio.file.attribute.BasicFileAttributes): java.nio.file.FileVisitResult {
                if (!attrs.isDirectory) bytes += attrs.size()
                runCatching { java.nio.file.Files.deleteIfExists(file) }
                return java.nio.file.FileVisitResult.CONTINUE
            }
            override fun visitFileFailed(file: java.nio.file.Path, exc: java.io.IOException): java.nio.file.FileVisitResult = java.nio.file.FileVisitResult.CONTINUE
            override fun postVisitDirectory(d: java.nio.file.Path, exc: java.io.IOException?): java.nio.file.FileVisitResult {
                if (d != dir.toPath()) runCatching { java.nio.file.Files.deleteIfExists(d) }
                return java.nio.file.FileVisitResult.CONTINUE
            }
        })
        bytes
    }.getOrDefault(0L)

    companion object {
        /** History kind / method of cache rows. */
        const val KIND = "cache"
        const val METHOD = "clear_cache"
        private val KEEP_OWN = setOf("share", "update")

        /** Is this ApplicationInfo a system app (for the UI's filter)? */
        fun isSystem(ai: ApplicationInfo) = ai.flags and ApplicationInfo.FLAG_SYSTEM != 0
    }
}

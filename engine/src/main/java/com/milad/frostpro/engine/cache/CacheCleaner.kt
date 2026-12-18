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
        record(report, source)
        // Keep the list in step without another full scan: subtract what was freed.
        val freedBy = report.cleaned.associate { it.pkg to it.freedBytes }
        _scan.value = scan.copy(items = scan.items.map { item ->
            val f = freedBy[item.pkg] ?: return@map item
            if (f < 0 || item.cacheBytes < 0) item else item.copy(cacheBytes = (item.cacheBytes - f).coerceAtLeast(0))
        })
        _lastReport.value = report
        engine.notifyChanged()
        return report
    }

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

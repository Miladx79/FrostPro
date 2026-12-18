package com.milad.frostpro.engine

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import com.milad.frostpro.data.FrostData
import com.milad.frostpro.data.HistoryEntry
import com.milad.frostpro.engine.a11y.FrostAccessibilityService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * FrostPro 2's one engine: "Stop all" closes every running app except the user's "never close" list and the phone's
 * essentials, by driving Settings → App info → Force stop through FrostPro's accessibility service (like KillApps).
 * There are no levels or backends to choose. Every stop is verified with Android's stopped flag by the service.
 */
class StopEngine private constructor(private val context: Context) {
    val data = FrostData.get(context)
    val inspector = AppInspector(context)
    val guard = SafetyGuard(context)
    private val settings get() = data.settings

    private val mutex = Mutex()
    private val _progress = MutableStateFlow<Progress?>(null)
    val progress: StateFlow<Progress?> = _progress.asStateFlow()
    private val _lastReport = MutableStateFlow<Report?>(null)
    val lastReport: StateFlow<Report?> = _lastReport.asStateFlow()
    /** Bumped after every run so lists refresh. */
    private val _changes = MutableStateFlow(0)
    val changes: StateFlow<Int> = _changes.asStateFlow()

    val busy: Boolean get() = mutex.isLocked

    /** Is the accessibility service on (it may still be connecting)? */
    fun ready(): Boolean = FrostAccessibilityService.instance != null || FrostAccessibilityService.isEnabled(context)

    /** Clear cache. */
    val cache: com.milad.frostpro.engine.cache.CacheCleaner by lazy { com.milad.frostpro.engine.cache.CacheCleaner(context, this) }

    /** Stops the running batch after the current app (cover / notification / in-app Cancel). */
    fun cancel() { if (busy) RunControl.cancel() }

    /** Runs [block] under the engine's lock (never at the same time as a stop run), with a fresh [RunControl]. */
    suspend fun <T> exclusive(verb: Progress.Verb, block: suspend () -> T): T = mutex.withLock {
        RunControl.reset()
        RunControl.verb = verb
        RunMarker.start(context, verb.name.lowercase(), 0)
        try { block() } finally { _progress.value = null; RunMarker.end(context) }
    }

    /** Progress of work running under [exclusive] (cache clean). */
    fun setProgress(p: Progress?) { _progress.value = p }

    fun notifyChanged() { _changes.value++ }

    // ---- stop all -----------------------------------------------------------------------------------------------

    /** "Stop all": closes [targets] (the list the user saw) or, when null, what [plan] finds now. */
    suspend fun stopAll(source: Source = Source.USER, targets: List<String>? = null): Report {
        val p = if (targets == null) plan() else null
        val list = targets ?: p!!.targets
        val kept = p?.skippedBusy.orEmpty()
        if (kept.isNotEmpty()) {
            val now = System.currentTimeMillis()
            val vpn = p?.keptVpn?.toSet().orEmpty()
            data.history.add(kept.map { HistoryEntry(now, "info", it, inspector.label(it), "", Method.FORCE_STOP.key, true,
                if (it in vpn) RunControl.SKIPPED_VPN else RunControl.SKIPPED_BUSY) })
        }
        return stop(list, source, respectExceptions = true)
    }

    /**
     * What "Stop all" closes right now: apps that may be running (not in Android's stopped state; system apps only with
     * "Close system apps too"), minus the "never close" list, the phone's essentials (launcher, keyboard,
     * dialer, SMS, Play services / Store, push, SecurityCenter…), the app on screen, apps busy in the background
     * (music, navigation, calls) and the app whose VPN is connected ("Keep my VPN running").
     */
    suspend fun plan(): BoostTargets.Selection = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val now = System.currentTimeMillis()
        val usage = UsageFacts.read(context, now - 24 * 3600_000L, now)
        val launchable = runCatching {
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                .map { it.activityInfo.packageName }.toHashSet()
        }.getOrDefault(hashSetOf())
        @Suppress("DEPRECATION")
        val apps = runCatching { pm.getInstalledApplications(0) }.getOrDefault(emptyList())
            .filter { TargetFilter.eligible(TargetFilter.fromInfo(it, it.packageName in launchable), context.packageName) }.map {
                BoostTargets.Candidate(
                    pkg = it.packageName,
                    system = it.flags and ApplicationInfo.FLAG_SYSTEM != 0,
                    stopped = it.flags and ApplicationInfo.FLAG_STOPPED != 0,
                    launchable = it.packageName in launchable,
                    lastUsed = usage?.lastUsed?.get(it.packageName),
                )
            }
        val vpnUp = VpnFacts.vpnActive(context)
        val vpnApps = VpnFacts.vpnPackages(context)
        val keep = if (settings.keepVpn.value && vpnApps.isNotEmpty()) {
            val notStopped = apps.filter { !it.stopped }.map { it.pkg }.toSet()
            VpnFacts.ownerGuess(vpnUp, vpnApps, usage?.foregroundServices.orEmpty(), notStopped, VpnFacts.alwaysOnApp(context), VpnFacts.reportedOwners(context))
        } else emptySet()
        val protectedSet = apps.asSequence().map { it.pkg }.filter { guard.isProtected(it) }.toHashSet()
        val policy = BoostTargets.Policy(
            self = context.packageName,
            includeSystem = settings.stopSystemApps.value,
            exceptions = settings.exceptions.value,
            protected = protectedSet,
            // The app on screen is kept — unless that is FrostPro itself (then the app the user came from is closable too).
            foreground = FrostAccessibilityService.foreground.value.let { fg ->
                when { fg == context.packageName -> null; fg != null -> fg; else -> usage?.lastResumed }
            },
            busy = usage?.foregroundServices.orEmpty(),
            running = null,
            usedSince = null,
            vpn = if (vpnUp) vpnApps else emptySet(),
            idle = idleNow(apps.map { it.pkg }),
            keepVpn = keep,
            active = activeSinceBoot(now),
        )
        BoostTargets.selectDetailed(apps, policy)
    }

    /** Packages with a sign of life since the phone booted: any Usage-access event, or seen on screen by accessibility. */
    private fun activeSinceBoot(now: Long): Set<String> {
        val boot = now - android.os.SystemClock.elapsedRealtime()
        val events = UsageFacts.lastEvents(context, boot, now)?.keys.orEmpty()
        return events + FrostAccessibilityService.seenSinceStart()
    }

    /** The app(s) whose VPN looks connected right now; empty when no VPN is seen. */
    suspend fun vpnOwners(): Set<String> = withContext(Dispatchers.IO) {
        val vpnApps = VpnFacts.vpnPackages(context)
        if (vpnApps.isEmpty()) return@withContext emptySet()
        val now = System.currentTimeMillis()
        val fgs = UsageFacts.read(context, now - 24 * 3600_000L, now)?.foregroundServices.orEmpty()
        val ns = vpnApps.filter { !inspector.isStopped(it) }.toSet()
        VpnFacts.ownerGuess(VpnFacts.vpnActive(context), vpnApps, fgs, ns, VpnFacts.alwaysOnApp(context), VpnFacts.reportedOwners(context))
    }

    // ---- stop ---------------------------------------------------------------------------------------------------

    /**
     * Force-stops [pkgs]. [respectExceptions] makes "Stop all" / automation skip the "never close" list.
     * [skipForeground] false = the user asked for exactly this app.
     */
    suspend fun stop(
        pkgs: Collection<String>,
        source: Source = Source.USER,
        respectExceptions: Boolean = false,
        skipForeground: Boolean = true,
    ): Report = mutex.withLock {
        RunControl.reset()
        RunControl.verb = Progress.Verb.STOP
        val many = pkgs.size > 1
        if (many) RunMarker.start(context, "stop", pkgs.size)
        try { withContext(Dispatchers.Default) { doStop(pkgs.distinct(), source, respectExceptions, skipForeground) } }
        finally { if (many) RunMarker.end(context) }
    }

    private suspend fun doStop(pkgs: List<String>, source: Source, respectExceptions: Boolean, skipForeground: Boolean): Report {
        val t0 = System.currentTimeMillis()
        val before = availMem()
        val results = ArrayList<OpResult>()
        val history = ArrayList<HistoryEntry>()
        val exceptions = settings.exceptions.value
        val foreground = FrostAccessibilityService.foreground.value
        val idle = if (source != Source.USER || pkgs.size > 1) idleNow(pkgs) else emptySet()
        val run = ArrayList<String>()
        for (pkg in pkgs) {
            val st = inspector.state(pkg)
            val facts = if (st.installed) inspector.facts(pkg) else null
            when {
                !st.installed -> results += OpResult.Skipped(pkg, SkipReason.NOT_INSTALLED)
                facts != null && !TargetFilter.eligible(facts, context.packageName) -> results += OpResult.Skipped(pkg, SkipReason.NOT_APPLICABLE)
                pkg in idle -> {
                    results += OpResult.Skipped(pkg, SkipReason.NOT_RUNNING)
                    history += HistoryEntry(System.currentTimeMillis(), "info", pkg, inspector.label(pkg), BackendId.ACCESSIBILITY.key, Method.FORCE_STOP.key, true, RunControl.SKIPPED_IDLE)
                }
                respectExceptions && pkg in exceptions -> results += OpResult.Skipped(pkg, SkipReason.EXCEPTION)
                skipForeground && source != Source.USER && pkg == foreground && foreground != context.packageName -> results += OpResult.Skipped(pkg, SkipReason.FOREGROUND)
                else -> guard.check(pkg)?.let { results += OpResult.Skipped(pkg, it) } ?: run.add(pkg)
            }
        }
        val total = run.size
        var done = 0
        val out: Map<String, String?> = if (run.isEmpty()) emptyMap() else runCatching {
            accessibilityStop(run) { _, pkg ->
                _progress.value = Progress(total, done++, pkg, inspector.label(pkg), BackendId.ACCESSIBILITY, Progress.Verb.STOP)
            }
        }.getOrElse { e -> run.associateWith { e.message ?: e.javaClass.simpleName } }
        val queued = ArrayList<String>()
        for (pkg in run) {
            val err = out[pkg] ?: if (pkg !in out) (if (RunControl.cancelled) RunControl.CANCELLED else RunControl.NOT_STOPPED) else null
            val at = RunControl.stampOf(pkg) ?: System.currentTimeMillis()
            val label = inspector.label(pkg)
            when {
                err == null -> {
                    val note = RunControl.noteOf(pkg)
                    results += OpResult.Done(pkg, BackendId.ACCESSIBILITY, Method.FORCE_STOP, note)
                    history += HistoryEntry(at, if (source == Source.AUTO) "auto" else "stop", pkg, label, BackendId.ACCESSIBILITY.key, Method.FORCE_STOP.key, true, note.orEmpty())
                }
                err == RunControl.CANCELLED -> results += OpResult.Skipped(pkg, SkipReason.CANCELLED)
                err == SCREEN_LOCKED || err == CallGuard.IN_CALL -> {
                    queued += pkg
                    results += OpResult.Skipped(pkg, SkipReason.QUEUED)
                    history += HistoryEntry(at, "info", pkg, label, BackendId.ACCESSIBILITY.key, Method.FORCE_STOP.key, true,
                        if (err == CallGuard.IN_CALL) CallGuard.IN_CALL else "queued until unlock")
                }
                err == RunControl.A11Y_OFF && results.none { it is OpResult.Done } -> {
                    results += OpResult.Skipped(pkg, SkipReason.NO_BACKEND)
                    history += HistoryEntry(at, "error", pkg, label, BackendId.ACCESSIBILITY.key, Method.FORCE_STOP.key, false, err)
                }
                else -> {
                    results += OpResult.Failed(pkg, err)
                    history += HistoryEntry(at, "error", pkg, label, BackendId.ACCESSIBILITY.key, Method.FORCE_STOP.key, false, err)
                }
            }
        }
        if (queued.isNotEmpty()) PendingQueue.add(context, queued)
        data.history.add(history.sortedBy { it.time })
        _progress.value = null
        val after = if (results.any { it is OpResult.Done }) { delay(900); availMem() } else before
        val report = Report(results, before, after, System.currentTimeMillis() - t0, RunControl.tookAll())
        if (report.done.isNotEmpty()) data.history.countRun(if (source == Source.AUTO) "auto" else "boost", report.freedBytes / 1024)
        _lastReport.value = report
        _changes.value++
        return report
    }

    /** App info → Force stop → OK for each app, through the accessibility service. package → null (done) or why not. */
    private suspend fun accessibilityStop(pkgs: List<String>, onEach: (Int, String) -> Unit): Map<String, String?> {
        val svc = FrostAccessibilityService.awaitConnected(context)
            ?: return pkgs.associateWith {
                RunControl.stamp(it)
                if (FrostAccessibilityService.isEnabled(context)) RunControl.A11Y_NOT_RUNNING else RunControl.A11Y_OFF
            }
        if (!ScreenState.usable(context)) return pkgs.associateWith { SCREEN_LOCKED }
        // Never open Settings over a phone / VoIP call; the apps wait until it ends.
        if (CallGuard.inCall(context)) return pkgs.associateWith { RunControl.stamp(it); CallGuard.IN_CALL }
        val never = neverTouch()
        val (skip, run) = pkgs.partition { it in never }
        val out = if (run.isEmpty()) emptyMap() else
            svc.forceStop(run, inspector, overlay = true, speed = "normal", finish = "back", isCancelled = { RunControl.cancelled }, onEach = onEach)
        return out + skip.associateWith { RunControl.stamp(it); "not touched by accessibility (system UI / launcher / keyboard / FrostPro)" }
    }

    /** Never drive Settings against System UI, the launcher, the keyboard or FrostPro itself (breaks navigation). */
    private fun neverTouch(): Set<String> {
        val s = hashSetOf(context.packageName, "com.android.systemui", "com.android.settings", "android")
        runCatching {
            val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            context.packageManager.resolveActivity(home, 0)?.activityInfo?.packageName?.let(s::add)
        }
        runCatching {
            android.provider.Settings.Secure.getString(context.contentResolver, android.provider.Settings.Secure.DEFAULT_INPUT_METHOD)
                ?.substringBefore('/')?.let(s::add)
        }
        return s
    }

    /** The packages of [pkgs] that [IdleMemo] says are still idle (usage events and a connected VPN wake them). */
    private fun idleNow(pkgs: List<String>): Set<String> {
        val memo = IdleMemo.all(context)
        if (memo.isEmpty()) return emptySet()
        val now = System.currentTimeMillis()
        val from = pkgs.mapNotNull { memo[it] }.minOrNull() ?: return emptySet()
        val events = UsageFacts.lastEvents(context, from, now)
        val vpnApps = if (VpnFacts.vpnActive(context)) VpnFacts.vpnPackages(context) else emptySet()
        return pkgs.filter { pkg -> pkg !in vpnApps && IdleMemo.shouldSkip(memo[pkg], now, events?.get(pkg)) }.toSet()
    }

    /** Runs what waited for the screen to unlock or a call to end. */
    suspend fun runPending(): Report? {
        if (CallGuard.inCall(context) || PendingQueue.size(context) == 0) return null
        val pkgs = PendingQueue.take(context)
        if (pkgs.isEmpty()) return null
        return stop(pkgs, Source.AUTO, respectExceptions = true)
    }

    fun availMem(): Long = runCatching {
        val am = context.getSystemService(ActivityManager::class.java)
        ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }.availMem
    }.getOrDefault(-1L)

    fun totalMem(): Long = runCatching {
        val am = context.getSystemService(ActivityManager::class.java)
        ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }.totalMem
    }.getOrDefault(-1L)

    companion object {
        const val SCREEN_LOCKED = "screen locked"

        @Volatile private var instance: StopEngine? = null
        fun get(context: Context): StopEngine =
            instance ?: synchronized(this) { instance ?: StopEngine(context.applicationContext).also { instance = it } }

        /** Call once from Application.onCreate: a run cut short by a kill is reported in History. */
        fun init(context: Context) {
            val e = get(context)
            RunMarker.takeInterrupted(context)?.let { (verb, _, at) ->
                val why = ExitReasons.read(context, 3).firstOrNull { it.at >= at }
                val extra = if (why != null && ExitHints.killedFromRecents(why.description)) " · SwipeUpClean" else ""
                runCatching { e.data.history.add(listOf(HistoryEntry(System.currentTimeMillis(), "error", "", "", "", verb, false, RunMarker.INTERRUPTED + extra))) }
            }
        }
    }
}

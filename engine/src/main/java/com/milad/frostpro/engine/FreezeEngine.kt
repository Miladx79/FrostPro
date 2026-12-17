package com.milad.frostpro.engine

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import com.milad.frostpro.data.FreezeRecord
import com.milad.frostpro.data.FrostData
import com.milad.frostpro.data.HistoryEntry
import com.milad.frostpro.engine.a11y.FrostAccessibilityService
import com.milad.frostpro.engine.privileged.RootConnector
import com.milad.frostpro.engine.privileged.ShizukuConnector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * FrostPro's freeze engine (clean-room).
 *
 * Every request names a [Level]. The engine walks a candidate list — deepest method first, backends in the user's
 * order — and moves to the next candidate for whatever is still pending, so a phone with only Accessibility still gets
 * a force-stop when a deep freeze was asked for, and a system app that refuses `disable` falls back to `suspend`.
 * Each result is verified against the OS (stopped / suspended / disabled / hidden flags) and recorded with the backend
 * and method that did it, so the unfreeze always uses the same path.
 */
class FreezeEngine private constructor(private val context: Context) {
    val data = FrostData.get(context)
    val inspector = AppInspector(context)
    val guard = SafetyGuard(context)
    private val settings get() = data.settings

    val backends: Map<BackendId, Backend> = linkedMapOf(
        BackendId.SHIZUKU to PrivilegedBackend.shizuku(inspector),
        BackendId.ROOT to PrivilegedBackend.root(context, inspector) { settings.rootEnabled.value },
        BackendId.OWNER to PolicyBackend(BackendId.OWNER, context),
        BackendId.DHIZUKU to DhizukuBackend(context),
        BackendId.ACCESSIBILITY to AccessibilityBackend(context, inspector) { settings },
    )

    private val mutex = Mutex()
    private val _progress = MutableStateFlow<Progress?>(null)
    val progress: StateFlow<Progress?> = _progress.asStateFlow()
    private val _lastReport = MutableStateFlow<Report?>(null)
    val lastReport: StateFlow<Report?> = _lastReport.asStateFlow()
    /** Bumped after every batch so lists refresh. */
    private val _changes = MutableStateFlow(0)
    val changes: StateFlow<Int> = _changes.asStateFlow()

    val busy: Boolean get() = mutex.isLocked

    // ---- backends -----------------------------------------------------------------------------------------------

    fun orderedBackends(): List<Backend> {
        val order = settings.backendOrder.value.split(',').mapNotNull { BackendId.of(it.trim()) }.toMutableList()
        BackendId.entries.forEach { if (it !in order) order += it }
        val pref = BackendId.of(settings.preferredBackend.value)
        if (pref != null) { order.remove(pref); order.add(0, pref) }
        return order.mapNotNull { backends[it] }
    }

    data class BackendStatus(val id: BackendId, val methods: Set<Method>) { val ready get() = methods.isNotEmpty() }

    /** Off the main thread: some backends bind services or ask Dhizuku / root (binder + IO), which can stall the UI. */
    suspend fun backendStatus(): List<BackendStatus> = withContext(Dispatchers.IO) {
        orderedBackends().map { BackendStatus(it.id, runCatching { it.capabilities() }.getOrDefault(emptySet())) }
    }

    /** The deepest level any backend can reach right now. */
    suspend fun bestLevel(): Level? {
        val all = backendStatus().flatMap { it.methods }.toSet()
        return when {
            Method.DISABLE in all || Method.HIDE in all -> Level.DEEP
            Method.SUSPEND in all -> Level.SUSPEND
            Method.RESTRICT in all -> Level.RESTRICT
            Method.FORCE_STOP in all -> Level.FORCE_STOP
            else -> null
        }
    }

    private fun methodsFor(level: Level): List<Method> {
        val deep = if (settings.deepMethod.value == "hide") listOf(Method.HIDE, Method.DISABLE) else listOf(Method.DISABLE, Method.HIDE)
        return when (level) {
            Level.DEEP -> deep + listOf(Method.SUSPEND, Method.RESTRICT, Method.FORCE_STOP)
            Level.SUSPEND -> listOf(Method.SUSPEND, Method.RESTRICT, Method.FORCE_STOP)
            Level.RESTRICT -> listOf(Method.RESTRICT, Method.FORCE_STOP)
            Level.FORCE_STOP -> listOf(Method.FORCE_STOP)
        }
    }

    fun levelFor(pkg: String, requested: Level?): Level = requested ?: Level.of(settings.levelFor(pkg) ?: settings.defaultLevel.value)

    // ---- freeze -------------------------------------------------------------------------------------------------

    /**
     * Freezes [pkgs]. [level] null = each app's own level (per-app override, else the default).
     * [respectExceptions] makes automation / boost skip the exceptions list.
     */
    suspend fun freeze(
        pkgs: Collection<String>,
        level: Level? = null,
        source: Source = Source.USER,
        respectExceptions: Boolean = false,
        verb: Progress.Verb = Progress.Verb.FREEZE,
        /** 1.3.0: false for "Close the app on screen" (the user asked for exactly that app). */
        skipForeground: Boolean = true,
    ): Report = mutex.withLock {
        RunControl.reset()
        RunControl.verb = verb
        val many = pkgs.size > 1
        if (many) RunMarker.start(context, verb.name.lowercase(), pkgs.size)
        try { withContext(Dispatchers.Default) { doFreeze(pkgs.distinct(), level, source, respectExceptions, verb, skipForeground) } }
        finally { if (many) RunMarker.end(context) }
    }

    /**
     * 1.2.0: runs [block] under the engine's lock (never at the same time as a freeze / Boost), with a fresh
     * [RunControl] (cancel flag, stamps, notes) and [verb] for the accessibility cover. Progress is cleared after.
     */
    suspend fun <T> exclusive(verb: Progress.Verb, block: suspend () -> T): T = mutex.withLock {
        RunControl.reset()
        RunControl.verb = verb
        RunMarker.start(context, verb.name.lowercase(), 0)
        try { block() } finally { _progress.value = null; RunMarker.end(context) }
    }

    /** Progress of work running under [exclusive] (cache clean). */
    fun setProgress(p: Progress?) { _progress.value = p }

    /** Clear cache (1.2.0). */
    val cache: com.milad.frostpro.engine.cache.CacheCleaner by lazy { com.milad.frostpro.engine.cache.CacheCleaner(context, this) }

    /** Stops the running batch after the current app (cover / notification / in-app Cancel). */
    fun cancel() { if (busy) RunControl.cancel() }

    private suspend fun doFreeze(pkgs: List<String>, level: Level?, source: Source, respectExceptions: Boolean, verb: Progress.Verb, skipForeground: Boolean = true): Report {
        val t0 = System.currentTimeMillis()
        val before = availMem()
        val results = ArrayList<OpResult>()
        val protectDefaults = settings.protectDefaults.value
        val exceptions = settings.exceptions.value
        val foreground = FrostAccessibilityService.foreground.value
        val byLevel = LinkedHashMap<Level, MutableList<String>>()
        val history = ArrayList<HistoryEntry>()
        val idle = if (shouldSkipIdle(pkgs, source)) idleNow(pkgs) else emptySet()
        for (pkg in pkgs) {
            val st = inspector.state(pkg)
            val lv = levelFor(pkg, level)
            val facts = if (st.installed) inspector.facts(pkg) else null
            when {
                !st.installed -> results += OpResult.Skipped(pkg, SkipReason.NOT_INSTALLED)
                facts != null && !TargetFilter.eligible(facts, context.packageName) && pkg != context.packageName -> {
                    results += OpResult.Skipped(pkg, SkipReason.NOT_APPLICABLE)
                    history += HistoryEntry(System.currentTimeMillis(), "info", pkg, inspector.label(pkg), "", Method.FORCE_STOP.key, true, RunControl.NOT_APPLICABLE)
                }
                pkg in idle -> {
                    results += OpResult.Skipped(pkg, SkipReason.NOT_RUNNING)
                    history += HistoryEntry(System.currentTimeMillis(), "info", pkg, inspector.label(pkg), BackendId.ACCESSIBILITY.key, Method.FORCE_STOP.key, true, RunControl.SKIPPED_IDLE)
                }
                respectExceptions && pkg in exceptions -> results += OpResult.Skipped(pkg, SkipReason.EXCEPTION)
                skipForeground && source != Source.USER && pkg == foreground && foreground != context.packageName -> results += OpResult.Skipped(pkg, SkipReason.FOREGROUND)
                else -> {
                    val why = guard.check(pkg, lv, protectDefaults)
                    // A deep level on a "force-stop only" app degrades instead of being refused.
                    val effective = if (why == SkipReason.PROTECTED && guard.deepRefused(pkg) && !guard.isAlwaysProtected(pkg)) Level.FORCE_STOP else lv
                    val why2 = if (effective != lv) guard.check(pkg, effective, protectDefaults) else why
                    if (why2 != null) results += OpResult.Skipped(pkg, why2)
                    else byLevel.getOrPut(effective) { mutableListOf() } += pkg
                }
            }
        }
        val total = byLevel.values.sumOf { it.size }
        var done = 0
        val capsCache = HashMap<BackendId, Set<Method>>()
        suspend fun caps(b: Backend) = capsCache.getOrPut(b.id) { runCatching { b.capabilities() }.getOrDefault(emptySet()) }
        val restrict = settings.restrictOnFreeze.value
        val records = ArrayList<FreezeRecord>()
        // 1.3.1: requested levels that only a force stop could serve in this run (said once, not on every row)
        val degradedLevels = LinkedHashSet<Level>()

        for ((lv, group) in byLevel.entries.sortedByDescending { it.key.rank }) {
            var pending = group.toList()
            val lastError = HashMap<String, String>()
            val lastBackend = HashMap<String, String>()
            val lastMethod = HashMap<String, String>()
            for (method in methodsFor(lv)) {
                if (pending.isEmpty() || RunControl.cancelled) break
                for (b in orderedBackends()) {
                    if (pending.isEmpty() || RunControl.cancelled) break
                    if (method !in caps(b)) continue
                    val targets = if (method == Method.FORCE_STOP) pending else pending.filterNot { guard.deepRefused(it) }
                    if (targets.isEmpty()) continue
                    val out = runCatching {
                        b.apply(method, targets, restrict && method != Method.HIDE) { _, pkg ->
                            _progress.value = Progress(total, done, pkg, inspector.label(pkg), b.id, verb)
                        }
                    }.getOrElse { e -> targets.associateWith { e.message ?: e.javaClass.simpleName } }
                    val ok = ArrayList<String>()
                    for (pkg in targets) {
                        val err = out[pkg]
                        if (err == null && verifyWithRetry(pkg, method)) {
                            ok += pkg
                            done++
                            val label = inspector.label(pkg)
                            val at = RunControl.stampOf(pkg) ?: System.currentTimeMillis()
                            if (method == Method.FORCE_STOP && b.id != BackendId.ACCESSIBILITY && RunControl.noteOf(pkg) == null && !inspector.isStopped(pkg))
                                RunControl.note(pkg, RunControl.RESTARTED)
                            // Accessibility (or a backend without that level) could only force-stop: say so instead of
                            // pretending the requested level happened.
                            if (method.rankOf() < lv.rank) degradedLevels += lv
                            val note = RunControl.noteOf(pkg)
                            results += OpResult.Done(pkg, b.id, method, note)
                            records += FreezeRecord(pkg, b.id.key, method.key, at, label,
                                restricted = restrict && method in setOf(Method.SUSPEND, Method.DISABLE) || method == Method.RESTRICT, source = source.key)
                            history += HistoryEntry(at, if (source == Source.AUTO || source == Source.SCHEDULE) "auto" else if (verb == Progress.Verb.BOOST) "boost" else "freeze",
                                pkg, label, b.id.key, method.key, true, note.orEmpty())
                        } else {
                            lastError[pkg] = err ?: "not verified"
                            lastBackend[pkg] = b.id.key
                            lastMethod[pkg] = method.key
                            if (err == AccessibilityBackend.SCREEN_LOCKED || err == CallGuard.IN_CALL) PendingQueue.add(context, pkg)
                        }
                    }
                    pending = pending - ok.toSet()
                }
            }
            for (pkg in pending) {
                val err = lastError[pkg] ?: if (RunControl.cancelled) RunControl.CANCELLED else RunControl.NO_BACKEND
                val at = RunControl.stampOf(pkg) ?: System.currentTimeMillis()
                if (err == RunControl.CANCELLED) { results += OpResult.Skipped(pkg, SkipReason.CANCELLED); continue }
                if (err == AccessibilityBackend.SCREEN_LOCKED || err == CallGuard.IN_CALL) {
                    results += OpResult.Skipped(pkg, SkipReason.QUEUED)
                    history += HistoryEntry(at, "info", pkg, inspector.label(pkg), BackendId.ACCESSIBILITY.key, Method.FORCE_STOP.key, true,
                        if (err == CallGuard.IN_CALL) CallGuard.IN_CALL else "queued until unlock")
                    continue
                }
                results += if (lastError.isEmpty() && capsCache.values.all { it.isEmpty() }) OpResult.Skipped(pkg, SkipReason.NO_BACKEND) else OpResult.Failed(pkg, err)
                // The method that was really tried (1.0.2 wrote the requested level: "accessibility/suspend").
                history += HistoryEntry(at, "error", pkg, inspector.label(pkg), lastBackend[pkg].orEmpty(), lastMethod[pkg] ?: lv.key, false, err)
            }
        }
        if (degradedLevels.isNotEmpty()) {
            // one summary row for the run (1.3.0 repeated "needs Shizuku or root for suspend" on every app)
            history += HistoryEntry(System.currentTimeMillis(), "info", "", "", "", degradedLevels.first().key, true, RunControl.DEGRADED_RUN)
        }
        _lastDegraded.value = degradedLevels.firstOrNull()
        // records: force-stops are kept too (as non-persistent) so the "recently stopped" list can show them
        data.frozen.putAll(records)
        // 1.3.0: watch force-stopped apps whose stopped flag is really set: do they come back on their own?
        runCatching {
            val watch = results.filterIsInstance<OpResult.Done>()
                .filter { (it.method == Method.FORCE_STOP || it.method == Method.RESTRICT) && inspector.isStopped(it.pkg) }
                .map { it.pkg }
            RestartWatch.stopped(context, watch)
        }
        data.history.add(history.sortedBy { it.time })
        _progress.value = null
        val after = if (results.any { it is OpResult.Done }) { delay(900); availMem() } else before
        val report = Report(results, before, after, System.currentTimeMillis() - t0)
        if (verb == Progress.Verb.BOOST) data.history.countRun("boost", report.freedBytes / 1024)
        else if (source == Source.AUTO || source == Source.SCHEDULE) data.history.countRun("auto", report.freedBytes / 1024)
        _lastReport.value = report
        _changes.value++
        return report
    }

    private val _lastDegraded = MutableStateFlow<Level?>(null)
    /** 1.3.1: the level the last run could not do (apps force-stopped instead), null when everything ran as asked. */
    val lastDegraded: StateFlow<Level?> = _lastDegraded.asStateFlow()

    /**
     * 1.3.1: what a requested [level] really becomes with the backends ready now: the level itself, or FORCE_STOP when
     * only a force stop is possible (Accessibility only), or null when nothing can act.
     */
    suspend fun effectiveLevel(level: Level): Level? {
        val caps = orderedBackends().flatMap { b -> runCatching { b.capabilities() }.getOrDefault(emptySet()) }.toSet()
        if (caps.isEmpty()) return null
        return when (methodsFor(level).firstOrNull { it in caps }) {
            null -> null
            Method.DISABLE, Method.HIDE -> Level.DEEP
            Method.SUSPEND -> Level.SUSPEND
            Method.RESTRICT -> Level.RESTRICT
            Method.FORCE_STOP -> Level.FORCE_STOP
        }
    }

    private fun Method.rankOf() = when (this) {
        Method.FORCE_STOP -> 0; Method.RESTRICT -> 1; Method.SUSPEND -> 2; Method.DISABLE, Method.HIDE -> 3
    }

    /**
     * Skip apps App info recently showed as not running ([IdleMemo]) — only for list / automatic runs, and only when
     * the accessibility backend is the one that would act (privileged force-stops are cheap and exact anyway).
     */
    private suspend fun shouldSkipIdle(pkgs: List<String>, source: Source): Boolean {
        if (!settings.skipIdleApps.value) return false
        if (source == Source.USER && pkgs.size <= 1) return false
        return orderedBackends().none { it.id != BackendId.ACCESSIBILITY && runCatching { it.capabilities() }.getOrDefault(emptySet()).isNotEmpty() }
    }

    /** The packages of [pkgs] that [IdleMemo] says are still idle (usage events and a connected VPN wake them). */
    private fun idleNow(pkgs: List<String>): Set<String> {
        val memo = IdleMemo.all(context)
        if (memo.isEmpty()) return emptySet()
        val now = System.currentTimeMillis()
        val from = pkgs.mapNotNull { memo[it] }.minOrNull() ?: return emptySet()
        val events = UsageFacts.lastEvents(context, from, now)
        val vpnUp = VpnFacts.vpnActive(context)
        val vpnApps = if (vpnUp) VpnFacts.vpnPackages(context) else emptySet()
        return pkgs.filter { pkg ->
            pkg !in vpnApps && IdleMemo.shouldSkip(memo[pkg], now, events?.get(pkg))
        }.toSet()
    }

    private suspend fun verifyWithRetry(pkg: String, method: Method): Boolean {
        // RESTRICT is invisible to an unprivileged app; a force-stop is verified by the backend itself (and an app may
        // legitimately restart a service right away), so no extra polling per app here.
        if (method == Method.RESTRICT || method == Method.FORCE_STOP) return true
        repeat(6) {
            if (inspector.verify(pkg, method)) return true
            delay(120)
        }
        return false
    }

    // ---- unfreeze -----------------------------------------------------------------------------------------------

    suspend fun unfreeze(pkgs: Collection<String>, source: Source = Source.USER): Report = mutex.withLock {
        RunControl.reset()
        withContext(Dispatchers.Default) { doUnfreeze(pkgs.distinct(), source) }
    }

    private suspend fun doUnfreeze(pkgs: List<String>, source: Source): Report {
        val t0 = System.currentTimeMillis()
        val results = ArrayList<OpResult>()
        val history = ArrayList<HistoryEntry>()
        val capsCache = HashMap<BackendId, Set<Method>>()
        suspend fun caps(b: Backend) = capsCache.getOrPut(b.id) { runCatching { b.capabilities() }.getOrDefault(emptySet()) }
        val removed = ArrayList<String>()
        for ((i, pkg) in pkgs.withIndex()) {
            _progress.value = Progress(pkgs.size, i, pkg, inspector.label(pkg), null, Progress.Verb.UNFREEZE)
            val st = inspector.state(pkg)
            val rec = data.frozen.get(pkg)
            if (!st.installed && rec == null) { results += OpResult.Skipped(pkg, SkipReason.NOT_INSTALLED); continue }
            val needed = buildList {
                if (st.hidden) add(Method.HIDE)
                if (st.disabled) add(Method.DISABLE)
                if (st.suspended) add(Method.SUSPEND)
                if (rec != null && (rec.restricted || rec.method == Method.RESTRICT.key)) add(Method.RESTRICT)
            }
            if (needed.isEmpty()) {
                removed += pkg
                results += OpResult.Done(pkg, BackendId.of(rec?.backend) ?: BackendId.ACCESSIBILITY, Method.of(rec?.method) ?: Method.FORCE_STOP, "nothing to undo")
                continue
            }
            val recorded = BackendId.of(rec?.backend)
            val order = orderedBackends().sortedBy { if (it.id == recorded) 0 else 1 }
            var failure: String? = null
            var usedBackend: BackendId? = null
            for (m in needed) {
                var undone = false
                var err: String? = null
                for (b in order) {
                    val c = caps(b)
                    // undo needs the same capability (hide ↔ unhide …); RESTRICT undo needs a privileged backend
                    if (m !in c) continue
                    val out = runCatching { b.undo(m, listOf(pkg)) }.getOrElse { mapOf(pkg to (it.message ?: "error")) }
                    if (out[pkg] == null && (m == Method.RESTRICT || inspector.verifyUndone(pkg, m))) { undone = true; usedBackend = b.id; break }
                    err = out[pkg] ?: "not verified"
                }
                if (!undone && m != Method.RESTRICT) failure = err ?: needHint(m, recorded)
            }
            if (failure == null) {
                removed += pkg
                results += OpResult.Done(pkg, usedBackend ?: recorded ?: BackendId.SHIZUKU, needed.first())
                history += HistoryEntry(System.currentTimeMillis(), "unfreeze", pkg, inspector.label(pkg), (usedBackend ?: recorded)?.key.orEmpty(), needed.joinToString("+") { it.key }, true)
            } else {
                results += OpResult.Failed(pkg, failure)
                history += HistoryEntry(System.currentTimeMillis(), "error", pkg, inspector.label(pkg), recorded?.key.orEmpty(), "unfreeze", false, failure)
            }
        }
        data.frozen.removeAll(removed)
        data.history.add(history)
        _progress.value = null
        val report = Report(results, durationMs = System.currentTimeMillis() - t0)
        _lastReport.value = report
        _changes.value++
        return report
    }

    private fun needHint(m: Method, recorded: BackendId?): String = when {
        recorded != null -> "frozen by ${recorded.key}, which is not available now — reconnect it to unfreeze"
        m == Method.HIDE -> "hidden apps need root, Device Owner or Dhizuku to unhide"
        else -> "needs Shizuku or root to undo"
    }

    // ---- convenience ----------------------------------------------------------------------------------------

    /** One-tap boost: force-stop the running user apps ([boostTargets]); [targets] = a list the user already saw. */
    suspend fun boost(source: Source = Source.BOOST, targets: List<String>? = null, skippedBusy: List<String>? = null): Report {
        val plan = if (targets == null) boostPlan() else null
        val list = targets ?: plan!!.targets
        val busy = skippedBusy ?: plan?.skippedBusy.orEmpty()
        // Say which running apps Boost left alone, so a skipped app is never a silent mystery.
        if (busy.isNotEmpty()) {
            val now = System.currentTimeMillis()
            val kept = plan?.keptVpn?.toSet() ?: lastKeptVpn
            data.history.add(busy.map { HistoryEntry(now, "info", it, inspector.label(it), "", Method.FORCE_STOP.key, true,
                if (it in kept) RunControl.SKIPPED_VPN else RunControl.SKIPPED_BUSY) })
        }
        val level = Level.of(settings.boostLevel.value)
        return freeze(list, level, source, respectExceptions = true, verb = Progress.Verb.BOOST)
    }

    /** Freezes the auto-freeze list. */
    suspend fun freezeList(source: Source): Report =
        freeze(settings.frostList.value, null, source, respectExceptions = true)

    suspend fun toggle(pkg: String, source: Source = Source.USER): Report =
        if (isFrozen(pkg)) unfreeze(listOf(pkg), source) else freeze(listOf(pkg), null, source)

    fun isFrozen(pkg: String): Boolean = inspector.state(pkg).frozen

    /** Unfreezes [pkg] if needed and opens it. Returns false when it could not be unfrozen or has no launcher entry. */
    suspend fun unfreezeAndLaunch(pkg: String, source: Source = Source.USER): Boolean {
        IdleMemo.wake(context, pkg)
        if (isFrozen(pkg)) {
            val r = unfreeze(listOf(pkg), source)
            if (r.failed.isNotEmpty()) return false
            TempUnfrozen.add(context, pkg)
        }
        var intent: Intent? = null
        for (attempt in 0 until 10) {
            intent = context.packageManager.getLaunchIntentForPackage(pkg)
            if (intent != null) break
            delay(150)
        }
        val i = intent ?: return false
        return withContext(Dispatchers.Main) {
            runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)); true }.getOrDefault(false)
        }
    }

    /** Packages with a process right now (exact with Shizuku/root: package → RSS KB), else null. */
    suspend fun runningExact(): Map<String, Long>? = withContext(Dispatchers.IO) {
        val ops = (if (ShizukuConnector.isReady) ShizukuConnector.ops() else null)
            ?: (if (settings.rootEnabled.value) RootConnector.ops(context) else null)
        ops?.running()?.takeIf { it.isNotEmpty() }
    }

    /** What boost would stop (kept for callers of 1.0.0). */
    suspend fun runningTargets(): List<String> = boostTargets()

    /**
     * What Boost stops, by default: user-installed apps that are really running (exact list with Shizuku/root, else
     * "not stopped + used in the last N hours" from Usage access), minus exceptions, protected/default apps, the app on
     * screen and apps busy in the background (a running foreground service: music, navigation, calls).
     */
    suspend fun boostTargets(): List<String> = boostPlan().targets

    /** [boostTargets] plus the running apps left alone because they are busy (shown in the confirm dialog / History). */
    suspend fun boostPlan(): BoostTargets.Selection = withContext(Dispatchers.IO) {
        val exact = runningExact()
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
        val hours = settings.boostRecentHours.value
        val vpnUp = VpnFacts.vpnActive(context)
        val vpnApps = VpnFacts.vpnPackages(context)
        val keep = if (settings.keepVpn.value && vpnApps.isNotEmpty()) {
            val notStopped = apps.filter { !it.stopped || exact?.containsKey(it.pkg) == true }.map { it.pkg }.toSet()
            VpnFacts.ownerGuess(vpnUp, vpnApps, usage?.foregroundServices.orEmpty(), notStopped, VpnFacts.alwaysOnApp(context), VpnFacts.reportedOwners(context))
        } else emptySet()
        val protectDefaults = settings.protectDefaults.value
        val protectedSet = apps.asSequence().map { it.pkg }.filter { guard.isProtected(it, protectDefaults) }.toHashSet()
        val policy = BoostTargets.Policy(
            self = context.packageName,
            includeSystem = settings.boostIncludeSystem.value,
            exceptions = settings.exceptions.value,
            protected = protectedSet,
            foreground = FrostAccessibilityService.foreground.value?.takeIf { it != context.packageName } ?: usage?.lastResumed,
            busy = if (settings.skipMedia.value) usage?.foregroundServices.orEmpty() else emptySet(),
            running = exact?.keys,
            usedSince = if (usage != null && hours > 0) now - hours * 3600_000L else null,
            // 1.3.0 (found by the emulator tests): an app that only *contains* a VPN service (security suites, ad
            // blockers…) is a VPN app for Boost only while a VPN is connected; otherwise its foreground service (music,
            // navigation) makes it busy like any other app.
            vpn = if (vpnUp) vpnApps else emptySet(),
            idle = if (exact == null && settings.skipIdleApps.value) idleNow(apps.map { it.pkg }) else emptySet(),
            keepVpn = keep,
        )
        BoostTargets.selectDetailed(apps, policy).also { lastKeptVpn = keep }
    }

    /** 1.3.1: the apps Boost keeps for "Keep my VPN running" at the last plan (History notes). */
    @Volatile private var lastKeptVpn: Set<String> = emptySet()

    /**
     * 1.3.1: the app(s) whose VPN looks connected right now ([VpnFacts.ownerGuess]); empty when no VPN is seen.
     * [running] = packages known to be running (exact list), else the not-stopped ones are read here.
     */
    suspend fun vpnOwners(fgs: Set<String>? = null, notStopped: Set<String>? = null): Set<String> = withContext(Dispatchers.IO) {
        val vpnApps = VpnFacts.vpnPackages(context)
        if (vpnApps.isEmpty()) return@withContext emptySet()
        val up = VpnFacts.vpnActive(context)
        val f = fgs ?: run {
            val now = System.currentTimeMillis()
            UsageFacts.read(context, now - 24 * 3600_000L, now)?.foregroundServices.orEmpty()
        }
        val ns = notStopped ?: vpnApps.filter { !inspector.isStopped(it) }.toSet()
        VpnFacts.ownerGuess(up, vpnApps, f, ns, VpnFacts.alwaysOnApp(context), VpnFacts.reportedOwners(context))
    }

    fun availMem(): Long = runCatching {
        val am = context.getSystemService(ActivityManager::class.java)
        ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }.availMem
    }.getOrDefault(-1L)

    fun totalMem(): Long = runCatching {
        val am = context.getSystemService(ActivityManager::class.java)
        ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }.totalMem
    }.getOrDefault(-1L)

    /** Drops records of apps that were uninstalled, or force-stopped apps the user has opened since (off the main thread). */
    suspend fun reconcile() = withContext(Dispatchers.IO) {
        data.frozen.retain { r ->
            val st = inspector.state(r.pkg)
            when {
                !st.installed -> false
                Method.of(r.method) == Method.FORCE_STOP -> st.stopped
                Method.of(r.method) == Method.RESTRICT -> true
                else -> st.frozen
            }
        }
        _changes.value++
        Unit
    }

    /** Runs accessibility work that was queued while the screen was locked. */
    suspend fun runPending(): Report? {
        // 1.3.0: still in a call → keep waiting
        if (CallGuard.inCall(context) || PendingQueue.size(context) == 0) return null
        val pkgs = PendingQueue.take(context)
        if (pkgs.isEmpty()) return null
        return freeze(pkgs, Level.FORCE_STOP, Source.AUTO, respectExceptions = true)
    }

    fun notifyChanged() { _changes.value++ }

    companion object {
        @Volatile private var instance: FreezeEngine? = null
        fun get(context: Context): FreezeEngine =
            instance ?: synchronized(this) { instance ?: FreezeEngine(context.applicationContext).also { instance = it } }

        /** Call once from Application.onCreate (Shizuku listeners, root re-check). */
        fun init(context: Context, versionCode: Int) {
            ShizukuConnector.init(context, versionCode)
            val e = get(context)
            if (e.settings.rootEnabled.value) Thread { RootConnector.request() }.start()
            // 1.3.1: a run cut short by a kill (e.g. FrostPro swiped away in Recents on HyperOS) is said in History
            RunMarker.takeInterrupted(context)?.let { (verb, total, at) ->
                val why = ExitReasons.read(context, 3).firstOrNull { it.at >= at }
                val extra = if (why != null && ExitHints.killedFromRecents(why.description)) " · SwipeUpClean" else ""
                runCatching {
                    e.data.history.add(listOf(com.milad.frostpro.data.HistoryEntry(System.currentTimeMillis(), "error", "", "", "", verb, false,
                        RunMarker.INTERRUPTED + extra)))
                }
            }
        }

        fun hasLaunchIntent(pm: PackageManager, pkg: String) = pm.getLaunchIntentForPackage(pkg) != null
    }
}

/** Packages force-stop automation could not reach because the screen was locked (run on next unlock). */
object PendingQueue {
    private fun prefs(c: Context) = c.getSharedPreferences("frost_pending", Context.MODE_PRIVATE)
    fun add(c: Context, pkg: String) { val p = prefs(c); p.edit().putStringSet("q", (p.getStringSet("q", emptySet()) ?: emptySet()) + pkg).apply() }
    fun take(c: Context): List<String> {
        val p = prefs(c); val s = p.getStringSet("q", emptySet()).orEmpty().toList()
        p.edit().remove("q").apply(); return s
    }
    fun size(c: Context) = prefs(c).getStringSet("q", emptySet())?.size ?: 0
}

/** Apps unfrozen from the frozen-apps drawer, to be frozen again when the user leaves them. */
object TempUnfrozen {
    private fun prefs(c: Context) = c.getSharedPreferences("frost_temp", Context.MODE_PRIVATE)
    fun add(c: Context, pkg: String) { val p = prefs(c); p.edit().putStringSet("s", all(c) + pkg).apply() }
    fun remove(c: Context, pkg: String) { val p = prefs(c); p.edit().putStringSet("s", all(c) - pkg).apply() }
    fun all(c: Context): Set<String> = prefs(c).getStringSet("s", emptySet()).orEmpty().toSet()
}

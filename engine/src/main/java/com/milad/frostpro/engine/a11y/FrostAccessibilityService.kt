/*
 * FrostPro — Copyright (C) 2026 Miladx79
 * Portions adapted from SD Maid SE — Copyright (C) darken (d4rken-org) and contributors
 * (https://github.com/d4rken-org/sdmaid-se), licensed under the GNU General Public License v3.0.
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public
 * License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later
 * version. This program is distributed WITHOUT ANY WARRANTY; see <https://www.gnu.org/licenses/>.
 */
package com.milad.frostpro.engine.a11y

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.milad.frostpro.engine.AppInspector
import com.milad.frostpro.engine.IdleMemo
import com.milad.frostpro.engine.OemCompat
import com.milad.frostpro.engine.RunControl
import com.milad.frostpro.engine.ScreenState
import com.milad.frostpro.engine.VpnFacts
import com.milad.frostpro.engine.Watchdog
import com.milad.frostpro.engine.cache.CacheLabels
import com.milad.frostpro.engine.cache.CacheResult
import com.milad.frostpro.engine.cache.CacheSafety
import com.milad.frostpro.engine.cache.CacheText
import com.milad.frostpro.engine.cache.CacheVerify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.Executors

/**
 * FrostPro's accessibility service (original implementation).
 *
 * Narrow purpose, disclosed in-app before the user enables it:
 *  1. force-stop apps the user chose, by opening Android's App-info page and pressing "Force stop" → "OK";
 *  2. notice which app is in front, so apps launched from FrostPro's frozen-apps drawer can be frozen again when the
 *     user leaves them, and auto-freeze can skip the app on screen.
 * It never reads text input, never sends data anywhere and ignores every event while no task is running (except the
 * package name of window changes).
 *
 * Threading (1.0.1): every node query, PackageManager call and wait runs on a private worker thread; the main thread
 * only receives events (a flag + a wake-up signal) and draws the cover. Each app is time-boxed and retried once, and a
 * ROM that refuses to open App info from the background is detected after two apps instead of hanging the run.
 */
class FrostAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile var instance: FrostAccessibilityService? = null
            private set
        private val _connected = MutableStateFlow(false)
        val connected: StateFlow<Boolean> = _connected.asStateFlow()
        private val _foreground = MutableStateFlow<String?>(null)
        /** Package of the app in front (as last seen by a window change). */
        val foreground: StateFlow<String?> = _foreground.asStateFlow()
        /** Set by the app: called on the main thread for every foreground change. */
        @Volatile var onForegroundChanged: ((String) -> Unit)? = null

        private val _launchBlocked = MutableStateFlow(false)
        /** true after a run found that the phone refuses to open App info for FrostPro (Xiaomi pop-up permission). */
        val launchBlocked: StateFlow<Boolean> = _launchBlocked.asStateFlow()
        fun clearLaunchBlocked() { _launchBlocked.value = false }

        /**
         * 2.0.3: per-app clear-cache step timings of the last runs ("app <pkg> open=… appeared=… page=… … total=… -> result")
         * and the batch size-check lines, for the log export. Process-wide; no app data, only package names and ms.
         */
        internal val cacheTimingLines = java.util.concurrent.ConcurrentLinkedDeque<String>()
        internal const val TIMING_KEEP = 220
        /** 2.0.3: one line about the last clear-cache run (apps, ms per app, batch check). */
        @Volatile var cacheRunSummary: String = ""
            internal set
        fun cacheTimings(): List<String> = cacheTimingLines.toList()

        /** 1.3.0: packages that draw the notification shade / control center over the app (never "the app on screen"). */
        val SHADE_PACKAGES = setOf("miui.systemui.plugin", "com.miui.systemui", "com.oplus.systemui", "com.coloros.systemui")

        /** Apps that show (or host) the App-info page on various skins. */
        val SETTINGS_PACKAGES = setOf(
            "com.android.settings",
            "com.miui.securitycenter", "com.miui.appmanager", "com.xiaomi.misettings",
            "com.coloros.safecenter", "com.oplus.safecenter", "com.oppo.safe",
            "com.samsung.android.settings", "com.samsung.android.sm", "com.samsung.android.lool",
            "com.huawei.systemmanager", "com.vivo.permissionmanager", "com.iqoo.secure",
        )

        fun component(context: Context) = ComponentName(context, FrostAccessibilityService::class.java)

        /** Logcat tag of the per-step speed lines (2.0). */
        const val SPEED_TAG = "FrostSpeed"
        /** 2.0: an attempt whose OK was pressed; the stopped flag is checked again after the batch. Never a final result. */
        internal const val PENDING = "pending verification"
        /** View ids that carry the Force-stop label (checked by text too, never trusted alone). */
        private val FAST_IDS = mapOf(
            "com.android.settings" to listOf("com.android.settings:id/button3", "com.android.settings:id/force_stop_button"),
            "com.miui.securitycenter" to listOf("com.miui.securitycenter:id/action_menu_item_child_text"),
        )

        /** uptime of the last disconnect (onUnbind / onDestroy) while the service was enabled; 0 = never. */
        @Volatile var lastLostAt = 0L
            private set

        /**
         * Waits up to [timeoutMs] for the service to be bound. Right after FrostPro's process (re)starts — e.g. after
         * MIUI killed it — Android needs a moment to reconnect an enabled service; 1.0.1 failed the whole run with
         * "no backend" in that window.
         */
        suspend fun awaitConnected(context: Context, timeoutMs: Long = 6_000): FrostAccessibilityService? {
            instance?.let { return it }
            if (!isEnabled(context)) return null
            val deadline = SystemClock.uptimeMillis() + timeoutMs
            while (SystemClock.uptimeMillis() < deadline) {
                instance?.let { return it }
                delay(150)
            }
            return instance
        }

        /** On in Settings but not bound (killed by the ROM / crashed): the user has to switch it off and on. */
        /**
         * Switched on in Android's settings but not bound to this process. 2.0.2: not during the first
         * [BIND_GRACE_MS] of the process (Android binds the service a moment after FrostPro starts), so the check does
         * not cry wolf right after launch. HyperOS / MIUI unbind it when FrostPro is swiped away from Recents
         * ("SwipeUpClean" force stop) and do not bind it again until it is turned off and on.
         */
        fun isEnabledButNotRunning(context: Context): Boolean =
            instance == null && isEnabled(context) && processAgeMs() >= BIND_GRACE_MS

        /** 2.0.2: still within the grace time after process start in which the service normally binds. */
        fun isConnecting(context: Context): Boolean = instance == null && isEnabled(context) && processAgeMs() < BIND_GRACE_MS

        /**
         * 2.0.2: what Android itself reports — AccessibilityManager lists only services the system has bound
         * (AOSP: getEnabledAccessibilityServiceList reads the user's bound services). null = could not be read.
         */
        fun systemBound(context: Context): Boolean? = runCatching {
            val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as android.view.accessibility.AccessibilityManager
            val me = component(context)
            am.getEnabledAccessibilityServiceList(android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                .any { it.resolveInfo?.serviceInfo?.let { si -> ComponentName(si.packageName, si.name) } == me }
        }.getOrNull()

        fun processAgeMs(): Long = android.os.SystemClock.uptimeMillis() - android.os.Process.getStartUptimeMillis()
        const val BIND_GRACE_MS = 4_000L

        /** 1.3.0: the last apps that came to the front, newest first (no System UI / keyboard). */
        private val recent = java.util.concurrent.CopyOnWriteArrayList<String>()
        fun recentForeground(): List<String> = recent.toList()
        /** 2.0: every app seen on screen since the service started (a sign it ran since boot). */
        private val seen: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
        fun seenSinceStart(): Set<String> = seen.toSet()
        internal fun pushRecent(pkg: String) {
            seen.add(pkg)
            recent.remove(pkg); recent.add(0, pkg)
            while (recent.size > 8) recent.removeAt(recent.size - 1)
        }

        /** Is the service switched on in Android's settings (it may still be connecting)? */
        fun isEnabled(context: Context): Boolean {
            val list = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
            val me = component(context)
            return list.split(':').any { ComponentName.unflattenFromString(it) == me }
        }
    }

    /** All automation work happens here, never on the main thread (node queries are synchronous binder calls). */
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "frost-a11y").apply { isDaemon = true } }.asCoroutineDispatcher()
    private val nudges = MutableSharedFlow<Unit>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    @Volatile private var automationActive = false
    @Volatile private var watched: Set<String> = SETTINGS_PACKAGES
    /** uptime of the last window-state change / any event from a Settings-like package while automating. */
    @Volatile private var lastSettingsWindowAt = 0L
    @Volatile private var lastSettingsEventAt = 0L
    /** "package/class" of the last Settings window while automating (for the History hint when a step fails). */
    @Volatile private var lastWindow = ""
    private var imePackage: String? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _connected.value = true
        imePackage = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.substringBefore('/')
        // Warm the label cache off the main thread (reads the Settings app's resources in every enabled language).
        Thread({ runCatching { LabelSource.get(this) } }, "frost-labels").apply { isDaemon = true }.start()
    }

    /** Main thread: keep it to a few field writes. */
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        if (automationActive) {
            val p = event.packageName?.toString()
            if (p != null && p in watched) {
                val now = SystemClock.uptimeMillis()
                lastSettingsEventAt = now
                if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                    lastSettingsWindowAt = now
                    lastWindow = p + (event.className?.let { "/$it" } ?: "")
                }
            }
            nudges.tryEmit(Unit)
            return
        }
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        // 1.3.0: HyperOS draws its Control Center / notification shade from "miui.systemui.plugin"
        if (pkg == "com.android.systemui" || pkg == imePackage || pkg == "android" || pkg in SHADE_PACKAGES) return
        if (_foreground.value != pkg) {
            _foreground.value = pkg
            pushRecent(pkg)
            runCatching { IdleMemo.wake(this, pkg) }
            runCatching { onForegroundChanged?.invoke(pkg) }
        }
    }

    /** 1.3.0 "Freeze & lock": the same as the power button (fingerprint / face unlock keep working). API 28+. */
    fun lockScreen(): Boolean =
        android.os.Build.VERSION.SDK_INT >= 28 && runCatching { performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) }.getOrDefault(false)

    /** 1.3.0 "Close the app on screen": close the shade and go Home first, so App info is not opened over the app. */
    suspend fun leaveToHome() = withContext(worker) {
        if (android.os.Build.VERSION.SDK_INT >= 31) runCatching { performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE) }
        else runCatching { performGlobalAction(GLOBAL_ACTION_BACK) }
        delay(250)
        performGlobalAction(GLOBAL_ACTION_HOME)
        delay(650)
    }

    /** Feedback interruption (TalkBack-style). FrostPro gives no spoken feedback; some ROMs call this often, so no-op. */
    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        markLost()
        return super.onUnbind(intent)
    }

    private fun markLost() {
        if (instance === this) instance = null
        _connected.value = false
        lastLostAt = SystemClock.uptimeMillis()
        if (automationActive) RunControl.cancel()
    }

    override fun onDestroy() {
        markLost()
        runCatching { worker.close() }
        super.onDestroy()
    }

    // ---- force-stop automation ------------------------------------------------------------------------------

    /**
     * @param launch how long to wait for App info to appear at all (else: blocked by the ROM)
     * @param page   how long to wait for the force-stop button once it appeared (includes scrolling the page)
     * @param verify how long to wait for Android to report the app as stopped after the confirmation
     * @param attempt hard cap for one attempt (open → stop → confirm → verify)
     */
    private class Timing(val launch: Long, val page: Long, val confirm: Long, val verify: Long, val poll: Long, val attempt: Long)

    private fun timing(speed: String) = when (speed) {
        "fast" -> Timing(2_200, 3_200, 1_500, 1_200, 60, 7_500)
        "careful" -> Timing(4_000, 6_500, 3_000, 2_500, 150, 14_000)
        else -> Timing(2_600, 4_000, 1_700, 1_500, 50, 9_000)
    }

    /**
     * Force-stops [pkgs] one after another. Must be called with the screen on and unlocked.
     * Every success is verified with Android's stopped flag (ApplicationInfo.FLAG_STOPPED, re-read each time) and, for
     * VPN apps, by checking that the VPN went down. Each app gets its own finish time ([RunControl.stamp]).
     * @return package → null (stopped / already stopped) or an error message ([RunControl] constants).
     */
    suspend fun forceStop(
        pkgs: List<String>,
        inspector: AppInspector,
        overlay: Boolean,
        speed: String,
        finish: String,
        isCancelled: () -> Boolean,
        onEach: (Int, String) -> Unit,
    ): Map<String, String?> = withContext(worker) {
        val out = LinkedHashMap<String, String?>()
        val labels = LabelSource.get(this@FrostAccessibilityService)
        val t = timing(speed)
        watched = SETTINGS_PACKAGES + resolveDetailsPackages()
        directDetails = resolveDirectDetails()
        val vpnApps = VpnFacts.vpnPackages(this@FrostAccessibilityService)
        val alwaysOn = VpnFacts.alwaysOnApp(this@FrostAccessibilityService)
        val startedFrom = _foreground.value
        val cover = if (overlay) withContext(Dispatchers.Main) {
            runCatching { OverlayCover(this@FrostAccessibilityService) { RunControl.cancel() }.also { it.show() } }.getOrNull()
        } else null
        this@FrostAccessibilityService.cover = cover
        automationActive = true
        var blockedStreak = 0
        var blocked = false
        var prevNames: Set<String> = emptySet()
        fastMisses = 0
        fastProven = false
        firstOfRun = true
        // Chrome / WebView last: stopping them first can make the Settings page flicker on some ROMs.
        val ordered = pkgs.sortedBy { if (it.contains("chrome") || it.contains("webview")) 1 else 0 }
        // 2.0: names / icon of the next app are read in the background while the current one is being stopped
        // (labelVariants builds a resources context per language: ~50–200 ms per app that used to sit between apps).
        val preps: List<Deferred<Prep>> = ordered.map { p ->
            async(Dispatchers.Default, start = CoroutineStart.LAZY) {
                val label = inspector.label(p)
                Prep(label, inspector.labelVariants(p) + label, if (cover != null) runCatching { packageManager.getApplicationIcon(p) }.getOrNull() else null)
            }
        }
        // 2.0: apps whose OK was pressed but whose stopped flag was not visible yet; checked again after the batch
        // (in parallel with the next apps), and opened once more only if Android still does not report them stopped.
        val pending = LinkedHashMap<String, Set<String>>()
        val runT0 = SystemClock.uptimeMillis()
        try {
            for ((i, pkg) in ordered.withIndex()) {
                when {
                    isCancelled() || cover?.cancelled == true -> { out[pkg] = RunControl.CANCELLED; RunControl.stamp(pkg); continue }
                    blocked -> { out[pkg] = RunControl.LAUNCH_BLOCKED; RunControl.stamp(pkg); continue }
                    !ScreenState.usable(this@FrostAccessibilityService) -> { out[pkg] = SCREEN_LOCKED; RunControl.stamp(pkg); continue }
                }
                onEach(i, pkg)
                preps.getOrNull(i + 1)?.start()
                val prep = preps[i].await()
                val label = prep.label
                val names = prep.names
                // Names of the previous app: its page may linger for a moment (with a greyed button — we just stopped it).
                val otherNames = prevNames.filterNot { o -> names.any { Labels.key(it) == Labels.key(o) } }.toSet()
                prevNames = names
                if (cover != null) {
                    val icon: Drawable? = prep.icon
                    // Fire and forget: the worker never waits for the main thread between two apps.
                    mainHandler.post { runCatching { cover.update(i, ordered.size, label, icon) } }
                }
                val isVpn = pkg in vpnApps
                val vpnBefore = isVpn && VpnFacts.vpnActive(this@FrostAccessibilityService)
                val cancelledNow = { isCancelled() || cover?.cancelled == true }
                // VPN apps keep the in-line verification: the VPN check right after needs the final state.
                val asyncVerify = !isVpn
                suspend fun attemptAll(): String? = if (inspector.isStopped(pkg) && !vpnBefore) { RunControl.note(pkg, RunControl.ALREADY_STOPPED); null } else Watchdog.retrying(
                    tries = 2, timeoutMs = t.attempt, isCancelled = cancelledNow,
                    noRetry = { it == RunControl.CANCELLED || it == PENDING },
                ) { attempt -> stopOnce(pkg, names, otherNames, inspector, labels, t, attempt, asyncVerify) }
                val appT0 = SystemClock.uptimeMillis()
                var r = attemptAll()
                if (r == null && vpnBefore) {
                    // App info said it had no process: the VPN that is up cannot be this app's (1.2.0).
                    val wasRunning = RunControl.noteOf(pkg).let { it == null || !(it.startsWith(RunControl.NOT_RUNNING) || it.startsWith(RunControl.ALREADY_STOPPED)) }
                    var v = vpnCheck(pkg, inspector, alwaysOn, wasRunning, retried = false)
                    if (v.retry && !cancelledNow()) {
                        // One more full try: the first confirmation may not have landed, or the app came straight back.
                        r = attemptAll()
                        v = vpnCheck(pkg, inspector, alwaysOn, wasRunning, retried = true)
                    }
                    if (r == null) { r = v.failure; v.note?.let { RunControl.addNote(pkg, it) } }
                }
                if (r == RunControl.TIMEOUT && inspector.isStopped(pkg)) r = null
                if (RunControl.noteOf(pkg) != RunControl.ALREADY_STOPPED || r != null) RunControl.took(pkg, SystemClock.uptimeMillis() - appT0)
                speedLog("app $pkg took=${SystemClock.uptimeMillis() - appT0} result=${r ?: "ok"} note=${RunControl.noteOf(pkg)}")
                if (r == PENDING) { pending[pkg] = names; out[pkg] = r; continue }
                // Not running any more (stopped now, or App info said there was nothing to stop): later runs may skip it.
                if (r == null && RunControl.noteOf(pkg) != RunControl.UNVERIFIED) IdleMemo.markIdle(this@FrostAccessibilityService, pkg)
                out[pkg] = r
                RunControl.stamp(pkg)
                if (r == RunControl.LAUNCH_BLOCKED) {
                    if (++blockedStreak >= 2) { blocked = true; _launchBlocked.value = true }
                } else {
                    blockedStreak = 0
                    if (r == null) _launchBlocked.value = false
                }
            }
            if (pending.isNotEmpty()) resolvePending(pending, out, inspector, labels, t, prevNames) { isCancelled() || cover?.cancelled == true }
            val opened = RunControl.tookAll().filterKeys { it in out }
            speedLog("run ${ordered.size} apps in ${SystemClock.uptimeMillis() - runT0} ms; opened ${opened.size}, avg ${if (opened.isEmpty()) 0 else opened.values.sum() / opened.size} ms; pending ${pending.size}")
        } finally {
            preps.forEach { it.cancel() }
            withContext(NonCancellable) {
                runCatching { finishRun(finish, startedFrom) }
                automationActive = false
                this@FrostAccessibilityService.cover = null
                if (cover != null) withContext(Dispatchers.Main) { cover.dismiss() }
            }
        }
        out
    }

    @Volatile private var cover: OverlayCover? = null
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    private class Prep(val label: String, val names: Set<String>, val icon: Drawable?)

    private fun speedLog(msg: String) { runCatching { Log.i(SPEED_TAG, msg) } }

    /**
     * 2.0 asynchronous verification: the apps whose OK was pressed but whose stopped flag was not set yet. By now the
     * flag has had the time of the next apps to show up; whatever is still not stopped is opened once more with the
     * full in-line verification (button state, dialog, [StopVerdict]), so a failure is still reported honestly.
     */
    private suspend fun resolvePending(
        pending: Map<String, Set<String>>, out: MutableMap<String, String?>, inspector: AppInspector, labels: Labels,
        t: Timing, lastNames: Set<String>, cancelled: () -> Boolean,
    ) {
        val t0 = SystemClock.uptimeMillis()
        // Cheap reads only (PackageManager, no window queries).
        while (SystemClock.uptimeMillis() - t0 < 1_200 && pending.keys.any { !inspector.isStopped(it) } && !cancelled()) delay(60)
        var prev = lastNames
        for ((pkg, names) in pending) {
            val r0 = SystemClock.uptimeMillis()
            val r: String? = when {
                inspector.isStopped(pkg) -> null
                cancelled() -> RunControl.CANCELLED
                else -> {
                    val other = prev.filterNot { o -> names.any { Labels.key(it) == Labels.key(o) } }.toSet()
                    prev = names
                    val again = Watchdog.retrying(tries = 1, timeoutMs = t.attempt, isCancelled = cancelled) { stopOnce(pkg, names, other, inspector, labels, t, 1, asyncVerify = false) }
                    RunControl.took(pkg, (RunControl.tookAll()[pkg] ?: 0L) + SystemClock.uptimeMillis() - r0)
                    if (again == RunControl.TIMEOUT && inspector.isStopped(pkg)) null else again
                }
            }
            speedLog("pending $pkg -> ${r ?: "ok"} (+${SystemClock.uptimeMillis() - r0} ms)")
            if (r == null && RunControl.noteOf(pkg) != RunControl.UNVERIFIED) IdleMemo.markIdle(this, pkg)
            out[pkg] = r
            RunControl.stamp(pkg)
        }
    }

    /** After a VPN app was stopped: did a VPN really go down, and whose was the one still up? */
    private suspend fun vpnCheck(pkg: String, inspector: AppInspector, alwaysOn: String?, wasRunning: Boolean, retried: Boolean): VpnFacts.VpnVerdict {
        // An app that was not running cannot hold the VPN: no need to wait for it to drop.
        val down = if (!wasRunning) !VpnFacts.vpnActive(this)
            else waitFor(2_500, 150) { if (!VpnFacts.vpnActive(this)) true else null } != null
        return VpnFacts.verdict(
            stopped = inspector.isStopped(pkg),
            wasRunning = wasRunning,
            vpnStillUp = !down,
            isAlwaysOn = alwaysOn?.let { it == pkg },
            retried = retried,
        )
    }

    /**
     * One attempt for one app: open App info, press Force stop, confirm, verify. null = done (a remark, if any, is in
     * [RunControl.note]); otherwise a [RunControl] reason. The decisions are [StopVerdict]'s (unit-tested).
     *
     * Step machine adapted from SD Maid SE's Stepper / AOSP·MIUI·HyperOS specs (GPL-3.0, d4rken-org): launch window →
     * window check (a Settings package + the app's identity) → node action with recovery (wait on busy "…" nodes,
     * scroll) → confirm dialog → verify; on a retry the notification shade is dismissed first.
     */
    private suspend fun stopOnce(pkg: String, names: Set<String>, otherNames: Set<String>, inspector: AppInspector, labels: Labels, t: Timing, attempt: Int, asyncVerify: Boolean = false): String? {
        val sp = SpeedMarks(pkg, attempt)
        try { return stopSteps(pkg, names, otherNames, inspector, labels, t, attempt, asyncVerify, sp).also { sp.result = it ?: "ok" } }
        finally { speedLog(sp.line()) }
    }

    /** Per-step timing of one attempt, logged as one line (tag FrostSpeed) — the E2E speed test reads it. */
    private class SpeedMarks(val pkg: String, val attempt: Int) {
        val t0 = SystemClock.uptimeMillis()
        private val marks = ArrayList<String>()
        var scans = 0; var scanMs = 0L; var fastHits = 0; var scrolls = 0; var nodes = 0
        var result = "?"
        fun mark(name: String) { marks += "$name=${SystemClock.uptimeMillis() - t0}" }
        fun line() = "step $pkg a=$attempt ${marks.joinToString(" ")} scans=$scans scanMs=$scanMs nodes=$nodes fast=$fastHits scrolls=$scrolls total=${SystemClock.uptimeMillis() - t0} -> $result"
    }

    private suspend fun stopSteps(pkg: String, names: Set<String>, otherNames: Set<String>, inspector: AppInspector, labels: Labels, t: Timing, attempt: Int, asyncVerify: Boolean, sp: SpeedMarks): String? {
        if (attempt > 0 && android.os.Build.VERSION.SDK_INT >= 31) {
            // A notification shade / heads-up left over from the first try can sit above App info.
            runCatching { performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE) }
        }
        val t0 = SystemClock.uptimeMillis()
        if (!openDetails(pkg, alternate = attempt > 0)) return RunControl.CANNOT_OPEN
        sp.mark("open")
        // 1) Did a Settings window appear at all? If not, the ROM blocked the launch (Xiaomi background pop-ups).
        // The first app of a run may have to start Settings' process (cold start: > 2.6 s on slow phones / emulators).
        val launchWait = if (firstOfRun) maxOf(t.launch, 5_000L) else t.launch
        firstOfRun = false
        val appeared = waitFor(launchWait, t.poll) {
            if (lastSettingsWindowAt > t0 || lastSettingsEventAt > t0) SystemClock.uptimeMillis() else null
        } ?: if (activePackage() in watched) SystemClock.uptimeMillis() else null // events can arrive late: ask the screen
        sp.mark("appeared")
        if (RunControl.cancelled) return RunControl.CANCELLED
        if (appeared == null) return if (inspector.isStopped(pkg)) { RunControl.note(pkg, RunControl.ALREADY_STOPPED); null } else RunControl.LAUNCH_BLOCKED
        // 2) Wait for this app's page with its Force-stop button. The page is recognised by the app's name in any of
        //    its languages; without a name match the button is accepted once the page has been stable for a moment.
        //    A page that still shows the previous app's name is ignored (its button is greyed: we just stopped it).
        var seenUnnamed = 0
        var scrolls = 0
        var last: Scan? = null
        var greyedSince = 0L
        var decided: StopVerdict.Step? = null
        var identitySince = 0L
        val scan = waitFor(t.page, t.poll) {
            val sc0 = SystemClock.uptimeMillis()
            // 2.0 fast path: the button by its view id (one query per id, answered by Settings itself) and the app's
            // name by a text query; the full walk over every node only when that does not settle it (Compose pages).
            val fast = if (fastMisses < 2) fastScan(names, pkg, labels) else null
            if (fast != null) { fastProven = true; sp.fastHits++; sp.scans++; sp.scanMs += SystemClock.uptimeMillis() - sc0; last = fast; return@waitFor fast }
            scanNodes = 0
            val s = scan(names, otherNames, pkg, labels)
            sp.scans++; sp.scanMs += SystemClock.uptimeMillis() - sc0; sp.nodes += scanNodes
            if (s == null) return@waitFor null
            last = s
            val now = SystemClock.uptimeMillis()
            val since = now - appeared
            if (s.stale) { greyedSince = 0L; return@waitFor null }
            if (s.identity && identitySince == 0L) { identitySince = now; sp.mark("page") }
            val trusted = s.find != null && (s.identity || (++seenUnnamed >= 3 && since >= 650))
            // The full walk found a button: does the fast path see it too now (it may have run before the page loaded)?
            // If not (e.g. a Compose page without view ids), stop trying it for the rest of the run.
            if (trusted && s.find is Find.Button && !fastProven && fastMisses < 2) {
                if (fastScan(names, pkg, labels) != null) fastProven = true else fastMisses++
            }
            // Scrolling waits for this app's page to be on screen (or 1.5 s for pages without the name): 1.3–2.0 counted
            // from the first Settings event, so on Android 14 the trampoline activities (deep-link homepage) made it
            // scroll a page that was still loading, and then scroll back up.
            val scrollBase = if (identitySince > 0L) now - identitySince else since - 1_500
            when {
                s.find == null -> {
                    greyedSince = 0L
                    // Busy page ("Computing…", "…"): wait instead of scrolling (SD Maid SE defaultNodeRecovery).
                    // 1.3.0 (found by the emulator tests, Android 14 SPA App info): a scroll made before the page had
                    // finished loading can leave the header with Force stop above the screen, so after three scrolls
                    // down the page is scrolled back up again.
                    if (!s.busy && scrollBase > 600L * (scrolls + 1)) {
                        sp.scrolls++
                        if (scrolls < 3) { if (scrollForward()) scrolls++ else scrolls = 3 }
                        else if (scrolls < 7) { if (scrollPage(forward = false)) scrolls++ else scrolls = 7 }
                    }
                    null
                }
                !trusted -> null
                s.find is Find.Button -> { greyedSince = 0L; s }
                else -> { // greyed
                    if (greyedSince == 0L) greyedSince = now
                    val step = StopVerdict.onButton(StopVerdict.Button.DISABLED, now - greyedSince, inspector.isStopped(pkg))
                    if (step is StopVerdict.Step.Ok) { decided = step; s } else null
                }
            }
        }
        if (scan == null) {
            if (RunControl.cancelled) return RunControl.CANCELLED
            if (inspector.isStopped(pkg)) { RunControl.note(pkg, RunControl.ALREADY_STOPPED); return null }
            // Greyed but not yet "stable" when time ran out: still nothing to stop.
            if (greyedSince > 0L) { RunControl.note(pkg, RunControl.NOT_RUNNING); return null }
            dumpScreen(RunControl.BUTTON_NOT_FOUND, pkg)
            return RunControl.BUTTON_NOT_FOUND + " · " + describeScreen(last)
        }
        (decided as? StopVerdict.Step.Ok)?.let { ok -> ok.note?.let { RunControl.note(pkg, it) }; return null }
        sp.mark("found")
        val target = scan.find as? Find.Button ?: return RunControl.BUTTON_NOT_FOUND + " · " + describeScreen(scan)
        if (!press(target)) return RunControl.CLICK_REFUSED
        sp.mark("pressed")
        val pressedT = SystemClock.uptimeMillis()
        // The page's own window is walked node by node only after a moment (MIUIX dialogs drawn inside it); before
        // that only the dialog windows and the positive button's view id are checked — the page walk is the slow part.
        val confirm = waitFor(t.confirm, t.poll) { findConfirm(labels, target, deep = SystemClock.uptimeMillis() - pressedT >= 450) }
        sp.mark("dialog")
        if (confirm == null) {
            val now = buttonState(names, otherNames, pkg, labels)
            return when (val s = StopVerdict.noDialog(inspector.isStopped(pkg), now)) {
                is StopVerdict.Step.Ok -> { s.note?.let { RunControl.note(pkg, it) }; null }
                is StopVerdict.Step.Fail -> { dumpScreen(s.reason, pkg); s.reason + " · " + describeScreen(null) }
                else -> { dumpScreen(RunControl.DIALOG_NOT_FOUND, pkg); RunControl.DIALOG_NOT_FOUND }
            }
        }
        if (!press(confirm)) return RunControl.CLICK_REFUSED
        sp.mark("ok")
        if (asyncVerify) {
            // 2.0: Android sets the stopped flag while Settings handles the OK. Read it (PackageManager only, no window
            // queries) for a moment; if it is not visible yet the app is checked again after the batch (resolvePending)
            // instead of watching this page — no waiting for the dialog to animate away.
            // (Android 14/15 emulators: the flag shows up 0.1–0.5 s after the OK; the batch does not wait for it — an
            // OK that did not land is found by resolvePending, which opens the app again with the full verification.)
            if (cheapWait(150) { inspector.isStopped(pkg) }) { sp.mark("verified"); return null }
            sp.mark("pending")
            return PENDING
        }
        // 3) Verify: the button turns disabled (every ROM) or Android's stopped flag is set. Dialog still up halfway → OK again.
        val pressedAt = SystemClock.uptimeMillis()
        var pressedAgain = false
        var outcome: StopVerdict.Step? = null
        waitFor(t.verify + 400, 50) {
            val elapsed = SystemClock.uptimeMillis() - pressedAt
            val dialog = findConfirm(labels, target)
            val step = StopVerdict.afterConfirm(
                stoppedFlag = inspector.isStopped(pkg),
                button = if (dialog == null) buttonState(names, otherNames, pkg, labels) else StopVerdict.Button.ENABLED,
                dialogVisible = dialog != null,
                elapsedMs = elapsed, verifyMs = t.verify, pressedAgain = pressedAgain,
            )
            when (step) {
                StopVerdict.Step.PressAgain -> {
                    pressedAgain = true
                    dialog?.let { c -> runCatching { c.node.performAction(AccessibilityNodeInfo.ACTION_CLICK) } }
                    null
                }
                is StopVerdict.Step.Ok, is StopVerdict.Step.Fail -> { outcome = step; true }
                else -> null
            }
        }
        return when (val o = outcome) {
            is StopVerdict.Step.Ok -> { o.note?.let { RunControl.note(pkg, it) }; null }
            is StopVerdict.Step.Fail -> o.reason
            else -> if (RunControl.cancelled) RunControl.CANCELLED else if (inspector.isStopped(pkg)) null else RunControl.DIALOG_STUCK
        }
    }

    /** The Force-stop button's state on the page right now (trusting any page of this app / an unnamed one). */
    private fun buttonState(names: Set<String>, otherNames: Set<String>, pkg: String, labels: Labels): StopVerdict.Button {
        val s = scan(names, otherNames, pkg, labels) ?: return StopVerdict.Button.MISSING
        if (s.stale) return StopVerdict.Button.MISSING
        return when (s.find) {
            null -> StopVerdict.Button.MISSING
            Find.Disabled -> StopVerdict.Button.DISABLED
            is Find.Button -> StopVerdict.Button.ENABLED
        }
    }

    /** 2.0: AOSP Settings' App-info activity, opened by component (see [openDetails]); null on other skins. */
    @Volatile private var directDetails: ComponentName? = null

    private fun resolveDirectDetails(): ComponentName? = runCatching {
        if (android.os.Build.VERSION.SDK_INT < 33) return@runCatching null
        val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
        val ai = packageManager.resolveActivity(i, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo ?: return@runCatching null
        if (ai.packageName == "com.android.settings" && ai.exported) ComponentName(ai.packageName, ai.name) else null
    }.getOrNull()

    /** Packages that answer ACTION_APPLICATION_DETAILS_SETTINGS on this phone. */
    private fun resolveDetailsPackages(): Set<String> = runCatching {
        val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
        packageManager.queryIntentActivities(i, 0).map { it.activityInfo.packageName }.toSet()
    }.getOrDefault(emptySet())

    /**
     * Launch from the accessibility service's own context: a bound accessibility service is exempt from Android's
     * background-activity-start limits. [alternate] = second try; on Xiaomi go straight to the Security app's page.
     */
    private fun openDetails(pkg: String, alternate: Boolean, miuiFirst: Boolean = false): Boolean {
        val flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NO_HISTORY or
            Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS or Intent.FLAG_ACTIVITY_NO_ANIMATION
        val candidates = buildList {
            // 2.0: on AOSP Settings 13+ an intent *with* the action from another app goes through the two-pane deep-link
            // trampoline (DeepLinkHomepageActivity → App info again): one extra activity start per app. Settings skips
            // that for an explicit intent without an action; App info reads the package from the data either way. Only
            // the first try; the retry uses the documented action intent.
            // 2.0.3 (clear cache): the Security app's App info by component, only when Android says it is exported
            if (miuiFirst && OemCompat.isXiaomi) miuiDetails(pkg)?.let { add(it) }
            if (!alternate) directDetails?.let { add(Intent().setComponent(it).setData(Uri.fromParts("package", pkg, null))) }
            if (alternate && OemCompat.isXiaomi) {
                add(Intent().setClassName("com.miui.securitycenter", "com.miui.appmanager.ApplicationsDetailsActivity")
                    .putExtra("package_name", pkg).putExtra("miui.intent.extra.PACKAGE_NAME", pkg))
            }
            add(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null)))
        }
        for (c in candidates) {
            if (runCatching { startActivity(c.addFlags(flags)); true }.getOrDefault(false)) return true
        }
        return false
    }

    private fun miuiDetails(pkg: String): Intent? = runCatching {
        val i = Intent().setClassName("com.miui.securitycenter", "com.miui.appmanager.ApplicationsDetailsActivity")
            .putExtra("package_name", pkg).putExtra("miui.intent.extra.PACKAGE_NAME", pkg)
        val ai = packageManager.resolveActivity(i, 0)?.activityInfo
        if (ai != null && ai.exported) i else null
    }.getOrNull()

    private sealed interface Find {
        data object Disabled : Find
        /** [node] is the tappable node; [tapOnly] = nothing on screen accepts ACTION_CLICK, tap its centre instead. */
        class Button(val node: AccessibilityNodeInfo, val windowId: Int, val bounds: Rect, val tapOnly: Boolean = false) : Find
    }

    /**
     * @param stale the page shows the previous app's name and not this one's (a lingering page)
     * @param busy a short "…" / "..." text is showing (the page is still computing)
     */
    private class Scan(val identity: Boolean, val find: Find?, val window: String, val texts: List<String>, val stale: Boolean = false, val busy: Boolean = false)

    /**
     * Root nodes of the Settings-like windows on screen (never FrostPro's own windows, the cover or System UI).
     * [appOnly] (force stop, 2.0): only application windows (pages and their dialogs) are asked for their root first —
     * the status / navigation bars are system windows and each root is a query to another process; system windows are
     * read only when no application window of Settings is found.
     */
    private fun roots(appOnly: Boolean = false, skipWindow: Int = -1): List<AccessibilityNodeInfo> {
        val out = ArrayList<AccessibilityNodeInfo>()
        val w = watched
        runCatching {
            val ws = windows
            for (pass in 0..1) {
                if (pass == 1 && (!appOnly || out.isNotEmpty())) break
                for (win in ws) {
                    if (win.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY || win.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) continue
                    if (appOnly && (pass == 0) != (win.type == AccessibilityWindowInfo.TYPE_APPLICATION)) continue
                    // (the root of a page window is a query that also fetches its first nodes — slow while it draws)
                    if (win.id == skipWindow) continue
                    val r = win.root ?: continue
                    if (r.packageName?.toString() in w) out += r
                }
            }
        }
        if (out.isEmpty() && skipWindow == -1) runCatching { rootInActiveWindow }.getOrNull()?.let { if (it.packageName?.toString() in w) out += it }
        return out
    }

    @Volatile private var fastMisses = 0
    @Volatile private var fastProven = false
    @Volatile private var firstOfRun = false

    /**
     * 2.0: the force-stop button found with view-id queries (AOSP View App info: button3; HyperOS Security app: the
     * action-menu label) and the app's name with text queries — each answered by Settings in one call, instead of
     * fetching the page node by node. Only an enabled, clickable Force-stop on a page that shows this app's name is
     * returned; anything else (greyed, no name, Compose pages without ids) goes to the full [scan].
     */
    private fun fastScan(names: Set<String>, pkg: String, labels: Labels): Scan? {
        for (root in roots(appOnly = true)) {
            val rootPkg = root.packageName?.toString() ?: continue
            val ids = FAST_IDS[rootPkg] ?: continue
            val cands = ids.flatMap { id -> runCatching { root.findAccessibilityNodeInfosByViewId(id) }.getOrNull().orEmpty() }
                .filter { labels.isForceStop(it.text) || labels.isForceStop(it.contentDescription) }
            if (cands.isEmpty()) continue
            val identity = names.asSequence().filter { it.length >= 2 }.take(3).any { n ->
                runCatching { root.findAccessibilityNodeInfosByText(n) }.getOrNull().orEmpty().any { node ->
                    node.text?.let { Labels.isIdentity(it, names, pkg) } == true ||
                        node.contentDescription?.let { Labels.isIdentity(it, names, pkg) } == true
                }
            }
            if (!identity) return null
            for (cand in cands) {
                if (!cand.isVisibleToUser || !cand.isEnabled) return null
                val target = resolveClickable(cand, root, labels) ?: return null
                if (!target.isEnabled) return null
                val b = Rect().also { target.getBoundsInScreen(it) }
                if (b.isEmpty) return null
                return Scan(true, Find.Button(target, target.windowId, b), lastWindow.ifBlank { rootPkg }, emptyList())
            }
        }
        return null
    }

    /** Waits for a cheap condition (PackageManager reads, no window queries). */
    private suspend fun cheapWait(timeoutMs: Long, check: () -> Boolean): Boolean {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (true) {
            if (runCatching(check).getOrDefault(false)) return true
            if (SystemClock.uptimeMillis() >= deadline || RunControl.cancelled) return false
            delay(25)
        }
    }

    private fun activePackage(): String? = runCatching { rootInActiveWindow?.packageName?.toString() }.getOrNull()

    private inline fun forEachNode(root: AccessibilityNodeInfo, limit: Int = 2500, stop: () -> Boolean = { false }, block: (AccessibilityNodeInfo) -> Unit) {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var n = 0
        while (queue.isNotEmpty() && n < limit && !stop()) {
            val node = queue.removeFirst(); n++
            block(node)
            for (i in 0 until node.childCount) node.getChild(i)?.let { queue.add(it) }
        }
    }

    /** Resource ids of Force-stop buttons seen on AOSP, MIUI / HyperOS (Security app), ColorOS, One UI… */
    private fun matchesId(n: AccessibilityNodeInfo): Boolean {
        val id = n.viewIdResourceName?.substringAfter(":id/")?.lowercase() ?: return false
        return "force_stop" in id || "forcestop" in id || "force_close" in id || id in EXACT_IDS
    }

    private val EXACT_IDS = setOf("am_detail_stop", "app_detail_stop", "btn_stop", "stop_button", "button_stop", "action_stop", "menu_stop")

    private fun clickable(n: AccessibilityNodeInfo): Boolean =
        n.isClickable || n.actionList.any { it.id == AccessibilityNodeInfo.ACTION_CLICK }

    /** One pass over the Settings windows: is the target app's page showing, and where is its Force-stop button? */
    @Volatile private var scanNodes = 0

    private fun scan(names: Set<String>, otherNames: Set<String>, pkg: String, labels: Labels): Scan? {
        val rs = roots(appOnly = true)
        if (rs.isEmpty()) return null
        var identity = false
        var other = false
        var busy = false
        var find: Find? = null
        val texts = ArrayList<String>()
        for (root in rs) {
            val byId = ArrayList<AccessibilityNodeInfo>()
            val byText = ArrayList<AccessibilityNodeInfo>()
            // 2.0: stop walking once the app's name and an enabled Force-stop label were both seen (each further node
            // can be another query to Settings); the rest of the page does not change the decision.
            var hit = false
            forEachNode(root, stop = { identity && hit }) { n ->
                scanNodes++
                val text = n.text
                if (text != null && texts.size < 8 && text.length in 1..28) texts += text.toString()
                if (!identity && (text != null && Labels.isIdentity(text, names, pkg) ||
                        n.contentDescription?.let { Labels.isIdentity(it, names, pkg) } == true)) identity = true
                if (!other && otherNames.isNotEmpty() && text != null && Labels.isIdentity(text, otherNames, "")) other = true
                if (!busy && text != null && text.length <= 30 && (text.contains("…") || text.contains("..."))) busy = true
                if (matchesId(n)) byId += n
                else if (labels.isForceStop(text) || labels.isForceStop(n.contentDescription)) byText += n
                else return@forEachNode
                if (n.isEnabled && n.isVisibleToUser) hit = true
            }
            if (find == null) for (cand in byId + byText) {
                if (!cand.isVisibleToUser) continue
                val target = resolveClickable(cand, root, labels)
                if (target == null) {
                    if (!cand.isEnabled || cand.parent?.isEnabled == false) { find = Find.Disabled; break }
                    if (containsDanger(cand, labels)) continue
                    // Nothing on screen accepts a click (custom bottom bar): tap the label's centre.
                    val b = Rect().also { cand.getBoundsInScreen(it) }
                    if (!b.isEmpty) { find = Find.Button(cand, cand.windowId, b, tapOnly = true); break }
                    continue
                }
                if (!target.isEnabled || !cand.isEnabled) { find = Find.Disabled; break }
                val b = Rect().also { target.getBoundsInScreen(it) }
                find = Find.Button(target, target.windowId, b); break
            }
        }
        return Scan(identity, find, lastWindow.ifBlank { rs.first().packageName?.toString().orEmpty() }, texts,
            stale = other && !identity, busy = busy)
    }

    /** Human-readable hint for the History when the button could not be found (helps support on new skins). */
    private fun describeScreen(s: Scan?): String {
        val win = s?.window ?: lastWindow.ifBlank { activePackage().orEmpty() }
        val parts = ArrayList<String>()
        parts += "screen ${win.ifBlank { "?" }}"
        if (s != null) {
            parts += if (s.identity) "app page recognised" else "app name not on screen"
            if (s.texts.isNotEmpty()) parts += "texts: " + s.texts.take(6).joinToString(" | ")
        }
        return parts.joinToString(" · ")
    }

    /** Scrolls the App-info list down one page (the button sits below the fold on some skins / font sizes). */
    private fun scrollForward(): Boolean = scrollPage(forward = true)

    private fun scrollPage(forward: Boolean): Boolean {
        val action = if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        for (root in roots()) {
            var target: AccessibilityNodeInfo? = null
            forEachNode(root, limit = 1500) { n ->
                if (target == null && n.isScrollable && n.isVisibleToUser) target = n
            }
            val t = target ?: continue
            if (t.performAction(action)) return true
        }
        return false
    }

    /** The tappable node for a label: itself, a clickable parent (≤ 4 up), or — Android 15+ — a clickable in its column. */
    private fun resolveClickable(node: AccessibilityNodeInfo, root: AccessibilityNodeInfo, labels: Labels): AccessibilityNodeInfo? {
        if (clickable(node)) return node.takeUnless { containsDanger(it, labels) }
        var p = node.parent
        var depth = 0
        while (p != null && depth < 4) {
            if (clickable(p)) return p.takeUnless { containsDanger(it, labels) }
            p = p.parent; depth++
        }
        val lb = Rect().also { node.getBoundsInScreen(it) }
        val cx = lb.centerX()
        var best: AccessibilityNodeInfo? = null
        var bestArea = Int.MAX_VALUE
        forEachNode(root, limit = 1500) { n ->
            if (!clickable(n)) return@forEachNode
            val b = Rect(); n.getBoundsInScreen(b)
            val sameColumn = cx in b.left..b.right
            val nearRow = b.bottom >= lb.top - lb.height() * 3 && b.top <= lb.bottom + lb.height()
            val area = b.width() * b.height()
            // 2.0.1: a hit test on the label's own column, never an order / left-right pick; the container must not
            // hold another button's label (RTL swaps the bar's order, the label's own column does not move).
            if (sameColumn && nearRow && area in 1 until bestArea && !containsDanger(n, labels) && !holdsOtherLabel(n, node, labels)) { best = n; bestArea = area }
        }
        return best
    }

    /** Does [n]'s subtree show a text other than [label] and other than a Force-stop label (another button)? */
    private fun holdsOtherLabel(n: AccessibilityNodeInfo, label: AccessibilityNodeInfo, labels: Labels): Boolean {
        var other = false
        forEachNode(n, limit = 40) { c ->
            if (c == label) return@forEachNode
            val t = c.text ?: return@forEachNode
            if (t.isNotBlank() && !labels.isForceStop(t)) other = true
        }
        return other
    }

    private fun containsDanger(n: AccessibilityNodeInfo, labels: Labels): Boolean {
        if (labels.isDanger(n.text) || labels.isDanger(n.contentDescription)) return true
        var hit = false
        forEachNode(n, limit = 60) { c -> if (labels.isDanger(c.text) || labels.isDanger(c.contentDescription)) hit = true }
        return hit
    }

    /**
     * The confirmation dialog's positive button. 1.0.1 could mistake the page's own "Force stop" label for the
     * dialog's title and press the page button again instead of the dialog's OK, then report success without
     * checking. Now: never a node overlapping the page button in its window, never a Cancel / danger button.
     */
    private fun findConfirm(labels: Labels, page: Find.Button, deep: Boolean = true): Find.Button? {
        // The dialog's own window first (small); the page's window (dialogs drawn inside it) last.
        for (root in roots(appOnly = true, skipWindow = if (deep) -1 else page.windowId).sortedBy { if (it.windowId == page.windowId) 1 else 0 }) {
            val sameWindow = root.windowId == page.windowId
            fun ok(n: AccessibilityNodeInfo): Boolean {
                if (!n.isEnabled || !n.isVisibleToUser) return false
                val b = Rect().also { n.getBoundsInScreen(it) }
                if (sameWindow && Rect.intersects(b, page.bounds)) return false
                return !labels.isCancel(n.text) && !containsDanger(n, labels)
            }
            // 1) the dialog's positive button (AOSP / MIUIX AlertDialog)
            runCatching { root.findAccessibilityNodeInfosByViewId("android:id/button1") }.getOrNull()
                ?.firstOrNull { ok(it) }?.let { return Find.Button(it, it.windowId, Rect().also(it::getBoundsInScreen)) }
            // 2) a confirm-worded button in another window, or in a window that also shows the dialog title
            if (sameWindow && !deep) continue
            var hasTitle = false
            val cands = ArrayList<AccessibilityNodeInfo>()
            forEachNode(root, limit = 1500) { n ->
                if (labels.isDialogTitle(n.text)) {
                    val b = Rect().also { n.getBoundsInScreen(it) }
                    if (!(sameWindow && Rect.intersects(b, page.bounds))) hasTitle = true
                }
                if ((labels.isConfirm(n.text) || labels.isConfirm(n.contentDescription)) && !labels.isCancel(n.text)) cands += n
            }
            if (!sameWindow || hasTitle) for (c in cands) {
                // In the page's own window only a real confirm word counts (never another "Force stop" label).
                if (sameWindow && !(labels.isConfirmWord(c.text) || labels.isConfirmWord(c.contentDescription))) continue
                val target = when {
                    clickable(c) -> c
                    c.parent?.let(::clickable) == true -> c.parent
                    else -> null
                } ?: continue
                if (!ok(target)) continue
                return Find.Button(target, target.windowId, Rect().also(target::getBoundsInScreen))
            }
        }
        return null
    }

    /** Clicks [b] (accessibility click, then its parent, then a real tap gesture at its centre). */
    private suspend fun press(b: Find.Button, parentFallback: Boolean = true): Boolean {
        if (!b.tapOnly) {
            if (runCatching { b.node.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)) return true
            // 2.0.1: the clear-cache flows resolve the node to press themselves ([CacheScreens.target] checks the subtree
            // for data wording); a blind parent click is only for force stop.
            val p = b.node.parent
            if (parentFallback && p != null && clickable(p) && runCatching { p.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)) return true
        } else if (b.node.actionList.any { it.id == AccessibilityNodeInfo.ACTION_CLICK } &&
            runCatching { b.node.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)) {
            // 1.3.1: a list row (HyperOS sheet RadioButton) that is not "clickable" but still takes ACTION_CLICK on
            // itself (AbsListView item click). Only this exact node is clicked, never a parent.
            return true
        }
        // Never tap outside the node's own window (e.g. onto the navigation bar) — SD Maid SE clickGestureAtCoords guard.
        if (!insideWindow(b.windowId, b.bounds)) return false
        return tap(b.bounds)
    }

    private fun insideWindow(windowId: Int, r: Rect): Boolean {
        if (r.isEmpty) return false
        val w = runCatching { windows.firstOrNull { it.id == windowId } }.getOrNull() ?: return true
        val wb = Rect().also { w.getBoundsInScreen(it) }
        return wb.isEmpty || wb.contains(r.centerX(), r.centerY())
    }

    private suspend fun tap(r: Rect): Boolean = if (r.isEmpty) false else tapAt(r.centerX(), r.centerY())

    /**
     * A real tap gesture at ([x], [y]). 2.0.1: while it runs, the cover lets only that point through ([OverlayCover.openHole]:
     * shields everywhere else, the cover itself invisible to input so it neither takes nor obscures the tap); 1.3.1–2.0.0
     * made the whole cover pass-through, so a finger of the user could reach the page below.
     */
    private suspend fun tapAt(x: Int, y: Int): Boolean = tapAtResult(x, y) == TapResult.DONE

    private enum class TapResult { DONE, TOUCH_CANCELLED, FAILED }

    /**
     * 2.0.2: [tapAt] that says why it failed. A real touch on the screen while a gesture is injected makes Android cancel
     * the injected gesture (onCancelled) — FrostPro then checks the screen again and only repeats the tap when nothing
     * reacted. Before the tap it waits (≤ 1.5 s) until no finger of the user is on the cover, so the hole is never opened
     * under a finger.
     */
    private suspend fun tapAtResult(x: Int, y: Int): TapResult {
        val c = cover
        if (c != null) {
            waitFor(1_500, 50) { if (!c.fingerDown) true else null }
            withContext(Dispatchers.Main) { c.openHole(x, y) }
            // window flags apply after the next layout pass: give it a few frames before the gesture
            delay(140)
            e2eWhileOpen?.let { runCatching { it() } }
        }
        try {
            val path = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
            val g = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, 60)).build()
            val done = CompletableDeferred<TapResult>()
            val sent = runCatching {
                dispatchGesture(g, object : GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) { done.complete(TapResult.DONE) }
                    override fun onCancelled(gestureDescription: GestureDescription?) { done.complete(TapResult.TOUCH_CANCELLED) }
                }, null)
            }.getOrDefault(false)
            if (!sent) return TapResult.FAILED
            return withTimeoutOrNull(1_000) { done.await() } ?: TapResult.FAILED
        } finally {
            if (c != null) withContext(NonCancellable + Dispatchers.Main) { c.closeHole() }
        }
    }

    @Volatile private var e2eWhileOpen: (() -> Unit)? = null

    /**
     * E2E only (EngineE2ETest.t10): shows the cover, runs [beforeHole] (a "user" tap that the cover must swallow), then
     * taps ([x], [y]) through the cover's one-point hole while [whileOpen] runs (a "user" tap elsewhere that the shields
     * must swallow). Returns whether the gesture completed.
     */
    suspend fun e2eShieldedTap(x: Int, y: Int, beforeHole: () -> Unit, whileOpen: () -> Unit): Boolean = withContext(worker) {
        val c = withContext(Dispatchers.Main) { OverlayCover(this@FrostAccessibilityService).also { it.show() } }
        cover = c
        try {
            delay(400)
            beforeHole()
            e2eWhileOpen = whileOpen
            tapAt(x, y)
        } finally {
            e2eWhileOpen = null
            cover = null
            withContext(NonCancellable + Dispatchers.Main) { c.dismiss() }
        }
    }

    /**
     * 2.0.2 (E2E only): shows the cover, gives [tap] the centre of its Cancel button, then [hold]; returns whether the
     * cover had cancelled after the short tap and after the hold. A tap must not cancel, a ~1 s hold must.
     */
    suspend fun e2eCoverCancel(tap: (Int, Int) -> Unit, hold: (Int, Int) -> Unit): Pair<Boolean, Boolean> = withContext(worker) {
        var cancels = 0
        val c = withContext(Dispatchers.Main) { OverlayCover(this@FrostAccessibilityService) { cancels++ }.also { it.show() } }
        try {
            delay(600)
            val (x, y) = withContext(Dispatchers.Main) { c.cancelCenter() } ?: return@withContext false to false
            tap(x, y)
            delay(1_500)
            val afterTap = c.cancelled || cancels > 0
            hold(x, y)
            delay(500)
            afterTap to (c.cancelled && cancels == 1)
        } finally {
            withContext(NonCancellable + Dispatchers.Main) { c.dismiss() }
        }
    }

    /** Polls [check] until it returns non-null, waking early on accessibility events (no fixed sleeps). */
    private suspend fun <T : Any> waitFor(timeoutMs: Long, pollMs: Long, check: () -> T?): T? {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (true) {
            if (RunControl.cancelled) return null
            runCatching(check).getOrNull()?.let { return it }
            val left = deadline - SystemClock.uptimeMillis()
            if (left <= 0) return null
            withTimeoutOrNull(minOf(pollMs, left)) { nudges.first() }
        }
    }

    /** Leave Settings and return to where the user was (FrostPro itself when the run started there). */
    private suspend fun finishRun(finish: String, startedFrom: String?) {
        if (finish == "home") { performGlobalAction(GLOBAL_ACTION_HOME); return }
        // App info runs in its own task, so BACK leaves it.
        for (i in 0 until 4) {
            val top = activePackage()
            if (top == null || top !in watched) break
            performGlobalAction(GLOBAL_ACTION_BACK)
            waitFor(700, 60) { activePackage().takeIf { it != top } }
        }
        if (startedFrom == packageName && activePackage() != packageName) {
            runCatching {
                packageManager.getLaunchIntentForPackage(packageName)
                    ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                    ?.let { startActivity(it) }
            }
        }
    }

    // ---- 1.2.0: clear cache ---------------------------------------------------------------------------------

    /**
     * Clears the cache of [pkgs] through App info, one after another (screen on and unlocked).
     *
     * Flows (adapted from SD Maid SE's AppCleaner specs, GPL-3.0, d4rken-org):
     *  - HyperOS / MIUI Security app: "Clear data" menu button → sheet → **Clear cache** → "Clear cache?" → OK;
     *  - AOSP / One UI / ColorOS / most others: "Storage & cache" → **Clear cache** (no dialog on AOSP);
     *  - a "Clear cache" button right on App info (some ROMs) → tap (→ confirm when a cache dialog appears).
     * Safety ([CacheSafety], unit-tested): only clear-cache labels are ever tapped as the action; a confirmation is
     * pressed only in a dialog that names the cache and shows no clear-data wording; anything else is cancelled.
     * Each app is verified by re-reading its cache size ([sizeOf], [CacheVerify]).
     */
    suspend fun clearCaches(
        pkgs: List<String>,
        inspector: AppInspector,
        overlay: Boolean,
        speed: String,
        finish: String,
        sizeOf: (String) -> Long?,
        isCancelled: () -> Boolean,
        onEach: (Int, String) -> Unit,
    ): Map<String, CacheResult> = withContext(worker) {
        val out = LinkedHashMap<String, CacheResult>()
        val labels = LabelSource.cache(this@FrostAccessibilityService)
        val stopLabels = LabelSource.get(this@FrostAccessibilityService)
        val t = timing(speed)
        watched = SETTINGS_PACKAGES + resolveDetailsPackages()
        val startedFrom = _foreground.value
        val runT0 = SystemClock.uptimeMillis()
        val cover = if (overlay) withContext(Dispatchers.Main) {
            runCatching { OverlayCover(this@FrostAccessibilityService) { RunControl.cancel() }.also { it.show() } }.getOrNull()
        } else null
        this@FrostAccessibilityService.cover = cover
        automationActive = true
        firstOfRun = true
        learnedSheetMethod = null
        cacheConfirmed.clear()
        var blockedStreak = 0
        var blocked = false
        var prevNames: Set<String> = emptySet()
        var safetyAborts = 0
        // 2.0.3: apps whose size did not drop right after the press: re-read together after the batch (StorageStats
        // lags — SD Maid SE #2865 saw > 10 s), never per app (2.0.2 waited up to 3 s on each of them)
        val pendingVerify = LinkedHashMap<String, Long?>()
        val worked = ArrayList<Long>()
        val cancelledNow = { isCancelled() || cover?.cancelled == true }
        try {
            for ((i, pkg) in pkgs.withIndex()) {
                when {
                    cancelledNow() -> { out[pkg] = CacheResult.Skipped(pkg, CacheText.CANCELLED); continue }
                    // two apps where the screen offered to delete data: something on this phone is unexpected, stop
                    safetyAborts >= 2 -> { out[pkg] = CacheResult.Skipped(pkg, CacheText.SAFETY_STOP); continue }
                    blocked -> { out[pkg] = CacheResult.Failed(pkg, RunControl.LAUNCH_BLOCKED); continue }
                    !ScreenState.usable(this@FrostAccessibilityService) -> { out[pkg] = CacheResult.Skipped(pkg, CacheText.SCREEN_OFF); continue }
                }
                val before = sizeOf(pkg)
                // nothing (or almost nothing) to clear: never opened — no screen, no press (2.0.3: below 256 KB too)
                if (before != null && before in 0..CacheVerify.EMPTY_BYTES) { out[pkg] = CacheResult.Cleaned(pkg, 0, CacheText.NOTHING); continue }
                if (before != null && before < CacheVerify.TINY_BYTES) { out[pkg] = CacheResult.Skipped(pkg, CacheText.TINY); continue }
                onEach(i, pkg)
                val label = inspector.label(pkg)
                val names = inspector.labelVariants(pkg) + label
                val otherNames = prevNames.filterNot { o -> names.any { Labels.key(it) == Labels.key(o) } }.toSet()
                prevNames = names
                if (cover != null) {
                    val icon: Drawable? = runCatching { packageManager.getApplicationIcon(pkg) }.getOrNull()
                    // fire and forget (2.0.3): the worker never waits for the main thread between two apps
                    mainHandler.post { runCatching { cover.update(i, pkgs.size, label, icon) } }
                }
                cacheNote.remove(pkg)
                currentPkg = pkg
                rowPressedFor = null
                val marks = CacheMarks(pkg)
                curMarks = marks
                val r = Watchdog.retrying(
                    tries = 2, timeoutMs = t.attempt + 6_000, isCancelled = cancelledNow,
                    noRetry = { it == RunControl.CANCELLED || it == CacheText.SAFETY_ABORT || it == CacheText.DIALOG_UNKNOWN || rowPressedFor == pkg },
                ) { attempt -> clearCacheOnce(pkg, names, otherNames, labels, stopLabels, inspector, t, attempt) }
                out[pkg] = when {
                    r == RunControl.CANCELLED -> CacheResult.Skipped(pkg, CacheText.CANCELLED)
                    r != null -> CacheResult.Failed(pkg, r)
                    cacheNote[pkg] == CacheText.NOTHING -> CacheResult.Cleaned(pkg, 0, CacheText.NOTHING)
                    cacheNote[pkg] == CacheText.GREYED -> CacheResult.Skipped(pkg, CacheText.GREYED)
                    cacheNote[pkg] == CacheText.MANAGE_SPACE -> CacheResult.Skipped(pkg, CacheText.MANAGE_SPACE)
                    else -> {
                        // one cheap read now; anything not clearly dropped yet is decided by the batch check below
                        when (val v = CacheVerify.verdict(before, sizeOf(pkg), final = false)) {
                            is CacheVerify.Verdict.Ok -> CacheResult.Cleaned(pkg, v.freed, v.note)
                            else -> { pendingVerify[pkg] = before; CacheResult.Failed(pkg, CacheText.NOT_VERIFIED) }
                        }
                    }
                }
                val took = marks.done(out[pkg].let { x -> when (x) { is CacheResult.Cleaned -> "ok"; is CacheResult.Failed -> if (x.pkg in pendingVerify) "pending" else x.error.take(40); is CacheResult.Skipped -> x.reason.take(30); null -> "?" } })
                worked += took
                if (r == CacheText.SAFETY_ABORT) safetyAborts++
                if (r == RunControl.LAUNCH_BLOCKED) {
                    if (++blockedStreak >= 2) { blocked = true; _launchBlocked.value = true }
                } else {
                    blockedStreak = 0
                    if (r == null) _launchBlocked.value = false
                }
            }
        } finally {
            curMarks = null
            withContext(NonCancellable) {
                runCatching { finishRun(finish, startedFrom) }
                automationActive = false
                this@FrostAccessibilityService.cover = null
                if (cover != null) withContext(Dispatchers.Main) { cover.dismiss() }
            }
        }
        val loopMs = SystemClock.uptimeMillis() - runT0
        val v0 = SystemClock.uptimeMillis()
        if (pendingVerify.isNotEmpty()) batchVerify(pendingVerify, sizeOf, out, cancelledNow)
        val verifyMs = SystemClock.uptimeMillis() - v0
        val avg = if (worked.isEmpty()) 0 else worked.sum() / worked.size
        val steps = CacheMarks.averages(cacheTimingLines.filter { it.startsWith("app ") }.takeLast(worked.size))
        cacheRunSummary = "run ${pkgs.size} apps, opened ${worked.size}, ${loopMs} ms (avg ${avg} ms per app opened)" +
            "; batch size check ${pendingVerify.size} apps in ${verifyMs} ms" + (if (steps.isNotBlank()) "; avg step marks: $steps" else "")
        speedLog("cache " + cacheRunSummary)
        out
    }

    /**
     * 2.0.3: the size check after the batch. Re-reads every app whose cache had not clearly dropped right after its press,
     * every 700 ms for up to [CacheVerify.BATCH_MS] in total (one shared budget, ends as soon as all dropped), keeping
     * each app's **smallest** reading. A confirmed press that still shows the old size is reported as such
     * ([CacheText.NOT_FREED]), never as "cleared".
     */
    private suspend fun batchVerify(pending: Map<String, Long?>, sizeOf: (String) -> Long?, out: MutableMap<String, CacheResult>, cancelled: () -> Boolean) {
        val mins = HashMap<String, Long>()
        val done = HashSet<String>()
        val t0 = SystemClock.uptimeMillis()
        while (true) {
            for ((p, b) in pending) {
                if (p in done) continue
                val a = sizeOf(p) ?: continue
                val m = minOf(mins[p] ?: a, a); mins[p] = m
                if (CacheVerify.verdict(b, m, final = false) is CacheVerify.Verdict.Ok) done += p
            }
            if (done.size == pending.size || SystemClock.uptimeMillis() - t0 >= CacheVerify.BATCH_MS || cancelled()) break
            delay(700)
        }
        for ((p, b) in pending) {
            val (ok, why) = CacheVerify.settle(b, mins[p], confirmed = p in cacheConfirmed)
            out[p] = if (ok != null) CacheResult.Cleaned(p, ok.freed, ok.note) else CacheResult.Failed(p, why ?: CacheText.NOT_VERIFIED)
            cacheTimingLines.add("verify $p before=${b ?: -1} min=${mins[p] ?: -1} confirmed=${p in cacheConfirmed} -> ${if (ok != null) "ok" else why}")
        }
        while (cacheTimingLines.size > TIMING_KEEP) cacheTimingLines.removeFirst()
    }

    /** Remarks of the current clear (e.g. "no cache to clear"), per package. */
    private val cacheNote = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** 2.0.3: apps whose cache action was pressed **and** confirmed on screen in this run. */
    private val cacheConfirmed = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /** 2.0.3: the sheet press that worked on the previous app of this run (see [SheetSession] startWith). */
    @Volatile private var learnedSheetMethod: SheetSession.Method? = null

    /** 2.0.3: per-step timing of one app (log export: "Clear cache timings"). */
    private class CacheMarks(val pkg: String) {
        val t0 = SystemClock.uptimeMillis()
        private val marks = ArrayList<Pair<String, Long>>()
        fun mark(name: String) { marks += name to (SystemClock.uptimeMillis() - t0) }
        fun done(result: String): Long {
            val total = SystemClock.uptimeMillis() - t0
            cacheTimingLines.add("app $pkg " + marks.joinToString(" ") { "${it.first}=${it.second}" } + " total=$total -> $result")
            while (cacheTimingLines.size > TIMING_KEEP) cacheTimingLines.removeFirst()
            return total
        }
        companion object {
            /** Average of each mark over [lines] (the "app …" lines), e.g. "open=40 appeared=310 page=520 …". */
            fun averages(lines: List<String>): String {
                val sums = LinkedHashMap<String, Pair<Long, Int>>()
                for (l in lines) if (l.startsWith("app ")) for (tok in l.split(' ')) {
                    val k = tok.substringBefore('=', ""); val v = tok.substringAfter('=', "").toLongOrNull() ?: continue
                    if (k.isEmpty()) continue
                    val (s, n) = sums[k] ?: (0L to 0); sums[k] = (s + v) to (n + 1)
                }
                return sums.entries.joinToString(" ") { "${it.key}=${it.value.first / it.value.second}(${it.value.second})" }
            }
        }
    }

    @Volatile private var curMarks: CacheMarks? = null
    private fun mark(name: String) { curMarks?.mark(name) }

    /** Settings-like windows as [UiWindow]s for the pure screen readers ([CacheScreens]). */
    private fun uiWindows(): List<UiWindow> = roots().map { UiWindow(A11yNode(it), it.packageName?.toString()) }

    private fun CacheScreens.Target.toFind(): Find.Button =
        Find.Button((node as A11yNode).raw, node.windowId, box.toRect(), tapOnly)

    private fun cachePage(names: Set<String>, otherNames: Set<String>, pkg: String, l: CacheLabels): CacheScreens.Page? =
        CacheScreens.page(uiWindows(), names, otherNames, pkg, l)

    /** One try for one app: open App info, find the cache action, press it, confirm only a cache dialog. */
    private suspend fun clearCacheOnce(
        pkg: String, names: Set<String>, otherNames: Set<String>, l: CacheLabels, stopLabels: Labels, inspector: AppInspector, t: Timing, attempt: Int,
    ): String? {
        if (attempt > 0 && android.os.Build.VERSION.SDK_INT >= 31) runCatching { performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE) }
        val t0 = SystemClock.uptimeMillis()
        // 2.0.3: on HyperOS / MIUI the first try opens the Security app's App info directly (the page with "Clear data"),
        // skipping Settings' trampoline activity; the retry uses the documented intent.
        if (!openDetails(pkg, alternate = attempt > 0, miuiFirst = attempt == 0)) return RunControl.CANNOT_OPEN
        mark("open")
        val launchWait = if (firstOfRun) maxOf(t.launch, 5_000L) else t.launch
        firstOfRun = false
        val appeared = waitFor(launchWait, t.poll) {
            if (lastSettingsWindowAt > t0 || lastSettingsEventAt > t0) SystemClock.uptimeMillis() else null
        } ?: if (activePackage() in watched) SystemClock.uptimeMillis() else null
        mark("appeared")
        if (RunControl.cancelled) return RunControl.CANCELLED
        if (appeared == null) return RunControl.LAUNCH_BLOCKED
        var last: CacheScreens.Page? = null
        suspend fun findPage(): CacheScreens.Page? {
            var seenUnnamed = 0
            var scrolls = 0
            val from = SystemClock.uptimeMillis()
            return waitFor(t.page + 1_500, t.poll) {
                val s = cachePage(names, otherNames, pkg, l) ?: return@waitFor null
                last = s
                val since = SystemClock.uptimeMillis() - from
                if (s.stale) return@waitFor null
                val trusted = s.identity || (++seenUnnamed >= 3 && since >= 650)
                when {
                    !trusted -> null
                    CacheScreens.acceptable(s, since) -> s
                    s.actionable -> null // HyperOS: the Storage row is there but the "Clear data" menu not yet (2.0.3)
                    else -> {
                        if (!s.busy && scrolls < 3 && since > 600L * (scrolls + 1)) { if (scrollForward()) scrolls++ else scrolls = 3 }
                        null
                    }
                }
            }
        }
        var page = findPage()
        if (RunControl.cancelled) return RunControl.CANCELLED
        if (page != null) mark("page")
        // 2.0.3: a running app can write its cache again right after the clear: force-stop it first, on the same page.
        // Only when Android does not already list it as stopped AND the page's own Force-stop button is enabled (a greyed
        // button = no process: nothing to do, no wait). Same safe press + confirm as FrostPro's force stop.
        if (page != null && !inspector.isStopped(pkg) && stopBeforeClear(pkg, stopLabels, inspector)) {
            mark("stopped")
            page = findPage() ?: page
        }
        val p = page ?: return (CacheText.STORAGE_NOT_FOUND + " · " + describeCache(last)).also { dumpScreen(CacheText.STORAGE_NOT_FOUND, pkg) }
        val r = when {
            // an exact "Clear cache" button on the page is always preferred over HyperOS's "Clear data" menu
            p.direct != null -> {
                if (!press(p.direct.toFind(), parentFallback = false)) RunControl.CLICK_REFUSED
                else { mark("pressed"); optionalConfirm(l, t).also { if (it == null) cacheConfirmed.add(pkg) } }
            }
            p.opener != null -> sheetFlow(pkg, p.opener.toFind(), l, t)
            p.manageSpaceOnly -> { cacheNote[pkg] = CacheText.MANAGE_SPACE; null }
            p.directDisabled -> { cacheNote[pkg] = CacheText.NOTHING; null }
            // only a greyed "Clear data" menu and no other way in: nothing can be cleared here, skip at once
            p.openerDisabled && p.storage == null -> { cacheNote[pkg] = CacheText.GREYED; null }
            p.storage != null -> storageFlow(pkg, p.storage.toFind(), l, t)
            else -> CacheText.STORAGE_NOT_FOUND
        }
        mark("done")
        if (r != null && r != RunControl.CANCELLED && lastDumpAt < t0) dumpScreen(r, pkg)
        return r
    }

    /**
     * 2.0.3: force-stops the app from its App-info page before its cache is cleared. Reads the page's Force-stop
     * button once (by id on AOSP / HyperOS, [fastScan]); enabled → press, confirm only the real "Force stop?" dialog
     * ([findConfirm]: never a Cancel / data button, never the page button itself), wait ≤ 0.8 s for Android's stopped
     * flag. Best effort: a failure here never stops the clear. true = it was stopped now.
     */
    private suspend fun stopBeforeClear(pkg: String, labels: Labels, inspector: AppInspector): Boolean {
        val names = setOf(inspector.label(pkg))
        val btn = (fastScan(names + inspector.labelVariants(pkg), pkg, labels)?.find as? Find.Button) ?: return false
        if (!press(btn)) return false
        val c = waitFor(1_500, 40) { findConfirm(labels, btn, deep = true) } ?: return inspector.isStopped(pkg)
        if (!press(c)) return false
        cheapWait(800) { inspector.isStopped(pkg) }
        // let the dialog go before the cache page is read again
        waitFor(700, 40) { if (findConfirm(labels, btn, deep = false) == null) true else null }
        return true
    }

    /**
     * 1.3.1: privacy-safe node dump of what is on screen right now ([NodeDump]), kept for the log export, so a step
     * that failed on a real phone can be fixed from the next log. Never throws.
     */
    @Volatile private var lastDumpAt = 0L

    private fun dumpScreen(reason: String, pkg: String?) {
        lastDumpAt = SystemClock.uptimeMillis()
        runCatching {
            val others = runCatching {
                windows.filter { w -> w.root?.packageName?.toString() !in watched }.map { w ->
                    (w.root?.packageName?.toString() ?: "?") + "/" + w.type + if (w.isActive) "*" else ""
                }
            }.getOrDefault(emptyList())
            A11yDiag.record(this, NodeDump.format(reason, pkg, uiWindows(), others))
        }
    }

    /**
     * HyperOS / MIUI: the "Clear data" menu opens a sheet (Clear all data / Clear cache / Cancel); only the row whose own
     * text is exactly "Clear cache" is pressed ([CacheSafety.sheet]). A sheet with only data rows, or no clear-cache row
     * before the deadline → its Cancel / BACK, nothing else is ever pressed.
     *
     * 2.0.1 (real HyperOS 2 log: the row was found and "clicked", but the sheet stayed open): the sheet slides in with an
     * animation and 2.0.0 clicked the row on the first scan and took ACTION_CLICK's "true" for success, so it never tried
     * anything else. Now: wait until the row's bounds stop moving, then try, each time on a **fresh** scan and each time
     * waiting (event-driven) for the sheet to react — (1) ACTION_CLICK on the row itself, (2) ACTION_CLICK on its nearest
     * clickable ancestor that holds no data wording, (3) a tap gesture at the row's own centre ([CacheScreens.safeTapPoint]:
     * never when the row overlaps a data-labelled node) with the cover letting only that point through.
     */
    private suspend fun sheetFlow(pkg: String, opener: Find.Button, l: CacheLabels, t: Timing): String? {
        if (!press(opener, parentFallback = false)) return RunControl.CLICK_REFUSED
        mark("opener")
        var allDataSeenAt = 0L
        var sawRows = false
        var manageSpace = false
        val pressedAt = SystemClock.uptimeMillis()
        val first = waitFor(t.confirm + 1_500, t.poll) {
            // 1.3.1: "Clear data" of an app with its own storage screen (android:manageSpaceActivity) can open that
            // app instead of a sheet. Leave it at once, press nothing there.
            val top = activePackage()
            if (top == pkg && SystemClock.uptimeMillis() - pressedAt > 300) { manageSpace = true; return@waitFor SheetWait.NoCache }
            // 2.0.2: HyperOS can go straight to "Clear cache?" (title exactly cache wording): the session confirms it
            if (CacheScreens.dialogs(uiWindows(), l).any { it.isCacheConfirm }) return@waitFor SheetWait.CacheDialog
            when (val d = CacheScreens.sheet(uiWindows(), opener.windowId, l)) {
                is CacheScreens.SheetScan.Pick -> SheetWait.Row(d)
                CacheScreens.SheetScan.ManageSpace -> { manageSpace = true; SheetWait.NoCache }
                CacheScreens.SheetScan.OnlyData -> {
                    sawRows = true
                    // The sheet / dialog offers only "Clear all data": this app has no cache. Never pressed.
                    if (allDataSeenAt == 0L) allDataSeenAt = SystemClock.uptimeMillis()
                    if (SystemClock.uptimeMillis() - allDataSeenAt > 900) SheetWait.NoCache else null
                }
                CacheScreens.SheetScan.Wait -> null
            }
        }
        if (RunControl.cancelled) { backOut(l); return RunControl.CANCELLED }
        if (first == null || first == SheetWait.NoCache) {
            if (first == null) dumpScreen(CacheText.OPTION_NOT_FOUND + " (sheet)", pkg)
            backOut(l)
            if (manageSpace) { cacheNote[pkg] = CacheText.MANAGE_SPACE; return null }
            return if (first == SheetWait.NoCache) { markNothing(); null }
            else CacheText.OPTION_NOT_FOUND + if (sawRows) " · the sheet showed no Clear cache row" else " · no sheet appeared after Clear data"
        }
        // 2.0.2: one state machine for sheet → "Clear cache?" → OK ([SheetSession], unit-tested with the real dumps)
        mark("sheet")
        val session = SheetSession(l, opener.windowId, t.confirm, SystemClock.uptimeMillis(), startWith = learnedSheetMethod)
        val guardUntil = SystemClock.uptimeMillis() + SESSION_CAP_MS
        try {
            while (true) {
                if (RunControl.cancelled) { backOut(l); return RunControl.CANCELLED }
                if (session.rowPresses > 0) rowPressedFor = pkg
                if (SystemClock.uptimeMillis() > guardUntil) {
                    // never expected (every phase of the session has its own time limit): leave, press nothing more
                    dumpScreen(CacheText.DIALOG_UNKNOWN + " · session cap (${session.trace})", pkg); backOut(l)
                    return CacheText.DIALOG_UNKNOWN
                }
                when (val st = session.next(uiWindows(), SystemClock.uptimeMillis())) {
                    SheetSession.Step.Wait -> withTimeoutOrNull(40) { nudges.first() }
                    is SheetSession.Step.PressRow -> {
                        var touchCancelled = false
                        val sent = when (st.method) {
                            SheetSession.Method.CLICK_ROW -> (st.row as? A11yNode)?.raw?.let { r -> runCatching { r.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false) } ?: false
                            SheetSession.Method.CLICK_ANCESTOR -> (st.ancestor as? A11yNode)?.raw?.let { a -> runCatching { a.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false) } ?: false
                            SheetSession.Method.GESTURE -> {
                                val pt = st.point
                                if (pt == null || !insideWindow(st.row.windowId, Rect(pt.first, pt.second, pt.first + 1, pt.second + 1))) false
                                else when (tapAtResult(pt.first, pt.second)) {
                                    TapResult.DONE -> true
                                    TapResult.TOUCH_CANCELLED -> { touchCancelled = true; false }
                                    TapResult.FAILED -> false
                                }
                            }
                        }
                        session.rowPressed(st.method, sent, touchCancelled, SystemClock.uptimeMillis())
                    }
                    is SheetSession.Step.PressOk -> {
                        // by ACTION_CLICK on the button found by id / exact word; never a position
                        val raw = (st.button as? A11yNode)?.raw
                        val sent = raw != null && runCatching { raw.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)
                        session.okPressed(sent, SystemClock.uptimeMillis())
                    }
                    is SheetSession.Step.Finish -> {
                        lastCacheTrace = session.trace.toString()
                        curMarks?.let { m ->
                            if (session.settledAt >= 0) m.mark("settled+${session.settledAt}")
                            if (session.pressedAt >= 0) m.mark("row+${session.pressedAt}")
                            if (session.dialogAt >= 0) m.mark("dialog+${session.dialogAt}")
                            if (session.okAt >= 0) m.mark("ok+${session.okAt}")
                        }
                        session.workedMethod?.let { learnedSheetMethod = it }
                        return when (st.result) {
                            SheetSession.Result.CONFIRMED -> { cacheConfirmed.add(pkg); null }
                            SheetSession.Result.NO_DIALOG -> null // nothing more pressed; the size check decides
                            SheetSession.Result.ROW_DID_NOT_RESPOND -> {
                                dumpScreen("sheet row did not react (${session.trace})", pkg); backOut(l)
                                CacheText.OPTION_NOT_FOUND + " · the Clear cache row did not respond"
                            }
                            SheetSession.Result.SAFETY_ABORT -> {
                                dumpScreen(CacheText.SAFETY_ABORT + " (${session.trace})", pkg); backOut(l)
                                CacheText.SAFETY_ABORT
                            }
                            SheetSession.Result.DIALOG_UNKNOWN -> {
                                dumpScreen(CacheText.DIALOG_UNKNOWN + " (${session.trace})", pkg); if (st.backOut) backOut(l)
                                CacheText.DIALOG_UNKNOWN
                            }
                        }
                    }
                }
            }
        } finally {
            lastCacheTrace = session.trace.toString()
        }
    }

    /**
     * 2.0.2: the app whose "Clear cache" row was pressed in this attempt. A retry of the same app (a timeout) then never
     * presses the row a second time — on the user's phone 2.0.1 pressed every app's row twice.
     */
    @Volatile private var rowPressedFor: String? = null
    private val SESSION_CAP_MS = 20_000L

    private sealed interface SheetWait {
        class Row(val pick: CacheScreens.SheetScan.Pick) : SheetWait
        data object NoCache : SheetWait
        data object CacheDialog : SheetWait
    }

    /** The last clear-cache sheet trace (which press worked), shown in screen dumps. */
    @Volatile var lastCacheTrace: String = ""
        private set

    @Volatile private var currentPkg: String? = null
    private fun markNothing() { currentPkg?.let { cacheNote[it] = CacheText.NOTHING } }

    /** AOSP and most skins: open the app's storage page and press its "Clear cache" button. */
    private suspend fun storageFlow(pkg: String, entry: Find.Button, l: CacheLabels, t: Timing): String? {
        storageOpener = null
        if (!press(entry)) return RunControl.CLICK_REFUSED
        mark("storage")
        var disabledSince = 0L
        val openedAt = SystemClock.uptimeMillis()
        var scrolls = 0
        val btn = waitFor(t.page, t.poll) {
            when (val b = CacheScreens.storageButton(uiWindows(), l)) {
                is CacheScreens.StorageScan.Found -> b.target.toFind()
                // 2.0.3: HyperOS's storage page: only its "Clear data" menu → the same sheet flow as on App info
                is CacheScreens.StorageScan.Opener -> { storageOpener = b.target.toFind(); NO_CACHE_MARK }
                CacheScreens.StorageScan.Disabled -> {
                    // AOSP greys "Clear cache" when there is none (re-checked: the size is computed asynchronously).
                    if (disabledSince == 0L) disabledSince = SystemClock.uptimeMillis()
                    if (SystemClock.uptimeMillis() - disabledSince > 1_200) NO_CACHE_MARK else null
                }
                CacheScreens.StorageScan.Missing -> {
                    // the button can sit below the fold (large fonts): scroll a little after a moment
                    if (scrolls < 2 && SystemClock.uptimeMillis() - openedAt > 1_200L * (scrolls + 1)) { if (scrollForward()) scrolls++ else scrolls = 2 }
                    null
                }
            }
        }
        if (RunControl.cancelled) return RunControl.CANCELLED
        storageOpener?.let { o -> storageOpener = null; return sheetFlow(pkg, o, l, t) }
        if (btn === NO_CACHE_MARK) { cacheNote[pkg] = CacheText.NOTHING; return null }
        val b = btn ?: return (CacheText.OPTION_NOT_FOUND + " · " + describeCache(null)).also { dumpScreen(CacheText.OPTION_NOT_FOUND + " (storage page)", pkg) }
        if (!press(b, parentFallback = false)) return RunControl.CLICK_REFUSED
        mark("pressed")
        return optionalConfirm(l, t).also { if (it == null) cacheConfirmed.add(pkg) }
    }

    @Volatile private var storageOpener: Find.Button? = null

    /** After a direct "Clear cache" press some skins ask "Clear cache?": confirm it (only if it is a cache dialog). */
    private suspend fun optionalConfirm(l: CacheLabels, t: Timing): String? = confirmCache(l, t, required = false, sheet = false)

    /**
     * Waits (event-driven) for a confirmation dialog. SAFE (names the cache, no data wording; after the HyperOS sheet its
     * **title** must be exactly cache wording) → press its positive button, found by id (`…:id/button1`) or exact confirm
     * word only — never by position (Persian / RTL swaps Cancel and OK on screen). UNSAFE → cancelled at once, the app
     * aborted; unknown → cancelled at the deadline. [required] = the flow always shows a dialog (HyperOS); otherwise no
     * dialog within a short time simply means "done". The HyperOS sheet itself (it still lists "Clear cache" while it
     * animates away) is never pressed here: it is waited out.
     */
    private suspend fun confirmCache(l: CacheLabels, t: Timing, required: Boolean, sheet: Boolean): String? {
        val wait = if (required) t.confirm + 3_000 else 1_200L
        var verdict = CacheSafety.DialogAction.WAIT
        var sawDialog = false
        var abort = false
        var lastWasSheet = false
        var lastTitle: String? = null
        val button = waitFor(wait, t.poll) {
            val d = CacheScreens.dialog(uiWindows(), l) ?: return@waitFor null
            lastWasSheet = d.cacheRow && d.action == CacheSafety.DialogAction.CANCEL
            if (lastWasSheet && sheet) return@waitFor null // the sheet animating away: wait, press nothing
            sawDialog = true
            verdict = d.action
            lastTitle = d.title
            when (d.action) {
                CacheSafety.DialogAction.CONFIRM -> if (sheet && !d.cacheTitle) null else d.positive?.toFind()
                CacheSafety.DialogAction.CANCEL -> { abort = true; NO_CACHE_MARK }
                CacheSafety.DialogAction.WAIT -> null
            }
        }
        if (abort) { dumpScreen(CacheText.SAFETY_ABORT, currentPkg); backOut(l); return CacheText.SAFETY_ABORT }
        if (RunControl.cancelled) { if (sawDialog || lastWasSheet) backOut(l); return RunControl.CANCELLED }
        if (button == null) {
            if (sawDialog || required) dumpScreen("confirm step: " + (if (lastWasSheet) "sheet still open" else verdict.name.lowercase()) +
                (lastTitle?.let { " · title " + it.take(32) } ?: "") + (if (sheet) " ($lastCacheTrace)" else ""), currentPkg)
            if (!sawDialog) {
                if (lastWasSheet) { backOut(l); return CacheText.OPTION_NOT_FOUND + " · the Clear cache row did not respond" }
                // the sheet closed but no "Clear cache?" came: nothing more is pressed; the size check decides
                return null
            }
            backOut(l)
            return if (verdict == CacheSafety.DialogAction.CANCEL) CacheText.SAFETY_ABORT else CacheText.DIALOG_UNKNOWN
        }
        // last look right before the press: the dialog must still be the same safe cache dialog
        val again = CacheScreens.dialog(uiWindows(), l)
        if (again == null || again.action != CacheSafety.DialogAction.CONFIRM || (sheet && !again.cacheTitle)) { backOut(l); return CacheText.SAFETY_ABORT }
        if (!press(button, parentFallback = false)) { backOut(l); return RunControl.CLICK_REFUSED }
        // the dialog closes (or the button greys); a few hundred ms is enough before the size check
        waitFor(1_500, t.poll) { if (CacheScreens.dialog(uiWindows(), l) == null) true else null }
        return null
    }

    /** Leave a sheet / dialog without confirming: its Cancel button, else BACK. */
    private suspend fun backOut(l: CacheLabels) {
        val c = (CacheScreens.cancelButton(uiWindows(), l) as? A11yNode)?.raw
        if (c == null || !runCatching { c.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)) performGlobalAction(GLOBAL_ACTION_BACK)
        delay(250)
    }

    private fun describeCache(s: CacheScreens.Page?): String {
        val win = s?.window ?: lastWindow.ifBlank { activePackage().orEmpty() }
        val parts = arrayListOf("screen ${win.ifBlank { "?" }}")
        if (s != null) {
            parts += if (s.identity) "app page recognised" else "app name not on screen"
            if (s.texts.isNotEmpty()) parts += "texts: " + s.texts.take(6).joinToString(" | ")
        }
        return parts.joinToString(" · ")
    }

    @Suppress("DEPRECATION")
    private val NO_CACHE_MARK: Find.Button by lazy { Find.Button(AccessibilityNodeInfo.obtain(), -1, Rect(), tapOnly = true) }

    private val SCREEN_LOCKED get() = com.milad.frostpro.engine.StopEngine.SCREEN_LOCKED
}

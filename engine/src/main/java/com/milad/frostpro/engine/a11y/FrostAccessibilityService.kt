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
import android.os.SystemClock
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
        fun isEnabledButNotRunning(context: Context): Boolean = instance == null && isEnabled(context)

        /** 1.3.0: the last apps that came to the front, newest first (no System UI / keyboard). */
        private val recent = java.util.concurrent.CopyOnWriteArrayList<String>()
        fun recentForeground(): List<String> = recent.toList()
        internal fun pushRecent(pkg: String) {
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
        // 1.3.0: the user has set Accessibility up at least once, so self-heal may switch it back on later.
        runCatching {
            val st = com.milad.frostpro.data.FrostData.get(this).settings
            if (!st.a11yEverOn.value) st.a11yEverOn.value = true
        }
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
            com.milad.frostpro.engine.RestartWatch.opened(pkg)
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
        else -> Timing(3_000, 4_500, 2_000, 1_800, 90, 10_000)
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
        try {
            // Chrome / WebView last: stopping them first can make the Settings page flicker on some ROMs.
            val ordered = pkgs.sortedBy { if (it.contains("chrome") || it.contains("webview")) 1 else 0 }
            for ((i, pkg) in ordered.withIndex()) {
                when {
                    isCancelled() || cover?.cancelled == true -> { out[pkg] = RunControl.CANCELLED; RunControl.stamp(pkg); continue }
                    blocked -> { out[pkg] = RunControl.LAUNCH_BLOCKED; RunControl.stamp(pkg); continue }
                    !ScreenState.usable(this@FrostAccessibilityService) -> { out[pkg] = SCREEN_LOCKED; RunControl.stamp(pkg); continue }
                }
                onEach(i, pkg)
                val label = inspector.label(pkg)
                val names = inspector.labelVariants(pkg) + label
                // Names of the previous app: its page may linger for a moment (with a greyed button — we just stopped it).
                val otherNames = prevNames.filterNot { o -> names.any { Labels.key(it) == Labels.key(o) } }.toSet()
                prevNames = names
                if (cover != null) {
                    val icon: Drawable? = runCatching { packageManager.getApplicationIcon(pkg) }.getOrNull()
                    withContext(Dispatchers.Main) { cover.update(i, ordered.size, label, icon) }
                }
                val isVpn = pkg in vpnApps
                val vpnBefore = isVpn && VpnFacts.vpnActive(this@FrostAccessibilityService)
                val cancelledNow = { isCancelled() || cover?.cancelled == true }
                suspend fun attemptAll(): String? = if (inspector.isStopped(pkg) && !vpnBefore) { RunControl.note(pkg, RunControl.ALREADY_STOPPED); null } else Watchdog.retrying(
                    tries = 2, timeoutMs = t.attempt, isCancelled = cancelledNow,
                    noRetry = { it == RunControl.CANCELLED },
                ) { attempt -> stopOnce(pkg, names, otherNames, inspector, labels, t, attempt) }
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
        } finally {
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
    private suspend fun stopOnce(pkg: String, names: Set<String>, otherNames: Set<String>, inspector: AppInspector, labels: Labels, t: Timing, attempt: Int): String? {
        if (attempt > 0 && android.os.Build.VERSION.SDK_INT >= 31) {
            // A notification shade / heads-up left over from the first try can sit above App info.
            runCatching { performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE) }
        }
        val t0 = SystemClock.uptimeMillis()
        if (!openDetails(pkg, alternate = attempt > 0)) return RunControl.CANNOT_OPEN
        // 1) Did a Settings window appear at all? If not, the ROM blocked the launch (Xiaomi background pop-ups).
        val appeared = waitFor(t.launch, t.poll) {
            if (lastSettingsWindowAt > t0 || lastSettingsEventAt > t0) SystemClock.uptimeMillis() else null
        }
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
        val scan = waitFor(t.page, t.poll) {
            val s = scan(names, otherNames, pkg, labels) ?: return@waitFor null
            last = s
            val now = SystemClock.uptimeMillis()
            val since = now - appeared
            if (s.stale) { greyedSince = 0L; return@waitFor null }
            val trusted = s.find != null && (s.identity || (++seenUnnamed >= 3 && since >= 900))
            when {
                s.find == null -> {
                    greyedSince = 0L
                    // Busy page ("Computing…", "…"): wait instead of scrolling (SD Maid SE defaultNodeRecovery).
                    if (!s.busy && scrolls < 3 && since > 600L * (scrolls + 1)) { if (scrollForward()) scrolls++ else scrolls = 3 }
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
            return RunControl.BUTTON_NOT_FOUND + " · " + describeScreen(last)
        }
        (decided as? StopVerdict.Step.Ok)?.let { ok -> ok.note?.let { RunControl.note(pkg, it) }; return null }
        val target = scan.find as? Find.Button ?: return RunControl.BUTTON_NOT_FOUND + " · " + describeScreen(scan)
        if (!press(target)) return RunControl.CLICK_REFUSED
        val confirm = waitFor(t.confirm, t.poll) { findConfirm(labels, target) }
        if (confirm == null) {
            val now = buttonState(names, otherNames, pkg, labels)
            return when (val s = StopVerdict.noDialog(inspector.isStopped(pkg), now)) {
                is StopVerdict.Step.Ok -> { s.note?.let { RunControl.note(pkg, it) }; null }
                is StopVerdict.Step.Fail -> s.reason + " · " + describeScreen(null)
                else -> RunControl.DIALOG_NOT_FOUND
            }
        }
        if (!press(confirm)) return RunControl.CLICK_REFUSED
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

    /** Packages that answer ACTION_APPLICATION_DETAILS_SETTINGS on this phone. */
    private fun resolveDetailsPackages(): Set<String> = runCatching {
        val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
        packageManager.queryIntentActivities(i, 0).map { it.activityInfo.packageName }.toSet()
    }.getOrDefault(emptySet())

    /**
     * Launch from the accessibility service's own context: a bound accessibility service is exempt from Android's
     * background-activity-start limits. [alternate] = second try; on Xiaomi go straight to the Security app's page.
     */
    private fun openDetails(pkg: String, alternate: Boolean): Boolean {
        val flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NO_HISTORY or
            Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS or Intent.FLAG_ACTIVITY_NO_ANIMATION
        val candidates = buildList {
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

    /** Root nodes of the Settings-like windows on screen (never FrostPro's own windows, the cover or System UI). */
    private fun roots(): List<AccessibilityNodeInfo> {
        val out = ArrayList<AccessibilityNodeInfo>()
        val w = watched
        runCatching {
            for (win in windows) {
                if (win.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY || win.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) continue
                val r = win.root ?: continue
                if (r.packageName?.toString() in w) out += r
            }
        }
        if (out.isEmpty()) runCatching { rootInActiveWindow }.getOrNull()?.let { if (it.packageName?.toString() in w) out += it }
        return out
    }

    private fun activePackage(): String? = runCatching { rootInActiveWindow?.packageName?.toString() }.getOrNull()

    private inline fun forEachNode(root: AccessibilityNodeInfo, limit: Int = 2500, block: (AccessibilityNodeInfo) -> Unit) {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var n = 0
        while (queue.isNotEmpty() && n < limit) {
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
    private fun scan(names: Set<String>, otherNames: Set<String>, pkg: String, labels: Labels): Scan? {
        val rs = roots()
        if (rs.isEmpty()) return null
        var identity = false
        var other = false
        var busy = false
        var find: Find? = null
        val texts = ArrayList<String>()
        for (root in rs) {
            val byId = ArrayList<AccessibilityNodeInfo>()
            val byText = ArrayList<AccessibilityNodeInfo>()
            forEachNode(root) { n ->
                val text = n.text
                if (text != null && texts.size < 8 && text.length in 1..28) texts += text.toString()
                if (!identity && (text != null && Labels.isIdentity(text, names, pkg) ||
                        n.contentDescription?.let { Labels.isIdentity(it, names, pkg) } == true)) identity = true
                if (!other && otherNames.isNotEmpty() && text != null && Labels.isIdentity(text, otherNames, "")) other = true
                if (!busy && text != null && text.length <= 30 && (text.contains("…") || text.contains("..."))) busy = true
                if (matchesId(n)) byId += n
                else if (labels.isForceStop(text) || labels.isForceStop(n.contentDescription)) byText += n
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
    private fun scrollForward(): Boolean {
        for (root in roots()) {
            var target: AccessibilityNodeInfo? = null
            forEachNode(root, limit = 1500) { n ->
                if (target == null && n.isScrollable && n.isVisibleToUser) target = n
            }
            val t = target ?: continue
            if (t.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) return true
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
            if (sameColumn && nearRow && area in 1 until bestArea && !containsDanger(n, labels)) { best = n; bestArea = area }
        }
        return best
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
    private fun findConfirm(labels: Labels, page: Find.Button): Find.Button? {
        for (root in roots()) {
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
    private suspend fun press(b: Find.Button): Boolean {
        if (!b.tapOnly) {
            if (runCatching { b.node.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)) return true
            val p = b.node.parent
            if (p != null && clickable(p) && runCatching { p.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)) return true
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

    private suspend fun tap(r: Rect): Boolean {
        if (r.isEmpty) return false
        val c = cover
        if (c != null) withContext(Dispatchers.Main) { c.passThrough(true) }
        try {
            val path = Path().apply { moveTo(r.exactCenterX(), r.exactCenterY()) }
            val g = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, 60)).build()
            val done = CompletableDeferred<Boolean>()
            val sent = runCatching {
                dispatchGesture(g, object : GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) { done.complete(true) }
                    override fun onCancelled(gestureDescription: GestureDescription?) { done.complete(false) }
                }, null)
            }.getOrDefault(false)
            return sent && (withTimeoutOrNull(1_000) { done.await() } ?: false)
        } finally {
            if (c != null) withContext(NonCancellable + Dispatchers.Main) { c.passThrough(false) }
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
        val t = timing(speed)
        watched = SETTINGS_PACKAGES + resolveDetailsPackages()
        val startedFrom = _foreground.value
        val cover = if (overlay) withContext(Dispatchers.Main) {
            runCatching { OverlayCover(this@FrostAccessibilityService) { RunControl.cancel() }.also { it.show() } }.getOrNull()
        } else null
        this@FrostAccessibilityService.cover = cover
        automationActive = true
        var blockedStreak = 0
        var blocked = false
        var prevNames: Set<String> = emptySet()
        var safetyAborts = 0
        try {
            for ((i, pkg) in pkgs.withIndex()) {
                val cancelledNow = { isCancelled() || cover?.cancelled == true }
                when {
                    cancelledNow() -> { out[pkg] = CacheResult.Skipped(pkg, CacheText.CANCELLED); continue }
                    // two apps where the screen offered to delete data: something on this phone is unexpected, stop
                    safetyAborts >= 2 -> { out[pkg] = CacheResult.Skipped(pkg, CacheText.SAFETY_STOP); continue }
                    blocked -> { out[pkg] = CacheResult.Failed(pkg, RunControl.LAUNCH_BLOCKED); continue }
                    !ScreenState.usable(this@FrostAccessibilityService) -> { out[pkg] = CacheResult.Skipped(pkg, CacheText.SCREEN_OFF); continue }
                }
                onEach(i, pkg)
                val label = inspector.label(pkg)
                val names = inspector.labelVariants(pkg) + label
                val otherNames = prevNames.filterNot { o -> names.any { Labels.key(it) == Labels.key(o) } }.toSet()
                prevNames = names
                if (cover != null) {
                    val icon: Drawable? = runCatching { packageManager.getApplicationIcon(pkg) }.getOrNull()
                    withContext(Dispatchers.Main) { cover.update(i, pkgs.size, label, icon) }
                }
                val before = sizeOf(pkg)
                if (before != null && before in 0..CacheVerify.EMPTY_BYTES) {
                    out[pkg] = CacheResult.Cleaned(pkg, 0, CacheText.NOTHING); continue
                }
                cacheNote.remove(pkg)
                currentPkg = pkg
                val r = Watchdog.retrying(
                    tries = 2, timeoutMs = t.attempt + 6_000, isCancelled = cancelledNow,
                    noRetry = { it == RunControl.CANCELLED || it == CacheText.SAFETY_ABORT || it == CacheText.DIALOG_UNKNOWN },
                ) { attempt -> clearCacheOnce(pkg, names, otherNames, labels, t, attempt) }
                out[pkg] = when {
                    r == RunControl.CANCELLED -> CacheResult.Skipped(pkg, CacheText.CANCELLED)
                    r != null -> CacheResult.Failed(pkg, r)
                    cacheNote[pkg] == CacheText.NOTHING -> CacheResult.Cleaned(pkg, 0, CacheText.NOTHING)
                    cacheNote[pkg] == CacheText.GREYED -> CacheResult.Skipped(pkg, CacheText.GREYED)
                    else -> verifyCache(pkg, before, sizeOf)
                }
                if (r == CacheText.SAFETY_ABORT) safetyAborts++
                if (r == RunControl.LAUNCH_BLOCKED) {
                    if (++blockedStreak >= 2) { blocked = true; _launchBlocked.value = true }
                } else {
                    blockedStreak = 0
                    if (r == null) _launchBlocked.value = false
                }
            }
        } finally {
            withContext(NonCancellable) {
                runCatching { finishRun(finish, startedFrom) }
                automationActive = false
                this@FrostAccessibilityService.cover = null
                if (cover != null) withContext(Dispatchers.Main) { cover.dismiss() }
            }
        }
        out
    }

    /** Remarks of the current clear (e.g. "no cache to clear"), per package. */
    private val cacheNote = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** Re-reads the size until it dropped (≤ 3 s). */
    private suspend fun verifyCache(pkg: String, before: Long?, sizeOf: (String) -> Long?): CacheResult {
        val deadline = SystemClock.uptimeMillis() + 3_000
        while (true) {
            val final = SystemClock.uptimeMillis() >= deadline
            when (val v = CacheVerify.verdict(before, sizeOf(pkg), final)) {
                is CacheVerify.Verdict.Ok -> return CacheResult.Cleaned(pkg, v.freed, v.note)
                null -> return CacheResult.Failed(pkg, CacheText.NOT_VERIFIED)
                CacheVerify.Verdict.NotYet -> delay(300)
            }
        }
    }

    /** What the app's page offers for the cache (one scan). */
    private class CachePage(
        val identity: Boolean, val stale: Boolean, val busy: Boolean, val window: String?,
        val opener: Find.Button?, val direct: Find.Button?, val directDisabled: Boolean,
        val storage: Find.Button?, val manageSpaceOnly: Boolean, val texts: List<String>,
        val openerDisabled: Boolean = false,
    ) {
        val actionable get() = opener != null || direct != null || directDisabled || storage != null || manageSpaceOnly || openerDisabled
    }

    private fun cachePage(names: Set<String>, otherNames: Set<String>, pkg: String, l: CacheLabels): CachePage? {
        val rs = roots()
        if (rs.isEmpty()) return null
        var identity = false; var other = false; var busy = false
        var opener: Find.Button? = null; var openerDisabled = false; var direct: Find.Button? = null; var directDisabled = false
        var storage: Find.Button? = null; var manage = false
        val texts = ArrayList<String>()
        for (root in rs) {
            val winPkg = root.packageName?.toString()
            forEachNode(root) { n ->
                val text = n.text
                if (text != null && texts.size < 8 && text.length in 1..28) texts += text.toString()
                if (!identity && (text != null && Labels.isIdentity(text, names, pkg) ||
                        n.contentDescription?.let { Labels.isIdentity(it, names, pkg) } == true)) identity = true
                if (!other && otherNames.isNotEmpty() && text != null && Labels.isIdentity(text, otherNames, "")) other = true
                if (!busy && text != null && text.length <= 30 && (text.contains("…") || text.contains("..."))) busy = true
                if (text == null || !n.isVisibleToUser) return@forEachNode
                when {
                    opener == null && !openerDisabled && CacheSafety.isSheetOpener(text, winPkg, l) -> {
                        // 1.3.0: a greyed "Clear data" menu (HyperOS system apps) can never open: skip the app at once
                        // instead of waiting for the sheet until the deadline (SD Maid SE PR #2308).
                        val tgt = cacheTarget(n, root, l, allowOpener = true)
                        if (!n.isEnabled || (tgt != null && !tgt.tapOnly && !tgt.node.isEnabled)) openerDisabled = true else opener = tgt
                    }
                    direct == null && !directDisabled && CacheSafety.isClearCacheTarget(text, l) -> {
                        val tgt = cacheTarget(n, root, l)
                        if (tgt == null || !n.isEnabled || !tgt.node.isEnabled) directDisabled = true else direct = tgt
                    }
                    storage == null && CacheSafety.isStorageEntry(text, l) -> storage = cacheTarget(n, root, l, navigation = true)
                    Labels.norm(text) in l.manageSpace -> manage = true
                }
            }
        }
        return CachePage(identity, other && !identity, busy, rs.first().packageName?.toString(), opener, direct, directDisabled,
            storage, manageSpaceOnly = manage && opener == null && direct == null && storage == null, texts, openerDisabled)
    }

    /**
     * The node to press for a label: the label itself when clickable, else a clickable parent (≤ 3 up) whose whole
     * subtree holds no data wording (a container that also holds "Clear storage" is never pressed), else a gesture
     * tap on the label's own centre.
     */
    private fun cacheTarget(n: AccessibilityNodeInfo, root: AccessibilityNodeInfo, l: CacheLabels, allowOpener: Boolean = false, navigation: Boolean = false): Find.Button? {
        fun dangerIn(x: AccessibilityNodeInfo): Boolean {
            var hit = false
            forEachNode(x, limit = 80) { c ->
                if (c == n) return@forEachNode
                val tx = c.text ?: c.contentDescription ?: return@forEachNode
                // navigation rows may say "… used in internal storage": only a real clear-data label counts there
                if (if (navigation) Labels.norm(tx) in l.clearData else CacheSafety.isDataDanger(tx, l)) hit = true
            }
            return hit
        }
        if (!allowOpener && !navigation && CacheSafety.isDataDanger(n.text, l)) return null
        if (clickable(n) && !dangerIn(n)) return Find.Button(n, n.windowId, Rect().also { n.getBoundsInScreen(it) })
        var p = n.parent; var depth = 0
        while (p != null && depth < 3) {
            if (clickable(p)) {
                return if (dangerIn(p)) tapOnly(n) else Find.Button(p, p.windowId, Rect().also { p.getBoundsInScreen(it) })
            }
            p = p.parent; depth++
        }
        return tapOnly(n)
    }

    private fun tapOnly(n: AccessibilityNodeInfo): Find.Button? {
        val b = Rect().also { n.getBoundsInScreen(it) }
        return if (b.isEmpty) null else Find.Button(n, n.windowId, b, tapOnly = true)
    }

    /** One try for one app: open App info, find the cache action, press it, confirm only a cache dialog. */
    private suspend fun clearCacheOnce(pkg: String, names: Set<String>, otherNames: Set<String>, l: CacheLabels, t: Timing, attempt: Int): String? {
        if (attempt > 0 && android.os.Build.VERSION.SDK_INT >= 31) runCatching { performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE) }
        val t0 = SystemClock.uptimeMillis()
        if (!openDetails(pkg, alternate = attempt > 0)) return RunControl.CANNOT_OPEN
        val appeared = waitFor(t.launch, t.poll) {
            if (lastSettingsWindowAt > t0 || lastSettingsEventAt > t0) SystemClock.uptimeMillis() else null
        }
        if (RunControl.cancelled) return RunControl.CANCELLED
        if (appeared == null) return RunControl.LAUNCH_BLOCKED
        var seenUnnamed = 0
        var scrolls = 0
        var last: CachePage? = null
        val page = waitFor(t.page + 1_500, t.poll) {
            val s = cachePage(names, otherNames, pkg, l) ?: return@waitFor null
            last = s
            val since = SystemClock.uptimeMillis() - appeared
            if (s.stale) return@waitFor null
            val trusted = s.identity || (++seenUnnamed >= 3 && since >= 900)
            when {
                !trusted -> null
                s.actionable -> s
                else -> {
                    if (!s.busy && scrolls < 3 && since > 600L * (scrolls + 1)) { if (scrollForward()) scrolls++ else scrolls = 3 }
                    null
                }
            }
        }
        if (RunControl.cancelled) return RunControl.CANCELLED
        val p = page ?: return CacheText.STORAGE_NOT_FOUND + " · " + describeCache(last)
        return when {
            // an exact "Clear cache" button on the page is always preferred over HyperOS's "Clear data" menu
            p.direct != null -> { if (!press(p.direct)) RunControl.CLICK_REFUSED else optionalConfirm(l, t) }
            p.opener != null -> sheetFlow(p.opener, l, t)
            p.directDisabled || p.manageSpaceOnly -> { cacheNote[pkg] = CacheText.NOTHING; null }
            // only a greyed "Clear data" menu and no other way in: nothing can be cleared here, skip at once
            p.openerDisabled && p.storage == null -> { cacheNote[pkg] = CacheText.GREYED; null }
            p.storage != null -> storageFlow(pkg, p.storage, l, t)
            else -> CacheText.STORAGE_NOT_FOUND
        }
    }

    /**
     * HyperOS / MIUI: the "Clear data" menu opens a sheet; only a distinct row whose text is exactly "Clear cache" is
     * pressed ([CacheSafety.sheet]). A sheet with only data rows ("Clear all data"), or no clear-cache row before the
     * deadline → BACK (or the sheet's Cancel), nothing else is ever pressed.
     */
    private suspend fun sheetFlow(opener: Find.Button, l: CacheLabels, t: Timing): String? {
        if (!press(opener)) return RunControl.CLICK_REFUSED
        var allDataSeenAt = 0L
        val option = waitFor(t.confirm + 1_500, t.poll) {
            val rows = ArrayList<Pair<CharSequence, Boolean>>()
            val nodes = ArrayList<Pair<AccessibilityNodeInfo, AccessibilityNodeInfo>>()
            for (root in roots()) {
                // the sheet is a new window on top of App info: rows of the App-info page behind it are not sheet rows
                if (root.windowId == opener.windowId) continue
                forEachNode(root, limit = 1500) { n ->
                    val tx = n.text ?: return@forEachNode
                    if (!n.isVisibleToUser) return@forEachNode
                    rows += tx to n.isEnabled
                    nodes += n to root
                }
            }
            when (val d = CacheSafety.sheet(rows, l)) {
                is CacheSafety.Sheet.Pick -> {
                    val (n, root) = nodes[d.index]
                    cacheTarget(n, root, l)
                }
                CacheSafety.Sheet.OnlyData -> {
                    // The sheet / dialog offers only "Clear all data": this app has no cache. Never pressed.
                    if (allDataSeenAt == 0L) allDataSeenAt = SystemClock.uptimeMillis()
                    if (SystemClock.uptimeMillis() - allDataSeenAt > 900) NO_CACHE_MARK else null
                }
                CacheSafety.Sheet.Wait -> null
            }
        }
        if (RunControl.cancelled) { backOut(l); return RunControl.CANCELLED }
        if (option == null || option === NO_CACHE_MARK) {
            backOut(l)
            return if (option === NO_CACHE_MARK) { markNothing(); null } else CacheText.OPTION_NOT_FOUND
        }
        if (!press(option)) { backOut(l); return RunControl.CLICK_REFUSED }
        return confirmCache(l, t, required = true, retap = option)
    }

    @Volatile private var currentPkg: String? = null
    private fun markNothing() { currentPkg?.let { cacheNote[it] = CacheText.NOTHING } }

    /** AOSP and most skins: open the app's storage page and press its "Clear cache" button. */
    private suspend fun storageFlow(pkg: String, entry: Find.Button, l: CacheLabels, t: Timing): String? {
        if (!press(entry)) return RunControl.CLICK_REFUSED
        var disabledSince = 0L
        val openedAt = SystemClock.uptimeMillis()
        var scrolls = 0
        val btn = waitFor(t.page, t.poll) {
            var found: Find.Button? = null
            var disabled = false
            for (root in roots()) forEachNode(root, limit = 1500) { n ->
                val tx = n.text ?: return@forEachNode
                if (found != null || !n.isVisibleToUser || !CacheSafety.isClearCacheTarget(tx, l)) return@forEachNode
                val tgt = cacheTarget(n, root, l)
                if (tgt == null || !n.isEnabled || !tgt.node.isEnabled) disabled = true else found = tgt
            }
            when {
                found != null -> found
                disabled -> {
                    // AOSP greys "Clear cache" when there is none (re-checked: the size is computed asynchronously).
                    if (disabledSince == 0L) disabledSince = SystemClock.uptimeMillis()
                    if (SystemClock.uptimeMillis() - disabledSince > 1_200) NO_CACHE_MARK else null
                }
                else -> {
                    // the button can sit below the fold (large fonts): scroll a little after a moment
                    if (scrolls < 2 && SystemClock.uptimeMillis() - openedAt > 1_200L * (scrolls + 1)) { if (scrollForward()) scrolls++ else scrolls = 2 }
                    null
                }
            }
        }
        if (RunControl.cancelled) return RunControl.CANCELLED
        if (btn === NO_CACHE_MARK) { cacheNote[pkg] = CacheText.NOTHING; return null }
        val b = btn ?: return CacheText.OPTION_NOT_FOUND + " · " + describeCache(null)
        if (!press(b)) return RunControl.CLICK_REFUSED
        return optionalConfirm(l, t)
    }

    /** After a direct "Clear cache" press some skins ask "Clear cache?": confirm it (only if it is a cache dialog). */
    private suspend fun optionalConfirm(l: CacheLabels, t: Timing): String? = confirmCache(l, t, required = false, retap = null)

    /**
     * Waits for a confirmation dialog. SAFE (names the cache, no data wording) → press its positive button.
     * UNSAFE / unknown → never pressed: cancelled at the deadline. [required] = the flow always shows a dialog
     * (HyperOS); otherwise no dialog within a short time simply means "done".
     */
    private suspend fun confirmCache(l: CacheLabels, t: Timing, required: Boolean, retap: Find.Button?): String? {
        val wait = if (required) t.confirm + 1_500 else 1_200L
        var verdict = CacheSafety.DialogAction.WAIT
        var retapped = false
        var sawDialog = false
        var abort = false
        val button = waitFor(wait, t.poll) {
            val d = findCacheDialog(l) ?: return@waitFor null
            sawDialog = true
            verdict = d.action
            when (d.action) {
                CacheSafety.DialogAction.CONFIRM -> d.positive
                CacheSafety.DialogAction.CANCEL -> {
                    if (retap != null && d.cacheRow) {
                        // Still the HyperOS sheet (it lists "Clear all data" next to "Clear cache"): the row tap did not
                        // land. Press the same exact "Clear cache" row once more, never anything else.
                        if (!retapped) { retapped = true; runCatching { retap.node.performAction(AccessibilityNodeInfo.ACTION_CLICK) } }
                        null
                    } else { abort = true; true }
                }
                CacheSafety.DialogAction.WAIT -> null
            }
        }
        if (abort) { backOut(l); return CacheText.SAFETY_ABORT }
        if (RunControl.cancelled) { if (sawDialog) backOut(l); return RunControl.CANCELLED }
        if (button == null || button !is Find.Button) {
            if (!sawDialog) return if (required) CacheText.DIALOG_UNKNOWN.also { backOut(l) } else null
            backOut(l)
            return if (verdict == CacheSafety.DialogAction.CANCEL) CacheText.SAFETY_ABORT else CacheText.DIALOG_UNKNOWN
        }
        // last look right before the press: the dialog must still be the same safe cache dialog
        val again = findCacheDialog(l)
        if (again == null || again.action != CacheSafety.DialogAction.CONFIRM) { backOut(l); return CacheText.SAFETY_ABORT }
        if (!press(button)) { backOut(l); return RunControl.CLICK_REFUSED }
        // the dialog closes (or the button greys); a few hundred ms is enough before the size check
        waitFor(1_500, t.poll) { if (findCacheDialog(l) == null) true else null }
        return null
    }

    private class CacheDialog(val action: CacheSafety.DialogAction, val positive: Find.Button?, val cacheRow: Boolean)

    /**
     * A dialog-like window on screen: the window holding android:id/button1 or a dialog title / action sheet.
     * Returns the decision from its texts and buttons ([CacheSafety.dialogAction]), its positive button when it may be
     * pressed, and whether it still shows a clear-cache row (the HyperOS sheet).
     */
    private fun findCacheDialog(l: CacheLabels): CacheDialog? {
        for (root in roots()) {
            var positive: AccessibilityNodeInfo? = null
            var isDialog = false
            var cacheRow = false
            val texts = ArrayList<CharSequence>()
            val buttons = ArrayList<AccessibilityNodeInfo>()
            forEachNode(root, limit = 600) { n ->
                val id = n.viewIdResourceName.orEmpty()
                if (id == "android:id/button1") { positive = n; isDialog = true }
                if (DIALOG_IDS.any { id.endsWith(it) }) isDialog = true
                val tx = n.text ?: return@forEachNode
                if (id == "android:id/button1" || id == "android:id/button2" || id == "android:id/button3" ||
                    n.className?.toString()?.endsWith("Button") == true) { buttons += n; return@forEachNode }
                if (CacheSafety.isClearCacheTarget(tx, l)) cacheRow = true
                texts += tx
            }
            if (!isDialog) continue
            // Cancel / negative buttons are not judged (they say "Cancel"); every other button is.
            val judged = buttons.filter { b ->
                val id = b.viewIdResourceName.orEmpty()
                id != "android:id/button2" && b.text?.let { Labels.norm(it) in l.cancel || Labels.norm(it) in Labels.CANCEL } != true
            }.mapNotNull { it.text }
            val action = CacheSafety.dialogAction(texts, judged, l)
            if (action != CacheSafety.DialogAction.CONFIRM) return CacheDialog(action, null, cacheRow)
            val pos = positive?.takeIf { it.isEnabled && (it.text == null || CacheSafety.isConfirmButton(it.text, l)) }
                ?: buttons.firstOrNull { it.isEnabled && CacheSafety.isConfirmButton(it.text, l) }
            return CacheDialog(action, pos?.let { Find.Button(it, it.windowId, Rect().also(it::getBoundsInScreen)) }, cacheRow)
        }
        return null
    }

    /** Leave a sheet / dialog without confirming: its Cancel button, else BACK. */
    private suspend fun backOut(l: CacheLabels) {
        var cancel: AccessibilityNodeInfo? = null
        for (root in roots()) forEachNode(root, limit = 600) { n ->
            if (cancel != null) return@forEachNode
            val id = n.viewIdResourceName.orEmpty()
            val tx = n.text
            if (id == "android:id/button2" || (tx != null && (Labels.norm(tx) in l.cancel || Labels.norm(tx) in Labels.CANCEL) && clickable(n))) cancel = n
        }
        val c = cancel
        if (c == null || !runCatching { c.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)) performGlobalAction(GLOBAL_ACTION_BACK)
        delay(250)
    }

    private fun describeCache(s: CachePage?): String {
        val win = s?.window ?: lastWindow.ifBlank { activePackage().orEmpty() }
        val parts = arrayListOf("screen ${win.ifBlank { "?" }}")
        if (s != null) {
            parts += if (s.identity) "app page recognised" else "app name not on screen"
            if (s.texts.isNotEmpty()) parts += "texts: " + s.texts.take(6).joinToString(" | ")
        }
        return parts.joinToString(" · ")
    }

    /** Ids that mark a dialog / action sheet window (AOSP AlertDialog, MIUIX). A Settings page never has them. */
    private val DIALOG_IDS = listOf("android:id/alertTitle", "id/alertTitle", "id/action_sheet_root_view", "id/action_sheet_content")
    @Suppress("DEPRECATION")
    private val NO_CACHE_MARK: Find.Button by lazy { Find.Button(AccessibilityNodeInfo.obtain(), -1, Rect(), tapOnly = true) }

    private val SCREEN_LOCKED get() = com.milad.frostpro.engine.AccessibilityBackend.SCREEN_LOCKED
}

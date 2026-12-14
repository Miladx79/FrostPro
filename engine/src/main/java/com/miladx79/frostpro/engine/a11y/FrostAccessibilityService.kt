package com.miladx79.frostpro.engine.a11y

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.miladx79.frostpro.engine.AppInspector
import com.miladx79.frostpro.engine.OemCompat
import com.miladx79.frostpro.engine.RunControl
import com.miladx79.frostpro.engine.ScreenState
import com.miladx79.frostpro.engine.Watchdog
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

        /** Apps that show (or host) the App-info page on various skins. */
        val SETTINGS_PACKAGES = setOf(
            "com.android.settings",
            "com.miui.securitycenter", "com.miui.appmanager", "com.xiaomi.misettings",
            "com.coloros.safecenter", "com.oplus.safecenter", "com.oppo.safe",
            "com.samsung.android.settings", "com.samsung.android.sm", "com.samsung.android.lool",
            "com.huawei.systemmanager", "com.vivo.permissionmanager", "com.iqoo.secure",
        )

        fun component(context: Context) = ComponentName(context, FrostAccessibilityService::class.java)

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
                if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) lastSettingsWindowAt = now
            }
            nudges.tryEmit(Unit)
            return
        }
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == "com.android.systemui" || pkg == imePackage || pkg == "android") return
        if (_foreground.value != pkg) {
            _foreground.value = pkg
            runCatching { onForegroundChanged?.invoke(pkg) }
        }
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        _connected.value = false
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        _connected.value = false
        runCatching { worker.close() }
        super.onDestroy()
    }

    // ---- force-stop automation ------------------------------------------------------------------------------

    /**
     * @param launch how long to wait for App info to appear at all (else: blocked by the ROM)
     * @param page   how long to wait for the force-stop button once it appeared
     * @param attempt hard cap for one attempt (open → stop → confirm)
     */
    private class Timing(val launch: Long, val page: Long, val confirm: Long, val verify: Long, val poll: Long, val attempt: Long)

    private fun timing(speed: String) = when (speed) {
        "fast" -> Timing(2_200, 2_600, 1_500, 700, 60, 4_500)
        "careful" -> Timing(4_000, 5_500, 3_000, 1_800, 150, 8_000)
        else -> Timing(3_000, 3_600, 2_000, 1_000, 90, 5_500)
    }

    /**
     * Force-stops [pkgs] one after another. Must be called with the screen on and unlocked.
     * @return package → null (stopped / already stopped) or an error message ([RunControl] constants for cancel /
     *         timeout / blocked).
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
        val startedFrom = _foreground.value
        val cover = if (overlay) withContext(Dispatchers.Main) {
            runCatching { OverlayCover(this@FrostAccessibilityService) { RunControl.cancel() }.also { it.show() } }.getOrNull()
        } else null
        automationActive = true
        var blockedStreak = 0
        var blocked = false
        try {
            // Chrome / WebView last: stopping them first can make the Settings page flicker on some ROMs.
            val ordered = pkgs.sortedBy { if (it.contains("chrome") || it.contains("webview")) 1 else 0 }
            for ((i, pkg) in ordered.withIndex()) {
                when {
                    isCancelled() || cover?.cancelled == true -> { out[pkg] = RunControl.CANCELLED; continue }
                    blocked -> { out[pkg] = RunControl.LAUNCH_BLOCKED; continue }
                    !ScreenState.usable(this@FrostAccessibilityService) -> { out[pkg] = SCREEN_LOCKED; continue }
                }
                onEach(i, pkg)
                val label = inspector.label(pkg)
                if (cover != null) {
                    val icon: Drawable? = runCatching { packageManager.getApplicationIcon(pkg) }.getOrNull()
                    withContext(Dispatchers.Main) { cover.update(i, ordered.size, label, icon) }
                }
                val r = if (inspector.isStopped(pkg)) null else Watchdog.retrying(
                    tries = 2, timeoutMs = t.attempt,
                    isCancelled = { isCancelled() || cover?.cancelled == true },
                ) { attempt -> stopOnce(pkg, label, inspector, labels, t, attempt) }
                out[pkg] = r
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
                if (cover != null) withContext(Dispatchers.Main) { cover.dismiss() }
            }
        }
        out
    }

    /** One attempt for one app: open App info, press Force stop, confirm. null = done. */
    private suspend fun stopOnce(pkg: String, label: String, inspector: AppInspector, labels: Labels, t: Timing, attempt: Int): String? {
        val t0 = SystemClock.uptimeMillis()
        if (!openDetails(pkg, alternate = attempt > 0)) return "cannot open App info"
        // 1) Did a Settings window appear at all? If not, the ROM blocked the launch (Xiaomi background pop-ups).
        val appeared = waitFor(t.launch, t.poll) { if (lastSettingsWindowAt > t0 || lastSettingsEventAt > t0) true else null }
        if (RunControl.cancelled) return RunControl.CANCELLED
        if (appeared == null) return if (inspector.isStopped(pkg)) null else RunControl.LAUNCH_BLOCKED
        // 2) Wait for this app's page with its Force-stop button.
        val want = Labels.norm(label)
        val scan = waitFor(t.page, t.poll) {
            val s = scan(want, pkg, labels) ?: return@waitFor null
            val elapsed = SystemClock.uptimeMillis() - t0
            if (s.find != null && (s.identity || elapsed > t.launch + t.page / 3)) s else null
        } ?: return if (RunControl.cancelled) RunControl.CANCELLED else if (inspector.isStopped(pkg)) null else "force-stop button not found"
        val btn = when (val f = scan.find) {
            Find.Disabled, null -> return null // greyed out = already stopped
            is Find.Button -> f
        }
        if (!btn.node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return "click refused"
        val confirm = waitFor(t.confirm, t.poll) { findConfirm(labels, btn.windowId, btn.bounds) }
        if (confirm == null) return if (inspector.isStopped(pkg)) null else "confirmation dialog not found"
        confirm.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        // Most apps report stopped within a few hundred ms; some restart a service at once — the stop still happened.
        waitFor(t.verify, 60) { if (inspector.isStopped(pkg)) true else null }
        return null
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
        class Button(val node: AccessibilityNodeInfo, val windowId: Int, val bounds: Rect) : Find
    }

    private class Scan(val identity: Boolean, val find: Find?)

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

    private val idSuffixes = listOf(
        "force_stop", "force_stop_button", "forcestop", "btn_force_stop", "menu_item_force_stop", "app_manager_force_stop",
        "forcestopbutton", "am_force_stop", "force_stop_btn", "button_force_stop",
    )

    private fun matchesId(n: AccessibilityNodeInfo): Boolean {
        val id = n.viewIdResourceName?.substringAfter(":id/")?.lowercase() ?: return false
        return idSuffixes.any { id == it || id.endsWith("_$it") }
    }

    /** One pass over the Settings windows: is the target app's page showing, and where is its Force-stop button? */
    private fun scan(wantLabel: String, pkg: String, labels: Labels): Scan? {
        val rs = roots()
        if (rs.isEmpty()) return null
        var identity = false
        var find: Find? = null
        for (root in rs) {
            val byId = ArrayList<AccessibilityNodeInfo>()
            val byText = ArrayList<AccessibilityNodeInfo>()
            forEachNode(root) { n ->
                val text = n.text
                if (!identity && text != null) {
                    val nt = Labels.norm(text)
                    if (nt == wantLabel || nt == pkg || (wantLabel.length >= 4 && nt.startsWith(wantLabel))) identity = true
                }
                if (matchesId(n)) byId += n
                else if (labels.isForceStop(text) || labels.isForceStop(n.contentDescription)) byText += n
            }
            if (find == null) for (cand in byId + byText) {
                val target = resolveClickable(cand, root, labels)
                if (target == null) {
                    // A visible label with nothing tappable around it = the button is disabled = already stopped.
                    if (cand.isVisibleToUser) { find = Find.Disabled; break }
                    continue
                }
                if (!target.isEnabled) { find = Find.Disabled; break }
                val b = Rect().also { target.getBoundsInScreen(it) }
                find = Find.Button(target, target.windowId, b); break
            }
        }
        return Scan(identity, find)
    }

    /** The tappable node for a label: itself, a clickable parent (≤ 3 up), or — Android 15+ — a clickable in its column. */
    private fun resolveClickable(node: AccessibilityNodeInfo, root: AccessibilityNodeInfo, labels: Labels): AccessibilityNodeInfo? {
        if (node.isClickable) return node.takeUnless { containsDanger(it, labels) }
        var p = node.parent
        var depth = 0
        while (p != null && depth < 3) {
            if (p.isClickable) return p.takeUnless { containsDanger(it, labels) }
            p = p.parent; depth++
        }
        val lb = Rect().also { node.getBoundsInScreen(it) }
        val cx = lb.centerX()
        var best: AccessibilityNodeInfo? = null
        var bestArea = Int.MAX_VALUE
        forEachNode(root, limit = 1500) { n ->
            if (!n.isClickable) return@forEachNode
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

    private fun findConfirm(labels: Labels, pageWindow: Int, pageButton: Rect): AccessibilityNodeInfo? {
        for (root in roots()) {
            // 1) the dialog's positive button
            runCatching { root.findAccessibilityNodeInfosByViewId("android:id/button1") }.getOrNull()
                ?.firstOrNull { it.isEnabled && it.isVisibleToUser }?.let { return it }
            // 2) a confirm-worded button in another window, or in a window that shows the dialog title
            var hasTitle = false
            val cands = ArrayList<AccessibilityNodeInfo>()
            forEachNode(root, limit = 1500) { n ->
                if (labels.isDialogTitle(n.text)) hasTitle = true
                if (labels.isConfirm(n.text) || labels.isConfirm(n.contentDescription)) cands += n
            }
            for (c in cands) {
                val target = if (c.isClickable) c else c.parent?.takeIf { it.isClickable } ?: continue
                if (!target.isEnabled || containsDanger(target, labels)) continue
                val b = Rect().also { target.getBoundsInScreen(it) }
                val otherWindow = target.windowId != pageWindow
                if ((otherWindow || hasTitle) && b != pageButton) return target
            }
        }
        return null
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

    private val SCREEN_LOCKED get() = com.miladx79.frostpro.engine.AccessibilityBackend.SCREEN_LOCKED
}

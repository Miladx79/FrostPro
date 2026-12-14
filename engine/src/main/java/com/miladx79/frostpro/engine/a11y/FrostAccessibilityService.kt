package com.miladx79.frostpro.engine.a11y

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.miladx79.frostpro.engine.AppInspector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * FrostPro's accessibility service (original implementation).
 *
 * Narrow purpose, disclosed in-app before the user enables it:
 *  1. force-stop apps the user chose, by opening Android's App-info page and pressing "Force stop" → "OK";
 *  2. notice which app is in front, so apps launched from FrostPro's frozen-apps drawer can be frozen again when the
 *     user leaves them, and auto-freeze can skip the app on screen.
 * It never reads text input, never sends data anywhere and ignores every event while no task is running (except the
 * package name of window changes).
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

        fun component(context: Context) = ComponentName(context, FrostAccessibilityService::class.java)

        /** Is the service switched on in Android's settings (it may still be connecting)? */
        fun isEnabled(context: Context): Boolean {
            val list = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
            val me = component(context)
            return list.split(':').any { ComponentName.unflattenFromString(it) == me }
        }
    }

    private val nudges = MutableSharedFlow<Unit>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    @Volatile private var automationActive = false
    private var imePackage: String? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _connected.value = true
        imePackage = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.substringBefore('/')
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        if (automationActive) { nudges.tryEmit(Unit); return }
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
        super.onDestroy()
    }

    // ---- force-stop automation ------------------------------------------------------------------------------

    private class Timing(val page: Long, val confirm: Long, val verify: Long, val poll: Long, val settle: Long)

    private fun timing(speed: String) = when (speed) {
        "fast" -> Timing(3_000, 1_800, 1_500, 70, 120)
        "careful" -> Timing(6_500, 3_500, 3_000, 200, 450)
        else -> Timing(4_500, 2_500, 2_200, 110, 250)
    }

    /**
     * Force-stops [pkgs] one after another. Must be called with the screen on and unlocked.
     * @return package → null (stopped / already stopped) or an error message.
     */
    suspend fun forceStop(
        pkgs: List<String>,
        inspector: AppInspector,
        overlay: Boolean,
        speed: String,
        finish: String,
        onEach: (Int, String) -> Unit,
    ): Map<String, String?> = withContext(Dispatchers.Main) {
        val out = LinkedHashMap<String, String?>()
        val labels = LabelSource.get(this@FrostAccessibilityService)
        val t = timing(speed)
        val cover = if (overlay) runCatching { OverlayCover(this@FrostAccessibilityService).also { it.show() } }.getOrNull() else null
        automationActive = true
        try {
            // Chrome / WebView last: stopping them first can make the Settings page flicker on some ROMs.
            val ordered = pkgs.sortedBy { if (it.contains("chrome") || it.contains("webview")) 1 else 0 }
            for ((i, pkg) in ordered.withIndex()) {
                if (cover?.cancelled == true) { out[pkg] = "cancelled"; continue }
                onEach(i, pkg)
                cover?.update(i, ordered.size, pkg, inspector.label(pkg))
                out[pkg] = stopOne(pkg, inspector, labels, t)
            }
        } finally {
            finishRun(finish)
            cover?.dismiss()
            automationActive = false
        }
        out
    }

    private suspend fun stopOne(pkg: String, inspector: AppInspector, labels: Labels, t: Timing): String? {
        if (inspector.isStopped(pkg)) return null
        var error = "force-stop button not found"
        repeat(2) { attempt ->
            if (!openDetails(pkg)) return "cannot open App info"
            waitForPage(inspector.label(pkg), labels, t)
            when (val r = waitFor(t.page, t.poll) { findForceStop(labels) }) {
                null -> error = "force-stop button not found"
                Find.Disabled -> return null
                is Find.Button -> {
                    val clicked = r.node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    if (!clicked) { error = "click refused"; return@repeat }
                    delay(t.settle)
                    val confirm = waitFor(t.confirm, t.poll) { findConfirm(labels, r.windowId, r.bounds) }
                    confirm?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    if (waitFor(t.verify, t.poll) { if (inspector.isStopped(pkg)) true else null } == true) return null
                    error = if (confirm == null) "confirmation dialog not found" else "app did not stop"
                }
            }
            if (attempt == 0) delay(t.settle)
        }
        return error
    }

    private fun openDetails(pkg: String): Boolean = runCatching {
        startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null)).addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NO_HISTORY or
                    Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS or Intent.FLAG_ACTIVITY_NO_ANIMATION,
            ),
        )
        true
    }.getOrDefault(false)

    /** Waits until the App-info page of the right app is on screen (its label is visible), at most ~half the page timeout. */
    private suspend fun waitForPage(label: String, labels: Labels, t: Timing) {
        val want = Labels.norm(label)
        waitFor(t.page / 2, t.poll) {
            var seen: Boolean? = null
            for (root in roots()) {
                if (anyNode(root) { n -> n.text?.let { Labels.norm(it) == want } == true }) { seen = true; break }
            }
            seen
        }
        delay(t.settle / 2)
    }

    private sealed interface Find {
        data object Disabled : Find
        class Button(val node: AccessibilityNodeInfo, val windowId: Int, val bounds: Rect) : Find
    }

    private fun roots(): List<AccessibilityNodeInfo> {
        val out = ArrayList<AccessibilityNodeInfo>()
        runCatching {
            for (w in windows) {
                val r = w.root ?: continue
                val p = r.packageName?.toString()
                if (p == packageName || p == "com.android.systemui") continue
                out += r
            }
        }
        if (out.isEmpty()) rootInActiveWindow?.let { if (it.packageName?.toString() != packageName) out += it }
        return out
    }

    private inline fun forEachNode(root: AccessibilityNodeInfo, limit: Int = 4000, block: (AccessibilityNodeInfo) -> Unit) {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var n = 0
        while (queue.isNotEmpty() && n < limit) {
            val node = queue.removeFirst(); n++
            block(node)
            for (i in 0 until node.childCount) node.getChild(i)?.let { queue.add(it) }
        }
    }

    private inline fun anyNode(root: AccessibilityNodeInfo, predicate: (AccessibilityNodeInfo) -> Boolean): Boolean {
        var hit = false
        forEachNode(root) { if (!hit && predicate(it)) hit = true }
        return hit
    }

    private val idSuffixes = listOf("force_stop", "force_stop_button", "forcestop", "btn_force_stop", "menu_item_force_stop", "app_manager_force_stop", "forcestopbutton")

    private fun matchesId(n: AccessibilityNodeInfo): Boolean {
        val id = n.viewIdResourceName?.substringAfter(":id/")?.lowercase() ?: return false
        return idSuffixes.any { id == it || id.endsWith("_$it") }
    }

    private fun findForceStop(labels: Labels): Find? {
        for (root in roots()) {
            val byId = ArrayList<AccessibilityNodeInfo>()
            val byText = ArrayList<AccessibilityNodeInfo>()
            forEachNode(root) { n ->
                if (matchesId(n)) byId += n
                else if (labels.isForceStop(n.text) || labels.isForceStop(n.contentDescription)) byText += n
            }
            for (cand in byId + byText) {
                val target = resolveClickable(cand, root, labels)
                if (target == null) {
                    // A visible label with nothing tappable in its column = the button is disabled = already stopped.
                    if (cand.isVisibleToUser) return Find.Disabled
                    continue
                }
                if (!target.isEnabled) return Find.Disabled
                val b = Rect().also { target.getBoundsInScreen(it) }
                return Find.Button(target, target.windowId, b)
            }
        }
        return null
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
        forEachNode(root) { n ->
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
            root.findAccessibilityNodeInfosByViewId("android:id/button1").firstOrNull { it.isEnabled && it.isVisibleToUser }?.let { return it }
            // 2) a confirm-worded button in another window, or in a window that shows the dialog title
            var hasTitle = false
            val cands = ArrayList<AccessibilityNodeInfo>()
            forEachNode(root) { n ->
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

    /** Polls [check] until it returns non-null, waking early on accessibility events. */
    private suspend fun <T : Any> waitFor(timeoutMs: Long, pollMs: Long, check: () -> T?): T? {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (true) {
            runCatching(check).getOrNull()?.let { return it }
            val left = deadline - System.currentTimeMillis()
            if (left <= 0) return null
            withTimeoutOrNull(minOf(pollMs, left)) { nudges.first() }
        }
    }

    private suspend fun finishRun(finish: String) {
        if (finish == "home") { performGlobalAction(GLOBAL_ACTION_HOME); return }
        // Return to where the user was: App info runs in its own task, so BACK leaves it.
        repeat(3) {
            val top = runCatching { rootInActiveWindow?.packageName?.toString() }.getOrNull()
            if (top == null || !isSettingsLike(top)) return
            performGlobalAction(GLOBAL_ACTION_BACK)
            delay(260)
        }
    }

    private fun isSettingsLike(pkg: String) = pkg == "com.android.settings" || pkg.contains("securitycenter") || pkg.contains("safecenter") ||
        pkg == "com.samsung.android.settings" || (Build.MANUFACTURER.equals("samsung", true) && pkg.startsWith("com.samsung.android.sm"))
}

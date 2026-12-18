package com.milad.frostpro.ui

import android.app.Activity
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.milad.frostpro.FrostApp
import com.milad.frostpro.core.AppIcons
import com.milad.frostpro.core.Perms
import com.milad.frostpro.core.WorkService
import com.milad.frostpro.engine.OemCompat
import com.milad.frostpro.engine.Report
import com.milad.frostpro.engine.Source
import com.milad.frostpro.engine.cache.CacheReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Tab { HOME, CACHE, SETTINGS }

/** Settings sub-pages. Switching or re-selecting a bottom tab always returns Settings to [ROOT]. */
enum class SettingsPage { ROOT, APPEARANCE, NEVER_CLOSE, ABOUT }

/** One app on Home: [kept] = left running on purpose (music / navigation / your VPN). */
data class RunItem(val pkg: String, val label: String, val kept: Kept? = null)
enum class Kept { BUSY, VPN }

data class PermSnapshot(
    val a11y: Boolean = true,
    val a11yStuck: Boolean = false,
    val usage: Boolean = true,
    val notifications: Boolean = true,
    val xiaomiDenied: Boolean = false,
)

/** The whole app's UI state (one instance per activity). Plain fields, Compose-observable. */
class AppState(val app: FrostApp, private val activity: Activity?) {
    init { if (activity != null) current = java.lang.ref.WeakReference(this) }
    companion object {
        /** The activity's state (emulator tests drive tabs and pages through it). */
        @Volatile var current: java.lang.ref.WeakReference<AppState>? = null
    }
    private val context: Context get() = activity ?: app
    private val scope get() = app.scope

    var tab by mutableStateOf(Tab.HOME)
        private set
    var settingsPage by mutableStateOf(SettingsPage.ROOT)
    var onboarding by mutableStateOf(!app.data.settings.onboardingDone.value)

    var running by mutableStateOf<List<RunItem>?>(null)
        private set
    var perms by mutableStateOf(PermSnapshot())
        private set
    var ramAvail by mutableStateOf(-1L)
        private set
    var ramTotal by mutableStateOf(-1L)
        private set
    /** Result of the last "Stop all" shown on Home until the next one. */
    var lastStop by mutableStateOf<Report?>(null)
    var lastCache by mutableStateOf<CacheReport?>(null)
    /** One-line message for the snackbar. */
    var message by mutableStateOf<String?>(null)

    private var refreshJob: Job? = null

    /** Bottom tab tap: a different tab or the same one again both reset Settings to its root page. */
    fun selectTab(t: Tab) {
        settingsPage = SettingsPage.ROOT
        tab = t
    }

    fun onResume() {
        refreshPerms()
        refreshRunning()
        // 2.0.2: right after FrostPro starts Android may still be connecting the service: look again after the grace time
        if (com.milad.frostpro.engine.a11y.FrostAccessibilityService.isConnecting(app)) scope.launch {
            kotlinx.coroutines.delay(com.milad.frostpro.engine.a11y.FrostAccessibilityService.BIND_GRACE_MS + 300)
            withContext(Dispatchers.Main) { refreshPerms() }
        }
    }

    fun refreshPerms() {
        val c = app
        perms = PermSnapshot(
            a11y = Perms.accessibility(c),
            a11yStuck = Perms.accessibilityStuck(c),
            usage = Perms.usage(c),
            notifications = Perms.notifications(c),
            xiaomiDenied = Perms.xiaomiNeeded() && Perms.xiaomi(c) == OemCompat.Perm.DENIED,
        )
    }

    fun refreshRunning() {
        refreshJob?.cancel()
        refreshJob = scope.launch {
            val plan = runCatching { app.engine.plan() }.getOrNull() ?: return@launch
            val vpn = plan.keptVpn.toSet()
            val list = plan.targets.map { RunItem(it, AppIcons.label(app, it)) } +
                plan.skippedBusy.map { RunItem(it, AppIcons.label(app, it), if (it in vpn) Kept.VPN else Kept.BUSY) }
            withContext(Dispatchers.Main) {
                running = list
                ramAvail = app.engine.availMem()
                ramTotal = app.engine.totalMem()
            }
        }
    }

    val busy: Boolean get() = app.engine.busy

    /** «بستن همه»: closes every app on the list (the kept ones stay). */
    fun stopAll() {
        if (app.engine.busy) { app.engine.cancel(); return }
        if (!perms.a11y) { Perms.openAccessibility(context); return }
        WorkService.confirmedTargets = running?.filter { it.kept == null }?.map { it.pkg }
        WorkService.start(context, WorkService.STOP_ALL, Source.USER)
    }

    fun onFinished(f: WorkService.Companion.Finished) {
        if (f.report != null) lastStop = f.report
        if (f.cache != null) lastCache = f.cache
        refreshRunning()
        refreshPerms()
    }

    // ---- never close ------------------------------------------------------------------------------------------

    fun neverClose(pkg: String, on: Boolean) {
        val st = app.data.settings
        st.toggleIn(st.exceptions, pkg, on)
        running = running?.let { l -> if (on) l.filterNot { it.pkg == pkg } else l }
        if (!on) refreshRunning()
    }

    fun finishOnboarding() {
        app.data.settings.onboardingDone.value = true
        app.data.settings.a11yDisclosureAccepted.value = true
        onboarding = false
        refreshPerms()
        refreshRunning()
    }
}

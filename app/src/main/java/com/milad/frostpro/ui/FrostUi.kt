package com.milad.frostpro.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.milad.frostpro.FrostApp
import com.milad.frostpro.R
import com.milad.frostpro.core.Actions
import com.milad.frostpro.core.WorkService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.milad.frostpro.engine.BackendId
import com.milad.frostpro.engine.Level
import com.milad.frostpro.engine.OpResult
import com.milad.frostpro.engine.Report
import com.milad.frostpro.engine.SkipReason
import com.milad.frostpro.engine.Source
import com.milad.frostpro.widget.FrostWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class MainTab(val label: Int, val icon: Int) {
    HOME(R.string.nav_home, R.drawable.ms_dashboard),
    APPS(R.string.nav_apps, R.drawable.ms_apps),
    FROZEN(R.string.nav_frozen, R.drawable.ms_ac_unit),
    SETTINGS(R.string.nav_settings, R.drawable.ms_settings),
}

sealed interface Route {
    data object Groups : Route
    data class GroupEdit(val id: String?) : Route
    data object Schedules : Route
    data class ScheduleEdit(val id: String?) : Route
    data object History : Route
    data object Stats : Route
    data class Setup(val backend: BackendId) : Route
    data object Backends : Route
    data class Lists(val kind: String) : Route
    data object Diagnostics : Route
    data object Onboarding : Route
    data object Licenses : Route
    /** Guided fix when the phone blocks App info from the background (Xiaomi pop-up permission etc.). */
    data object FixBackground : Route
    /** 1.2.0: Clear cache. */
    data object Cache : Route
}

/** A short result shown floating at the top. */
data class Banner(val title: String, val message: String, val error: Boolean = false, val icon: Int = R.drawable.ms_ac_unit,
                  val actionLabel: String? = null, val action: (() -> Unit)? = null, val id: Long = System.nanoTime())

/** App-wide UI state and actions (one per activity). */
class FrostUi(val app: FrostApp, val scope: CoroutineScope, private val context: Context, startTab: MainTab) {
    init { current = java.lang.ref.WeakReference(this) }

    companion object {
        /** The UI state of the newest MainActivity (used by the emulator end-to-end tests to open every screen). */
        @Volatile var current: java.lang.ref.WeakReference<FrostUi>? = null
            private set
    }

    val stack = mutableStateListOf<Route>()
    var tab by mutableStateOf(startTab)
    /** Package whose detail sheet is open. */
    var detail by mutableStateOf<String?>(null)
    var banner by mutableStateOf<Banner?>(null)
        private set
    private var bannerJob: Job? = null
    /** Set by the Apps tab while multi-selecting (hides the floating nav). */
    var selecting by mutableStateOf(false)

    fun push(r: Route) { if (stack.lastOrNull() != r) stack.add(r) }
    fun pop() { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) }
    fun popTo(r: Route) { stack.remove(r) }

    fun show(b: Banner) {
        banner = b
        bannerJob?.cancel()
        bannerJob = scope.launch { delay(if (b.action != null) 6000 else 3800); if (banner?.id == b.id) banner = null }
    }

    fun dismissBanner() { banner = null }

    private fun report(title: String, r: Report) {
        val noBackend = r.results.isNotEmpty() && r.results.all { it is OpResult.Skipped && it.reason == SkipReason.NO_BACKEND }
        if (noBackend) {
            show(Banner(context.getString(R.string.no_backend_title), context.getString(R.string.no_backend_text), error = true,
                icon = R.drawable.ms_warning, actionLabel = context.getString(R.string.set_up), action = { push(Route.Backends) }))
            return
        }
        if (r.failed.any { it.error == com.milad.frostpro.engine.RunControl.A11Y_NOT_RUNNING }) {
            show(Banner(context.getString(R.string.a11y_not_running_title), context.getString(R.string.a11y_not_running_text), error = true,
                icon = R.drawable.ms_warning, actionLabel = context.getString(R.string.open_a11y_settings), action = {
                    runCatching { context.startActivity(android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }))
            return
        }
        if (r.failed.any { it.error == com.milad.frostpro.engine.RunControl.LAUNCH_BLOCKED }) {
            show(Banner(context.getString(R.string.blocked_title), context.getString(R.string.blocked_text), error = true, icon = R.drawable.ms_warning,
                actionLabel = context.getString(R.string.fix_it), action = { push(Route.FixBackground) }))
            scope.launch { runCatching { FrostWidget.updateAll(context) } }
            return
        }
        val firstError = r.failed.firstOrNull()?.error
        val msg = Actions.summary(context, r) + if (firstError != null && r.done.isEmpty()) "\n" + com.milad.frostpro.ui.common.Reasons.localize(context, firstError) else ""
        show(Banner(title, msg, error = r.done.isEmpty() && r.failed.isNotEmpty(), icon = if (r.failed.isEmpty()) R.drawable.ms_task_alt else R.drawable.ms_warning,
            actionLabel = if (r.failed.isNotEmpty()) context.getString(R.string.details) else null,
            action = if (r.failed.isNotEmpty()) ({ push(Route.History) }) else null))
        scope.launch { runCatching { FrostWidget.updateAll(context) } }
    }

    fun freeze(pkgs: Collection<String>, level: Level? = null, source: Source = Source.USER) {
        if (pkgs.isEmpty()) return
        scope.launch {
            val r = app.engine.freeze(pkgs, level, source)
            report(context.getString(R.string.banner_frozen), r)
        }
    }

    fun unfreeze(pkgs: Collection<String>) {
        if (pkgs.isEmpty()) return
        scope.launch {
            val r = app.engine.unfreeze(pkgs, Source.USER)
            report(context.getString(R.string.banner_unfrozen), r)
        }
    }

    /** Targets waiting for the user's OK in the Boost dialog. */
    var boostConfirm by mutableStateOf<com.milad.frostpro.engine.BoostTargets.Selection?>(null)

    /** Boost: count the targets (off the main thread), show the count, then run in [WorkService]. */
    fun boost() {
        if (app.engine.busy) return
        scope.launch {
            val plan = withContext(Dispatchers.Default) {
                runCatching { app.engine.boostPlan() }.getOrDefault(com.milad.frostpro.engine.BoostTargets.Selection(emptyList(), emptyList()))
            }
            if (plan.targets.isEmpty()) {
                show(Banner(context.getString(R.string.notif_boost_title), context.getString(R.string.boost_nothing), icon = R.drawable.ms_task_alt))
                return@launch
            }
            boostConfirm = plan
        }
    }

    fun startBoost(plan: com.milad.frostpro.engine.BoostTargets.Selection) {
        boostConfirm = null
        WorkService.confirmedPlan = plan
        WorkService.start(context, WorkService.BOOST, Source.BOOST)
    }

    /** Clear cache: apps waiting for the user's OK in the confirm dialog (null = no dialog). */
    var cacheConfirm by mutableStateOf<List<String>?>(null)

    /** Asks before clearing [pkgs] (the confirm dialog shows the size and, for Accessibility, the time it takes). */
    fun askCleanCache(pkgs: List<String>) {
        if (app.engine.busy) { show(Banner(context.getString(R.string.cache_title), context.getString(R.string.busy_already), icon = R.drawable.ms_cleaning_services)); return }
        if (pkgs.isEmpty()) {
            // nothing to clear in other apps: still sweep FrostPro's own cache quietly
            scope.launch(Dispatchers.IO) { app.engine.cache.clearOwnCache() }
            show(Banner(context.getString(R.string.cache_title), context.getString(R.string.cache_all_clean), icon = R.drawable.ms_task_alt))
            return
        }
        cacheConfirm = pkgs
    }

    fun startCleanCache(pkgs: List<String>) {
        cacheConfirm = null
        WorkService.confirmedCache = pkgs
        WorkService.start(context, WorkService.CLEAN_CACHE, Source.USER)
    }

    /** 1.2.0: the first Accessibility clean was a one-app test run; the dialog shows its result (null = no dialog). */
    var cacheTrial by mutableStateOf<com.milad.frostpro.engine.cache.CacheReport?>(null)

    /** The user checked the test app and said it was right: remember it and clean the apps that waited. */
    fun continueCacheTrial(r: com.milad.frostpro.engine.cache.CacheReport) {
        cacheTrial = null
        app.engine.cache.approveTrial()
        if (r.trialRemaining.isNotEmpty()) startCleanCache(r.trialRemaining)
    }

    fun stopCacheTrial() {
        cacheTrial = null
        app.engine.cache.dismissTrial()
    }

    private fun cacheReport(title: String, r: com.milad.frostpro.engine.cache.CacheReport) {
        if (r.trial) { cacheTrial = r; return }
        if (r.failed.any { it.error == com.milad.frostpro.engine.RunControl.LAUNCH_BLOCKED }) {
            show(Banner(context.getString(R.string.blocked_title), context.getString(R.string.blocked_text), error = true, icon = R.drawable.ms_warning,
                actionLabel = context.getString(R.string.fix_it), action = { push(Route.FixBackground) }))
            return
        }
        val bad = r.cleaned.isEmpty() && r.failed.isNotEmpty()
        show(Banner(title, com.milad.frostpro.core.CacheTexts.summary(context, r), error = bad,
            icon = if (r.failed.isEmpty()) R.drawable.ms_cleaning_services else R.drawable.ms_warning,
            actionLabel = if (r.failed.isNotEmpty()) context.getString(R.string.details) else null,
            action = if (r.failed.isNotEmpty()) ({ push(Route.History) }) else null))
    }

    /** Results of jobs run by [WorkService] while the app is on screen. */
    suspend fun listenForResults() {
        WorkService.finished.collect { f ->
            if (f.action == WorkService.CLEAN_CACHE) {
                val c = f.cache
                if (c == null) show(Banner(f.title, context.getString(R.string.work_timed_out), error = true, icon = R.drawable.ms_warning))
                else cacheReport(f.title, c)
                return@collect
            }
            val r = f.report
            if (r == null) show(Banner(f.title, context.getString(R.string.work_timed_out), error = true, icon = R.drawable.ms_warning))
            else report(f.title, r)
        }
    }

    fun freezeList() {
        val list = app.data.settings.frostList.value
        if (list.isEmpty()) {
            show(Banner(context.getString(R.string.frost_list_empty_title), context.getString(R.string.frost_list_empty_text), icon = R.drawable.ms_checklist))
            return
        }
        if (app.engine.busy) return
        WorkService.start(context, WorkService.FREEZE_LIST, Source.USER)
    }

    fun unfreezeAll() {
        scope.launch { report(context.getString(R.string.notif_unfreeze_title), Actions.unfreezeAll(context, Source.USER, toast = false)) }
    }

    fun launch(pkg: String) {
        scope.launch {
            if (!app.engine.unfreezeAndLaunch(pkg, Source.USER))
                show(Banner(context.getString(R.string.launch_failed_title), context.getString(R.string.launch_failed), error = true, icon = R.drawable.ms_warning))
        }
    }

    fun group(id: String, freeze: Boolean) {
        scope.launch {
            val r = Actions.freezeGroup(context, id, Source.USER, freeze, toast = false) ?: return@launch
            report(app.data.groups.get(id)?.name ?: "", r)
        }
    }
}

val LocalUi = staticCompositionLocalOf<FrostUi> { error("FrostUi not provided") }

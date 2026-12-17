package com.milad.frostpro.core

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.service.quicksettings.TileService
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.milad.frostpro.FrostApp
import com.milad.frostpro.R
import com.milad.frostpro.engine.Progress
import com.milad.frostpro.engine.Report
import com.milad.frostpro.engine.Source
import com.milad.frostpro.engine.Watchdog
import com.milad.frostpro.engine.a11y.FrostAccessibilityService
import com.milad.frostpro.tiles.BoostTileService
import com.milad.frostpro.tiles.FreezeListTileService
import com.milad.frostpro.ui.common.AppLocale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Runs long one-shot jobs (Boost, Freeze list, a schedule, a notification / tile / widget / shortcut / API action)
 * in a foreground service, never inside a BroadcastReceiver: 1.0.0 held `goAsync()` for the whole accessibility run,
 * which Android reports as "FrostPro isn't responding" after ~10 s. Shows live progress with a Cancel button, has an
 * overall watchdog, and posts the result.
 *
 * Starting it is allowed from a notification action, a tile, a widget, a shortcut, an exact alarm and from the app;
 * when Android still refuses a foreground start, the same job runs in the app process without the notification.
 */
class WorkService : Service() {

    companion object {
        const val BOOST = "com.milad.frostpro.work.BOOST"
        const val FREEZE_LIST = "com.milad.frostpro.work.FREEZE_LIST"
        const val FREEZE_ONE = "com.milad.frostpro.work.FREEZE_ONE"
        const val FREEZE_GROUP = "com.milad.frostpro.work.FREEZE_GROUP"
        const val UNFREEZE_ALL = "com.milad.frostpro.work.UNFREEZE_ALL"
        const val SCHEDULE = "com.milad.frostpro.work.SCHEDULE"
        const val CANCEL = "com.milad.frostpro.work.CANCEL"
        /** 1.2.0: clear cache. arg null = automatic selection (tile / schedule / unlock), else [confirmedCache]. */
        const val CLEAN_CACHE = "com.milad.frostpro.work.CLEAN_CACHE"
        /** 1.3.0: Freeze list / Boost, then lock the phone. */
        const val FREEZE_LOCK = "com.milad.frostpro.work.FREEZE_LOCK"
        const val BOOST_LOCK = "com.milad.frostpro.work.BOOST_LOCK"
        /** 1.3.0: force-stop the app on screen (arg = package, or null = the app the user just left). */
        const val CLOSE_CURRENT = "com.milad.frostpro.work.CLOSE_CURRENT"
        /** 1.3.0: Boost everything except arg, then open arg. */
        const val BOOST_OPEN = "com.milad.frostpro.work.BOOST_OPEN"

        private const val EXTRA_SOURCE = "source"
        private const val EXTRA_ARG = "arg"

        /** Finished jobs, for the in-app banner. */
        data class Finished(val action: String, val title: String, val report: Report?,
                            val cache: com.milad.frostpro.engine.cache.CacheReport? = null)
        private val _finished = MutableSharedFlow<Finished>(extraBufferCapacity = 8)
        val finished: SharedFlow<Finished> = _finished.asSharedFlow()

        /** Targets the user confirmed in the app (Boost count dialog), consumed by the next BOOST job. */
        @Volatile var confirmedPlan: com.milad.frostpro.engine.BoostTargets.Selection? = null

        /** Apps the user picked on the Clear-cache screen, consumed by the next CLEAN_CACHE job (null = automatic). */
        @Volatile var confirmedCache: List<String>? = null

        @Volatile private var inlineJob: Job? = null

        fun intent(context: Context, action: String, source: Source, arg: String? = null): Intent =
            Intent(context, WorkService::class.java).setAction(action).putExtra(EXTRA_SOURCE, source.key).apply { if (arg != null) putExtra(EXTRA_ARG, arg) }

        /** Starts [action]; returns false only when nothing could be started. */
        fun start(context: Context, action: String, source: Source, arg: String? = null): Boolean {
            val i = intent(context, action, source, arg)
            val ok = runCatching { ContextCompat.startForegroundService(context, i); true }.getOrElse { e ->
                CrashLog.write(context, "WorkService start ($action) — running in process", e)
                false
            }
            if (ok) return true
            // Fallback: same job, no foreground notification (the app process is alive right now).
            val app = FrostApp.from(context)
            if (inlineJob?.isActive == true) return false
            inlineJob = app.scope.launch { Runner(context.applicationContext, null).run(action, source, arg) }
            return true
        }

        /** For notification actions: a PendingIntent that starts the service directly (no receiver in between). */
        fun pending(context: Context, action: String, req: Int, source: Source = Source.NOTIFICATION, arg: String? = null): PendingIntent =
            PendingIntent.getForegroundService(context, req, intent(context, action, source, arg), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

        fun cancelIntent(context: Context): PendingIntent =
            PendingIntent.getService(context, 97, Intent(context, WorkService::class.java).setAction(CANCEL), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == CANCEL) {
            FrostApp.from(this).engine.cancel()
            if (job?.isActive != true) stopSelf(startId)
            return START_NOT_STICKY
        }
        // A foreground-service start must call startForeground() promptly, whatever happens next.
        if (!goForeground(Notifications.workProgress(this, null, null, 0))) {
            // Not allowed in the foreground: run in the process instead.
            if (action != null) start0Inline(action, intent)
            stopSelf(startId)
            return START_NOT_STICKY
        }
        if (action == null) { stopSelf(startId); return START_NOT_STICKY }
        val app = FrostApp.from(this)
        if (job?.isActive == true || app.engine.busy) {
            toast(getString(R.string.busy_already))
            if (job?.isActive != true) { stopForegroundCompat(); stopSelf(startId) }
            return START_NOT_STICKY
        }
        val source = Source.entries.firstOrNull { it.key == intent.getStringExtra(EXTRA_SOURCE) } ?: Source.NOTIFICATION
        val arg = intent.getStringExtra(EXTRA_ARG)
        job = scope.launch {
            try {
                Runner(this@WorkService, this@WorkService).run(action, source, arg)
            } finally {
                withContext(kotlinx.coroutines.NonCancellable) { stopForegroundCompat(); stopSelf() }
            }
        }
        return START_NOT_STICKY
    }

    private fun start0Inline(action: String, intent: Intent) {
        val source = Source.entries.firstOrNull { it.key == intent.getStringExtra(EXTRA_SOURCE) } ?: Source.NOTIFICATION
        val arg = intent.getStringExtra(EXTRA_ARG)
        FrostApp.from(this).scope.launch { Runner(applicationContext, null).run(action, source, arg) }
    }

    private fun goForeground(n: Notification): Boolean = runCatching {
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, Notifications.ID_WORK, n, type)
        true
    }.getOrElse { e ->
        CrashLog.write(this, "WorkService startForeground", e)
        false
    }

    private fun stopForegroundCompat() = runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }

    private fun toast(msg: String) = scope.launch(Dispatchers.Main) { Toast.makeText(applicationContext, msg, Toast.LENGTH_SHORT).show() }

    override fun onDestroy() {
        // The job keeps the engine's cleanup (cover, BACK) in a NonCancellable block.
        scope.cancel()
        super.onDestroy()
    }

    /** The job itself; [service] null = running in the app process without a notification. */
    private class Runner(private val context: Context, private val service: WorkService?) {
        private val app = FrostApp.from(context)

        suspend fun run(action0: String, source: Source, arg: String?) {
            val engine = app.engine
            // 1.3.0: "… & lock" = the same job, then the lock screen. The "lock when done" option does the same for
            // Freeze list / Boost started outside the app.
            val lockAfter = com.milad.frostpro.engine.LockPolicy.lockAfter(
                explicit = action0 == FREEZE_LOCK || action0 == BOOST_LOCK,
                option = app.data.settings.lockAfterRuns.value,
                listOrBoost = action0 == BOOST || action0 == FREEZE_LIST,
                source = source,
            )
            val action = when (action0) { FREEZE_LOCK -> FREEZE_LIST; BOOST_LOCK -> BOOST; else -> action0 }
            if (action == CLOSE_CURRENT) { closeCurrent(source, arg); return }
            if (action == BOOST_OPEN) { boostOpen(source, arg); return }
            val title = when (action) {
                BOOST -> context.getString(R.string.notif_boost_title)
                FREEZE_LIST -> context.getString(R.string.notif_freeze_list_title)
                UNFREEZE_ALL -> context.getString(R.string.notif_unfreeze_title)
                SCHEDULE -> app.data.schedules.get(arg.orEmpty())?.let { context.getString(R.string.notif_schedule_title, it.name) } ?: context.getString(R.string.app_name)
                CLEAN_CACHE -> context.getString(R.string.cache_title)
                FREEZE_GROUP -> app.data.groups.get(arg.orEmpty())?.name ?: context.getString(R.string.app_name)
                else -> context.getString(R.string.banner_frozen)
            }
            // live progress in the notification (throttled)
            val progressJob = if (service != null) CoroutineScope(Dispatchers.Default).launch {
                var last = 0L
                engine.progress.collect { p ->
                    val now = SystemClock.uptimeMillis()
                    if (p == null || now - last < 350) return@collect
                    last = now
                    runCatching {
                        NotificationManagerCompat.from(context).notify(Notifications.ID_WORK, Notifications.workProgress(context, p, title, p.total))
                    }
                }
            } else null
            if (action == CLEAN_CACHE) {
                try { runCache(source, title) } finally { progressJob?.cancel() }
                return
            }
            val report: Report? = try {
                // Count first so the budget fits the batch (an accessibility run takes ~1-1.5 s per app).
                val plan = if (action == BOOST) (confirmedPlan.also { confirmedPlan = null } ?: engine.boostPlan()) else null
                val targets = plan?.targets
                val n = targets?.size ?: when (action) {
                    FREEZE_LIST -> app.data.settings.frostList.value.size
                    else -> 50
                }
                if (service != null && targets != null) runCatching {
                    NotificationManagerCompat.from(context).notify(Notifications.ID_WORK,
                        Notifications.workProgress(context, Progress(n, 0, null, null, null, Progress.Verb.BOOST), title, n))
                }
                val budget = Watchdog.batchBudgetMs(n)
                withTimeoutOrNull(budget) {
                    when (action) {
                        BOOST -> Actions.boost(context, source, toast = false, targets = targets, skippedBusy = plan?.skippedBusy)
                        FREEZE_LIST -> Actions.freezeList(context, source, toast = false)
                        UNFREEZE_ALL -> Actions.unfreezeAll(context, source, toast = false)
                        FREEZE_GROUP -> arg?.let { Actions.freezeGroup(context, it, source, toast = false) }
                        FREEZE_ONE -> arg?.let { engine.freeze(listOf(it), null, source) }
                        SCHEDULE -> arg?.let { id -> app.data.schedules.get(id)?.let { Schedules.run(context, it, notify = false) } }
                        else -> null
                    }
                }.also { if (it == null) CrashLog.write(context, "WorkService watchdog: $action exceeded ${budget / 1000}s", RuntimeException("watchdog")) }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                CrashLog.write(context, "WorkService $action", e)
                null
            } finally {
                progressJob?.cancel()
            }
            runCatching { com.milad.frostpro.widget.FrostWidget.updateAll(context) }
            if (report != null) ActionTileState.last = Actions.summary(context, report)
            refreshTiles()
            _finished.tryEmit(Finished(action, title, report))
            val inApp = com.milad.frostpro.MainActivity.visible
            when {
                report == null -> if (!inApp) toastMain(context.getString(R.string.work_timed_out))
                inApp -> {} // the app shows a banner
                else -> {
                    if (app.data.settings.notifyResults.value || source == Source.NOTIFICATION) Notifications.result(context, title, report)
                    if (source != Source.SCHEDULE && source != Source.API) toastMain("$title — ${Actions.summary(context, report)}")
                }
            }
            if (!inApp && report?.failed?.any { it.error == com.milad.frostpro.engine.RunControl.A11Y_NOT_RUNNING } == true) {
                Notifications.a11yNotRunning(context)
            }
            if (FrostAccessibilityService.launchBlocked.value && report?.failed?.any { it.error == com.milad.frostpro.engine.RunControl.LAUNCH_BLOCKED } == true) {
                Notifications.launchBlocked(context)
            }
            if (lockAfter) {
                kotlinx.coroutines.delay(800) // let the accessibility run go Back / Home first
                if (!com.milad.frostpro.engine.ScreenLock.lock(context) && !com.milad.frostpro.engine.CallGuard.inCall(context)) toastMain(context.getString(R.string.lock_unavailable))
            }
        }

        /** 1.3.0: force-stop the app on screen / the app the user just left (tile, shortcut). */
        private suspend fun closeCurrent(source: Source, arg: String?) {
            val title = context.getString(R.string.close_app_title)
            val pkg = arg ?: com.milad.frostpro.engine.ForegroundPicker.current(context)
            if (pkg == null) { toastMain(context.getString(R.string.close_nothing)); return }
            val label = app.engine.inspector.label(pkg)
            if (app.engine.guard.isProtected(pkg, app.data.settings.protectDefaults.value)) {
                toastMain(context.getString(R.string.close_protected, label)); return
            }
            // Go Home first: App info must not open on top of the app that is being closed.
            FrostAccessibilityService.instance?.leaveToHome()
            val report = try {
                withTimeoutOrNull(Watchdog.batchBudgetMs(1)) {
                    app.engine.freeze(listOf(pkg), com.milad.frostpro.engine.Level.FORCE_STOP, source, skipForeground = false)
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                CrashLog.write(context, "WorkService close current", e); null
            }
            runCatching { com.milad.frostpro.widget.FrostWidget.updateAll(context) }
            _finished.tryEmit(Finished(CLOSE_CURRENT, title, report))
            if (report != null) {
                ActionTileState.last = Actions.summary(context, report)
                toastMain(if (report.done.isNotEmpty()) context.getString(R.string.close_done, label) else "$title — ${Actions.summary(context, report)}")
            } else toastMain(context.getString(R.string.work_timed_out))
            refreshTiles()
        }

        /** 1.3.0 "Boost & open" (game mode lite): Boost every other app, then open [arg]. */
        private suspend fun boostOpen(source: Source, arg: String?) {
            val pkg = arg ?: return
            val title = context.getString(R.string.boost_open_title)
            val plan = runCatching { app.engine.boostPlan() }.getOrNull()
            val targets = plan?.targets.orEmpty().filter { it != pkg }
            if (service != null) runCatching {
                NotificationManagerCompat.from(context).notify(Notifications.ID_WORK,
                    Notifications.workProgress(context, Progress(targets.size.coerceAtLeast(1), 0, null, null, null, Progress.Verb.BOOST), title, targets.size))
            }
            val report = if (targets.isEmpty()) null else try {
                withTimeoutOrNull(Watchdog.batchBudgetMs(targets.size)) {
                    Actions.boost(context, source, toast = false, targets = targets, skippedBusy = plan?.skippedBusy)
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                CrashLog.write(context, "WorkService boost & open", e); null
            }
            if (report != null) ActionTileState.last = Actions.summary(context, report)
            _finished.tryEmit(Finished(BOOST_OPEN, title, report))
            kotlinx.coroutines.delay(400)
            if (!app.engine.unfreezeAndLaunch(pkg, source)) toastMain(context.getString(R.string.launch_failed))
            else if (report != null && report.freedBytes > 0) toastMain("$title — ${Actions.summary(context, report)}")
        }

        /** Clear cache (1.2.0): same notification progress / Cancel / banner path as the freeze jobs. */
        private suspend fun runCache(source: Source, title: String) {
            val cleaner = app.engine.cache
            val picked = confirmedCache.also { confirmedCache = null }
            // A scheduled clean with only Accessibility needs the screen: wait for the next unlock instead of failing.
            if (picked == null && source == Source.SCHEDULE && cleaner.backend() == com.milad.frostpro.engine.cache.CacheBackend.ACCESSIBILITY &&
                (!com.milad.frostpro.engine.ScreenState.usable(context) || com.milad.frostpro.engine.CallGuard.inCall(context))) {
                app.data.settings.cachePending.value = true
                runCatching { Automation.sync(context) }
                app.data.history.add(com.milad.frostpro.data.HistoryEntry(System.currentTimeMillis(), "info", "", context.getString(R.string.cache_title),
                    com.milad.frostpro.engine.BackendId.ACCESSIBILITY.key, com.milad.frostpro.engine.cache.CacheCleaner.METHOD, true, "queued until unlock"))
                return
            }
            if (service != null) runCatching {
                val n = picked?.size ?: 0
                NotificationManagerCompat.from(context).notify(Notifications.ID_WORK,
                    Notifications.workProgress(context, if (n > 0) Progress(n, 0, null, null, null, Progress.Verb.CLEAN_CACHE) else null, title, n))
            }
            val budget = Watchdog.batchBudgetMs(picked?.size ?: 120, perAppMs = 20_000)
            val report = try {
                withTimeoutOrNull(budget) { cleaner.clean(picked, source) }
                    .also { if (it == null) CrashLog.write(context, "WorkService watchdog: clean cache exceeded ${budget / 1000}s", RuntimeException("watchdog")) }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                CrashLog.write(context, "WorkService clean cache", e)
                null
            }
            if (report != null) ActionTileState.last = CacheTexts.summary(context, report)
            refreshTiles()
            runCatching { com.milad.frostpro.widget.FrostWidget.updateAll(context) }
            _finished.tryEmit(Finished(CLEAN_CACHE, title, null, report))
            val inApp = com.milad.frostpro.MainActivity.visible
            when {
                report == null -> if (!inApp) toastMain(context.getString(R.string.work_timed_out))
                inApp -> {}
                // the one-app test run always tells the user, whatever started it: the rest waits for his OK in the app
                report.trial -> Notifications.text(context, title, context.getString(R.string.cache_trial_notif))
                else -> {
                    if (app.data.settings.notifyResults.value || source == Source.NOTIFICATION) Notifications.text(context, title, CacheTexts.summary(context, report))
                    if (source != Source.SCHEDULE && source != Source.API) toastMain("$title — ${CacheTexts.summary(context, report)}")
                }
            }
            if (FrostAccessibilityService.launchBlocked.value && report?.failed?.any { it.error == com.milad.frostpro.engine.RunControl.LAUNCH_BLOCKED } == true) {
                Notifications.launchBlocked(context)
            }
        }

        private suspend fun toastMain(msg: String) = withContext(Dispatchers.Main) {
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
        }

        private fun refreshTiles() {
            runCatching { TileService.requestListeningState(context, ComponentName(context, BoostTileService::class.java)) }
            runCatching { TileService.requestListeningState(context, ComponentName(context, FreezeListTileService::class.java)) }
            runCatching { TileService.requestListeningState(context, ComponentName(context, com.milad.frostpro.tiles.CacheTileService::class.java)) }
            runCatching { TileService.requestListeningState(context, ComponentName(context, com.milad.frostpro.tiles.FreezeLockTileService::class.java)) }
            runCatching { TileService.requestListeningState(context, ComponentName(context, com.milad.frostpro.tiles.BoostLockTileService::class.java)) }
            runCatching { TileService.requestListeningState(context, ComponentName(context, com.milad.frostpro.tiles.CloseAppTileService::class.java)) }
        }
    }
}

/** Last one-shot result, shown as the tile subtitle. */
object ActionTileState {
    @Volatile var last: String? = null
}

/** Progress text "3 of 12" in locale digits. */
internal fun progressCount(context: Context, p: Progress?, total: Int): String {
    val i = ((p?.index ?: 0) + 1).coerceAtMost(total.coerceAtLeast(1))
    return context.getString(R.string.progress_of, AppLocale.num(i), AppLocale.num(total))
}

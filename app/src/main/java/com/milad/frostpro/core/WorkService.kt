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
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.milad.frostpro.FrostApp
import com.milad.frostpro.MainActivity
import com.milad.frostpro.R
import com.milad.frostpro.engine.Report
import com.milad.frostpro.engine.RunControl
import com.milad.frostpro.engine.Source
import com.milad.frostpro.engine.Watchdog
import com.milad.frostpro.engine.a11y.FrostAccessibilityService
import com.milad.frostpro.engine.cache.CacheReport
import com.milad.frostpro.ui.AppLocale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Runs "Stop all" and "Clear cache" in a foreground service (never inside a receiver: 1.0.0's ANR), with live progress
 * and Cancel in the notification, an overall watchdog, and the result as a banner in the app or a notification.
 */
class WorkService : Service() {

    companion object {
        const val STOP_ALL = "com.milad.frostpro.work.STOP_ALL"
        const val CLEAN_CACHE = "com.milad.frostpro.work.CLEAN_CACHE"
        const val CANCEL = "com.milad.frostpro.work.CANCEL"
        private const val EXTRA_SOURCE = "source"

        data class Finished(val action: String, val report: Report? = null, val cache: CacheReport? = null)
        private val _finished = MutableSharedFlow<Finished>(extraBufferCapacity = 8)
        val finished: SharedFlow<Finished> = _finished.asSharedFlow()

        /** The list the user saw on Home (consumed by the next STOP_ALL; null = find the running apps now). */
        @Volatile var confirmedTargets: List<String>? = null
        /** Apps ticked on the Cache screen (consumed by the next CLEAN_CACHE; null = automatic selection). */
        @Volatile var confirmedCache: List<String>? = null

        @Volatile private var inlineJob: Job? = null

        fun intent(context: Context, action: String, source: Source): Intent =
            Intent(context, WorkService::class.java).setAction(action).putExtra(EXTRA_SOURCE, source.key)

        /** Starts [action]; when Android refuses a foreground start, the same job runs in the app process. */
        fun start(context: Context, action: String, source: Source): Boolean {
            val ok = runCatching { ContextCompat.startForegroundService(context, intent(context, action, source)); true }.getOrElse { e ->
                CrashLog.write(context, "WorkService start ($action) — running in process", e); false
            }
            if (ok) return true
            if (inlineJob?.isActive == true) return false
            inlineJob = FrostApp.from(context).scope.launch { Runner(context.applicationContext, null).run(action, source) }
            return true
        }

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
        val title = getString(if (action == CLEAN_CACHE) R.string.cache_title else R.string.stop_all)
        if (!goForeground(Notifications.workProgress(this, null, title))) {
            val source = Source.entries.firstOrNull { it.key == intent?.getStringExtra(EXTRA_SOURCE) } ?: Source.USER
            if (action != null) FrostApp.from(this).scope.launch { Runner(applicationContext, null).run(action, source) }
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
        val source = Source.entries.firstOrNull { it.key == intent.getStringExtra(EXTRA_SOURCE) } ?: Source.USER
        job = scope.launch {
            try { Runner(this@WorkService, this@WorkService).run(action, source) }
            finally { withContext(NonCancellable) { stopForegroundCompat(); stopSelf() } }
        }
        return START_NOT_STICKY
    }

    private fun goForeground(n: Notification): Boolean = runCatching {
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, Notifications.ID_WORK, n, type); true
    }.getOrElse { e -> CrashLog.write(this, "WorkService startForeground", e); false }

    private fun stopForegroundCompat() = runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }

    private fun toast(msg: String) = scope.launch(Dispatchers.Main) { Toast.makeText(applicationContext, msg, Toast.LENGTH_SHORT).show() }

    override fun onDestroy() { scope.cancel(); super.onDestroy() }

    /** The job itself; [service] null = running in the app process without a notification. */
    private class Runner(private val context: Context, private val service: WorkService?) {
        private val app = FrostApp.from(context)

        suspend fun run(action: String, source: Source) {
            val title = context.getString(if (action == CLEAN_CACHE) R.string.cache_title else R.string.stop_all)
            val progressJob = if (service != null) CoroutineScope(Dispatchers.Default).launch {
                var last = 0L
                app.engine.progress.collect { p ->
                    val now = SystemClock.uptimeMillis()
                    if (p == null || now - last < 300) return@collect
                    last = now
                    runCatching { NotificationManagerCompat.from(context).notify(Notifications.ID_WORK, Notifications.workProgress(context, p, title)) }
                }
            } else null
            try {
                if (action == CLEAN_CACHE) runCache(source, title) else runStop(source, title)
            } finally { progressJob?.cancel() }
            refreshTile(context)
        }

        private suspend fun runStop(source: Source, title: String) {
            val engine = app.engine
            val report: Report? = try {
                val targets = confirmedTargets.also { confirmedTargets = null } ?: engine.plan().targets
                withTimeoutOrNull(Watchdog.batchBudgetMs(targets.size)) { engine.stopAll(source, targets) }
                    .also { if (it == null) CrashLog.write(context, "WorkService watchdog: stop all exceeded", RuntimeException("watchdog")) }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                CrashLog.write(context, "WorkService stop all", e); null
            }
            _finished.tryEmit(Finished(STOP_ALL, report = report))
            val inApp = MainActivity.visible
            when {
                report == null -> if (!inApp) toastMain(context.getString(R.string.work_timed_out))
                inApp -> {}
                else -> {
                    val summary = Summaries.stop(context, report)
                    if (app.data.settings.notifyResults.value) Notifications.text(context, title, summary)
                    toastMain(summary)
                }
            }
            if (!inApp && report?.failed?.any { it.error == RunControl.A11Y_NOT_RUNNING } == true) Notifications.a11yNotRunning(context)
            if (FrostAccessibilityService.launchBlocked.value && report?.failed?.any { it.error == RunControl.LAUNCH_BLOCKED } == true) Notifications.launchBlocked(context)
        }

        private suspend fun runCache(source: Source, title: String) {
            val cleaner = app.engine.cache
            val picked = confirmedCache.also { confirmedCache = null }
            val budget = Watchdog.batchBudgetMs(picked?.size ?: 120, perAppMs = 20_000)
            val report = try {
                withTimeoutOrNull(budget) { cleaner.clean(picked, source) }
                    .also { if (it == null) CrashLog.write(context, "WorkService watchdog: clean cache exceeded", RuntimeException("watchdog")) }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                CrashLog.write(context, "WorkService clean cache", e); null
            }
            _finished.tryEmit(Finished(CLEAN_CACHE, cache = report))
            val inApp = MainActivity.visible
            when {
                report == null -> if (!inApp) toastMain(context.getString(R.string.work_timed_out))
                inApp -> {}
                report.trial -> Notifications.text(context, title, context.getString(R.string.cache_trial_notif))
                else -> if (app.data.settings.notifyResults.value) Notifications.text(context, title, CacheTexts.summary(context, report))
            }
            if (FrostAccessibilityService.launchBlocked.value && report?.failed?.any { it.error == RunControl.LAUNCH_BLOCKED } == true) Notifications.launchBlocked(context)
        }

        private suspend fun toastMain(msg: String) = withContext(Dispatchers.Main) { Toast.makeText(context, msg, Toast.LENGTH_LONG).show() }
    }
}

fun refreshTile(context: Context) {
    runCatching { TileService.requestListeningState(context, ComponentName(context, StopAllTileService::class.java)) }
}

/** Short human summaries of a run (banner, notification, toast, tile). */
object Summaries {
    @Volatile var last: String? = null

    fun stop(context: Context, r: Report): String {
        val closed = r.done.count { it.note == null || !(it.note!!.startsWith(RunControl.NOT_RUNNING) || it.note!!.startsWith(RunControl.ALREADY_STOPPED)) }
        val parts = ArrayList<String>()
        when {
            r.done.isEmpty() && r.failed.isEmpty() && r.skipped.any { it.reason == com.milad.frostpro.engine.SkipReason.NO_BACKEND } ->
                parts += context.getString(R.string.result_needs_a11y)
            r.done.isEmpty() && r.failed.isEmpty() && r.skipped.any { it.reason == com.milad.frostpro.engine.SkipReason.QUEUED } ->
                parts += context.getString(R.string.result_queued)
            closed == 0 && r.failed.isEmpty() -> parts += context.getString(R.string.result_nothing)
            else -> parts += context.resources.getQuantityString(R.plurals.result_closed, closed, AppLocale.num(closed))
        }
        if (r.freedBytes > 0) parts += context.getString(R.string.result_freed, AppLocale.sizePlain(context, r.freedBytes))
        if (r.failed.isNotEmpty()) parts += context.getString(R.string.result_failed, AppLocale.num(r.failed.size))
        if (r.skipped.any { it.reason == com.milad.frostpro.engine.SkipReason.CANCELLED }) parts += context.getString(R.string.result_cancelled)
        return parts.joinToString(" · ").also { last = it }
    }
}

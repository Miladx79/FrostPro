package com.milad.frostpro.core

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.milad.frostpro.MainActivity
import com.milad.frostpro.R
import com.milad.frostpro.engine.Report
import com.milad.frostpro.ui.common.AppLocale

object Notifications {
    const val CH_AUTOMATION = "automation"
    const val CH_RESULTS = "results"
    const val CH_APPS = "new_apps"
    const val CH_UPDATES = "updates"
    const val CH_PROGRESS = "progress"

    const val ID_AUTOMATION = 1
    const val ID_RESULT = 2
    const val ID_UPDATE = 3
    const val ID_WORK = 4
    const val ID_SETUP = 5
    private const val ID_NEW_APP_BASE = 1000

    const val EXTRA_OPEN = "open"

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannels(listOf(
            NotificationChannel(CH_AUTOMATION, context.getString(R.string.ch_automation), NotificationManager.IMPORTANCE_MIN).apply {
                description = context.getString(R.string.ch_automation_desc); setShowBadge(false)
            },
            NotificationChannel(CH_RESULTS, context.getString(R.string.ch_results), NotificationManager.IMPORTANCE_LOW).apply {
                description = context.getString(R.string.ch_results_desc); setShowBadge(false)
            },
            NotificationChannel(CH_APPS, context.getString(R.string.ch_new_apps), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = context.getString(R.string.ch_new_apps_desc)
            },
            NotificationChannel(CH_UPDATES, context.getString(R.string.ch_updates), NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(CH_PROGRESS, context.getString(R.string.ch_progress), NotificationManager.IMPORTANCE_LOW).apply {
                description = context.getString(R.string.ch_progress_desc); setShowBadge(false)
            },
        ))
    }

    fun canPost(context: Context): Boolean =
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()

    fun openApp(context: Context, open: String? = null, req: Int = 0): PendingIntent = PendingIntent.getActivity(
        context, req, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .apply { if (open != null) putExtra(EXTRA_OPEN, open) },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun action(context: Context, action: String, req: Int, pkg: String? = null): PendingIntent = PendingIntent.getBroadcast(
        context, req, Intent(context, NotificationActionReceiver::class.java).setAction(action).apply { if (pkg != null) putExtra("pkg", pkg) },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** The ongoing automation notification (Boost / Freeze list actions). */
    fun automation(context: Context, text: String): Notification =
        NotificationCompat.Builder(context, CH_AUTOMATION)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.notif_automation_title))
            .setContentText(text)
            .setOngoing(true)
            .setSilent(true)
            .setShowWhen(false)
            .setContentIntent(openApp(context))
            .setColor(0xFF2459D1.toInt())
            // Straight to the foreground service: a receiver must not run a long job (1.0.0 ANR).
            .addAction(0, context.getString(R.string.action_boost), WorkService.pending(context, WorkService.BOOST, 11))
            .addAction(0, context.getString(R.string.action_freeze_list), WorkService.pending(context, WorkService.FREEZE_LIST, 12))
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()

    /** Ongoing progress of a [WorkService] job, with Cancel. [p] null = preparing. */
    fun workProgress(context: Context, p: com.milad.frostpro.engine.Progress?, title: String?, total: Int): Notification {
        val b = NotificationCompat.Builder(context, CH_PROGRESS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title ?: context.getString(R.string.working))
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setColor(0xFF2459D1.toInt())
            .setContentIntent(openApp(context))
            .addAction(0, context.getString(R.string.cancel), WorkService.cancelIntent(context))
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        if (p == null || total <= 0) {
            b.setContentText(context.getString(R.string.preparing)).setProgress(0, 0, true)
        } else {
            val parts = listOfNotNull(progressCount(context, p, total), p.label)
            b.setContentText(com.milad.frostpro.ui.kit.TextBidi.join(parts, AppLocale.isRtl()))
                .setProgress(total, p.index.coerceIn(0, total), false)
        }
        return b.build()
    }

    /** Accessibility could not open App info: the phone blocks FrostPro's background pop-ups (Xiaomi). */
    @android.annotation.SuppressLint("MissingPermission")
    fun launchBlocked(context: Context) {
        if (!canPost(context)) return
        val n = NotificationCompat.Builder(context, CH_RESULTS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.blocked_title))
            .setContentText(context.getString(R.string.blocked_text))
            .setStyle(NotificationCompat.BigTextStyle().bigText(context.getString(R.string.blocked_text)))
            .setAutoCancel(true)
            .setColor(0xFFE5484D.toInt())
            .setContentIntent(openApp(context, "fix_background", 51))
            .build()
        NotificationManagerCompat.from(context).notify(ID_SETUP, n)
    }

    /** Accessibility is switched on but Android is not running FrostPro's service (killed by the ROM). */
    @android.annotation.SuppressLint("MissingPermission")
    fun a11yNotRunning(context: Context) {
        if (!canPost(context)) return
        val pi = android.app.PendingIntent.getActivity(context, 52,
            android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(context, CH_RESULTS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.a11y_not_running_title))
            .setContentText(context.getString(R.string.a11y_not_running_text))
            .setStyle(NotificationCompat.BigTextStyle().bigText(context.getString(R.string.a11y_not_running_text)))
            .setAutoCancel(true)
            .setColor(0xFFE5484D.toInt())
            .setContentIntent(pi)
            .build()
        NotificationManagerCompat.from(context).notify(ID_SETUP, n)
    }

    @android.annotation.SuppressLint("MissingPermission")
    fun result(context: Context, title: String, report: Report) {
        if (!canPost(context)) return
        val freed = if (report.freedBytes > 0) " · " + context.getString(R.string.freed_ram, AppLocale.size(context, report.freedBytes)) else ""
        val text = context.getString(R.string.notif_result_text, report.done.size, report.failed.size) + freed
        val n = NotificationCompat.Builder(context, CH_RESULTS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setTimeoutAfter(15_000)
            .setColor(0xFF2459D1.toInt())
            .setContentIntent(openApp(context, "history", 21))
            .build()
        NotificationManagerCompat.from(context).notify(ID_RESULT, n)
    }

    /** A one-line result (clear cache). */
    @android.annotation.SuppressLint("MissingPermission")
    fun text(context: Context, title: String, text: String) {
        if (!canPost(context)) return
        val n = NotificationCompat.Builder(context, CH_RESULTS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setTimeoutAfter(15_000)
            .setColor(0xFF2459D1.toInt())
            .setContentIntent(openApp(context, "cache", 22))
            .build()
        NotificationManagerCompat.from(context).notify(ID_RESULT, n)
    }

    @android.annotation.SuppressLint("MissingPermission")
    fun newApp(context: Context, pkg: String, label: String) {
        if (!canPost(context)) return
        val id = ID_NEW_APP_BASE + (pkg.hashCode() and 0xffff)
        val n = NotificationCompat.Builder(context, CH_APPS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.notif_new_app_title, label))
            .setContentText(context.getString(R.string.notif_new_app_text))
            .setAutoCancel(true)
            .setColor(0xFF2459D1.toInt())
            .setContentIntent(openApp(context, "app:$pkg", id))
            .addAction(0, context.getString(R.string.action_add_to_list), action(context, NotificationActionReceiver.ADD_TO_LIST, id, pkg))
            .addAction(0, context.getString(R.string.action_freeze_now), WorkService.pending(context, WorkService.FREEZE_ONE, id + 1, arg = pkg))
            .build()
        NotificationManagerCompat.from(context).notify(id, n)
    }

    fun cancelNewApp(context: Context, pkg: String) =
        NotificationManagerCompat.from(context).cancel(ID_NEW_APP_BASE + (pkg.hashCode() and 0xffff))

    @android.annotation.SuppressLint("MissingPermission")
    fun update(context: Context, version: String) {
        if (!canPost(context)) return
        val n = NotificationCompat.Builder(context, CH_UPDATES)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.update_available_title))
            .setContentText(context.getString(R.string.update_available_text, version))
            .setAutoCancel(true)
            .setContentIntent(openApp(context, "updates", 31))
            .build()
        NotificationManagerCompat.from(context).notify(ID_UPDATE, n)
    }
}

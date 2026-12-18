package com.milad.frostpro.core

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.milad.frostpro.MainActivity
import com.milad.frostpro.R
import com.milad.frostpro.engine.Progress
import com.milad.frostpro.ui.AppLocale
import com.milad.frostpro.ui.kit.TextBidi

object Notifications {
    const val CH_PROGRESS = "progress"
    const val CH_RESULTS = "results"
    const val CH_AUTOMATION = "automation"

    const val ID_AUTOMATION = 1
    const val ID_RESULT = 2
    const val ID_WORK = 4
    const val ID_SETUP = 5

    private const val ACCENT = 0xFF2F6FED.toInt()

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        // 2.0: channels of removed features go away
        listOf("new_apps", "updates").forEach { runCatching { nm.deleteNotificationChannel(it) } }
        nm.createNotificationChannels(listOf(
            NotificationChannel(CH_PROGRESS, context.getString(R.string.ch_progress), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) },
            NotificationChannel(CH_RESULTS, context.getString(R.string.ch_results), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) },
            NotificationChannel(CH_AUTOMATION, context.getString(R.string.ch_automation), NotificationManager.IMPORTANCE_MIN).apply { setShowBadge(false) },
        ))
    }

    fun canPost(context: Context): Boolean = Perms.notifications(context) && NotificationManagerCompat.from(context).areNotificationsEnabled()

    fun openApp(context: Context, req: Int = 0): PendingIntent = PendingIntent.getActivity(
        context, req, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Quiet ongoing notification while "close after the screen turns off" is on. */
    fun automation(context: Context): Notification =
        NotificationCompat.Builder(context, CH_AUTOMATION)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.notif_auto_title))
            .setContentText(context.getString(R.string.notif_auto_text))
            .setOngoing(true).setSilent(true).setShowWhen(false)
            .setContentIntent(openApp(context)).setColor(ACCENT)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()

    /** Progress of a run, with Cancel. [p] null = preparing. */
    fun workProgress(context: Context, p: Progress?, title: String): Notification {
        val b = NotificationCompat.Builder(context, CH_PROGRESS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setOngoing(true).setSilent(true).setOnlyAlertOnce(true).setShowWhen(false)
            .setColor(ACCENT)
            .setContentIntent(openApp(context))
            .addAction(0, context.getString(R.string.cancel), WorkService.cancelIntent(context))
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        if (p == null || p.total <= 0) b.setContentText(context.getString(R.string.preparing)).setProgress(0, 0, true)
        else {
            val i = (p.index + 1).coerceAtMost(p.total)
            val parts = listOfNotNull(context.getString(R.string.progress_of, AppLocale.num(i), AppLocale.num(p.total)), p.label)
            b.setContentText(TextBidi.join(parts, AppLocale.isRtl())).setProgress(p.total, p.index.coerceIn(0, p.total), false)
        }
        return b.build()
    }

    @SuppressLint("MissingPermission")
    fun text(context: Context, title: String, text: String, id: Int = ID_RESULT, intent: PendingIntent = openApp(context)) {
        if (!canPost(context)) return
        val n = NotificationCompat.Builder(context, CH_RESULTS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title).setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true).setColor(ACCENT).setContentIntent(intent)
            .build()
        NotificationManagerCompat.from(context).notify(id, n)
    }

    /** Accessibility could not open App info: the phone blocks FrostPro's background pop-ups (Xiaomi). */
    fun launchBlocked(context: Context) = text(context, context.getString(R.string.blocked_title), context.getString(R.string.blocked_text), ID_SETUP)

    /** Accessibility is switched on but Android is not running FrostPro's service (killed by the ROM). */
    fun a11yNotRunning(context: Context) = text(context, context.getString(R.string.a11y_stuck_title), context.getString(R.string.a11y_stuck_text), ID_SETUP,
        PendingIntent.getActivity(context, 52, Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
}

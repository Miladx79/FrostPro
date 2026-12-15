package com.milad.frostpro.core

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.milad.frostpro.FrostApp
import com.milad.frostpro.R
import com.milad.frostpro.data.Schedule
import com.milad.frostpro.engine.Source
import kotlinx.coroutines.launch
import java.util.Calendar

/** Daily / weekly freeze schedules on AlarmManager (exact when allowed, else inexact-while-idle). */
object Schedules {
    private const val ACTION = "com.milad.frostpro.SCHEDULE"

    private fun pending(context: Context, s: Schedule, create: Boolean = true): PendingIntent? = PendingIntent.getBroadcast(
        context, s.id.hashCode(),
        Intent(context, ScheduleReceiver::class.java).setAction(ACTION).putExtra("id", s.id),
        PendingIntent.FLAG_IMMUTABLE or (if (create) PendingIntent.FLAG_UPDATE_CURRENT else PendingIntent.FLAG_NO_CREATE),
    )

    /** Next fire time for [s] after [from], or null when no day is selected. */
    fun nextFire(s: Schedule, from: Long = System.currentTimeMillis()): Long? {
        if (s.days and 0x7F == 0) return null
        val cal = Calendar.getInstance().apply {
            timeInMillis = from
            set(Calendar.HOUR_OF_DAY, s.hour); set(Calendar.MINUTE, s.minute); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        repeat(8) {
            if (cal.timeInMillis > from && s.days and (1 shl dayIndex(cal)) != 0) return cal.timeInMillis
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        return null
    }

    /** Monday = 0 … Sunday = 6. */
    fun dayIndex(cal: Calendar): Int = (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7

    fun canExact(context: Context): Boolean {
        val am = context.getSystemService(AlarmManager::class.java) ?: return false
        return Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
    }

    fun schedule(context: Context, s: Schedule) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        cancel(context, s)
        if (!s.enabled) return
        val at = nextFire(s) ?: return
        val pi = pending(context, s) ?: return
        runCatching {
            if (canExact(context)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }.onFailure { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi) }
    }

    fun cancel(context: Context, s: Schedule) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        pending(context, s, create = false)?.let { am.cancel(it); it.cancel() }
    }

    fun rescheduleAll(context: Context) {
        FrostApp.from(context).data.schedules.schedules.value.forEach { schedule(context, it) }
    }

    /** Runs a schedule now (also used by "Run now" in the editor). */
    suspend fun run(context: Context, s: Schedule, notify: Boolean = true): com.milad.frostpro.engine.Report {
        val app = FrostApp.from(context)
        val engine = app.engine
        val pkgs: Collection<String> = when {
            s.target == "list" -> app.data.settings.frostList.value
            s.target == "running" -> engine.runningTargets()
            s.target.startsWith("group:") -> app.data.groups.get(s.target.removePrefix("group:"))?.packages.orEmpty()
            else -> emptyList()
        }
        val group = if (s.target.startsWith("group:")) app.data.groups.get(s.target.removePrefix("group:")) else null
        val level = group?.level?.let { com.milad.frostpro.engine.Level.of(it) }
        if (s.action == "cache") {
            // Clear cache runs in the foreground service (progress, Cancel, its own result).
            WorkService.start(context, WorkService.CLEAN_CACHE, if (notify) Source.USER else Source.SCHEDULE)
            return com.milad.frostpro.engine.Report(emptyList())
        }
        val r = when (s.action) {
            "unfreeze" -> engine.unfreeze(pkgs.filter { engine.isFrozen(it) }, Source.SCHEDULE)
            "boost" -> engine.boost(Source.SCHEDULE)
            else -> engine.freeze(pkgs, level, Source.SCHEDULE, respectExceptions = s.target == "running")
        }
        if (notify && app.data.settings.notifyResults.value) Notifications.result(context, context.getString(R.string.notif_schedule_title, s.name), r)
        return r
    }
}

class ScheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra("id") ?: return
        val app = FrostApp.from(context)
        val s = app.data.schedules.get(id) ?: return
        // Book the next occurrence first, then hand the (possibly long) run to the foreground service —
        // never hold the alarm broadcast for the whole run.
        Schedules.schedule(context, s)
        if (!s.enabled) return
        if (s.action == "cache") WorkService.start(context, WorkService.CLEAN_CACHE, com.milad.frostpro.engine.Source.SCHEDULE)
        else WorkService.start(context, WorkService.SCHEDULE, com.milad.frostpro.engine.Source.SCHEDULE, s.id)
    }
}

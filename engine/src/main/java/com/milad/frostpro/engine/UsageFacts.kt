package com.milad.frostpro.engine

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.Process

/** What Usage access tells about recent app use (null when FrostPro has no Usage access). */
class UsageFacts(
    /** package → last time used (ms). */
    val lastUsed: Map<String, Long>,
    /** The last app that came to the front. */
    val lastResumed: String?,
    /** Apps whose foreground service is still running (music, navigation, calls, downloads). */
    val foregroundServices: Set<String>,
) {
    companion object {
        fun hasAccess(context: Context): Boolean = runCatching {
            val aom = context.getSystemService(AppOpsManager::class.java)
            val mode = if (Build.VERSION.SDK_INT >= 29) aom.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
            else @Suppress("DEPRECATION") aom.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
            mode == AppOpsManager.MODE_ALLOWED
        }.getOrDefault(false)

        /** Blocking (binder + parsing); call off the main thread. */
        fun read(context: Context, from: Long, to: Long): UsageFacts? {
            if (!hasAccess(context)) return null
            val usm = context.getSystemService(UsageStatsManager::class.java) ?: return null
            return runCatching {
                val last = HashMap<String, Long>()
                usm.queryUsageStats(UsageStatsManager.INTERVAL_BEST, from, to)?.forEach { s ->
                    if (s.lastTimeUsed > (last[s.packageName] ?: 0L)) last[s.packageName] = s.lastTimeUsed
                }
                var resumed: String? = null
                val fgs = ArrayList<Pair<String, Boolean>>()
                val ev = usm.queryEvents(from, to)
                val e = UsageEvents.Event()
                while (ev.hasNextEvent()) {
                    ev.getNextEvent(e)
                    when (e.eventType) {
                        UsageEvents.Event.ACTIVITY_RESUMED -> {
                            if (e.packageName != context.packageName) resumed = e.packageName
                            if (e.timeStamp > (last[e.packageName] ?: 0L)) last[e.packageName] = e.timeStamp
                        }
                        EVENT_FGS_START -> fgs += e.packageName to true
                        EVENT_FGS_STOP -> fgs += e.packageName to false
                    }
                }
                UsageFacts(last, resumed, BoostTargets.activeForegroundServices(fgs) - context.packageName)
            }.getOrNull()
        }

        /**
         * package → time of its latest usage event of any kind (activity, foreground service, notification seen…) in
         * [from]..[to]; null without Usage access. Used to wake packages from [IdleMemo] (1.1.0).
         */
        fun lastEvents(context: Context, from: Long, to: Long): Map<String, Long>? {
            if (!hasAccess(context)) return null
            val usm = context.getSystemService(UsageStatsManager::class.java) ?: return null
            return runCatching {
                val out = HashMap<String, Long>()
                val ev = usm.queryEvents(from, to)
                val e = UsageEvents.Event()
                while (ev.hasNextEvent()) {
                    ev.getNextEvent(e)
                    val p = e.packageName ?: continue
                    if (e.timeStamp > (out[p] ?: 0L)) out[p] = e.timeStamp
                }
                out
            }.getOrNull()
        }

        /** UsageEvents.Event.FOREGROUND_SERVICE_START / _STOP (API 29 constants, values stable since API 28). */
        private const val EVENT_FGS_START = 19
        private const val EVENT_FGS_STOP = 20
    }
}

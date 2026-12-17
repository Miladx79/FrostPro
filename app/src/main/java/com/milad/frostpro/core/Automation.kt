package com.milad.frostpro.core

import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.milad.frostpro.FrostApp
import com.milad.frostpro.R
import com.milad.frostpro.engine.FreezeEngine
import com.milad.frostpro.engine.Source
import com.milad.frostpro.engine.TempUnfrozen
import com.milad.frostpro.engine.a11y.FrostAccessibilityService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * Auto-freeze triggers:
 *  - screen off (after a delay, cancelled if the user comes back);
 *  - an app on the Frost list has been in the background for X minutes;
 *  - "re-freeze on leave" for apps opened from the frozen-apps drawer;
 *  - queued accessibility work on unlock.
 * Foreground changes come from the accessibility service when it is on, otherwise from UsageStats events.
 */
object Automation {
    private val refreezeJobs = ConcurrentHashMap<String, Job>()
    /** package → when it last left the foreground (from accessibility events). */
    val leftAt = ConcurrentHashMap<String, Long>()
    @Volatile private var current: String? = null

    fun needsService(context: Context): Boolean {
        val s = FrostApp.from(context).data.settings
        return s.autoOnScreenOff.value || s.autoOnBackground.value || s.persistentNotification.value ||
            (s.runPendingOnUnlock.value && FrostAccessibilityService.isEnabled(context)) || s.cachePending.value
    }

    /** Starts or stops the automation service to match the settings; wires accessibility foreground events. */
    fun sync(context: Context) {
        FrostAccessibilityService.onForegroundChanged = { pkg -> onForeground(context.applicationContext, pkg) }
        val i = Intent(context, AutomationService::class.java)
        if (needsService(context)) runCatching { ContextCompat.startForegroundService(context, i) }
        else runCatching { context.stopService(i) }
    }

    fun onForeground(context: Context, pkg: String) {
        val prev = current
        current = pkg
        if (prev != null && prev != pkg) {
            leftAt[prev] = System.currentTimeMillis()
            if (prev in TempUnfrozen.all(context)) scheduleRefreeze(context, prev)
        }
        refreezeJobs.remove(pkg)?.cancel() // came back in time
        leftAt.remove(pkg)
    }

    private fun scheduleRefreeze(context: Context, pkg: String) {
        val app = FrostApp.from(context)
        val s = app.data.settings
        if (!s.refreezeOnLeave.value) return
        refreezeJobs.remove(pkg)?.cancel()
        refreezeJobs[pkg] = app.scope.launch {
            delay(s.refreezeDelaySec.value.coerceIn(0, 3600) * 1000L)
            if (current == pkg) return@launch
            TempUnfrozen.remove(context, pkg)
            app.engine.freeze(listOf(pkg), null, Source.AUTO)
            refreezeJobs.remove(pkg)
        }
    }

    /** Re-freeze everything that was opened from the drawer (screen off or service tick). */
    suspend fun refreezeAllTemp(context: Context) {
        val app = FrostApp.from(context)
        if (!app.data.settings.refreezeOnLeave.value) return
        val temp = TempUnfrozen.all(context).filter { it != current }
        if (temp.isEmpty()) return
        temp.forEach { TempUnfrozen.remove(context, it) }
        app.engine.freeze(temp, null, Source.AUTO)
    }

    /** 1.3.0: apps that came back on their own after FrostPro stopped them → counted in Stats and noted in History. */
    fun checkRestarts(context: Context) {
        val app = FrostApp.from(context)
        val back = com.milad.frostpro.engine.RestartWatch.check(context, app.engine.inspector)
        if (back.isEmpty()) return
        val now = System.currentTimeMillis()
        app.data.history.add(back.map {
            com.milad.frostpro.data.HistoryEntry(now, "info", it, app.engine.inspector.label(it), "", com.milad.frostpro.engine.Method.FORCE_STOP.key, true,
                com.milad.frostpro.engine.RestartWatch.CAME_BACK)
        })
    }

    fun isCharging(context: Context): Boolean = runCatching {
        context.getSystemService(BatteryManager::class.java)?.isCharging == true
    }.getOrDefault(false)

    /** Apps on the Frost list that have been in the background long enough. */
    fun backgroundDue(context: Context): List<String> {
        val app = FrostApp.from(context)
        val s = app.data.settings
        val minutes = s.backgroundMinutes.value.coerceIn(1, 24 * 60)
        val threshold = System.currentTimeMillis() - minutes * 60_000L
        val list = s.frostList.value
        if (list.isEmpty()) return emptyList()
        val lastBackground = HashMap<String, Long>(leftAt)
        var fg: String? = current
        if (!FrostAccessibilityService.connected.value && app.apps.hasUsageAccess()) {
            val usm = context.getSystemService(UsageStatsManager::class.java)
            val now = System.currentTimeMillis()
            val ev = usm.queryEvents(now - (minutes + 60) * 60_000L, now)
            val e = UsageEvents.Event()
            while (ev.hasNextEvent()) {
                ev.getNextEvent(e)
                when (e.eventType) {
                    UsageEvents.Event.ACTIVITY_RESUMED -> { fg = e.packageName; lastBackground.remove(e.packageName) }
                    UsageEvents.Event.ACTIVITY_PAUSED, UsageEvents.Event.ACTIVITY_STOPPED -> lastBackground[e.packageName] = e.timeStamp
                }
            }
        }
        return list.filter { pkg ->
            val left = lastBackground[pkg] ?: return@filter false
            pkg != fg && left < threshold && app.apps.find(pkg)?.let { !it.frozen && !(it.stopped && app.apps.running.value?.containsKey(pkg) != true) } != false
        }
    }
}

class AutomationService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var screenOffJob: Job? = null
    private var tick: Job? = null

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                Intent.ACTION_SCREEN_OFF -> onScreenOff()
                Intent.ACTION_SCREEN_ON -> { screenOffJob?.cancel() }
                Intent.ACTION_USER_PRESENT -> onUnlock()
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Notifications.createChannels(this)
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        runCatching {
            ServiceCompat.startForeground(this, Notifications.ID_AUTOMATION, Notifications.automation(this, summary()), type)
        }.onFailure { CrashLog.write(this, "automation startForeground", it); stopSelf(); return }
        val f = IntentFilter().apply { addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_USER_PRESENT) }
        ContextCompat.registerReceiver(this, receiver, f, ContextCompat.RECEIVER_NOT_EXPORTED)
        tick = scope.launch {
            var n = 0
            while (isActive) {
                delay(60_000)
                runCatching { onTick() }
                n++
                // 1.3.0: every 5 min keep Accessibility alive; every 10 min look for apps that came back on their own
                if (n % 5 == 0) runCatching { com.milad.frostpro.engine.a11y.A11ySelfHeal.heal(this@AutomationService, "tick") }
                if (n % 10 == 0) runCatching { Automation.checkRestarts(this@AutomationService) }
            }
        }
        // 1.3.0: queued work waits for a call to end (Android 12+: told at once; older phones: the 60 s tick)
        if (Build.VERSION.SDK_INT >= 31) runCatching {
            val am = getSystemService(android.media.AudioManager::class.java)
            val l = android.media.AudioManager.OnModeChangedListener { mode ->
                if (!com.milad.frostpro.engine.CallGuard.busyMode(mode)) scope.launch { delay(1_500); runQueuedAfterCall() }
            }
            am.addOnModeChangedListener(mainExecutor, l)
            modeListener = l
        }
    }

    private var modeListener: Any? = null
    @Volatile private var lastBusy = false

    /** 1.3.0: runs what waited for a call (the screen must be on and unlocked: Accessibility). */
    private suspend fun runQueuedAfterCall() {
        val app = FrostApp.from(this)
        val busy = com.milad.frostpro.engine.CallGuard.inCall(this)
        val usable = com.milad.frostpro.engine.ScreenState.usable(this)
        if (!com.milad.frostpro.engine.CallGuard.shouldRunQueued(com.milad.frostpro.engine.PendingQueue.size(this), busy, usable)) return
        val r = app.engine.runPending() ?: return
        if (app.data.settings.notifyResults.value && r.done.isNotEmpty()) Notifications.result(this, getString(R.string.notif_auto_title), r)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Automation.needsService(this)) { stopSelf(); return START_NOT_STICKY }
        runCatching {
            androidx.core.app.NotificationManagerCompat.from(this).notify(Notifications.ID_AUTOMATION, Notifications.automation(this, summary()))
        }
        return START_STICKY
    }

    private fun summary(): String {
        val s = FrostApp.from(this).data.settings
        val parts = buildList {
            if (s.autoOnScreenOff.value) add(getString(R.string.auto_summary_screen_off, s.screenOffDelaySec.value))
            if (s.autoOnBackground.value) add(getString(R.string.auto_summary_background, s.backgroundMinutes.value))
        }
        return if (parts.isEmpty()) getString(R.string.auto_summary_idle) else parts.joinToString(" · ")
    }

    private fun onScreenOff() {
        val app = FrostApp.from(this)
        val s = app.data.settings
        screenOffJob?.cancel()
        screenOffJob = scope.launch {
            delay(s.screenOffDelaySec.value.coerceIn(0, 3600) * 1000L)
            val pm = getSystemService(PowerManager::class.java)
            if (pm?.isInteractive == true) return@launch
            Automation.refreezeAllTemp(this@AutomationService)
            if (!s.autoOnScreenOff.value) return@launch
            if (s.skipWhileCharging.value && Automation.isCharging(this@AutomationService)) return@launch
            if (s.frostList.value.isEmpty()) return@launch
            val r = app.engine.freezeList(Source.AUTO)
            if (s.notifyResults.value && r.done.isNotEmpty()) Notifications.result(this@AutomationService, getString(R.string.notif_auto_title), r)
        }
    }

    private fun onUnlock() {
        screenOffJob?.cancel()
        val app = FrostApp.from(this)
        // 1.3.0: HyperOS often switches Accessibility off while the phone sleeps
        scope.launch { runCatching { com.milad.frostpro.engine.a11y.A11ySelfHeal.heal(this@AutomationService, "unlock") } }
        // 1.2.0: a scheduled cache clean that waited for the screen (Accessibility).
        if (app.data.settings.cachePending.value) {
            app.data.settings.cachePending.value = false
            scope.launch { delay(1_200); WorkService.start(this@AutomationService, WorkService.CLEAN_CACHE, com.milad.frostpro.engine.Source.SCHEDULE) }
        }
        if (!app.data.settings.runPendingOnUnlock.value) return
        scope.launch {
            delay(700) // let the launcher settle after unlock
            val r = app.engine.runPending() ?: return@launch
            if (app.data.settings.notifyResults.value && r.done.isNotEmpty()) Notifications.result(this@AutomationService, getString(R.string.notif_auto_title), r)
        }
    }

    private suspend fun onTick() {
        val app = FrostApp.from(this)
        val s = app.data.settings
        // 1.3.0: a call just ended (older Android: no mode listener) → run what waited
        val busyNow = com.milad.frostpro.engine.CallGuard.inCall(this)
        if (lastBusy && !busyNow) runCatching { runQueuedAfterCall() }
        lastBusy = busyNow
        if (s.cachePending.value && !busyNow && com.milad.frostpro.engine.ScreenState.usable(this)) {
            s.cachePending.value = false
            WorkService.start(this, WorkService.CLEAN_CACHE, Source.SCHEDULE)
        }
        if (!s.autoOnBackground.value) return
        if (s.skipWhileCharging.value && Automation.isCharging(this)) return
        val due = Automation.backgroundDue(this)
        if (due.isEmpty()) return
        val r = app.engine.freeze(due, null, Source.AUTO, respectExceptions = true)
        due.forEach { Automation.leftAt.remove(it) }
        if (s.notifyResults.value && r.done.isNotEmpty()) Notifications.result(this, getString(R.string.notif_auto_title), r)
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(receiver) }
        if (Build.VERSION.SDK_INT >= 31) runCatching {
            (modeListener as? android.media.AudioManager.OnModeChangedListener)?.let { getSystemService(android.media.AudioManager::class.java).removeOnModeChangedListener(it) }
        }
        scope.cancel()
        super.onDestroy()
    }
}

/** Keeps [FreezeEngine] reachable from components without the Application cast everywhere. */
val Context.engine: FreezeEngine get() = FreezeEngine.get(this)

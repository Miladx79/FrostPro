package com.milad.frostpro.core

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.milad.frostpro.FrostApp
import com.milad.frostpro.R
import com.milad.frostpro.engine.CallGuard
import com.milad.frostpro.engine.PendingQueue
import com.milad.frostpro.engine.ScreenState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * "Close apps after the screen turns off". Android does not let an accessibility service open Settings while the phone
 * is locked, so: when the screen has been off for a few seconds the running apps are noted, and they are closed right
 * after the next unlock (or when a call ends). Nothing runs while the user is in a call.
 */
object Automation {
    fun needsService(context: Context): Boolean = FrostApp.from(context).data.settings.autoOnScreenOff.value

    fun sync(context: Context) {
        val i = Intent(context, AutomationService::class.java)
        if (needsService(context)) runCatching { ContextCompat.startForegroundService(context, i) }
        else { runCatching { context.stopService(i) }; PendingQueue.clear(context) }
    }
}

class AutomationService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var screenOffJob: Job? = null
    private var tick: Job? = null
    @Volatile private var lastBusy = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                Intent.ACTION_SCREEN_OFF -> onScreenOff()
                Intent.ACTION_SCREEN_ON -> {}
                Intent.ACTION_USER_PRESENT -> onUnlock()
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Notifications.createChannels(this)
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        runCatching { ServiceCompat.startForeground(this, Notifications.ID_AUTOMATION, Notifications.automation(this), type) }
            .onFailure { CrashLog.write(this, "automation startForeground", it); stopSelf(); return }
        val f = IntentFilter().apply { addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_USER_PRESENT) }
        ContextCompat.registerReceiver(this, receiver, f, ContextCompat.RECEIVER_NOT_EXPORTED)
        // A call that ends while the phone is unlocked: run what waited for it.
        tick = scope.launch {
            while (isActive) {
                delay(30_000)
                val busy = CallGuard.inCall(this@AutomationService)
                if (lastBusy && !busy) runPending()
                lastBusy = busy
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Automation.needsService(this)) { stopSelf(); return START_NOT_STICKY }
        return START_STICKY
    }

    private fun onScreenOff() {
        val app = FrostApp.from(this)
        screenOffJob?.cancel()
        screenOffJob = scope.launch {
            delay(SCREEN_OFF_DELAY_MS)
            if (getSystemService(PowerManager::class.java)?.isInteractive == true) return@launch
            if (!app.data.settings.autoOnScreenOff.value) return@launch
            val targets = runCatching { app.engine.plan().targets }.getOrDefault(emptyList())
            if (targets.isNotEmpty()) PendingQueue.add(this@AutomationService, targets)
        }
    }

    private fun onUnlock() {
        screenOffJob?.cancel()
        scope.launch { delay(800); runPending() } // let the launcher settle after unlock
    }

    private suspend fun runPending() {
        val app = FrostApp.from(this)
        if (CallGuard.inCall(this) || !ScreenState.usable(this) || PendingQueue.size(this) == 0) return
        val r = runCatching { app.engine.runPending() }.getOrNull() ?: return
        if (app.data.settings.notifyResults.value && r.done.isNotEmpty())
            Notifications.text(this, getString(R.string.notif_auto_done), Summaries.stop(this, r))
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(receiver) }
        scope.cancel()
        super.onDestroy()
    }

    companion object { const val SCREEN_OFF_DELAY_MS = 5_000L }
}

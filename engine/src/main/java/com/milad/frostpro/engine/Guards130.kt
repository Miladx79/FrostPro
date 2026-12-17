package com.milad.frostpro.engine

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.telephony.TelephonyManager
import com.milad.frostpro.engine.a11y.FrostAccessibilityService
import com.milad.frostpro.engine.privileged.ShizukuConnector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 1.3.0 call guard: accessibility automation never runs during a phone or VoIP call (opening Settings over the call
 * screen could make a tap land on "End call"). The work is queued ([PendingQueue]) and runs when the call ends.
 */
object CallGuard {
    /** Reason stored for apps that wait for the call to end (translated by the UI by prefix). */
    const val IN_CALL = "waiting: a call is in progress"

    /** AudioManager modes that mean "a call": RINGTONE 1, IN_CALL 2, IN_COMMUNICATION 3, CALL_SCREENING 4, redirects 5–6. */
    fun busyMode(mode: Int): Boolean = mode in 1..6

    /** TelephonyManager.CALL_STATE_RINGING 1 / OFFHOOK 2. null = unknown (not readable). */
    fun busyTelephony(state: Int?): Boolean = state == 1 || state == 2

    fun busy(audioMode: Int, telephonyState: Int?): Boolean = busyMode(audioMode) || busyTelephony(telephonyState)

    /** Queued work may run now: something waits, no call, and the screen is on and unlocked. */
    fun shouldRunQueued(queued: Int, busy: Boolean, screenUsable: Boolean): Boolean = queued > 0 && !busy && screenUsable

    /** Is a call (cellular or VoIP) going on right now? No permission needed. */
    fun inCall(context: Context): Boolean {
        val mode = runCatching { context.getSystemService(AudioManager::class.java)?.mode ?: 0 }.getOrDefault(0)
        // getCallState() needs READ_PHONE_STATE from API 31; below that it is free.
        val tel = if (Build.VERSION.SDK_INT < 31) runCatching {
            @Suppress("DEPRECATION") context.getSystemService(TelephonyManager::class.java)?.callState
        }.getOrNull() else null
        return busy(mode, tel)
    }
}

/** 1.3.0: does a finished run lock the phone? Pure; unit-tested. */
object LockPolicy {
    /** Sources that are outside the app (the user is not looking at FrostPro). */
    val OUTSIDE = setOf(Source.TILE, Source.SHORTCUT, Source.WIDGET, Source.NOTIFICATION)

    /**
     * @param explicit the job was "Freeze & lock" / "Boost & lock"
     * @param option   the "Lock the phone when done" setting
     * @param listOrBoost the job is Freeze list or Boost
     */
    fun lockAfter(explicit: Boolean, option: Boolean, listOrBoost: Boolean, source: Source): Boolean =
        explicit || (option && listOrBoost && source in OUTSIDE)
}

/** 1.3.0 "Freeze & lock": locks the phone when a run is done (keeps fingerprint / face unlock, unlike lockNow). */
object ScreenLock {
    /** Can FrostPro lock the screen on this phone right now? */
    fun available(context: Context): Boolean =
        (Build.VERSION.SDK_INT >= 28 && (FrostAccessibilityService.instance != null || FrostAccessibilityService.isEnabled(context))) ||
            ShizukuConnector.isReady || adminActive(context)

    private fun adminActive(context: Context): Boolean = runCatching {
        context.getSystemService(DevicePolicyManager::class.java)
            ?.isAdminActive(ComponentName(context, "com.milad.frostpro.engine.owner.FrostAdminReceiver")) == true
    }.getOrDefault(false)

    /** Locks the screen. Never during a call (the user is talking). */
    suspend fun lock(context: Context): Boolean = withContext(Dispatchers.Default) {
        if (CallGuard.inCall(context)) return@withContext false
        if (Build.VERSION.SDK_INT >= 28) {
            val svc = FrostAccessibilityService.instance ?: FrostAccessibilityService.awaitConnected(context, 2_000)
            if (svc != null && svc.lockScreen()) return@withContext true
        }
        if (ShizukuConnector.isReady && ShizukuConnector.ops()?.screenOff() == true) return@withContext true
        if (adminActive(context)) return@withContext runCatching { context.getSystemService(DevicePolicyManager::class.java)?.lockNow(); true }.getOrDefault(false)
        false
    }
}

/**
 * 1.3.0 "Close the app on screen": which app to close. The tile uses the app in front (under the shade); the launcher
 * shortcut uses the app the user just left (the launcher is in front then). Pure part unit-tested.
 */
object ForegroundPicker {
    /** First package of [recent] (newest first) that may be closed. */
    fun pick(recent: List<String>, exclude: Set<String>): String? = recent.firstOrNull { it.isNotBlank() && it !in exclude }

    /** Launcher, keyboard, System UI, Settings and FrostPro itself are never closed. */
    fun exclusions(context: Context): Set<String> {
        val s = hashSetOf(context.packageName, "com.android.systemui", "android", "com.android.settings", "com.miui.securitycenter")
        s += FrostAccessibilityService.SHADE_PACKAGES
        runCatching {
            val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            context.packageManager.queryIntentActivities(home, 0).forEach { s += it.activityInfo.packageName }
        }
        runCatching {
            android.provider.Settings.Secure.getString(context.contentResolver, android.provider.Settings.Secure.DEFAULT_INPUT_METHOD)
                ?.substringBefore('/')?.let(s::add)
        }
        return s
    }

    /** The app to close: accessibility's foreground history, else the last app Usage access saw in front (30 min). */
    fun current(context: Context): String? {
        val ex = exclusions(context)
        val recent = FrostAccessibilityService.recentForeground()
        pick(recent, ex)?.let { return it }
        if (!UsageFacts.hasAccess(context)) return null
        val usm = context.getSystemService(android.app.usage.UsageStatsManager::class.java) ?: return null
        val now = System.currentTimeMillis()
        val list = ArrayList<String>()
        runCatching {
            val ev = usm.queryEvents(now - 30 * 60_000L, now)
            val e = android.app.usage.UsageEvents.Event()
            while (ev.hasNextEvent()) {
                ev.getNextEvent(e)
                if (e.eventType == android.app.usage.UsageEvents.Event.ACTIVITY_RESUMED) { list.remove(e.packageName); list.add(0, e.packageName) }
            }
        }
        return pick(list, ex)
    }
}

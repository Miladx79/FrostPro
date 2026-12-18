package com.milad.frostpro.engine

import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.telephony.TelephonyManager

/**
 * Call guard: accessibility automation never runs during a phone or VoIP call (opening Settings over the call screen
 * could make a tap land on "End call"). The work waits ([PendingQueue]) and runs when the call ends.
 */
object CallGuard {
    /** Reason stored for apps that wait for the call to end. */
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

object ScreenState {
    fun usable(context: Context): Boolean {
        val pm = context.getSystemService(android.os.PowerManager::class.java)
        val km = context.getSystemService(android.app.KeyguardManager::class.java)
        return (pm?.isInteractive != false) && (km?.isKeyguardLocked != true)
    }
}

/** Apps an automatic run could not reach because the screen was locked or a call was on (run on next unlock). */
object PendingQueue {
    private fun prefs(c: Context) = c.getSharedPreferences("frost_pending", Context.MODE_PRIVATE)
    fun add(c: Context, pkgs: Collection<String>) {
        val p = prefs(c); p.edit().putStringSet("q", (p.getStringSet("q", emptySet()) ?: emptySet()) + pkgs).apply()
    }
    fun take(c: Context): List<String> {
        val p = prefs(c); val s = p.getStringSet("q", emptySet()).orEmpty().toList()
        p.edit().remove("q").apply(); return s
    }
    fun size(c: Context) = prefs(c).getStringSet("q", emptySet())?.size ?: 0
    fun clear(c: Context) = prefs(c).edit().remove("q").apply()
}

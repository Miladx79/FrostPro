package com.milad.frostpro.engine

import android.content.Context

/**
 * "This app was not running when we last looked" (1.1.0, FrostPro's own design).
 *
 * Without Shizuku/root an app cannot see other apps' processes. The one ground truth the accessibility backend gets is
 * App info's Force-stop button: greyed = nothing to stop (HyperOS / MIUI: no process; AOSP: already stopped). FrostPro
 * remembers that moment per package and lets later Freeze-list / Boost runs skip the package — instead of opening App
 * info again for every app that is still idle — until there is a sign it ran again:
 *  - Usage access shows any event of the package since then, or
 *  - the accessibility service saw it in front since then, or
 *  - [MAX_AGE_MS] passed (it may have been started in the background by an alarm or a push message).
 * A force-stop that FrostPro itself just performed is recorded the same way (the app is certainly not running then).
 */
object IdleMemo {
    const val MAX_AGE_MS = 3 * 3600_000L

    /** Pure rule (unit-tested): may [pkg] be skipped as "not running"? */
    fun shouldSkip(idleSince: Long?, now: Long, lastSeenActive: Long?, maxAgeMs: Long = MAX_AGE_MS): Boolean {
        if (idleSince == null || idleSince <= 0) return false
        if (now - idleSince > maxAgeMs) return false
        if (lastSeenActive != null && lastSeenActive >= idleSince) return false
        return true
    }

    private const val PREFS = "frost_idle"
    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun markIdle(c: Context, pkg: String, at: Long = System.currentTimeMillis()) {
        prefs(c).edit().putLong(pkg, at).apply()
    }

    /** The app came to the front (accessibility) or was launched / unfrozen by FrostPro. */
    fun wake(c: Context, pkg: String) {
        val p = prefs(c)
        if (p.contains(pkg)) p.edit().remove(pkg).apply()
    }

    fun idleSince(c: Context, pkg: String): Long? = prefs(c).getLong(pkg, 0L).takeIf { it > 0 }

    fun all(c: Context): Map<String, Long> = prefs(c).all.mapNotNull { (k, v) -> (v as? Long)?.let { k to it } }.toMap()

    fun clear(c: Context) { prefs(c).edit().clear().apply() }
}

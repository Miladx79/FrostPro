/*
 * FrostPro — Copyright (C) 2026 Miladx79. GPL-3.0-or-later.
 */
package com.milad.frostpro.engine

import android.app.ActivityManager
import android.content.Context
import android.os.Build


/** 1.3.0: why FrostPro's own process ended (API 30+, own package only). */
object ExitReasons {
    data class Exit(val at: Long, val reason: Int, val description: String?, val importance: Int, val process: String)

    // ApplicationExitInfo.REASON_* (stable public constants)
    const val UNKNOWN = 0; const val EXIT_SELF = 1; const val SIGNALED = 2; const val LOW_MEMORY = 3; const val CRASH = 4
    const val CRASH_NATIVE = 5; const val ANR = 6; const val INITIALIZATION_FAILURE = 7; const val PERMISSION_CHANGE = 8
    const val EXCESSIVE_RESOURCE_USAGE = 9; const val USER_REQUESTED = 10; const val USER_STOPPED = 11; const val DEPENDENCY_DIED = 12
    const val OTHER = 13; const val FREEZER = 14; const val PACKAGE_STATE_CHANGE = 15; const val PACKAGE_UPDATED = 16

    fun key(reason: Int): String = when (reason) {
        EXIT_SELF -> "exit_self"; SIGNALED -> "signaled"; LOW_MEMORY -> "low_memory"; CRASH -> "crash"; CRASH_NATIVE -> "crash_native"
        ANR -> "anr"; INITIALIZATION_FAILURE -> "init_failure"; PERMISSION_CHANGE -> "permission_change"
        EXCESSIVE_RESOURCE_USAGE -> "excessive_resources"; USER_REQUESTED -> "force_stopped"; USER_STOPPED -> "user_stopped"
        DEPENDENCY_DIED -> "dependency_died"; OTHER -> "other"; FREEZER -> "freezer"; PACKAGE_STATE_CHANGE -> "package_state_change"
        PACKAGE_UPDATED -> "package_updated"; else -> "unknown"
    }

    /** A force-stop of FrostPro (HyperOS cleaner, "Clear all" in Recents on some ROMs) also switches Accessibility off. */
    fun killedByForceStop(list: List<Exit>): Boolean = list.firstOrNull()?.reason?.let { it == USER_REQUESTED || it == USER_STOPPED } == true

    fun read(context: Context, max: Int = 10): List<Exit> {
        if (Build.VERSION.SDK_INT < 30) return emptyList()
        return runCatching {
            context.getSystemService(ActivityManager::class.java)
                .getHistoricalProcessExitReasons(context.packageName, 0, max)
                .map { Exit(it.timestamp, it.reason, it.description, it.importance, it.processName) }
                .sortedByDescending { it.at }
        }.getOrDefault(emptyList())
    }

    fun text(list: List<Exit>): String = buildString {
        val f = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US)
        if (list.isEmpty()) appendLine("  (none recorded${if (Build.VERSION.SDK_INT < 30) ": needs Android 11+" else ""})")
        list.forEach { appendLine("  ${f.format(java.util.Date(it.at))}  ${key(it.reason)}  ${it.process}  ${it.description.orEmpty().take(120)}") }
    }
}

/** 1.3.1: what an exit reason means for the user (Diagnostics). Pure, unit-tested. */
object ExitHints {
    /**
     * HyperOS / MIUI record "SwipeUpClean" (swiped away in Recents) or "OneKeyClean" / "clean all" (the Recents clean
     * button, the Security app's cleaner) as REASON_OTHER: the system killed FrostPro because it was cleared from Recents.
     */
    fun killedFromRecents(description: String?): Boolean {
        val d = description?.lowercase() ?: return false
        return "swipeupclean" in d || "onekeyclean" in d || "swipe up clean" in d || "clean all" in d || "cleanall" in d ||
            "forceclean" in d || "recentclean" in d || "memclean" in d
    }

    fun killedFromRecents(list: List<ExitReasons.Exit>): Boolean = list.firstOrNull()?.description?.let { killedFromRecents(it) } == true
}

/**
 * 1.3.1: a run that Android ended by killing FrostPro (HyperOS "SwipeUpClean" from Recents) is reported clearly on the
 * next start instead of vanishing: a marker is written when a run starts and removed when it ends.
 */
object RunMarker {
    const val INTERRUPTED = "run interrupted: Android closed FrostPro before it finished"
    private fun prefs(c: android.content.Context) = c.getSharedPreferences("frost_run_marker", android.content.Context.MODE_PRIVATE)

    fun start(c: android.content.Context, verb: String, total: Int) {
        prefs(c).edit().putString("verb", verb).putInt("total", total).putLong("at", System.currentTimeMillis()).commit()
    }

    fun end(c: android.content.Context) { prefs(c).edit().clear().apply() }

    /** The run that was going on when FrostPro was killed (verb, total, start time), then forgotten; null when none. */
    fun takeInterrupted(c: android.content.Context): Triple<String, Int, Long>? {
        val p = prefs(c)
        val verb = p.getString("verb", null) ?: return null
        val r = Triple(verb, p.getInt("total", 0), p.getLong("at", 0L))
        p.edit().clear().commit()
        return r
    }
}

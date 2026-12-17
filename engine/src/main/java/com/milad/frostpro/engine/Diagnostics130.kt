package com.milad.frostpro.engine

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.provider.Settings
import com.milad.frostpro.engine.a11y.A11yList

/**
 * 1.3.0: other force-stop / cleaner apps whose accessibility service is on. Two services racing through App info
 * make both fail (Zenify's README; KillApps reviews).
 */
object Conflicts {
    val KNOWN: Map<String, String> = linkedMapOf(
        "com.oasisfeng.greenify" to "Greenify",
        "com.tafayor.killall" to "KillApps",
        "com.tafayor.hibernator" to "Hibernator",
        "com.tafayor.baxa" to "Baxa",
        "eu.darken.sdmse" to "SD Maid SE",
        "eu.thedarken.sdm" to "SD Maid",
        "superfreeze.tool.android" to "SuperFreezZ",
        "com.catchingnow.icebox" to "Ice Box",
        "com.zamansheikh.zenify" to "Zenify",
        "com.lionmobi.powerclean" to "Power Clean",
        "com.cleanmaster.mguard" to "Clean Master",
        "com.avast.android.cleaner" to "Avast Cleanup",
        "com.piriform.ccleaner" to "CCleaner",
        "com.gogi.stopapps" to "Stop Apps",
    )

    /** Pure: the known force-stoppers among the enabled services list. */
    fun match(enabledRaw: String?, self: String): List<String> =
        A11yList.packages(enabledRaw).filter { it != self && it in KNOWN }

    data class Found(val pkg: String, val label: String)

    fun find(context: Context): List<Found> {
        val raw = runCatching { Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) }.getOrNull()
        return match(raw, context.packageName).map { p ->
            val label = runCatching { context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(p, 0)).toString() }.getOrNull()
            Found(p, label ?: KNOWN[p] ?: p)
        }
    }
}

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

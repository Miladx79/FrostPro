package com.miladx79.frostpro.engine

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Process

/** What the OS says about a package right now. Used to verify every action instead of trusting return values. */
data class PkgState(
    val installed: Boolean,
    val stopped: Boolean,
    val suspended: Boolean,
    val disabled: Boolean,
    val hidden: Boolean,
    val system: Boolean,
) {
    val frozen: Boolean get() = suspended || disabled || hidden

    companion object { val MISSING = PkgState(false, false, false, false, false, false) }
}

class AppInspector(private val context: Context) {
    private val pm: PackageManager get() = context.packageManager

    /** Current Android user id (0 for the owner, 10+ for secondary users / work profiles). */
    val userId: Int get() = Process.myUid() / 100_000

    @Suppress("DEPRECATION")
    private fun info(pkg: String, flags: Int): ApplicationInfo? = runCatching { pm.getApplicationInfo(pkg, flags) }.getOrNull()

    fun state(pkg: String): PkgState {
        // MATCH_UNINSTALLED_PACKAGES also returns hidden packages; MATCH_DISABLED_COMPONENTS returns disabled ones.
        val any = info(pkg, PackageManager.MATCH_UNINSTALLED_PACKAGES or PackageManager.MATCH_DISABLED_COMPONENTS) ?: return PkgState.MISSING
        val installedFlag = any.flags and FLAG_INSTALLED != 0
        val visible = info(pkg, PackageManager.MATCH_DISABLED_COMPONENTS) != null
        val hidden = installedFlag && !visible
        val setting = runCatching { pm.getApplicationEnabledSetting(pkg) }.getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
        val disabled = !any.enabled || setting == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER ||
            setting == PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        return PkgState(
            installed = installedFlag,
            stopped = any.flags and ApplicationInfo.FLAG_STOPPED != 0,
            suspended = any.flags and ApplicationInfo.FLAG_SUSPENDED != 0,
            disabled = disabled,
            hidden = hidden,
            system = any.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0,
        )
    }

    fun isStopped(pkg: String) = state(pkg).stopped

    fun label(pkg: String): String = runCatching {
        info(pkg, PackageManager.MATCH_UNINSTALLED_PACKAGES or PackageManager.MATCH_DISABLED_COMPONENTS)?.loadLabel(pm)?.toString()
    }.getOrNull() ?: pkg

    fun uid(pkg: String): Int = info(pkg, PackageManager.MATCH_UNINSTALLED_PACKAGES or PackageManager.MATCH_DISABLED_COMPONENTS)?.uid ?: -1

    /** Is [method] in effect for [pkg] according to the OS? */
    fun verify(pkg: String, method: Method): Boolean {
        val s = state(pkg)
        if (!s.installed) return false
        return when (method) {
            Method.FORCE_STOP -> s.stopped
            Method.RESTRICT -> true // AppOps / bucket are not visible to an unprivileged app; trust the call
            Method.SUSPEND -> s.suspended
            Method.DISABLE -> s.disabled
            Method.HIDE -> s.hidden
        }
    }

    /** Is [method] undone? */
    fun verifyUndone(pkg: String, method: Method): Boolean {
        val s = state(pkg)
        if (!s.installed) return false
        return when (method) {
            Method.FORCE_STOP, Method.RESTRICT -> true
            Method.SUSPEND -> !s.suspended
            Method.DISABLE -> !s.disabled
            Method.HIDE -> !s.hidden
        }
    }

    companion object {
        /** ApplicationInfo.FLAG_INSTALLED (public since API 17). */
        private const val FLAG_INSTALLED = 0x00800000
        val PKG_REGEX = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+")
    }
}

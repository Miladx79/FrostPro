/*
 * FrostPro — Copyright (C) 2026 Miladx79
 * Portions adapted from SD Maid SE — Copyright (C) darken (d4rken-org) and contributors
 * (https://github.com/d4rken-org/sdmaid-se), licensed under the GNU General Public License v3.0.
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public
 * License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later
 * version. This program is distributed WITHOUT ANY WARRANTY; see <https://www.gnu.org/licenses/>.
 */
package com.milad.frostpro.engine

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

    /**
     * Every name the app may be shown with on the App-info page: FrostPro's own UI language can differ from the
     * phone's (per-app language), and many apps have localized names ("Bazaar" / «بازار»). 1.0.1 compared only the
     * name in FrostPro's language, so on an English phone with FrostPro in Persian the page of a Persian-named app was
     * never recognised ("force-stop button not found").
     */
    @Suppress("DEPRECATION")
    fun labelVariants(pkg: String): Set<String> {
        val out = LinkedHashSet<String>()
        val ai = info(pkg, PackageManager.MATCH_UNINSTALLED_PACKAGES or PackageManager.MATCH_DISABLED_COMPONENTS) ?: return setOf(pkg)
        runCatching { ai.loadLabel(pm).toString() }.getOrNull()?.let(out::add)
        ai.nonLocalizedLabel?.toString()?.let(out::add)
        if (ai.labelRes != 0) runCatching {
            val pctx = context.createPackageContext(pkg, 0)
            val locales = buildList {
                val sys = android.content.res.Resources.getSystem().configuration.locales
                for (i in 0 until sys.size()) add(sys[i])
                add(java.util.Locale.ENGLISH)
                add(java.util.Locale("fa"))
            }.distinct()
            for (loc in locales) {
                val conf = android.content.res.Configuration(pctx.resources.configuration)
                conf.setLocales(android.os.LocaleList(loc))
                runCatching { pctx.createConfigurationContext(conf).resources.getString(ai.labelRes) }.getOrNull()?.let(out::add)
            }
        }
        // The launcher activity's own label (some apps label it differently from the application) — SD Maid SE
        // checkIdentifiers does the same (GPL-3.0, d4rken-org).
        runCatching {
            pm.getLaunchIntentForPackage(pkg)?.component?.let { comp ->
                pm.getActivityInfo(comp, 0).loadLabel(pm).toString()
            }
        }.getOrNull()?.let(out::add)
        out.removeAll { it.isBlank() }
        return out.ifEmpty { setOf(pkg) }
    }

    /** Facts for [TargetFilter] (1.1.0); null when not installed. */
    fun facts(pkg: String): TargetFilter.Facts? {
        val ai = info(pkg, PackageManager.MATCH_UNINSTALLED_PACKAGES or PackageManager.MATCH_DISABLED_COMPONENTS) ?: return null
        val launchable = runCatching { pm.getLaunchIntentForPackage(pkg) != null }.getOrDefault(false)
        return TargetFilter.fromInfo(ai, launchable)
    }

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

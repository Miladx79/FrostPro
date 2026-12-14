package com.miladx79.frostpro.engine

import android.app.AppOpsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings

/**
 * Phone-maker quirks that decide whether FrostPro can work in the background:
 *  - Xiaomi / Redmi / POCO (MIUI, HyperOS): "Display pop-up windows while running in the background" (AppOps 10021)
 *    must be allowed, or Android silently refuses to open App info for the accessibility force-stop; plus Autostart.
 *  - Others: autostart / battery managers that kill the automation service.
 * Every deep link has fallbacks; the last one is FrostPro's own App info page.
 */
object OemCompat {
    enum class Oem { XIAOMI, SAMSUNG, OPPO, VIVO, HUAWEI, OTHER }

    /** MIUI's private AppOps op "start activity from background" (a.k.a. "pop-up windows while running in background"). */
    private const val OP_MIUI_BACKGROUND_START = 10021

    val oem: Oem by lazy {
        val m = (Build.MANUFACTURER + " " + Build.BRAND).lowercase()
        when {
            isMiui() || m.contains("xiaomi") || m.contains("redmi") || m.contains("poco") -> Oem.XIAOMI
            m.contains("samsung") -> Oem.SAMSUNG
            m.contains("oppo") || m.contains("realme") || m.contains("oneplus") -> Oem.OPPO
            m.contains("vivo") || m.contains("iqoo") -> Oem.VIVO
            m.contains("huawei") || m.contains("honor") -> Oem.HUAWEI
            else -> Oem.OTHER
        }
    }

    val isXiaomi: Boolean get() = oem == Oem.XIAOMI

    private fun sysProp(key: String): String? = runCatching {
        val c = Class.forName("android.os.SystemProperties")
        (c.getMethod("get", String::class.java).invoke(null, key) as? String)?.takeIf { it.isNotBlank() }
    }.getOrNull()

    fun isMiui(): Boolean = sysProp("ro.miui.ui.version.name") != null || sysProp("ro.mi.os.version.name") != null

    /** HyperOS / MIUI version for diagnostics. */
    fun romName(): String? = sysProp("ro.mi.os.version.name")?.let { "HyperOS $it" } ?: sysProp("ro.miui.ui.version.name")?.let { "MIUI $it" }

    enum class Perm { ALLOWED, DENIED, UNKNOWN }

    /** MIUI "pop-up windows while running in background" / "Start in background" state for FrostPro. */
    fun miuiBackgroundStart(context: Context): Perm {
        if (!isXiaomi) return Perm.ALLOWED
        return runCatching {
            val aom = context.getSystemService(AppOpsManager::class.java)
            val m = AppOpsManager::class.java.getMethod("checkOpNoThrow", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, String::class.java)
            when (m.invoke(aom, OP_MIUI_BACKGROUND_START, android.os.Process.myUid(), context.packageName) as Int) {
                AppOpsManager.MODE_ALLOWED -> Perm.ALLOWED
                AppOpsManager.MODE_IGNORED, AppOpsManager.MODE_ERRORED, 4 /* MIUI "ask" */ -> Perm.DENIED
                else -> Perm.UNKNOWN
            }
        }.getOrDefault(Perm.UNKNOWN)
    }

    private fun appDetails(context: Context) =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))

    /** Xiaomi "Other permissions" page for FrostPro (pop-ups from background, start in background, lock-screen…). */
    fun otherPermissionsIntents(context: Context): List<Intent> = listOf(
        Intent("miui.intent.action.APP_PERM_EDITOR")
            .setClassName("com.miui.securitycenter", "com.miui.permcenter.permissions.PermissionsEditorActivity")
            .putExtra("extra_pkgname", context.packageName),
        Intent("miui.intent.action.APP_PERM_EDITOR")
            .setClassName("com.miui.securitycenter", "com.miui.permcenter.permissions.AppPermissionsEditorActivity")
            .putExtra("extra_pkgname", context.packageName),
        Intent("miui.intent.action.APP_PERM_EDITOR").setPackage("com.miui.securitycenter").putExtra("extra_pkgname", context.packageName),
        appDetails(context),
    )

    /** Autostart managers, by maker. Empty = nothing maker-specific. */
    fun autostartIntents(context: Context): List<Intent> {
        fun cmp(p: String, c: String) = Intent().setComponent(ComponentName(p, c))
        val list = when (oem) {
            Oem.XIAOMI -> listOf(
                cmp("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
                Intent("miui.intent.action.OP_AUTO_START").addCategory(Intent.CATEGORY_DEFAULT),
            )
            Oem.OPPO -> listOf(
                cmp("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
                cmp("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"),
                cmp("com.oplus.safecenter", "com.oplus.safecenter.permission.startup.StartupAppListActivity"),
                cmp("com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"),
            )
            Oem.VIVO -> listOf(
                cmp("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
                cmp("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager"),
            )
            Oem.HUAWEI -> listOf(
                cmp("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
                cmp("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity"),
            )
            Oem.SAMSUNG -> listOf(
                cmp("com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity"),
                cmp("com.samsung.android.lool", "com.samsung.android.sm.ui.battery.BatteryActivity"),
            )
            Oem.OTHER -> emptyList()
        }
        return if (list.isEmpty()) list else list + appDetails(context)
    }

    /** Battery-optimisation list (no special permission needed) → App info fallback. */
    fun batteryIntents(context: Context): List<Intent> = listOf(
        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
        appDetails(context),
    )

    fun ignoringBatteryOptimizations(context: Context): Boolean = runCatching {
        context.getSystemService(android.os.PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
    }.getOrDefault(false)

    /** Starts the first intent that resolves and opens. */
    fun openFirst(context: Context, intents: List<Intent>): Boolean {
        for (i in intents) {
            val intent = Intent(i).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val resolvable = runCatching { context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY) != null }.getOrDefault(false)
            if (!resolvable && intent.component == null) continue
            if (runCatching { context.startActivity(intent); true }.getOrDefault(false)) return true
        }
        return false
    }
}

package com.milad.frostpro.core

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.milad.frostpro.engine.OemCompat
import com.milad.frostpro.engine.UsageFacts
import com.milad.frostpro.engine.a11y.FrostAccessibilityService

/**
 * The few permissions FrostPro 2 asks for, with the exact system screen for each:
 *  - Accessibility (required): presses Force stop / Clear cache in App info.
 *  - Usage access (recommended): which apps ran (better list, keeps music / navigation running) and cache sizes.
 *  - Notifications (Android 13+, optional): progress with Cancel and the result.
 *  - Xiaomi only: "Display pop-up windows while running in the background" (else App info cannot be opened).
 */
object Perms {
    enum class Step { ACCESSIBILITY, USAGE, NOTIFICATIONS, XIAOMI }

    fun accessibility(c: Context): Boolean = FrostAccessibilityService.isEnabled(c)
    /** On in Settings but Android is not running it (killed by the ROM): needs off/on. */
    fun accessibilityStuck(c: Context): Boolean = FrostAccessibilityService.isEnabledButNotRunning(c)
    fun usage(c: Context): Boolean = UsageFacts.hasAccess(c)
    fun notifications(c: Context): Boolean = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(c, android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    fun xiaomiNeeded(): Boolean = OemCompat.isXiaomi
    fun xiaomi(c: Context): OemCompat.Perm = OemCompat.miuiBackgroundStart(c)

    fun granted(c: Context, s: Step): Boolean = when (s) {
        Step.ACCESSIBILITY -> accessibility(c)
        Step.USAGE -> usage(c)
        Step.NOTIFICATIONS -> notifications(c)
        Step.XIAOMI -> xiaomi(c) == OemCompat.Perm.ALLOWED
    }

    /** The wizard's pages for this phone, in order. */
    fun steps(): List<Step> = buildList {
        add(Step.ACCESSIBILITY)
        add(Step.USAGE)
        if (Build.VERSION.SDK_INT >= 33) add(Step.NOTIFICATIONS)
        if (xiaomiNeeded()) add(Step.XIAOMI)
    }

    fun openAccessibility(c: Context) {
        // Android 11+ can jump to FrostPro's own entry on some builds; the list is the reliable fallback.
        val cn = android.content.ComponentName(c, FrostAccessibilityService::class.java).flattenToString()
        val direct = Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS")
            .putExtra(Intent.EXTRA_COMPONENT_NAME, cn)
            .putExtra(":settings:fragment_args_key", cn)
        OemCompat.openFirst(c, listOf(direct, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).putExtra(":settings:fragment_args_key", cn)))
    }

    fun openUsage(c: Context) {
        OemCompat.openFirst(c, listOf(
            Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.fromParts("package", c.packageName, null)),
            Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS),
        ))
    }

    fun openNotificationSettings(c: Context) {
        OemCompat.openFirst(c, listOf(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName),
            appInfo(c),
        ))
    }

    fun openXiaomi(c: Context) { OemCompat.openFirst(c, OemCompat.otherPermissionsIntents(c)) }

    /** FrostPro's App info (Android 13+ "Allow restricted settings" lives in its ⋮ menu). */
    fun appInfo(c: Context) = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", c.packageName, null))
    fun openAppInfo(c: Context) { OemCompat.openFirst(c, listOf(appInfo(c))) }
}

package com.milad.frostpro

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.os.LocaleListCompat
import com.milad.frostpro.core.Automation
import com.milad.frostpro.core.CrashLog
import com.milad.frostpro.core.Notifications
import com.milad.frostpro.data.FrostData
import com.milad.frostpro.engine.StopEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

class FrostApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val data: FrostData by lazy { FrostData.get(this) }
    val engine: StopEngine by lazy { StopEngine.get(this) }

    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        com.milad.frostpro.ui.AppLocale.set(resources.configuration)
        StopEngine.init(this)
        // Persian is the default when the phone is in Persian (AppCompat follows the system until the user picks).
        val prefs = getSharedPreferences("boot", MODE_PRIVATE)
        if (!prefs.getBoolean("locale_init", false)) {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList())
            prefs.edit().putBoolean("locale_init", true).apply()
        }
        migrate()
        scope.launch(Dispatchers.IO) { runCatching { Notifications.createChannels(this@FrostApp) } }
        Automation.sync(this)
    }

    /**
     * 1.x → 2.0 (versionCode 8), once: drops what 2.0 no longer has (Freeze list, levels, backends, groups, schedules,
     * frozen records, widget/tile/shortcut extras). Kept: the 1.x Exceptions = 2.0's "Never close" list, Keep my VPN,
     * close system apps, auto-stop on screen off, theme / colour / language, every Clear-cache choice.
     */
    private fun migrate() {
        val st = data.settings
        if (st.lastSeenVersion.value in 1 until 8) {
            runCatching {
                st.dropRemoved(listOf(
                    "frostList", "perAppLevel", "preferredBackend", "backendOrder", "defaultLevel", "boostLevel", "deepMethod",
                    "restrictOnFreeze", "rootEnabled", "a11yOverlay", "a11ySpeed", "a11yFinish", "skipMedia", "boostRecentHours",
                    "skipIdleApps", "protectDefaults", "screenOffDelaySec", "autoOnBackground", "backgroundMinutes", "skipWhileCharging",
                    "runPendingOnUnlock", "refreezeOnLeave", "refreezeDelaySec", "newInstallPrompt", "persistentNotification",
                    "lockAfterRuns", "a11yAutoHeal", "a11yEverOn", "suggestDays", "showSystemApps", "sortBy", "sortDesc", "cachePending",
                    "amoled", "contrast", "motion", "font", "textScale", "corners", "density", "backdrop", "appsLayout", "startTab",
                    "haptics", "skippedUpdate", "hintsSeen", "appLock",
                ))
                listOf("state/frozen.json", "state/groups.json", "state/schedules.json").forEach { File(filesDir, it).delete() }
                getSharedPreferences("frost_temp", MODE_PRIVATE).edit().clear().apply()
                getSharedPreferences("frost_api", MODE_PRIVATE).edit().clear().apply()
                ShortcutManagerCompat.removeAllDynamicShortcuts(this)
                // 1.x users already went through setup: skip the wizard when Accessibility is still on
                if (com.milad.frostpro.engine.a11y.FrostAccessibilityService.isEnabled(this)) st.onboardingDone.value = true
            }.onFailure { CrashLog.write(this, "migrate to 2.0", it) }
        }
        if (st.lastSeenVersion.value != BuildConfig.VERSION_CODE) st.lastSeenVersion.value = BuildConfig.VERSION_CODE
    }

    companion object {
        fun from(context: android.content.Context) = context.applicationContext as FrostApp
    }
}

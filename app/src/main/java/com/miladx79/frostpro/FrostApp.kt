package com.miladx79.frostpro

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import com.miladx79.frostpro.core.AppsRepository
import com.miladx79.frostpro.core.Automation
import com.miladx79.frostpro.core.CrashLog
import com.miladx79.frostpro.core.Notifications
import com.miladx79.frostpro.core.Schedules
import com.miladx79.frostpro.core.Shortcuts
import com.miladx79.frostpro.data.FrostData
import com.miladx79.frostpro.engine.FreezeEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class FrostApp : Application(), androidx.work.Configuration.Provider {

    override val workManagerConfiguration: androidx.work.Configuration
        get() = androidx.work.Configuration.Builder().setMinimumLoggingLevel(android.util.Log.WARN).build()

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val data: FrostData by lazy { FrostData.get(this) }
    val engine: FreezeEngine by lazy { FreezeEngine.get(this) }
    val apps: AppsRepository by lazy { AppsRepository(this, scope) }

    override fun onCreate() {
        super.onCreate()
        // Shizuku / libsu re-launch this APK in their own processes: nothing app-level is needed there.
        val proc = if (android.os.Build.VERSION.SDK_INT >= 28) getProcessName() else packageName
        if (proc != null && proc != packageName) return

        CrashLog.install(this)
        com.miladx79.frostpro.ui.common.AppLocale.set(resources.configuration)
        FreezeEngine.init(this, BuildConfig.VERSION_CODE)
        // Persian is the default when the phone is in Persian (AppCompat follows the system until the user picks).
        val prefs = getSharedPreferences("boot", MODE_PRIVATE)
        if (!prefs.getBoolean("locale_init", false)) {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList())
            prefs.edit().putBoolean("locale_init", true).apply()
        }
        scope.launch(Dispatchers.IO) {
            runCatching { Notifications.createChannels(this@FrostApp) }
            runCatching { Schedules.rescheduleAll(this@FrostApp) }
            runCatching { Shortcuts.publishDynamic(this@FrostApp) }
            runCatching { engine.reconcile() }
        }
        Automation.sync(this)
        apps.start()
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        com.miladx79.frostpro.ui.common.AppLocale.set(resources.configuration)
    }

    companion object {
        fun from(context: android.content.Context) = context.applicationContext as FrostApp
    }
}

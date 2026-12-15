package com.milad.frostpro

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import com.milad.frostpro.core.AppsRepository
import com.milad.frostpro.core.Automation
import com.milad.frostpro.core.CrashLog
import com.milad.frostpro.core.Notifications
import com.milad.frostpro.core.Schedules
import com.milad.frostpro.core.Shortcuts
import com.milad.frostpro.data.FrostData
import com.milad.frostpro.engine.FreezeEngine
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
        com.milad.frostpro.ui.common.AppLocale.set(resources.configuration)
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
            // 1.1.0: 1.0.x let the "All" filter add overlays / code-less packages to the Freeze list; drop them once.
            runCatching {
                val st = data.settings
                if (st.lastSeenVersion.value < 4) {
                    val keep = st.frostList.value.filter { pkg ->
                        engine.inspector.facts(pkg)?.let { com.milad.frostpro.engine.TargetFilter.eligible(it, packageName) } ?: true
                    }.toSet()
                    if (keep.size != st.frostList.value.size) st.frostList.value = keep
                }
                st.lastSeenVersion.value = BuildConfig.VERSION_CODE
            }
        }
        Automation.sync(this)
        apps.start()
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        com.milad.frostpro.ui.common.AppLocale.set(resources.configuration)
    }

    companion object {
        fun from(context: android.content.Context) = context.applicationContext as FrostApp
    }
}

package com.milad.frostpro

import android.content.Intent
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.toArgb
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.milad.frostpro.ui.AppState
import com.milad.frostpro.ui.FrostRoot
import com.milad.frostpro.ui.theme.Accent
import com.milad.frostpro.ui.theme.FrostAppearance
import com.milad.frostpro.ui.theme.FrostTheme
import com.milad.frostpro.ui.theme.LocalFrostExtras
import com.milad.frostpro.ui.theme.ThemeMode

class MainActivity : AppCompatActivity() {
    private lateinit var state: AppState

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        com.milad.frostpro.ui.AppLocale.set(resources.configuration)
        val app = FrostApp.from(this)
        state = AppState(app, this)
        // A language change recreates the activity: come back to the same tab / Settings page.
        savedInstanceState?.let { b ->
            com.milad.frostpro.ui.Tab.entries.firstOrNull { it.name == b.getString("tab") }?.let { state.selectTab(it) }
            com.milad.frostpro.ui.SettingsPage.entries.firstOrNull { it.name == b.getString("page") }?.let { state.settingsPage = it }
        }
        setContent {
            val s = app.data.settings
            val mode by s.themeMode.flow.collectAsStateWithLifecycle()
            val dynamic by s.dynamicColor.flow.collectAsStateWithLifecycle()
            val accent by s.themeId.flow.collectAsStateWithLifecycle()
            val appearance = remember(mode, dynamic, accent) {
                FrostAppearance(
                    mode = when (mode) { "light" -> ThemeMode.LIGHT; "dark" -> ThemeMode.DARK; else -> ThemeMode.SYSTEM },
                    dynamicColor = dynamic, accent = Accent.of(accent),
                )
            }
            FrostTheme(appearance) {
                val dark = LocalFrostExtras.current.isDark
                LaunchedEffect(dark) {
                    val style = if (dark) SystemBarStyle.dark(0) else SystemBarStyle.light(0, android.graphics.Color.argb(0x66, 0, 0, 0))
                    enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                }
                FrostRoot(state)
            }
        }
        handle(intent)
    }

    override fun onResume() {
        super.onResume()
        visible = true
        com.milad.frostpro.ui.AppLocale.set(resources.configuration)
        state.onResume()
    }

    override fun onPause() { super.onPause(); visible = false }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("tab", state.tab.name)
        outState.putString("page", state.settingsPage.name)
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); handle(intent) }

    private fun handle(i: Intent?) { if (i?.getStringExtra(EXTRA_OPEN) == "cache") state.selectTab(com.milad.frostpro.ui.Tab.CACHE) }

    companion object {
        const val EXTRA_OPEN = "open"
        /** Is FrostPro on screen (results then show in the app instead of a toast / notification)? */
        @Volatile var visible = false
            private set
    }
}

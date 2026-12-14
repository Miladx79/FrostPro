package com.miladx79.frostpro

import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.miladx79.frostpro.data.FreezeRecord
import com.miladx79.frostpro.ui.FrostRoot
import com.miladx79.frostpro.ui.FrostUi
import com.miladx79.frostpro.ui.MainTab
import com.miladx79.frostpro.ui.Route
import com.miladx79.frostpro.ui.common.LocalApp
import com.miladx79.frostpro.ui.theme.FrostAppearance
import com.miladx79.frostpro.ui.theme.FrostTheme
import com.miladx79.frostpro.ui.theme.ThemeMode
import com.miladx79.frostpro.engine.BackendId
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders FrostPro's main screens to PNG (Roborazzi + Robolectric native graphics) for visual review.
 * Run: ./gradlew :app:testDebugUnitTest --tests '*ScreenshotTest*'  → app/build/screenshots/
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
open class ScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    open val prefix = "en"

    private fun seed(app: FrostApp) {
        val pm = shadowOf(app.packageManager)
        val apps = listOf(
            Triple("com.google.android.youtube", "YouTube", 0), Triple("com.instagram.android", "Instagram", 1),
            Triple("com.spotify.music", "Spotify", 0), Triple("org.telegram.messenger", "Telegram", 0),
            Triple("com.netflix.mediaclient", "Netflix", 2), Triple("com.ubercab", "Uber", 1),
            Triple("com.amazon.mShop.android.shopping", "Amazon Shopping", 0), Triple("com.facebook.katana", "Facebook", 3),
            Triple("com.twitter.android", "X", 0), Triple("com.whatsapp", "WhatsApp", 0),
            Triple("com.king.candycrushsaga", "Candy Crush Saga", 2), Triple("com.duolingo", "Duolingo", 0),
        )
        // state: 0 = active, 1 = stopped, 2 = suspended, 3 = disabled
        apps.forEach { (pkg, label, state) ->
            val ai = ApplicationInfo().apply {
                packageName = pkg; nonLocalizedLabel = label; enabled = state != 3
                flags = ApplicationInfo.FLAG_INSTALLED or (if (state == 1) ApplicationInfo.FLAG_STOPPED else 0) or
                    (if (state == 2) ApplicationInfo.FLAG_SUSPENDED or ApplicationInfo.FLAG_STOPPED else 0)
                sourceDir = "/data/app/$pkg/base.apk"; targetSdkVersion = 35
            }
            pm.installPackage(PackageInfo().apply { packageName = pkg; applicationInfo = ai; versionName = "1.0"; firstInstallTime = 1L; lastUpdateTime = 2L })
        }
        app.data.settings.onboardingDone.value = true
        app.data.settings.frostList.value = setOf("com.instagram.android", "com.netflix.mediaclient", "com.king.candycrushsaga", "com.facebook.katana", "com.ubercab")
        app.data.settings.exceptions.value = setOf("com.spotify.music")
        app.data.frozen.putAll(listOf(
            FreezeRecord("com.netflix.mediaclient", BackendId.SHIZUKU.key, "suspend", System.currentTimeMillis() - 3_600_000, "Netflix"),
            FreezeRecord("com.king.candycrushsaga", BackendId.SHIZUKU.key, "suspend", System.currentTimeMillis() - 7_200_000, "Candy Crush Saga"),
            FreezeRecord("com.facebook.katana", BackendId.ROOT.key, "disable", System.currentTimeMillis() - 86_400_000, "Facebook"),
        ))
        app.apps.refresh()
        val t0 = System.currentTimeMillis()
        while (app.apps.apps.value.isNullOrEmpty() && System.currentTimeMillis() - t0 < 10_000) Thread.sleep(50)
    }

    private fun shot(name: String, tab: MainTab = MainTab.HOME, dark: Boolean = false, route: Route? = null, themeId: String = "yakh", settingsPage: String? = null) {
        val app = FrostApp.from(rule.activity)
        seed(app)
        if (settingsPage != null) com.miladx79.frostpro.ui.settings.SettingsNav.request.value = settingsPage
        rule.mainClock.autoAdvance = false
        rule.setContent {
            FrostTheme(FrostAppearance(mode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, themeId = themeId, motion = "standard")) {
                val scope = rememberCoroutineScope()
                val ui = remember { FrostUi(app, scope, rule.activity, tab).also { u -> route?.let { u.push(it) } } }
                CompositionLocalProvider(LocalApp provides app) { FrostRoot(ui, null, {}) }
            }
        }
        repeat(6) { rule.mainClock.advanceTimeBy(500); Thread.sleep(150) }
        rule.onRoot().captureRoboImage("build/screenshots/${prefix}_$name.png")
    }

    @Test fun home_light() = shot("home_light")
    @Test fun home_dark() = shot("home_dark", dark = true)
    @Test fun apps_light() = shot("apps_light", MainTab.APPS)
    @Test fun apps_dark() = shot("apps_dark", MainTab.APPS, dark = true)
    @Test fun frozen_light() = shot("frozen_light", MainTab.FROZEN)
    @Test fun settings_light() = shot("settings_light", MainTab.SETTINGS)
    @Test fun settings_appearance_dark() = shot("settings_appearance_dark", MainTab.SETTINGS, dark = true, settingsPage = "appearance")
    @Test fun backends_light() = shot("backends_light", route = Route.Backends)
    @Test fun setup_a11y_light() = shot("setup_a11y_light", route = Route.Setup(BackendId.ACCESSIBILITY))
    @Test fun onboarding_light() = shot("onboarding_light", route = Route.Onboarding)
    @Test fun groups_dark() = shot("groups_dark", dark = true, route = Route.Groups)
    @Test fun stats_light() = shot("stats_light", route = Route.Stats, themeId = "shafagh")
    @Test fun frozen_dark() = shot("frozen_dark", MainTab.FROZEN, dark = true)
    @Test fun settings_dark() = shot("settings_dark", MainTab.SETTINGS, dark = true)
    @Test fun home_dark_firouzeh() = shot("home_dark_firouzeh", dark = true, themeId = "firouzeh")
}

@Config(sdk = [35], qualifiers = "fa-w400dp-h860dp-xhdpi")
class ScreenshotTestFa : ScreenshotTest() {
    override val prefix = "fa"
}

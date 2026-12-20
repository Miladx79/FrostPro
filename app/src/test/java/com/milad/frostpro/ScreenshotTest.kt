package com.milad.frostpro

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.milad.frostpro.core.Perms
import com.milad.frostpro.engine.Progress
import com.milad.frostpro.engine.cache.CacheItem
import com.milad.frostpro.ui.AboutPage
import com.milad.frostpro.ui.AppState
import com.milad.frostpro.ui.AppearancePage
import com.milad.frostpro.ui.CacheScreen
import com.milad.frostpro.ui.CacheTrialDialog
import com.milad.frostpro.ui.CacheUi
import com.milad.frostpro.ui.HomeScreen
import com.milad.frostpro.ui.HomeUi
import com.milad.frostpro.ui.Kept
import com.milad.frostpro.ui.MainScaffold
import com.milad.frostpro.ui.NeverClosePage
import com.milad.frostpro.ui.PermSnapshot
import com.milad.frostpro.ui.RunItem
import com.milad.frostpro.ui.SettingsRoot
import com.milad.frostpro.ui.Tab
import com.milad.frostpro.ui.WizardPage
import com.milad.frostpro.ui.WizardScreen
import com.milad.frostpro.ui.theme.Accent
import com.milad.frostpro.ui.theme.FrostAppearance
import com.milad.frostpro.ui.theme.FrostTheme
import com.milad.frostpro.ui.theme.ThemeMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders FrostPro 2's screens to PNG (Roborazzi + Robolectric native graphics) for visual review, fa and en, light and
 * dark. Screens are stateless composables fed with sample data. Output: app/build/screenshots/.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
open class ScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    open val prefix = "en"

    private val apps = listOf(
        "org.telegram.messenger" to "Telegram", "com.instagram.android" to "Instagram", "com.google.android.youtube" to "YouTube",
        "com.whatsapp" to "WhatsApp", "com.twitter.android" to "X", "com.digikala" to "Digikala", "ir.divar" to "Divar",
        "com.duolingo" to "Duolingo", "com.netflix.mediaclient" to "Netflix", "com.ubercab" to "Snapp",
    )
    private val running = apps.map { RunItem(it.first, it.second) } +
        RunItem("com.spotify.music", "Spotify", Kept.BUSY) + RunItem("com.v2ray.ang", "v2rayNG", Kept.VPN)
    private val okPerms = PermSnapshot()

    private fun shot(name: String, dark: Boolean = false, accent: Accent = Accent.ICE, body: @Composable () -> Unit) {
        rule.mainClock.autoAdvance = false
        rule.setContent { FrostTheme(FrostAppearance(mode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, accent = accent)) { body() } }
        repeat(4) { rule.mainClock.advanceTimeBy(400); Thread.sleep(80) }
        rule.onRoot().captureRoboImage("build/screenshots/${prefix}_$name.png")
    }

    private fun home(ui: HomeUi) = @Composable { MainScaffold(Tab.HOME, {}) { HomeScreen(ui, {}, {}, {}, {}) } }
    private fun homeUi(items: List<RunItem>? = running, perms: PermSnapshot = okPerms, result: String? = null, progress: Progress? = null) =
        HomeUi(items, perms, 3_100_000_000, 7_800_000_000, result, progress, progress != null, 3)

    @Test fun home_light() = shot("home_light", body = home(homeUi()))
    @Test fun home_dark() = shot("home_dark", dark = true, body = home(homeUi()))
    @Test fun home_result_light() = shot("home_result_light", body = home(homeUi(result = if (prefix == "fa") "۱۰ برنامه بسته شد · ۴۸۰ مگ آزاد شد" else "10 apps closed · 480 MB freed")))
    @Test fun home_running_light() = shot("home_running_light",
        body = home(homeUi(progress = Progress(10, 3, "com.whatsapp", "WhatsApp", null, Progress.Verb.STOP))))
    @Test fun home_running_dark() = shot("home_running_dark", dark = true,
        body = home(homeUi(progress = Progress(10, 6, "com.whatsapp", "WhatsApp", null, Progress.Verb.STOP))))
    @Test fun home_fix_light() = shot("home_fix_light", body = home(homeUi(perms = PermSnapshot(a11y = false))))
    @Test fun home_fix_dark() = shot("home_fix_dark", dark = true, body = home(homeUi(perms = PermSnapshot(a11y = false))))
    @Test fun home_empty_light() = shot("home_empty_light", body = home(homeUi(items = emptyList())))
    @Test fun home_teal_dark() = shot("home_teal_dark", dark = true, accent = Accent.TEAL, body = home(homeUi()))

    private val cacheItems = listOf(
        CacheItem("org.telegram.messenger", "Telegram", 1_180_000_000, false), CacheItem("com.instagram.android", "Instagram", 412_000_000, false),
        CacheItem("com.google.android.youtube", "YouTube", 286_000_000, false), CacheItem("com.spotify.music", "Spotify", 164_000_000, false),
        CacheItem("com.twitter.android", "X", 96_000_000, false), CacheItem("com.whatsapp", "WhatsApp", 58_500_000, false),
        CacheItem("com.digikala", "Digikala", 21_300_000, false), CacheItem("com.duolingo", "Duolingo", 7_400_000, false),
    )
    private fun cache(ui: CacheUi) = @Composable { MainScaffold(Tab.CACHE, {}) { CacheScreen(ui, { _, _ -> }, {}, {}, {}, {}) } }
    private fun cacheUi(perms: PermSnapshot = okPerms, sizesKnown: Boolean = true, busy: Boolean = false) = CacheUi(
        if (sizesKnown) cacheItems else emptyList(), sizesKnown, cacheItems.map { it.pkg }.toSet() - "org.telegram.messenger", false, 0f, busy,
        if (busy) Progress(7, 2, "com.youtube", "YouTube", null, Progress.Verb.CLEAN_CACHE) else null, null, perms)

    @Test fun cache_light() = shot("cache_light", body = cache(cacheUi()))
    @Test fun cache_dark() = shot("cache_dark", dark = true, body = cache(cacheUi()))
    @Test fun cache_busy_light() = shot("cache_busy_light", body = cache(cacheUi(busy = true)))
    @Test fun cache_nousage_light() = shot("cache_nousage_light", body = cache(cacheUi(perms = PermSnapshot(usage = false), sizesKnown = false)))
    // 2.0.3: after a run — per-app results under each app, and the card for apps Android kept the cache of
    @Test fun cache_results_light() = shot("cache_results_light") {
        val ctx = androidx.compose.ui.platform.LocalContext.current
        val report = com.milad.frostpro.engine.cache.CacheReport(listOf(
            com.milad.frostpro.engine.cache.CacheResult.Failed("org.telegram.messenger", com.milad.frostpro.engine.cache.CacheText.NOT_FREED),
            com.milad.frostpro.engine.cache.CacheResult.Failed("com.instagram.android", com.milad.frostpro.engine.cache.CacheText.NOT_FREED),
            com.milad.frostpro.engine.cache.CacheResult.Cleaned("com.google.android.youtube", 2_400_000, com.milad.frostpro.engine.cache.CacheText.REBUILT),
            com.milad.frostpro.engine.cache.CacheResult.Cleaned("com.twitter.android", 1_200_000, com.milad.frostpro.engine.cache.CacheText.LATE),
        ), com.milad.frostpro.engine.cache.CacheBackend.ACCESSIBILITY)
        val ui = cacheUi().copy(rowResults = com.milad.frostpro.core.CacheTexts.perApp(ctx, report),
            unfreed = listOf("com.instagram.android", "com.google.android.youtube"),
            result = com.milad.frostpro.core.CacheTexts.summary(ctx, report))
        cache(ui)()
    }
    @Test fun cache_trial_light() = shot("cache_trial_light") { cache(cacheUi())(); CacheTrialDialog("Instagram", 6, {}, {}) }

    private val settings get() = FrostApp.from(rule.activity).data.settings
    @Test fun settings_light() { val st = settings; shot("settings_light") { MainScaffold(Tab.SETTINGS, {}) { SettingsRoot(st, {}, {}, {}, {}) } } }
    @Test fun settings_dark() { val st = settings; shot("settings_dark", dark = true) { MainScaffold(Tab.SETTINGS, {}) { SettingsRoot(st, {}, {}, {}, {}) } } }
    @Test fun appearance_light() { val st = settings; shot("appearance_light") { MainScaffold(Tab.SETTINGS, {}) { AppearancePage(st) {} } } }
    @Test fun appearance_dark() { val st = settings; shot("appearance_dark", dark = true) { MainScaffold(Tab.SETTINGS, {}) { AppearancePage(st) {} } } }
    @Test fun never_close_light() {
        settings.exceptions.value = setOf("org.telegram.messenger", "com.whatsapp")
        val state = AppState(FrostApp.from(rule.activity), null)
        shot("never_close_light") { MainScaffold(Tab.SETTINGS, {}) { NeverClosePage(state, apps) {} } }
    }
    @Test fun about_light() = shot("about_light") { MainScaffold(Tab.SETTINGS, {}) { AboutPage {} } }

    private fun wizard(name: String, page: WizardPage, index: Int, granted: Boolean = false, dark: Boolean = false,
                       restricted: Perms.Restricted = Perms.Restricted.NOT_NEEDED, xiaomi: Boolean = false) =
        shot(name, dark) { WizardScreen(page, index, 6, granted, {}, {}, {}, restricted, xiaomi) }
    @Test fun ob_welcome_light() = wizard("ob_welcome_light", WizardPage.Welcome, 0)
    @Test fun ob_a11y_light() = wizard("ob_a11y_light", WizardPage.Perm(Perms.Step.ACCESSIBILITY), 1)
    @Test fun ob_a11y_dark() = wizard("ob_a11y_dark", WizardPage.Perm(Perms.Step.ACCESSIBILITY), 1, dark = true)
    @Test fun ob_a11y_granted_light() = wizard("ob_a11y_granted_light", WizardPage.Perm(Perms.Step.ACCESSIBILITY), 1, granted = true)
    // 2.0.1: Android 13+ Accessibility page in two steps (restricted settings first), HyperOS and stock pictures
    private val a11y = WizardPage.Perm(Perms.Step.ACCESSIBILITY)
    @Test fun ob_rs_xiaomi_light() = wizard("ob_rs_xiaomi_light", a11y, 1, restricted = Perms.Restricted.NEEDED, xiaomi = true)
    @Test fun ob_rs_xiaomi_dark() = wizard("ob_rs_xiaomi_dark", a11y, 1, dark = true, restricted = Perms.Restricted.NEEDED, xiaomi = true)
    @Test fun ob_rs_stock_light() = wizard("ob_rs_stock_light", a11y, 1, restricted = Perms.Restricted.UNKNOWN)
    @Test fun ob_rs_stock_dark() = wizard("ob_rs_stock_dark", a11y, 1, dark = true, restricted = Perms.Restricted.UNKNOWN)
    @Test fun ob_rs_allowed_light() = wizard("ob_rs_allowed_light", a11y, 1, restricted = Perms.Restricted.ALLOWED, xiaomi = true)
    @Test fun ob_rs_allowed_dark() = wizard("ob_rs_allowed_dark", a11y, 1, dark = true, restricted = Perms.Restricted.ALLOWED, xiaomi = true)
    @Test fun ob_rs_all_done_light() = wizard("ob_rs_all_done_light", a11y, 1, granted = true, restricted = Perms.Restricted.ALLOWED)
    @Test fun ob_usage_light() = wizard("ob_usage_light", WizardPage.Perm(Perms.Step.USAGE), 2)
    @Test fun ob_notif_light() = wizard("ob_notif_light", WizardPage.Perm(Perms.Step.NOTIFICATIONS), 3)
    @Test fun ob_xiaomi_light() = wizard("ob_xiaomi_light", WizardPage.Perm(Perms.Step.XIAOMI), 4)
    @Test fun ob_done_light() = wizard("ob_done_light", WizardPage.Done, 5)
}

@Config(sdk = [35], qualifiers = "fa-w400dp-h860dp-xhdpi")
class ScreenshotTestFa : ScreenshotTest() {
    override val prefix = "fa"
}

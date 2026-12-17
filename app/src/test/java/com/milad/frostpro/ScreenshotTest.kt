package com.milad.frostpro

import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.milad.frostpro.data.FreezeRecord
import com.milad.frostpro.ui.FrostRoot
import com.milad.frostpro.ui.FrostUi
import com.milad.frostpro.ui.MainTab
import com.milad.frostpro.ui.Route
import com.milad.frostpro.ui.common.LocalApp
import com.milad.frostpro.ui.theme.FrostAppearance
import com.milad.frostpro.ui.theme.FrostTheme
import com.milad.frostpro.ui.theme.ThemeMode
import com.milad.frostpro.engine.BackendId
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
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
            // 1.1.0: two clones with the same name (shown with their package tail on the Frozen screen)
            Triple("com.chrome.beta", "Chrome Beta", 1), Triple("com.chrome.betu", "Chrome Beta", 1),
            // system apps: one real (with code), one resource overlay (never offered by the picker)
            Triple("com.miui.weather2", "Weather", 10), Triple("com.google.android.overlay.modules.documentsui", "Files overlay", 11),
        )
        // state: 0 = active, 1 = stopped, 2 = suspended, 3 = disabled, 10 = system app, 11 = system overlay (no code)
        apps.forEach { (pkg, label, state) ->
            val ai = ApplicationInfo().apply {
                packageName = pkg; nonLocalizedLabel = label; enabled = state != 3
                flags = ApplicationInfo.FLAG_INSTALLED or (if (state == 1) ApplicationInfo.FLAG_STOPPED else 0) or
                    (if (state == 2) ApplicationInfo.FLAG_SUSPENDED or ApplicationInfo.FLAG_STOPPED else 0) or
                    (if (state != 11) ApplicationInfo.FLAG_HAS_CODE else 0) or
                    (if (state >= 10) ApplicationInfo.FLAG_SYSTEM else 0)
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
            FreezeRecord("com.chrome.beta", BackendId.ACCESSIBILITY.key, "force_stop", System.currentTimeMillis() - 60_000, "Chrome Beta"),
            FreezeRecord("com.chrome.betu", BackendId.ACCESSIBILITY.key, "force_stop", System.currentTimeMillis() - 60_000, "Chrome Beta"),
        ))
        if (app.data.history.entries.value.isEmpty()) {
            val now = System.currentTimeMillis()
            val rc = com.milad.frostpro.engine.RunControl
            app.data.history.add(listOf(
                com.milad.frostpro.data.HistoryEntry(now - 9_000, "boost", "com.whatsapp", "WhatsApp", "accessibility", "force_stop", true),
                com.milad.frostpro.data.HistoryEntry(now - 7_000, "boost", "org.telegram.messenger", "Telegram", "accessibility", "force_stop", true, rc.RESTARTED),
                com.milad.frostpro.data.HistoryEntry(now - 5_000, "error", "com.ubercab", "Uber", "accessibility", "force_stop", false,
                    rc.BUTTON_NOT_FOUND + " · screen com.miui.securitycenter/com.miui.appmanager.ApplicationsDetailsActivity · app name not on screen"),
                com.milad.frostpro.data.HistoryEntry(now - 3_000, "error", "com.duolingo", "Duolingo", "accessibility", "force_stop", false, rc.VPN_STILL_ON),
                com.milad.frostpro.data.HistoryEntry(now - 1_000, "info", "com.spotify.music", "Spotify", "", "force_stop", true, rc.SKIPPED_BUSY),
                // 1.1.0 wording
                com.milad.frostpro.data.HistoryEntry(now - 800, "freeze", "com.chrome.beta", "Chrome Beta", "accessibility", "force_stop", true,
                    rc.NOT_RUNNING + " · " + rc.degraded(com.milad.frostpro.engine.Level.SUSPEND)),
                com.milad.frostpro.data.HistoryEntry(now - 600, "info", "com.chrome.betu", "Chrome Beta", "accessibility", "force_stop", true, rc.SKIPPED_IDLE),
                com.milad.frostpro.data.HistoryEntry(now - 400, "info", "com.google.android.overlay.modules.documentsui", "Files overlay", "", "force_stop", true, rc.NOT_APPLICABLE),
                com.milad.frostpro.data.HistoryEntry(now - 200, "freeze", "com.ubercab", "Uber", "accessibility", "force_stop", true, rc.UNVERIFIED),
                // 1.2.0: VPN of another app = warning note; cache rows
                com.milad.frostpro.data.HistoryEntry(now - 150, "freeze", "com.duolingo", "Duolingo", "accessibility", "force_stop", true,
                    rc.NOT_RUNNING + " · " + rc.VPN_OTHER_APP),
                com.milad.frostpro.data.HistoryEntry(now - 120, "cache", "com.instagram.android", "Instagram", "accessibility", "clear_cache", true,
                    com.milad.frostpro.engine.cache.CacheText.freed(412_000_000)),
                com.milad.frostpro.data.HistoryEntry(now - 110, "error", "com.ubercab", "Uber", "accessibility", "clear_cache", false,
                    com.milad.frostpro.engine.cache.CacheText.SAFETY_ABORT),
                com.milad.frostpro.data.HistoryEntry(now - 100, "cache", "", "", "accessibility", "clear_cache", true,
                    com.milad.frostpro.engine.cache.CacheText.freed(1_234_000_000) + " · apps 7"),
            ))
        }
        // 1.2.0: a prepared cache scan (Robolectric has no StorageStatsManager data)
        val sizes = mapOf(
            "com.instagram.android" to 412_000_000L, "com.google.android.youtube" to 286_000_000L, "org.telegram.messenger" to 1_180_000_000L,
            "com.spotify.music" to 164_000_000L, "com.whatsapp" to 58_500_000L, "com.twitter.android" to 96_000_000L,
            "com.amazon.mShop.android.shopping" to 21_300_000L, "com.duolingo" to 7_400_000L, "com.ubercab" to 3_200_000L,
            "com.netflix.mediaclient" to 0L, "com.facebook.katana" to 133_000_000L, "com.king.candycrushsaga" to 640_000L,
            "com.chrome.beta" to 74_000_000L, "com.chrome.betu" to 12_000_000L, "com.miui.weather2" to 9_800_000L,
        )
        val labels = apps.associate { it.first to it.second }
        app.engine.cache.publish(com.milad.frostpro.engine.cache.CacheScan(
            sizes.map { (p, b) -> com.milad.frostpro.engine.cache.CacheItem(p, labels[p] ?: p, b, system = p == "com.miui.weather2") },
            at = System.currentTimeMillis(), sizesKnown = true))
        app.data.settings.cacheExclusions.value = setOf("org.telegram.messenger")
        app.data.settings.cacheLastCleaned.value = System.currentTimeMillis() - 26 * 3_600_000L
        app.data.settings.cacheLastFreed.value = 842_000_000L
        app.data.settings.cacheTotalFreed.value = 5_630_000_000L
        app.apps.refresh()
        val t0 = System.currentTimeMillis()
        while (app.apps.apps.value.isNullOrEmpty() && System.currentTimeMillis() - t0 < 10_000) Thread.sleep(50)
    }

    private fun shot(name: String, tab: MainTab = MainTab.HOME, dark: Boolean = false, route: Route? = null, themeId: String = "yakh", settingsPage: String? = null) {
        val app = FrostApp.from(rule.activity)
        seed(app)
        if (settingsPage != null) com.milad.frostpro.ui.settings.SettingsNav.request.value = settingsPage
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

    /** Renders [content] on a themed surface (bottom-sheet contents without the sheet window). */
    private fun content(name: String, dark: Boolean = false, body: @androidx.compose.runtime.Composable () -> Unit) {
        val app = FrostApp.from(rule.activity)
        seed(app)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            FrostTheme(FrostAppearance(mode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, themeId = "yakh", motion = "standard")) {
                CompositionLocalProvider(LocalApp provides app) {
                    androidx.compose.material3.Surface(color = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerLow) {
                        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.padding(top = 16.dp)) { body() }
                    }
                }
            }
        }
        repeat(6) { rule.mainClock.advanceTimeBy(500); Thread.sleep(150) }
        rule.onRoot().captureRoboImage("build/screenshots/${prefix}_$name.png")
    }

    // 1.1.0: picker with Select all / Deselect all / Invert, filter hints and the system-app warning; help sheet.
    @Test fun picker_user_light() = content("picker_user_light") {
        com.milad.frostpro.ui.common.AppPickerContent("Freeze list", setOf("com.instagram.android"), {}, {},
            androidx.compose.ui.Modifier.fillMaxSize())
    }
    @Test fun picker_all_dark() = content("picker_all_dark", dark = true) {
        com.milad.frostpro.ui.common.AppPickerContent("Freeze list", setOf("com.instagram.android"), {}, {},
            androidx.compose.ui.Modifier.fillMaxSize(), initialSystem = true,
            preselect = setOf("com.instagram.android", "com.miui.weather2", "com.ubercab"))
    }
    @Test fun help_light() = content("help_light") { com.milad.frostpro.ui.common.HelpContent() }
    @Test fun help_dark() = content("help_dark", dark = true) { com.milad.frostpro.ui.common.HelpContent() }
    @Test fun backends_dark() {
        // Accessibility switched on → its pill must read "Force stop" / «توقف اجباری» (was the raw key "force stop").
        val a = rule.activity
        android.provider.Settings.Secure.putString(a.contentResolver, android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            com.milad.frostpro.engine.a11y.FrostAccessibilityService.component(a).flattenToString())
        shot("backends_dark", dark = true, route = Route.Backends)
    }

    // 1.2.0: Clear cache (Accessibility backend → checkboxes + Clean bar; none → App info buttons)
    private fun a11yOn() {
        val a = rule.activity
        android.provider.Settings.Secure.putString(a.contentResolver, android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            com.milad.frostpro.engine.a11y.FrostAccessibilityService.component(a).flattenToString())
    }
    @Test fun cache_light() { a11yOn(); shot("cache_light", route = Route.Cache) }
    @Test fun cache_dark() { a11yOn(); shot("cache_dark", dark = true, route = Route.Cache) }
    @Test fun cache_none_light() = shot("cache_none_light", route = Route.Cache)

    // 1.2.0 additions: the saved Cache list (card + picker with sizes) and the one-app test run dialog
    private val cacheListSeed = setOf("com.instagram.android", "com.google.android.youtube", "com.spotify.music", "com.facebook.katana", "com.chrome.beta")
    @Test fun cache_list_light() {
        a11yOn(); FrostApp.from(rule.activity).data.settings.cacheList.value = cacheListSeed
        shot("cache_list_light", route = Route.Cache)
    }
    @Test fun cache_list_dark() {
        a11yOn(); FrostApp.from(rule.activity).data.settings.cacheList.value = cacheListSeed
        shot("cache_list_dark", dark = true, route = Route.Cache)
    }
    @Test fun picker_cache_light() = content("picker_cache_light") {
        val app = FrostApp.from(rule.activity)
        val sizes = app.engine.cache.scan.value?.items.orEmpty().associate { it.pkg to it.cacheBytes }
        com.milad.frostpro.ui.common.AppPickerContent(androidx.compose.ui.res.stringResource(R.string.cache_list_title), cacheListSeed, {}, {},
            androidx.compose.ui.Modifier.fillMaxSize(), sizes = sizes)
    }
    @OptIn(com.github.takahirom.roborazzi.ExperimentalRoborazziApi::class)
    private fun trialShot(name: String, dark: Boolean) {
        val app = FrostApp.from(rule.activity)
        seed(app)
        val r = com.milad.frostpro.engine.cache.CacheReport(
            listOf(
                com.milad.frostpro.engine.cache.CacheResult.Cleaned("com.instagram.android", 412_000_000L),
                com.milad.frostpro.engine.cache.CacheResult.Skipped("com.google.android.youtube", com.milad.frostpro.engine.cache.CacheText.TRIAL_WAIT),
                com.milad.frostpro.engine.cache.CacheResult.Skipped("com.spotify.music", com.milad.frostpro.engine.cache.CacheText.TRIAL_WAIT),
            ),
            com.milad.frostpro.engine.cache.CacheBackend.ACCESSIBILITY, trialRemaining = listOf("com.google.android.youtube", "com.spotify.music"), trial = true,
        )
        rule.mainClock.autoAdvance = false
        rule.setContent {
            FrostTheme(FrostAppearance(mode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, themeId = "yakh", motion = "standard")) {
                CompositionLocalProvider(LocalApp provides app) {
                    androidx.compose.material3.Surface(androidx.compose.ui.Modifier.fillMaxSize(), color = androidx.compose.material3.MaterialTheme.colorScheme.background) {}
                    com.milad.frostpro.ui.cache.CacheTrialDialog(r, {}, {})
                }
            }
        }
        repeat(6) { rule.mainClock.advanceTimeBy(500); Thread.sleep(150) }
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/screenshots/${prefix}_$name.png")
    }
    @Test fun cache_trial_light() = trialShot("cache_trial_light", dark = false)
    @Test fun cache_trial_dark() = trialShot("cache_trial_dark", dark = true)

    // ---- 1.3.0 ------------------------------------------------------------------------------------------------
    @org.junit.After fun clearPreviews() {
        com.milad.frostpro.ui.lists.ListsPreview.suggestions = null
        com.milad.frostpro.ui.history.StatsPreview.offenders = null
        com.milad.frostpro.ui.settings.DiagPreview.conflicts = null
        com.milad.frostpro.ui.settings.DiagPreview.exits = null
        com.milad.frostpro.ui.apps.AppDetailPreview.wake = null
    }

    private fun suggestSeed() {
        val now = System.currentTimeMillis()
        com.milad.frostpro.ui.lists.ListsPreview.suggestions = com.milad.frostpro.engine.RarelyUsed.Result(listOf(
            com.milad.frostpro.engine.RarelyUsed.Suggestion("com.amazon.mShop.android.shopping", null),
            com.milad.frostpro.engine.RarelyUsed.Suggestion("com.duolingo", now - 40 * 86_400_000L),
            com.milad.frostpro.engine.RarelyUsed.Suggestion("com.twitter.android", now - 12 * 86_400_000L),
            com.milad.frostpro.engine.RarelyUsed.Suggestion("com.google.android.youtube", now - 9 * 86_400_000L),
        ), days = 7, historyDays = 5)
    }
    @Test fun lists_suggest_light() { suggestSeed(); shot("lists_suggest_light", route = Route.Lists("frost")) }
    @Test fun lists_suggest_dark() { suggestSeed(); shot("lists_suggest_dark", dark = true, route = Route.Lists("frost")) }

    private fun offenderSeed() {
        val now = System.currentTimeMillis()
        com.milad.frostpro.ui.history.StatsPreview.offenders = listOf(
            com.milad.frostpro.engine.RestartWatch.Offender("org.telegram.messenger", 9, now - 600_000),
            com.milad.frostpro.engine.RestartWatch.Offender("com.whatsapp", 6, now - 3_600_000),
            com.milad.frostpro.engine.RestartWatch.Offender("com.instagram.android", 2, now - 7_200_000),
        )
    }
    @Test fun stats_offenders_light() { offenderSeed(); shot("stats_offenders_light", route = Route.Stats) }
    @Test fun stats_offenders_dark() { offenderSeed(); shot("stats_offenders_dark", dark = true, route = Route.Stats) }

    private fun diagSeed() {
        val now = System.currentTimeMillis()
        com.milad.frostpro.ui.settings.DiagPreview.conflicts = listOf(com.milad.frostpro.engine.Conflicts.Found("com.tafayor.killall", "KillApps"))
        com.milad.frostpro.ui.settings.DiagPreview.exits = listOf(
            com.milad.frostpro.engine.ExitReasons.Exit(now - 1_800_000, com.milad.frostpro.engine.ExitReasons.USER_REQUESTED, "stop com.milad.frostpro due to from pid 1234", 400, "com.milad.frostpro"),
            com.milad.frostpro.engine.ExitReasons.Exit(now - 86_400_000, com.milad.frostpro.engine.ExitReasons.LOW_MEMORY, null, 400, "com.milad.frostpro"),
            com.milad.frostpro.engine.ExitReasons.Exit(now - 2 * 86_400_000, com.milad.frostpro.engine.ExitReasons.PACKAGE_UPDATED, null, 100, "com.milad.frostpro"),
        )
    }
    @Test fun diagnostics_light() { diagSeed(); shot("diagnostics_light", route = Route.Diagnostics) }
    @Test fun diagnostics_dark() { diagSeed(); shot("diagnostics_dark", dark = true, route = Route.Diagnostics) }

    private fun a11ySetupSeed() {
        val app = FrostApp.from(rule.activity)
        app.data.settings.a11yDisclosureAccepted.value = true
    }
    @Test fun setup_a11y_heal_light() { a11ySetupSeed(); shot("setup_a11y_heal_light", route = Route.Setup(BackendId.ACCESSIBILITY)) }
    @Test fun setup_a11y_heal_dark() { a11ySetupSeed(); shot("setup_a11y_heal_dark", dark = true, route = Route.Setup(BackendId.ACCESSIBILITY)) }
    @Test fun settings_automation_light() = shot("settings_automation_light", MainTab.SETTINGS, settingsPage = "automation")
    @Test fun settings_automation_dark() = shot("settings_automation_dark", MainTab.SETTINGS, dark = true, settingsPage = "automation")
    @Test fun heal_card_light() = content("heal_card_light") { com.milad.frostpro.ui.common.SelfHealCard() }
    @Test fun heal_card_dark() = content("heal_card_dark", dark = true) { com.milad.frostpro.ui.common.SelfHealCard() }
    @Test fun heal_card_granted_dark() {
        shadowOf(rule.activity.application).grantPermissions(com.milad.frostpro.engine.a11y.A11ySelfHeal.PERMISSION)
        content("heal_card_granted_dark", dark = true) { com.milad.frostpro.ui.common.SelfHealCard() }
    }
    // ---- 1.3.1 ----
    private fun with131(effective: com.milad.frostpro.engine.Level?, vpn: Set<String>?, block: () -> Unit) {
        com.milad.frostpro.ui.common.Preview131.effective = effective
        com.milad.frostpro.ui.common.Preview131.vpnOwners = vpn
        try { block() } finally {
            com.milad.frostpro.ui.common.Preview131.effective = null
            com.milad.frostpro.ui.common.Preview131.vpnOwners = null
        }
    }
    private val swipeExits get() = listOf(com.milad.frostpro.engine.ExitReasons.Exit(System.currentTimeMillis() - 600_000,
        com.milad.frostpro.engine.ExitReasons.OTHER, "SwipeUpClean", 100, "com.milad.frostpro"))
    @Test fun recents_kill_light() = content("recents_kill_light") { com.milad.frostpro.ui.common.RecentsKillCard(swipeExits) }
    @Test fun recents_kill_dark() = content("recents_kill_dark", dark = true) { com.milad.frostpro.ui.common.RecentsKillCard(swipeExits) }
    @Test fun level_notice_light() = with131(com.milad.frostpro.engine.Level.FORCE_STOP, setOf("com.v2ray.ang")) {
        content("level_notice_light") {
            androidx.compose.foundation.layout.Column {
                com.milad.frostpro.ui.common.LevelFallbackNotice(com.milad.frostpro.engine.Level.SUSPEND) {}
                com.milad.frostpro.ui.common.VpnOnListWarning(setOf("com.v2ray.ang"))
            }
        }
    }
    @Test fun level_notice_dark() = with131(com.milad.frostpro.engine.Level.FORCE_STOP, setOf("com.v2ray.ang")) {
        content("level_notice_dark", dark = true) {
            androidx.compose.foundation.layout.Column {
                com.milad.frostpro.ui.common.LevelFallbackNotice(com.milad.frostpro.engine.Level.SUSPEND) {}
                com.milad.frostpro.ui.common.VpnOnListWarning(setOf("com.v2ray.ang"))
            }
        }
    }
    @Test fun settings_engine_light() = with131(com.milad.frostpro.engine.Level.FORCE_STOP, null) {
        shot("settings_engine_light", MainTab.SETTINGS, settingsPage = "engine")
    }
    @Test fun settings_engine_dark() = with131(com.milad.frostpro.engine.Level.FORCE_STOP, null) {
        shot("settings_engine_dark", MainTab.SETTINGS, dark = true, settingsPage = "engine")
    }

    @Test fun shortcuts_card_light() = content("shortcuts_card_light") { com.milad.frostpro.ui.common.ShortcutsCard() }
    @Test fun shortcuts_card_dark() = content("shortcuts_card_dark", dark = true) { com.milad.frostpro.ui.common.ShortcutsCard() }

    @OptIn(com.github.takahirom.roborazzi.ExperimentalRoborazziApi::class)
    private fun detailShot(name: String, dark: Boolean) {
        val app = FrostApp.from(rule.activity)
        seed(app)
        com.milad.frostpro.ui.apps.AppDetailPreview.wake = com.milad.frostpro.engine.WakeFacts(push = true, boot = true, widget = true, exactAlarm = true, jobs = true, foregroundService = true)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            FrostTheme(FrostAppearance(mode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, themeId = "yakh", motion = "standard")) {
                val scope = rememberCoroutineScope()
                val ui = remember { FrostUi(app, scope, rule.activity, MainTab.APPS) }
                CompositionLocalProvider(LocalApp provides app, com.milad.frostpro.ui.LocalUi provides ui) {
                    androidx.compose.material3.Surface(androidx.compose.ui.Modifier.fillMaxSize(), color = androidx.compose.material3.MaterialTheme.colorScheme.background) {}
                    com.milad.frostpro.ui.apps.AppDetailSheet("org.telegram.messenger") {}
                }
            }
        }
        repeat(8) { rule.mainClock.advanceTimeBy(500); Thread.sleep(150) }
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/screenshots/${prefix}_$name.png")
    }
    @Test fun detail_wake_light() = detailShot("detail_wake_light", dark = false)
    @Test fun detail_wake_dark() = detailShot("detail_wake_dark", dark = true)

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
    @Test fun history_light() = shot("history_light", route = Route.History)
    @Test fun history_dark() = shot("history_dark", dark = true, route = Route.History)
    @Test fun home_dark_firouzeh() = shot("home_dark_firouzeh", dark = true, themeId = "firouzeh")
}

@Config(sdk = [35], qualifiers = "fa-w400dp-h860dp-xhdpi")
class ScreenshotTestFa : ScreenshotTest() {
    override val prefix = "fa"
}

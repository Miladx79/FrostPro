package com.milad.frostpro.e2e

import com.milad.frostpro.ui.AppState
import com.milad.frostpro.ui.SettingsPage
import com.milad.frostpro.ui.Tab
import com.milad.frostpro.core.WorkService
import com.milad.frostpro.engine.Source
import org.junit.Assert.assertFalse

import android.content.Intent
import android.os.Build
import android.os.SystemClock
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import com.milad.frostpro.MainActivity
import com.milad.frostpro.R
import com.milad.frostpro.core.LogExport
import com.milad.frostpro.e2e.E2E.CACHE
import com.milad.frostpro.e2e.E2E.app
import com.milad.frostpro.e2e.E2E.assertSentinels
import com.milad.frostpro.e2e.E2E.bulk
import com.milad.frostpro.e2e.E2E.cacheBytes
import com.milad.frostpro.e2e.E2E.ctx
import com.milad.frostpro.e2e.E2E.device
import com.milad.frostpro.e2e.E2E.home
import com.milad.frostpro.e2e.E2E.instr
import com.milad.frostpro.e2e.E2E.launch
import com.milad.frostpro.e2e.E2E.log
import com.milad.frostpro.e2e.E2E.sh
import com.milad.frostpro.e2e.E2E.stoppedFlag
import com.milad.frostpro.engine.IdleMemo
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/** The real app UI on the emulator: every screen in fa / en × light / dark, Stop all and the cache test run from the UI, the tile, log export, navigation, wizard. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class UiE2ETest {
    @get:Rule val shots = FailureShots()
    private val s get() = app.data.settings

    @Before fun setUp() {
        E2E.prepare()
        s.exceptions.value = emptySet()
        s.stopSystemApps.value = false
    }

    private fun onMain(block: () -> Unit) = instr.runOnMainSync(block)

    private fun ui(): AppState {
        var u: AppState? = null
        E2E.waitUntil(5_000) { u = AppState.current?.get(); u != null }
        return assertNotNull("AppState not created", u).let { u!! }
    }

    /** The app's own language, the way the user sets it (Android 13+: the system per-app language). */
    private fun setLocale(tag: String) {
        if (Build.VERSION.SDK_INT >= 33) {
            log("set-app-locales $tag: " + sh("cmd locale set-app-locales ${ctx.packageName} --locales $tag 2>&1"))
            SystemClock.sleep(800)
        } else onMain { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag)) }
    }

    private fun openApp(extraOpen: String? = null): ActivityScenario<MainActivity> {
        val i = Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (extraOpen != null) i.putExtra(MainActivity.EXTRA_OPEN, extraOpen)
        val sc = ActivityScenario.launch<MainActivity>(i)
        device.waitForIdle(2_000)
        SystemClock.sleep(900)
        return sc
    }

    /** A string in the language the activity shows right now. */
    private fun ActivityScenario<MainActivity>.str(id: Int): String {
        var out = ""
        onActivity { out = it.getString(id) }
        return out
    }

    @Test fun u01_everyScreenOpensInFaAndEnLightAndDark() {
        var count = 0
        for (lang in listOf("en", "fa")) for (mode in listOf("light", "dark")) {
            setLocale(lang)
            s.themeMode.value = mode
            val sc = openApp()
            val ui = ui()
            var shown = ""
            sc.onActivity { shown = it.resources.configuration.locales[0].language }
            assertEquals("the app did not switch to $lang", lang, shown)
            for (t in Tab.entries) {
                onMain { ui.selectTab(t) }
                SystemClock.sleep(t.let { if (it == Tab.CACHE) 2_500L else 900L })
                E2E.screenshot("screen_${lang}_${mode}_tab_${t.name.lowercase()}"); count++
                assertEquals("activity died on tab $t ($lang/$mode)", Lifecycle.State.RESUMED, sc.state)
            }
            for (p in SettingsPage.entries.filter { it != SettingsPage.ROOT }) {
                onMain { ui.selectTab(Tab.SETTINGS); ui.settingsPage = p }
                SystemClock.sleep(900)
                E2E.screenshot("screen_${lang}_${mode}_settings_${p.name.lowercase()}"); count++
                assertEquals("activity died on settings/$p ($lang/$mode)", Lifecycle.State.RESUMED, sc.state)
            }
            onMain { ui.onboarding = true }
            SystemClock.sleep(900)
            E2E.screenshot("screen_${lang}_${mode}_onboarding"); count++
            onMain { ui.onboarding = false; ui.selectTab(Tab.HOME) }
            sc.close()
        }
        setLocale("en")
        s.themeMode.value = "system"
        log("u01 opened $count screens")
        assertTrue(E2E.anrOrCrashLines().joinToString("\n"), E2E.anrOrCrashLines().isEmpty())
    }

    @Test fun u02_stopAllFromTheHomeScreen() {
        setLocale("en")
        val a = bulk(13); val b = bulk(14)
        listOf(a, b).forEach { launch(it, "--es svc bg"); home(); IdleMemo.wake(ctx, it) }
        val sc = openApp()
        onMain { ui().selectTab(Tab.HOME) }
        // the list must show both apps before the tap (Stop all closes what Home shows)
        assertTrue("Home list misses the running dummies", E2E.waitUntil(20_000, 1_000) {
            onMain { ui().refreshRunning() }; SystemClock.sleep(600)
            ui().running?.map { it.pkg }?.containsAll(listOf(a, b)) == true
        })
        E2E.screenshot("ui_home_before")
        val stop = device.wait(Until.findObject(By.desc(sc.str(R.string.stop_all))), 5_000)
            ?: device.wait(Until.findObject(By.text(sc.str(R.string.stop_all))), 3_000)
        assertNotNull("Stop all button not on Home", stop)
        stop.click()
        assertTrue("Stop all from the UI did not stop the apps (a=${stoppedFlag(a)}, b=${stoppedFlag(b)})",
            E2E.waitUntil(180_000, 500) { stoppedFlag(a) && stoppedFlag(b) && !app.engine.busy })
        SystemClock.sleep(1500)
        E2E.screenshot("ui_home_result")
        val rows = app.data.history.entries.value.filter { it.kind == "stop" && it.pkg in setOf(a, b) }
        assertTrue("History has no stop rows: $rows", rows.size >= 2)
        sc.close()
    }

    @Test fun u03_cacheTestRunDialogThenContinue() {
        setLocale("en")
        s.cacheA11yTrialOk.value = false
        s.cacheList.value = emptySet()
        s.cacheExclusions.value = emptySet()
        val big = CACHE; val small = bulk(16)
        launch(big, "--ei cache_mb 9", finish = true); home()
        launch(small, "--ei cache_mb 4", finish = true); home()
        val sc = openApp("cache")
        SystemClock.sleep(2500)
        E2E.screenshot("ui_cache_screen")
        onMain {
            WorkService.confirmedCache = listOf(big, small)
            WorkService.start(ctx, WorkService.CLEAN_CACHE, Source.USER)
        }
        val cont = device.wait(Until.findObject(By.text(sc.str(R.string.cache_trial_continue))), 90_000)
        E2E.screenshot("ui_cache_trial_dialog")
        assertNotNull("test-run dialog did not appear", cont)
        assertTrue("test run cleaned the wrong app", cacheBytes(big) < 1_000_000 && cacheBytes(small) >= 3_500_000)
        assertSentinels(big, "UI test run"); assertSentinels(small, "UI test run (waiting)")
        cont.click()
        assertTrue("continue did not clean the waiting app (${cacheBytes(small)})", E2E.waitUntil(90_000, 500) { cacheBytes(small) < 1_000_000 && !app.engine.busy })
        assertTrue("approval not remembered", s.cacheA11yTrialOk.value)
        assertSentinels(small, "UI continue")
        SystemClock.sleep(1200)
        E2E.screenshot("ui_cache_done")
        sc.close()
    }

    @Test fun u04_quickSettingsStopAllTile() {
        assumeTrue("cmd statusbar click-tile needs Android 11+", Build.VERSION.SDK_INT >= 30)
        val pkg = bulk(15)
        launch(pkg, "--es svc bg"); home(); IdleMemo.wake(ctx, pkg)
        val tile = "${ctx.packageName}/com.milad.frostpro.core.StopAllTileService"
        log("add-tile: " + sh("cmd statusbar add-tile $tile 2>&1"))
        var started = false
        for (attempt in 0 until 3) {
            sh("cmd statusbar expand-settings")
            SystemClock.sleep(2000L + attempt * 1000L)
            log("click-tile #$attempt: " + sh("cmd statusbar click-tile $tile 2>&1"))
            SystemClock.sleep(500)
            sh("cmd statusbar collapse")
            started = E2E.waitUntil(10_000, 250) { app.engine.busy || stoppedFlag(pkg) }
            if (started) break
        }
        log("u04 tile click started a run: $started")
        val ok = E2E.waitUntil(240_000, 500) { stoppedFlag(pkg) && !app.engine.busy }
        sh("cmd statusbar collapse")
        E2E.screenshot("ui_tile_after")
        assertTrue("Stop all tile did not stop $pkg", ok)
        assertTrue(app.data.history.entries.value.any { it.pkg == pkg && it.kind == "stop" })
    }

    @Test fun u05_logExportFile() = runBlocking<Unit> {
        val text = LogExport.build(ctx)
        val f = LogExport.writeShareFile(ctx, text)
        log("u05 ${f.absolutePath} ${f.length()} B")
        assertTrue(f.isFile && f.length() > 500)
        val t = f.readText()
        for (needle in listOf("FrostPro log", "Accessibility: enabled, service running", "Usage access: true", "History (newest first):", "Running now"))
            assertTrue("log misses '$needle'", t.contains(needle))
        E2E.writeArtifact("exported-log.txt", t)
    }

    /** 2.0 bug fix: Settings → Appearance → change → Home → Settings opens the Settings root, not Appearance. */
    @Test fun u06_settingsTabAlwaysOpensItsRoot() {
        setLocale("en")
        val sc = openApp()
        // The same word can be a page title and a tab label: click the lowest one on screen (tabs sit at the bottom).
        fun click(id: Int) {
            device.wait(Until.findObject(By.text(sc.str(id))), 5_000)
            val o = device.findObjects(By.text(sc.str(id))).maxByOrNull { it.visibleBounds.top }
            assertNotNull("'${sc.str(id)}' not on screen", o); o!!.click(); SystemClock.sleep(700)
        }
        click(R.string.tab_settings)
        click(R.string.set_appearance)
        assertEquals(SettingsPage.APPEARANCE, ui().settingsPage)
        click(R.string.theme_dark)
        assertEquals("dark", s.themeMode.value)
        click(R.string.tab_home)
        click(R.string.tab_settings)
        E2E.screenshot("ui_settings_after_back")
        assertEquals("Settings did not open its root page", SettingsPage.ROOT, ui().settingsPage)
        assertNotNull("Settings root rows missing", device.wait(Until.findObject(By.text(sc.str(R.string.set_never_close))), 3_000))
        // re-selecting the Settings tab while on a sub-page also returns to the root
        onMain { ui().settingsPage = SettingsPage.ABOUT } // the About row may be below the fold on small emulators
        SystemClock.sleep(700)
        click(R.string.tab_settings)
        assertEquals(SettingsPage.ROOT, ui().settingsPage)
        s.themeMode.value = "system"
        sc.close()
    }

    /** The wizard sees permissions that are already granted, ticks them and moves on by itself. */
    @Test fun u07_wizardDetectsGrantedPermissions() {
        setLocale("en")
        s.onboardingDone.value = false
        val sc = openApp()
        assertTrue("wizard not shown on first run", ui().onboarding)
        val start = device.wait(Until.findObject(By.text(sc.str(R.string.ob_start))), 5_000)
        assertNotNull("welcome page missing", start)
        start.click()
        // accessibility + usage access (+ notifications) are granted on the emulator: each page ticks itself
        val done = device.wait(Until.findObject(By.text(sc.str(R.string.ob_done_action))), 15_000)
        E2E.screenshot("ui_wizard_done")
        assertNotNull("wizard did not reach the Done page by itself", done)
        done.click()
        SystemClock.sleep(800)
        assertTrue("onboarding not saved", s.onboardingDone.value)
        assertFalse(ui().onboarding)
        sc.close()
    }
}

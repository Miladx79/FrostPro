package com.milad.frostpro.e2e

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
import com.milad.frostpro.core.Notifications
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
import com.milad.frostpro.engine.BackendId
import com.milad.frostpro.engine.IdleMemo
import com.milad.frostpro.ui.FrostUi
import com.milad.frostpro.ui.MainTab
import com.milad.frostpro.ui.Route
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

/** The real app UI on the emulator: every screen in fa / en × light / dark, Boost and the cache test run from the UI, the QS tile, log export. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class UiE2ETest {
    @get:Rule val shots = FailureShots()
    private val s get() = app.data.settings

    @Before fun setUp() {
        E2E.prepare()
        s.preferredBackend.value = "accessibility"
        s.rootEnabled.value = false
        s.exceptions.value = emptySet()
        s.appLock.value = false
    }

    private fun onMain(block: () -> Unit) = instr.runOnMainSync(block)

    private fun ui(): FrostUi {
        var u: FrostUi? = null
        E2E.waitUntil(5_000) { u = FrostUi.current?.get(); u != null }
        return assertNotNull("FrostUi not created", u).let { u!! }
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
        if (extraOpen != null) i.putExtra(Notifications.EXTRA_OPEN, extraOpen)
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
        val routes: List<Route> = listOf(
            Route.Groups, Route.GroupEdit(null), Route.Schedules, Route.ScheduleEdit(null), Route.History, Route.Stats,
            Route.Backends, Route.Lists("frost"), Route.Lists("exceptions"), Route.Diagnostics, Route.Licenses,
            Route.FixBackground, Route.Cache, Route.Onboarding,
        ) + BackendId.entries.map { Route.Setup(it) }
        val settingsPages = listOf("appearance", "engine", "automation", "lists", "notifications", "backup", "updates", "about")
        var count = 0
        for (lang in listOf("en", "fa")) for (mode in listOf("light", "dark")) {
            setLocale(lang)
            s.themeMode.value = mode
            val sc = openApp()
            val ui = ui()
            var shown = ""
            sc.onActivity { shown = it.resources.configuration.locales[0].language }
            assertEquals("the app did not switch to $lang", lang, shown)
            for (t in MainTab.entries) {
                onMain { ui.stack.clear(); ui.tab = t }
                SystemClock.sleep(700)
                E2E.screenshot("screen_${lang}_${mode}_tab_${t.name.lowercase()}"); count++
                assertEquals("activity died on tab $t ($lang/$mode)", Lifecycle.State.RESUMED, sc.state)
            }
            for (p in settingsPages) {
                onMain { ui.stack.clear(); ui.tab = MainTab.SETTINGS; com.milad.frostpro.ui.settings.SettingsNav.request.value = p }
                SystemClock.sleep(700)
                if (lang == "fa" || mode == "light") E2E.screenshot("screen_${lang}_${mode}_settings_$p")
                count++
                assertEquals("activity died on settings/$p ($lang/$mode)", Lifecycle.State.RESUMED, sc.state)
            }
            onMain { ui.stack.clear(); ui.tab = MainTab.HOME }
            for (r in routes) {
                onMain { ui.stack.clear(); ui.push(r) }
                SystemClock.sleep(650)
                val name = r.toString().replace(Regex("[^A-Za-z0-9]+"), "_").trim('_').lowercase()
                E2E.screenshot("screen_${lang}_${mode}_$name"); count++
                assertEquals("activity died on $r ($lang/$mode)", Lifecycle.State.RESUMED, sc.state)
            }
            // an app's detail sheet
            onMain { ui.stack.clear(); ui.tab = MainTab.APPS; ui.detail = E2E.SVC }
            SystemClock.sleep(900)
            E2E.screenshot("screen_${lang}_${mode}_detail"); count++
            onMain { ui.detail = null }
            sc.close()
        }
        setLocale("en")
        s.themeMode.value = "system"
        log("u01 opened $count screens")
        assertTrue(E2E.anrOrCrashLines().joinToString("\n"), E2E.anrOrCrashLines().isEmpty())
    }

    @Test fun u02_boostFromTheHomeScreen() {
        setLocale("en")
        val a = bulk(13); val b = bulk(14)
        listOf(a, b).forEach { launch(it, "--es svc bg"); home(); IdleMemo.wake(ctx, it) }
        val sc = openApp()
        onMain { ui().stack.clear(); ui().tab = MainTab.HOME }
        SystemClock.sleep(600)
        val boost = device.wait(Until.findObject(By.text(sc.str(R.string.action_boost))), 5_000)
        assertNotNull("Boost button not on Home", boost)
        boost.click()
        // the confirm dialog: "Stop N apps?" with a Boost button
        val dialogBtn = device.wait(Until.findObject(By.text(sc.str(R.string.action_boost)).clickable(true)), 6_000)
            ?: device.wait(Until.findObject(By.text(sc.str(R.string.action_boost))), 2_000)
        E2E.screenshot("ui_boost_confirm")
        assertNotNull("Boost confirm dialog missing", dialogBtn)
        dialogBtn.click()
        assertTrue("Boost from the UI did not stop the apps (a=${stoppedFlag(a)}, b=${stoppedFlag(b)})",
            E2E.waitUntil(90_000, 500) { stoppedFlag(a) && stoppedFlag(b) && !app.engine.busy })
        SystemClock.sleep(1500)
        E2E.screenshot("ui_boost_result")
        val rows = app.data.history.entries.value.filter { it.kind == "boost" && it.pkg in setOf(a, b) }
        assertTrue("History has no Boost rows: $rows", rows.size >= 2)
        sc.close()
    }

    @Test fun u03_cacheTestRunDialogThenContinue() {
        setLocale("en")
        s.cacheA11yTrialOk.value = false
        s.cacheList.value = emptySet()
        val big = CACHE; val small = bulk(16)
        launch(big, "--ei cache_mb 9", finish = true); home()
        launch(small, "--ei cache_mb 4", finish = true); home()
        val sc = openApp("cache")
        SystemClock.sleep(1500)
        E2E.screenshot("ui_cache_screen")
        onMain { ui().startCleanCache(listOf(big, small)) }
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

    @Test fun u04_quickSettingsBoostTile() {
        assumeTrue("cmd statusbar click-tile needs Android 11+", Build.VERSION.SDK_INT >= 30)
        val pkg = bulk(15)
        launch(pkg, "--es svc bg"); home(); IdleMemo.wake(ctx, pkg)
        val tile = "${ctx.packageName}/com.milad.frostpro.tiles.BoostTileService"
        log("add-tile: " + sh("cmd statusbar add-tile $tile 2>&1"))
        // the panel open = the tile is listening (Android 15 drops clicks on a tile that is not listening, as a user
        // could never tap one). Right after add-tile System UI may not have built the tile view yet ("tileView is null"),
        // so a click that started nothing is repeated.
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
        val ok = E2E.waitUntil(90_000, 500) { stoppedFlag(pkg) && !app.engine.busy }
        sh("cmd statusbar collapse")
        E2E.screenshot("ui_tile_after")
        assertTrue("Boost tile did not stop $pkg", ok)
        assertTrue(app.data.history.entries.value.any { it.pkg == pkg && it.kind == "boost" })
    }

    @Test fun u05_logExportFile() = runBlocking<Unit> {
        val text = LogExport.build(ctx)
        val f = LogExport.writeShareFile(ctx, text)
        log("u05 ${f.absolutePath} ${f.length()} B")
        assertTrue(f.isFile && f.length() > 500)
        val t = f.readText()
        for (needle in listOf("FrostPro log", "Accessibility: enabled, service running", "Usage access: true", "History (newest first):", "boost"))
            assertTrue("log misses '$needle'", t.contains(needle))
        E2E.writeArtifact("exported-log.txt", t)
    }
}

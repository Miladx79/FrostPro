package com.milad.frostpro.e2e

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.milad.frostpro.e2e.E2E.CACHE
import com.milad.frostpro.e2e.E2E.app
import com.milad.frostpro.e2e.E2E.assertSentinels
import com.milad.frostpro.e2e.E2E.bulk
import com.milad.frostpro.e2e.E2E.cacheBytes
import com.milad.frostpro.e2e.E2E.ctx
import com.milad.frostpro.e2e.E2E.home
import com.milad.frostpro.e2e.E2E.launch
import com.milad.frostpro.e2e.E2E.log
import com.milad.frostpro.engine.Source
import com.milad.frostpro.engine.cache.CacheBackend
import com.milad.frostpro.engine.cache.CacheResult
import com.milad.frostpro.engine.cache.CacheStats
import com.milad.frostpro.engine.cache.CacheText
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * Clear cache through the real accessibility service on AOSP Settings (App info → Storage & cache → Clear cache).
 * The critical assertion: the dummy apps' data sentinels (files/, shared_prefs/, databases/) survive every clean.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class CacheE2ETest {
    @get:Rule val shots = FailureShots()
    private val engine get() = app.engine
    private val s get() = app.data.settings
    private val other = bulk(11)
    private val third = bulk(12)

    @Before fun setUp() {
        E2E.prepare()
        s.cacheExclusions.value = emptySet()
        s.cacheList.value = emptySet()
        s.cacheMinMb.value = 1
    }

    private fun fill(pkg: String, mb: Int) {
        launch(pkg, "--ei cache_mb $mb", finish = true); home()
        assertTrue("$pkg cache not filled (${cacheBytes(pkg)})", E2E.waitUntil(10_000) { cacheBytes(pkg) >= mb * 900_000L })
        assertTrue("StorageStats sees no cache for $pkg", E2E.waitUntil(8_000) { (CacheStats.cacheOf(ctx, pkg) ?: 0) >= mb * 900_000L })
        assertSentinels(pkg, "setup")
    }

    private fun CacheResult.freed() = (this as? CacheResult.Cleaned)?.freedBytes ?: -1

    @Test fun t01_firstAccessibilityCleanIsAOneAppTestRun() = runBlocking<Unit> {
        s.cacheA11yTrialOk.value = false
        fill(CACHE, 12); fill(other, 4)
        assertEquals(CacheBackend.ACCESSIBILITY, engine.cache.backend())
        val r = engine.cache.clean(listOf(CACHE, other), Source.USER)
        log("t01 $r")
        assertTrue("not a test run: $r", r.trial)
        assertEquals("the biggest app is the test app", listOf(other), r.trialRemaining)
        val res = r.results.first { it.pkg == CACHE }
        assertTrue("test app not cleaned: $res", res is CacheResult.Cleaned && res.freed() > 8_000_000)
        assertTrue("cache still there: ${cacheBytes(CACHE)}", cacheBytes(CACHE) < 1_000_000)
        assertTrue("the waiting app was touched", r.results.any { it.pkg == other && it is CacheResult.Skipped && it.reason == CacheText.TRIAL_WAIT })
        assertTrue("waiting app's cache changed", cacheBytes(other) >= 3_500_000)
        assertSentinels(CACHE, "test-run clean")
        assertSentinels(other, "test-run clean (waiting app)")
        E2E.screenshot("cache_after_trial")
    }

    @Test fun t02_afterApprovalTheRestIsCleaned() = runBlocking<Unit> {
        s.cacheA11yTrialOk.value = true
        fill(other, 4); fill(third, 3)
        val r = engine.cache.clean(listOf(other, third), Source.USER)
        log("t02 $r")
        assertTrue(!r.trial)
        for (p in listOf(other, third)) {
            val x = r.results.first { it.pkg == p }
            assertTrue("$p: $x", x is CacheResult.Cleaned && x.freed() > 2_000_000)
            assertTrue("$p cache remains ${cacheBytes(p)}", cacheBytes(p) < 1_000_000)
            assertSentinels(p, "full clean")
        }
        val rows = app.data.history.entries.value.filter { it.kind == "cache" && it.pkg in setOf(other, third) }
        assertTrue("History rows for the clean: $rows", rows.size >= 2 && rows.all { it.ok && it.message.startsWith(CacheText.FREED) })
    }

    /**
     * 2.0: one choice per app (ticked / unticked). A 1.x "Cache list" turns into "every other app unticked" at the
     * next scan, and the automatic clean then cleans only the ticked apps.
     */
    @Test fun t03_untickedAppsAreNotCleaned() = runBlocking<Unit> {
        s.cacheA11yTrialOk.value = true
        fill(CACHE, 6); fill(other, 5)
        s.cacheExclusions.value = emptySet()
        s.cacheList.value = setOf(CACHE) // legacy 1.x list
        engine.cache.rescan()
        assertTrue("legacy Cache list not migrated", s.cacheList.value.isEmpty() && other in s.cacheExclusions.value && CACHE !in s.cacheExclusions.value)
        val r = engine.cache.clean(null, Source.USER)
        log("t03 $r")
        val touched = r.results.map { it.pkg }.filter { it.startsWith(E2E.DUMMY) }
        assertEquals("only ticked apps may be cleaned: $touched", listOf(CACHE), touched)
        assertTrue(cacheBytes(CACHE) < 1_000_000)
        assertTrue("an unticked app lost its cache", cacheBytes(other) >= 4_000_000)
        assertSentinels(CACHE, "automatic clean")
        assertSentinels(other, "automatic clean (unticked)")
        s.cacheExclusions.value = emptySet()
    }

    @Test fun t04_runningAppKeepsItsDataToo() = runBlocking<Unit> {
        // the app is on screen in the background with its prefs loaded; clean, then reopen it and read the prefs again
        s.cacheA11yTrialOk.value = true
        launch(CACHE, "--ei cache_mb 5 --es svc bg"); home()
        SystemClock.sleep(1000)
        val r = engine.cache.clean(listOf(CACHE), Source.USER)
        log("t04 $r")
        assertTrue("${r.results}", r.results.first { it.pkg == CACHE } is CacheResult.Cleaned)
        assertSentinels(CACHE, "clean of a running app")
        launch(CACHE); home()
        assertSentinels(CACHE, "reopen after clean")
        E2E.forceStopShell(CACHE)
    }
}

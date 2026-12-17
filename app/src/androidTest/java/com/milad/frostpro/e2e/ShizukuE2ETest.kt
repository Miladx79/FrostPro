package com.milad.frostpro.e2e

import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import com.milad.frostpro.e2e.E2E.CACHE
import com.milad.frostpro.e2e.E2E.app
import com.milad.frostpro.e2e.E2E.assertSentinels
import com.milad.frostpro.e2e.E2E.bulk
import com.milad.frostpro.e2e.E2E.cacheBytes
import com.milad.frostpro.e2e.E2E.device
import com.milad.frostpro.e2e.E2E.home
import com.milad.frostpro.e2e.E2E.instr
import com.milad.frostpro.e2e.E2E.launch
import com.milad.frostpro.e2e.E2E.log
import com.milad.frostpro.e2e.E2E.sh
import com.milad.frostpro.e2e.E2E.stoppedFlag
import com.milad.frostpro.engine.BackendId
import com.milad.frostpro.engine.Level
import com.milad.frostpro.engine.Method
import com.milad.frostpro.engine.OpResult
import com.milad.frostpro.engine.Source
import com.milad.frostpro.engine.cache.CacheBackend
import com.milad.frostpro.engine.cache.CacheResult
import com.milad.frostpro.engine.privileged.ShizukuConnector
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import rikka.shizuku.Shizuku
import java.util.regex.Pattern

/**
 * The privileged path (Shizuku started over adb on the emulator; the root backend shares the same FrostServiceImpl):
 * suspend, disable, unfreeze, clear cache through the package manager, Boost with the exact running list.
 * Skipped when the workflow could not start Shizuku.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class ShizukuE2ETest {
    @get:Rule val shots = FailureShots()
    private val engine get() = app.engine
    private val s get() = app.data.settings

    @Before fun setUp() {
        E2E.prepare()
        assumeTrue("Shizuku is not running on this emulator", runCatching { Shizuku.pingBinder() }.getOrDefault(false))
        if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
            instr.runOnMainSync { ShizukuConnector.requestPermission() }
            val allow = device.wait(Until.findObject(By.text(Pattern.compile("(?i)allow( all the time)?"))), 10_000)
            E2E.screenshot("shizuku_permission")
            allow?.click()
            E2E.waitUntil(5_000) { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED }
        }
        ShizukuConnector.refresh()
        assumeTrue("Shizuku permission not granted", E2E.waitUntil(5_000) { ShizukuConnector.isReady })
        s.preferredBackend.value = "shizuku"
        s.restrictOnFreeze.value = true
        s.deepMethod.value = "disable"
    }

    @Test fun t01_suspendAndUnfreeze() = runBlocking<Unit> {
        val pkg = bulk(20)
        launch(pkg); home()
        val r = engine.freeze(listOf(pkg), Level.SUSPEND, Source.USER)
        log("shizuku suspend $r")
        val d = r.results.first() as? OpResult.Done
        assertTrue("suspend: ${r.results}", d != null && d.backend == BackendId.SHIZUKU && d.method == Method.SUSPEND)
        assertTrue("dumpsys says not suspended", E2E.suspendedInDumpsys(pkg))
        val u = engine.unfreeze(listOf(pkg))
        log("shizuku unsuspend $u")
        assertTrue("unfreeze: ${u.results}", u.results.first() is OpResult.Done)
        assertFalse("still suspended", E2E.suspendedInDumpsys(pkg))
    }

    @Test fun t02_disableAndUnfreeze() = runBlocking<Unit> {
        val pkg = bulk(21)
        val r = engine.freeze(listOf(pkg), Level.DEEP, Source.USER)
        log("shizuku deep $r")
        val d = r.results.first() as? OpResult.Done
        assertTrue("deep: ${r.results}", d != null && d.method == Method.DISABLE)
        assertEquals("disabled", E2E.enabledState(pkg))
        val u = engine.unfreeze(listOf(pkg))
        assertTrue("unfreeze: ${u.results}", u.results.first() is OpResult.Done)
        assertEquals("enabled", E2E.enabledState(pkg))
    }

    @Test fun t03_clearCacheKeepsData() = runBlocking<Unit> {
        launch(CACHE, "--ei cache_mb 7", finish = true); home()
        assertTrue("cache not filled: ${cacheBytes(CACHE)}", E2E.waitUntil(10_000) { cacheBytes(CACHE) > 6_000_000 })
        // Android 14+: Shizuku in adb mode may not clear caches any more (INTERNAL_DELETE_CACHE_FILES); Accessibility does it
        val shellOn14 = Build.VERSION.SDK_INT >= 34 && Shizuku.getUid() != 0
        val before = engine.cache.backend()
        if (shellOn14) assertEquals(CacheBackend.ACCESSIBILITY, before)
        s.cacheA11yTrialOk.value = true
        val r = engine.cache.clean(listOf(CACHE), Source.USER)
        log("shizuku cache (backend before=$before) $r")
        // Older builds where the shell's cache clear frees nothing: FrostPro notices, remembers it and redoes the clean
        // with Accessibility in the same run (Android 11 emulator).
        if (before == CacheBackend.SHIZUKU && r.backend != CacheBackend.SHIZUKU)
            assertEquals("after a failed Shizuku clean the next one uses Accessibility", CacheBackend.ACCESSIBILITY, engine.cache.backend())
        assertFalse("no test run", r.trial)
        val x = r.results.first { it.pkg == CACHE }
        assertTrue("$x", x is CacheResult.Cleaned)
        assertTrue("cache left: ${cacheBytes(CACHE)}", E2E.waitUntil(4_000) { cacheBytes(CACHE) < 1_000_000 })
        assertSentinels(CACHE, "Shizuku clear cache")
    }

    @Test fun t04_boostUsesTheExactRunningList() = runBlocking<Unit> {
        val pkgs = listOf(bulk(22), bulk(23))
        pkgs.forEach { launch(it, "--es svc bg"); home() }
        SystemClock.sleep(1000)
        val running = engine.runningExact()
        log("shizuku running ${running?.keys?.filter { it.startsWith(E2E.DUMMY) }}")
        assertTrue("exact running list misses the dummies: ${running?.keys}", running != null && running.keys.containsAll(pkgs))
        val plan = engine.boostPlan()
        assertTrue("plan $plan", plan.targets.containsAll(pkgs))
        val r = engine.boost(targets = plan.targets.filter { it.startsWith(E2E.DUMMY) }, skippedBusy = plan.skippedBusy)
        log("shizuku boost $r")
        pkgs.forEach { assertTrue("$it not stopped", E2E.waitUntil(3_000) { stoppedFlag(it) }) }
        s.preferredBackend.value = "auto"
    }
}

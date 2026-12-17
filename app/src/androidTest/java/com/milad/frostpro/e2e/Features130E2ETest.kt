package com.milad.frostpro.e2e

import android.app.KeyguardManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.milad.frostpro.core.WorkService
import com.milad.frostpro.e2e.E2E.app
import com.milad.frostpro.e2e.E2E.bulk
import com.milad.frostpro.e2e.E2E.ctx
import com.milad.frostpro.e2e.E2E.home
import com.milad.frostpro.e2e.E2E.launch
import com.milad.frostpro.e2e.E2E.log
import com.milad.frostpro.e2e.E2E.sh
import com.milad.frostpro.e2e.E2E.stoppedFlag
import com.milad.frostpro.engine.IdleMemo
import com.milad.frostpro.engine.Source
import com.milad.frostpro.engine.a11y.A11ySelfHeal
import com.milad.frostpro.engine.a11y.FrostAccessibilityService
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * 1.3.0 features on the AOSP emulator: Freeze & lock, the "Close app" Quick Settings tile, and Accessibility self-heal
 * (WRITE_SECURE_SETTINGS granted over adb, the service switched off, FrostPro switches it back on by itself).
 * Self-heal runs last: once the permission is granted it stays granted for the rest of the run.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class Features130E2ETest {
    @get:Rule val shots = FailureShots()
    private val s get() = app.data.settings

    @Before fun setUp() {
        E2E.prepare()
        s.preferredBackend.value = "accessibility"
        s.rootEnabled.value = false
        s.exceptions.value = emptySet()
        s.defaultLevel.value = "force_stop"
    }

    private fun screenLocked(): Boolean {
        val pm = ctx.getSystemService(PowerManager::class.java)
        val km = ctx.getSystemService(KeyguardManager::class.java)
        return !pm.isInteractive || km.isKeyguardLocked
    }

    @Test fun f01_freezeAndLockStopsTheListThenLocks() {
        assumeTrue("GLOBAL_ACTION_LOCK_SCREEN needs Android 9+", Build.VERSION.SDK_INT >= 28)
        val list = listOf(bulk(16), bulk(17))
        list.forEach { launch(it, "--es svc bg"); home(); IdleMemo.wake(ctx, it) }
        s.frostList.value = list.toSet()
        assertTrue("screen should be unlocked before the test", !screenLocked())
        WorkService.start(ctx, WorkService.FREEZE_LOCK, Source.SHORTCUT)
        val stopped = E2E.waitUntil(90_000, 500) { list.all { stoppedFlag(it) } }
        val locked = E2E.waitUntil(20_000, 300) { screenLocked() }
        log("f01 stopped=$stopped locked=$locked")
        // back to a usable screen for the next tests
        sh("input keyevent KEYCODE_WAKEUP"); SystemClock.sleep(500); sh("wm dismiss-keyguard"); SystemClock.sleep(800)
        assertTrue("Freeze & lock did not stop the Freeze list: ${list.map { it to stoppedFlag(it) }}", stopped)
        assertTrue("Freeze & lock did not lock the screen", locked)
        assertTrue("Freeze & lock rows in History", app.data.history.entries.value.count { it.pkg in list } >= 2)
        s.frostList.value = emptySet()
    }

    @Test fun f02_closeAppTileStopsTheAppUnderTheShade() {
        assumeTrue("cmd statusbar click-tile needs Android 11+", Build.VERSION.SDK_INT >= 30)
        val pkg = bulk(18)
        launch(pkg) // stays on screen
        IdleMemo.wake(ctx, pkg)
        E2E.waitUntil(5_000) { FrostAccessibilityService.recentForeground().firstOrNull() == pkg }
        log("f02 recent=${FrostAccessibilityService.recentForeground()}")
        val tile = "${ctx.packageName}/com.milad.frostpro.tiles.CloseAppTileService"
        log("add-tile: " + sh("cmd statusbar add-tile $tile 2>&1"))
        for (attempt in 0 until 3) { // System UI may not have built a just-added tile yet: repeat a click that did nothing
            sh("cmd statusbar expand-settings")
            SystemClock.sleep(2000L + attempt * 1000L)
            log("click-tile #$attempt: " + sh("cmd statusbar click-tile $tile 2>&1"))
            SystemClock.sleep(500)
            sh("cmd statusbar collapse")
            if (E2E.waitUntil(10_000, 250) { app.engine.busy || stoppedFlag(pkg) }) break
        }
        val ok = E2E.waitUntil(60_000, 500) { stoppedFlag(pkg) && !app.engine.busy }
        sh("cmd statusbar collapse")
        E2E.screenshot("f02_close_tile_after")
        assertTrue("Close app tile did not stop $pkg (recent=${FrostAccessibilityService.recentForeground()})", ok)
        assertTrue("Close app has a History row", app.data.history.entries.value.any { it.pkg == pkg })
        assertTrue("FrostPro must not close itself", !stoppedFlag(ctx.packageName))
    }

    @Test fun f03_selfHealSwitchesAccessibilityBackOn() {
        val me = FrostAccessibilityService.component(ctx).flattenToString()
        sh("pm grant ${ctx.packageName} ${A11ySelfHeal.PERMISSION}")
        assertTrue("WRITE_SECURE_SETTINGS not granted over adb", E2E.waitUntil(3_000) { A11ySelfHeal.canWrite(ctx) })
        s.a11yAutoHeal.value = true
        assertTrue("self-heal should be wanted (disclosure accepted, service ran once)", A11ySelfHeal.wanted(ctx))
        // Something (a ROM, a cleaner) switches FrostPro's service off, as HyperOS does
        val others = sh("settings get secure enabled_accessibility_services").split(':').map { it.trim() }
            .filter { it.isNotBlank() && it != "null" && !it.equals(me, true) }
        sh("settings put secure enabled_accessibility_services " + (others.joinToString(":").ifEmpty { "null" }))
        val wentDown = E2E.waitUntil(10_000, 200) { FrostAccessibilityService.instance == null }
        log("f03 service down=$wentDown")
        // FrostPro's settings observer repairs it within a few seconds, with nobody touching the phone
        val back = E2E.waitUntil(30_000, 500) { FrostAccessibilityService.instance != null }
        val list = sh("settings get secure enabled_accessibility_services")
        log("f03 back=$back last=${A11ySelfHeal.last.value} list=$list")
        if (!back) E2E.enableAccessibility() // keep the run usable
        assertTrue("service did not go down when switched off", wentDown)
        assertTrue("self-heal did not switch Accessibility back on (last=${A11ySelfHeal.last.value}, list=$list)", back)
        assertTrue("our entry is back in the list", list.split(':').any { it.trim().equals(me, true) })
        assertTrue("other services' entries kept: $others vs $list", others.all { o -> list.split(':').any { it.trim() == o } })
    }

    @Test fun f04_selfHealRepairNowFromOff() = kotlinx.coroutines.runBlocking<Unit> {
        // "Repair now" path, also when the observer is not the trigger: switch off, then call heal() directly.
        assumeTrue(A11ySelfHeal.canWrite(ctx))
        val me = FrostAccessibilityService.component(ctx).flattenToString()
        s.a11yAutoHeal.value = false // the observer stays quiet; only the forced repair acts
        sh("settings put secure enabled_accessibility_services null")
        E2E.waitUntil(10_000, 200) { FrostAccessibilityService.instance == null }
        SystemClock.sleep(4_000)
        val stayedOff = FrostAccessibilityService.instance == null
        val outcome = A11ySelfHeal.heal(ctx, "e2e", force = true)
        log("f04 stayedOff=$stayedOff outcome=$outcome")
        s.a11yAutoHeal.value = true
        if (FrostAccessibilityService.instance == null) E2E.enableAccessibility()
        assertTrue("with Repair automatically off, FrostPro must leave the service off", stayedOff)
        assertTrue("Repair now: $outcome", outcome == A11ySelfHeal.Outcome.ENABLED || outcome == A11ySelfHeal.Outcome.REPAIRED)
        assertTrue(sh("settings get secure enabled_accessibility_services").contains(me))
    }
}

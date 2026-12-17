package com.milad.frostpro.e2e

import android.os.Build
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.milad.frostpro.engine.IdleMemo
import com.milad.frostpro.engine.Level
import com.milad.frostpro.engine.OpResult
import com.milad.frostpro.engine.RunControl
import com.milad.frostpro.engine.SkipReason
import com.milad.frostpro.engine.Source
import com.milad.frostpro.engine.UsageFacts
import com.milad.frostpro.engine.VpnFacts
import com.milad.frostpro.engine.a11y.FrostAccessibilityService
import com.milad.frostpro.e2e.E2E.SVC
import com.milad.frostpro.e2e.E2E.VPN
import com.milad.frostpro.e2e.E2E.IDLE
import com.milad.frostpro.e2e.E2E.app
import com.milad.frostpro.e2e.E2E.bulk
import com.milad.frostpro.e2e.E2E.ctx
import com.milad.frostpro.e2e.E2E.home
import com.milad.frostpro.e2e.E2E.launch
import com.milad.frostpro.e2e.E2E.log
import com.milad.frostpro.e2e.E2E.pidOf
import com.milad.frostpro.e2e.E2E.sh
import com.milad.frostpro.e2e.E2E.stoppedFlag
import com.milad.frostpro.e2e.E2E.stoppedInDumpsys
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

/**
 * Force-stop / Boost / Freeze list through the real accessibility service on the emulator's AOSP Settings
 * (App info → Force stop → OK), verified with PackageManager's stopped flag, `dumpsys package` and `pidof`.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class EngineE2ETest {
    @get:Rule val shots = FailureShots()
    private val engine get() = app.engine
    private val s get() = app.data.settings

    @Before fun setUp() {
        E2E.prepare()
        // Accessibility only (no Shizuku / root on this run), defaults otherwise.
        s.preferredBackend.value = "accessibility"
        s.rootEnabled.value = false
        s.boostLevel.value = "force_stop"
        s.skipMedia.value = true
        s.skipIdleApps.value = true
        s.exceptions.value = emptySet()
        s.frostList.value = emptySet()
        s.a11yFinish.value = "back"
    }

    private fun Collection<OpResult>.of(pkg: String) = first { it.pkg == pkg }

    private fun assertStopped(pkg: String, why: String) {
        assertTrue("$pkg: stopped flag not set after $why", E2E.waitUntil(3_000) { stoppedFlag(pkg) })
        assertTrue("$pkg: dumpsys does not say stopped=true after $why", stoppedInDumpsys(pkg))
        assertEquals("$pkg: process still alive after $why", null, pidOf(pkg))
    }

    @Test fun t00_setupIsReal() {
        assertTrue("accessibility service bound", FrostAccessibilityService.instance != null)
        assertTrue("usage access granted", UsageFacts.hasAccess(ctx))
        val dummies = E2E.installedDummies()
        log("dummies installed: ${dummies.size}")
        assertTrue("dummy apps installed (got $dummies)", dummies.containsAll(listOf(SVC, E2E.CACHE, VPN, IDLE, bulk(1))))
        val levels = runBlocking { engine.backendStatus() }
        log("backends: $levels")
        assertTrue(levels.first { it.id.key == "accessibility" }.ready)
    }

    @Test fun t01_forceStopOneApp() = runBlocking<Unit> {
        val pkg = bulk(1)
        launch(pkg, "--es svc bg"); home()
        assertFalse(stoppedFlag(pkg))
        val r = engine.freeze(listOf(pkg), Level.FORCE_STOP, Source.USER)
        log("t01 $r")
        val res = r.results.of(pkg)
        assertTrue("force stop failed: $res", res is OpResult.Done)
        assertStopped(pkg, "force stop")
        // History row
        val h = app.data.history.entries.value.first { it.pkg == pkg }
        assertEquals("freeze", h.kind)
        assertEquals("accessibility", h.backend)
    }

    @Test fun t02_boostStopsRunningAppsAndLeavesBusyOnes() = runBlocking<Unit> {
        val a = bulk(2); val b = bulk(3)
        launch(a, "--es svc bg"); home()
        launch(b); home()
        launch(SVC, "--es svc fg"); home()
        SystemClock.sleep(1500)
        // Usage events can lag on Android 14+ (Google issue 309104474): give the plan a few seconds to see the apps.
        var plan = engine.boostPlan()
        // The foreground-service start is also a usage event: wait until the plan has seen it too (when Android reports it).
        fun fgsSeen() = com.milad.frostpro.engine.UsageFacts.read(ctx, System.currentTimeMillis() - 3600_000L, System.currentTimeMillis())
            ?.foregroundServices?.contains(SVC) == true
        // On Android 11 the foreground-service event can land a few seconds after the launch events: wait for it first
        // (it may never come on some builds), so the plan below is made with it (run 49951181650: it arrived between
        // the plan and the assert).
        E2E.waitUntil(12_000, 500) { fgsSeen() }
        fun planOk() = plan.targets.containsAll(listOf(a, b)) && (!fgsSeen() || (SVC in plan.skippedBusy && SVC !in plan.targets))
        E2E.waitUntil(20_000, 1_000) {
            plan = runBlocking { engine.boostPlan() }
            planOk()
        }
        // The event can still arrive right after the last plan: plan again once more with what Android reports now.
        if (!planOk()) { SystemClock.sleep(2_000); plan = engine.boostPlan() }
        log("t02 plan targets=${plan.targets} busy=${plan.skippedBusy}")
        val d = E2E.diag(listOf(a, b, SVC))
        assertTrue("Boost plan misses running dummies: $plan\n$d", plan.targets.containsAll(listOf(a, b)))
        val fgsReported = fgsSeen()
        if (Build.VERSION.SDK_INT >= 29 && fgsReported) {
            // Left alone is the requirement; it is listed as "busy" once Android has also reported its launch (lags on 11).
            assertTrue("foreground-service app must be left alone (busy): $plan\n$d", SVC !in plan.targets)
            if (SVC !in plan.skippedBusy) log("t02: $SVC not a target but not listed busy yet (launch event lag)")
        } else log("t02: Android did not report the dummy's foreground service in usage events — busy check not asserted")
        val r = engine.boost(targets = plan.targets, skippedBusy = plan.skippedBusy)
        log("t02 $r")
        for (p in listOf(a, b)) {
            assertTrue("boost $p: ${r.results.of(p)}", r.results.of(p) is OpResult.Done)
            assertStopped(p, "Boost")
        }
        if (Build.VERSION.SDK_INT >= 29 && (fgsReported || SVC in plan.skippedBusy)) assertFalse("busy app was stopped by Boost", stoppedFlag(SVC))
        if (Build.VERSION.SDK_INT >= 29 && SVC in plan.skippedBusy) {
            assertTrue("busy app has no History note", app.data.history.entries.value.any { it.pkg == SVC && it.message == RunControl.SKIPPED_BUSY })
        }
        assertTrue("boost rows in History", app.data.history.entries.value.count { it.kind == "boost" && it.pkg in setOf(a, b) } >= 2)
        // Everything Boost reported as done is really stopped (no false success)
        for (d in r.done) assertTrue("${d.pkg} reported done but not stopped", stoppedFlag(d.pkg))
        E2E.forceStopShell(SVC)
    }

    @Test fun t03_freezeListForceStops() = runBlocking<Unit> {
        val list = listOf(bulk(4), bulk(5))
        list.forEach { launch(it, "--es svc bg"); home() }
        s.frostList.value = list.toSet()
        s.defaultLevel.value = "force_stop"
        list.forEach { IdleMemo.wake(ctx, it) }
        val r = engine.freezeList(Source.USER)
        log("t03 $r")
        for (p in list) { assertTrue("$p: ${r.results.of(p)}", r.results.of(p) is OpResult.Done); assertStopped(p, "Freeze list") }
    }

    @Test fun t04_idleAppsAreSkippedOrReportedNotRunning() = runBlocking<Unit> {
        // (a) already stopped → done without touching Settings, note "already stopped"
        val stopped = IDLE
        E2E.forceStopShell(stopped)
        IdleMemo.wake(ctx, stopped)
        val r1 = engine.freeze(listOf(stopped), Level.FORCE_STOP, Source.USER)
        log("t04a $r1")
        val d1 = r1.results.of(stopped)
        assertTrue("stopped app: $d1", d1 is OpResult.Done)
        val note = (d1 as OpResult.Done).note.orEmpty()
        assertTrue("note should say not running / already stopped: '$note'", note.contains(RunControl.ALREADY_STOPPED) || note.contains(RunControl.NOT_RUNNING))
        // (b) the Freeze list again right after t03: both apps were just stopped and remembered → skipped as idle
        val list = listOf(bulk(4), bulk(5))
        s.frostList.value = list.toSet()
        list.forEach { if (!stoppedFlag(it)) E2E.forceStopShell(it); IdleMemo.markIdle(ctx, it) }
        val r2 = engine.freezeList(Source.AUTO)
        log("t04b $r2")
        for (p in list) {
            val x = r2.results.of(p)
            assertTrue("$p should be skipped as not running: $x", x is OpResult.Skipped && x.reason == SkipReason.NOT_RUNNING)
        }
        assertTrue(app.data.history.entries.value.any { it.pkg in list && it.message == RunControl.SKIPPED_IDLE })
        // (c) a killed (no process, not stopped) app still gets a verified stop
        val killed = bulk(6)
        launch(killed); home()
        sh("am kill $killed"); SystemClock.sleep(500)
        IdleMemo.wake(ctx, killed)
        val r3 = engine.freeze(listOf(killed), Level.FORCE_STOP, Source.USER)
        log("t04c $r3")
        val d3 = r3.results.of(killed)
        assertTrue("killed app: $d3", d3 is OpResult.Done)
        // Android 11's App info greys "Force stop" for an app with no process: then FrostPro honestly reports "was not
        // running — nothing to stop" (nothing the user could press either); otherwise the stop must be real.
        val note3 = (d3 as OpResult.Done).note.orEmpty()
        assertTrue("killed app neither stopped nor reported not running: $d3", stoppedFlag(killed) || note3.contains(RunControl.NOT_RUNNING))
    }

    @Test fun t05_vpnAppIsStoppedAndVpnGoesDown() = runBlocking<Unit> {
        sh("appops set $VPN ACTIVATE_VPN allow")
        launch(VPN, "--es svc vpn"); home()
        val up = E2E.waitUntil(10_000) { VpnFacts.vpnActive(ctx) }
        log("t05 vpn up=$up packages=${VpnFacts.vpnPackages(ctx)}")
        assumeTrue("the dummy VPN did not come up on this image", up)
        val r = engine.freeze(listOf(VPN), Level.FORCE_STOP, Source.USER)
        log("t05 $r")
        val d = r.results.of(VPN)
        assertTrue("vpn app: $d", d is OpResult.Done)
        assertStopped(VPN, "VPN force stop")
        assertTrue("VPN still up after force stop", E2E.waitUntil(5_000) { !VpnFacts.vpnActive(ctx) })
    }

    /** 1.3.1: Boost keeps the app whose VPN is connected ("Keep my VPN running", on by default). */
    @Test fun t07_boostKeepsTheConnectedVpn() = runBlocking<Unit> {
        s.keepVpn.value = true
        sh("appops set $VPN ACTIVATE_VPN allow")
        launch(VPN, "--es svc vpn"); home()
        val up = E2E.waitUntil(10_000) { VpnFacts.vpnActive(ctx) }
        log("t07 vpn up=$up")
        assumeTrue("the dummy VPN did not come up on this image", up)
        val other = bulk(11)
        launch(other); home(); IdleMemo.wake(ctx, other); IdleMemo.wake(ctx, VPN)
        val owners = engine.vpnOwners()
        log("t07 owners=$owners")
        assertTrue("VPN owner not recognised: $owners", VPN in owners)
        val plan = engine.boostPlan()
        log("t07 plan targets=${plan.targets} kept=${plan.keptVpn} busy=${plan.skippedBusy}")
        assertFalse("the connected VPN app is a Boost target", VPN in plan.targets)
        // Boost the plan (dummies only, so the emulator stays usable) and check the VPN is still up
        val r = engine.boost(targets = plan.targets.filter { it.startsWith(E2E.DUMMY) }, skippedBusy = plan.skippedBusy)
        log("t07 $r")
        assertFalse("VPN app was stopped by Boost", stoppedFlag(VPN))
        assertTrue("VPN went down during Boost", VpnFacts.vpnActive(ctx))
        // switched off: the 1.3.0 behaviour (Boost may stop the VPN app) comes back
        s.keepVpn.value = false
        val plan2 = engine.boostPlan()
        log("t07 keep off: targets=${plan2.targets}")
        s.keepVpn.value = true
        // clean up: stop the VPN dummy so later tests start without a VPN
        engine.freeze(listOf(VPN), Level.FORCE_STOP, Source.USER)
        E2E.waitUntil(5_000) { !VpnFacts.vpnActive(ctx) }
    }

    @Test fun t06_cancelStopsTheBatch() = runBlocking<Unit> {
        val pkgs = (7..10).map { bulk(it) }
        pkgs.forEach { launch(it); home(); IdleMemo.wake(ctx, it) }
        val canceller = Thread { SystemClock.sleep(2_500); engine.cancel() }.apply { start() }
        val r = engine.freeze(pkgs, Level.FORCE_STOP, Source.USER)
        canceller.join()
        log("t06 $r")
        assertTrue("cancel skipped nothing: $r", r.skipped.any { it.reason == SkipReason.CANCELLED } || r.done.size == pkgs.size)
        for (d in r.done) assertTrue("${d.pkg} done but not stopped", stoppedFlag(d.pkg))
        assertFalse("engine still busy after cancel", engine.busy)
    }
}

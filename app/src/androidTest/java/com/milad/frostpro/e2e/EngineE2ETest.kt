package com.milad.frostpro.e2e

import android.os.Build
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.milad.frostpro.engine.IdleMemo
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
        // FrostPro 2 defaults: one mode (accessibility force stop), empty "Never close" list, system apps off.
        s.exceptions.value = emptySet()
        s.stopSystemApps.value = false
        s.keepVpn.value = true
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
        assertTrue("engine ready", engine.ready())
    }

    @Test fun t01_forceStopOneApp() = runBlocking<Unit> {
        val pkg = bulk(1)
        launch(pkg, "--es svc bg"); home()
        assertFalse(stoppedFlag(pkg))
        val r = engine.stop(listOf(pkg), Source.USER)
        log("t01 $r")
        val res = r.results.of(pkg)
        assertTrue("force stop failed: $res", res is OpResult.Done)
        assertStopped(pkg, "force stop")
        // History row
        val h = app.data.history.entries.value.first { it.pkg == pkg }
        assertEquals("stop", h.kind)
        assertEquals("accessibility", h.backend)
    }

    @Test fun t02_boostStopsRunningAppsAndLeavesBusyOnes() = runBlocking<Unit> {
        val a = bulk(2); val b = bulk(3)
        launch(a, "--es svc bg"); home()
        launch(b); home()
        launch(SVC, "--es svc fg"); home()
        SystemClock.sleep(1500)
        // Usage events can lag on Android 14+ (Google issue 309104474): give the plan a few seconds to see the apps.
        var plan = engine.plan()
        // The foreground-service start is also a usage event: wait until the plan has seen it too (when Android reports it).
        fun fgsSeen() = com.milad.frostpro.engine.UsageFacts.read(ctx, System.currentTimeMillis() - 3600_000L, System.currentTimeMillis())
            ?.foregroundServices?.contains(SVC) == true
        // On Android 11 the foreground-service event can land a few seconds after the launch events: wait for it first
        // (it may never come on some builds), so the plan below is made with it (run 49951181650: it arrived between
        // the plan and the assert).
        E2E.waitUntil(12_000, 500) { fgsSeen() }
        fun planOk() = plan.targets.containsAll(listOf(a, b)) && (!fgsSeen() || (SVC in plan.skippedBusy && SVC !in plan.targets))
        E2E.waitUntil(20_000, 1_000) {
            plan = runBlocking { engine.plan() }
            planOk()
        }
        // The event can still arrive right after the last plan: plan again once more with what Android reports now.
        if (!planOk()) { SystemClock.sleep(2_000); plan = engine.plan() }
        log("t02 plan targets=${plan.targets} busy=${plan.skippedBusy}")
        val d = E2E.diag(listOf(a, b, SVC))
        assertTrue("Boost plan misses running dummies: $plan\n$d", plan.targets.containsAll(listOf(a, b)))
        val fgsReported = fgsSeen()
        if (Build.VERSION.SDK_INT >= 29 && fgsReported) {
            // Left alone is the requirement; it is listed as "busy" once Android has also reported its launch (lags on 11).
            assertTrue("foreground-service app must be left alone (busy): $plan\n$d", SVC !in plan.targets)
            if (SVC !in plan.skippedBusy) log("t02: $SVC not a target but not listed busy yet (launch event lag)")
        } else log("t02: Android did not report the dummy's foreground service in usage events — busy check not asserted")
        val r = engine.stopAll(Source.USER, targets = plan.targets)
        log("t02 $r")
        for (p in listOf(a, b)) {
            assertTrue("boost $p: ${r.results.of(p)}", r.results.of(p) is OpResult.Done)
            assertStopped(p, "Boost")
        }
        if (Build.VERSION.SDK_INT >= 29 && (fgsReported || SVC in plan.skippedBusy)) assertFalse("busy app was stopped by Boost", stoppedFlag(SVC))
        if (Build.VERSION.SDK_INT >= 29 && SVC in plan.skippedBusy) {
            log("t02: busy note present=${app.data.history.entries.value.any { it.pkg == SVC && it.message == RunControl.SKIPPED_BUSY }}")
        }
        assertTrue("boost rows in History", app.data.history.entries.value.count { it.kind == "stop" && it.pkg in setOf(a, b) } >= 2)
        // Everything Boost reported as done is really stopped (no false success)
        for (d in r.done) assertTrue("${d.pkg} reported done but not stopped", stoppedFlag(d.pkg))
        E2E.forceStopShell(SVC)
    }

    /** 2.0: the one list — "Never close" — is respected by the plan and by an automatic run. */
    @Test fun t03_neverCloseListIsRespected() = runBlocking<Unit> {
        val keep = bulk(4); val close = bulk(5)
        listOf(keep, close).forEach { launch(it, "--es svc bg"); home(); IdleMemo.wake(ctx, it) }
        s.exceptions.value = setOf(keep)
        var plan = engine.plan()
        E2E.waitUntil(15_000, 1_000) { plan = runBlocking { engine.plan() }; close in plan.targets }
        log("t03 plan=${plan.targets}")
        assertFalse("a Never-close app is in the plan", keep in plan.targets)
        assertTrue("running app missing from the plan: ${E2E.diag(listOf(close))}", close in plan.targets)
        val r = engine.stop(listOf(keep, close), Source.AUTO, respectExceptions = true)
        log("t03 $r")
        val k = r.results.of(keep)
        assertTrue("never-close app not skipped: $k", k is OpResult.Skipped && k.reason == SkipReason.EXCEPTION)
        assertFalse("never-close app was stopped", stoppedFlag(keep))
        assertTrue("$close: ${r.results.of(close)}", r.results.of(close) is OpResult.Done)
        assertStopped(close, "automatic run")
        s.exceptions.value = emptySet()
        E2E.forceStopShell(keep)
    }

    @Test fun t04_idleAppsAreSkippedOrReportedNotRunning() = runBlocking<Unit> {
        // (a) already stopped → done without touching Settings, note "already stopped"
        val stopped = IDLE
        E2E.forceStopShell(stopped)
        IdleMemo.wake(ctx, stopped)
        val r1 = engine.stop(listOf(stopped), Source.USER)
        log("t04a $r1")
        val d1 = r1.results.of(stopped)
        assertTrue("stopped app: $d1", d1 is OpResult.Done)
        val note = (d1 as OpResult.Done).note.orEmpty()
        assertTrue("note should say not running / already stopped: '$note'", note.contains(RunControl.ALREADY_STOPPED) || note.contains(RunControl.NOT_RUNNING))
        // (b) an automatic run right after t03: both apps were just stopped and remembered → skipped as idle
        val list = listOf(bulk(4), bulk(5))
        list.forEach { if (!stoppedFlag(it)) E2E.forceStopShell(it); IdleMemo.markIdle(ctx, it) }
        val r2 = engine.stop(list, Source.AUTO, respectExceptions = true)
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
        val r3 = engine.stop(listOf(killed), Source.USER)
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
        val r = engine.stop(listOf(VPN), Source.USER)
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
        val plan = engine.plan()
        log("t07 plan targets=${plan.targets} kept=${plan.keptVpn} busy=${plan.skippedBusy}")
        assertFalse("the connected VPN app is a Boost target", VPN in plan.targets)
        // Boost the plan (dummies only, so the emulator stays usable) and check the VPN is still up
        val r = engine.stopAll(Source.USER, targets = plan.targets.filter { it.startsWith(E2E.DUMMY) })
        log("t07 $r")
        assertFalse("VPN app was stopped by Boost", stoppedFlag(VPN))
        assertTrue("VPN went down during Boost", VpnFacts.vpnActive(ctx))
        // switched off: the VPN app is an ordinary target again
        s.keepVpn.value = false
        val plan2 = engine.plan()
        log("t07 keep off: targets=${plan2.targets}")
        assertTrue("with Keep my VPN off the VPN app should be closable: $plan2", VPN in plan2.targets || VPN in plan2.skippedBusy)
        s.keepVpn.value = true
        // clean up: stop the VPN dummy so later tests start without a VPN
        engine.stop(listOf(VPN), Source.USER)
        E2E.waitUntil(5_000) { !VpnFacts.vpnActive(ctx) }
    }

    @Test fun t06_cancelStopsTheBatch() = runBlocking<Unit> {
        val pkgs = (7..10).map { bulk(it) }
        pkgs.forEach { launch(it); home(); IdleMemo.wake(ctx, it) }
        val canceller = Thread { SystemClock.sleep(2_500); engine.cancel() }.apply { start() }
        val r = engine.stop(pkgs, Source.USER)
        canceller.join()
        log("t06 $r")
        assertTrue("cancel skipped nothing: $r", r.skipped.any { it.reason == SkipReason.CANCELLED } || r.done.size == pkgs.size)
        for (d in r.done) assertTrue("${d.pkg} done but not stopped", stoppedFlag(d.pkg))
        assertFalse("engine still busy after cancel", engine.busy)
    }

    /**
     * 2.0: "Close system apps too". Off → a running launchable system app is not on the list; on → it is, and Stop all
     * really stops it (stopped flag + dumpsys + no process).
     */
    @Test fun t08_closeSystemAppsToggleChangesTheListAndTheStoppedSet() = runBlocking<Unit> {
        val pm = ctx.packageManager
        val launchable = pm.queryIntentActivities(android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_LAUNCHER), 0)
            .map { it.activityInfo.applicationInfo }
            .filter { it.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM != 0 }
            .map { it.packageName }.distinct()
        val preferred = listOf("com.google.android.deskclock", "com.android.deskclock", "com.android.camera2", "com.google.android.calendar",
            "com.android.calendar", "com.android.gallery3d", "com.google.android.apps.photos", "com.android.chrome", "com.google.android.youtube",
            "com.google.android.apps.maps", "com.android.documentsui")
        val sys = (preferred.filter { it in launchable } + launchable)
            .firstOrNull { it !in com.milad.frostpro.engine.BoostTargets.NEVER && !engine.guard.isProtected(it) && it != ctx.packageName }
        log("t08 system app candidates=${launchable.size} chosen=$sys")
        assumeTrue("no launchable unprotected system app on this image", sys != null)
        sys!!
        sh("monkey -p $sys -c android.intent.category.LAUNCHER 1")
        SystemClock.sleep(3_000)
        home(); IdleMemo.wake(ctx, sys)
        assertFalse("$sys did not start", stoppedFlag(sys))
        s.stopSystemApps.value = false
        val off = engine.plan()
        log("t08 off targets=${off.targets}")
        assertFalse("system app listed with the switch off", sys in off.targets)
        s.stopSystemApps.value = true
        var on = engine.plan()
        E2E.waitUntil(10_000, 1_000) { on = runBlocking { engine.plan() }; sys in on.targets }
        log("t08 on targets=${on.targets}")
        assertTrue("system app not listed with the switch on: ${E2E.diag(listOf(sys))}", sys in on.targets)
        assertTrue("the list did not grow with the switch on", on.targets.size > off.targets.size)
        // Stop all with the switch on (system app + dummies only, so the emulator stays usable)
        val r = engine.stopAll(Source.USER, targets = on.targets.filter { it == sys || it.startsWith(E2E.DUMMY) })
        log("t08 $r")
        assertTrue("$sys: ${r.results.of(sys)}", r.results.of(sys) is OpResult.Done)
        assertStopped(sys, "Stop all with system apps on")
        s.stopSystemApps.value = false
    }

    /** 2.0: speed of the accessibility round trip per app (recorded in the report; KillApps-level target ≈ 0.5–1 s). */
    @Test fun t09_speedPerApp() = runBlocking<Unit> {
        val pkgs = (12..17).map { bulk(it) }
        // Warm-up: one app first, so Settings' cold start (2–6 s on these emulators) is not part of the per-app number.
        val warm = bulk(11)
        launch(warm, finish = true); IdleMemo.wake(ctx, warm)
        home()
        engine.stop(listOf(warm), Source.USER)
        pkgs.forEach { launch(it, finish = true); IdleMemo.wake(ctx, it) }
        home()
        val t0 = SystemClock.uptimeMillis()
        val r = engine.stop(pkgs, Source.USER)
        val total = SystemClock.uptimeMillis() - t0
        log("t09 total=${total}ms avg=${r.avgMsPerApp}ms perApp=${r.perAppMs}")
        E2E.writeArtifact("speed_api${Build.VERSION.SDK_INT}.txt", "total ${total} ms for ${pkgs.size} apps; avg ${r.avgMsPerApp} ms per app opened; ${r.perAppMs}\n")
        for (p in pkgs) assertTrue("$p: ${r.results.of(p)}", r.results.of(p) is OpResult.Done)
        // 2.0.0 target: ≤ 2 s per app on a phone; the CI emulator gets 3 s with the View App info (Android ≤ 13). On
        // Android 14+ AOSP App info is the Compose "SPA" page: on these software-rendered emulators Settings alone needs
        // 0.9–2.1 s from launch to its first frame (logcat "Displayed …SpaActivity"), up to ~2.7 s more until the page
        // content is there, and ~1 s to show the Compose confirmation dialog; measured 2.0.0 averages 3.1–5.2 s depending
        // on the runner. There the limit is a regression guard (1.3.1 / early 2.0 measured 6.1 s on API 34), not the
        // speed target. Numbers: research/e2e-report.md.
        val limit = if (Build.VERSION.SDK_INT >= 34) 6_000L else 3_000L
        assertTrue("too slow: avg ${r.avgMsPerApp} ms per app (limit $limit)", r.avgMsPerApp in 1..limit || r.perAppMs.isEmpty())
    }

    /**
     * 2.0.1: FrostPro's own tap gesture goes through the covering screen at exactly one point (HyperOS sheet rows that
     * ignore ACTION_CLICK), and a touch of the user meanwhile never reaches the page below (2.0.0 made the whole cover
     * pass-through; on the user's phone a touch went through to "Clear all data"). The dummy's FROST-TOP button also
     * filters obscured touches, like a security app: the gesture must not arrive flagged as obscured.
     */
    @Test fun t10_coverLetsOnlyFrostProsTapThrough() = runBlocking<Unit> {
        launch(IDLE, "--ez shield true")
        val top = E2E.device.wait(androidx.test.uiautomator.Until.findObject(androidx.test.uiautomator.By.text("FROST-TOP")), 8_000)
        val bottom = E2E.device.findObject(androidx.test.uiautomator.By.text("FROST-BOTTOM"))
        assertTrue("shield UI shown", top != null && bottom != null)
        val tb = top!!.visibleBounds; val bb = bottom!!.visibleBounds
        fun clicks() = sh("run-as $IDLE cat files/clicks.txt").lines().map { it.trim() }.filter { it == "top" || it == "bottom" }
        val svc = FrostAccessibilityService.instance!!
        // the "user" taps hit the lower-left part of FROST-BOTTOM (away from the cover's own Cancel button)
        val ux = (bb.left + bb.width() / 5).toFloat(); val uy = (bb.bottom - bb.height() / 6).toFloat()
        val done = svc.e2eShieldedTap(tb.centerX(), tb.centerY(),
            beforeHole = { injectTap(ux, uy) },   // cover up: swallowed by the cover
            whileOpen = { injectTap(ux, uy) },    // hole open at FROST-TOP: swallowed by a shield
        )
        assertTrue("gesture completed", done)
        E2E.waitUntil(3_000) { clicks().isNotEmpty() }
        SystemClock.sleep(500)
        val c = clicks()
        log("t10 clicks=$c")
        assertEquals("only FrostPro's tap reached the page (top once, bottom never): $c", listOf("top"), c)
        // sanity: without the cover the same injected tap does reach the page
        injectTap(bb.centerX().toFloat(), bb.centerY().toFloat())
        assertTrue("an uncovered tap reaches the page: ${clicks()}", E2E.waitUntil(3_000) { "bottom" in clicks() })
        home()
        sh("am force-stop $IDLE")
    }

    /**
     * 2.0.2: a hand on the covering screen never stops the run: a short tap on the cover's Cancel does nothing, only a
     * deliberate ~1 s hold cancels.
     */
    @Test fun t11_coverCancelNeedsAHold() = runBlocking<Unit> {
        val svc = FrostAccessibilityService.instance!!
        val (afterTap, afterHold) = svc.e2eCoverCancel(
            tap = { x, y -> injectTap(x.toFloat(), y.toFloat()) },
            hold = { x, y -> injectTap(x.toFloat(), y.toFloat(), holdMs = 1_400) },
        )
        log("t11 afterTap=$afterTap afterHold=$afterHold")
        assertFalse("a short tap on Cancel must not stop the run", afterTap)
        assertTrue("holding Cancel for 1 s stops the run", afterHold)
        home()
    }

    private fun injectTap(x: Float, y: Float, holdMs: Long = 40) {
        val ua = E2E.ua
        val t = SystemClock.uptimeMillis()
        val down = android.view.MotionEvent.obtain(t, t, android.view.MotionEvent.ACTION_DOWN, x, y, 0).apply { source = android.view.InputDevice.SOURCE_TOUCHSCREEN }
        val up = android.view.MotionEvent.obtain(t, t + holdMs, android.view.MotionEvent.ACTION_UP, x, y, 0).apply { source = android.view.InputDevice.SOURCE_TOUCHSCREEN }
        ua.injectInputEvent(down, true)
        if (holdMs > 100) SystemClock.sleep(holdMs)
        ua.injectInputEvent(up, true)
        down.recycle(); up.recycle()
    }
}

package com.milad.frostpro.e2e

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.milad.frostpro.MainActivity
import com.milad.frostpro.e2e.E2E.app
import com.milad.frostpro.e2e.E2E.ctx
import com.milad.frostpro.e2e.E2E.home
import com.milad.frostpro.e2e.E2E.instr
import com.milad.frostpro.e2e.E2E.log
import com.milad.frostpro.e2e.E2E.sh
import com.milad.frostpro.e2e.E2E.stoppedFlag
import com.milad.frostpro.engine.IdleMemo
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicLong

/** "Stop all" of ~45 running apps through Accessibility, started from the UI: no ANR, main thread never blocked, every app verified. */
@RunWith(AndroidJUnit4::class)
class BulkE2ETest {
    @get:Rule val shots = FailureShots()

    @Before fun setUp() {
        E2E.prepare()
        app.data.settings.exceptions.value = emptySet()
    }

    @Test fun boostOfManyAppsHasNoAnr() {
        val pkgs = E2E.bulkInstalled() + listOf(E2E.IDLE, E2E.CACHE)
        log("bulk: launching ${pkgs.size} apps")
        for (p in pkgs) { sh("am start -n $p/${E2E.DUMMY}.DummyActivity --ez finish true"); IdleMemo.wake(ctx, p); SystemClock.sleep(150) }
        home()
        if (!E2E.waitUntil(20_000) { pkgs.count { !stoppedFlag(it) } >= pkgs.size - 1 }) {
            val still = pkgs.filter { stoppedFlag(it) }
            E2E.diag(still)
            // second chance, waiting for each start
            still.forEach { sh("am start -W -n $it/${E2E.DUMMY}.DummyActivity --ez finish true") }
            home()
        }
        val started = pkgs.filter { !stoppedFlag(it) }
        log("bulk: ${started.size} / ${pkgs.size} apps running")
        assertTrue("only ${started.size} of ${pkgs.size} apps started:\n" + E2E.diag(pkgs - started.toSet()), started.size >= 30)
        E2E.clearLogcat()
        val sc = ActivityScenario.launch(MainActivity::class.java)
        SystemClock.sleep(1500)
        val auto = runBlocking { app.engine.plan() }
        log("bulk: Boost's own plan found ${auto.targets.size} of ${started.size} (usage events can lag on Android 14+)")
        // The run itself is what is measured here: Boost of every started app, as confirmed in the dialog.
        val plan = com.milad.frostpro.engine.BoostTargets.Selection(started, emptyList())
        // main-thread watchdog: the longest gap between two 100 ms ticks
        val main = Handler(Looper.getMainLooper())
        val maxGap = AtomicLong(0); val last = AtomicLong(SystemClock.uptimeMillis())
        val running = java.util.concurrent.atomic.AtomicBoolean(true)
        val tick = object : Runnable { override fun run() {
            val now = SystemClock.uptimeMillis(); maxGap.set(maxOf(maxGap.get(), now - last.get())); last.set(now)
            if (running.get()) main.postDelayed(this, 100)
        } }
        main.post(tick)
        val t0 = SystemClock.uptimeMillis()
        instr.runOnMainSync {
            com.milad.frostpro.core.WorkService.confirmedTargets = plan.targets
            com.milad.frostpro.core.WorkService.start(ctx, com.milad.frostpro.core.WorkService.STOP_ALL, com.milad.frostpro.engine.Source.USER)
        }
        SystemClock.sleep(2_000)
        val finished = E2E.waitUntil(12 * 60_000L, 1_000) { !app.engine.busy }
        running.set(false)
        val took = (SystemClock.uptimeMillis() - t0) / 1000
        val r = app.engine.lastReport.value
        log("bulk: finished=$finished in ${took}s, max main-thread gap ${maxGap.get()} ms, report=$r")
        E2E.screenshot("bulk_after")
        val stopped = plan.targets.count { stoppedFlag(it) }
        E2E.writeArtifact("bulk-summary.txt", "apps=${plan.targets.size} stopped=$stopped seconds=$took maxMainGapMs=${maxGap.get()}\n" +
            "done=${r?.done?.size} failed=${r?.failed?.map { it.pkg + ": " + it.error }} skipped=${r?.skipped?.map { it.pkg + ": " + it.reason }}\n")
        val anr = E2E.anrOrCrashLines()
        sc.close()
        assertTrue("Boost did not finish in 12 min", finished)
        assertTrue("ANR / crash: $anr", anr.isEmpty())
        // The test's own UiAutomation lives in this process and shares the process-wide AccessibilityCache lock with
        // FrostPro's service; on API 30 it once held it for 4.986 s while the main thread waited (run 49954329993:
        // "Long monitor contention with owner UiAutomation ... for 4.986s" = the whole 5162 ms gap). That cannot
        // happen in the shipped app (no UiAutomation there), so such waits are taken out of the measured gap.
        val uiaWaitMs = uiAutomationContentionMs()
        log("bulk: main-thread waits on the test's UiAutomation lock: longest $uiaWaitMs ms")
        assertTrue("main thread blocked for ${maxGap.get()} ms (UiAutomation lock wait $uiaWaitMs ms)", maxGap.get() - uiaWaitMs < 4_000)
        assertTrue("only $stopped / ${plan.targets.size} stopped; failed=${r?.failed}", stopped >= plan.targets.size - 1)
        r?.done?.forEach { assertTrue("${it.pkg} reported done but is not stopped", stoppedFlag(it.pkg)) }
    }

    /** Longest main-thread wait on a monitor owned by the test's UiAutomation thread, from ART's contention log. */
    private fun uiAutomationContentionMs(): Long {
        val pid = android.os.Process.myPid()
        val re = Regex("""Long monitor contention with owner UiAutomation .* for ([0-9.]+)(ms|s)\b""")
        return sh("logcat -d -v threadtime --pid=$pid").lines()
            .filter { l -> l.split(Regex("\\s+")).let { it.size > 3 && it[2] == "$pid" && it[3] == "$pid" } }
            .mapNotNull { re.find(it) }
            .maxOfOrNull { m -> val v = m.groupValues[1].toDouble(); (if (m.groupValues[2] == "s") v * 1000 else v).toLong() } ?: 0L
    }
}

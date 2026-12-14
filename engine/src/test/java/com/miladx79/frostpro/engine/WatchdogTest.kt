package com.miladx79.frostpro.engine

import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchdogTest {

    @Test fun hangingAppIsSkippedAfterTwoTimeBoxes() = runTest {
        var calls = 0
        val r = Watchdog.retrying(tries = 2, timeoutMs = 5_000) { calls++; awaitCancellation() }
        assertEquals(RunControl.TIMEOUT, r)
        assertEquals(2, calls)
        assertEquals(10_000, currentTime) // never longer than tries × timeout
    }

    @Test fun retrySucceedsSecondTime() = runTest {
        var calls = 0
        val r = Watchdog.retrying(tries = 2, timeoutMs = 5_000) { i -> calls++; if (i == 0) "force-stop button not found" else null }
        assertNull(r)
        assertEquals(2, calls)
    }

    @Test fun fastSuccessDoesNotRetry() = runTest {
        var calls = 0
        val r = Watchdog.retrying(tries = 2, timeoutMs = 5_000) { calls++; delay(1_200); null }
        assertNull(r)
        assertEquals(1, calls)
        assertEquals(1_200, currentTime)
    }

    @Test fun lastErrorIsReported() = runTest {
        val r = Watchdog.retrying(tries = 2, timeoutMs = 5_000) { i -> if (i == 0) RunControl.LAUNCH_BLOCKED else "click refused" }
        assertEquals("click refused", r)
    }

    @Test fun noRetryStopsEarly() = runTest {
        var calls = 0
        val r = Watchdog.retrying(tries = 3, timeoutMs = 5_000, noRetry = { it == "fatal" }) { calls++; "fatal" }
        assertEquals("fatal", r)
        assertEquals(1, calls)
    }

    @Test fun cancelledBeforeStart() = runTest {
        var calls = 0
        val r = Watchdog.retrying(tries = 2, timeoutMs = 5_000, isCancelled = { true }) { calls++; null }
        assertEquals(RunControl.CANCELLED, r)
        assertEquals(0, calls)
    }

    @Test fun cancelBetweenAttempts() = runTest {
        var cancelled = false
        var calls = 0
        val r = Watchdog.retrying(tries = 2, timeoutMs = 5_000, isCancelled = { cancelled }) { calls++; cancelled = true; "timed out" }
        assertEquals(RunControl.CANCELLED, r)
        assertEquals(1, calls)
    }

    @Test fun batchBudgetScales() {
        assertTrue(Watchdog.batchBudgetMs(10) > Watchdog.batchBudgetMs(1))
        assertEquals(30_000 + 12_000L * 20, Watchdog.batchBudgetMs(20))
    }
}

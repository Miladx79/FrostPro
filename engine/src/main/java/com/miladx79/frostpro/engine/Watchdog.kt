package com.miladx79.frostpro.engine

import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout

/**
 * Per-item time box used by the accessibility backend: try [attempt] up to [tries] times, each bounded by [timeoutMs];
 * a null result is success, a non-null one is an error to retry; a timeout counts as an error. Never throws on timeout.
 * Pure (unit-tested with virtual time).
 */
object Watchdog {
    suspend fun retrying(
        tries: Int,
        timeoutMs: Long,
        isCancelled: () -> Boolean = { false },
        noRetry: (String) -> Boolean = { false },
        attempt: suspend (Int) -> String?,
    ): String? {
        var last: String? = RunControl.TIMEOUT
        for (i in 0 until tries.coerceAtLeast(1)) {
            if (isCancelled()) return RunControl.CANCELLED
            last = try {
                withTimeout(timeoutMs) { attempt(i) }
            } catch (_: TimeoutCancellationException) {
                RunControl.TIMEOUT
            }
            if (last == null) return null
            if (noRetry(last)) return last
        }
        return last
    }

    /** A sane overall budget for a batch of [n] accessibility force-stops. */
    fun batchBudgetMs(n: Int, perAppMs: Long = 12_000): Long = 30_000 + n.coerceAtLeast(1) * perAppMs
}

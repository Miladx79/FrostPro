package com.milad.frostpro.engine.cache

/** Did a clear really free the cache? Decided from the size before and after (pure; unit-tested). */
object CacheVerify {
    /** A cache this small counts as empty (apps keep a few KB of bookkeeping files). */
    const val EMPTY_BYTES = 64_000L
    /** 2.0.3: caches below this are not worth opening App info for (each pass costs ~1.5–2 s). */
    const val TINY_BYTES = 256_000L
    /** 2.0.3: how long the batch check after a run keeps re-reading sizes that have not dropped yet. */
    const val BATCH_MS = 10_000L

    sealed interface Verdict {
        data class Ok(val freed: Long, val note: String? = null) : Verdict
        /** Not dropped (yet): poll again until the deadline, then fail. */
        data object NotYet : Verdict
    }

    /**
     * @param before cache bytes before the clear (null = unknown)
     * @param after cache bytes now (null = unknown)
     * @param final true at the deadline: a size that did not drop becomes a failure instead of NotYet
     * @return Ok, NotYet, or null = failed (size did not change)
     */
    fun verdict(before: Long?, after: Long?, final: Boolean): Verdict? {
        if (before == null || after == null || before < 0 || after < 0) return Verdict.Ok(-1, CacheText.UNVERIFIED)
        if (before <= EMPTY_BYTES) return Verdict.Ok(0, CacheText.NOTHING.takeIf { before == 0L })
        val freed = (before - after).coerceAtLeast(0)
        val mostlyGone = after <= EMPTY_BYTES || after <= before / 2 || freed >= 1_000_000
        return when {
            mostlyGone -> Verdict.Ok(freed)
            !final -> Verdict.NotYet
            freed > 0 -> Verdict.Ok(freed, CacheText.REBUILT)
            else -> null
        }
    }

    /**
     * 2.0.3: the final word for one app after the batch re-check. [minAfter] = the smallest size read since the press
     * (StorageStats can lag, so the minimum over several reads counts, not the first one — SD Maid SE does the same),
     * [confirmed] = the cache action was really pressed and confirmed on screen.
     * @return null = cleaned (see [verdict] for the freed bytes) or the failure reason.
     */
    fun settle(before: Long?, minAfter: Long?, confirmed: Boolean): Pair<Verdict.Ok?, String?> {
        val v = verdict(before, minAfter, final = true)
        if (v is Verdict.Ok) return v to null
        return null to if (confirmed) CacheText.NOT_FREED else CacheText.NOT_VERIFIED
    }
}

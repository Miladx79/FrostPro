package com.milad.frostpro.engine.cache

import com.milad.frostpro.engine.BackendId

/** One installed app and the size of its cache (StorageStatsManager, internal + external cache). */
data class CacheItem(
    val pkg: String,
    val label: String,
    /** Bytes of cache (internal + external). -1 = unknown (no Usage access). */
    val cacheBytes: Long,
    val system: Boolean,
    /** App size + data, for context only (bytes, -1 = unknown). */
    val dataBytes: Long = -1,
)

/** A full scan: every app with its cache size. */
data class CacheScan(
    val items: List<CacheItem>,
    val at: Long,
    /** false = Android refused StorageStatsManager (Usage access not granted); sizes are unknown. */
    val sizesKnown: Boolean,
) {
    val totalBytes: Long get() = items.sumOf { it.cacheBytes.coerceAtLeast(0) }
}

/** How caches can be cleared on this phone right now, best first. */
enum class CacheBackend(val key: String) {
    /** No root: opens App info → Storage → Clear cache through the accessibility service. */
    ACCESSIBILITY("accessibility"),
    /** Nothing: the user clears each app from App info himself. */
    NONE("none");

    val backendId: BackendId? get() = when (this) {
        ACCESSIBILITY -> BackendId.ACCESSIBILITY
        NONE -> null
    }
}

/** The outcome for one app. */
sealed interface CacheResult {
    val pkg: String
    /** [freedBytes] measured by re-reading the size (-1 = could not measure). */
    data class Cleaned(override val pkg: String, val freedBytes: Long, val note: String? = null) : CacheResult
    data class Skipped(override val pkg: String, val reason: String) : CacheResult
    data class Failed(override val pkg: String, val error: String) : CacheResult
}

data class CacheReport(
    val results: List<CacheResult>,
    val backend: CacheBackend,
    val durationMs: Long = 0,
    /** FrostPro's own cache, cleared on every run. */
    val selfFreedBytes: Long = 0,
    /**
     * First Accessibility clean (test run): only the first app was cleaned; these apps wait for the user's OK after
     * he checked the result. Empty = no test run.
     */
    val trialRemaining: List<String> = emptyList(),
    /** This run was the one-app test run. */
    val trial: Boolean = false,
) {
    val cleaned get() = results.filterIsInstance<CacheResult.Cleaned>()
    val failed get() = results.filterIsInstance<CacheResult.Failed>()
    val skipped get() = results.filterIsInstance<CacheResult.Skipped>()
    val freedBytes: Long get() = cleaned.sumOf { it.freedBytes.coerceAtLeast(0) } + selfFreedBytes.coerceAtLeast(0)
    val cancelled: Boolean get() = skipped.any { it.reason == CacheText.CANCELLED }
}

/** Stable English reasons stored in History (translated by the UI by prefix, like RunControl's). */
object CacheText {
    /** History "message" of a successful row: "freed <bytes>" (+ " · note"). */
    const val FREED = "freed"
    fun freed(bytes: Long) = "$FREED ${bytes.coerceAtLeast(0)}"
    /** Bytes from a History message written by [freed], or null. */
    fun freedOf(message: String): Long? =
        message.substringBefore(" · ").takeIf { it.startsWith("$FREED ") }?.removePrefix("$FREED ")?.trim()?.toLongOrNull()

    const val NOTHING = "no cache to clear"
    const val UNVERIFIED = "cleared, size not re-read (no Usage access)"
    const val REBUILT = "cleared, but the app rebuilt part of its cache right away"
    const val NOT_VERIFIED = "cache size did not change"
    const val SAFETY_ABORT = "stopped for safety: the screen offered to delete app data, not the cache"
    const val OPTION_NOT_FOUND = "clear-cache option not found"
    const val STORAGE_NOT_FOUND = "storage page not found"
    const val DIALOG_UNKNOWN = "unrecognised confirmation dialog — not pressed"
    const val NEEDS_BACKEND = "needs FrostPro's accessibility service to clear other apps' caches"
    const val SCREEN_OFF = "needs the screen on and unlocked (Accessibility)"
    const val CANCELLED = "cancelled"
    const val PRIVILEGED_FAILED = "Android refused to clear the cache"
    const val NOT_INSTALLED = "not installed"
    const val SAFETY_STOP = "not started: the run stopped after two safety stops"
    /** First Accessibility clean: only one app is cleaned, the rest waits for the user's OK. */
    const val TRIAL_WAIT = "waiting: first run tests one app"
    const val TRIAL_NOTE = "test run: one app"
    /** 1.3.0: the app's Clear-data / Clear-cache control is greyed out (HyperOS system apps): skipped at once. */
    const val GREYED = "clear control is greyed out — skipped"
    /** 1.3.0: a call is going on; Accessibility never works over the call screen. */
    const val IN_CALL = "waiting: a call is in progress"
    /**
     * 1.3.1: the app declares its own "Manage space" screen (android:manageSpaceActivity): App info offers that
     * instead of a cache option, or its Clear data opened the app itself. Skipped, nothing pressed.
     */
    const val MANAGE_SPACE = "app manages its own storage (Manage space) — skipped"
    /**
     * 2.0.3: Clear cache was pressed and confirmed (HyperOS "Clear cache?" → OK, or AOSP's button), and FrostPro kept
     * re-reading the size for ~10 s after the whole batch, but Android still reports the same cache. Either Android's
     * size is stale (it can lag > 10 s, SD Maid SE #2865) — the Cache tab checks again later — or the app keeps that
     * space where the system's Clear cache does not reach (seen with DualSpace and its clones).
     */
    const val NOT_FREED = "Clear cache was confirmed, but Android still reports the same cache size"
    /** 2.0.3: a later re-check (after the run) saw the size drop: Android had only been slow to update it. */
    const val LATE = "cleared (Android updated the size later)"
    /** 2.0.3: below [CacheVerify.TINY_BYTES]: not worth a pass through App info (saves ~2 s per app). */
    const val TINY = "cache under 256 KB — skipped to save time"
}

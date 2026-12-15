package com.milad.frostpro.engine.cache

import java.text.NumberFormat
import java.util.Locale

/**
 * Which apps a cache clean touches, and how the list is shown (pure; unit-tested).
 *
 * Rules:
 *  - FrostPro itself is never in the list (its own cache is cleared directly, without any backend);
 *  - excluded apps are never cleaned automatically (tile / schedule / "Clean all"); the user can still tick one by hand
 *    on the screen, which is an explicit choice;
 *  - system apps only when the user includes them;
 *  - only apps with at least [Policy.minBytes] of cache (each Accessibility clean costs a few seconds);
 *  - with unknown sizes (no Usage access) nothing is pre-selected: the user picks.
 */
object CacheSelection {

    data class Policy(
        val self: String,
        val exclusions: Set<String> = emptySet(),
        val includeSystem: Boolean = false,
        val minBytes: Long = 1_000_000,
        /**
         * The user's Cache list. Not empty → the automatic clean takes exactly these apps (that have any cache or an
         * unknown size), whatever the other rules say; exclusions, the system switch and the minimum do not apply.
         */
        val list: Set<String> = emptySet(),
    )

    /** The apps an automatic clean (tile, schedule, Home, Clean) would clean, biggest first. */
    fun autoTargets(items: List<CacheItem>, p: Policy): List<String> =
        if (p.list.isNotEmpty()) listTargets(items, p) else ruleTargets(items, p)

    /** Cache list: the listed apps that are installed (in the scan) and have cache (> 64 kB) or an unknown size. */
    fun listTargets(items: List<CacheItem>, p: Policy): List<String> = items.asSequence()
        .filter { it.pkg != p.self && it.pkg in p.list }
        .filter { it.cacheBytes < 0 || it.cacheBytes > CacheVerify.EMPTY_BYTES }
        .sortedByDescending { it.cacheBytes }
        .map { it.pkg }
        .toList()

    /** Total cache of the Cache list's apps (known sizes only). */
    fun listBytes(items: List<CacheItem>, list: Set<String>): Long =
        items.filter { it.pkg in list }.sumOf { it.cacheBytes.coerceAtLeast(0) }

    private fun ruleTargets(items: List<CacheItem>, p: Policy): List<String> = items.asSequence()
        .filter { it.pkg != p.self && it.pkg !in p.exclusions && (p.includeSystem || !it.system) }
        .filter { it.cacheBytes >= 0 && it.cacheBytes >= p.minBytes && it.cacheBytes > 0 }
        .sortedByDescending { it.cacheBytes }
        .map { it.pkg }
        .toList()

    /** Bytes an automatic clean would free (estimate: the current cache sizes of [autoTargets]; the list's when set). */
    fun reclaimable(items: List<CacheItem>, p: Policy): Long {
        val t = autoTargets(items, p).toHashSet()
        return items.filter { it.pkg in t }.sumOf { it.cacheBytes.coerceAtLeast(0) }
    }

    enum class Sort { SIZE, NAME }
    enum class Filter { USER, SYSTEM, ALL }

    /** What the screen lists: filter + search + sort (size: biggest first; unknown sizes last). */
    fun visible(items: List<CacheItem>, self: String, filter: Filter, query: String, sort: Sort): List<CacheItem> {
        val q = query.trim()
        return items.asSequence()
            .filter { it.pkg != self }
            .filter { when (filter) { Filter.USER -> !it.system; Filter.SYSTEM -> it.system; Filter.ALL -> true } }
            .filter { q.isEmpty() || it.label.contains(q, ignoreCase = true) || it.pkg.contains(q, ignoreCase = true) }
            .sortedWith(
                when (sort) {
                    Sort.SIZE -> compareByDescending<CacheItem> { it.cacheBytes }.thenBy { it.label.lowercase(Locale.ROOT) }
                    Sort.NAME -> compareBy<CacheItem> { it.label.lowercase(Locale.ROOT) }.thenBy { it.pkg }
                },
            )
            .toList()
    }

    /** Sum of the selected apps' caches. */
    fun selectedBytes(items: List<CacheItem>, selected: Set<String>): Long =
        items.filter { it.pkg in selected }.sumOf { it.cacheBytes.coerceAtLeast(0) }

    /** Order for a run: biggest cache first, so a cancelled run already freed the most. */
    fun runOrder(selected: Collection<String>, sizes: Map<String, Long>): List<String> =
        selected.distinct().sortedByDescending { sizes[it] ?: -1L }
}

/**
 * Sizes for people: «۱٫۲ گیگابایت» / "1.2 GB". Decimal units (like Android's own Settings), one decimal for GB and for
 * MB below 10, digits in the UI language. Pure (unit-tested); the app wraps the result in bidi isolates.
 */
object SizeFormat {
    data class Units(val kb: String, val mb: String, val gb: String, val b: String = kb)

    const val KB = 1000.0
    const val MB = 1000.0 * 1000
    const val GB = 1000.0 * 1000 * 1000

    fun format(bytes: Long, locale: Locale, units: Units): String {
        val b = bytes.coerceAtLeast(0).toDouble()
        val nf = NumberFormat.getInstance(locale).apply { minimumFractionDigits = 0; isGroupingUsed = true }
        val (value, unit, decimals) = when {
            b >= 0.95 * GB -> Triple(b / GB, units.gb, 1)
            b >= 10 * MB -> Triple(b / MB, units.mb, 0)
            b >= MB -> Triple(b / MB, units.mb, 1)
            b >= KB -> Triple(b / KB, units.kb, 0)
            b > 0 -> Triple(1.0, units.kb, 0) // "1 KB" rather than "0 KB" for a few bytes
            else -> Triple(0.0, units.mb, 0)
        }
        nf.maximumFractionDigits = decimals
        return nf.format(value) + "\u00A0" + unit
    }
}

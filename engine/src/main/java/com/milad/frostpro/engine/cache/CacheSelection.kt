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
    /** What the one-app test run needs to know about a candidate (1.3.1). */
    data class TrialFacts(val pkg: String, val cacheBytes: Long, val system: Boolean, val launchable: Boolean, val manageSpace: Boolean)

    /** Cloners / dual-space / work-profile hosts: their App info and storage are unusual (never the test app). */
    val CLONER_PREFIXES = listOf(
        "com.ludashi.", "com.lbe.parallel", "com.parallel.space", "com.excelliance.", "com.polestar.multiaccount", "info.cloneapp.",
        "com.oasisfeng.island", "com.applisto.appcloner", "com.app.hider", "do.multiple.cloner", "com.cloneapp.", "com.dualspace.",
        "com.jumobile.multiapp", "com.bly.dkplat", "com.lody.virtual", "io.va.exposed", "com.vmos.",
    )
    private val CLONER_WORDS = listOf("dualspace", "multiaccount", "multiapp", "parallel", "cloner", "appclone", "virtualapp")

    fun isCloner(pkg: String): Boolean {
        val p = pkg.lowercase()
        return CLONER_PREFIXES.any { p.startsWith(it) } || CLONER_WORDS.any { p.contains(it) }
    }

    /** A test run should show a real, visible saving. */
    const val TRIAL_MIN_BYTES = 5L * 1024 * 1024

    /**
     * 1.3.1: the app the first Accessibility clean is tried on: an ordinary user app the user can open (launcher
     * entry), no cloner / dual-space app, no app with its own storage screen, never one of [never], with the largest
     * cache — at least [TRIAL_MIN_BYTES] when one has that much. Falls back step by step; null only when [order] is empty.
     * (1.3.0 took the biggest cache, which on the user's phone was a Dual Space plugin whose page has no cache option.)
     */
    fun trialPick(order: List<String>, facts: Map<String, TrialFacts>, never: Set<String>): String? {
        if (order.isEmpty()) return null
        val ok = order.filter { it !in never }
        fun f(p: String) = facts[p]
        val normal = ok.filter { p -> f(p)?.let { !it.system && it.launchable && !it.manageSpace } == true && !isCloner(p) }
        val bySize = compareByDescending<String> { f(it)?.cacheBytes ?: 0L }
        normal.filter { (f(it)?.cacheBytes ?: 0L) >= TRIAL_MIN_BYTES }.sortedWith(bySize).firstOrNull()?.let { return it }
        normal.sortedWith(bySize).firstOrNull()?.let { return it }
        ok.filter { !isCloner(it) && f(it)?.manageSpace != true }.sortedWith(bySize).firstOrNull()?.let { return it }
        return ok.firstOrNull() ?: order.first()
    }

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

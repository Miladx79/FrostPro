package com.miladx79.frostpro.engine

/**
 * Which apps one-tap Boost stops. Pure logic (unit-tested): the engine gathers the facts, this decides.
 *
 * Default = user-installed apps that are actually running (exact process list with Shizuku/root; otherwise "not in
 * the stopped state and used recently", from Usage access), minus everything the user or the phone needs right now.
 */
object BoostTargets {

    /** What the engine knows about one installed app. */
    data class Candidate(
        val pkg: String,
        /** FLAG_SYSTEM (pre-installed, updated or not). */
        val system: Boolean,
        /** ApplicationInfo.FLAG_STOPPED. */
        val stopped: Boolean,
        val launchable: Boolean,
        /** Last time the user used it (Usage access), null when unknown. */
        val lastUsed: Long? = null,
    )

    data class Policy(
        val self: String,
        val includeSystem: Boolean = false,
        val exceptions: Set<String> = emptySet(),
        /** Safety guard: core system, privilege tools (Shizuku, Magisk…), launcher, keyboard, dialer, SMS, accessibility services, admins. */
        val protected: Set<String> = emptySet(),
        /** The app on screen right now. */
        val foreground: String? = null,
        /** Apps working for the user in the background right now (music, navigation, calls: a running foreground service). */
        val busy: Set<String> = emptySet(),
        /** Exact running packages (Shizuku / root), null when not visible. */
        val running: Set<String>? = null,
        /** Without an exact list: only apps used since this time (ms); null = no usage data. */
        val usedSince: Long? = null,
    )

    /** Packages that are never a Boost target, whatever the settings. */
    val NEVER = setOf(
        "android", "com.android.systemui", "com.android.settings", "com.android.phone", "com.android.server.telecom",
        "moe.shizuku.privileged.api", "com.rosan.dhizuku", "com.topjohnwu.magisk",
    )

    fun select(apps: List<Candidate>, p: Policy): List<String> = apps.asSequence()
        .filter { it.pkg != p.self && it.pkg !in NEVER }
        .filter { p.includeSystem || !it.system }
        .filter { it.pkg !in p.exceptions && it.pkg !in p.protected }
        .filter { it.pkg != p.foreground && it.pkg !in p.busy }
        .filter { c ->
            val exact = p.running
            if (exact != null) c.pkg in exact
            else {
                !c.stopped && c.launchable && (p.usedSince == null || (c.lastUsed ?: 0L) >= p.usedSince)
            }
        }
        .map { it.pkg }
        .distinct()
        .toList()

    /**
     * Apps with a foreground service still running, from usage events (FOREGROUND_SERVICE_START / _STOP, oldest first):
     * the packages whose last event is a start.
     */
    fun activeForegroundServices(events: List<Pair<String, Boolean>>): Set<String> {
        val last = LinkedHashMap<String, Boolean>()
        for ((pkg, started) in events) last[pkg] = started
        return last.filterValues { it }.keys
    }
}

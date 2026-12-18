package com.milad.frostpro.engine

/**
 * Which apps one-tap Boost stops. Pure logic (unit-tested): the engine gathers the facts, this decides.
 *
 * Default = user-installed apps that may be running (not in Android's stopped state; optionally launchable system apps
 * too), minus everything the user or the phone needs right now.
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
        /**
         * VPN apps (1.0.2). Their VPN runs as a foreground service, but a user who taps Boost while connected expects the
         * VPN to be stopped too, so "skip busy apps" never applies to them; only the exceptions list protects a VPN.
         */
        val vpn: Set<String> = emptySet(),
        /** 1.1.0: apps App info showed as not running and that have not run since ([IdleMemo]); not a target. */
        val idle: Set<String> = emptySet(),
        /**
         * 1.3.1 "Keep my VPN running" (default on): the app(s) whose VPN is connected ([VpnFacts.ownerGuess]). Never a
         * Boost target, whatever "skip busy apps" says (1.3.0 stopped v2rayNG's connected VPN on the user's phone).
         */
        val keepVpn: Set<String> = emptySet(),
        /**
         * 2.0: packages with a sign of life since the phone booted (any Usage-access event, or seen on screen by the
         * accessibility service). Used to order the list (likely-running first) and to admit services-only user apps.
         */
        val active: Set<String> = emptySet(),
    )

    /** What Boost will stop, plus the running apps it leaves alone because they are busy (shown to the user). */
    data class Selection(val targets: List<String>, val skippedBusy: List<String>, val keptVpn: List<String> = emptyList())

    /** Packages that are never a Boost target, whatever the settings. */
    val NEVER = setOf(
        "android", "com.android.systemui", "com.android.settings", "com.android.phone", "com.android.server.telecom",
        "moe.shizuku.privileged.api", "com.topjohnwu.magisk",
        // 1.3.1: stopping these breaks downloads / updates / every app's push notifications until they restart.
        // Boost leaves them alone (the Freeze list may still hold them on purpose).
        "com.android.vending", "com.google.android.gms", "com.google.android.gsf", "com.xiaomi.xmsf", "com.miui.securitycenter",
        "com.google.android.webview", "com.android.webview",
    )

    fun select(apps: List<Candidate>, p: Policy): List<String> = selectDetailed(apps, p).targets

    fun selectDetailed(apps: List<Candidate>, p: Policy): Selection {
        val eligible = apps.asSequence()
            .filter { it.pkg != p.self && it.pkg !in NEVER }
            .filter { p.includeSystem || !it.system }
            .filter { it.pkg !in p.exceptions && it.pkg !in p.protected }
            .filter { it.pkg != p.foreground }
            .filter { p.running != null || it.pkg !in p.idle }
            .filter { c ->
                val exact = p.running
                if (exact != null) c.pkg in exact
                else {
                    // 2.0: FLAG_STOPPED is the one per-app fact Android gives every app: clear = the app may have a
                    // process (started by the user, a push message, a boot receiver…). A system app also needs a
                    // launcher icon or a live foreground service (system services without an icon are never touched).
                    // A user app without an icon counts when it shows a sign of life (events / foreground service / VPN).
                    !c.stopped &&
                        (if (c.system) c.launchable || c.pkg in p.busy
                         else c.launchable || c.pkg in p.vpn || c.pkg in p.busy || c.pkg in p.active) &&
                        (p.usedSince == null || (c.lastUsed ?: 0L) >= p.usedSince || (c.pkg in p.vpn && c.pkg in p.busy))
                }
            }
            // likely running first: a sign of life since boot, then most recently used
            .sortedWith(compareByDescending<Candidate> { it.pkg in p.active }.thenByDescending { it.lastUsed ?: 0L })
            .map { it.pkg }
            .distinct()
            .toList()
        val kept = eligible.filter { it in p.keepVpn }
        val (busy, targets) = (eligible - kept.toSet()).partition { it in p.busy && it !in p.vpn }
        return Selection(targets, kept + busy, kept)
    }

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

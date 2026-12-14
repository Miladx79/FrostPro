package com.miladx79.frostpro.engine

/**
 * Kill levels, from lightest to deepest. Each level is a promise about what the app can still do:
 *  - FORCE_STOP: processes killed, alarms/jobs cancelled, no implicit broadcasts until the user opens it again.
 *  - RESTRICT:   force-stop + background execution blocked (AppOps RUN_ANY_IN_BACKGROUND=ignore, standby bucket "restricted").
 *  - SUSPEND:    force-stop + the app is paused (greyed icon, no UI, no notifications) and, optionally, restricted.
 *  - DEEP:       force-stop + disabled (pm disable-user) or hidden — the app disappears until unfrozen.
 */
enum class Level(val key: String, val rank: Int) {
    FORCE_STOP("force_stop", 0),
    RESTRICT("restrict", 1),
    SUSPEND("suspend", 2),
    DEEP("deep", 3);

    companion object {
        fun of(key: String?): Level = entries.firstOrNull { it.key == key } ?: SUSPEND
    }
}

/** What a backend actually did to an app (recorded per app, used to undo it). */
enum class Method(val key: String) {
    FORCE_STOP("force_stop"),
    RESTRICT("restrict"),
    SUSPEND("suspend"),
    DISABLE("disable"),
    HIDE("hide");

    /** true when the app stays "frozen" (needs an unfreeze), false for a one-shot kill. */
    val persistent: Boolean get() = this != FORCE_STOP

    companion object {
        fun of(key: String?): Method? = entries.firstOrNull { it.key == key }
    }
}

enum class BackendId(val key: String) {
    SHIZUKU("shizuku"),
    ROOT("root"),
    OWNER("owner"),
    DHIZUKU("dhizuku"),
    ACCESSIBILITY("accessibility");

    companion object {
        fun of(key: String?): BackendId? = entries.firstOrNull { it.key == key }
    }
}

/** The outcome for one package. */
sealed interface OpResult {
    val pkg: String

    data class Done(override val pkg: String, val backend: BackendId, val method: Method, val note: String? = null) : OpResult
    data class Skipped(override val pkg: String, val reason: SkipReason) : OpResult
    data class Failed(override val pkg: String, val error: String) : OpResult
}

enum class SkipReason { PROTECTED, EXCEPTION, NOT_INSTALLED, ALREADY, FOREGROUND, SELF, NO_BACKEND, CANCELLED, QUEUED }

/** Result of a batch, with RAM measured around it (bytes available before / after; -1 when unknown). */
data class Report(
    val results: List<OpResult>,
    val availBefore: Long = -1,
    val availAfter: Long = -1,
    val durationMs: Long = 0,
) {
    val done get() = results.filterIsInstance<OpResult.Done>()
    val failed get() = results.filterIsInstance<OpResult.Failed>()
    val skipped get() = results.filterIsInstance<OpResult.Skipped>()
    val freedBytes: Long get() = if (availBefore >= 0 && availAfter >= 0) (availAfter - availBefore).coerceAtLeast(0) else 0
}

/** Live progress of a running batch (for the UI and the accessibility cover). */
data class Progress(
    val total: Int,
    val index: Int,
    val pkg: String?,
    val label: String?,
    val backend: BackendId?,
    val verb: Verb,
) {
    enum class Verb { FREEZE, UNFREEZE, BOOST }
}

/** Who started an operation (stored in records and history). */
enum class Source(val key: String) { USER("user"), AUTO("auto"), SCHEDULE("schedule"), BOOST("boost"), TILE("tile"), WIDGET("widget"), SHORTCUT("shortcut"), API("api"), NOTIFICATION("notification") }

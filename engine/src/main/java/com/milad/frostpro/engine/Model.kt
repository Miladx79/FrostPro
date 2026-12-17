package com.milad.frostpro.engine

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

enum class SkipReason {
    PROTECTED, EXCEPTION, NOT_INSTALLED, ALREADY, FOREGROUND, SELF, NO_BACKEND, CANCELLED, QUEUED,
    /** 1.1.0: nothing that can run (resource overlay / no code / static library) — never a freeze target. */
    NOT_APPLICABLE,
    /** 1.1.0: App info showed it greyed recently and it has not run since ([IdleMemo]) — nothing to stop. */
    NOT_RUNNING,
}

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
    enum class Verb { FREEZE, UNFREEZE, BOOST, CLEAN_CACHE }
}

/** Who started an operation (stored in records and history). */
enum class Source(val key: String) { USER("user"), AUTO("auto"), SCHEDULE("schedule"), BOOST("boost"), TILE("tile"), WIDGET("widget"), SHORTCUT("shortcut"), API("api"), NOTIFICATION("notification") }

/**
 * Cooperative cancel for the batch that is running (one at a time — the engine holds a mutex).
 * Set by the Cancel button on the accessibility cover, the progress notification and the in-app progress card;
 * every backend checks it between apps.
 */
object RunControl {
    private val flag = java.util.concurrent.atomic.AtomicBoolean(false)
    val cancelled: Boolean get() = flag.get()
    fun cancel() = flag.set(true)
    internal fun reset() { flag.set(false); stamps.clear(); notes.clear() }

    /** When each app of the running batch was finished (ms), so History shows a real time per app (1.0.2). */
    private val stamps = java.util.concurrent.ConcurrentHashMap<String, Long>()
    /** A remark on an app that succeeded with a caveat (e.g. "restarted right away"), shown in History. */
    private val notes = java.util.concurrent.ConcurrentHashMap<String, String>()
    fun stamp(pkg: String) { stamps[pkg] = System.currentTimeMillis() }
    fun stampOf(pkg: String): Long? = stamps[pkg]
    fun note(pkg: String, text: String) { notes[pkg] = text }
    fun noteOf(pkg: String): String? = notes[pkg]

    /** What the running batch is (set by the engine), so the accessibility cover can say "Boosting…" vs "Freezing…". */
    @Volatile var verb: Progress.Verb = Progress.Verb.FREEZE
        internal set

    /** Error strings shared by the backends and the engine. */
    const val CANCELLED = "cancelled"
    const val TIMEOUT = "timed out"
    /** Android / the ROM refused to open App info from the background (MIUI "pop-up windows while in background"). */
    const val LAUNCH_BLOCKED = "app info blocked"

    // Failure / remark reasons (English; the UI translates them by prefix — keep them stable).
    const val A11Y_NOT_RUNNING = "accessibility is on but its service is not running — turn FrostPro off and on in Accessibility settings"
    const val A11Y_OFF = "accessibility service is off"
    const val NO_BACKEND = "no backend can do this — set up Shizuku, root or Accessibility"
    const val BUTTON_NOT_FOUND = "force-stop button not found"
    /** 1.0.2 only (kept so old History rows still translate). Since 1.1.0 a greyed button counts as success. */
    const val BUTTON_GREYED_RUNNING = "force-stop button is greyed out but the app is still running"
    const val DIALOG_NOT_FOUND = "confirmation dialog not found"
    const val CLICK_REFUSED = "click refused"
    const val NOT_STOPPED = "the app did not stop (not confirmed by Android)"
    const val CANNOT_OPEN = "cannot open App info"
    const val SKIPPED_BUSY = "skipped: running foreground service"
    /** 1.3.1: Boost kept the app whose VPN is connected ("Keep my VPN running"). */
    const val SKIPPED_VPN = "kept running: your connected VPN"
    /** 1.3.1: one line per run instead of one per app: the chosen level needs Shizuku / root, apps were force-stopped. */
    const val DEGRADED_RUN = "this level needs Shizuku or root — apps were force-stopped instead"
    const val RESTARTED = "stopped, but it started again right away"
    const val VPN_ALWAYS_ON = "VPN still connected: this app is the Always-on VPN, so Android restarts it — turn off Always-on VPN to stop it"
    /** 1.0.2-1.1.0 failure (kept so old History rows still translate). */
    const val VPN_STILL_ON = "VPN still connected after force stop (Always-on VPN or the app restarted itself)"
    const val VPN_DOWN = "VPN disconnected"
    /** 1.2.0 warning note: the VPN that stayed up belongs to another app (this one is stopped / was not running). */
    const val VPN_OTHER_APP = "VPN still on: it belongs to another app"
    /** 1.2.0 warning note: stopped, but a VPN came straight back (Always-on VPN or the app restarted itself). */
    const val VPN_RECONNECTED = "VPN reconnected right away (Always-on VPN or the app restarted itself)"
    /** Appends [extra] to the app's note ("a · b"). */
    fun addNote(pkg: String, extra: String) { notes[pkg] = notes[pkg]?.let { "$it · $extra" } ?: extra }

    // 1.1.0 — success notes and skip reasons.
    /** The Force-stop button in App info was greyed: the app has no running process (HyperOS / MIUI) or is already stopped (AOSP). */
    const val NOT_RUNNING = "was not running — nothing to stop"
    const val ALREADY_STOPPED = "already stopped"
    /** OK was pressed and the dialog closed, but neither the button nor Android's stopped flag changed in time. */
    const val UNVERIFIED = "confirmed in App info (Android did not report it stopped)"
    /** Skipped by Freeze list / Boost because App info showed it not running and it has not run since. */
    const val SKIPPED_IDLE = "skipped: not running since the last check"
    const val NOT_APPLICABLE = "resource-only package (overlay / library) — nothing that can run"
    /** Prefix; followed by the requested level key, e.g. "needs Shizuku or root for suspend — force-stopped instead". */
    const val DEGRADED = "needs Shizuku or root for"
    const val DIALOG_STUCK = "the confirmation dialog did not close"
    fun degraded(level: Level) = "$DEGRADED ${level.key} — force-stopped instead"
}

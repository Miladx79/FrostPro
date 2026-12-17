package com.milad.frostpro.engine

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * 1.3.0 "Rarely used" suggestions: user apps not opened for N days (rule from SuperFreezZ, GPL-3.0-or-later,
 * re-implemented). Pure selection unit-tested; [scan] reads Usage access.
 */
object RarelyUsed {
    data class Candidate(val pkg: String, val lastUsed: Long?, val installedAt: Long, val system: Boolean, val launchable: Boolean)

    data class Policy(
        val now: Long,
        val days: Int,
        val self: String,
        /** Protected / exceptions / already on the Freeze list / frozen: never suggested. */
        val excluded: Set<String>,
    )

    data class Suggestion(val pkg: String, val lastUsed: Long?)

    data class Result(val suggestions: List<Suggestion>, val days: Int, val historyDays: Int)

    fun select(candidates: List<Candidate>, p: Policy): List<Suggestion> {
        val cutoff = p.now - p.days * DAY
        return candidates.asSequence()
            .filter { !it.system && it.launchable && it.pkg != p.self && it.pkg !in p.excluded }
            // installed inside the window: it never had the chance to be used
            .filter { it.installedAt in 1..cutoff }
            .filter { it.lastUsed == null || it.lastUsed < cutoff }
            .sortedWith(compareBy<Candidate> { it.lastUsed ?: 0L }.thenBy { it.pkg })
            .map { Suggestion(it.pkg, it.lastUsed) }
            .toList()
    }

    /** Whole days of usage history the phone keeps (some OEMs keep only a few days). */
    fun historyDays(firstStamp: Long?, now: Long): Int = if (firstStamp == null || firstStamp <= 0 || firstStamp > now) 0 else ((now - firstStamp) / DAY).toInt()

    /** null without Usage access. Blocking: call off the main thread. */
    fun scan(context: Context, days: Int, excluded: Set<String>): Result? {
        if (!UsageFacts.hasAccess(context)) return null
        val usm = context.getSystemService(android.app.usage.UsageStatsManager::class.java) ?: return null
        val now = System.currentTimeMillis()
        val last = HashMap<String, Long>()
        var first: Long? = null
        runCatching {
            usm.queryUsageStats(android.app.usage.UsageStatsManager.INTERVAL_BEST, now - 60 * DAY, now)?.forEach { s ->
                if (s.firstTimeStamp > 0 && (first == null || s.firstTimeStamp < first!!)) first = s.firstTimeStamp
                // "used" = was on screen (lastTimeUsed alone also counts background service use on some ROMs)
                val used = if (s.totalTimeInForeground > 0) s.lastTimeUsed else 0L
                if (used > (last[s.packageName] ?: 0L)) last[s.packageName] = used
            }
        }
        val pm = context.packageManager
        val launchable = runCatching {
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0).map { it.activityInfo.packageName }.toHashSet()
        }.getOrDefault(hashSetOf())
        @Suppress("DEPRECATION")
        val cands = runCatching { pm.getInstalledPackages(0) }.getOrDefault(emptyList()).mapNotNull { pi ->
            val ai = pi.applicationInfo ?: return@mapNotNull null
            Candidate(pi.packageName, last[pi.packageName]?.takeIf { it > 0 }, pi.firstInstallTime,
                ai.flags and ApplicationInfo.FLAG_SYSTEM != 0, pi.packageName in launchable)
        }
        val sel = select(cands, Policy(now, days, context.packageName, excluded))
        return Result(sel, days, historyDays(first, now))
    }

    const val DAY = 86_400_000L
}

/** 1.3.0: what can wake an app up by itself (public PackageManager data only). Pure parsing unit-tested. */
data class WakeFacts(
    val push: Boolean = false,
    val boot: Boolean = false,
    val widget: Boolean = false,
    val exactAlarm: Boolean = false,
    val sync: Boolean = false,
    val jobs: Boolean = false,
    val foregroundService: Boolean = false,
    val accessibility: Boolean = false,
    val notificationListener: Boolean = false,
) {
    enum class Kind { PUSH, BOOT, WIDGET, ALARM, SYNC, JOBS, FGS, A11Y, NOTIF_LISTENER }

    val kinds: List<Kind> get() = buildList {
        if (push) add(Kind.PUSH); if (boot) add(Kind.BOOT); if (widget) add(Kind.WIDGET); if (exactAlarm) add(Kind.ALARM)
        if (sync) add(Kind.SYNC); if (jobs) add(Kind.JOBS); if (foregroundService) add(Kind.FGS)
        if (accessibility) add(Kind.A11Y); if (notificationListener) add(Kind.NOTIF_LISTENER)
    }

    /** Messengers / push apps: freezing them stops their notifications. */
    val needsWarning: Boolean get() = push || notificationListener

    companion object {
        const val ACTION_PUSH = "com.google.android.c2dm.intent.RECEIVE"
        val BOOT_ACTIONS = listOf(Intent.ACTION_BOOT_COMPLETED, "android.intent.action.LOCKED_BOOT_COMPLETED",
            "android.intent.action.QUICKBOOT_POWERON", "com.htc.intent.action.QUICKBOOT_POWERON")

        /** Pure: builds the facts from what the manifest declares. */
        fun parse(
            requestedPermissions: Collection<String>,
            servicePermissions: Collection<String>,
            receiverActions: Collection<String>,
            widgetProviders: Int,
            syncAdapters: Int,
        ): WakeFacts = WakeFacts(
            push = ACTION_PUSH in receiverActions || "com.google.android.c2dm.permission.RECEIVE" in requestedPermissions,
            boot = receiverActions.any { it in BOOT_ACTIONS },
            widget = widgetProviders > 0,
            exactAlarm = "android.permission.SCHEDULE_EXACT_ALARM" in requestedPermissions || "android.permission.USE_EXACT_ALARM" in requestedPermissions,
            sync = syncAdapters > 0,
            jobs = "android.permission.BIND_JOB_SERVICE" in servicePermissions,
            foregroundService = "android.permission.FOREGROUND_SERVICE" in requestedPermissions,
            accessibility = "android.permission.BIND_ACCESSIBILITY_SERVICE" in servicePermissions,
            notificationListener = "android.permission.BIND_NOTIFICATION_LISTENER_SERVICE" in servicePermissions,
        )
    }
}

object WakeInspector {
    private val cache = ConcurrentHashMap<String, Pair<Long, WakeFacts>>()

    /** Blocking (several PackageManager queries); cached per (package, version). */
    fun inspect(context: Context, pkg: String): WakeFacts? {
        val pm = context.packageManager
        val flags = PackageManager.GET_SERVICES or PackageManager.GET_PERMISSIONS or PackageManager.MATCH_DISABLED_COMPONENTS
        val pi: PackageInfo = runCatching { pm.getPackageInfo(pkg, flags) }.getOrNull() ?: return null
        @Suppress("DEPRECATION") val ver = if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else pi.versionCode.toLong()
        val key = ver * 31 + pi.lastUpdateTime
        cache[pkg]?.let { if (it.first == key) return it.second }
        val actions = HashSet<String>()
        for (a in WakeFacts.BOOT_ACTIONS + WakeFacts.ACTION_PUSH) {
            val found = runCatching { pm.queryBroadcastReceivers(Intent(a).setPackage(pkg), PackageManager.MATCH_DISABLED_COMPONENTS) }.getOrNull()
            if (!found.isNullOrEmpty()) actions += a
        }
        val widgets = runCatching { AppWidgetManager.getInstance(context)?.getInstalledProvidersForPackage(pkg, null)?.size ?: 0 }.getOrDefault(0)
        val sync = runCatching { pm.queryIntentServices(Intent("android.content.SyncAdapter").setPackage(pkg), PackageManager.MATCH_DISABLED_COMPONENTS).size }.getOrDefault(0)
        val facts = WakeFacts.parse(
            pi.requestedPermissions?.toList().orEmpty(),
            pi.services?.mapNotNull { it.permission }.orEmpty(),
            actions, widgets, sync,
        )
        cache[pkg] = key to facts
        return facts
    }

    /** Packages of [pkgs] that get push messages / read notifications (warn before freezing them). */
    fun pushApps(context: Context, pkgs: Collection<String>): List<String> = pkgs.filter { inspect(context, it)?.needsWarning == true }
}

/**
 * 1.3.0 "Came back on its own": after FrostPro force-stopped an app (Android's stopped flag set), notice when it runs
 * again although the user did not open it. Counts per app ("worst offenders" in Stats). Pure part unit-tested.
 */
object RestartWatch {
    data class Offender(val pkg: String, val count: Int, val lastAt: Long)

    data class Eval(val cameBack: List<String>, val drop: List<String>)

    /** Watched entries older than this are forgotten (nothing was learned). */
    const val MAX_AGE_MS = 3 * 86_400_000L

    /**
     * @param watch package → when FrostPro stopped it
     * @param stoppedNow package → Android's stopped flag now (null = not installed any more)
     * @param lastOpened package → last time the user had it on screen
     */
    fun evaluate(watch: Map<String, Long>, stoppedNow: Map<String, Boolean?>, lastOpened: Map<String, Long>, now: Long): Eval {
        val back = ArrayList<String>(); val drop = ArrayList<String>()
        for ((pkg, at) in watch) {
            val opened = (lastOpened[pkg] ?: 0L) >= at
            val stopped = stoppedNow[pkg]
            when {
                opened -> drop += pkg
                stopped == null -> drop += pkg
                !stopped -> { back += pkg; drop += pkg }
                now - at > MAX_AGE_MS -> drop += pkg
            }
        }
        return Eval(back, drop)
    }

    /** Pure: adds one return to each of [pkgs]. */
    fun count(current: Map<String, Offender>, pkgs: Collection<String>, at: Long): Map<String, Offender> {
        val out = HashMap(current)
        for (p in pkgs) out[p] = Offender(p, (current[p]?.count ?: 0) + 1, at)
        return out
    }

    // ---- runtime ------------------------------------------------------------------------------------------------
    private fun prefs(c: Context) = c.getSharedPreferences("frost_restart", Context.MODE_PRIVATE)
    private val opened = ConcurrentHashMap<String, Long>()

    /** The user brought [pkg] to the front (accessibility window change). */
    fun opened(pkg: String) { opened[pkg] = System.currentTimeMillis() }

    @Synchronized fun watch(c: Context): Map<String, Long> = runCatching {
        val o = JSONObject(prefs(c).getString("watch", "{}") ?: "{}")
        o.keys().asSequence().associateWith { o.optLong(it) }
    }.getOrDefault(emptyMap())

    @Synchronized private fun saveWatch(c: Context, m: Map<String, Long>) {
        val o = JSONObject(); m.forEach { (k, v) -> o.put(k, v) }
        prefs(c).edit().putString("watch", o.toString()).apply()
    }

    /** FrostPro just stopped [pkgs] (their stopped flag is set). */
    @Synchronized fun stopped(c: Context, pkgs: Collection<String>, at: Long = System.currentTimeMillis()) {
        if (pkgs.isEmpty()) return
        saveWatch(c, watch(c) + pkgs.associateWith { at })
    }

    @Synchronized fun offenders(c: Context): List<Offender> = runCatching {
        val o = JSONObject(prefs(c).getString("off", "{}") ?: "{}")
        o.keys().asSequence().map { k -> val e = o.getJSONObject(k); Offender(k, e.optInt("n"), e.optLong("at")) }
            .sortedWith(compareByDescending<Offender> { it.count }.thenByDescending { it.lastAt }).toList()
    }.getOrDefault(emptyList())

    @Synchronized private fun saveOffenders(c: Context, m: Map<String, Offender>) {
        val o = JSONObject(); m.values.forEach { o.put(it.pkg, JSONObject().put("n", it.count).put("at", it.lastAt)) }
        prefs(c).edit().putString("off", o.toString()).apply()
    }

    @Synchronized fun reset(c: Context) { prefs(c).edit().remove("off").apply() }

    /** Checks the watched apps; returns the ones that came back on their own. Blocking: off the main thread. */
    fun check(c: Context, inspector: AppInspector): List<String> {
        val w = watch(c)
        if (w.isEmpty()) return emptyList()
        val now = System.currentTimeMillis()
        val last = HashMap<String, Long>(opened)
        UsageFacts.read(c, (w.values.minOrNull() ?: now) - 1_000, now)?.lastUsed?.forEach { (p, t) -> if (t > (last[p] ?: 0L)) last[p] = t }
        val stopped = w.keys.associateWith { p -> if (inspector.state(p).installed) inspector.isStopped(p) else null }
        val e = evaluate(w, stopped, last, now)
        synchronized(this) {
            if (e.drop.isNotEmpty()) saveWatch(c, watch(c) - e.drop.toSet())
            if (e.cameBack.isNotEmpty()) saveOffenders(c, count(offenders(c).associateBy { it.pkg }, e.cameBack, now))
        }
        return e.cameBack
    }

    /** History note for an app that came back. */
    const val CAME_BACK = "started again on its own after FrostPro stopped it"
}

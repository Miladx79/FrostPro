package com.milad.frostpro.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * All of FrostPro's settings: SharedPreferences exposed as StateFlows (the pattern from the author's Mi Cloner
 * "V150Prefs"). Synchronous first read, so the theme and engine options are right on the first frame and in services.
 */
class FrostSettings(context: Context) {
    private val p: SharedPreferences = context.applicationContext.getSharedPreferences("frost_settings", Context.MODE_PRIVATE)
    private val all = mutableListOf<Pref<*>>()

    inner class Pref<T>(val key: String, val default: T, private val read: (String, T) -> T, private val write: SharedPreferences.Editor.(String, T) -> Unit) {
        private val _flow = MutableStateFlow(read(key, default))
        val flow: StateFlow<T> = _flow.asStateFlow()
        var value: T
            get() = _flow.value
            set(v) { p.edit().apply { write(key, v) }.apply(); _flow.value = v }
        fun reload() { _flow.value = read(key, default) }
        init { all += this }
    }

    private fun bool(k: String, d: Boolean) = Pref(k, d, { key, def -> p.getBoolean(key, def) }, { key, v -> putBoolean(key, v) })
    private fun str(k: String, d: String) = Pref(k, d, { key, def -> p.getString(key, def) ?: def }, { key, v -> putString(key, v) })
    private fun int(k: String, d: Int) = Pref(k, d, { key, def -> p.getInt(key, def) }, { key, v -> putInt(key, v) })
    private fun long(k: String, d: Long) = Pref(k, d, { key, def -> p.getLong(key, def) }, { key, v -> putLong(key, v) })
    private fun float(k: String, d: Float) = Pref(k, d, { key, def -> p.getFloat(key, def) }, { key, v -> putFloat(key, v) })
    private fun set(k: String) = Pref(k, emptySet<String>(), { key, def -> p.getStringSet(key, def)?.toSet() ?: def }, { key, v -> putStringSet(key, v) })

    // ---- appearance -------------------------------------------------------------------------------------------
    /** "system" / "light" / "dark" */
    val themeMode = str("themeMode", "system")
    val dynamicColor = bool("dynamicColor", false)
    val amoled = bool("amoled", false)
    val themeId = str("themeId", "yakh")
    val contrast = str("contrast", "system")
    val motion = str("motion", "expressive")
    val font = str("font", "vazirmatn")
    val textScale = float("textScale", 1f)
    val corners = str("corners", "round")
    val density = str("density", "comfortable")
    val backdrop = bool("backdrop", true)
    val appsLayout = str("appsLayout", "list")
    /** "home" / "apps" / "frozen" */
    val startTab = str("startTab", "home")
    val haptics = bool("haptics", true)

    // ---- engine -----------------------------------------------------------------------------------------------
    /** "auto" or a backend id ("shizuku", "root", "owner", "dhizuku", "accessibility") to try first. */
    val preferredBackend = str("preferredBackend", "auto")
    /** Comma-separated backend order for "auto". */
    val backendOrder = str("backendOrder", "shizuku,root,owner,dhizuku,accessibility")
    /** Default kill level for a freeze: "force_stop" / "restrict" / "suspend" / "deep". */
    val defaultLevel = str("defaultLevel", "suspend")
    /** Level used by one-tap Boost / "Freeze all running": usually force-stop. */
    val boostLevel = str("boostLevel", "force_stop")
    /** Deep freeze method: "disable" or "hide". */
    val deepMethod = str("deepMethod", "disable")
    /** Also restrict background (AppOps + standby bucket) when suspending / disabling. */
    val restrictOnFreeze = bool("restrictOnFreeze", true)
    val rootEnabled = bool("rootEnabled", false)
    /** Accessibility automation: cover screen while it works. */
    val a11yOverlay = bool("a11yOverlay", true)
    /** "normal" / "fast" / "careful" */
    val a11ySpeed = str("a11ySpeed", "normal")
    /** After an accessibility batch: "back" (return to FrostPro) / "home". */
    val a11yFinish = str("a11yFinish", "back")
    /** Boost: skip apps busy in the background (a running foreground service: music, navigation, calls). */
    val skipMedia = bool("skipMedia", true)
    /** 1.3.1: Boost never stops the app whose VPN is connected ("Keep my VPN running"). */
    val keepVpn = bool("keepVpn", true)
    /** Boost: also stop pre-installed (system) apps. Off by default (1.0.1; 1.0.0 reused the app-list switch). */
    val boostIncludeSystem = bool("boostIncludeSystem", false)
    /** Boost without Shizuku/root: only apps used in the last N hours (0 = every app not in the stopped state). */
    val boostRecentHours = int("boostRecentHours", 12)
    /**
     * 1.1.0: with Accessibility only, skip apps App info recently showed as not running (greyed Force stop) and that
     * have not run since — Freeze list / Boost then only open App info for apps that may really be running.
     */
    val skipIdleApps = bool("skipIdleApps", true)
    /** Protect default launcher, keyboard, dialer, SMS and alarm apps. */
    val protectDefaults = bool("protectDefaults", true)

    // ---- automation -------------------------------------------------------------------------------------------
    val autoOnScreenOff = bool("autoOnScreenOff", false)
    val screenOffDelaySec = int("screenOffDelaySec", 30)
    val autoOnBackground = bool("autoOnBackground", false)
    val backgroundMinutes = int("backgroundMinutes", 10)
    val skipWhileCharging = bool("skipWhileCharging", false)
    /** Freeze queued accessibility work when the phone is unlocked (accessibility cannot act with the screen off). */
    val runPendingOnUnlock = bool("runPendingOnUnlock", true)
    /** Re-freeze an app launched from the frozen-apps drawer once you leave it. */
    val refreezeOnLeave = bool("refreezeOnLeave", true)
    val refreezeDelaySec = int("refreezeDelaySec", 15)
    /** Ask what to do when a new app is installed. */
    val newInstallPrompt = bool("newInstallPrompt", false)
    /** Keep a small ongoing notification with Freeze-all / Boost actions (also keeps automation alive). */
    val persistentNotification = bool("persistentNotification", false)
    val notifyResults = bool("notifyResults", true)
    /** 1.3.0: lock the phone after a Freeze list / Boost run started from a tile, shortcut, widget or notification. */
    val lockAfterRuns = bool("lockAfterRuns", false)
    /** 1.3.0: switch FrostPro's accessibility service back on (needs WRITE_SECURE_SETTINGS, granted once). */
    val a11yAutoHeal = bool("a11yAutoHeal", true)
    /** 1.3.0: the service has been connected at least once on this phone (self-heal only restores what the user set up). */
    val a11yEverOn = bool("a11yEverOn", false)
    /** 1.3.0: "not opened in N days" for the Rarely-used suggestions. */
    val suggestDays = int("suggestDays", 7)

    // ---- lists ------------------------------------------------------------------------------------------------
    /** The auto-freeze list ("Frost list"): what automation and "Freeze list" act on. */
    val frostList = set("frostList")
    /** Exceptions: never touched by Boost / "Freeze all running" / automation. */
    val exceptions = set("exceptions")
    /** Per-app level override: JSON object pkg → level. */
    val perAppLevel = str("perAppLevel", "{}")
    /** Apps to keep after launching from the drawer (never re-frozen on leave). */
    val showSystemApps = bool("showSystemApps", false)
    val sortBy = str("sortBy", "name")
    val sortDesc = bool("sortDesc", false)

    // ---- clear cache (1.2.0) ----------------------------------------------------------------------------------
    /** Never cleaned by "Clean all", the tile or a schedule (still possible by ticking it on the screen). */
    val cacheExclusions = set("cacheExclusions")
    /** Also pre-select system apps. */
    val cacheIncludeSystem = bool("cacheIncludeSystem", false)
    /** Automatic selection: only apps with at least this much cache (MB). */
    val cacheMinMb = int("cacheMinMb", 1)
    val cacheLastCleaned = long("cacheLastCleaned", 0L)
    val cacheLastFreed = long("cacheLastFreed", 0L)
    val cacheTotalFreed = long("cacheTotalFreed", 0L)
    /** A scheduled clean waited for the screen (Accessibility): run it at the next unlock. */
    val cachePending = bool("cachePending", false)
    /**
     * The Cache list («فهرست کش»): when not empty, "Clean", the tile, a schedule and Home clean only these apps
     * (one-off picks on the Clear-cache screen are still possible).
     */
    val cacheList = set("cacheList")
    /** The user checked the first Accessibility clean (one app, a test run) and said it looked right. */
    val cacheA11yTrialOk = bool("cacheA11yTrialOk", false)

    // ---- app --------------------------------------------------------------------------------------------------
    val onboardingDone = bool("onboardingDone", false)
    val a11yDisclosureAccepted = bool("a11yDisclosureAccepted", false)
    val updateChecks = bool("updateChecks", true)
    val lastUpdateCheck = long("lastUpdateCheck", 0L)
    val skippedUpdate = str("skippedUpdate", "")
    val lastSeenVersion = int("lastSeenVersion", 0)
    val hintsSeen = set("hintsSeen")
    val appLock = bool("appLock", false)

    fun levelFor(pkg: String): String? = runCatching { JSONObject(perAppLevel.value).optString(pkg).ifEmpty { null } }.getOrNull()
    fun setLevelFor(pkg: String, level: String?) {
        val o = runCatching { JSONObject(perAppLevel.value) }.getOrDefault(JSONObject())
        if (level == null) o.remove(pkg) else o.put(pkg, level)
        perAppLevel.value = o.toString()
    }

    fun toggleIn(pref: Pref<Set<String>>, pkg: String, on: Boolean) {
        pref.value = if (on) pref.value + pkg else pref.value - pkg
    }

    fun hintSeen(id: String) = id in hintsSeen.value
    fun markHint(id: String) { hintsSeen.value = hintsSeen.value + id }

    /** Keys that are device-specific or transient and never go into a backup. */
    private val notBackedUp = setOf("cachePending", "cacheA11yTrialOk", "cacheLastCleaned", "cacheLastFreed", "cacheTotalFreed", "lastUpdateCheck", "skippedUpdate", "lastSeenVersion", "onboardingDone", "a11yDisclosureAccepted", "rootEnabled", "a11yEverOn")

    fun exportJson(): JSONObject {
        val o = JSONObject()
        for (pref in all) {
            if (pref.key in notBackedUp) continue
            when (val v = pref.value) {
                is Set<*> -> o.put(pref.key, JSONArray(v.toList()))
                else -> o.put(pref.key, v)
            }
        }
        return o
    }

    @Suppress("UNCHECKED_CAST")
    fun importJson(o: JSONObject) {
        val e = p.edit()
        for (pref in all) {
            if (pref.key in notBackedUp || !o.has(pref.key)) continue
            when (pref.default) {
                is Boolean -> e.putBoolean(pref.key, o.optBoolean(pref.key))
                is Int -> e.putInt(pref.key, o.optInt(pref.key))
                is Long -> e.putLong(pref.key, o.optLong(pref.key))
                is Float -> e.putFloat(pref.key, o.optDouble(pref.key).toFloat())
                is String -> e.putString(pref.key, o.optString(pref.key))
                is Set<*> -> {
                    val arr = o.optJSONArray(pref.key) ?: JSONArray()
                    e.putStringSet(pref.key, (0 until arr.length()).map { arr.getString(it) }.toSet())
                }
            }
        }
        e.apply()
        all.forEach { it.reload() }
    }

    fun resetAppearance() {
        listOf(themeMode, themeId, contrast, motion, font, corners, density, appsLayout).forEach { it.value = it.default }
        dynamicColor.value = false; amoled.value = false; textScale.value = 1f; backdrop.value = true
    }
}

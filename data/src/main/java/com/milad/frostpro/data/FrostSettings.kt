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
    /** Material You colours from the wallpaper (Android 12+). */
    val dynamicColor = bool("dynamicColor", false)
    /** Accent colour id (see the theme's accent list). */
    val themeId = str("themeId", "yakh")

    // ---- stopping ---------------------------------------------------------------------------------------------
    /** Apps "Stop all" never closes (the user's whitelist; 1.x "Exceptions" are kept as is). */
    val exceptions = set("exceptions")
    /** "Stop all" also closes pre-installed (system) apps that have a launcher icon (essentials are never closed). */
    val stopSystemApps = bool("boostIncludeSystem", false)
    /** "Stop all" never stops the app whose VPN is connected. */
    val keepVpn = bool("keepVpn", true)
    /** Close the apps automatically after the screen turns off (Android lets it run at the next unlock). */
    val autoOnScreenOff = bool("autoOnScreenOff", false)
    val notifyResults = bool("notifyResults", true)

    // ---- clear cache ------------------------------------------------------------------------------------------
    /** Unticked apps on the Cache screen: never cleaned. */
    val cacheExclusions = set("cacheExclusions")
    /** Also tick system apps. */
    val cacheIncludeSystem = bool("cacheIncludeSystem", false)
    /** Automatic selection: only apps with at least this much cache (MB). */
    val cacheMinMb = int("cacheMinMb", 1)
    val cacheLastCleaned = long("cacheLastCleaned", 0L)
    val cacheLastFreed = long("cacheLastFreed", 0L)
    val cacheTotalFreed = long("cacheTotalFreed", 0L)
    /** 1.2–1.3 "Cache list" (only these apps). Read once by the cache scan and turned into [cacheExclusions]. */
    val cacheList = set("cacheList")
    /** The user checked the first Accessibility clean (one app, a test run) and said it looked right. */
    val cacheA11yTrialOk = bool("cacheA11yTrialOk", false)
    /**
     * 2.0.3: apps whose Clear cache was confirmed in the last run but Android still reported the same cache afterwards
     * (also after the later re-check). Two runs in a row + [cacheAutoUntick] → the app is unticked.
     */
    val cacheUnfreed = set("cacheUnfreed")
    /** 2.0.3: untick apps whose cache Android could not clear in two runs in a row (off by default). */
    val cacheAutoUntick = bool("cacheAutoUntick", false)

    // ---- app --------------------------------------------------------------------------------------------------
    /** The first-run setup wizard was finished (or skipped). */
    val onboardingDone = bool("onboardingDone", false)
    val a11yDisclosureAccepted = bool("a11yDisclosureAccepted", false)
    val updateChecks = bool("updateChecks", true)
    val lastUpdateCheck = long("lastUpdateCheck", 0L)
    val lastSeenVersion = int("lastSeenVersion", 0)

    fun toggleIn(pref: Pref<Set<String>>, pkg: String, on: Boolean) {
        pref.value = if (on) pref.value + pkg else pref.value - pkg
    }

    /** Keys that are device-specific or transient and never go into a backup. */
    private val notBackedUp = setOf("cacheA11yTrialOk", "cacheUnfreed", "cacheLastCleaned", "cacheLastFreed", "cacheTotalFreed", "lastUpdateCheck", "lastSeenVersion", "onboardingDone", "a11yDisclosureAccepted")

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

    /**
     * 2.0 removed many 1.x settings. Their keys stay in the file harmlessly (an older build reinstalled over 2.0 still
     * reads them); this drops the ones that would confuse a downgrade-free install.
     */
    fun dropRemoved(keys: Collection<String>) { p.edit().apply { keys.forEach { remove(it) } }.apply() }
}

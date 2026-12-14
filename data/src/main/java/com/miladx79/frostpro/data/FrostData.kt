package com.miladx79.frostpro.data

import android.content.Context
import org.json.JSONObject

/** Every persistent store in one place (one instance per process). */
class FrostData private constructor(context: Context) {
    val settings = FrostSettings(context)
    val frozen = FreezeStore(context)
    val groups = GroupStore(context)
    val schedules = ScheduleStore(context)
    val history = HistoryStore(context)

    /** Settings, lists, groups and schedules as one JSON document (the frozen state itself is device-specific). */
    fun exportBackup(appVersion: String, includeFrozenState: Boolean = true): String {
        val o = JSONObject()
            .put("format", "frostpro-backup")
            .put("version", BACKUP_VERSION)
            .put("app", appVersion)
            .put("created", System.currentTimeMillis())
            .put("settings", settings.exportJson())
            .put("groups", groups.exportJson())
            .put("schedules", schedules.exportJson())
        if (includeFrozenState) o.put("frozen", frozen.exportJson())
        return o.toString(2)
    }

    data class RestoreResult(val settings: Boolean, val groups: Int, val schedules: Int, val frozenListed: List<String>)

    /** Restores a backup. Frozen apps from the backup are returned so the UI can offer to freeze them again. */
    fun importBackup(text: String): RestoreResult {
        val o = JSONObject(text)
        require(o.optString("format") == "frostpro-backup") { "not a FrostPro backup" }
        o.optJSONObject("settings")?.let { settings.importJson(it) }
        val g = o.optJSONArray("groups")?.also { groups.importJson(it) }
        val s = o.optJSONArray("schedules")?.also { schedules.importJson(it) }
        val fz = o.optJSONArray("frozen")
        val pkgs = if (fz == null) emptyList() else (0 until fz.length()).mapNotNull { fz.optJSONObject(it)?.optString("pkg") }
        return RestoreResult(o.has("settings"), g?.length() ?: 0, s?.length() ?: 0, pkgs)
    }

    companion object {
        const val BACKUP_VERSION = 1
        @Volatile private var instance: FrostData? = null
        fun get(context: Context): FrostData =
            instance ?: synchronized(this) { instance ?: FrostData(context.applicationContext).also { instance = it } }
    }
}

package com.miladx79.frostpro.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Atomic JSON file with a write lock (tiny, human-readable state; no database needed for a few hundred rows). */
internal class JsonFile(private val file: File) {
    @Synchronized fun read(): String? = runCatching { if (file.isFile) file.readText() else null }.getOrNull()
    @Synchronized fun write(text: String) {
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.path + ".tmp")
            tmp.writeText(text)
            if (!tmp.renameTo(file)) { file.writeText(text); tmp.delete() }
        }
    }
}

/**
 * Which backend and method froze an app, and when. FrostPro always unfreezes with the same backend and method
 * (a DPM-suspended app cannot be un-suspended through `pm`, a hidden app needs root/owner, …).
 */
data class FreezeRecord(
    val pkg: String,
    /** backend id: "shizuku", "root", "owner", "dhizuku", "accessibility" */
    val backend: String,
    /** "force_stop", "restrict", "suspend", "disable", "hide" */
    val method: String,
    val frozenAt: Long,
    val label: String = "",
    /** true when background restriction (AppOps + standby bucket) was applied too */
    val restricted: Boolean = false,
    /** who asked: "user", "auto", "schedule", "boost", "tile", "widget", "shortcut", "api" */
    val source: String = "user",
) {
    fun toJson() = JSONObject().put("pkg", pkg).put("backend", backend).put("method", method).put("at", frozenAt)
        .put("label", label).put("restricted", restricted).put("source", source)

    companion object {
        fun from(o: JSONObject) = FreezeRecord(
            o.getString("pkg"), o.optString("backend"), o.optString("method"), o.optLong("at"),
            o.optString("label"), o.optBoolean("restricted"), o.optString("source", "user"),
        )
    }
}

class FreezeStore(context: Context) {
    private val f = JsonFile(File(context.filesDir, "state/frozen.json"))
    private val _records = MutableStateFlow(load())
    val records: StateFlow<Map<String, FreezeRecord>> = _records.asStateFlow()

    private fun load(): Map<String, FreezeRecord> = runCatching {
        val arr = JSONArray(f.read() ?: "[]")
        (0 until arr.length()).map { FreezeRecord.from(arr.getJSONObject(it)) }.associateBy { it.pkg }
    }.getOrDefault(emptyMap())

    private fun save(m: Map<String, FreezeRecord>) {
        _records.value = m
        f.write(JSONArray().apply { m.values.forEach { put(it.toJson()) } }.toString())
    }

    fun get(pkg: String): FreezeRecord? = _records.value[pkg]
    @Synchronized fun put(r: FreezeRecord) = save(_records.value + (r.pkg to r))
    @Synchronized fun putAll(rs: List<FreezeRecord>) { if (rs.isNotEmpty()) save(_records.value + rs.associateBy { it.pkg }) }
    @Synchronized fun remove(pkg: String) { if (pkg in _records.value) save(_records.value - pkg) }
    @Synchronized fun removeAll(pkgs: Collection<String>) { if (pkgs.any { it in _records.value }) save(_records.value - pkgs.toSet()) }
    /** Drops records of packages that are no longer installed or no longer frozen. */
    @Synchronized fun retain(predicate: (FreezeRecord) -> Boolean) {
        val kept = _records.value.filterValues(predicate)
        if (kept.size != _records.value.size) save(kept)
    }
    fun exportJson(): JSONArray = JSONArray().apply { _records.value.values.forEach { put(it.toJson()) } }
}

/** A named group of apps (tag) with its own colour, icon and freeze level. */
data class FreezeGroup(
    val id: String,
    val name: String,
    val packages: Set<String> = emptySet(),
    val color: Int = 0xFF2459D1.toInt(),
    /** null = the default level */
    val level: String? = null,
    val icon: String = "ac_unit",
) {
    fun toJson() = JSONObject().put("id", id).put("name", name).put("packages", JSONArray(packages.toList()))
        .put("color", color).put("level", level ?: "").put("icon", icon)

    companion object {
        fun from(o: JSONObject): FreezeGroup {
            val arr = o.optJSONArray("packages") ?: JSONArray()
            return FreezeGroup(
                o.getString("id"), o.optString("name"), (0 until arr.length()).map { arr.getString(it) }.toSet(),
                o.optInt("color", 0xFF2459D1.toInt()), o.optString("level").ifEmpty { null }, o.optString("icon", "ac_unit"),
            )
        }
    }
}

class GroupStore(context: Context) {
    private val f = JsonFile(File(context.filesDir, "state/groups.json"))
    private val _groups = MutableStateFlow(load())
    val groups: StateFlow<List<FreezeGroup>> = _groups.asStateFlow()

    private fun load(): List<FreezeGroup> = runCatching {
        val arr = JSONArray(f.read() ?: "[]")
        (0 until arr.length()).map { FreezeGroup.from(arr.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    private fun save(l: List<FreezeGroup>) { _groups.value = l; f.write(JSONArray().apply { l.forEach { put(it.toJson()) } }.toString()) }

    fun get(id: String) = _groups.value.firstOrNull { it.id == id }
    @Synchronized fun upsert(g: FreezeGroup) {
        val l = _groups.value
        save(if (l.any { it.id == g.id }) l.map { if (it.id == g.id) g else it } else l + g)
    }
    @Synchronized fun delete(id: String) = save(_groups.value.filterNot { it.id == id })
    @Synchronized fun addTo(id: String, pkgs: Collection<String>) { get(id)?.let { upsert(it.copy(packages = it.packages + pkgs)) } }
    @Synchronized fun removeFrom(id: String, pkgs: Collection<String>) { get(id)?.let { upsert(it.copy(packages = it.packages - pkgs.toSet())) } }
    fun exportJson(): JSONArray = JSONArray().apply { _groups.value.forEach { put(it.toJson()) } }
    @Synchronized fun importJson(arr: JSONArray) = save((0 until arr.length()).map { FreezeGroup.from(arr.getJSONObject(it)) })

    companion object { fun newId() = "g" + java.util.UUID.randomUUID().toString().take(8) }
}

/** A daily/weekly time at which FrostPro freezes or unfreezes a target. */
data class Schedule(
    val id: String,
    val name: String,
    val enabled: Boolean = true,
    /** "freeze" / "unfreeze" / "boost" */
    val action: String = "freeze",
    /** "list" (the Frost list), "running" (all running non-exception apps) or "group:<id>" */
    val target: String = "list",
    val hour: Int = 23,
    val minute: Int = 0,
    /** bit 0 = Monday … bit 6 = Sunday; 0x7F = every day */
    val days: Int = 0x7F,
) {
    fun toJson() = JSONObject().put("id", id).put("name", name).put("enabled", enabled).put("action", action)
        .put("target", target).put("hour", hour).put("minute", minute).put("days", days)

    companion object {
        fun from(o: JSONObject) = Schedule(
            o.getString("id"), o.optString("name"), o.optBoolean("enabled", true), o.optString("action", "freeze"),
            o.optString("target", "list"), o.optInt("hour", 23), o.optInt("minute"), o.optInt("days", 0x7F),
        )
        fun newId() = "s" + java.util.UUID.randomUUID().toString().take(8)
    }
}

class ScheduleStore(context: Context) {
    private val f = JsonFile(File(context.filesDir, "state/schedules.json"))
    private val _items = MutableStateFlow(load())
    val schedules: StateFlow<List<Schedule>> = _items.asStateFlow()

    private fun load(): List<Schedule> = runCatching {
        val arr = JSONArray(f.read() ?: "[]")
        (0 until arr.length()).map { Schedule.from(arr.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    private fun save(l: List<Schedule>) { _items.value = l; f.write(JSONArray().apply { l.forEach { put(it.toJson()) } }.toString()) }

    fun get(id: String) = _items.value.firstOrNull { it.id == id }
    @Synchronized fun upsert(s: Schedule) {
        val l = _items.value
        save(if (l.any { it.id == s.id }) l.map { if (it.id == s.id) s else it } else l + s)
    }
    @Synchronized fun delete(id: String) = save(_items.value.filterNot { it.id == id })
    fun exportJson(): JSONArray = JSONArray().apply { _items.value.forEach { put(it.toJson()) } }
    @Synchronized fun importJson(arr: JSONArray) = save((0 until arr.length()).map { Schedule.from(arr.getJSONObject(it)) })
}

/** One line of the history log. */
data class HistoryEntry(
    val time: Long,
    /** "freeze", "unfreeze", "boost", "auto", "error", "info" */
    val kind: String,
    val pkg: String = "",
    val label: String = "",
    val backend: String = "",
    val method: String = "",
    val ok: Boolean = true,
    val message: String = "",
) {
    fun toJson() = JSONObject().put("t", time).put("k", kind).put("p", pkg).put("l", label).put("b", backend)
        .put("m", method).put("ok", ok).put("msg", message)

    companion object {
        fun from(o: JSONObject) = HistoryEntry(
            o.optLong("t"), o.optString("k"), o.optString("p"), o.optString("l"), o.optString("b"),
            o.optString("m"), o.optBoolean("ok", true), o.optString("msg"),
        )
    }
}

/** Lifetime counters for the Stats screen. */
data class Stats(
    val freezes: Int = 0,
    val unfreezes: Int = 0,
    val boosts: Int = 0,
    val autoRuns: Int = 0,
    val failures: Int = 0,
    /** total RAM reported freed by boosts, in KB */
    val ramFreedKb: Long = 0,
    /** per-package freeze count */
    val perApp: Map<String, Int> = emptyMap(),
    /** per-backend success count */
    val perBackend: Map<String, Int> = emptyMap(),
    val since: Long = System.currentTimeMillis(),
)

class HistoryStore(context: Context) {
    private val f = JsonFile(File(context.filesDir, "state/history.json"))
    private val sf = JsonFile(File(context.filesDir, "state/stats.json"))
    private val _items = MutableStateFlow(load())
    val entries: StateFlow<List<HistoryEntry>> = _items.asStateFlow()
    private val _stats = MutableStateFlow(loadStats())
    val stats: StateFlow<Stats> = _stats.asStateFlow()

    private fun load(): List<HistoryEntry> = runCatching {
        val arr = JSONArray(f.read() ?: "[]")
        (0 until arr.length()).map { HistoryEntry.from(arr.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    private fun loadStats(): Stats = runCatching {
        val o = JSONObject(sf.read() ?: "{}")
        fun map(k: String): Map<String, Int> = o.optJSONObject(k)?.let { m -> m.keys().asSequence().associateWith { m.optInt(it) } } ?: emptyMap()
        Stats(o.optInt("freezes"), o.optInt("unfreezes"), o.optInt("boosts"), o.optInt("autoRuns"), o.optInt("failures"),
            o.optLong("ramFreedKb"), map("perApp"), map("perBackend"), o.optLong("since", System.currentTimeMillis()))
    }.getOrDefault(Stats())

    private fun saveStats(s: Stats) {
        _stats.value = s
        sf.write(JSONObject().put("freezes", s.freezes).put("unfreezes", s.unfreezes).put("boosts", s.boosts)
            .put("autoRuns", s.autoRuns).put("failures", s.failures).put("ramFreedKb", s.ramFreedKb)
            .put("perApp", JSONObject(s.perApp as Map<*, *>)).put("perBackend", JSONObject(s.perBackend as Map<*, *>)).put("since", s.since).toString())
    }

    @Synchronized fun add(entries: List<HistoryEntry>) {
        if (entries.isEmpty()) return
        val l = (entries.reversed() + _items.value).take(MAX)
        _items.value = l
        f.write(JSONArray().apply { l.forEach { put(it.toJson()) } }.toString())
        var s = _stats.value
        for (e in entries) {
            s = when {
                !e.ok -> s.copy(failures = s.failures + 1)
                e.kind == "freeze" || e.kind == "auto" -> s.copy(
                    freezes = s.freezes + 1,
                    perApp = if (e.pkg.isEmpty()) s.perApp else s.perApp + (e.pkg to (s.perApp[e.pkg] ?: 0) + 1),
                    perBackend = if (e.backend.isEmpty()) s.perBackend else s.perBackend + (e.backend to (s.perBackend[e.backend] ?: 0) + 1),
                )
                e.kind == "unfreeze" -> s.copy(unfreezes = s.unfreezes + 1)
                else -> s
            }
        }
        saveStats(s)
    }

    fun add(e: HistoryEntry) = add(listOf(e))

    @Synchronized fun countRun(kind: String, ramFreedKb: Long = 0) {
        val s = _stats.value
        saveStats(when (kind) {
            "boost" -> s.copy(boosts = s.boosts + 1, ramFreedKb = s.ramFreedKb + ramFreedKb.coerceAtLeast(0))
            "auto" -> s.copy(autoRuns = s.autoRuns + 1, ramFreedKb = s.ramFreedKb + ramFreedKb.coerceAtLeast(0))
            else -> s.copy(ramFreedKb = s.ramFreedKb + ramFreedKb.coerceAtLeast(0))
        })
    }

    @Synchronized fun clear() { _items.value = emptyList(); f.write("[]") }
    @Synchronized fun resetStats() = saveStats(Stats())

    fun exportText(): String = buildString {
        val fmt = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US)
        for (e in _items.value) {
            append(fmt.format(java.util.Date(e.time))).append("  ").append(e.kind.padEnd(8)).append(if (e.ok) " ok  " else " FAIL ")
            append(e.pkg).append(' ').append(e.backend).append('/').append(e.method)
            if (e.message.isNotEmpty()) append("  ").append(e.message)
            append('\n')
        }
    }

    companion object { const val MAX = 600 }
}

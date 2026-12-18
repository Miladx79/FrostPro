package com.milad.frostpro.data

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

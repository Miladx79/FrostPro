/*
 * FrostPro — Copyright (C) 2026 Miladx79. GPL-3.0-or-later.
 */
package com.milad.frostpro.engine.a11y

import android.content.Context
import java.io.File

/**
 * 1.3.1: a compact, privacy-safe dump of the windows on screen, written when an Accessibility step fails (clear cache,
 * force stop) so the next log export shows what the phone really displayed (HyperOS screens differ from fixtures).
 *
 * One line per node: depth, class (short), view id (after ":id/"), text / description cut to [MAX_TEXT] characters,
 * flags (c = clickable, d = disabled, h = not visible) and bounds. Only Settings-like windows get their nodes listed;
 * any other window is named by package only. Digits in texts are masked (sizes, phone numbers). Pure formatting is
 * unit-tested; [A11yDiag] keeps the last few dumps in FrostPro's private files.
 */
object NodeDump {
    const val MAX_TEXT = 32
    const val MAX_NODES = 220

    fun format(reason: String, pkg: String?, windows: List<UiWindow>, otherWindows: List<String> = emptyList()): String {
        val sb = StringBuilder()
        sb.append("reason: ").append(reason)
        if (pkg != null) sb.append(" · app ").append(pkg)
        sb.append('\n')
        if (otherWindows.isNotEmpty()) sb.append("other windows: ").append(otherWindows.joinToString(", ")).append('\n')
        if (windows.isEmpty()) sb.append("(no Settings window on screen)\n")
        var count = 0
        for ((i, w) in windows.withIndex()) {
            sb.append("window ").append(i).append(" pkg=").append(w.pkg ?: "?").append(" id=").append(w.root.windowId).append('\n')
            fun visit(n: UiNode, depth: Int) {
                if (count >= MAX_NODES) return
                count++
                sb.append("  ".repeat(depth.coerceAtMost(12)))
                sb.append(n.className?.toString()?.substringAfterLast('.') ?: "?")
                n.viewId?.let { id ->
                    val name = id.substringAfter(":id/").takeIf { it.isNotBlank() } ?: return@let
                    // 2.0.2: framework / MIUIX ids keep their prefix (android:button1 vs the app's own button1)
                    val pre = id.substringBefore(":id/", "")
                    sb.append(" #").append(if (pre == "android" || pre == "miuix" || pre == "miui") "$pre:" else "").append(name)
                }
                n.text?.let { sb.append(" \"").append(safe(it)).append('"') }
                n.desc?.let { sb.append(" desc=\"").append(safe(it)).append('"') }
                val flags = buildString { if (n.clickable) append('c'); if (!n.enabled) append('d'); if (!n.visible) append('h'); if (n.scrollable) append('s') }
                if (flags.isNotEmpty()) sb.append(" [").append(flags).append(']')
                val b = n.box
                sb.append(" ").append(b.left).append(',').append(b.top).append('-').append(b.right).append(',').append(b.bottom).append('\n')
                for (c in 0 until n.childCount) n.child(c)?.let { visit(it, depth + 1) }
            }
            visit(w.root, 1)
        }
        if (count >= MAX_NODES) sb.append("… (cut at ").append(MAX_NODES).append(" nodes)\n")
        return sb.toString()
    }

    /** One line, cut, digits masked (no sizes / numbers leave the phone in a log). */
    fun safe(t: CharSequence): String {
        val one = t.toString().replace('\n', ' ').replace('"', '\'').trim()
        val cut = if (one.length > MAX_TEXT) one.take(MAX_TEXT) + "…" else one
        return cut.map { if (it.isDigit()) '#' else it }.joinToString("")
    }
}

/** The last few [NodeDump]s, kept in FrostPro's private files for the log export (survive a process kill). */
object A11yDiag {
    private const val FILE = "a11y-dumps.txt"
    private const val KEEP = 4
    private const val SEP = "\n=====\n"

    fun file(context: Context) = File(context.filesDir, FILE)

    @Synchronized fun record(context: Context, dump: String) {
        runCatching {
            val f = file(context)
            val old = if (f.exists()) f.readText().split(SEP).filter { it.isNotBlank() } else emptyList()
            val stamp = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.ROOT).format(java.util.Date())
            val all = (old + ("time: $stamp\n" + dump.take(12_000))).takeLast(KEEP)
            f.writeText(all.joinToString(SEP))
        }
    }

    fun read(context: Context): String = runCatching { file(context).takeIf { it.exists() }?.readText().orEmpty() }.getOrDefault("")

    fun clear(context: Context) { runCatching { file(context).delete() } }
}

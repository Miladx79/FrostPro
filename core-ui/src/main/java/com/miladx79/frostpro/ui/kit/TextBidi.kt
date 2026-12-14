package com.miladx79.frostpro.ui.kit

/** Bidi helpers for mixed Persian / Latin strings (adapted from the author's Mi Cloner). */
object TextBidi {
    const val FSI = '\u2068'
    const val LRI = '\u2066'
    const val PDI = '\u2069'
    const val RLM = '\u200F'
    const val LRM = '\u200E'

    /** [s] in a first-strong isolate (empty stays empty; an already isolated piece is not wrapped twice). */
    fun isolate(s: String): String =
        if (s.isEmpty() || (s.first() == FSI || s.first() == LRI) && s.last() == PDI) s else "$FSI$s$PDI"

    /** Pieces joined with [sep], each isolated; starts with RLM/LRM so the line follows the UI direction. */
    fun join(parts: List<String>, rtl: Boolean, sep: String = " · "): String {
        val p = parts.filter { it.isNotEmpty() }
        if (p.isEmpty()) return ""
        return (if (rtl) RLM else LRM) + p.joinToString(sep) { isolate(it) }
    }
}

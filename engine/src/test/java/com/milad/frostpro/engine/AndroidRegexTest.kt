package com.milad.frostpro.engine

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Android's java.util.regex is ICU, not the JDK engine: inline flags like (?U) (UNICODE_CHARACTER_CLASS) throw
 * PatternSyntaxException on a phone while they work in these JVM tests. 1.2.0 shipped one in CacheSafety, which crashed
 * every Accessibility clear cache. Guard: no main source may use them.
 */
class AndroidRegexTest {
    @Test fun noRegexFlagsThatAndroidRejects() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
        val bad = Regex("""\(\?[a-zA-Z]*U[a-zA-Z]*[):]|UNICODE_CHARACTER_CLASS""")
        val hits = root.walkTopDown()
            .filter { it.isFile && it.extension in setOf("kt", "java") && "/src/main/" in it.path && "/build/" !in it.path }
            .flatMap { f -> f.readLines().withIndex().filter { (_, l) -> bad.containsMatchIn(l) && !l.trimStart().startsWith("//") }.map { (i, l) -> "${f.relativeTo(root)}:${i + 1}: ${l.trim()}" } }
            .toList()
        assertTrue("regex flags Android's ICU engine rejects:\n" + hits.joinToString("\n"), hits.isEmpty())
    }
}

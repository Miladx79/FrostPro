package com.milad.frostpro.engine.cache

import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes

/**
 * Root-only fallback when IPackageManager refuses to clear a cache: the cache directories of one app.
 * Only the *contents* of directories named `cache` / `code_cache` inside that app's own data folders are removed —
 * never the app's data folder itself, never anything outside it, never by following a symbolic link. Pure path rules
 * are unit-tested ([dirs], [isAllowed]).
 */
object CachePaths {
    private val PKG = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+")

    fun validPackage(pkg: String) = pkg.length < 256 && PKG.matches(pkg)

    /** The cache directories of [pkg] for [user] (internal CE / DE, external). Empty for an invalid name. */
    fun dirs(pkg: String, user: Int): List<String> {
        if (!validPackage(pkg) || user < 0) return emptyList()
        val ce = if (user == 0) listOf("/data/data/$pkg", "/data/user/0/$pkg") else listOf("/data/user/$user/$pkg")
        val roots = ce + "/data/user_de/$user/$pkg"
        return roots.flatMap { listOf("$it/cache", "$it/code_cache") } +
            "/data/media/$user/Android/data/$pkg/cache"
    }

    /** A path FrostPro may empty: exactly one of [dirs] for that package (no "..", no other app). */
    fun isAllowed(path: String, pkg: String, user: Int): Boolean =
        !path.contains("..") && !path.contains("//") && path in dirs(pkg, user)

    /** Shell form for the su-shell fallback: `find <dir> -mindepth 1 -delete` never follows links (no -L). */
    fun shellCommands(pkg: String, user: Int): List<List<String>> =
        dirs(pkg, user).map { listOf("find", it, "-mindepth", "1", "-delete") }

    /**
     * Deletes the contents of [pkg]'s cache dirs (root process only). Returns bytes deleted, or -1 when nothing
     * could be done (no dir existed / all refused).
     */
    fun wipe(pkg: String, user: Int): Long {
        var total = 0L
        var any = false
        val seen = HashSet<String>()
        for (d in dirs(pkg, user)) {
            val root = File(d).toPath()
            if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) continue
            // /data/data/<pkg> and /data/user/0/<pkg> are the same folder: do it once.
            val real = runCatching { root.toRealPath().toString() }.getOrNull() ?: continue
            if (!seen.add(real)) continue
            // The real path must still be that app's own cache folder (a link must not lead elsewhere).
            if (!real.endsWith("/cache") && !real.endsWith("/code_cache")) continue
            if (!real.contains("/$pkg/")) continue
            any = true
            total += emptyDir(root)
        }
        return if (any) total else -1
    }

    private fun emptyDir(root: Path): Long {
        var bytes = 0L
        runCatching {
            Files.walkFileTree(root, object : SimpleFileVisitor<Path>() {
                override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                    // walkFileTree does not follow links by default: a link is deleted as a link, its target is untouched.
                    if (!attrs.isDirectory) bytes += attrs.size()
                    runCatching { Files.deleteIfExists(file) }
                    return FileVisitResult.CONTINUE
                }
                override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult = FileVisitResult.CONTINUE
                override fun postVisitDirectory(dir: Path, exc: IOException?): FileVisitResult {
                    if (dir != root) runCatching { Files.deleteIfExists(dir) }
                    return FileVisitResult.CONTINUE
                }
            })
        }
        return bytes
    }
}

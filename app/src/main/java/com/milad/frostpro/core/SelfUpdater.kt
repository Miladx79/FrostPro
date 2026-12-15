package com.milad.frostpro.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import com.milad.frostpro.BuildConfig
import com.milad.frostpro.FrostApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Self-update from GitHub Releases of Miladx79/FrostPro. The INTERNET permission is used only here: one GET to the
 * releases API and, when the user taps Download, the APK asset. The downloaded APK is installed only if it is the same
 * package, a newer version, and signed with the same certificate as the running app.
 */
object SelfUpdater {
    const val REPO = "Miladx79/FrostPro"
    const val API_LATEST = "https://api.github.com/repos/$REPO/releases/latest"
    const val RELEASES_PAGE = "https://github.com/$REPO/releases"
    private const val THROTTLE_MS = 12L * 60 * 60 * 1000

    data class Release(val tag: String, val name: String, val notes: String, val apkUrl: String?, val apkSize: Long, val page: String)

    sealed interface State {
        data object Idle : State
        data object Checking : State
        data object UpToDate : State
        data class Available(val release: Release) : State
        data class Downloading(val release: Release, val fraction: Float) : State
        data class ReadyToInstall(val release: Release, val file: File) : State
        data class Failed(val reason: String) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    private fun open(url: String): HttpURLConnection {
        val u = URL(url)
        require(u.protocol == "https" && (u.host == "api.github.com" || u.host == "github.com" || u.host.endsWith(".githubusercontent.com"))) { "blocked host" }
        return (u.openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000; readTimeout = 30_000; instanceFollowRedirects = true
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            setRequestProperty("User-Agent", "FrostPro/${BuildConfig.VERSION_NAME}")
        }
    }

    /** Numeric comparison of dotted versions ("v1.2.10" > "1.2.9"). */
    fun isNewer(tag: String, mine: String): Boolean {
        fun parts(v: String) = v.trimStart('v', 'V').substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val a = parts(tag); val b = parts(mine)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }; val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    fun parse(body: String): Release? = runCatching {
        val o = JSONObject(body)
        val assets = o.optJSONArray("assets")
        var url: String? = null; var size = 0L
        if (assets != null) for (i in 0 until assets.length()) {
            val a = assets.getJSONObject(i)
            val n = a.optString("name")
            if (n.endsWith(".apk") && !n.contains("debug", true)) { url = a.optString("browser_download_url"); size = a.optLong("size"); break }
        }
        Release(o.getString("tag_name"), o.optString("name"), o.optString("body"), url, size, o.optString("html_url", RELEASES_PAGE))
    }.getOrNull()

    suspend fun maybeCheck(context: Context) {
        val s = FrostApp.from(context).data.settings
        if (!s.updateChecks.value || System.currentTimeMillis() - s.lastUpdateCheck.value < THROTTLE_MS) return
        val st = check(context)
        if (st is State.Available && s.skippedUpdate.value != st.release.tag) Notifications.update(context, st.release.tag)
    }

    suspend fun check(context: Context): State = withContext(Dispatchers.IO) {
        _state.value = State.Checking
        val result = runCatching {
            val c = open(API_LATEST)
            try {
                when (c.responseCode) {
                    200 -> {
                        val rel = parse(c.inputStream.use { String(it.readBytes()) }) ?: return@runCatching State.Failed("no release")
                        if (isNewer(rel.tag, BuildConfig.VERSION_NAME)) State.Available(rel) else State.UpToDate
                    }
                    404 -> State.Failed("not_public")
                    403, 429 -> State.Failed("rate_limited")
                    else -> State.Failed("HTTP ${c.responseCode}")
                }
            } finally { c.disconnect() }
        }.getOrElse { State.Failed(it.message ?: it.javaClass.simpleName) }
        FrostApp.from(context).data.settings.lastUpdateCheck.value = System.currentTimeMillis()
        _state.value = result
        result
    }

    suspend fun download(context: Context, rel: Release): State = withContext(Dispatchers.IO) {
        val url = rel.apkUrl ?: return@withContext State.Failed("no APK in this release").also { _state.value = it }
        val dir = File(context.cacheDir, "update").apply { deleteRecursively(); mkdirs() }
        val out = File(dir, "FrostPro-${rel.tag}.apk")
        val ok = runCatching {
            _state.value = State.Downloading(rel, 0f)
            val c = open(url)
            try {
                c.setRequestProperty("Accept", "application/octet-stream")
                if (c.responseCode != 200) error("HTTP ${c.responseCode}")
                val total = c.contentLengthLong.takeIf { it > 0 } ?: rel.apkSize
                c.inputStream.use { inp ->
                    out.outputStream().use { o ->
                        val buf = ByteArray(64 * 1024); var done = 0L; var last = 0L
                        while (true) {
                            val n = inp.read(buf); if (n < 0) break
                            o.write(buf, 0, n); done += n
                            if (total > 0 && done - last > 128 * 1024) { last = done; _state.value = State.Downloading(rel, (done.toFloat() / total).coerceIn(0f, 1f)) }
                        }
                    }
                }
            } finally { c.disconnect() }
        }
        if (ok.isFailure) return@withContext State.Failed("download failed: ${ok.exceptionOrNull()?.message}").also { _state.value = it; out.delete() }
        val problem = verify(context, out)
        if (problem != null) { out.delete(); return@withContext State.Failed(problem).also { _state.value = it } }
        State.ReadyToInstall(rel, out).also { _state.value = it }
    }

    @Suppress("DEPRECATION")
    private fun verify(context: Context, apk: File): String? {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES else android.content.pm.PackageManager.GET_SIGNATURES
        val info = pm.getPackageArchiveInfo(apk.path, flags) ?: return "the file is not a valid APK"
        if (info.packageName != context.packageName) return "this release is a different app id (${info.packageName}) — uninstall this FrostPro and install the new APK by hand"
        val code = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
        if (code <= BuildConfig.VERSION_CODE) return "not newer"
        val mine = pm.getPackageInfo(context.packageName, flags)
        fun certs(p: android.content.pm.PackageInfo): Set<String> = if (Build.VERSION.SDK_INT >= 28)
            p.signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet().orEmpty()
        else p.signatures?.map { it.toCharsString() }?.toSet().orEmpty()
        if (certs(info).isEmpty() || certs(info) != certs(mine)) return "signature does not match this installation"
        return null
    }

    /** Hands the verified APK to the system installer. */
    fun install(context: Context, file: File) {
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val i = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(i) }
    }

    fun reset() { _state.value = State.Idle }
}

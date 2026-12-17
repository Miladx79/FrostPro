package com.milad.frostpro.core

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import com.milad.frostpro.BuildConfig
import com.milad.frostpro.FrostApp
import com.milad.frostpro.engine.FreezeEngine
import com.milad.frostpro.engine.OemCompat
import com.milad.frostpro.engine.UsageFacts
import com.milad.frostpro.engine.VpnFacts
import com.milad.frostpro.engine.a11y.FrostAccessibilityService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * History / diagnostics export as a FILE (1.0.2). Sharing the log as EXTRA_TEXT broke with long logs (binder limit,
 * truncated by messengers); now it is a .txt shared through FileProvider or saved with the system file picker.
 */
object LogExport {

    fun fileName(now: Long = System.currentTimeMillis()): String =
        "FrostPro-logs-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date(now)) + ".txt"

    /** Header (device, ROM, app, backends, accessibility, VPN) + History (+ FrostPro's own crashes). Off the main thread. */
    suspend fun build(context: Context, includeCrashes: Boolean = true): String = withContext(Dispatchers.IO) {
        val app = context.applicationContext as FrostApp
        val engine = FreezeEngine.get(context)
        val status = runCatching { engine.backendStatus() }.getOrNull()
        buildString {
            appendLine("FrostPro log — " + SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(Date()))
            appendLine("App: ${BuildConfig.APPLICATION_ID} ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}, ${BuildConfig.BUILD_TYPE})")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ROM: ${OemCompat.romName() ?: "-"} · build ${Build.DISPLAY}")
            appendLine("Locale: system ${android.content.res.Resources.getSystem().configuration.locales.toLanguageTags()} · app ${Locale.getDefault().toLanguageTag()}")
            appendLine("Backends:")
            status?.forEach { appendLine("  ${it.id.key}: ${if (it.ready) it.methods.joinToString { m -> m.key } else "not ready"}") }
                ?: appendLine("  (unknown)")
            val enabled = FrostAccessibilityService.isEnabled(context)
            val bound = FrostAccessibilityService.instance != null
            appendLine("Accessibility: ${if (enabled) "enabled" else "off"}, service ${if (bound) "running" else "not running"}" +
                (if (enabled && !bound) "  <-- enabled but not bound" else ""))
            if (OemCompat.isXiaomi) appendLine("MIUI background pop-ups: ${runCatching { OemCompat.miuiBackgroundStart(context) }.getOrNull()}")
            appendLine("Usage access: ${UsageFacts.hasAccess(context)}")
            // 1.3.0
            appendLine("Accessibility self-heal: WRITE_SECURE_SETTINGS ${com.milad.frostpro.engine.a11y.A11ySelfHeal.canWrite(context)}, " +
                "on ${app.data.settings.a11yAutoHeal.value}, last ${com.milad.frostpro.engine.a11y.A11ySelfHeal.last.value?.let { "${it.outcome} (${it.why})" } ?: "-"}")
            appendLine("Other force-stop accessibility services: ${com.milad.frostpro.engine.Conflicts.find(context).joinToString { it.pkg }.ifEmpty { "none" }}")
            appendLine("In a call now: ${com.milad.frostpro.engine.CallGuard.inCall(context)} · queued: ${com.milad.frostpro.engine.PendingQueue.size(context)}")
            appendLine("FrostPro exit reasons (newest first):")
            append(com.milad.frostpro.engine.ExitReasons.text(com.milad.frostpro.engine.ExitReasons.read(context)))
            val off = com.milad.frostpro.engine.RestartWatch.offenders(context)
            if (off.isNotEmpty()) appendLine("Came back on their own: " + off.take(10).joinToString { "${it.pkg}×${it.count}" })
            appendLine("VPN active (as seen by FrostPro): ${VpnFacts.vpnActive(context)} · Always-on VPN app: ${VpnFacts.alwaysOnApp(context) ?: "unknown"}" +
                " · keep VPN ${app.data.settings.keepVpn.value} · VPN app(s) kept by Boost now: ${runCatching { app.engine.vpnOwners().joinToString() }.getOrNull()?.ifEmpty { "none" } ?: "?"}")
            appendLine("Settings: boost level ${app.data.settings.boostLevel.value}, skip busy ${app.data.settings.skipMedia.value}, " +
                "a11y speed ${app.data.settings.a11ySpeed.value}, default level ${app.data.settings.defaultLevel.value}, " +
                "skip idle ${app.data.settings.skipIdleApps.value} (${com.milad.frostpro.engine.IdleMemo.all(context).size} remembered as not running), " +
                "Freeze list ${app.data.settings.frostList.value.size} apps, " +
                // 1.3.1
                "boost system apps ${app.data.settings.boostIncludeSystem.value}, boost recent ${app.data.settings.boostRecentHours.value} h, " +
                "exceptions ${app.data.settings.exceptions.value.size}, overlay ${app.data.settings.a11yOverlay.value}, " +
                "effective default level ${runCatching { app.engine.effectiveLevel(com.milad.frostpro.engine.Level.of(app.data.settings.defaultLevel.value))?.key }.getOrNull() ?: "none"}")
            val st = app.data.settings
            appendLine("Clear cache: backend ${app.engine.cache.backend().key}, " +
                "last ${if (st.cacheLastCleaned.value > 0) java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(java.util.Date(st.cacheLastCleaned.value)) else "never"}, " +
                "freed ${st.cacheLastFreed.value / 1000} KB (total ${st.cacheTotalFreed.value / 1_000_000} MB), exclusions ${st.cacheExclusions.value.size}, " +
                "min ${st.cacheMinMb.value} MB, system ${st.cacheIncludeSystem.value}, pending ${st.cachePending.value}")
            // 1.3.1: what the screen showed when an Accessibility step failed (compact, digits masked)
            val dumps = com.milad.frostpro.engine.a11y.A11yDiag.read(context)
            if (dumps.isNotBlank()) { appendLine(); appendLine("Accessibility screen dumps (last failures, newest last):"); appendLine(dumps.trimEnd()) }
            appendLine()
            appendLine("History (newest first):")
            append(app.data.history.exportText())
            if (includeCrashes) {
                val crashes = CrashLog.read(context)
                if (crashes.isNotBlank()) { appendLine(); appendLine("FrostPro crashes:"); append(crashes.takeLast(64 * 1024)) }
            }
        }
    }

    /** Writes the log to cache/share/ and returns the file. */
    suspend fun writeShareFile(context: Context, text: String): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "share").apply { mkdirs() }
        dir.listFiles()?.filter { it.name.startsWith("FrostPro-logs-") }?.forEach { it.delete() }
        File(dir, fileName()).apply { writeText(text) }
    }

    /** ACTION_SEND with the file as EXTRA_STREAM (read permission granted to the receiver). */
    fun shareIntent(context: Context, file: File): Intent {
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, file.name)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(file.name, uri)
        return Intent.createChooser(send, file.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    suspend fun share(context: Context) {
        val f = writeShareFile(context, build(context))
        withContext(Dispatchers.Main) { runCatching { context.startActivity(shareIntent(context, f)) } }
    }

    /** Saves to a document the user picked (ACTION_CREATE_DOCUMENT). */
    suspend fun saveTo(context: Context, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val text = build(context)
            context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) } ?: error("no stream")
            true
        }.getOrDefault(false)
    }
}

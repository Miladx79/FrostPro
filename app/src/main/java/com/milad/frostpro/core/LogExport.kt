package com.milad.frostpro.core

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import com.milad.frostpro.BuildConfig
import com.milad.frostpro.FrostApp
import com.milad.frostpro.engine.CallGuard
import com.milad.frostpro.engine.ExitReasons
import com.milad.frostpro.engine.IdleMemo
import com.milad.frostpro.engine.OemCompat
import com.milad.frostpro.engine.PendingQueue
import com.milad.frostpro.engine.VpnFacts
import com.milad.frostpro.engine.a11y.A11yDiag
import com.milad.frostpro.engine.a11y.FrostAccessibilityService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The log the user sends (Settings → About → Send log): a .txt shared through FileProvider. */
object LogExport {

    fun fileName(now: Long = System.currentTimeMillis()): String =
        "FrostPro-logs-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date(now)) + ".txt"

    suspend fun build(context: Context): String = withContext(Dispatchers.IO) {
        val app = FrostApp.from(context)
        val st = app.data.settings
        val f = SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US)
        buildString {
            appendLine("FrostPro log — " + f.format(Date()))
            appendLine("App: ${BuildConfig.APPLICATION_ID} ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}, ${BuildConfig.BUILD_TYPE})")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ROM: ${OemCompat.romName() ?: "-"} · build ${Build.DISPLAY}")
            appendLine("Locale: system ${android.content.res.Resources.getSystem().configuration.locales.toLanguageTags()} · app ${com.milad.frostpro.ui.AppLocale.get().toLanguageTag()}")
            val enabled = FrostAccessibilityService.isEnabled(context)
            val bound = FrostAccessibilityService.instance != null
            val age = FrostAccessibilityService.processAgeMs() / 1000
            val sysBound = FrostAccessibilityService.systemBound(context)
            appendLine("Accessibility: ${if (enabled) "enabled" else "off"}, service ${if (bound) "running" else "not running"}, " +
                "Android lists it as bound: ${sysBound ?: "unknown"}" +
                when {
                    !enabled || bound -> ""
                    FrostAccessibilityService.isConnecting(context) -> "  (FrostPro started ${age} s ago, Android is still connecting it)"
                    else -> "  <-- enabled but not bound for ${age} s since FrostPro started: Android stopped the service" +
                        " (HyperOS/MIUI do this on a Recents swipe = 'SwipeUpClean'). Fix: Accessibility → FrostPro off, then on"
                })
            if (OemCompat.isXiaomi) appendLine("MIUI background pop-ups: ${runCatching { OemCompat.miuiBackgroundStart(context) }.getOrNull()}")
            appendLine("Usage access: ${Perms.usage(context)} · notifications: ${Perms.notifications(context)}")
            appendLine("Settings: never close ${st.exceptions.value.size}, close system apps ${st.stopSystemApps.value}, keep VPN ${st.keepVpn.value}, " +
                "auto after screen off ${st.autoOnScreenOff.value}, remembered as not running ${IdleMemo.all(context).size}")
            appendLine("VPN active: ${VpnFacts.vpnActive(context)} · Always-on VPN app: ${VpnFacts.alwaysOnApp(context) ?: "unknown"} · kept now: " +
                (runCatching { app.engine.vpnOwners().joinToString() }.getOrNull()?.ifEmpty { "none" } ?: "?"))
            val plan = runCatching { app.engine.plan() }.getOrNull()
            appendLine("Running now (would close): ${plan?.targets?.size ?: "?"} · left running: ${plan?.skippedBusy?.joinToString() ?: "?"}")
            app.engine.lastReport.value?.let { r ->
                appendLine("Last run: ${r.done.size} ok, ${r.failed.size} failed, ${r.skipped.size} skipped, ${r.durationMs} ms, " +
                    "avg ${r.avgMsPerApp} ms per app opened (${r.perAppMs.size})")
                if (r.perAppMs.isNotEmpty()) appendLine("  per app ms: " + r.perAppMs.entries.sortedByDescending { it.value }.take(30).joinToString { "${it.key}=${it.value}" })
            }
            appendLine("In a call now: ${CallGuard.inCall(context)} · queued: ${PendingQueue.size(context)}")
            appendLine("Clear cache: last ${if (st.cacheLastCleaned.value > 0) f.format(Date(st.cacheLastCleaned.value)) else "never"}, " +
                "freed ${st.cacheLastFreed.value / 1000} KB (total ${st.cacheTotalFreed.value / 1_000_000} MB), unticked ${st.cacheExclusions.value.size}, " +
                "system ${st.cacheIncludeSystem.value}, test run approved ${st.cacheA11yTrialOk.value}")
            // 2.0.1: which press made the HyperOS "Clear data" sheet react (row click / ancestor / gesture), this session
            com.milad.frostpro.engine.a11y.FrostAccessibilityService.instance?.lastCacheTrace?.takeIf { it.isNotBlank() }
                ?.let { appendLine("Clear cache: last HyperOS sheet: $it") }
            // 2.0.3: per-step timings of the last clear-cache runs (ms from the app's start; "+" marks are ms from the sheet's start)
            app.engine.cache.lastReport.value?.let { r ->
                appendLine("Clear cache last run: ${r.cleaned.count { it.freedBytes > 0 }} cleared, ${r.failed.size} failed, ${r.skipped.size} skipped, " +
                    "${r.durationMs} ms" + r.failed.groupBy { it.error.substringBefore(" · ") }.entries.joinToString("") { "; ${it.value.size}× ${it.key}" })
            }
            FrostAccessibilityService.cacheRunSummary.takeIf { it.isNotBlank() }?.let { appendLine("Clear cache timing: $it") }
            val timings = FrostAccessibilityService.cacheTimings()
            if (timings.isNotEmpty()) {
                appendLine("Clear cache per-app steps (newest last, up to 120):")
                timings.takeLast(120).forEach { appendLine("  $it") }
            }
            appendLine("FrostPro exit reasons (newest first):")
            append(ExitReasons.text(ExitReasons.read(context)))
            val dumps = A11yDiag.read(context)
            if (dumps.isNotBlank()) { appendLine(); appendLine("Accessibility screen dumps (last failures, newest last):"); appendLine(dumps.trimEnd()) }
            appendLine()
            appendLine("History (newest first):")
            append(app.data.history.exportText())
            val crashes = CrashLog.read(context)
            if (crashes.isNotBlank()) { appendLine(); appendLine("FrostPro crashes:"); append(crashes.takeLast(64 * 1024)) }
        }
    }

    suspend fun writeShareFile(context: Context, text: String): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "share").apply { mkdirs() }
        dir.listFiles()?.filter { it.name.startsWith("FrostPro-logs-") }?.forEach { it.delete() }
        File(dir, fileName()).apply { writeText(text) }
    }

    fun shareIntent(context: Context, file: File): Intent {
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_SUBJECT, file.name)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(file.name, uri)
        return Intent.createChooser(send, file.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    suspend fun share(context: Context) {
        val f = writeShareFile(context, build(context))
        withContext(Dispatchers.Main) { runCatching { context.startActivity(shareIntent(context, f)) } }
    }
}

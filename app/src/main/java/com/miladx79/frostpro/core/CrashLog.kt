package com.miladx79.frostpro.core

import android.content.Context
import android.os.Build
import com.miladx79.frostpro.BuildConfig
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Keeps FrostPro's own crashes (stack traces, nothing else) for Settings → About → Diagnostics. */
object CrashLog {
    private fun file(c: Context) = File(c.filesDir, "diag/crashes.txt")

    fun install(context: Context) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching { write(context, "uncaught in ${t.name}", e) }
            previous?.uncaughtException(t, e)
        }
    }

    fun write(context: Context, what: String, e: Throwable? = null) {
        val f = file(context)
        f.parentFile?.mkdirs()
        if (f.length() > 256 * 1024) f.writeText(f.readText().takeLast(128 * 1024))
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        f.appendText("── $stamp  $what\n${e?.stackTraceToString().orEmpty()}\n")
    }

    fun read(context: Context): String = runCatching { file(context).readText() }.getOrDefault("")
    fun clear(context: Context) { file(context).delete() }

    fun deviceSummary(): String =
        "FrostPro ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · " +
            "${Build.MANUFACTURER} ${Build.MODEL}"
}

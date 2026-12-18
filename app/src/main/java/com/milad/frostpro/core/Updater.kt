package com.milad.frostpro.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.milad.frostpro.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * "Check for updates" (Settings → About). One GET to GitHub's releases API of Miladx79/FrostPro — the only use of
 * the INTERNET permission. A newer release opens its page in the browser; FrostPro installs nothing by itself.
 */
object Updater {
    const val REPO = "Miladx79/FrostPro"
    const val API_LATEST = "https://api.github.com/repos/$REPO/releases/latest"
    const val RELEASES_PAGE = "https://github.com/$REPO/releases"
    const val SOURCE_PAGE = "https://github.com/$REPO"

    sealed interface Result {
        data object UpToDate : Result
        data class Available(val tag: String, val page: String) : Result
        data class Failed(val reason: String) : Result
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

    suspend fun check(): Result = withContext(Dispatchers.IO) {
        runCatching {
            val c = (URL(API_LATEST).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000; readTimeout = 20_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "FrostPro/${BuildConfig.VERSION_NAME}")
            }
            try {
                when (c.responseCode) {
                    200 -> {
                        val o = JSONObject(c.inputStream.use { String(it.readBytes()) })
                        val tag = o.getString("tag_name")
                        if (isNewer(tag, BuildConfig.VERSION_NAME)) Result.Available(tag, o.optString("html_url", RELEASES_PAGE)) else Result.UpToDate
                    }
                    else -> Result.Failed("HTTP ${c.responseCode}")
                }
            } finally { c.disconnect() }
        }.getOrElse { Result.Failed(it.message ?: it.javaClass.simpleName) }
    }

    fun open(context: Context, url: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}

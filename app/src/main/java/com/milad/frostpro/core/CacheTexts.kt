package com.milad.frostpro.core

import android.content.Context
import com.milad.frostpro.R
import com.milad.frostpro.engine.cache.CacheBackend
import com.milad.frostpro.engine.cache.CacheReport
import com.milad.frostpro.engine.cache.CacheResult
import com.milad.frostpro.ui.Reasons
import com.milad.frostpro.engine.cache.CacheText
import com.milad.frostpro.ui.AppLocale

/** Human text for clear-cache results (banner, notification, tile subtitle). */
object CacheTexts {
    fun summary(context: Context, r: CacheReport): String {
        val res = context.resources
        val cleaned = r.cleaned.count { it.freedBytes > 0 || it.note == CacheText.UNVERIFIED }
        val parts = ArrayList<String>()
        when {
            r.backend == CacheBackend.NONE && r.skipped.any { it.reason == CacheText.NEEDS_BACKEND } -> {
                if (r.selfFreedBytes > 0) parts += context.getString(R.string.cache_result_freed, AppLocale.size(context, r.selfFreedBytes))
                parts += context.getString(R.string.cache_result_self_only)
                return parts.joinToString(" · ")
            }
            r.cleaned.isEmpty() && r.failed.isEmpty() && r.skipped.any { it.reason == CacheText.SCREEN_OFF } ->
                return context.getString(R.string.cache_result_screen_off)
        }
        if (r.freedBytes > 0) parts += context.getString(R.string.cache_result_freed, AppLocale.size(context, r.freedBytes))
        if (cleaned > 0) parts += res.getQuantityString(R.plurals.cache_result_cleaned, cleaned, cleaned)
        if (r.failed.isNotEmpty()) parts += context.getString(R.string.cache_result_failed, r.failed.size)
        if (r.cancelled) parts += context.getString(R.string.cache_result_cancelled)
        if (parts.isEmpty()) parts += context.getString(R.string.cache_result_nothing)
        return parts.joinToString(" · ")
    }

    /** 2.0.3: one short line per app of the last run, shown under the app in the Cache list. */
    fun perApp(context: Context, r: CacheReport): Map<String, String> = r.results.associate { x ->
        x.pkg to when (x) {
            is CacheResult.Cleaned -> when {
                x.note == CacheText.LATE -> Reasons.localize(context, CacheText.LATE) + " · " + context.getString(R.string.cache_result_freed, AppLocale.size(context, x.freedBytes))
                x.freedBytes > 0 -> context.getString(R.string.cache_row_cleared, AppLocale.size(context, x.freedBytes)) +
                    (x.note?.let { " · " + Reasons.localize(context, it) } ?: "")
                else -> Reasons.localize(context, x.note ?: CacheText.NOTHING)
            }
            is CacheResult.Failed -> Reasons.localize(context, x.error)
            is CacheResult.Skipped -> Reasons.localize(context, x.reason)
        }
    }
}

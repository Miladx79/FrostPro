package com.milad.frostpro.core

import android.content.Context
import com.milad.frostpro.R
import com.milad.frostpro.engine.cache.CacheBackend
import com.milad.frostpro.engine.cache.CacheReport
import com.milad.frostpro.engine.cache.CacheText
import com.milad.frostpro.ui.common.AppLocale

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
}

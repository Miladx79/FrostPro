package com.miladx79.frostpro.ui.common

import android.content.Context
import android.content.res.Configuration
import android.text.TextUtils
import android.view.View
import com.miladx79.frostpro.R
import com.miladx79.frostpro.ui.kit.TextBidi
import java.text.NumberFormat
import java.util.Locale

/**
 * The language FrostPro's UI is showing. On some phones (seen on HyperOS) `Locale.getDefault()` stays on the system
 * language while FrostPro's resources are Persian, which mixed Latin and Persian digits on one screen (1.0.0).
 * Everything that formats numbers / sizes / dates uses this instead.
 */
object AppLocale {
    @Volatile private var locale: Locale? = null

    fun set(config: Configuration) { if (!config.locales.isEmpty) locale = config.locales[0] }
    fun get(): Locale = locale ?: Locale.getDefault()
    fun isRtl(): Boolean = TextUtils.getLayoutDirectionFromLocale(get()) == View.LAYOUT_DIRECTION_RTL
    fun isPersian(): Boolean = get().language == "fa"

    fun num(n: Number): String = NumberFormat.getInstance(get()).format(n)

    /**
     * A size like «۳٫۴ گیگ» / "3.4 GB": number and unit in the UI language, isolated so it never reorders inside
     * a right-to-left sentence (1.0.0 showed "۳٫۴ GB آزاد از ۵ GBV").
     */
    fun size(context: Context, bytes: Long): String {
        val nf = NumberFormat.getInstance(get()).apply { maximumFractionDigits = 1; minimumFractionDigits = 0 }
        val b = bytes.coerceAtLeast(0).toDouble()
        val (value, unit) = when {
            b >= 0.95 * GB -> (b / GB) to R.string.unit_gb
            b >= MB -> Math.round(b / MB).toDouble() to R.string.unit_mb
            else -> Math.round(b / KB).toDouble() to R.string.unit_kb
        }
        return TextBidi.isolate(nf.format(value) + "\u00A0" + context.getString(unit))
    }

    private const val KB = 1000.0
    private const val MB = 1000.0 * 1000
    private const val GB = 1000.0 * 1000 * 1000
}

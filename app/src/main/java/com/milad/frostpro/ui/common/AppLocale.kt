package com.milad.frostpro.ui.common

import android.content.Context
import android.content.res.Configuration
import android.text.TextUtils
import android.view.View
import com.milad.frostpro.R
import com.milad.frostpro.ui.kit.TextBidi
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
    fun size(context: Context, bytes: Long): String = TextBidi.isolate(sizePlain(context, bytes))

    /** [size] without bidi isolates (for notifications / tiles that render plain text). Formatting: SizeFormat (unit-tested). */
    fun sizePlain(context: Context, bytes: Long): String = com.milad.frostpro.engine.cache.SizeFormat.format(
        bytes, get(),
        com.milad.frostpro.engine.cache.SizeFormat.Units(context.getString(R.string.unit_kb), context.getString(R.string.unit_mb), context.getString(R.string.unit_gb)),
    )
}

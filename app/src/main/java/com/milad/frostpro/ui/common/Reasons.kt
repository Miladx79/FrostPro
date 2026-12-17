package com.milad.frostpro.ui.common

import android.content.Context
import com.milad.frostpro.R
import com.milad.frostpro.engine.AccessibilityBackend
import com.milad.frostpro.engine.RunControl
import com.milad.frostpro.engine.cache.CacheText

/**
 * Translates the engine's English reasons (stored in History) into the UI language (1.0.2).
 * The engine keeps stable English strings so logs stay greppable; the UI maps them by prefix. A reason may carry
 * extra parts separated by " · " (e.g. the screen that was showing); known parts are translated too, the rest
 * (package / class names, on-screen texts) is kept as is.
 */
object Reasons {
    private val table: List<Pair<String, Int>> = listOf(
        RunControl.A11Y_NOT_RUNNING to R.string.reason_a11y_not_running,
        // 1.1.0
        RunControl.NOT_RUNNING to R.string.reason_not_running,
        RunControl.ALREADY_STOPPED to R.string.reason_already_stopped,
        RunControl.UNVERIFIED to R.string.reason_unverified,
        RunControl.SKIPPED_IDLE to R.string.reason_skipped_idle,
        RunControl.NOT_APPLICABLE to R.string.reason_not_applicable,
        RunControl.DEGRADED to R.string.reason_degraded,
        RunControl.DIALOG_STUCK to R.string.reason_dialog_stuck,
        "degraded" to R.string.reason_degraded,
        RunControl.BUTTON_GREYED_RUNNING to R.string.reason_button_greyed,
        RunControl.BUTTON_NOT_FOUND to R.string.reason_button_not_found,
        RunControl.DIALOG_NOT_FOUND to R.string.reason_dialog_not_found,
        RunControl.CLICK_REFUSED to R.string.reason_click_refused,
        RunControl.NOT_STOPPED to R.string.reason_not_stopped,
        RunControl.CANNOT_OPEN to R.string.reason_cannot_open,
        RunControl.LAUNCH_BLOCKED to R.string.reason_blocked,
        RunControl.TIMEOUT to R.string.reason_timeout,
        RunControl.CANCELLED to R.string.reason_cancelled,
        RunControl.NO_BACKEND to R.string.reason_no_backend,
        RunControl.A11Y_OFF to R.string.reason_a11y_off,
        RunControl.SKIPPED_BUSY to R.string.reason_skipped_busy,
        // 1.3.1
        RunControl.SKIPPED_VPN to R.string.reason_skipped_vpn,
        RunControl.DEGRADED_RUN to R.string.reason_degraded_run,
        CacheText.MANAGE_SPACE to R.string.reason_cache_manage_space,
        "no sheet appeared after Clear data" to R.string.reason_sheet_none,
        "the sheet showed no Clear cache row" to R.string.reason_sheet_no_row,
        "the Clear cache row did not respond" to R.string.reason_sheet_row_stuck,
        com.milad.frostpro.engine.RunMarker.INTERRUPTED to R.string.reason_run_interrupted,
        RunControl.RESTARTED to R.string.reason_restarted,
        RunControl.VPN_ALWAYS_ON to R.string.reason_vpn_always_on,
        RunControl.VPN_STILL_ON to R.string.reason_vpn_still_on,
        RunControl.VPN_OTHER_APP to R.string.reason_vpn_other_app,
        RunControl.VPN_RECONNECTED to R.string.reason_vpn_reconnected,
        // 1.2.0 clear cache
        CacheText.NOTHING to R.string.reason_cache_nothing,
        CacheText.UNVERIFIED to R.string.reason_cache_unverified,
        CacheText.REBUILT to R.string.reason_cache_rebuilt,
        CacheText.NOT_VERIFIED to R.string.reason_cache_not_verified,
        CacheText.SAFETY_ABORT to R.string.reason_cache_safety,
        CacheText.OPTION_NOT_FOUND to R.string.reason_cache_option,
        CacheText.STORAGE_NOT_FOUND to R.string.reason_cache_storage,
        CacheText.DIALOG_UNKNOWN to R.string.reason_cache_dialog,
        CacheText.NEEDS_BACKEND to R.string.reason_cache_backend,
        CacheText.SCREEN_OFF to R.string.reason_cache_screen,
        CacheText.PRIVILEGED_FAILED to R.string.reason_cache_refused,
        CacheText.NOT_INSTALLED to R.string.reason_not_installed,
        CacheText.SAFETY_STOP to R.string.reason_cache_safety_stop,
        CacheText.TRIAL_WAIT to R.string.reason_cache_trial_wait,
        CacheText.TRIAL_NOTE to R.string.reason_cache_trial_note,
        "VPN disconnected" to R.string.reason_vpn_down,
        // 1.3.0
        com.milad.frostpro.engine.CallGuard.IN_CALL to R.string.reason_in_call,
        CacheText.GREYED to R.string.reason_cache_greyed,
        com.milad.frostpro.engine.RestartWatch.CAME_BACK to R.string.reason_came_back,
        AccessibilityBackend.SCREEN_LOCKED to R.string.reason_screen_locked,
        "queued until unlock" to R.string.reason_queued,
        "not touched by accessibility" to R.string.reason_not_touched,
        "not verified" to R.string.reason_not_verified,
        // 1.0.1 wording
        "no backend can do this" to R.string.reason_no_backend,
    )

    fun localize(context: Context, message: String): String {
        if (message.isBlank()) return message
        val parts = message.split(" · ")
        return parts.mapIndexed { i, p -> if (i == 0) head(context, p) else detail(context, p) }.joinToString(" · ")
    }

    private fun head(context: Context, p: String): String {
        // "freed <bytes>" / "apps <n>" carry a value (cache rows)
        if (p.startsWith(CacheText.FREED + " ")) p.removePrefix(CacheText.FREED + " ").trim().toLongOrNull()?.let {
            return context.getString(R.string.reason_cache_freed, AppLocale.size(context, it))
        }
        if (p.startsWith("apps ")) p.removePrefix("apps ").trim().toIntOrNull()?.let { return context.getString(R.string.history_cache_apps, it) }
        for ((key, res) in table) if (p.startsWith(key, ignoreCase = true)) return context.getString(res)
        return p
    }

    private fun detail(context: Context, p: String): String = when {
        p == "app page recognised" -> context.getString(R.string.reason_page_recognised)
        p == "app name not on screen" -> context.getString(R.string.reason_name_missing)
        p.startsWith("screen ") -> context.getString(R.string.reason_screen) + " " + p.removePrefix("screen ")
        p.startsWith("texts: ") -> context.getString(R.string.reason_texts) + ": " + p.removePrefix("texts: ")
        else -> head(context, p)
    }
}

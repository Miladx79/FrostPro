package com.milad.frostpro.engine.a11y

import android.accessibilityservice.AccessibilityService
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.milad.frostpro.engine.R

/**
 * Full-screen cover shown while the accessibility automation works (an accessibility overlay needs no
 * "draw over other apps" permission). The automation clicks through accessibility actions, so the cover does not get in
 * its way, while it keeps the user from tapping into the Settings pages flashing underneath. Cancel stops after the
 * current app.
 */
class OverlayCover(private val service: AccessibilityService, private val onCancel: () -> Unit = {}) {
    @Volatile var cancelled = false
        private set

    private val wm = service.getSystemService(WindowManager::class.java)
    private var root: View? = null
    private var title: TextView? = null
    private var appLabel: TextView? = null
    private var count: TextView? = null
    private var icon: ImageView? = null
    private var bar: ProgressBar? = null
    private var spinner: ObjectAnimator? = null

    private fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, service.resources.displayMetrics).toInt()

    fun show() {
        val ctx = service
        val accent = Color.parseColor("#8FD3FF")
        val frame = FrameLayout(ctx).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Color.parseColor("#F2122045"), Color.parseColor("#F5070D1C")))
            isClickable = true // swallow touches
        }
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        val flake = ImageView(ctx).apply {
            setImageResource(R.drawable.frost_flake)
            imageTintList = ColorStateList.valueOf(accent)
            alpha = 0.95f
        }
        col.addView(flake, LinearLayout.LayoutParams(dp(84f), dp(84f)))
        spinner = ObjectAnimator.ofFloat(flake, View.ROTATION, 0f, 360f).apply {
            duration = 5200; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
            if (ValueAnimator.areAnimatorsEnabled()) start()
        }
        title = TextView(ctx).apply {
            text = ctx.getString(
                when (com.milad.frostpro.engine.RunControl.verb) {
                    com.milad.frostpro.engine.Progress.Verb.BOOST -> R.string.a11y_overlay_title_boost
                    com.milad.frostpro.engine.Progress.Verb.CLEAN_CACHE -> R.string.a11y_overlay_title_cache
                    else -> R.string.a11y_overlay_title
                },
            )
            setTextColor(Color.WHITE); textSize = 24f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            gravity = Gravity.CENTER
        }
        col.addView(title, lp(top = 24f))
        icon = ImageView(ctx)
        col.addView(icon, LinearLayout.LayoutParams(dp(52f), dp(52f)).apply { topMargin = dp(28f) })
        appLabel = TextView(ctx).apply {
            setTextColor(Color.parseColor("#E6EEF8")); textSize = 17f; gravity = Gravity.CENTER; maxLines = 1
        }
        col.addView(appLabel, lp(top = 10f))
        bar = ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000; progressTintList = ColorStateList.valueOf(accent)
            progressBackgroundTintList = ColorStateList.valueOf(Color.parseColor("#33FFFFFF"))
        }
        col.addView(bar, LinearLayout.LayoutParams(dp(240f), dp(8f)).apply { topMargin = dp(22f) })
        count = TextView(ctx).apply { setTextColor(Color.parseColor("#B8C7DC")); textSize = 14f; gravity = Gravity.CENTER }
        col.addView(count, lp(top = 10f))
        val hint = TextView(ctx).apply {
            text = ctx.getString(R.string.a11y_overlay_hint)
            setTextColor(Color.parseColor("#8FA3BF")); textSize = 13f; gravity = Gravity.CENTER
        }
        col.addView(hint, lp(top = 26f))
        val cancel = TextView(ctx).apply {
            text = ctx.getString(R.string.a11y_overlay_cancel)
            setTextColor(Color.WHITE); textSize = 15f; gravity = Gravity.CENTER
            setPadding(dp(28f), dp(12f), dp(28f), dp(12f))
            background = GradientDrawable().apply {
                cornerRadius = dp(28f).toFloat(); setColor(Color.parseColor("#26FFFFFF")); setStroke(dp(1f), Color.parseColor("#40FFFFFF"))
            }
            isClickable = true
            setOnClickListener {
                cancelled = true
                onCancel()
                text = ctx.getString(R.string.a11y_overlay_cancelling)
                alpha = 0.7f
            }
        }
        col.addView(cancel, lp(top = 30f))
        frame.addView(col, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            PixelFormat.TRANSLUCENT,
        )
        frame.alpha = 0f
        this.params = params
        wm.addView(frame, params)
        frame.animate().alpha(1f).setDuration(180).start()
        root = frame
    }

    private fun lp(top: Float) = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
        topMargin = dp(top); gravity = Gravity.CENTER_HORIZONTAL
    }

    /** Main thread. The icon is loaded by the caller off the main thread. */
    fun update(index: Int, total: Int, label: String, appIcon: android.graphics.drawable.Drawable?) {
        appLabel?.text = label
        // Locale digits (the service context follows the system language; FrostPro's own language may differ).
        val nf = java.text.NumberFormat.getInstance(service.resources.configuration.locales[0])
        count?.text = service.getString(R.string.a11y_overlay_count_text, nf.format(index + 1), nf.format(total))
        bar?.setProgress(((index.toFloat() / total.coerceAtLeast(1)) * 1000).toInt(), true)
        icon?.setImageDrawable(appIcon)
    }

    private var params: WindowManager.LayoutParams? = null

    /** Main thread. While true, touches (FrostPro's own tap gestures) go through the cover to the page below. */
    fun passThrough(on: Boolean) {
        val v = root ?: return
        val p = params ?: return
        p.flags = if (on) p.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE else p.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        runCatching { wm.updateViewLayout(v, p) }
    }

    fun dismiss() {
        spinner?.cancel()
        val v = root ?: return
        root = null
        runCatching { wm.removeView(v) }
    }
}

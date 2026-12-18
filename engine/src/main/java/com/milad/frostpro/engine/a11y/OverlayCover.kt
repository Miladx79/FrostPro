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
 * its way, while it keeps the user from tapping into the Settings pages flashing underneath. 2.0.2: every touch is
 * swallowed — a hand on the screen neither stops the run nor reaches a button below; Cancel must be held for 1 s
 * ([HOLD_MS]) and stops after the current app (or Cancel in the notification).
 */
class OverlayCover(private val service: AccessibilityService, private val onCancel: () -> Unit = {}) {
    companion object {
        /** 2.0.2: how long Cancel must be held. */
        const val HOLD_MS = 1_000L
    }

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
            // 2.0.2: every touch is swallowed and only noted (a finger on the screen); a touch never cancels the run
            @Suppress("ClickableViewAccessibility")
            setOnTouchListener { _, e -> noteTouch(e); true }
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
                    com.milad.frostpro.engine.Progress.Verb.STOP -> R.string.a11y_overlay_title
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
            text = ctx.getString(R.string.a11y_overlay_hint_hold)
            setTextColor(Color.parseColor("#8FA3BF")); textSize = 13f; gravity = Gravity.CENTER
        }
        col.addView(hint, lp(top = 26f))
        hintView = hint
        // 2.0.2: Cancel needs a deliberate press-and-hold of HOLD_MS (a fill runs across the button); a tap, a palm or a
        // brushing finger does nothing. The notification's Cancel stops the run too.
        val fill = GradientDrawable().apply { cornerRadius = dp(28f).toFloat(); setColor(Color.parseColor("#668FD3FF")) }
        val clip = android.graphics.drawable.ClipDrawable(fill, Gravity.START, android.graphics.drawable.ClipDrawable.HORIZONTAL)
        val base = GradientDrawable().apply {
            cornerRadius = dp(28f).toFloat(); setColor(Color.parseColor("#26FFFFFF")); setStroke(dp(1f), Color.parseColor("#40FFFFFF"))
        }
        val cancel = TextView(ctx).apply {
            text = ctx.getString(R.string.a11y_overlay_cancel_hold)
            setTextColor(Color.WHITE); textSize = 15f; gravity = Gravity.CENTER
            setPadding(dp(28f), dp(12f), dp(28f), dp(12f))
            background = android.graphics.drawable.LayerDrawable(arrayOf(base, clip))
            isClickable = true
            var holdAnim: ValueAnimator? = null
            // 2.0.2: the hold is timed by a Handler, not by the animator (with "animator duration scale" off in
            // developer options an animation ends at once, which would turn a tap into a cancel); the fill is only a
            // picture of the hold.
            val fire = Runnable {
                if (cancelled) return@Runnable
                cancelled = true
                onCancel()
                text = ctx.getString(R.string.a11y_overlay_cancelling)
                alpha = 0.7f
                clip.level = 10_000
            }
            fun release() { removeCallbacks(fire); holdAnim?.cancel(); if (!cancelled) clip.level = 0 }
            @Suppress("ClickableViewAccessibility")
            setOnTouchListener { v, e ->
                noteTouch(e, onCancelButton = true)
                if (cancelled) return@setOnTouchListener true
                when (e.actionMasked) {
                    android.view.MotionEvent.ACTION_DOWN -> {
                        release()
                        postDelayed(fire, HOLD_MS)
                        holdAnim = ValueAnimator.ofInt(0, 10_000).apply {
                            duration = HOLD_MS; interpolator = LinearInterpolator()
                            addUpdateListener { clip.level = it.animatedValue as Int }
                            start()
                        }
                    }
                    // a second finger, or sliding off the button, lets go
                    android.view.MotionEvent.ACTION_POINTER_DOWN -> release()
                    android.view.MotionEvent.ACTION_MOVE -> if (e.x < 0 || e.y < 0 || e.x > v.width || e.y > v.height) release()
                    android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> release()
                }
                true
            }
        }
        col.addView(cancel, lp(top = 30f))
        cancelView = cancel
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

    /** 2.0.2: a finger of the user is on the cover / a shield right now (FrostPro waits before opening the hole). */
    @Volatile var fingerDown = false
        private set
    private var hintView: TextView? = null
    private var lastHintFlash = 0L

    /** Main thread: notes a user touch (finger down / up) and, for a stray touch, flashes "hold Cancel to stop". */
    private fun noteTouch(e: android.view.MotionEvent, onCancelButton: Boolean = false) {
        when (e.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_POINTER_DOWN -> fingerDown = true
            android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> fingerDown = false
        }
        if (!onCancelButton && e.actionMasked == android.view.MotionEvent.ACTION_DOWN) {
            val now = android.os.SystemClock.uptimeMillis()
            if (now - lastHintFlash > 1_200) {
                lastHintFlash = now
                hintView?.let { h -> h.animate().cancel(); h.alpha = 0.3f; h.animate().alpha(1f).setDuration(450).start() }
            }
        }
    }

    private var cancelView: View? = null

    /** 2.0.2 (E2E): the cover's Cancel button centre on screen, or null. Main thread. */
    fun cancelCenter(): Pair<Int, Int>? = cancelView?.takeIf { it.isAttachedToWindow }?.let { c ->
        val loc = IntArray(2); c.getLocationOnScreen(loc)
        (loc[0] + c.width / 2) to (loc[1] + c.height / 2)
    }
    private val shields = ArrayList<View>()

    private fun screenSize(): Pair<Int, Int> {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            val b = wm.maximumWindowMetrics.bounds
            return b.width() to b.height()
        }
        val p = android.graphics.Point()
        @Suppress("DEPRECATION") wm.defaultDisplay.getRealSize(p)
        return p.x to p.y
    }

    /**
     * Main thread. 2.0.1: lets **one point** through for FrostPro's own tap gesture. Four opaque "shield" windows (same
     * dark colour as the cover) cover the whole screen except a tiny square around ([x], [y]); the cover itself becomes
     * invisible to input (window alpha 0 + not touchable) so it neither swallows nor obscures that tap. A finger of the
     * user during the gesture lands on a shield, never on the page below (1.3.1–2.0.0 made the whole cover
     * pass-through, so a tap meant for the cover's Cancel could reach the Settings sheet underneath). 2.0.2: the hole is
     * 2 × 2 px (the gesture is a single point), opened only when no finger of the user is on the screen ([fingerDown]) and
     * only for the ~0.2 s of the gesture; the shields never cancel the run.
     */
    fun openHole(x: Int, y: Int, half: Int = 1) {
        val v = root ?: return
        val p = params ?: return
        removeShields()
        val (w, h) = screenSize()
        val hole = android.graphics.Rect(x - half, y - half, x + half, y + half)
        val rects = listOf(
            android.graphics.Rect(0, 0, w, hole.top), android.graphics.Rect(0, hole.bottom, w, h),
            android.graphics.Rect(0, hole.top, hole.left, hole.bottom), android.graphics.Rect(hole.right, hole.top, w, hole.bottom),
        )
        for (r in rects) {
            if (r.isEmpty) continue
            val shield = View(service).apply {
                setBackgroundColor(Color.parseColor("#F40C1630"))
                @Suppress("ClickableViewAccessibility")
                setOnTouchListener { _, e -> noteTouch(e); true } // swallow every touch; never cancels
            }
            val sp = WindowManager.LayoutParams(
                r.width(), r.height(), WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                this.x = r.left; this.y = r.top
                if (android.os.Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                if (android.os.Build.VERSION.SDK_INT >= 30) setFitInsetsTypes(0)
            }
            if (runCatching { wm.addView(shield, sp) }.isSuccess) shields += shield
        }
        p.flags = p.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        p.alpha = 0f
        runCatching { wm.updateViewLayout(v, p) }
    }

    /** Main thread. Undoes [openHole]: the cover is visible and touchable again first, then the shields go. */
    fun closeHole() {
        val v = root
        val p = params
        if (v != null && p != null) {
            p.flags = p.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
            p.alpha = 1f
            runCatching { wm.updateViewLayout(v, p) }
        }
        removeShields()
    }

    private fun removeShields() {
        for (s in shields) runCatching { wm.removeView(s) }
        shields.clear()
    }

    fun dismiss() {
        removeShields()
        spinner?.cancel()
        val v = root ?: return
        root = null
        runCatching { wm.removeView(v) }
    }
}

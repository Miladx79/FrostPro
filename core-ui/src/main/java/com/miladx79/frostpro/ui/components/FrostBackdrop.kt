package com.miladx79.frostpro.ui.components

import android.provider.Settings
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.miladx79.frostpro.ui.theme.LocalFrostAppearance
import com.miladx79.frostpro.ui.theme.LocalFrostExtras
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** One shared clock, so the backdrop continues where it was when screens change. */
private object FrostClock {
    val t = mutableFloatStateOf(12f)
    var last = 0L
}

private class Flake(val x: Float, val speed: Float, val size: Float, val sway: Float, val phase: Float, val crystal: Boolean, val spin: Float)

private val FLAKES: List<Flake> = run {
    // Deterministic pseudo-random field (no Random at runtime → identical look on every launch).
    var seed = 0x2F6A1D
    fun rnd(): Float { seed = (seed * 1103515245 + 12345) and 0x7fffffff; return (seed % 10_000) / 10_000f }
    List(22) { i ->
        Flake(
            x = rnd(), speed = 0.010f + rnd() * 0.018f, size = 0.004f + rnd() * 0.010f,
            sway = 0.01f + rnd() * 0.03f, phase = rnd() * 6.28f, crystal = i % 4 == 0, spin = (rnd() - 0.5f) * 30f,
        )
    }
}

/**
 * FrostPro's ambient backdrop (original): two slow aurora glows near the top and a light snowfall of soft dots with a
 * few six-armed crystals. Draw-phase only (nothing recomposes), ~30 fps, runs only while resumed, still when Android's
 * "Remove animations" is on or motion is set to calm, and off with Settings → Appearance → Frost backdrop.
 */
@Composable
fun FrostBackdrop(modifier: Modifier = Modifier, intensity: Float = 1f) {
    val appearance = LocalFrostAppearance.current
    val extras = LocalFrostExtras.current
    val c = MaterialTheme.colorScheme
    val context = LocalContext.current
    val systemStill = remember(context) {
        runCatching { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) }.getOrDefault(1f) == 0f
    }
    val still = systemStill || appearance.calm
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(still, lifecycle) {
        if (still) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                withFrameNanos { now ->
                    if (FrostClock.last == 0L || now < FrostClock.last) { FrostClock.last = now; return@withFrameNanos }
                    val dt = (now - FrostClock.last) / 1_000_000_000f
                    if (dt >= 1f / 31f) { FrostClock.t.floatValue += min(dt, 0.1f); FrostClock.last = now }
                }
            }
        }
    }
    val glow1 = extras.glow
    val glow2 = extras.glow2 ?: lerp(c.tertiary, c.primary, 0.3f).copy(alpha = extras.glow.alpha * 0.8f)
    val flakeColor = lerp(c.primary, c.onBackground, if (extras.isDark) 0.55f else 0.35f)
    val flakeAlpha = (if (extras.isDark) 0.16f else 0.11f) * intensity
    val showFlakes = appearance.backdrop
    Spacer(
        modifier.fillMaxSize().drawBehind {
            val t = FrostClock.t.floatValue
            val w = size.width; val h = size.height
            val unit = min(w, h)
            // aurora glows
            val a1 = Offset(w * (0.25f + 0.08f * sin(t / 9f)), h * (0.06f + 0.03f * cos(t / 11f)))
            drawCircle(Brush.radialGradient(listOf(glow1, Color.Transparent), center = a1, radius = unit * 0.85f), radius = unit * 0.85f, center = a1)
            val a2 = Offset(w * (0.82f + 0.06f * cos(t / 13f)), h * (0.18f + 0.04f * sin(t / 10f)))
            drawCircle(Brush.radialGradient(listOf(glow2, Color.Transparent), center = a2, radius = unit * 0.7f), radius = unit * 0.7f, center = a2)
            if (!showFlakes) return@drawBehind
            for (f in FLAKES) {
                val y = ((f.phase / 6.28f + t * f.speed) % 1.2f) - 0.1f
                val x = f.x + f.sway * sin(t * 0.4f + f.phase)
                val center = Offset(x * w, y * h)
                val r = f.size * unit
                // fade out towards the bottom so lists stay clean
                val fade = (1f - y).coerceIn(0f, 1f)
                val alpha = flakeAlpha * (0.35f + 0.65f * fade)
                if (f.crystal) drawCrystal(center, r * 2.2f, flakeColor.copy(alpha = alpha), t * f.spin)
                else drawCircle(flakeColor.copy(alpha = alpha), radius = r, center = center)
            }
        },
    )
}

private fun DrawScope.drawCrystal(center: Offset, radius: Float, color: Color, angle: Float) {
    rotate(angle, center) {
        val stroke = radius * 0.16f
        for (k in 0 until 6) {
            val a = (k * PI / 3).toFloat()
            val end = Offset(center.x + cos(a) * radius, center.y + sin(a) * radius)
            drawLine(color, center, end, strokeWidth = stroke, cap = StrokeCap.Round)
            // small side barbs
            val mid = Offset(center.x + cos(a) * radius * 0.55f, center.y + sin(a) * radius * 0.55f)
            for (s in listOf(-1f, 1f)) {
                val b = a + s * 0.7f
                drawLine(color, mid, Offset(mid.x + cos(b) * radius * 0.3f, mid.y + sin(b) * radius * 0.3f), strokeWidth = stroke * 0.8f, cap = StrokeCap.Round)
            }
        }
    }
}

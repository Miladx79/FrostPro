package com.milad.frostpro.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.milad.frostpro.ui.R
import com.milad.frostpro.ui.color.Hct
import com.milad.frostpro.ui.color.TonalPalette

/*
 * FrostPro 2 theme: calm, light-first Material 3. One accent colour (or the wallpaper's on Android 12+); neutral
 * surfaces with a faint tint of it. Tonal palettes come from the Material Color Utilities port in ui/color
 * (Apache-2.0, © Google). Text colours are the Material roles, which keep WCAG AA contrast on their surfaces.
 */

/** The accent colours offered in Settings → Appearance. */
enum class Accent(val id: String, val seed: Long) {
    ICE("yakh", 0xFF2F6FED),
    TEAL("teal", 0xFF00897B),
    VIOLET("violet", 0xFF6750A4),
    ROSE("rose", 0xFFC2416B),
    AMBER("amber", 0xFFB26A00),
    GRAPHITE("graphite", 0xFF5B6472);

    companion object { fun of(id: String?) = entries.firstOrNull { it.id == id } ?: ICE }
}

enum class ThemeMode { SYSTEM, LIGHT, DARK }

@Immutable
data class FrostAppearance(
    val mode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val accent: Accent = Accent.ICE,
)

@Immutable
data class FrostExtras(val isDark: Boolean, val success: Color, val onSuccessContainer: Color, val successContainer: Color)

val LocalFrostExtras = staticCompositionLocalOf { FrostExtras(false, Color(0xFF1B7F4B), Color(0xFF002111), Color(0xFFC9F2D7)) }

private fun schemeFrom(seed: Long, dark: Boolean): ColorScheme {
    val hct = Hct.fromInt(seed.toInt())
    val p = TonalPalette.fromHueAndChroma(hct.hue, maxOf(hct.chroma, 48.0))
    val s = TonalPalette.fromHueAndChroma(hct.hue, 16.0)
    val t = TonalPalette.fromHueAndChroma((hct.hue + 60.0) % 360.0, 24.0)
    val n = TonalPalette.fromHueAndChroma(hct.hue, 4.0)
    val nv = TonalPalette.fromHueAndChroma(hct.hue, 8.0)
    fun c(pal: TonalPalette, tone: Int) = Color(pal.tone(tone))
    return if (!dark) lightColorScheme(
        primary = c(p, 40), onPrimary = c(p, 100), primaryContainer = c(p, 90), onPrimaryContainer = c(p, 10),
        inversePrimary = c(p, 80),
        secondary = c(s, 40), onSecondary = c(s, 100), secondaryContainer = c(s, 90), onSecondaryContainer = c(s, 10),
        tertiary = c(t, 40), onTertiary = c(t, 100), tertiaryContainer = c(t, 90), onTertiaryContainer = c(t, 10),
        background = c(n, 98), onBackground = c(n, 10), surface = c(n, 98), onSurface = c(n, 10),
        surfaceVariant = c(nv, 90), onSurfaceVariant = c(nv, 30), surfaceTint = c(p, 40),
        inverseSurface = c(n, 20), inverseOnSurface = c(n, 95),
        outline = c(nv, 50), outlineVariant = c(nv, 80),
        surfaceBright = c(n, 98), surfaceDim = c(n, 87),
        surfaceContainerLowest = c(n, 100), surfaceContainerLow = c(n, 96), surfaceContainer = c(n, 94),
        surfaceContainerHigh = c(n, 92), surfaceContainerHighest = c(n, 90),
        error = Color(0xFFBA1A1A), onError = Color.White, errorContainer = Color(0xFFFFDAD6), onErrorContainer = Color(0xFF410002),
    ) else darkColorScheme(
        primary = c(p, 80), onPrimary = c(p, 20), primaryContainer = c(p, 30), onPrimaryContainer = c(p, 90),
        inversePrimary = c(p, 40),
        secondary = c(s, 80), onSecondary = c(s, 20), secondaryContainer = c(s, 30), onSecondaryContainer = c(s, 90),
        tertiary = c(t, 80), onTertiary = c(t, 20), tertiaryContainer = c(t, 30), onTertiaryContainer = c(t, 90),
        background = c(n, 6), onBackground = c(n, 90), surface = c(n, 6), onSurface = c(n, 90),
        surfaceVariant = c(nv, 30), onSurfaceVariant = c(nv, 80), surfaceTint = c(p, 80),
        inverseSurface = c(n, 90), inverseOnSurface = c(n, 20),
        outline = c(nv, 60), outlineVariant = c(nv, 30),
        surfaceBright = c(n, 24), surfaceDim = c(n, 6),
        surfaceContainerLowest = c(n, 4), surfaceContainerLow = c(n, 10), surfaceContainer = c(n, 12),
        surfaceContainerHigh = c(n, 17), surfaceContainerHighest = c(n, 22),
        error = Color(0xFFFFB4AB), onError = Color(0xFF690005), errorContainer = Color(0xFF93000A), onErrorContainer = Color(0xFFFFDAD6),
    )
}

val Vazirmatn = FontFamily(
    Font(R.font.vazirmatn_regular, FontWeight.Normal),
    Font(R.font.vazirmatn_medium, FontWeight.Medium),
    Font(R.font.vazirmatn_semibold, FontWeight.SemiBold),
    Font(R.font.vazirmatn_bold, FontWeight.Bold),
    Font(R.font.vazirmatn_extrabold, FontWeight.ExtraBold),
)

private fun TextStyle.vaz(weight: FontWeight, lineHeightScale: Float = 1.12f) = copy(
    fontFamily = Vazirmatn,
    fontWeight = weight,
    letterSpacing = 0.em,
    lineHeight = lineHeight * lineHeightScale,
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)

private val Base = Typography()

val FrostTypography = Typography(
    displayLarge = Base.displayLarge.vaz(FontWeight.Bold, 1.05f),
    displayMedium = Base.displayMedium.vaz(FontWeight.Bold, 1.05f),
    displaySmall = Base.displaySmall.vaz(FontWeight.Bold, 1.05f),
    headlineLarge = Base.headlineLarge.vaz(FontWeight.Bold),
    headlineMedium = Base.headlineMedium.vaz(FontWeight.Bold),
    headlineSmall = Base.headlineSmall.vaz(FontWeight.SemiBold),
    titleLarge = Base.titleLarge.vaz(FontWeight.SemiBold),
    titleMedium = Base.titleMedium.vaz(FontWeight.SemiBold),
    titleSmall = Base.titleSmall.vaz(FontWeight.Medium),
    bodyLarge = Base.bodyLarge.vaz(FontWeight.Normal, 1.2f),
    bodyMedium = Base.bodyMedium.vaz(FontWeight.Normal, 1.2f),
    bodySmall = Base.bodySmall.vaz(FontWeight.Normal, 1.2f),
    labelLarge = Base.labelLarge.vaz(FontWeight.Medium),
    labelMedium = Base.labelMedium.vaz(FontWeight.Medium),
    labelSmall = Base.labelSmall.vaz(FontWeight.Medium),
)

val FrostShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun FrostTheme(appearance: FrostAppearance = FrostAppearance(), content: @Composable () -> Unit) {
    val dark = when (appearance.mode) { ThemeMode.LIGHT -> false; ThemeMode.DARK -> true; ThemeMode.SYSTEM -> isSystemInDarkTheme() }
    val ctx = LocalContext.current
    val scheme = remember(dark, appearance.dynamicColor, appearance.accent) {
        if (appearance.dynamicColor && Build.VERSION.SDK_INT >= 31) {
            if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        } else schemeFrom(appearance.accent.seed, dark)
    }
    val extras = if (dark) FrostExtras(true, Color(0xFF7DDBA2), Color(0xFFC9F2D7), Color(0xFF0F5132))
        else FrostExtras(false, Color(0xFF1B7F4B), Color(0xFF002111), Color(0xFFC9F2D7))
    MaterialTheme(colorScheme = scheme, typography = FrostTypography, shapes = FrostShapes) {
        CompositionLocalProvider(LocalFrostExtras provides extras, LocalContentColor provides scheme.onBackground, content = content)
    }
}

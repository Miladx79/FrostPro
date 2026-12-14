package com.miladx79.frostpro.ui.theme

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.miladx79.frostpro.ui.R
import com.miladx79.frostpro.ui.kit.ThemeKit

/*
 * FrostPro theme system. Adapted from the author's own Mi Cloner theme (brand palette + seed presets + dynamic colour,
 * light / dark / pure black, contrast levels, Vazirmatn, animated scheme changes). Tonal palettes come from the
 * Material Color Utilities port in ui/color (Apache-2.0, © Google).
 */

/** Brand palette "Yakh" (ice): cobalt, glacier teal, polar night and a warm ember accent for badges. */
object Brand {
    val Cobalt = Color(0xFF2459D1)
    val CobaltDeep = Color(0xFF16367F)
    val Glacier = Color(0xFF0EA5B7)
    val Aurora = Color(0xFF7C6CFF)
    val Ember = Color(0xFFFFB547)
    val Frost = Color(0xFFF4F8FD)
    val PolarNight = Color(0xFF0B1220)
}

private val LightScheme = lightColorScheme(
    primary = Brand.Cobalt, onPrimary = Color.White,
    primaryContainer = Color(0xFFDBE4FF), onPrimaryContainer = Color(0xFF001A4D),
    inversePrimary = Color(0xFFB2C6FF),
    secondary = Color(0xFF54607A), onSecondary = Color.White,
    secondaryContainer = Color(0xFFD8E2F8), onSecondaryContainer = Color(0xFF111C33),
    tertiary = Color(0xFF00687A), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFA6EEFF), onTertiaryContainer = Color(0xFF001F26),
    background = Brand.Frost, onBackground = Color(0xFF151B26),
    surface = Brand.Frost, onSurface = Color(0xFF151B26),
    surfaceVariant = Color(0xFFDEE5F1), onSurfaceVariant = Color(0xFF434A57),
    surfaceTint = Brand.Cobalt,
    surfaceBright = Color(0xFFFAFCFF), surfaceDim = Color(0xFFD5DCE7),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFEEF3FA),
    surfaceContainer = Color(0xFFE8EEF7), surfaceContainerHigh = Color(0xFFE2E9F3),
    surfaceContainerHighest = Color(0xFFDCE3EE),
    outline = Color(0xFF737A88), outlineVariant = Color(0xFFC3CAD7),
    error = Color(0xFFBA1A1A), onError = Color.White,
    errorContainer = Color(0xFFFFDAD6), onErrorContainer = Color(0xFF410002),
    inverseSurface = Color(0xFF2A303C), inverseOnSurface = Color(0xFFEEF1F8),
)

private val DarkScheme = darkColorScheme(
    primary = Color(0xFFB2C6FF), onPrimary = Color(0xFF002B76),
    primaryContainer = Color(0xFF1F48B0), onPrimaryContainer = Color(0xFFDBE4FF),
    inversePrimary = Brand.Cobalt,
    secondary = Color(0xFFBCC6DD), onSecondary = Color(0xFF263143),
    secondaryContainer = Color(0xFF3C475B), onSecondaryContainer = Color(0xFFD8E2F8),
    tertiary = Color(0xFF5DD5EC), onTertiary = Color(0xFF003641),
    tertiaryContainer = Color(0xFF004E5C), onTertiaryContainer = Color(0xFFA6EEFF),
    background = Brand.PolarNight, onBackground = Color(0xFFE0E5EF),
    surface = Brand.PolarNight, onSurface = Color(0xFFE0E5EF),
    surfaceVariant = Color(0xFF424959), onSurfaceVariant = Color(0xFFC3CAD7),
    surfaceTint = Color(0xFFB2C6FF),
    surfaceBright = Color(0xFF323D52), surfaceDim = Brand.PolarNight,
    surfaceContainerLowest = Color(0xFF070C17), surfaceContainerLow = Color(0xFF121A2A),
    surfaceContainer = Color(0xFF162031), surfaceContainerHigh = Color(0xFF1F2A3D),
    surfaceContainerHighest = Color(0xFF2A3549),
    outline = Color(0xFF8C93A3), outlineVariant = Color(0xFF424959),
    error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A), onErrorContainer = Color(0xFFFFDAD6),
    inverseSurface = Color(0xFFE0E5EF), inverseOnSurface = Color(0xFF2A303C),
)

private fun ColorScheme.amoled() = copy(
    background = Color.Black, surface = Color.Black, surfaceDim = Color.Black,
    surfaceContainerLowest = Color.Black, surfaceContainerLow = Color(0xFF090C13),
    surfaceContainer = Color(0xFF0F131D), surfaceContainerHigh = Color(0xFF161B28),
    surfaceContainerHighest = Color(0xFF1F2536),
)

val Vazirmatn = FontFamily(
    Font(R.font.vazirmatn_regular, FontWeight.Normal),
    Font(R.font.vazirmatn_medium, FontWeight.Medium),
    Font(R.font.vazirmatn_semibold, FontWeight.SemiBold),
    Font(R.font.vazirmatn_bold, FontWeight.Bold),
    Font(R.font.vazirmatn_extrabold, FontWeight.ExtraBold),
)

private fun TextStyle.vaz(weight: FontWeight, lineHeightScale: Float = 1.12f, family: FontFamily = Vazirmatn) = copy(
    fontFamily = family,
    fontWeight = weight,
    letterSpacing = 0.em,
    lineHeight = lineHeight * lineHeightScale,
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)

private val Base = Typography()

private fun typographyFor(family: FontFamily) = Typography(
    displayLarge = Base.displayLarge.vaz(FontWeight.ExtraBold, 1.05f, family),
    displayMedium = Base.displayMedium.vaz(FontWeight.ExtraBold, 1.05f, family),
    displaySmall = Base.displaySmall.vaz(FontWeight.Bold, 1.05f, family),
    headlineLarge = Base.headlineLarge.vaz(FontWeight.ExtraBold, family = family),
    headlineMedium = Base.headlineMedium.vaz(FontWeight.Bold, family = family),
    headlineSmall = Base.headlineSmall.vaz(FontWeight.Bold, family = family),
    titleLarge = Base.titleLarge.vaz(FontWeight.Bold, family = family),
    titleMedium = Base.titleMedium.vaz(FontWeight.SemiBold, family = family),
    titleSmall = Base.titleSmall.vaz(FontWeight.SemiBold, family = family),
    bodyLarge = Base.bodyLarge.vaz(FontWeight.Normal, 1.15f, family),
    bodyMedium = Base.bodyMedium.vaz(FontWeight.Normal, 1.15f, family),
    bodySmall = Base.bodySmall.vaz(FontWeight.Normal, 1.15f, family),
    labelLarge = Base.labelLarge.vaz(FontWeight.Medium, family = family),
    labelMedium = Base.labelMedium.vaz(FontWeight.Medium, family = family),
    labelSmall = Base.labelSmall.vaz(FontWeight.Medium, family = family),
)

val FrostTypography = typographyFor(Vazirmatn)
private val SystemTypography by lazy { typographyFor(FontFamily.Default) }

fun typographyOf(font: String): Typography = if (font == "system") SystemTypography else FrostTypography

fun shapesFor(corners: Float): Shapes = Shapes(
    extraSmall = RoundedCornerShape((8 * corners).dp), small = RoundedCornerShape((12 * corners).dp),
    medium = RoundedCornerShape((20 * corners).dp), large = RoundedCornerShape((28 * corners).dp),
    extraLarge = RoundedCornerShape((36 * corners).dp),
)

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Everything the user can pick in Settings → Appearance. */
@Immutable
data class FrostAppearance(
    val mode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val amoled: Boolean = false,
    val themeId: String = "yakh",
    /** "system" / "standard" / "medium" / "high" */
    val contrast: String = "system",
    /** "expressive" / "standard" (calm) */
    val motion: String = "expressive",
    /** "vazirmatn" / "system" */
    val font: String = "vazirmatn",
    val textScale: Float = 1f,
    /** "round" / "soft" / "sharp" */
    val corners: String = "round",
    /** "comfortable" / "compact" / "roomy" */
    val density: String = "comfortable",
    /** drifting frost crystals behind the main screens */
    val backdrop: Boolean = true,
    /** "grid" / "list" */
    val appsLayout: String = "list",
) {
    val cornerScale: Float get() = when (corners) { "soft" -> 0.62f; "sharp" -> 0.32f; else -> 1f }
    val space: Float get() = when (density) { "compact" -> 0.8f; "roomy" -> 1.2f; else -> 1f }
    val calm: Boolean get() = motion == "standard"
}

@Immutable
data class FrostExtras(
    val ember: Color,
    val isDark: Boolean,
    val glow: Color,
    val glow2: Color? = null,
    val themeId: String = "yakh",
)

val LocalFrostExtras = staticCompositionLocalOf { FrostExtras(Brand.Ember, false, Brand.Cobalt.copy(alpha = 0.12f)) }
val LocalFrostAppearance = staticCompositionLocalOf { FrostAppearance() }

/** Spacing scaled by the density setting. */
@Composable
fun sp(base: Dp): Dp = base * LocalFrostAppearance.current.space

/** Corner radius scaled by the corner setting. */
@Composable
fun r(base: Dp): Dp = base * LocalFrostAppearance.current.cornerScale

fun contrastLevelOf(mode: String, system: Float): Double = when (mode) {
    "standard" -> 0.0
    "medium" -> 0.5
    "high" -> 1.0
    else -> when { system >= 0.75f -> 1.0; system >= 0.25f -> 0.5; else -> 0.0 }
}

@Composable
fun rememberSystemContrast(): Float = if (Build.VERSION.SDK_INT >= 34) systemContrast34() else 0f

@androidx.annotation.RequiresApi(34)
@Composable
private fun systemContrast34(): Float {
    val ctx = LocalContext.current
    val ui = remember(ctx) { ctx.getSystemService(android.app.UiModeManager::class.java) }
    var value by remember { mutableFloatStateOf(runCatching { ui?.contrast ?: 0f }.getOrDefault(0f)) }
    DisposableEffect(ui) {
        val listener = android.app.UiModeManager.ContrastChangeListener { value = it }
        runCatching { ui?.addContrastChangeListener(ctx.mainExecutor, listener) }
        onDispose { runCatching { ui?.removeContrastChangeListener(listener) } }
    }
    return value
}

fun ColorScheme.toRoles(): Map<String, Int> = mapOf(
    "primary" to primary.toArgb(), "onPrimary" to onPrimary.toArgb(), "primaryContainer" to primaryContainer.toArgb(),
    "onPrimaryContainer" to onPrimaryContainer.toArgb(), "inversePrimary" to inversePrimary.toArgb(),
    "secondary" to secondary.toArgb(), "onSecondary" to onSecondary.toArgb(), "secondaryContainer" to secondaryContainer.toArgb(),
    "onSecondaryContainer" to onSecondaryContainer.toArgb(),
    "tertiary" to tertiary.toArgb(), "onTertiary" to onTertiary.toArgb(), "tertiaryContainer" to tertiaryContainer.toArgb(),
    "onTertiaryContainer" to onTertiaryContainer.toArgb(),
    "background" to background.toArgb(), "onBackground" to onBackground.toArgb(), "surface" to surface.toArgb(), "onSurface" to onSurface.toArgb(),
    "surfaceVariant" to surfaceVariant.toArgb(), "onSurfaceVariant" to onSurfaceVariant.toArgb(), "surfaceTint" to surfaceTint.toArgb(),
    "inverseSurface" to inverseSurface.toArgb(), "inverseOnSurface" to inverseOnSurface.toArgb(),
    "error" to error.toArgb(), "onError" to onError.toArgb(), "errorContainer" to errorContainer.toArgb(), "onErrorContainer" to onErrorContainer.toArgb(),
    "outline" to outline.toArgb(), "outlineVariant" to outlineVariant.toArgb(), "scrim" to scrim.toArgb(),
    "surfaceBright" to surfaceBright.toArgb(), "surfaceDim" to surfaceDim.toArgb(),
    "surfaceContainerLowest" to surfaceContainerLowest.toArgb(), "surfaceContainerLow" to surfaceContainerLow.toArgb(),
    "surfaceContainer" to surfaceContainer.toArgb(), "surfaceContainerHigh" to surfaceContainerHigh.toArgb(),
    "surfaceContainerHighest" to surfaceContainerHighest.toArgb(),
)

fun schemeFrom(m: Map<String, Int>, dark: Boolean, base: ColorScheme = if (dark) darkColorScheme() else lightColorScheme()): ColorScheme {
    fun c(k: String) = Color(m.getValue(k))
    return base.copy(
        primary = c("primary"), onPrimary = c("onPrimary"), primaryContainer = c("primaryContainer"), onPrimaryContainer = c("onPrimaryContainer"),
        inversePrimary = c("inversePrimary"),
        secondary = c("secondary"), onSecondary = c("onSecondary"), secondaryContainer = c("secondaryContainer"), onSecondaryContainer = c("onSecondaryContainer"),
        tertiary = c("tertiary"), onTertiary = c("onTertiary"), tertiaryContainer = c("tertiaryContainer"), onTertiaryContainer = c("onTertiaryContainer"),
        background = c("background"), onBackground = c("onBackground"), surface = c("surface"), onSurface = c("onSurface"),
        surfaceVariant = c("surfaceVariant"), onSurfaceVariant = c("onSurfaceVariant"), surfaceTint = c("surfaceTint"),
        inverseSurface = c("inverseSurface"), inverseOnSurface = c("inverseOnSurface"),
        error = c("error"), onError = c("onError"), errorContainer = c("errorContainer"), onErrorContainer = c("onErrorContainer"),
        outline = c("outline"), outlineVariant = c("outlineVariant"), scrim = c("scrim"),
        surfaceBright = c("surfaceBright"), surfaceDim = c("surfaceDim"),
        surfaceContainerLowest = c("surfaceContainerLowest"), surfaceContainerLow = c("surfaceContainerLow"), surfaceContainer = c("surfaceContainer"),
        surfaceContainerHigh = c("surfaceContainerHigh"), surfaceContainerHighest = c("surfaceContainerHighest"),
    )
}

/** The hand-tuned brand palette, also used by theme previews. */
fun brandScheme(dark: Boolean): ColorScheme = if (dark) DarkScheme else LightScheme

fun resolveTheme(id: String): ThemeKit.Spec = ThemeKit.preset(id) ?: ThemeKit.PRESETS.first()

/** A preset (or the brand palette) in light or dark, without dynamic colour or contrast. Used by the preset tiles. */
fun presetScheme(id: String, dark: Boolean): ColorScheme {
    val spec = resolveTheme(id)
    return if (spec.id == "yakh") brandScheme(dark) else schemeFrom(ThemeKit.scheme(spec, dark), dark)
}

@Composable
private fun animate(c: Color, label: String): Color =
    animateColorAsState(c, tween(300, easing = FastOutSlowInEasing), label = label).value

/** Every role eases to the new theme, so switching presets or dark mode never flashes. */
@Composable
private fun animated(t: ColorScheme): ColorScheme = t.copy(
    primary = animate(t.primary, "p"), onPrimary = animate(t.onPrimary, "op"), primaryContainer = animate(t.primaryContainer, "pc"),
    onPrimaryContainer = animate(t.onPrimaryContainer, "opc"), inversePrimary = animate(t.inversePrimary, "ip"),
    secondary = animate(t.secondary, "s"), onSecondary = animate(t.onSecondary, "os"), secondaryContainer = animate(t.secondaryContainer, "sc"),
    onSecondaryContainer = animate(t.onSecondaryContainer, "osc"),
    tertiary = animate(t.tertiary, "t"), onTertiary = animate(t.onTertiary, "ot"), tertiaryContainer = animate(t.tertiaryContainer, "tc"),
    onTertiaryContainer = animate(t.onTertiaryContainer, "otc"),
    background = animate(t.background, "bg"), onBackground = animate(t.onBackground, "obg"), surface = animate(t.surface, "su"),
    onSurface = animate(t.onSurface, "osu"), surfaceVariant = animate(t.surfaceVariant, "sv"), onSurfaceVariant = animate(t.onSurfaceVariant, "osv"),
    surfaceTint = animate(t.surfaceTint, "st"), outline = animate(t.outline, "ol"), outlineVariant = animate(t.outlineVariant, "olv"),
    surfaceBright = animate(t.surfaceBright, "sb"), surfaceDim = animate(t.surfaceDim, "sd"),
    surfaceContainerLowest = animate(t.surfaceContainerLowest, "c0"), surfaceContainerLow = animate(t.surfaceContainerLow, "c1"),
    surfaceContainer = animate(t.surfaceContainer, "c2"), surfaceContainerHigh = animate(t.surfaceContainerHigh, "c3"),
    surfaceContainerHighest = animate(t.surfaceContainerHighest, "c4"),
    inverseSurface = animate(t.inverseSurface, "is"), inverseOnSurface = animate(t.inverseOnSurface, "ios"),
    error = animate(t.error, "e"), errorContainer = animate(t.errorContainer, "ec"),
)

@Composable
fun frostColorScheme(a: FrostAppearance, dark: Boolean, contrast: Double): ColorScheme {
    val ctx = LocalContext.current
    val config = LocalConfiguration.current
    val spec = remember(a.themeId) { resolveTheme(a.themeId) }
    val dynamic = a.dynamicColor && Build.VERSION.SDK_INT >= 31
    return remember(spec, dark, dynamic, a.amoled, contrast, config) {
        val base = if (dynamic && Build.VERSION.SDK_INT >= 31) {
            if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        } else if (spec.id != "yakh") schemeFrom(ThemeKit.scheme(spec, dark), dark)
        else if (dark) DarkScheme else LightScheme
        val boosted = if (contrast > 0.0) schemeFrom(ThemeKit.withContrast(base.toRoles(), contrast), dark, base) else base
        if (dark && a.amoled) boosted.amoled() else boosted
    }
}

@Composable
fun isDarkFor(mode: ThemeMode): Boolean = when (mode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FrostTheme(appearance: FrostAppearance = FrostAppearance(), content: @Composable () -> Unit) {
    val dark = isDarkFor(appearance.mode)
    val spec = remember(appearance.themeId) { resolveTheme(appearance.themeId) }
    val custom = spec.id != "yakh"
    val kit = remember(spec, dark) { ThemeKit.scheme(spec, dark) }
    val systemContrast = rememberSystemContrast()
    val followsSystem = appearance.contrast == "system"
    val contrast = if (followsSystem && appearance.dynamicColor && Build.VERSION.SDK_INT >= 34) 0.0
        else contrastLevelOf(appearance.contrast, systemContrast)
    val scheme = frostColorScheme(appearance, dark, contrast)
    val glowStrength = spec.glow
    val glowBase = if (!appearance.dynamicColor) Color(kit.getValue("glow")) else (if (dark) scheme.tertiary else scheme.primary)
    val extras = FrostExtras(
        ember = if (custom) Color(kit.getValue("accent")) else Brand.Ember,
        isDark = dark,
        glow = glowBase.copy(alpha = (if (dark) 0.16f else 0.12f) * (glowStrength / 0.6f).coerceIn(0f, 1.6f)),
        glow2 = if (spec.aurora && !appearance.dynamicColor) Color(kit.getValue("glow2")).copy(alpha = if (dark) 0.14f else 0.10f) else null,
        themeId = spec.id,
    )
    val density = LocalDensity.current
    val scaled = Density(density.density, density.fontScale * appearance.textScale.coerceIn(0.85f, 1.4f))
    CompositionLocalProvider(
        LocalFrostExtras provides extras,
        LocalFrostAppearance provides appearance,
        LocalDensity provides scaled,
    ) {
        MaterialExpressiveTheme(
            colorScheme = animated(scheme),
            motionScheme = if (appearance.calm) MotionScheme.standard() else MotionScheme.expressive(),
            shapes = shapesFor(spec.corners * appearance.cornerScale),
            typography = typographyOf(appearance.font),
        ) {
            // Root content colour: without this, Text/Icon outside a Surface fall back to
            // LocalContentColor's default (black) and headlines vanish in dark theme.
            CompositionLocalProvider(
                LocalContentColor provides MaterialTheme.colorScheme.onBackground,
                content = content,
            )
        }
    }
}

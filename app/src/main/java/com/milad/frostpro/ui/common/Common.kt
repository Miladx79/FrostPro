package com.milad.frostpro.ui.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.milad.frostpro.FrostApp
import com.milad.frostpro.R
import com.milad.frostpro.engine.BackendId
import com.milad.frostpro.engine.Level
import com.milad.frostpro.engine.Method
import com.milad.frostpro.ui.components.CircleIconButton
import com.milad.frostpro.ui.components.pressScale
import com.milad.frostpro.ui.theme.LocalFrostExtras

val LocalApp = staticCompositionLocalOf<FrostApp> { error("FrostApp not provided") }

/** Real app icon, rendered once at display size and cached; greyed when [grey]. */
@Composable
fun AppIcon(pkg: String, size: Dp, modifier: Modifier = Modifier, grey: Boolean = false) {
    val app = LocalApp.current
    val px = with(LocalDensity.current) { size.roundToPx() }
    val bmp by produceState(app.apps.cachedIcon(pkg, px, grey)?.asImageBitmap(), pkg, px, grey) {
        if (value == null) value = app.apps.icon(pkg, px, grey)?.asImageBitmap()
    }
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        val b = bmp
        if (b == null) Box(Modifier.size(size * 0.84f).clip(RoundedCornerShape(size * 0.3f)).background(MaterialTheme.colorScheme.surfaceContainerHighest))
        else Image(b, null, Modifier.size(size), filterQuality = FilterQuality.Medium)
    }
}

/** Icon with a small frost badge when frozen. */
@Composable
fun AppIconBadged(pkg: String, size: Dp, frozen: Boolean, modifier: Modifier = Modifier) {
    Box(modifier) {
        AppIcon(pkg, size, grey = frozen)
        val scale by animateFloatAsState(if (frozen) 1f else 0f, spring(dampingRatio = 0.5f, stiffness = 600f), label = "badge")
        if (scale > 0.01f) {
            Box(
                Modifier.align(Alignment.BottomEnd).offset(x = 3.dp, y = 3.dp).size(size * 0.42f)
                    .graphicsLayer { scaleX = scale; scaleY = scale }
                    .clip(CircleShape).background(MaterialTheme.colorScheme.primary)
                    .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icon(painterResource(R.drawable.ms_ac_unit), null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(size * 0.26f)) }
        }
    }
}

/** Big screen header used by the main tabs: title, optional subtitle and trailing actions. */
@Composable
fun TabHeader(title: String, subtitle: String? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).padding(start = 20.dp, end = 12.dp, top = 14.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}

/** Header for pushed screens: round back button + title. */
@Composable
fun RouteHeader(title: String, onBack: () -> Unit, subtitle: String? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircleIconButton(R.drawable.ms_arrow_back, stringResource(R.string.back), onBack)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}

/** Pill-shaped search field. */
@Composable
fun SearchPill(value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    Row(
        modifier.fillMaxWidth().height(52.dp).clip(CircleShape).background(c.surfaceContainerHigh).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ms_search), null, tint = c.onSurfaceVariant, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(hint, style = MaterialTheme.typography.bodyLarge, color = c.onSurfaceVariant.copy(alpha = 0.8f), maxLines = 1)
            BasicTextField(
                value, onChange, singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = c.onSurface),
                cursorBrush = SolidColor(c.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        AnimatedVisibility(value.isNotEmpty(), enter = fadeIn() + scaleIn(), exit = fadeOut() + scaleOut()) {
            Icon(painterResource(R.drawable.ms_close), stringResource(R.string.clear), tint = c.onSurfaceVariant,
                modifier = Modifier.size(36.dp).clip(CircleShape).clickable { onChange("") }.padding(7.dp))
        }
    }
}

/** A selectable chip with a springy colour change. */
@Composable
fun FrostChip(text: String, selected: Boolean, onClick: () -> Unit, icon: Int? = null, count: Int? = null) {
    val c = MaterialTheme.colorScheme
    val bg by animateColorAsState(if (selected) c.primary else c.surfaceContainerHigh, spring(stiffness = 1200f), label = "chipbg")
    val fg by animateColorAsState(if (selected) c.onPrimary else c.onSurfaceVariant, spring(stiffness = 1200f), label = "chipfg")
    val interaction = remember { MutableInteractionSource() }
    Row(
        Modifier.pressScale(interaction, 0.94f).clip(CircleShape).background(bg)
            .clickable(interaction, ripple(), onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(painterResource(icon), null, tint = fg, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)) }
        Text(text, style = MaterialTheme.typography.labelLarge, color = fg, maxLines = 1)
        if (count != null) {
            Spacer(Modifier.width(6.dp))
            Box(Modifier.clip(CircleShape).background(fg.copy(alpha = 0.18f)).padding(horizontal = 6.dp, vertical = 1.dp)) {
                Text(num(count), style = MaterialTheme.typography.labelSmall, color = fg)
            }
        }
    }
}

// ---- names, icons and colours for engine concepts ------------------------------------------------------------

fun levelTitle(l: Level): Int = when (l) {
    Level.FORCE_STOP -> R.string.level_force_stop
    Level.RESTRICT -> R.string.level_restrict
    Level.SUSPEND -> R.string.level_suspend
    Level.DEEP -> R.string.level_deep
}

fun levelDesc(l: Level): Int = when (l) {
    Level.FORCE_STOP -> R.string.level_force_stop_desc
    Level.RESTRICT -> R.string.level_restrict_desc
    Level.SUSPEND -> R.string.level_suspend_desc
    Level.DEEP -> R.string.level_deep_desc
}

fun levelIcon(l: Level): Int = when (l) {
    Level.FORCE_STOP -> R.drawable.ms_power_settings_new
    Level.RESTRICT -> R.drawable.ms_snooze
    Level.SUSPEND -> R.drawable.ms_pill_off
    Level.DEEP -> R.drawable.ms_ac_unit
}

fun methodTitle(m: Method?): Int = when (m) {
    Method.FORCE_STOP -> R.string.method_force_stop
    Method.RESTRICT -> R.string.method_restrict
    Method.SUSPEND -> R.string.method_suspend
    Method.DISABLE -> R.string.method_disable
    Method.HIDE -> R.string.method_hide
    null -> R.string.method_unknown
}

/** Short capability name ("Force stop", "Suspend"…) for backend status pills (1.1.0: was the raw key in English). */
fun methodShort(m: Method): Int = when (m) {
    Method.FORCE_STOP -> R.string.level_force_stop
    Method.RESTRICT -> R.string.level_restrict
    Method.SUSPEND -> R.string.level_suspend
    Method.DISABLE -> R.string.method_short_disable
    Method.HIDE -> R.string.method_short_hide
}

fun backendTitle(b: BackendId?): Int = when (b) {
    BackendId.SHIZUKU -> R.string.backend_shizuku
    BackendId.ROOT -> R.string.backend_root
    BackendId.OWNER -> R.string.backend_owner
    BackendId.DHIZUKU -> R.string.backend_dhizuku
    BackendId.ACCESSIBILITY -> R.string.backend_a11y
    null -> R.string.method_unknown
}

fun backendDesc(b: BackendId): Int = when (b) {
    BackendId.SHIZUKU -> R.string.backend_shizuku_desc
    BackendId.ROOT -> R.string.backend_root_desc
    BackendId.OWNER -> R.string.backend_owner_desc
    BackendId.DHIZUKU -> R.string.backend_dhizuku_desc
    BackendId.ACCESSIBILITY -> R.string.backend_a11y_desc
}

fun backendIcon(b: BackendId?): Int = when (b) {
    BackendId.SHIZUKU -> R.drawable.ms_bolt
    BackendId.ROOT -> R.drawable.ms_terminal
    BackendId.OWNER -> R.drawable.ms_policy
    BackendId.DHIZUKU -> R.drawable.ms_shield_lock
    BackendId.ACCESSIBILITY -> R.drawable.ms_touch_app
    null -> R.drawable.ms_info
}

fun backendColor(b: BackendId?): Color = when (b) {
    BackendId.SHIZUKU -> Color(0xFF3D5AFE)
    BackendId.ROOT -> Color(0xFFE5484D)
    BackendId.OWNER -> Color(0xFF00A383)
    BackendId.DHIZUKU -> Color(0xFF8B5CF6)
    BackendId.ACCESSIBILITY -> Color(0xFFF59E0B)
    null -> Color(0xFF64748B)
}

fun levelColor(l: Level): Color = when (l) {
    Level.FORCE_STOP -> Color(0xFFF97316)
    Level.RESTRICT -> Color(0xFFEAB308)
    Level.SUSPEND -> Color(0xFF14B8A6)
    Level.DEEP -> Color(0xFF3B82F6)
}

/** The ember accent badge colour. */
@Composable
fun ember(): Color = LocalFrostExtras.current.ember

/** Formats KB as "123 MB". */
fun kbText(context: android.content.Context, kb: Long): String = AppLocale.size(context, kb * 1024)

/** Locale-aware number (Persian digits in Persian). */
fun num(n: Number): String = AppLocale.num(n)

/** Locale-aware percentage ("42%" / "۴۲٪"). */
fun pct(n: Int): String = num(n) + if (AppLocale.isPersian()) "٪" else "%"


/** Amber text/icon colour for "active" pills that stays readable in both themes. */
@androidx.compose.runtime.Composable
fun amberInk(): Color = if (com.milad.frostpro.ui.theme.LocalFrostExtras.current.isDark) Color(0xFFFCD34D) else Color(0xFFB45309)

/** Green text/icon colour for "ready / granted" pills that stays readable in both themes. */
@androidx.compose.runtime.Composable
fun greenInk(): Color = if (com.milad.frostpro.ui.theme.LocalFrostExtras.current.isDark) Color(0xFF5EEAD4) else Color(0xFF00805F)

/** Date (and optionally time) in the user's calendar: Solar Hijri (Jalali) when the app is in Persian. */
fun localDate(ms: Long, withTime: Boolean = false, dateStyle: Int = android.icu.text.DateFormat.MEDIUM): String {
    val loc = AppLocale.get()
    val uloc = if (loc.language == "fa") android.icu.util.ULocale("fa_IR@calendar=persian") else android.icu.util.ULocale.forLocale(loc)
    val f = if (withTime) android.icu.text.DateFormat.getDateTimeInstance(dateStyle, android.icu.text.DateFormat.SHORT, uloc)
        else android.icu.text.DateFormat.getDateInstance(dateStyle, uloc)
    return f.format(java.util.Date(ms))
}

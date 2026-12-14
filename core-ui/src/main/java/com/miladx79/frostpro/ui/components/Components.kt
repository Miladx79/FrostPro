package com.miladx79.frostpro.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.miladx79.frostpro.ui.R
import com.miladx79.frostpro.ui.theme.LocalFrostAppearance
import com.miladx79.frostpro.ui.theme.r
import com.miladx79.frostpro.ui.theme.sp

/*
 * Shared building blocks. SectionCard, SwitchRow, LtrText, StatusPill, EmptyHint and CircleIconButton are adapted from
 * the author's Mi Cloner components; the rest is new for FrostPro.
 */

/** A press-scale spring for any clickable surface. */
@Composable
fun Modifier.pressScale(interaction: MutableInteractionSource, pressed: Float = 0.97f): Modifier {
    val isPressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (isPressed) pressed else 1f, spring(dampingRatio = 0.55f, stiffness = 900f), label = "press")
    return this.graphicsLayer { scaleX = scale; scaleY = scale }
}

/** Tonal group card with an optional tinted icon tile and heading. */
@Composable
fun SectionCard(
    title: String?,
    modifier: Modifier = Modifier,
    icon: Int? = null,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = c.surfaceContainerLow,
    ) {
        Column(Modifier.padding(horizontal = sp(20.dp), vertical = sp(18.dp))) {
            if (title != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (icon != null) {
                        Box(
                            Modifier.size(36.dp).clip(RoundedCornerShape(r(12.dp))).background(c.primaryContainer.copy(alpha = 0.8f)),
                            contentAlignment = Alignment.Center,
                        ) { Icon(painterResource(icon), null, tint = c.onPrimaryContainer, modifier = Modifier.size(20.dp)) }
                        Spacer(Modifier.width(12.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(title, style = MaterialTheme.typography.titleMedium, color = c.onSurface, modifier = Modifier.semantics { heading() })
                        if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                    }
                    trailing?.invoke()
                }
                Spacer(Modifier.height(sp(12.dp)))
            }
            content()
        }
    }
}

/** Toggleable row with a light haptic tick, a check thumb and one TalkBack node. */
@Composable
fun SwitchRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    icon: Int? = null,
    enabled: Boolean = true,
) {
    val haptics = LocalHapticFeedback.current
    val flip: (Boolean) -> Unit = { v ->
        haptics.performHapticFeedback(if (v) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
        onChange(v)
    }
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = flip)
            .padding(vertical = sp(10.dp)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            IconTile(icon, MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer, 40.dp)
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.5f))
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked, onCheckedChange = null, enabled = enabled,
            thumbContent = if (checked) { { Icon(painterResource(R.drawable.ms_check), null, Modifier.size(SwitchDefaults.IconSize)) } } else null,
        )
    }
}

/** A tappable settings row with an icon tile, title, subtitle and an optional trailing slot (chevron by default). */
@Composable
fun ClickRow(
    title: String,
    subtitle: String? = null,
    icon: Int? = null,
    tint: Color? = null,
    enabled: Boolean = true,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    Row(
        Modifier.fillMaxWidth().pressScale(interaction, 0.98f).clip(MaterialTheme.shapes.medium)
            .clickable(interaction, ripple(), enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(vertical = sp(10.dp)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            val t = tint ?: c.primary
            IconTile(icon, t.copy(alpha = 0.16f), t, 40.dp)
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = c.onSurface.copy(alpha = if (enabled) 1f else 0.5f))
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
        }
        if (trailing != null) trailing() else Icon(painterResource(R.drawable.ms_chevron_right), null, tint = c.onSurfaceVariant)
    }
}

/** Soft rounded tile behind an icon. */
@Composable
fun IconTile(icon: Int, container: Color, content: Color, size: Dp = 40.dp, iconSize: Dp = size * 0.5f, shape: Shape? = null) {
    Box(
        Modifier.size(size).clip(shape ?: RoundedCornerShape(r(size * 0.35f))).background(container),
        contentAlignment = Alignment.Center,
    ) { Icon(painterResource(icon), null, tint = content, modifier = Modifier.size(iconSize)) }
}

/** Package names and versions are always LTR, even inside RTL text. */
@Composable
fun LtrText(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Text(
        text, modifier = modifier,
        style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
        color = color, maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun StatusPill(text: String, container: Color, content: Color, modifier: Modifier = Modifier, icon: Int? = null) {
    Row(
        modifier.clip(CircleShape).background(container).padding(horizontal = 10.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(painterResource(icon), null, tint = content, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(4.dp))
        }
        Text(text, style = MaterialTheme.typography.labelMedium, color = content, maxLines = 1, softWrap = false)
    }
}

/** Bottom space a scrolling list needs to clear the floating navigation bar. */
@Composable
fun navClearance(): Dp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 72.dp + 14.dp + 28.dp

/** Friendly empty state: an icon on a slowly turning expressive cookie shape, a line of text and an optional action. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun EmptyHint(icon: Int, text: String, modifier: Modifier = Modifier, title: String? = null, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    val c = MaterialTheme.colorScheme
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 300f)) }
    val spin = rememberInfiniteTransition(label = "empty")
    val calm = LocalFrostAppearance.current.calm
    val angle by spin.animateFloat(0f, if (calm) 0f else 360f, infiniteRepeatable(tween(30_000, easing = LinearEasing), RepeatMode.Restart), label = "a")
    val shape = MaterialShapes.Cookie9Sided.toShape()
    Column(
        modifier.fillMaxWidth().padding(vertical = 48.dp, horizontal = 32.dp)
            .graphicsLayer { alpha = enter.value.coerceIn(0f, 1f); val k = 0.85f + 0.15f * enter.value; scaleX = k; scaleY = k },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(104.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(104.dp).graphicsLayer { rotationZ = angle }.clip(shape).background(c.secondaryContainer.copy(alpha = 0.85f)))
            Icon(painterResource(icon), null, tint = c.onSecondaryContainer, modifier = Modifier.size(44.dp))
        }
        Spacer(Modifier.height(20.dp))
        if (title != null) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = c.onSurface, textAlign = TextAlign.Center)
            Spacer(Modifier.height(6.dp))
        }
        Text(text, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, textAlign = TextAlign.Center)
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(16.dp))
            FilledTonalButton(onClick = onAction, shape = CircleShape) { Text(actionLabel) }
        }
    }
}

/** Round translucent top-bar button with a hairline rim and a press spring; autoMirrored icons follow RTL. */
@Composable
fun CircleIconButton(
    icon: Int,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: Dp = 48.dp,
    accent: Boolean = false,
) {
    val c = MaterialTheme.colorScheme
    val dark = c.background.luminance() < 0.5f
    val fill = when {
        accent -> c.primaryContainer.copy(alpha = if (dark) 0.70f else 0.85f)
        dark -> Color.White.copy(alpha = 0.10f)
        else -> c.surfaceContainerHighest.copy(alpha = 0.78f)
    }
    val rim = if (dark) Color.White.copy(alpha = 0.08f) else c.outlineVariant.copy(alpha = 0.45f)
    val tint = when {
        !enabled -> c.onSurface.copy(alpha = 0.38f)
        accent -> c.onPrimaryContainer
        else -> c.onSurface
    }
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier.size(size).pressScale(interaction, 0.88f).clip(CircleShape).background(fill).border(1.dp, rim, CircleShape)
            .clickable(interaction, ripple(), enabled = enabled, role = Role.Button, onClick = onClick)
            .then(if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription } else Modifier),
        contentAlignment = Alignment.Center,
    ) { Icon(painterResource(icon), null, tint = tint, modifier = Modifier.size(22.dp)) }
}

/** Single-choice segmented row: [options] are (key, label). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SegmentedChoice(options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    val haptics = LocalHapticFeedback.current
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
        options.forEachIndexed { i, (key, label) ->
            SegmentedButton(
                selected = key == selected,
                onClick = { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick); onSelect(key) },
                shape = SegmentedButtonDefaults.itemShape(i, options.size),
                label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            )
        }
    }
}

/** A connected-group shape for item [i] of [n] (large outer corners, tight inner ones), Material 3 Expressive style. */
@Composable
fun groupShape(i: Int, n: Int, outer: Dp = 28.dp, inner: Dp = 8.dp): Shape {
    val o = r(outer); val inn = r(inner)
    val top = if (i == 0) o else inn
    val bottom = if (i == n - 1) o else inn
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

/** A big stat number with a label, used on the dashboard. */
@Composable
fun StatBlock(value: String, label: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary) {
    Column(modifier, horizontalAlignment = Alignment.Start) {
        Text(value, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold, color = color, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

/** Tinted outlined card used for warnings and tips. */
@Composable
fun NoticeCard(icon: Int, text: String, container: Color, content: Color, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Surface(
        modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        color = container.copy(alpha = 0.55f).compositeOver(MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, content.copy(alpha = 0.18f)),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Icon(painterResource(icon), null, tint = content, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(12.dp))
                Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
            }
            if (action != null) {
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { action() }
            }
        }
    }
}

/** Minimum touch height helper for list rows. */
fun Modifier.rowHeight(min: Dp = 64.dp) = this.heightIn(min = min)

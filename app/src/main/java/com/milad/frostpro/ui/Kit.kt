package com.milad.frostpro.ui

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.milad.frostpro.core.AppIcons

/** Spacing scale used everywhere (4-pt grid). */
object Space {
    val xs = 4.dp; val s = 8.dp; val m = 12.dp; val l = 16.dp; val xl = 24.dp; val xxl = 32.dp
    /** Horizontal page padding. */
    val page = 20.dp
}

@Composable
fun Ico(res: Int, modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.onSurfaceVariant, size: Dp = 24.dp) =
    Icon(painterResource(res), contentDescription = null, modifier = modifier.size(size), tint = tint)

/** An app icon (cached bitmap; a soft placeholder while loading). */
@Composable
fun AppIcon(pkg: String, size: Dp = 40.dp, modifier: Modifier = Modifier, label: String? = null) {
    val px = with(LocalDensity.current) { size.roundToPx() }
    val ctx = LocalContext.current
    var bmp by remember(pkg, px) { mutableStateOf<Bitmap?>(AppIcons.cached(pkg, px)) }
    if (bmp == null) LaunchedEffect(pkg, px) { bmp = AppIcons.load(ctx, pkg, px) }
    val b = bmp
    if (b != null) Image(b.asImageBitmap(), contentDescription = null, modifier = modifier.size(size))
    else Box(modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
        val ch = label?.trim()?.firstOrNull()?.uppercase()
        if (ch != null) Text(ch, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
    }
}

/** Page title (large, start-aligned). */
@Composable
fun PageTitle(text: String, modifier: Modifier = Modifier, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(start = Space.page, end = Space.s, top = Space.l, bottom = Space.s), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.weight(1f))
        trailing()
    }
}

/** Small caption above a group. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(start = Space.page + Space.xs, end = Space.page, top = Space.l, bottom = Space.s), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
        trailing?.invoke()
    }
}

/** A rounded group of rows (one container, thin gaps between rows). */
@Composable
fun Group(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth().padding(horizontal = Space.l),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) { Column(Modifier.padding(vertical = Space.xs), content = content) }
}

/** One settings row: icon, title, optional one-line summary, and a trailing control. */
@Composable
fun Row1(
    title: String,
    summary: String? = null,
    icon: Int? = null,
    onClick: (() -> Unit)? = null,
    role: Role? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(role = role, onClick = onClick) else Modifier)
            .padding(horizontal = Space.l, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Ico(icon, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(Space.l))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            if (summary != null) Text(summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (trailing != null) { Spacer(Modifier.width(Space.m)); trailing() }
    }
}

@Composable
fun SwitchRow(title: String, summary: String?, checked: Boolean, icon: Int? = null, onChange: (Boolean) -> Unit) =
    Row1(title, summary, icon, onClick = { onChange(!checked) }, role = Role.Switch) {
        Switch(checked = checked, onCheckedChange = null)
    }

/**
 * The one compact "something needs fixing" banner (missing permission). Calm colours (secondary container), one line of
 * text and a Fix button.
 */
@Composable
fun FixBanner(text: String, action: String, onFix: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = Space.s),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Row(Modifier.padding(start = Space.l, end = Space.xs, top = Space.xs, bottom = Space.xs), verticalAlignment = Alignment.CenterVertically) {
            Ico(com.milad.frostpro.R.drawable.ms_info, tint = MaterialTheme.colorScheme.primary, size = 22.dp)
            Spacer(Modifier.width(Space.m))
            Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(vertical = Space.s))
            androidx.compose.material3.FilledTonalButton(onClick = onFix, modifier = Modifier.padding(end = Space.s),
                colors = androidx.compose.material3.ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary)) { Text(action, style = MaterialTheme.typography.labelLarge) }
        }
    }
}

/** App row used by Home, Cache and the Never-close picker. */
@Composable
fun AppRow(
    pkg: String,
    label: String,
    summary: String? = null,
    dim: Boolean = false,
    onClick: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = Space.page, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) { leading(); Spacer(Modifier.width(Space.s)) }
        AppIcon(pkg, 40.dp, label = label)
        Spacer(Modifier.width(Space.l))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (dim) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
            if (summary != null) Text(summary, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (trailing != null) { Spacer(Modifier.width(Space.s)); trailing() }
    }
}

/** Centered empty / info state. */
@Composable
fun EmptyState(icon: Int, title: String, text: String?, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(horizontal = Space.xxl, vertical = Space.xxl), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(64.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
            Ico(icon, tint = MaterialTheme.colorScheme.onSecondaryContainer, size = 30.dp)
        }
        Spacer(Modifier.height(Space.l))
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        if (text != null) {
            Spacer(Modifier.height(Space.xs))
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}

val ListBottomPadding = PaddingValues(bottom = 24.dp)

@Composable
fun Appear(visible: Boolean, content: @Composable () -> Unit) = AnimatedVisibility(visible) { content() }

@Suppress("unused") private val unusedArrangement = Arrangement.Center


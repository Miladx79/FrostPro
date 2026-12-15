package com.milad.frostpro.ui.cache

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.milad.frostpro.R
import com.milad.frostpro.engine.cache.CacheSelection
import com.milad.frostpro.ui.LocalUi
import com.milad.frostpro.ui.Route
import com.milad.frostpro.ui.common.AppLocale
import com.milad.frostpro.ui.common.LocalApp
import com.milad.frostpro.ui.common.localDate
import com.milad.frostpro.ui.components.pressScale

/** Home tile «پاک‌سازی کش»: reclaimable size, last clean, a Clean pill; tap = the Clear-cache screen (1.2.0). */
@Composable
fun CacheCard() {
    val app = LocalApp.current
    val ui = LocalUi.current
    val ctx = LocalContext.current
    val cleaner = app.engine.cache
    val scan by cleaner.scan.collectAsState()
    val scanning by cleaner.scanning.collectAsState()
    val progress by app.engine.progress.collectAsState()
    val exclusions by app.data.settings.cacheExclusions.flow.collectAsState()
    val includeSystem by app.data.settings.cacheIncludeSystem.flow.collectAsState()
    val minMb by app.data.settings.cacheMinMb.flow.collectAsState()
    val lastCleaned by app.data.settings.cacheLastCleaned.flow.collectAsState()
    val lastFreed by app.data.settings.cacheLastFreed.flow.collectAsState()
    val haptics = LocalHapticFeedback.current
    // Measure once per process (and again when the numbers are old); quiet, off the main thread.
    LaunchedEffect(Unit) {
        val s = cleaner.scan.value
        if (!cleaner.scanning.value && (s == null || System.currentTimeMillis() - s.at > 10 * 60_000)) runCatching { cleaner.rescan() }
    }
    val policy = remember(exclusions, includeSystem, minMb) { cleaner.policy() }
    val items = scan?.items.orEmpty()
    val targets = remember(items, policy) { CacheSelection.autoTargets(items, policy) }
    val reclaimable = remember(items, policy) { CacheSelection.reclaimable(items, policy) }
    val c = MaterialTheme.colorScheme
    val accent = Color(0xFF10B981)
    val interaction = remember { MutableInteractionSource() }
    Row(
        Modifier.fillMaxWidth().pressScale(interaction).clip(MaterialTheme.shapes.large).background(c.surfaceContainerLow)
            .clickable(interaction, ripple()) { ui.push(Route.Cache) }.padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.foundation.layout.Box(
            Modifier.size(52.dp).clip(MaterialTheme.shapes.medium)
                .background(Brush.linearGradient(listOf(accent.copy(alpha = 0.9f), Color(0xFF0EA5E9)))),
            contentAlignment = Alignment.Center,
        ) { Icon(painterResource(R.drawable.ms_cleaning_services), null, tint = Color.White, modifier = Modifier.size(26.dp)) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f).animateContentSize()) {
            Text(stringResource(R.string.cache_title), style = MaterialTheme.typography.titleMedium)
            val line = when {
                scanning && scan == null -> stringResource(R.string.cache_home_scanning)
                scan?.sizesKnown == false -> stringResource(R.string.cache_home_need_usage)
                scan == null -> stringResource(R.string.cache_home_scanning)
                reclaimable <= 0 -> stringResource(R.string.cache_all_clean)
                else -> stringResource(R.string.cache_home_reclaimable, AppLocale.size(ctx, reclaimable))
            }
            Text(line, style = MaterialTheme.typography.bodyMedium, fontWeight = if (reclaimable > 0) FontWeight.SemiBold else FontWeight.Normal,
                color = if (reclaimable > 0) c.primary else c.onSurfaceVariant, maxLines = 2)
            Spacer(Modifier.height(2.dp))
            Text(
                if (lastCleaned > 0) stringResource(R.string.cache_home_last, localDate(lastCleaned, withTime = true, dateStyle = android.icu.text.DateFormat.SHORT), AppLocale.size(ctx, lastFreed))
                else stringResource(R.string.cache_home_never),
                style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(10.dp))
        val enabled = progress == null && targets.isNotEmpty()
        val i2 = remember { MutableInteractionSource() }
        Row(
            Modifier.height(44.dp).pressScale(i2, 0.94f).clip(CircleShape)
                .background(if (enabled) c.primary else c.surfaceContainerHighest)
                .clickable(i2, ripple(), enabled = progress == null) {
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    if (targets.isEmpty()) ui.push(Route.Cache) else ui.askCleanCache(targets)
                }
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.cache_home_clean), style = MaterialTheme.typography.labelLarge,
                color = if (enabled) c.onPrimary else c.onSurfaceVariant)
        }
    }
}

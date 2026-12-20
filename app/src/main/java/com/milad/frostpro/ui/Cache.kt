package com.milad.frostpro.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.milad.frostpro.R
import com.milad.frostpro.engine.Progress
import com.milad.frostpro.engine.cache.CacheItem

/** What the Cache tab shows, as plain values. */
data class CacheUi(
    /** null = not scanned yet. */
    val items: List<CacheItem>?,
    val sizesKnown: Boolean,
    val ticked: Set<String>,
    val scanning: Boolean,
    val scanProgress: Float,
    val busy: Boolean,
    val progress: Progress?,
    val result: String?,
    val perms: PermSnapshot,
    /** 2.0.3: the last run's outcome per app (localized: "Cleared · 12 MB freed", "Android still reports …"). */
    val rowResults: Map<String, String> = emptyMap(),
    /** 2.0.3: apps whose Clear cache was confirmed but Android kept reporting the same cache (still ticked ones). */
    val unfreed: List<String> = emptyList(),
)

@Composable
fun CacheScreen(
    ui: CacheUi,
    onToggle: (String, Boolean) -> Unit,
    onAll: (Boolean) -> Unit,
    onClean: () -> Unit,
    onFixUsage: () -> Unit,
    onFixA11y: () -> Unit,
    onUntick: (List<String>) -> Unit = {},
) {
    val ctx = LocalContext.current
    val items = ui.items.orEmpty()
    val tickedItems = items.filter { it.pkg in ui.ticked }
    val bytes = tickedItems.sumOf { it.cacheBytes.coerceAtLeast(0) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = ListBottomPadding) {
        item { PageTitle(stringResource(R.string.cache_title)) }
        if (!ui.perms.a11y) item { FixBanner(stringResource(R.string.fix_a11y_off), stringResource(R.string.fix), onFixA11y) }
        // 2.0.2: on but not running (HyperOS stops it after a Recents swipe): the same fix as on Home
        else if (ui.perms.a11yStuck) item { FixBanner(stringResource(R.string.fix_a11y_stuck), stringResource(R.string.fix), onFixA11y) }
        if (!ui.perms.usage) item { FixBanner(stringResource(R.string.fix_usage_cache), stringResource(R.string.fix), onFixUsage) }
        if (ui.sizesKnown) item {
            Surface(
                Modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = Space.s),
                shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ) {
                Column(Modifier.padding(Space.xl)) {
                    Text(stringResource(R.string.cache_selected), style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(Space.xs))
                    Text(
                        if (ui.items == null || ui.scanning) "…" else AppLocale.size(ctx, bytes),
                        style = MaterialTheme.typography.displaySmall,
                    )
                    Text(
                        pluralStringResource(R.plurals.cache_apps_selected, tickedItems.size, AppLocale.num(tickedItems.size)),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(Space.l))
                    when {
                        ui.busy -> {
                            val p = ui.progress
                            val frac = if (p != null && p.total > 0) p.index.toFloat() / p.total else 0f
                            LinearProgressIndicator(progress = { frac }, Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                                strokeCap = StrokeCap.Round, gapSize = 0.dp, drawStopIndicator = {})
                            Spacer(Modifier.height(Space.s))
                            Text(p?.label ?: stringResource(R.string.preparing), style = MaterialTheme.typography.bodyMedium)
                        }
                        ui.scanning -> {
                            LinearProgressIndicator(progress = { ui.scanProgress }, Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                                strokeCap = StrokeCap.Round, gapSize = 0.dp, drawStopIndicator = {})
                            Spacer(Modifier.height(Space.s))
                            Text(stringResource(R.string.cache_scanning), style = MaterialTheme.typography.bodyMedium)
                        }
                        else -> Button(
                            onClick = onClean, enabled = tickedItems.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth().height(52.dp),
                            colors = ButtonDefaults.buttonColors(),
                        ) { Text(stringResource(R.string.cache_clean), style = MaterialTheme.typography.titleMedium) }
                    }
                    if (ui.result != null && !ui.busy) {
                        Spacer(Modifier.height(Space.m))
                        Text(ui.result, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        if (ui.unfreed.isNotEmpty() && !ui.busy) item {
            Surface(
                Modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = Space.s),
                shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            ) {
                Column(Modifier.padding(Space.l)) {
                    Text(pluralStringResource(R.plurals.cache_unfreed_title, ui.unfreed.size, AppLocale.num(ui.unfreed.size)), style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(Space.xs))
                    Text(stringResource(R.string.cache_unfreed_text), style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(Space.s))
                    TextButton(onClick = { onUntick(ui.unfreed) }) { Text(stringResource(R.string.cache_unfreed_untick), style = MaterialTheme.typography.labelLarge) }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = Space.page + Space.xs, vertical = Space.s), verticalAlignment = Alignment.CenterVertically) {
                Ico(R.drawable.ms_shield, tint = MaterialTheme.colorScheme.primary, size = 18.dp)
                Spacer(Modifier.width(Space.s))
                Text(stringResource(R.string.cache_safe), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        when {
            ui.items == null -> item {
                Column(Modifier.fillMaxWidth().padding(Space.xxl), horizontalAlignment = Alignment.CenterHorizontally) { CircularProgressIndicator() }
            }
            !ui.sizesKnown -> item { EmptyState(R.drawable.ms_data_usage, stringResource(R.string.cache_need_usage_title), stringResource(R.string.cache_need_usage_text)) }
            items.isEmpty() -> item { EmptyState(R.drawable.ms_task_alt, stringResource(R.string.cache_empty_title), stringResource(R.string.cache_empty_text)) }
            else -> {
                item {
                    val all = items.all { it.pkg in ui.ticked }
                    SectionLabel(pluralStringResource(R.plurals.cache_apps, items.size, AppLocale.num(items.size))) {
                        TextButton(onClick = { onAll(!all) }) {
                            Text(stringResource(if (all) R.string.select_none else R.string.select_all), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                items(items, key = { it.pkg }) { it ->
                    val on = it.pkg in ui.ticked
                    AppRow(it.pkg, it.label, summary = ui.rowResults[it.pkg], onClick = { onToggle(it.pkg, !on) },
                        leading = { Checkbox(checked = on, onCheckedChange = null, modifier = Modifier.size(24.dp)) },
                        trailing = {
                            Text(AppLocale.size(ctx, it.cacheBytes), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        })
                }
            }
        }
    }
}

/** After the very first Accessibility clean (one app, a test run): check that app, then continue with the rest. */
@Composable
fun CacheTrialDialog(appLabel: String, remaining: Int, onContinue: () -> Unit, onStop: () -> Unit) {
    AlertDialog(
        onDismissRequest = onStop,
        icon = { Ico(R.drawable.ms_fact_check, tint = MaterialTheme.colorScheme.primary) },
        title = { Text(stringResource(R.string.cache_trial_title)) },
        text = { Text(stringResource(R.string.cache_trial_text, appLabel, AppLocale.num(remaining))) },
        confirmButton = { Button(onClick = onContinue) { Text(stringResource(R.string.cache_trial_continue)) } },
        dismissButton = { TextButton(onClick = onStop) { Text(stringResource(R.string.cache_trial_stop)) } },
    )
}

@Suppress("unused") private val keepArrangement = Arrangement.Start

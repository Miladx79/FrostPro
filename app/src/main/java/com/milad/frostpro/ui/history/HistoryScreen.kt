package com.milad.frostpro.ui.history

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.milad.frostpro.R
import com.milad.frostpro.data.HistoryEntry
import com.milad.frostpro.engine.BackendId
import com.milad.frostpro.ui.LocalUi
import com.milad.frostpro.ui.Route
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.rememberCoroutineScope
import com.milad.frostpro.core.LogExport
import com.milad.frostpro.ui.common.Reasons
import kotlinx.coroutines.launch
import com.milad.frostpro.ui.common.AppIcon
import com.milad.frostpro.ui.common.LocalApp
import com.milad.frostpro.ui.common.RouteHeader
import com.milad.frostpro.ui.common.backendColor
import com.milad.frostpro.ui.common.backendTitle
import com.milad.frostpro.ui.components.CircleIconButton
import com.milad.frostpro.ui.components.EmptyHint
import com.milad.frostpro.ui.components.SectionCard
import com.milad.frostpro.ui.components.StatBlock
import java.util.Date

@Composable
fun HistoryScreen() {
    val app = LocalApp.current
    val ui = LocalUi.current
    val ctx = LocalContext.current
    val entries by app.data.history.entries.collectAsState()
    var confirmClear by remember { mutableStateOf(false) }
    var shareMenu by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) scope.launch {
            val ok = LogExport.saveTo(ctx, uri)
            android.widget.Toast.makeText(ctx, ctx.getString(if (ok) R.string.logs_saved else R.string.logs_save_failed), android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    Column(Modifier.fillMaxSize()) {
        RouteHeader(stringResource(R.string.history), { ui.pop() }) {
            CircleIconButton(R.drawable.ms_insights, stringResource(R.string.stats), { ui.push(Route.Stats) })
            if (entries.isNotEmpty()) {
                Box {
                    CircleIconButton(R.drawable.ms_share, stringResource(R.string.logs_menu), { shareMenu = true })
                    DropdownMenu(expanded = shareMenu, onDismissRequest = { shareMenu = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.logs_share_file)) },
                            leadingIcon = { Icon(painterResource(R.drawable.ms_share), null) },
                            onClick = { shareMenu = false; scope.launch { LogExport.share(ctx) } },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.logs_save_file)) },
                            leadingIcon = { Icon(painterResource(R.drawable.ms_download), null) },
                            onClick = { shareMenu = false; runCatching { saveLauncher.launch(LogExport.fileName()) } },
                        )
                    }
                }
                CircleIconButton(R.drawable.ms_delete, stringResource(R.string.clear), { confirmClear = true })
            }
        }
        if (entries.isEmpty()) {
            EmptyHint(R.drawable.ms_history, stringResource(R.string.history_empty))
            return@Column
        }
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 40.dp)) {
            items(entries.take(400)) { e -> HistoryRow(e, com.milad.frostpro.ui.common.localDate(e.time, withTime = true, dateStyle = android.icu.text.DateFormat.SHORT)) }
        }
    }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text(stringResource(R.string.clear_history)) },
        confirmButton = { TextButton(onClick = { app.data.history.clear(); confirmClear = false }) { Text(stringResource(R.string.clear)) } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun HistoryRow(e: HistoryEntry, time: String) {
    val c = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box {
            val cacheRun = e.kind == "cache" && e.pkg.isEmpty()
            if (e.pkg.isNotEmpty()) AppIcon(e.pkg, 40.dp)
            else if (cacheRun || e.method == com.milad.frostpro.engine.cache.CacheCleaner.METHOD) Box(Modifier.size(40.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp)).background(Color(0xFF10B981).copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ms_cleaning_services), null, tint = Color(0xFF10B981), modifier = Modifier.size(22.dp))
            }
            else Box(Modifier.size(40.dp))
            val (icon, col) = when {
                !e.ok -> R.drawable.ms_warning to c.error
                e.kind == "cache" -> R.drawable.ms_cleaning_services to Color(0xFF10B981)
                // a success with a VPN warning note (1.2.0)
                e.message.contains(com.milad.frostpro.engine.RunControl.VPN_OTHER_APP) || e.message.contains(com.milad.frostpro.engine.RunControl.VPN_RECONNECTED) ->
                    R.drawable.ms_vpn_key to Color(0xFFF59E0B)
                e.kind == "info" -> R.drawable.ms_info to c.outline
                e.kind == "unfreeze" -> R.drawable.ms_lock_open to Color(0xFF00A383)
                e.kind == "boost" -> R.drawable.ms_rocket_launch to Color(0xFFF59E0B)
                e.kind == "auto" -> R.drawable.ms_schedule to c.tertiary
                else -> R.drawable.ms_ac_unit to c.primary
            }
            if (!(cacheRun && e.ok)) Box(Modifier.align(Alignment.BottomEnd).size(18.dp).clip(CircleShape).background(col), contentAlignment = Alignment.Center) {
                Icon(painterResource(icon), null, tint = Color.White, modifier = Modifier.size(12.dp))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(e.label.ifBlank { e.pkg.ifBlank { if (e.kind == "cache") stringResource(R.string.history_cache_run) else stringResource(R.string.history_run_note) } }, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val ctx = LocalContext.current
            val what = remember(e) {
                buildString {
                    // An "info" row (skipped / queued) did nothing: say why, without a method or backend (1.1.0).
                    if (e.kind == "info" && e.message.isNotBlank()) { append(Reasons.localize(ctx, e.message)); return@buildString }
                    // 1.3.1: a run-level row (no app): only the reason
                    if (e.pkg.isEmpty() && e.kind != "cache" && e.message.isNotBlank()) { append(Reasons.localize(ctx, e.message)); return@buildString }
                    if (e.kind == "cache" && e.pkg.isEmpty()) {
                        // summary row: "1.2 GB freed · 14 apps · Accessibility"
                        append(Reasons.localize(ctx, e.message))
                        BackendId.of(e.backend)?.let { append(" · "); append(ctx.getString(com.milad.frostpro.ui.common.backendTitle(it))) }
                        return@buildString
                    }
                    append(methodLabel(ctx, e.method, e.ok))
                    BackendId.of(e.backend)?.let { append(" · "); append(ctx.getString(com.milad.frostpro.ui.common.backendTitle(it))) }
                    if (e.message.isNotBlank()) { append(" · "); append(Reasons.localize(ctx, e.message)) }
                }
            }
            Text(what, style = MaterialTheme.typography.bodySmall, color = if (e.ok) c.onSurfaceVariant else c.error, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        Text(time, style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
    }
}

@Composable
fun StatsScreen() {
    val app = LocalApp.current
    val ui = LocalUi.current
    val ctx = LocalContext.current
    val s by app.data.history.stats.collectAsState()
    var confirmReset by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        RouteHeader(stringResource(R.string.stats), { ui.pop() }, subtitle = stringResource(R.string.stats_since, com.milad.frostpro.ui.common.localDate(s.since))) {
            CircleIconButton(R.drawable.ms_refresh, stringResource(R.string.reset), { confirmReset = true })
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SectionCard(null) {
                Row(Modifier.fillMaxWidth()) {
                    StatBlock(com.milad.frostpro.ui.common.num(s.freezes), stringResource(R.string.stat_freezes), Modifier.weight(1f))
                    StatBlock(com.milad.frostpro.ui.common.num(s.unfreezes), stringResource(R.string.stat_unfreezes), Modifier.weight(1f), color = Color(0xFF00A383))
                    StatBlock(com.milad.frostpro.ui.common.num(s.boosts), stringResource(R.string.stat_boosts), Modifier.weight(1f), color = Color(0xFFF59E0B))
                }
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth()) {
                    StatBlock(com.milad.frostpro.ui.common.num(s.autoRuns), stringResource(R.string.stat_auto), Modifier.weight(1f), color = MaterialTheme.colorScheme.tertiary)
                    StatBlock(com.milad.frostpro.ui.common.AppLocale.size(ctx, s.ramFreedKb * 1024), stringResource(R.string.stat_ram), Modifier.weight(1f), color = MaterialTheme.colorScheme.primary)
                    StatBlock(com.milad.frostpro.ui.common.num(s.failures), stringResource(R.string.stat_failures), Modifier.weight(1f), color = MaterialTheme.colorScheme.error)
                }
            }
            // 1.3.0: apps that came back on their own after FrostPro stopped them
            com.milad.frostpro.ui.common.OffendersCard(StatsPreview.offenders)
            if (s.perBackend.isNotEmpty()) SectionCard(stringResource(R.string.stat_by_backend), icon = R.drawable.ms_speed) {
                val max = s.perBackend.values.maxOrNull()?.coerceAtLeast(1) ?: 1
                s.perBackend.entries.sortedByDescending { it.value }.forEach { (k, v) ->
                    val b = BackendId.of(k)
                    Bar(stringResource(backendTitle(b)), v, v.toFloat() / max, backendColor(b))
                }
            }
            if (s.perApp.isNotEmpty()) SectionCard(stringResource(R.string.stat_top_apps), icon = R.drawable.ms_trending_up) {
                val top = s.perApp.entries.sortedByDescending { it.value }.take(10)
                val max = top.firstOrNull()?.value?.coerceAtLeast(1) ?: 1
                top.forEach { (pkg, v) ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                        AppIcon(pkg, 32.dp)
                        Spacer(Modifier.width(10.dp))
                        Box(Modifier.weight(1f)) { Bar(app.engine.inspector.label(pkg), v, v.toFloat() / max, MaterialTheme.colorScheme.primary) }
                    }
                }
            }
            if (s.freezes == 0 && s.boosts == 0) EmptyHint(R.drawable.ms_insights, stringResource(R.string.stats_empty))
        }
    }
    if (confirmReset) AlertDialog(
        onDismissRequest = { confirmReset = false },
        title = { Text(stringResource(R.string.reset_stats)) },
        confirmButton = { TextButton(onClick = { app.data.history.resetStats(); com.milad.frostpro.engine.RestartWatch.reset(ctx); confirmReset = false }) { Text(stringResource(R.string.reset)) } },
        dismissButton = { TextButton(onClick = { confirmReset = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun Bar(label: String, value: Int, fraction: Float, color: Color) {
    val anim = remember { Animatable(0f) }
    LaunchedEffect(fraction) { anim.animateTo(fraction, spring(dampingRatio = 0.8f, stiffness = 120f)) }
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row {
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(value.toString(), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(4.dp))
        Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(color.copy(alpha = 0.15f))) {
            Box(Modifier.fillMaxWidth(anim.value.coerceIn(0.02f, 1f)).fillMaxHeight().clip(CircleShape).background(color))
        }
    }
}

/** "force_stop" / "suspend+restrict" / a level key → words in the UI language (1.0.2: was the raw English key). */
private fun methodLabel(ctx: android.content.Context, key: String, ok: Boolean): String =
    if (key == com.milad.frostpro.engine.cache.CacheCleaner.METHOD) ctx.getString(if (ok) R.string.method_clear_cache else R.string.action_cache) else
    key.split('+').filter { it.isNotBlank() }.joinToString(" + ") { k ->
        val level = com.milad.frostpro.engine.Level.entries.firstOrNull { it.key == k }
        val method = com.milad.frostpro.engine.Method.of(k)
        when {
            !ok && level != null -> ctx.getString(com.milad.frostpro.ui.common.levelTitle(level))
            method != null -> ctx.getString(com.milad.frostpro.ui.common.methodTitle(method))
            level != null -> ctx.getString(com.milad.frostpro.ui.common.levelTitle(level))
            else -> k.replace('_', ' ')
        }
    }

/** Screenshot tests put prepared values here (Robolectric has no usage history); null in the app. */
object StatsPreview { @Volatile var offenders: List<com.milad.frostpro.engine.RestartWatch.Offender>? = null }

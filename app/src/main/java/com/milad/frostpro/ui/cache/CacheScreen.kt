package com.milad.frostpro.ui.cache

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.milad.frostpro.R
import com.milad.frostpro.data.Schedule
import com.milad.frostpro.engine.PickerSelection
import com.milad.frostpro.engine.cache.CacheBackend
import com.milad.frostpro.engine.cache.CacheItem
import com.milad.frostpro.engine.cache.CacheSelection
import com.milad.frostpro.ui.LocalUi
import com.milad.frostpro.ui.Route
import com.milad.frostpro.ui.common.AppIcon
import com.milad.frostpro.ui.common.AppLocale
import com.milad.frostpro.ui.common.FrostChip
import com.milad.frostpro.ui.common.LocalApp
import com.milad.frostpro.ui.common.RouteHeader
import com.milad.frostpro.ui.common.SearchPill
import com.milad.frostpro.ui.common.amberInk
import com.milad.frostpro.ui.common.greenInk
import com.milad.frostpro.ui.common.localDate
import com.milad.frostpro.ui.common.pct
import com.milad.frostpro.ui.components.CircleIconButton
import com.milad.frostpro.ui.components.IconTile
import com.milad.frostpro.ui.components.NoticeCard
import com.milad.frostpro.ui.components.SectionCard
import com.milad.frostpro.ui.components.SegmentedChoice
import com.milad.frostpro.ui.components.StatusPill
import com.milad.frostpro.ui.components.SwitchRow
import com.milad.frostpro.ui.components.pressScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Storage of the phone's data partition (bytes): total to available. */
private fun storageNow(): Pair<Long, Long> = runCatching {
    val st = StatFs(Environment.getDataDirectory().path)
    st.totalBytes to st.availableBytes
}.getOrDefault(-1L to -1L)

internal fun openAppInfo(context: Context, pkg: String) {
    runCatching {
        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** Accessibility needs about this long per app (open App info → storage → clear → back). */
internal const val A11Y_MS_PER_APP = 3_500L

/**
 * Clear cache (1.2.0): a scan of every app's cache, a hero with the reclaimable size, the list (filter, sort, search,
 * bulk select, per-app exclusion / App info), the automatic options and a sticky Clean button.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CacheScreen() {
    val app = LocalApp.current
    val ui = LocalUi.current
    val ctx = LocalContext.current
    val cleaner = app.engine.cache
    val scan by cleaner.scan.collectAsState()
    val scanning by cleaner.scanning.collectAsState()
    val scanProgress by cleaner.scanProgress.collectAsState()
    val report by cleaner.lastReport.collectAsState()
    val progress by app.engine.progress.collectAsState()
    val changes by app.engine.changes.collectAsState()
    val exclusions by app.data.settings.cacheExclusions.flow.collectAsState()
    val includeSystem by app.data.settings.cacheIncludeSystem.flow.collectAsState()
    val minMb by app.data.settings.cacheMinMb.flow.collectAsState()
    val lastCleaned by app.data.settings.cacheLastCleaned.flow.collectAsState()
    val totalFreed by app.data.settings.cacheTotalFreed.flow.collectAsState()
    val cacheList by app.data.settings.cacheList.flow.collectAsState()
    var listPicker by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val tick = com.milad.frostpro.ui.setup.rememberResumeTick()
    val backend by produceState<CacheBackend?>(null, changes, tick) { value = cleaner.backend() }

    // Fresh numbers when the screen opens (and after coming back from Usage access settings).
    LaunchedEffect(tick) {
        val s = cleaner.scan.value
        if (!cleaner.scanning.value && (s == null || !s.sizesKnown || System.currentTimeMillis() - s.at > 120_000)) runCatching { cleaner.rescan() }
    }

    var filter by rememberSaveable { mutableStateOf(CacheSelection.Filter.USER) }
    var sort by rememberSaveable { mutableStateOf(CacheSelection.Sort.SIZE) }
    var query by rememberSaveable { mutableStateOf("") }
    var help by remember { mutableStateOf(false) }
    val policy = remember(exclusions, includeSystem, minMb, cacheList) { cleaner.policy() }
    val items = scan?.items.orEmpty()
    // Selection: the automatic targets until the user changes it; recomputed after each clean / rescan.
    var touched by remember { mutableStateOf(false) }
    var sel by remember { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(report) { if (report != null) touched = false }
    LaunchedEffect(scan?.at, report, policy) {
        if (!touched) sel = CacheSelection.autoTargets(items, policy).toSet()
    }
    val shown = remember(items, filter, query, sort) { CacheSelection.visible(items, ctx.packageName, filter, query, sort) }
    val shownPkgs = remember(shown) { shown.map { it.pkg } }
    val maxBytes = remember(items) { items.maxOfOrNull { it.cacheBytes }?.coerceAtLeast(1) ?: 1 }
    val selectedBytes = remember(items, sel) { CacheSelection.selectedBytes(items, sel) }
    val reclaimable = remember(items, policy) { CacheSelection.reclaimable(items, policy) }
    val canClean = backend != null && backend != CacheBackend.NONE
    val busy = progress != null

    if (help) com.milad.frostpro.ui.common.HelpSheet { help = false }
    if (listPicker) com.milad.frostpro.ui.common.AppPickerSheet(
        stringResource(R.string.cache_list_title), cacheList,
        onDone = { app.data.settings.cacheList.value = it; listPicker = false; touched = false },
        onDismiss = { listPicker = false },
        sizes = remember(items) { items.associate { it.pkg to it.cacheBytes } },
    )

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            RouteHeader(stringResource(R.string.cache_title), { ui.pop() }, subtitle = stringResource(R.string.cache_subtitle)) {
                CircleIconButton(R.drawable.ms_info, stringResource(R.string.help_open), { help = true })
                CircleIconButton(R.drawable.ms_refresh, stringResource(R.string.cache_rescan), { scope.launch { runCatching { cleaner.rescan() } } }, enabled = !scanning && !busy)
            }
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = if (canClean) 132.dp else 40.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "hero") {
                    CacheHero(
                        reclaimable = reclaimable, apps = CacheSelection.autoTargets(items, policy).size, known = scan?.sizesKnown != false,
                        scanning = scanning, scanProgress = scanProgress, lastCleaned = lastCleaned, totalFreed = totalFreed,
                    )
                }
                item(key = "notices") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 6.dp)) {
                        if (scan?.sizesKnown == false && !scanning) {
                            NoticeCard(R.drawable.ms_data_usage, stringResource(R.string.cache_usage_needed),
                                MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.secondary) {
                                TextButton(onClick = { com.milad.frostpro.ui.common.openUsageAccess(ctx) }) { Text(stringResource(R.string.usage_card_allow)) }
                            }
                        }
                        BackendNotice(backend) { ui.push(Route.Backends) }
                        val pendingTrial = report?.takeIf { it.trial }
                        if (pendingTrial != null && ui.cacheTrial == null) {
                            NoticeCard(R.drawable.ms_verified_user, stringResource(R.string.cache_trial_notice),
                                MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.tertiary) {
                                TextButton(onClick = { ui.cacheTrial = pendingTrial }) { Text(stringResource(R.string.cache_trial_review)) }
                            }
                        }
                    }
                }
                item(key = "list") {
                    CacheListCard(cacheList, items, known = scan?.sizesKnown != false) { listPicker = true }
                }
                item(key = "controls") {
                    Column(Modifier.padding(top = 8.dp)) {
                        SearchPill(query, { query = it }, stringResource(R.string.search_apps))
                        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            FrostChip(stringResource(R.string.cache_filter_user), filter == CacheSelection.Filter.USER, { filter = CacheSelection.Filter.USER }, icon = R.drawable.ms_person)
                            FrostChip(stringResource(R.string.cache_filter_system), filter == CacheSelection.Filter.SYSTEM, { filter = CacheSelection.Filter.SYSTEM }, icon = R.drawable.ms_android)
                            FrostChip(stringResource(R.string.cache_filter_all), filter == CacheSelection.Filter.ALL, { filter = CacheSelection.Filter.ALL }, icon = R.drawable.ms_apps)
                        }
                        FlowRow(
                            Modifier.fillMaxWidth().padding(top = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            SortToggle(sort) { sort = it }
                            if (canClean) {
                                val inView = PickerSelection.countIn(sel, shownPkgs)
                                BulkChip(R.drawable.ms_select_all, stringResource(R.string.picker_select_all), inView < shownPkgs.size) {
                                    sel = PickerSelection.selectAll(sel, shownPkgs); touched = true
                                }
                                BulkChip(R.drawable.ms_close, stringResource(R.string.picker_deselect_all), inView > 0) {
                                    sel = PickerSelection.deselectAll(sel, shownPkgs); touched = true
                                }
                                BulkChip(R.drawable.ms_flip, stringResource(R.string.picker_invert), shownPkgs.isNotEmpty()) {
                                    sel = PickerSelection.invert(sel, shownPkgs); touched = true
                                }
                            }
                        }
                    }
                }
                if (shown.isEmpty() && !scanning && scan != null) item(key = "empty") {
                    Text(stringResource(R.string.cache_no_match), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp))
                }
                items(shown, key = { it.pkg }) { item ->
                    CacheRow(
                        item = item, maxBytes = maxBytes, checked = item.pkg in sel, selectable = canClean,
                        excluded = item.pkg in exclusions, inList = item.pkg in cacheList,
                        onList = { on -> app.data.settings.toggleIn(app.data.settings.cacheList, item.pkg, on); touched = false },
                        onToggle = { sel = if (item.pkg in sel) sel - item.pkg else sel + item.pkg; touched = true },
                        onExclude = { on -> app.data.settings.toggleIn(app.data.settings.cacheExclusions, item.pkg, on); if (on) sel = sel - item.pkg },
                        onAppInfo = { openAppInfo(ctx, item.pkg) },
                    )
                }
                item(key = "auto") { AutoCard(includeSystem, minMb) }
                item(key = "safe") {
                    Row(Modifier.padding(horizontal = 8.dp, vertical = 10.dp), verticalAlignment = Alignment.Top) {
                        Icon(painterResource(R.drawable.ms_verified_user), null, tint = greenInk(), modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(R.string.cache_safe_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        // Sticky Clean bar (hidden while a batch runs: the progress card takes its place).
        AnimatedVisibility(
            visible = canClean && !busy,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(spring(dampingRatio = 0.8f, stiffness = 500f)) { it } + fadeIn(),
            exit = slideOutVertically(spring(stiffness = 700f)) { it } + fadeOut(),
        ) {
            CleanBar(count = sel.size, bytes = selectedBytes, sizesKnown = scan?.sizesKnown != false) {
                ui.askCleanCache(CacheSelection.runOrder(sel, items.associate { it.pkg to it.cacheBytes }))
            }
        }
    }
}

@Composable
private fun CacheHero(reclaimable: Long, apps: Int, known: Boolean, scanning: Boolean, scanProgress: Float, lastCleaned: Long, totalFreed: Long) {
    val c = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    val storage = remember(lastCleaned, scanning) { storageNow() }
    val used = if (storage.first > 0) 1f - storage.second.toFloat() / storage.first else 0f
    val sweep = remember { Animatable(0f) }
    LaunchedEffect(used) { sweep.animateTo(used, spring(dampingRatio = 0.7f, stiffness = 60f)) }
    Box(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.extraLarge)
            .background(Brush.linearGradient(listOf(lerp(c.primary, c.tertiary, 0.35f), lerp(c.primary, c.tertiary, 0.95f))))
            .padding(20.dp),
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(112.dp), contentAlignment = Alignment.Center) {
                    val track = c.onPrimary.copy(alpha = 0.18f)
                    val glow = c.onPrimary
                    Canvas(Modifier.size(112.dp)) {
                        val stroke = 11.dp.toPx()
                        val inset = stroke / 2
                        val arc = Size(size.width - stroke, size.height - stroke)
                        drawArc(track, 135f, 270f, false, Offset(inset, inset), arc, style = Stroke(stroke, cap = StrokeCap.Round))
                        drawArc(Brush.sweepGradient(listOf(glow.copy(alpha = 0.55f), glow, glow.copy(alpha = 0.55f))), 135f,
                            270f * sweep.value.coerceIn(0f, 1f), false, Offset(inset, inset), arc, style = Stroke(stroke, cap = StrokeCap.Round))
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(painterResource(R.drawable.ms_storage), null, tint = c.onPrimary.copy(alpha = 0.85f), modifier = Modifier.size(18.dp))
                        Text(pct((sweep.value * 100).toInt()), style = MaterialTheme.typography.titleLarge, color = c.onPrimary, fontWeight = FontWeight.ExtraBold)
                        Text(stringResource(R.string.cache_storage_used), style = MaterialTheme.typography.labelSmall, color = c.onPrimary.copy(alpha = 0.8f))
                    }
                }
                Spacer(Modifier.width(18.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.cache_reclaimable), style = MaterialTheme.typography.labelLarge, color = c.onPrimary.copy(alpha = 0.82f))
                    Text(
                        if (known) AppLocale.size(ctx, reclaimable) else "—",
                        style = MaterialTheme.typography.displaySmall, color = c.onPrimary, fontWeight = FontWeight.ExtraBold, maxLines = 1,
                        modifier = Modifier.animateContentSize(),
                    )
                    if (known) Text(pluralStringResource(R.plurals.cache_apps, apps, apps), style = MaterialTheme.typography.bodyMedium, color = c.onPrimary.copy(alpha = 0.85f))
                    if (storage.first > 0) Text(
                        stringResource(R.string.ram_free_of, AppLocale.size(ctx, storage.second), AppLocale.size(ctx, storage.first)),
                        style = MaterialTheme.typography.bodySmall, color = c.onPrimary.copy(alpha = 0.75f), maxLines = 1,
                    )
                }
            }
            AnimatedVisibility(scanning) {
                Column(Modifier.padding(top = 14.dp)) {
                    LinearWavyProgressIndicator(progress = { scanProgress.coerceIn(0.02f, 1f) }, modifier = Modifier.fillMaxWidth(),
                        color = c.onPrimary, trackColor = c.onPrimary.copy(alpha = 0.2f))
                    Spacer(Modifier.height(6.dp))
                    Text(stringResource(R.string.cache_home_scanning), style = MaterialTheme.typography.labelMedium, color = c.onPrimary.copy(alpha = 0.85f))
                }
            }
            if (!scanning) {
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HeroPill(R.drawable.ms_history, if (lastCleaned > 0) stringResource(R.string.cache_last_cleaned, localDate(lastCleaned, dateStyle = android.icu.text.DateFormat.SHORT))
                        else stringResource(R.string.cache_home_never), Modifier.weight(1f, fill = false))
                    if (totalFreed > 0) HeroPill(R.drawable.ms_trending_up, stringResource(R.string.cache_total_freed, AppLocale.size(ctx, totalFreed)), Modifier.weight(1f, fill = false))
                }
            }
        }
    }
}

@Composable
private fun HeroPill(icon: Int, text: String, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    Row(modifier.clip(CircleShape).background(c.onPrimary.copy(alpha = 0.16f)).padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(icon), null, tint = c.onPrimary, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = c.onPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun BackendNotice(backend: CacheBackend?, onSetup: () -> Unit) {
    val c = MaterialTheme.colorScheme
    when (backend) {
        null -> {}
        CacheBackend.SHIZUKU -> NoticeCard(R.drawable.ms_bolt, stringResource(R.string.cache_backend_shizuku), c.primaryContainer, c.primary)
        CacheBackend.ROOT -> NoticeCard(R.drawable.ms_bolt, stringResource(R.string.cache_backend_root), c.primaryContainer, c.primary)
        CacheBackend.ACCESSIBILITY -> NoticeCard(R.drawable.ms_touch_app, stringResource(R.string.cache_backend_a11y), c.tertiaryContainer, c.tertiary)
        CacheBackend.NONE -> NoticeCard(R.drawable.ms_warning, stringResource(R.string.cache_backend_none), c.errorContainer, c.error) {
            TextButton(onClick = onSetup) { Text(stringResource(R.string.set_up)) }
        }
    }
}

@Composable
private fun SortToggle(sort: CacheSelection.Sort, onChange: (CacheSelection.Sort) -> Unit) {
    val c = MaterialTheme.colorScheme
    val bySize = sort == CacheSelection.Sort.SIZE
    Row(
        Modifier.clip(CircleShape).border(1.dp, c.outlineVariant, CircleShape)
            .clickable { onChange(if (bySize) CacheSelection.Sort.NAME else CacheSelection.Sort.SIZE) }
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(if (bySize) R.drawable.ms_sort else R.drawable.ms_sort_by_alpha), null, tint = c.primary, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(stringResource(if (bySize) R.string.cache_sort_size else R.string.cache_sort_name), style = MaterialTheme.typography.labelLarge, color = c.primary)
    }
}

@Composable
private fun BulkChip(icon: Int, text: String, enabled: Boolean, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val fg = if (enabled) c.primary else c.onSurfaceVariant.copy(alpha = 0.5f)
    Row(
        Modifier.clip(CircleShape).border(1.dp, if (enabled) c.outlineVariant else c.outlineVariant.copy(alpha = 0.5f), CircleShape)
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), null, tint = fg, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, color = fg, maxLines = 1)
    }
}

/** One app: icon, name, size with a bar relative to the biggest cache, exclusion pill, checkbox (or App info). */
@Composable
private fun CacheRow(
    item: CacheItem, maxBytes: Long, checked: Boolean, selectable: Boolean, excluded: Boolean,
    inList: Boolean, onList: (Boolean) -> Unit,
    onToggle: () -> Unit, onExclude: (Boolean) -> Unit, onAppInfo: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    val haptics = LocalHapticFeedback.current
    var menu by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val frac by animateFloatAsState(if (item.cacheBytes > 0) (item.cacheBytes.toFloat() / maxBytes).coerceIn(0.02f, 1f) else 0f, spring(stiffness = 300f), label = "bar")
    val bg = if (checked && selectable) c.primaryContainer.copy(alpha = 0.38f) else c.surfaceContainerLow
    Row(
        Modifier.fillMaxWidth().pressScale(interaction, 0.985f).clip(RoundedCornerShape(22.dp)).background(bg)
            .clickable(interaction, ripple()) { if (selectable) { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick); onToggle() } else onAppInfo() }
            .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(item.pkg, 44.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(item.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (inList) { Spacer(Modifier.width(6.dp)); StatusPill(stringResource(R.string.cache_in_list), c.primary.copy(alpha = 0.14f), c.primary) }
                if (excluded) { Spacer(Modifier.width(6.dp)); StatusPill(stringResource(R.string.cache_excluded), amberInk().copy(alpha = 0.14f), amberInk()) }
            }
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when {
                        item.cacheBytes < 0 -> stringResource(R.string.cache_size_unknown)
                        item.cacheBytes == 0L -> stringResource(R.string.cache_none)
                        else -> AppLocale.size(ctx, item.cacheBytes)
                    },
                    style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
                    color = if (item.cacheBytes > 50_000_000) c.primary else c.onSurfaceVariant,
                    modifier = Modifier.widthIn(min = 64.dp),
                )
                Spacer(Modifier.width(8.dp))
                if (item.cacheBytes > 0) Box(Modifier.weight(1f).height(6.dp).clip(CircleShape).background(c.surfaceContainerHighest)) {
                    Box(Modifier.fillMaxWidth(frac).height(6.dp).clip(CircleShape)
                        .background(Brush.horizontalGradient(listOf(c.primary.copy(alpha = 0.55f), c.primary))))
                } else Spacer(Modifier.weight(1f))
            }
        }
        Spacer(Modifier.width(4.dp))
        Box {
            Icon(painterResource(R.drawable.ms_more_vert), stringResource(R.string.cache_app_info),
                Modifier.size(40.dp).clip(CircleShape).clickable { menu = true }.padding(9.dp), tint = c.onSurfaceVariant)
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(if (inList) R.string.cache_list_remove else R.string.cache_list_add)) },
                    leadingIcon = { Icon(painterResource(if (inList) R.drawable.ms_close else R.drawable.ms_checklist), null) },
                    onClick = { menu = false; onList(!inList) },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(if (excluded) R.string.cache_include else R.string.cache_exclude)) },
                    leadingIcon = { Icon(painterResource(if (excluded) R.drawable.ms_check else R.drawable.ms_shield), null) },
                    onClick = { menu = false; onExclude(!excluded) },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.cache_app_info)) },
                    leadingIcon = { Icon(painterResource(R.drawable.ms_open_in_new), null) },
                    onClick = { menu = false; onAppInfo() },
                )
            }
        }
        if (selectable) Checkbox(checked = checked, onCheckedChange = { onToggle() })
        else Icon(painterResource(R.drawable.ms_open_in_new), null, Modifier.padding(end = 10.dp).size(20.dp), tint = c.primary)
    }
}

/** Automatic clean: schedule (off / daily / weekly), system apps, minimum size. */
@Composable
private fun AutoCard(includeSystem: Boolean, minMb: Int) {
    val app = LocalApp.current
    val ui = LocalUi.current
    val ctx = LocalContext.current
    val schedules by app.data.schedules.schedules.collectAsState()
    val existing = schedules.firstOrNull { it.action == "cache" }
    val mode = when {
        existing == null || !existing.enabled -> "off"
        existing.days and 0x7F == 0x7F -> "daily"
        else -> "weekly"
    }
    val name = stringResource(R.string.cache_schedule_name)
    SectionCard(stringResource(R.string.cache_auto_title), icon = R.drawable.ms_schedule, modifier = Modifier.padding(top = 8.dp)) {
        Text(stringResource(R.string.cache_schedule), style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(8.dp))
        SegmentedChoice(
            listOf("off" to stringResource(R.string.cache_schedule_off), "daily" to stringResource(R.string.cache_schedule_daily), "weekly" to stringResource(R.string.cache_schedule_weekly)),
            mode,
            { m ->
                val base = existing ?: Schedule(Schedule.newId(), name, true, "cache", "list", 20, 0, 0x7F)
                // weekly = Friday (the weekend day in Iran; editable in Schedules)
                val s = when (m) {
                    "off" -> base.copy(enabled = false)
                    "daily" -> base.copy(enabled = true, days = 0x7F)
                    else -> base.copy(enabled = true, days = if (base.days != 0x7F && base.days != 0) base.days else 1 shl 4)
                }
                app.data.schedules.upsert(s)
                com.milad.frostpro.core.Schedules.schedule(ctx, s)
            },
        )
        if (existing != null && existing.enabled) {
            Spacer(Modifier.height(6.dp))
            val time = String.format(AppLocale.get(), "%02d:%02d", existing.hour, existing.minute)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.cache_schedule_at, time), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                TextButton(onClick = { ui.push(Route.ScheduleEdit(existing.id)) }) { Text(stringResource(R.string.edit_schedule)) }
            }
        }
        Spacer(Modifier.height(10.dp))
        val hasList by app.data.settings.cacheList.flow.collectAsState()
        if (hasList.isNotEmpty()) Text(stringResource(R.string.cache_list_rules_note), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.tertiary, modifier = Modifier.padding(bottom = 6.dp))
        SwitchRow(stringResource(R.string.cache_include_system), null, includeSystem, { app.data.settings.cacheIncludeSystem.value = it })
        Spacer(Modifier.height(6.dp))
        Text(stringResource(R.string.cache_min_label), style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(8.dp))
        SegmentedChoice(
            listOf(1, 10, 50).map { "$it" to AppLocale.size(ctx, it * 1_000_000L) },
            "$minMb",
            { app.data.settings.cacheMinMb.value = it.toInt() },
        )
    }
}

/** Sticky bottom bar: "12 selected · 1.2 GB" + Clean. */
@Composable
private fun CleanBar(count: Int, bytes: Long, sizesKnown: Boolean, onClean: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    val haptics = LocalHapticFeedback.current
    Surface(
        Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp).widthIn(max = 560.dp)
            .shadow(14.dp, RoundedCornerShape(30.dp), ambientColor = Color.Black.copy(alpha = 0.2f), spotColor = Color.Black.copy(alpha = 0.24f)),
        shape = RoundedCornerShape(30.dp), color = c.surfaceContainerHigh,
    ) {
        Row(Modifier.padding(start = 18.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconTile(R.drawable.ms_cleaning_services, c.primaryContainer, c.onPrimaryContainer, 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                if (count == 0) Text(stringResource(R.string.cache_clean_pick), style = MaterialTheme.typography.titleSmall, maxLines = 2)
                else {
                    Text(if (sizesKnown) AppLocale.size(ctx, bytes) else "—", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                    Text(pluralStringResource(R.plurals.cache_apps, count, count), style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant, maxLines = 1)
                }
            }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = { haptics.performHapticFeedback(HapticFeedbackType.Confirm); onClean() },
                enabled = count > 0, shape = CircleShape, modifier = Modifier.height(52.dp),
            ) {
                Icon(painterResource(R.drawable.ms_cleaning_services), null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.cache_home_clean), style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}

/** "Clear the cache of 12 apps?" with the size and, for Accessibility, the time it takes. */
@Composable
fun CacheConfirmDialog(pkgs: List<String>, onStart: () -> Unit, onDismiss: () -> Unit) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val scan by app.engine.cache.scan.collectAsState()
    val bytes = remember(scan, pkgs) { CacheSelection.selectedBytes(scan?.items.orEmpty(), pkgs.toSet()) }
    val backend by produceState<CacheBackend?>(null) { value = withContext(Dispatchers.IO) { app.engine.cache.backend() } }
    val labels = remember(pkgs) { pkgs.take(5).map { app.engine.inspector.label(it) } }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(painterResource(R.drawable.ms_cleaning_services), null) },
        title = { Text(pluralStringResource(R.plurals.cache_confirm_title, pkgs.size, pkgs.size)) },
        text = {
            Column {
                Text(stringResource(R.string.cache_confirm_text, if (scan?.sizesKnown != false) AppLocale.size(ctx, bytes) else "—"), style = MaterialTheme.typography.bodyMedium)
                if (labels.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    val sep = if (AppLocale.isPersian()) "، " else ", "
                    Text(com.milad.frostpro.ui.kit.TextBidi.join(labels + if (pkgs.size > labels.size) listOf("…") else emptyList(), AppLocale.isRtl(), sep),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3)
                }
                if (backend == CacheBackend.ACCESSIBILITY) {
                    Spacer(Modifier.height(10.dp))
                    val ms = pkgs.size * A11Y_MS_PER_APP
                    val eta = if (ms >= 90_000) stringResource(R.string.cache_minutes, AppLocale.num((ms + 30_000) / 60_000))
                        else stringResource(R.string.cache_seconds, AppLocale.num(((ms + 4_999) / 5_000) * 5))
                    Text(stringResource(R.string.cache_confirm_a11y, eta), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
                }
            }
        },
        confirmButton = { Button(onClick = onStart) { Text(stringResource(R.string.cache_home_clean)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** The saved Cache list («فهرست کش»): how many apps, how much they hold, and Make / Edit (the Freeze-list picker). */
@Composable
private fun CacheListCard(list: Set<String>, items: List<CacheItem>, known: Boolean, onEdit: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    val bytes = remember(list, items) { CacheSelection.listBytes(items, list) }
    SectionCard(stringResource(R.string.cache_list_title), icon = R.drawable.ms_checklist, modifier = Modifier.padding(top = 8.dp)) {
        if (list.isEmpty()) {
            Text(stringResource(R.string.cache_list_empty), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(pluralStringResource(R.plurals.cache_apps, list.size, list.size), style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold, maxLines = 1)
                if (known) {
                    Spacer(Modifier.width(10.dp))
                    StatusPill(stringResource(R.string.cache_home_reclaimable, AppLocale.size(ctx, bytes)), c.primary.copy(alpha = 0.14f), c.primary)
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.cache_list_hint), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
        }
        Spacer(Modifier.height(8.dp))
        FilledTonalButton(onClick = onEdit, shape = CircleShape) {
            Icon(painterResource(if (list.isEmpty()) R.drawable.ms_add else R.drawable.ms_edit), null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(if (list.isEmpty()) R.string.cache_list_make else R.string.cache_list_edit))
        }
    }
}

/**
 * 1.2.0 safety: the first Accessibility clean on this phone cleaned ONE app. Shows what happened to it, a shortcut to
 * its App info (to check that its data is still there), and lets the user continue with the others or stop.
 */
@Composable
fun CacheTrialDialog(r: com.milad.frostpro.engine.cache.CacheReport, onContinue: () -> Unit, onStop: () -> Unit) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val tested = r.results.firstOrNull { it !is com.milad.frostpro.engine.cache.CacheResult.Skipped || it.reason != com.milad.frostpro.engine.cache.CacheText.TRIAL_WAIT }
    val label = tested?.let { app.engine.inspector.label(it.pkg) } ?: ""
    val ok = tested is com.milad.frostpro.engine.cache.CacheResult.Cleaned
    val left = r.trialRemaining.size
    AlertDialog(
        onDismissRequest = {},
        icon = { Icon(painterResource(R.drawable.ms_verified_user), null) },
        title = { Text(stringResource(R.string.cache_trial_title)) },
        text = {
            Column {
                Text(stringResource(R.string.cache_trial_text, label), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(10.dp))
                val outcome = when (tested) {
                    is com.milad.frostpro.engine.cache.CacheResult.Cleaned ->
                        if (tested.freedBytes > 0) stringResource(R.string.reason_cache_freed, AppLocale.size(ctx, tested.freedBytes))
                        else com.milad.frostpro.ui.common.Reasons.localize(ctx, tested.note ?: com.milad.frostpro.engine.cache.CacheText.NOTHING)
                    is com.milad.frostpro.engine.cache.CacheResult.Failed -> com.milad.frostpro.ui.common.Reasons.localize(ctx, tested.error)
                    is com.milad.frostpro.engine.cache.CacheResult.Skipped -> com.milad.frostpro.ui.common.Reasons.localize(ctx, tested.reason)
                    null -> ""
                }
                Text(
                    if (ok) stringResource(R.string.cache_trial_result, outcome) else stringResource(R.string.cache_trial_failed, outcome),
                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                    color = if (ok) greenInk() else MaterialTheme.colorScheme.error,
                )
                if (ok && left > 0) {
                    Spacer(Modifier.height(6.dp))
                    Text(stringResource(R.string.cache_trial_left, pluralStringResource(R.plurals.cache_apps, left, left)),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (tested != null) TextButton(onClick = { openAppInfo(ctx, tested.pkg) }, modifier = Modifier.padding(top = 4.dp)) {
                    Icon(painterResource(R.drawable.ms_open_in_new), null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.cache_app_info))
                }
            }
        },
        confirmButton = {
            if (ok) Button(onClick = onContinue) { Text(stringResource(if (left > 0) R.string.cache_trial_continue else R.string.cache_trial_done)) }
        },
        dismissButton = { TextButton(onClick = onStop) { Text(stringResource(R.string.cache_trial_stop)) } },
    )
}

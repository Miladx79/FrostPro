package com.milad.frostpro.ui.apps

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.milad.frostpro.R
import com.milad.frostpro.core.AppInfo
import com.milad.frostpro.engine.BackendId
import com.milad.frostpro.engine.Method
import com.milad.frostpro.ui.LocalUi
import com.milad.frostpro.ui.common.AppIconBadged
import com.milad.frostpro.ui.common.FrostChip
import com.milad.frostpro.ui.common.LocalApp
import com.milad.frostpro.ui.common.SearchPill
import com.milad.frostpro.ui.common.TabHeader
import com.milad.frostpro.ui.common.backendColor
import com.milad.frostpro.ui.common.backendTitle
import com.milad.frostpro.ui.common.kbText
import com.milad.frostpro.ui.common.methodTitle
import com.milad.frostpro.ui.components.CircleIconButton
import com.milad.frostpro.ui.components.EmptyHint
import com.milad.frostpro.ui.components.LtrText
import com.milad.frostpro.ui.components.StatusPill
import com.milad.frostpro.ui.components.navClearance
import com.milad.frostpro.ui.components.pressScale

enum class AppFilter(val label: Int, val icon: Int) {
    USER(R.string.filter_user, R.drawable.ms_person),
    ALL(R.string.filter_all, R.drawable.ms_apps),
    SYSTEM(R.string.filter_system, R.drawable.ms_android),
    RUNNING(R.string.filter_running, R.drawable.ms_bolt),
    FROZEN(R.string.filter_frozen, R.drawable.ms_ac_unit),
    LIST(R.string.filter_list, R.drawable.ms_checklist),
    EXCEPTIONS(R.string.filter_exceptions, R.drawable.ms_shield),
}

enum class AppSort(val key: String, val label: Int) {
    NAME("name", R.string.sort_name),
    RAM("ram", R.string.sort_ram),
    LAST_USED("last_used", R.string.sort_last_used),
    INSTALLED("installed", R.string.sort_installed),
    UPDATED("updated", R.string.sort_updated),
    SIZE("size", R.string.sort_size),
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppsScreen() {
    val app = LocalApp.current
    val ui = LocalUi.current
    val ctx = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val apps by app.apps.apps.collectAsState()
    val running by app.apps.running.collectAsState()
    val lastUsed by app.apps.lastUsed.collectAsState()
    val records by app.data.frozen.records.collectAsState()
    val list by app.data.settings.frostList.flow.collectAsState()
    val exceptions by app.data.settings.exceptions.flow.collectAsState()
    val sortKey by app.data.settings.sortBy.flow.collectAsState()
    val desc by app.data.settings.sortDesc.flow.collectAsState()
    val layout by app.data.settings.appsLayout.flow.collectAsState()

    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(AppFilter.USER) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var sortSheet by remember { mutableStateOf(false) }
    var groupPicker by remember { mutableStateOf(false) }
    var levelPicker by remember { mutableStateOf<Set<String>?>(null) }
    val selecting = selected.isNotEmpty()
    LaunchedEffect(selecting) { ui.selecting = selecting }
    BackHandler(selecting) { selected = emptySet() }

    val sort = AppSort.entries.firstOrNull { it.key == sortKey } ?: AppSort.NAME
    val shown = remember(apps, running, lastUsed, query, filter, sort, desc, list, exceptions) {
        val all = apps.orEmpty().filter { it.pkg != ctx.packageName }
        val q = query.trim().lowercase()
        val r = running
        all.asSequence()
            .filter { a ->
                when (filter) {
                    AppFilter.USER -> !a.system
                    AppFilter.ALL -> true
                    AppFilter.SYSTEM -> a.system
                    AppFilter.RUNNING -> if (r != null) a.pkg in r else !a.stopped && a.launchable
                    AppFilter.FROZEN -> a.frozen
                    AppFilter.LIST -> a.pkg in list
                    AppFilter.EXCEPTIONS -> a.pkg in exceptions
                }
            }
            .filter { q.isEmpty() || it.label.lowercase().contains(q) || it.pkg.lowercase().contains(q) }
            .let { s ->
                val sorted = when (sort) {
                    AppSort.NAME -> s.sortedBy { it.label.lowercase() }
                    AppSort.RAM -> s.sortedByDescending { r?.get(it.pkg) ?: 0L }
                    AppSort.LAST_USED -> s.sortedByDescending { lastUsed[it.pkg] ?: 0L }
                    AppSort.INSTALLED -> s.sortedByDescending { it.installedAt }
                    AppSort.UPDATED -> s.sortedByDescending { it.updatedAt }
                    AppSort.SIZE -> s.sortedByDescending { it.sizeBytes }
                }
                if (desc) sorted.toList().reversed() else sorted.toList()
            }
    }
    val counts = remember(apps, running, list, exceptions) {
        val all = apps.orEmpty()
        mapOf(
            AppFilter.RUNNING to (running?.let { r -> all.count { it.pkg in r } } ?: all.count { !it.stopped && it.launchable }),
            AppFilter.FROZEN to all.count { it.frozen },
            AppFilter.LIST to list.size,
            AppFilter.EXCEPTIONS to exceptions.size,
        )
    }

    fun toggleSelect(pkg: String) {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        selected = if (pkg in selected) selected - pkg else selected + pkg
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            if (selecting) {
                TabHeader(pluralStringResource(R.plurals.selected_count, selected.size, selected.size)) {
                    CircleIconButton(R.drawable.ms_select_all, stringResource(R.string.select_all), { selected = shown.map { it.pkg }.toSet() })
                    CircleIconButton(R.drawable.ms_close, stringResource(R.string.close), { selected = emptySet() })
                }
            } else {
                TabHeader(stringResource(R.string.nav_apps), pluralStringResource(R.plurals.apps_count, shown.size, shown.size)) {
                    CircleIconButton(if (layout == "grid") R.drawable.ms_view_agenda else R.drawable.ms_grid_view, stringResource(R.string.layout), {
                        app.data.settings.appsLayout.value = if (layout == "grid") "list" else "grid"
                    })
                    CircleIconButton(R.drawable.ms_sort, stringResource(R.string.sort), { sortSheet = true })
                }
            }
            SearchPill(query, { query = it }, stringResource(R.string.search_apps), Modifier.padding(horizontal = 16.dp))
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AppFilter.entries.forEach { f ->
                    FrostChip(stringResource(f.label), filter == f, { filter = f }, icon = f.icon, count = counts[f]?.takeIf { it > 0 })
                }
            }
            if (apps == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    androidx.compose.material3.CircularProgressIndicator()
                }
            } else if (shown.isEmpty()) {
                EmptyHint(
                    if (filter == AppFilter.FROZEN) R.drawable.ms_ac_unit else R.drawable.ms_search,
                    stringResource(if (query.isNotEmpty()) R.string.empty_search else R.string.empty_filter),
                )
            } else if (layout == "grid") {
                LazyVerticalGrid(
                    GridCells.Adaptive(88.dp), Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = navClearance()),
                ) {
                    items(shown, key = { it.pkg }) { a ->
                        AppCell(a, a.pkg in selected, Modifier.animateItem(placementSpec = spring(0.8f, 380f)),
                            onClick = { if (selecting) toggleSelect(a.pkg) else ui.detail = a.pkg },
                            onLongClick = { toggleSelect(a.pkg) })
                    }
                }
            } else {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = navClearance())) {
                    items(shown, key = { it.pkg }) { a ->
                        AppRow(
                            a, selected = a.pkg in selected, inList = a.pkg in list, exception = a.pkg in exceptions,
                            ramKb = running?.get(a.pkg), method = Method.of(records[a.pkg]?.method), backend = BackendId.of(records[a.pkg]?.backend),
                            modifier = Modifier.animateItem(placementSpec = spring(0.8f, 380f)),
                            onClick = { if (selecting) toggleSelect(a.pkg) else ui.detail = a.pkg },
                            onLongClick = { toggleSelect(a.pkg) },
                            onToggle = { if (a.frozen) ui.unfreeze(listOf(a.pkg)) else ui.freeze(listOf(a.pkg)) },
                        )
                    }
                }
            }
        }
        AnimatedVisibility(
            selecting, modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(spring(dampingRatio = 0.75f, stiffness = 500f)) { it } + fadeIn(),
            exit = slideOutVertically(spring(stiffness = 700f)) { it } + fadeOut(),
        ) {
            SelectionBar(
                onFreeze = { ui.freeze(selected); selected = emptySet() },
                onFreezeLevel = { levelPicker = selected },
                onUnfreeze = { ui.unfreeze(selected.filter { p -> apps?.firstOrNull { it.pkg == p }?.frozen == true }); selected = emptySet() },
                onList = {
                    val s = app.data.settings
                    val allIn = selected.all { it in list }
                    s.frostList.value = if (allIn) list - selected else list + selected
                    selected = emptySet()
                },
                onException = {
                    val s = app.data.settings
                    val allIn = selected.all { it in exceptions }
                    s.exceptions.value = if (allIn) exceptions - selected else exceptions + selected
                    selected = emptySet()
                },
                onGroup = { groupPicker = true },
            )
        }
    }

    if (sortSheet) SortSheet(sort, desc, hasRam = running != null, onSort = { app.data.settings.sortBy.value = it.key },
        onDesc = { app.data.settings.sortDesc.value = it }, onDismiss = { sortSheet = false })
    if (groupPicker) GroupPickerDialog(onPick = { id -> app.data.groups.addTo(id, selected); selected = emptySet(); groupPicker = false },
        onNew = { groupPicker = false; ui.push(com.milad.frostpro.ui.Route.GroupEdit(null)) }, onDismiss = { groupPicker = false })
    levelPicker?.let { pkgs ->
        LevelPickerDialog(title = stringResource(R.string.freeze_with_level), onPick = { lv -> ui.freeze(pkgs, lv); selected = emptySet(); levelPicker = null },
            onDismiss = { levelPicker = null })
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppRow(
    a: AppInfo, selected: Boolean, inList: Boolean, exception: Boolean, ramKb: Long?, method: Method?, backend: BackendId?,
    modifier: Modifier, onClick: () -> Unit, onLongClick: () -> Unit, onToggle: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    val bg by animateColorAsState(if (selected) c.primaryContainer else Color.Transparent, spring(stiffness = 1200f), label = "rowbg")
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier.fillMaxWidth().padding(vertical = 2.dp).pressScale(interaction, 0.985f).clip(MaterialTheme.shapes.large).background(bg)
            .combinedClickable(interaction, ripple(), onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            AppIconBadged(a.pkg, 46.dp, a.frozen)
            if (selected) Box(Modifier.size(46.dp).clip(CircleShape).background(c.primary.copy(alpha = 0.85f)), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ms_check), null, tint = c.onPrimary)
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(a.label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (a.frozen) c.onSurfaceVariant else c.onSurface, modifier = Modifier.weight(1f, fill = false))
                // 1.3.0: gets push messages (freezing it stops its notifications)
                Spacer(Modifier.width(4.dp))
                com.milad.frostpro.ui.common.PushDot(a.pkg)
            }
            LtrText(a.pkg)
            val pills = buildList<@Composable () -> Unit> {
                if (a.frozen) add { val col = backendColor(backend); StatusPill(stringResource(methodTitle(method ?: inferMethod(a))), col.copy(alpha = 0.15f), col, icon = R.drawable.ms_ac_unit) }
                if (ramKb != null) add { StatusPill(kbText(ctx, ramKb), Color(0xFFF59E0B).copy(alpha = 0.15f), com.milad.frostpro.ui.common.amberInk(), icon = R.drawable.ms_memory) }
                else if (!a.stopped && !a.frozen && a.launchable) add { StatusPill(stringResource(R.string.state_active), Color(0xFFF59E0B).copy(alpha = 0.15f), com.milad.frostpro.ui.common.amberInk()) }
                if (inList) add { StatusPill(stringResource(R.string.state_in_list), c.tertiaryContainer, c.onTertiaryContainer, icon = R.drawable.ms_checklist) }
                if (exception) add { StatusPill(stringResource(R.string.state_exception), c.secondaryContainer, c.onSecondaryContainer, icon = R.drawable.ms_shield) }
            }
            if (pills.isNotEmpty()) {
                Spacer(Modifier.height(5.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { pills.take(3).forEach { it() } }
            }
        }
        Spacer(Modifier.width(8.dp))
        val ti = remember { MutableInteractionSource() }
        Box(
            Modifier.size(44.dp).pressScale(ti, 0.85f).clip(CircleShape)
                .background(if (a.frozen) c.primary else c.surfaceContainerHighest)
                .clickable(ti, ripple(), onClick = onToggle),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(if (a.frozen) R.drawable.ms_lock_open else R.drawable.ms_ac_unit),
                stringResource(if (a.frozen) R.string.action_unfreeze else R.string.action_freeze),
                tint = if (a.frozen) c.onPrimary else c.primary, modifier = Modifier.size(22.dp))
        }
    }
}

fun inferMethod(a: AppInfo): Method = when {
    a.hidden -> Method.HIDE
    a.disabled -> Method.DISABLE
    a.suspended -> Method.SUSPEND
    else -> Method.FORCE_STOP
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppCell(a: AppInfo, selected: Boolean, modifier: Modifier, onClick: () -> Unit, onLongClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val bg by animateColorAsState(if (selected) c.primaryContainer else Color.Transparent, label = "cellbg")
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier.padding(4.dp).pressScale(interaction, 0.94f).clip(MaterialTheme.shapes.large).background(bg)
            .combinedClickable(interaction, ripple(), onClick = onClick, onLongClick = onLongClick).padding(vertical = 10.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AppIconBadged(a.pkg, 52.dp, a.frozen)
        Spacer(Modifier.height(6.dp))
        Text(a.label, style = MaterialTheme.typography.labelMedium, maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis,
            color = if (a.frozen) c.onSurfaceVariant else c.onSurface)
    }
}

@Composable
private fun SelectionBar(onFreeze: () -> Unit, onFreezeLevel: () -> Unit, onUnfreeze: () -> Unit, onList: () -> Unit, onException: () -> Unit, onGroup: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Surface(
        Modifier.navigationBarsPadding().padding(16.dp), shape = MaterialTheme.shapes.extraLarge, color = c.inverseSurface, shadowElevation = 10.dp,
    ) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            BarAction(R.drawable.ms_ac_unit, R.string.action_freeze, onFreeze, onLong = onFreezeLevel)
            BarAction(R.drawable.ms_lock_open, R.string.action_unfreeze, onUnfreeze)
            BarAction(R.drawable.ms_checklist, R.string.action_list, onList)
            BarAction(R.drawable.ms_shield, R.string.action_exception, onException)
            BarAction(R.drawable.ms_category, R.string.action_group, onGroup)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BarAction(icon: Int, label: Int, onClick: () -> Unit, onLong: (() -> Unit)? = null) {
    val c = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    Column(
        Modifier.width(66.dp).pressScale(interaction, 0.9f).clip(MaterialTheme.shapes.large)
            .combinedClickable(interaction, ripple(), onClick = onClick, onLongClick = onLong).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(painterResource(icon), null, tint = c.inverseOnSurface, modifier = Modifier.size(24.dp))
        Spacer(Modifier.height(4.dp))
        Text(stringResource(label), style = MaterialTheme.typography.labelSmall, color = c.inverseOnSurface, maxLines = 1)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SortSheet(sort: AppSort, desc: Boolean, hasRam: Boolean, onSort: (AppSort) -> Unit, onDesc: (Boolean) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
            Text(stringResource(R.string.sort), style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(12.dp))
            AppSort.entries.filter { it != AppSort.RAM || hasRam }.forEach { s ->
                Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable { onSort(s) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = s == sort, onClick = { onSort(s) })
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(s.label), style = MaterialTheme.typography.bodyLarge)
                }
            }
            Spacer(Modifier.height(8.dp))
            com.milad.frostpro.ui.components.SwitchRow(stringResource(R.string.sort_reverse), null, desc, onDesc)
        }
    }
}

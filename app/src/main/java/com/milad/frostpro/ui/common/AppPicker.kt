package com.milad.frostpro.ui.common

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.milad.frostpro.R
import com.milad.frostpro.engine.PickerSelection
import com.milad.frostpro.ui.components.LtrText

/**
 * Multi-select app picker in a bottom sheet (search + "User apps" / "All (incl. system)" filter).
 * 1.1.0: Select all / Deselect all / Invert act on the apps currently shown (filter + search) — never on selected apps
 * hidden by the filter; packages that can never run (overlays, libraries) are not offered; a warning when system apps
 * are selected; a "How it works" sheet.
 */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun AppPickerSheet(
    title: String, initial: Set<String>, onDone: (Set<String>) -> Unit, onDismiss: () -> Unit,
    /** 1.2.0 Cache list: each app's cache size (bytes, -1 = unknown); shown on the rows, biggest first. */
    sizes: Map<String, Long>? = null,
    /** 1.3.0: start with these ticked (e.g. the list plus the rarely-used suggestions). */
    preselect: Set<String>? = null,
) {
    var help by remember { mutableStateOf(false) }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        AppPickerContent(title, initial, onDone, onHelp = { help = true }, Modifier.fillMaxHeight(0.92f), sizes = sizes, preselect = preselect)
    }
    if (help) HelpSheet { help = false }
}

/** The picker itself (also rendered without the sheet by the screenshot tests). */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun AppPickerContent(
    title: String, initial: Set<String>, onDone: (Set<String>) -> Unit, onHelp: () -> Unit,
    modifier: Modifier = Modifier, initialSystem: Boolean = false, preselect: Set<String>? = null,
    sizes: Map<String, Long>? = null,
) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val apps by app.apps.apps.collectAsState()
    var sel by remember { mutableStateOf(preselect ?: initial) }
    var query by remember { mutableStateOf("") }
    var system by remember { mutableStateOf(initialSystem) }
    val shown = remember(apps, query, system, sizes) {
        apps.orEmpty().filter {
            it.pkg != ctx.packageName && (
                (it.pkg in initial) || (it.eligible && (system || !it.system))
            )
        }
            .filter { query.isBlank() || it.label.contains(query, true) || it.pkg.contains(query, true) }
            .sortedWith(
                if (sizes != null) compareByDescending<com.milad.frostpro.core.AppInfo> { it.pkg in initial }.thenByDescending { sizes[it.pkg] ?: -1L }.thenBy { it.label.lowercase() }
                else compareByDescending<com.milad.frostpro.core.AppInfo> { it.pkg in initial }.thenBy { it.label.lowercase() },
            )
    }
    val shownPkgs = remember(shown) { shown.map { it.pkg } }
    val systemSel = remember(apps, sel) {
        val sysSet = apps.orEmpty().filter { it.system }.map { it.pkg }.toHashSet()
        PickerSelection.systemSelected(sel) { it in sysSet }
    }
    val inView = PickerSelection.countIn(sel, shownPkgs)
    run {
        Column(modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleLarge)
                    Text(pluralStringResource(R.plurals.selected_count, sel.size, sel.size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(painterResource(R.drawable.ms_info), stringResource(R.string.help_open),
                    Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onHelp).padding(9.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(6.dp))
                Button(onClick = { onDone(sel) }, shape = CircleShape) { Text(stringResource(R.string.done)) }
            }
            Spacer(Modifier.height(12.dp))
            SearchPill(query, { query = it }, stringResource(R.string.search_apps))
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FrostChip(stringResource(R.string.picker_filter_user), !system, { system = false }, icon = R.drawable.ms_person)
                FrostChip(stringResource(R.string.picker_filter_all), system, { system = true }, icon = R.drawable.ms_apps)
            }
            Text(stringResource(if (system) R.string.picker_hint_all else R.string.picker_hint_user),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp, start = 4.dp, end = 4.dp))
            androidx.compose.foundation.layout.FlowRow(
                Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                BulkChip(R.drawable.ms_select_all, stringResource(R.string.picker_select_all), enabled = inView < shownPkgs.size) {
                    sel = PickerSelection.selectAll(sel, shownPkgs)
                }
                BulkChip(R.drawable.ms_close, stringResource(R.string.picker_deselect_all), enabled = inView > 0) {
                    sel = PickerSelection.deselectAll(sel, shownPkgs)
                }
                BulkChip(R.drawable.ms_flip, stringResource(R.string.picker_invert), enabled = shownPkgs.isNotEmpty()) {
                    sel = PickerSelection.invert(sel, shownPkgs)
                }
            }
            if (systemSel > 0) {
                com.milad.frostpro.ui.components.NoticeCard(R.drawable.ms_warning, stringResource(R.string.picker_system_warning, systemSel),
                    MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.tertiary, Modifier.padding(vertical = 4.dp))
            }
            LazyColumn(Modifier.weight(1f).navigationBarsPadding()) {
                items(shown, key = { it.pkg }) { a ->
                    val checked = a.pkg in sel
                    Row(
                        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
                            .clickable { sel = if (checked) sel - a.pkg else sel + a.pkg }.padding(vertical = 8.dp, horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AppIcon(a.pkg, 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(a.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            LtrText(a.pkg)
                        }
                        if (sizes != null) {
                            val b = sizes[a.pkg]
                            Text(
                                when {
                                    b == null || b < 0 -> "—"
                                    b == 0L -> stringResource(R.string.cache_none)
                                    else -> AppLocale.size(ctx, b)
                                },
                                style = MaterialTheme.typography.labelLarge,
                                color = if ((b ?: 0) > 50_000_000) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1, modifier = Modifier.padding(horizontal = 6.dp),
                            )
                        }
                        Checkbox(checked = checked, onCheckedChange = { sel = if (checked) sel - a.pkg else sel + a.pkg })
                    }
                }
            }
        }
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

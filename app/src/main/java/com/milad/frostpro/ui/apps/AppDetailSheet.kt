package com.milad.frostpro.ui.apps

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.milad.frostpro.R
import com.milad.frostpro.core.Shortcuts
import com.milad.frostpro.engine.BackendId
import com.milad.frostpro.engine.Level
import com.milad.frostpro.engine.Method
import com.milad.frostpro.ui.LocalUi
import com.milad.frostpro.ui.common.AppIconBadged
import com.milad.frostpro.ui.common.LocalApp
import com.milad.frostpro.ui.common.backendColor
import com.milad.frostpro.ui.common.backendIcon
import com.milad.frostpro.ui.common.backendTitle
import com.milad.frostpro.ui.common.kbText
import com.milad.frostpro.ui.common.levelColor
import com.milad.frostpro.ui.common.levelDesc
import com.milad.frostpro.ui.common.levelIcon
import com.milad.frostpro.ui.common.levelTitle
import com.milad.frostpro.ui.common.methodTitle
import com.milad.frostpro.ui.components.ClickRow
import com.milad.frostpro.ui.components.IconTile
import com.milad.frostpro.ui.components.LtrText
import com.milad.frostpro.ui.components.NoticeCard
import com.milad.frostpro.ui.components.StatusPill
import com.milad.frostpro.ui.components.SwitchRow

/** Everything about one app: state, how it was frozen, and every action. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppDetailSheet(pkg: String, onDismiss: () -> Unit) {
    val app = LocalApp.current
    val ui = LocalUi.current
    val ctx = LocalContext.current
    val apps by app.apps.apps.collectAsState()
    val running by app.apps.running.collectAsState()
    val records by app.data.frozen.records.collectAsState()
    val list by app.data.settings.frostList.flow.collectAsState()
    val exceptions by app.data.settings.exceptions.flow.collectAsState()
    val perApp by app.data.settings.perAppLevel.flow.collectAsState()
    val groups by app.data.groups.groups.collectAsState()
    val a = apps?.firstOrNull { it.pkg == pkg }
    val rec = records[pkg]
    val protected = remember(pkg) { app.engine.guard.isProtected(pkg, app.data.settings.protectDefaults.value) }
    var levelDialog by remember { mutableStateOf(false) }
    var overrideDialog by remember { mutableStateOf(false) }
    var pushCheck by remember { mutableStateOf<Set<String>?>(null) }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val c = MaterialTheme.colorScheme

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIconBadged(pkg, 64.dp, a?.frozen == true)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(a?.label ?: pkg, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    LtrText(pkg)
                    if (a != null) LtrText(listOfNotNull(a.version.takeIf { it.isNotBlank() }, "SDK ${a.targetSdk}",
                        com.milad.frostpro.ui.common.AppLocale.size(ctx, a.sizeBytes)).joinToString(" · "))
                }
            }
            Spacer(Modifier.height(14.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (a?.frozen == true) StatusPill(stringResource(R.string.state_frozen), c.primaryContainer, c.onPrimaryContainer, icon = R.drawable.ms_ac_unit)
                else if (a?.stopped == true) StatusPill(stringResource(R.string.state_stopped), c.surfaceContainerHighest, c.onSurfaceVariant, icon = R.drawable.ms_power_settings_new)
                else StatusPill(stringResource(R.string.state_active), Color(0xFFF59E0B).copy(alpha = 0.16f), com.milad.frostpro.ui.common.amberInk(), icon = R.drawable.ms_bolt)
                running?.get(pkg)?.let { StatusPill(kbText(ctx, it), c.secondaryContainer, c.onSecondaryContainer, icon = R.drawable.ms_memory) }
                if (a?.system == true) StatusPill(stringResource(R.string.filter_system), c.surfaceContainerHighest, c.onSurfaceVariant, icon = R.drawable.ms_android)
                if (protected) StatusPill(stringResource(R.string.state_protected), c.errorContainer, c.onErrorContainer, icon = R.drawable.ms_verified_user)
            }
            // 1.3.0: what can wake this app up by itself
            Spacer(Modifier.height(12.dp))
            com.milad.frostpro.ui.common.WakeChips(pkg, AppDetailPreview.wake)
            if (rec != null) {
                Spacer(Modifier.height(12.dp))
                val b = BackendId.of(rec.backend)
                val col = backendColor(b)
                Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(col.copy(alpha = 0.10f)).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconTile(backendIcon(b), col.copy(alpha = 0.2f), col, 40.dp)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(stringResource(R.string.frozen_by, stringResource(methodTitle(Method.of(rec.method))), stringResource(backendTitle(b))), style = MaterialTheme.typography.bodyMedium)
                        Text(android.text.format.DateUtils.getRelativeTimeSpanString(rec.frozenAt).toString(), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                    }
                }
            }
            if (protected) {
                Spacer(Modifier.height(12.dp))
                NoticeCard(R.drawable.ms_verified_user, stringResource(R.string.protected_explain), c.errorContainer, c.error)
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (a?.frozen == true) {
                    Button(onClick = { ui.unfreeze(listOf(pkg)); onDismiss() }, Modifier.weight(1f).height(52.dp), shape = CircleShape) {
                        Icon(painterResource(R.drawable.ms_lock_open), null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.action_unfreeze))
                    }
                } else {
                    Button(onClick = { ui.freeze(listOf(pkg)); onDismiss() }, Modifier.weight(1f).height(52.dp), shape = CircleShape, enabled = !protected) {
                        Icon(painterResource(R.drawable.ms_ac_unit), null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.action_freeze))
                    }
                }
                FilledTonalButton(onClick = { ui.launch(pkg); onDismiss() }, Modifier.weight(1f).height(52.dp), shape = CircleShape, enabled = a?.launchable == true) {
                    Icon(painterResource(R.drawable.ms_play_arrow), null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.action_open))
                }
            }
            Spacer(Modifier.height(8.dp))
            ClickRow(stringResource(R.string.freeze_with_level), stringResource(R.string.freeze_with_level_sub), R.drawable.ms_tune, enabled = !protected) { levelDialog = true }
            val current = remember(perApp) { app.data.settings.levelFor(pkg)?.let { Level.of(it) } }
            ClickRow(stringResource(R.string.per_app_level),
                current?.let { stringResource(levelTitle(it)) } ?: stringResource(R.string.per_app_level_default),
                R.drawable.ms_ac_unit) { overrideDialog = true }
            SwitchRow(stringResource(R.string.in_frost_list), stringResource(R.string.in_frost_list_sub), pkg in list,
                { app.data.settings.toggleIn(app.data.settings.frostList, pkg, it); if (it) pushCheck = setOf(pkg) },
                icon = R.drawable.ms_checklist, enabled = !protected)
            SwitchRow(stringResource(R.string.is_exception), stringResource(R.string.is_exception_sub), pkg in exceptions,
                { app.data.settings.toggleIn(app.data.settings.exceptions, pkg, it) }, icon = R.drawable.ms_shield)
            if (groups.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.groups), style = MaterialTheme.typography.labelLarge, color = c.primary, modifier = Modifier.padding(vertical = 6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    groups.forEach { g ->
                        val inG = pkg in g.packages
                        com.milad.frostpro.ui.common.FrostChip(g.name, inG, {
                            if (inG) app.data.groups.removeFrom(g.id, listOf(pkg)) else app.data.groups.addTo(g.id, listOf(pkg))
                        })
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            if (Shortcuts.canPin(ctx)) ClickRow(stringResource(R.string.pin_shortcut), stringResource(R.string.pin_shortcut_sub), R.drawable.ms_push_pin) {
                Shortcuts.pinLaunch(ctx, pkg, a?.label ?: pkg)
            }
            if (Shortcuts.canPin(ctx) && a?.launchable == true) ClickRow(stringResource(R.string.pin_boost_open_row), stringResource(R.string.pin_boost_open_sub), R.drawable.ms_sports_esports) {
                Shortcuts.pinBoostOpen(ctx, pkg, a.label)
            }
            // 1.3.0: the only persistent background restriction without Shizuku / root (HyperOS battery saver page)
            ClickRow(stringResource(R.string.battery_restrict),
                stringResource(if (com.milad.frostpro.engine.OemCompat.isXiaomi) R.string.battery_restrict_sub_xiaomi else R.string.battery_restrict_sub),
                R.drawable.ms_speed) {
                if (!com.milad.frostpro.engine.OemCompat.openFirst(ctx, com.milad.frostpro.engine.OemCompat.batterySaverIntents(ctx, pkg, a?.label ?: pkg)))
                    android.widget.Toast.makeText(ctx, R.string.failed, android.widget.Toast.LENGTH_SHORT).show()
            }
            ClickRow(stringResource(R.string.open_app_info), null, R.drawable.ms_info) {
                runCatching { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
        }
    }

    pushCheck?.let { added ->
        com.milad.frostpro.ui.common.PushWarning(added) { remove ->
            if (remove.isNotEmpty()) app.data.settings.frostList.value = app.data.settings.frostList.value - remove
            pushCheck = null
        }
    }
    if (levelDialog) LevelPickerDialog(stringResource(R.string.freeze_with_level), onPick = { lv -> levelDialog = false; ui.freeze(listOf(pkg), lv); onDismiss() },
        onDismiss = { levelDialog = false })
    if (overrideDialog) LevelPickerDialog(stringResource(R.string.per_app_level), allowDefault = true,
        onPick = { lv -> app.data.settings.setLevelFor(pkg, lv?.key); overrideDialog = false }, onDismiss = { overrideDialog = false })
}

/** Choose a kill level (optionally "use default"). */
@Composable
fun LevelPickerDialog(title: String, onPick: (Level?) -> Unit, onDismiss: () -> Unit, allowDefault: Boolean = false) {
    val c = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(painterResource(R.drawable.ms_ac_unit), null) },
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (allowDefault) {
                    Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable { onPick(null) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconTile(R.drawable.ms_undo, c.surfaceContainerHighest, c.onSurfaceVariant, 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(R.string.per_app_level_default), style = MaterialTheme.typography.titleSmall)
                    }
                }
                Level.entries.forEach { l ->
                    val col = levelColor(l)
                    Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable { onPick(l) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconTile(levelIcon(l), col.copy(alpha = 0.16f), col, 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(stringResource(levelTitle(l)), style = MaterialTheme.typography.titleSmall)
                            Text(stringResource(levelDesc(l)), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun GroupPickerDialog(onPick: (String) -> Unit, onNew: () -> Unit, onDismiss: () -> Unit) {
    val app = LocalApp.current
    val groups by app.data.groups.groups.collectAsState()
    var sel by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(painterResource(R.drawable.ms_category), null) },
        title = { Text(stringResource(R.string.add_to_group)) },
        text = {
            Column {
                groups.forEach { g ->
                    Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable { sel = g.id }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = sel == g.id, onClick = { sel = g.id })
                        Spacer(Modifier.width(6.dp))
                        Spacer(Modifier.size(12.dp).clip(CircleShape).background(Color(g.color)))
                        Spacer(Modifier.width(10.dp))
                        Text(g.name, style = MaterialTheme.typography.bodyLarge)
                    }
                }
                if (groups.isEmpty()) Text(stringResource(R.string.no_groups_yet), color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = onNew) { Icon(painterResource(R.drawable.ms_add), null); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.new_group)) }
            }
        },
        confirmButton = { TextButton(enabled = sel != null, onClick = { sel?.let(onPick) }) { Text(stringResource(R.string.add)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Screenshot tests put prepared wake-up facts here (Robolectric packages declare nothing); null in the app. */
object AppDetailPreview { @Volatile var wake: com.milad.frostpro.engine.WakeFacts? = null }

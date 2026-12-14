package com.miladx79.frostpro.ui.groups

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.miladx79.frostpro.R
import com.miladx79.frostpro.core.Shortcuts
import com.miladx79.frostpro.data.FreezeGroup
import com.miladx79.frostpro.data.GroupStore
import com.miladx79.frostpro.engine.Level
import com.miladx79.frostpro.ui.LocalUi
import com.miladx79.frostpro.ui.Route
import com.miladx79.frostpro.ui.apps.LevelPickerDialog
import com.miladx79.frostpro.ui.common.AppIcon
import com.miladx79.frostpro.ui.common.AppPickerSheet
import com.miladx79.frostpro.ui.common.LocalApp
import com.miladx79.frostpro.ui.common.RouteHeader
import com.miladx79.frostpro.ui.common.levelTitle
import com.miladx79.frostpro.ui.components.ClickRow
import com.miladx79.frostpro.ui.components.EmptyHint
import com.miladx79.frostpro.ui.components.SectionCard
import com.miladx79.frostpro.ui.components.pressScale

val GROUP_COLORS = listOf(0xFF2459D1, 0xFF0EA5B7, 0xFF6A4CE0, 0xFFE5484D, 0xFFF59E0B, 0xFF00A383, 0xFFEC4899, 0xFF64748B).map { it.toInt() }

@Composable
fun GroupsScreen() {
    val app = LocalApp.current
    val ui = LocalUi.current
    val groups by app.data.groups.groups.collectAsState()
    val apps by app.apps.apps.collectAsState()
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            RouteHeader(stringResource(R.string.groups), { ui.pop() }, subtitle = stringResource(R.string.groups_sub))
            if (groups.isEmpty()) {
                EmptyHint(R.drawable.ms_category, stringResource(R.string.groups_empty), title = stringResource(R.string.no_groups_yet),
                    actionLabel = stringResource(R.string.new_group), onAction = { ui.push(Route.GroupEdit(null)) })
                return@Column
            }
            LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(groups, key = { it.id }) { g ->
                    val frozenCount = apps.orEmpty().count { it.pkg in g.packages && it.frozen }
                    GroupCard(g, frozenCount, onOpen = { ui.push(Route.GroupEdit(g.id)) }, onFreeze = { ui.group(g.id, true) }, onUnfreeze = { ui.group(g.id, false) })
                }
            }
        }
        ExtendedFloatingActionButton(
            onClick = { ui.push(Route.GroupEdit(null)) },
            icon = { Icon(painterResource(R.drawable.ms_add), null) }, text = { Text(stringResource(R.string.new_group)) },
            modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(20.dp),
        )
    }
}

@Composable
private fun GroupCard(g: FreezeGroup, frozen: Int, onOpen: () -> Unit, onFreeze: () -> Unit, onUnfreeze: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val col = Color(g.color)
    val interaction = remember { MutableInteractionSource() }
    Column(
        Modifier.fillMaxWidth().pressScale(interaction, 0.98f).clip(MaterialTheme.shapes.extraLarge)
            .background(col.copy(alpha = 0.10f)).border(1.dp, col.copy(alpha = 0.25f), MaterialTheme.shapes.extraLarge)
            .clickable(interaction, ripple(), onClick = onOpen).padding(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(CircleShape).background(col), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ms_category), null, tint = Color.White)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(g.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    pluralStringResource(R.plurals.apps_count, g.packages.size, g.packages.size) +
                        (if (frozen > 0) " · " + pluralStringResource(R.plurals.frozen_count, frozen, frozen) else "") +
                        (g.level?.let { " · " + stringResource(levelTitle(Level.of(it))) } ?: ""),
                    style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant,
                )
            }
        }
        if (g.packages.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Row {
                g.packages.take(8).forEachIndexed { i, p ->
                    Box(Modifier.offset(x = (-8 * i).dp).clip(CircleShape).background(c.surface).padding(2.dp)) { AppIcon(p, 30.dp) }
                }
                if (g.packages.size > 8) Text("+${g.packages.size - 8}", style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.CenterVertically).offset(x = (-56).dp))
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onFreeze, shape = CircleShape, enabled = g.packages.isNotEmpty()) {
                Icon(painterResource(R.drawable.ms_ac_unit), null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.action_freeze))
            }
            FilledTonalButton(onClick = onUnfreeze, shape = CircleShape, enabled = frozen > 0) {
                Icon(painterResource(R.drawable.ms_lock_open), null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.action_unfreeze))
            }
        }
    }
}

@Composable
fun GroupEditScreen(id: String?) {
    val app = LocalApp.current
    val ui = LocalUi.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val existing = remember(id) { id?.let { app.data.groups.get(it) } }
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var color by remember { mutableStateOf(existing?.color ?: GROUP_COLORS.first()) }
    var level by remember { mutableStateOf(existing?.level) }
    var pkgs by remember { mutableStateOf(existing?.packages ?: emptySet()) }
    var picker by remember { mutableStateOf(false) }
    var levelDialog by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val gid = remember { existing?.id ?: GroupStore.newId() }

    fun save() {
        app.data.groups.upsert(FreezeGroup(gid, name.ifBlank { ctx.getString(R.string.group) }, pkgs, color, level))
        Shortcuts.publishDynamic(ctx)
        ui.pop()
    }

    Column(Modifier.fillMaxSize()) {
        RouteHeader(stringResource(if (existing == null) R.string.new_group else R.string.edit_group), { ui.pop() }) {
            TextButton(onClick = { save() }) { Text(stringResource(R.string.save)) }
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SectionCard(stringResource(R.string.group_details), icon = R.drawable.ms_edit) {
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.group_name)) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done))
                Spacer(Modifier.height(14.dp))
                Text(stringResource(R.string.color), style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    GROUP_COLORS.forEach { cl ->
                        val sel = cl == color
                        Box(Modifier.size(40.dp).clip(CircleShape).background(Color(cl)).clickable { color = cl }
                            .then(if (sel) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier),
                            contentAlignment = Alignment.Center) {
                            if (sel) Icon(painterResource(R.drawable.ms_check), null, tint = Color.White)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                ClickRow(stringResource(R.string.group_level), level?.let { stringResource(levelTitle(Level.of(it))) } ?: stringResource(R.string.per_app_level_default),
                    R.drawable.ms_tune) { levelDialog = true }
            }
            SectionCard(stringResource(R.string.group_apps), icon = R.drawable.ms_apps,
                trailing = { TextButton(onClick = { picker = true }) { Text(stringResource(R.string.choose)) } }) {
                if (pkgs.isEmpty()) Text(stringResource(R.string.group_no_apps), color = MaterialTheme.colorScheme.onSurfaceVariant)
                pkgs.forEach { p ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        AppIcon(p, 36.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(app.engine.inspector.label(p), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                        Icon(painterResource(R.drawable.ms_close), stringResource(R.string.remove), Modifier.size(36.dp).clip(CircleShape).clickable { pkgs = pkgs - p }.padding(8.dp))
                    }
                }
            }
            if (existing != null) {
                FilledTonalButton(onClick = { confirmDelete = true }, shape = CircleShape, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    Icon(painterResource(R.drawable.ms_delete), null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.delete_group))
                }
            }
        }
    }
    if (picker) AppPickerSheet(stringResource(R.string.group_apps), pkgs, onDone = { pkgs = it; picker = false }, onDismiss = { picker = false })
    if (levelDialog) LevelPickerDialog(stringResource(R.string.group_level), allowDefault = true, onPick = { level = it?.key; levelDialog = false }, onDismiss = { levelDialog = false })
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text(stringResource(R.string.delete_group)) },
        text = { Text(stringResource(R.string.delete_group_body)) },
        confirmButton = { TextButton(onClick = { app.data.groups.delete(gid); Shortcuts.publishDynamic(ctx); confirmDelete = false; ui.pop() }) { Text(stringResource(R.string.delete)) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

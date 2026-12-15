package com.milad.frostpro.ui.schedules

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.milad.frostpro.R
import com.milad.frostpro.core.Schedules
import com.milad.frostpro.data.Schedule
import com.milad.frostpro.ui.LocalUi
import com.milad.frostpro.ui.Route
import com.milad.frostpro.ui.common.FrostChip
import com.milad.frostpro.ui.common.LocalApp
import com.milad.frostpro.ui.common.RouteHeader
import com.milad.frostpro.ui.components.EmptyHint
import com.milad.frostpro.ui.components.NoticeCard
import com.milad.frostpro.ui.components.SectionCard
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

@Composable
fun SchedulesScreen() {
    val app = LocalApp.current
    val ui = LocalUi.current
    val ctx = LocalContext.current
    val items by app.data.schedules.schedules.collectAsState()
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            RouteHeader(stringResource(R.string.schedules), { ui.pop() }, subtitle = stringResource(R.string.schedules_sub))
            if (!Schedules.canExact(ctx) && Build.VERSION.SDK_INT >= 31) {
                NoticeCard(R.drawable.ms_timer, stringResource(R.string.exact_alarm_hint), MaterialTheme.colorScheme.tertiaryContainer,
                    MaterialTheme.colorScheme.tertiary, Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                    TextButton(onClick = { runCatching { ctx.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }) {
                        Text(stringResource(R.string.allow))
                    }
                }
            }
            if (items.isEmpty()) {
                EmptyHint(R.drawable.ms_schedule, stringResource(R.string.schedules_empty), title = stringResource(R.string.no_schedules),
                    actionLabel = stringResource(R.string.new_schedule), onAction = { ui.push(Route.ScheduleEdit(null)) })
                return@Column
            }
            LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(items, key = { it.id }) { s ->
                    ScheduleCard(s, onOpen = { ui.push(Route.ScheduleEdit(s.id)) }, onToggle = { on ->
                        val n = s.copy(enabled = on); app.data.schedules.upsert(n); Schedules.schedule(ctx, n)
                    })
                }
            }
        }
        ExtendedFloatingActionButton(
            onClick = { ui.push(Route.ScheduleEdit(null)) },
            icon = { Icon(painterResource(R.drawable.ms_add), null) }, text = { Text(stringResource(R.string.new_schedule)) },
            modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(20.dp),
        )
    }
}

fun timeText(hour: Int, minute: Int): String {
    val cal = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute) }
    return DateFormat.getTimeInstance(DateFormat.SHORT).format(cal.time)
}

@Composable
private fun daysText(days: Int): String {
    if (days and 0x7F == 0x7F) return stringResource(R.string.every_day)
    if (days and 0x7F == 0x1F) return stringResource(R.string.weekdays)
    val names = dayNames()
    return (0..6).filter { days and (1 shl it) != 0 }.joinToString(", ") { names[it] }
}

@Composable
private fun dayNames(): List<String> = listOf(R.string.day_mon, R.string.day_tue, R.string.day_wed, R.string.day_thu, R.string.day_fri, R.string.day_sat, R.string.day_sun).map { stringResource(it) }

@Composable
private fun actionText(s: Schedule): String {
    val app = LocalApp.current
    val target = when {
        s.target == "list" -> stringResource(R.string.target_list)
        s.target == "running" -> stringResource(R.string.target_running)
        s.target.startsWith("group:") -> app.data.groups.get(s.target.removePrefix("group:"))?.name ?: stringResource(R.string.group)
        else -> s.target
    }
    return when (s.action) {
        "unfreeze" -> stringResource(R.string.sched_unfreeze_target, target)
        "boost" -> stringResource(R.string.action_boost)
        "cache" -> stringResource(R.string.action_cache)
        else -> stringResource(R.string.sched_freeze_target, target)
    }
}

@Composable
private fun ScheduleCard(s: Schedule, onOpen: () -> Unit, onToggle: (Boolean) -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.extraLarge).background(c.surfaceContainerLow).clickable(onClick = onOpen).padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(timeText(s.hour, s.minute), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold,
                color = if (s.enabled) c.onSurface else c.onSurfaceVariant)
            Text(s.name.ifBlank { actionText(s) }, style = MaterialTheme.typography.titleSmall)
            Text(actionText(s) + " · " + daysText(s.days), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
            if (s.enabled) Schedules.nextFire(s)?.let {
                Text(stringResource(R.string.next_run, com.milad.frostpro.ui.common.localDate(it, withTime = true)),
                    style = MaterialTheme.typography.labelSmall, color = c.primary)
            }
        }
        Switch(checked = s.enabled, onCheckedChange = onToggle)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleEditScreen(id: String?) {
    val app = LocalApp.current
    val ui = LocalUi.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val existing = remember(id) { id?.let { app.data.schedules.get(it) } }
    val groups by app.data.groups.groups.collectAsState()
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var action by remember { mutableStateOf(existing?.action ?: "freeze") }
    var target by remember { mutableStateOf(existing?.target ?: "list") }
    var days by remember { mutableStateOf(existing?.days ?: 0x7F) }
    val time = rememberTimePickerState(existing?.hour ?: 23, existing?.minute ?: 0, android.text.format.DateFormat.is24HourFormat(ctx))
    var confirmDelete by remember { mutableStateOf(false) }
    val sid = remember { existing?.id ?: Schedule.newId() }

    fun build() = Schedule(sid, name, existing?.enabled ?: true, action, target, time.hour, time.minute, days)
    fun save() {
        val s = build(); app.data.schedules.upsert(s); Schedules.schedule(ctx, s); ui.pop()
    }

    Column(Modifier.fillMaxSize()) {
        RouteHeader(stringResource(if (existing == null) R.string.new_schedule else R.string.edit_schedule), { ui.pop() }) {
            TextButton(onClick = { save() }, enabled = days != 0) { Text(stringResource(R.string.save)) }
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SectionCard(null) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { TimePicker(state = time) }
                Text(stringResource(R.string.repeat_on), style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(8.dp))
                val names = listOf(R.string.day_mon_s, R.string.day_tue_s, R.string.day_wed_s, R.string.day_thu_s, R.string.day_fri_s, R.string.day_sat_s, R.string.day_sun_s).map { stringResource(it) }
                // Persian calendars start the week on Saturday
                val order = if (com.milad.frostpro.ui.common.AppLocale.isPersian()) listOf(5, 6, 0, 1, 2, 3, 4) else (0..6).toList()
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    order.forEach { i ->
                        val on = days and (1 shl i) != 0
                        Box(Modifier.size(42.dp).clip(CircleShape).background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest)
                            .clickable { days = days xor (1 shl i) }, contentAlignment = Alignment.Center) {
                            Text(names[i], style = MaterialTheme.typography.labelMedium,
                                color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            SectionCard(stringResource(R.string.sched_what), icon = R.drawable.ms_ac_unit) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FrostChip(stringResource(R.string.action_freeze), action == "freeze", { action = "freeze" }, icon = R.drawable.ms_ac_unit)
                    FrostChip(stringResource(R.string.action_unfreeze), action == "unfreeze", { action = "unfreeze" }, icon = R.drawable.ms_lock_open)
                    FrostChip(stringResource(R.string.action_boost), action == "boost", { action = "boost" }, icon = R.drawable.ms_rocket_launch)
                    FrostChip(stringResource(R.string.action_cache), action == "cache", { action = "cache" }, icon = R.drawable.ms_cleaning_services)
                }
                if (action != "boost" && action != "cache") {
                    Spacer(Modifier.height(14.dp))
                    Text(stringResource(R.string.sched_which), style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        FrostChip(stringResource(R.string.target_list), target == "list", { target = "list" }, icon = R.drawable.ms_checklist)
                        if (action == "freeze") FrostChip(stringResource(R.string.target_running), target == "running", { target = "running" }, icon = R.drawable.ms_bolt)
                        groups.forEach { g -> FrostChip(g.name, target == "group:${g.id}", { target = "group:${g.id}" }, icon = R.drawable.ms_category) }
                    }
                }
                Spacer(Modifier.height(14.dp))
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.sched_name_optional)) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilledTonalButton(onClick = { scope.launch { Schedules.run(ctx, build()) } }, shape = CircleShape, modifier = Modifier.weight(1f).height(52.dp)) {
                    Icon(painterResource(R.drawable.ms_play_arrow), null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.run_now))
                }
                if (existing != null) FilledTonalButton(onClick = { confirmDelete = true }, shape = CircleShape, modifier = Modifier.weight(1f).height(52.dp)) {
                    Icon(painterResource(R.drawable.ms_delete), null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.delete))
                }
            }
        }
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text(stringResource(R.string.delete_schedule)) },
        confirmButton = { TextButton(onClick = { existing?.let { Schedules.cancel(ctx, it) }; app.data.schedules.delete(sid); confirmDelete = false; ui.pop() }) { Text(stringResource(R.string.delete)) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

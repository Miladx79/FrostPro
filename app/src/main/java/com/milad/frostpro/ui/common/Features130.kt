package com.milad.frostpro.ui.common

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.milad.frostpro.core.Actions
import com.milad.frostpro.core.Shortcuts
import com.milad.frostpro.engine.Conflicts
import com.milad.frostpro.engine.ExitReasons
import com.milad.frostpro.engine.OemCompat
import com.milad.frostpro.engine.RarelyUsed
import com.milad.frostpro.engine.RestartWatch
import com.milad.frostpro.engine.ScreenLock
import com.milad.frostpro.engine.WakeFacts
import com.milad.frostpro.engine.WakeInspector
import com.milad.frostpro.engine.a11y.A11ySelfHeal
import com.milad.frostpro.engine.privileged.ShizukuConnector
import com.milad.frostpro.ui.LocalUi
import com.milad.frostpro.ui.Route
import com.milad.frostpro.ui.components.ClickRow
import com.milad.frostpro.ui.components.IconTile
import com.milad.frostpro.ui.components.NoticeCard
import com.milad.frostpro.ui.components.SectionCard
import com.milad.frostpro.ui.components.StatusPill
import com.milad.frostpro.ui.components.SwitchRow
import com.milad.frostpro.ui.setup.CommandBox
import com.milad.frostpro.ui.setup.rememberResumeTick
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ---------------------------------------------------------------------------------------------------------------
// 1.3.0 UI pieces: self-heal, wake-up chips, rarely-used suggestions, push warning, offenders, diagnostics,
// shortcuts & tiles. Shared by several screens; every text in en + fa.
// ---------------------------------------------------------------------------------------------------------------

private val Green = Color(0xFF00A383)

/** Soft amber behind warnings (NoticeCard lays it at 55 % over the surface). */
@Composable
fun amberContainer(): Color = if (com.milad.frostpro.ui.theme.LocalFrostExtras.current.isDark) Color(0xFF4A3A12) else Color(0xFFFFE3A3)
private val Amber = Color(0xFFF59E0B)

/** Accessibility self-heal: status, the one-time grant (ADB command / Shizuku), the switch and "Repair now". */
@Composable
fun SelfHealCard() {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val c = MaterialTheme.colorScheme
    val tick = rememberResumeTick()
    val scope = rememberCoroutineScope()
    var grantTick by remember { mutableIntStateOf(0) }
    val granted = remember(tick, grantTick) { A11ySelfHeal.canWrite(ctx) }
    val auto by app.data.settings.a11yAutoHeal.flow.collectAsState()
    val last by A11ySelfHeal.last.collectAsState()
    var busy by remember { mutableStateOf(false) }
    SectionCard(stringResource(R.string.heal_title), icon = R.drawable.ms_auto_awesome, subtitle = stringResource(R.string.heal_sub)) {
        val (t, col) = if (granted) stringResource(R.string.heal_status_ready) to Green else stringResource(R.string.heal_status_missing) to Amber
        StatusPill(t, col.copy(alpha = 0.16f), if (granted) greenInk() else amberInk(), icon = if (granted) R.drawable.ms_check else R.drawable.ms_key)
        Spacer(Modifier.height(10.dp))
        if (!granted) {
            if (ShizukuConnector.isReady) {
                Button(onClick = {
                    scope.launch {
                        val ok = A11ySelfHeal.grantWithShizuku(ctx)
                        grantTick++
                        Toast.makeText(ctx, if (ok) R.string.done_ok else R.string.failed, Toast.LENGTH_SHORT).show()
                    }
                }, shape = CircleShape) {
                    Icon(painterResource(R.drawable.ms_bolt), null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.heal_grant_shizuku))
                }
                Spacer(Modifier.height(10.dp))
            }
            Text(stringResource(R.string.heal_grant_adb), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            CommandBox(A11ySelfHeal.adbCommand(ctx))
            Spacer(Modifier.height(8.dp))
            if (OemCompat.isXiaomi) {
                NoticeCard(R.drawable.ms_info, stringResource(R.string.heal_xiaomi_note), c.tertiaryContainer, c.tertiary)
                Spacer(Modifier.height(4.dp))
            }
            TextButton(onClick = {
                runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://d4rken.github.io/web-adb/")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }) { Icon(painterResource(R.drawable.ms_open_in_new), null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.heal_web_adb)) }
        }
        // the switch and "Repair now" only mean something once the permission is there
        if (granted) {
            SwitchRow(stringResource(R.string.heal_switch), stringResource(R.string.heal_switch_sub), auto, { app.data.settings.a11yAutoHeal.value = it },
                icon = R.drawable.ms_refresh)
            FilledTonalButton(onClick = {
                busy = true
                scope.launch {
                    A11ySelfHeal.heal(ctx, "user", force = true)
                    busy = false
                }
            }, enabled = !busy, shape = CircleShape) { Text(stringResource(R.string.heal_repair_now)) }
        }
        last?.takeIf { granted && it.outcome != A11ySelfHeal.Outcome.NOT_WANTED }?.let { st ->
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.heal_last, healOutcomeText(st.outcome) + " · " + localDate(st.at, withTime = true)),
                style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
        }
    }
}

@Composable
fun healOutcomeText(o: A11ySelfHeal.Outcome): String = stringResource(when (o) {
    A11ySelfHeal.Outcome.RUNNING -> R.string.heal_outcome_running
    A11ySelfHeal.Outcome.ENABLED -> R.string.heal_outcome_enabled
    A11ySelfHeal.Outcome.REPAIRED -> R.string.heal_outcome_repaired
    A11ySelfHeal.Outcome.NO_PERMISSION -> R.string.heal_outcome_no_permission
    A11ySelfHeal.Outcome.NOT_WANTED -> R.string.heal_outcome_not_wanted
    A11ySelfHeal.Outcome.FAILED -> R.string.heal_outcome_failed
})

// ---- wake-up chips ------------------------------------------------------------------------------------------------

private fun wakeIcon(k: WakeFacts.Kind): Int = when (k) {
    WakeFacts.Kind.PUSH -> R.drawable.ms_notifications
    WakeFacts.Kind.BOOT -> R.drawable.ms_power_settings_new
    WakeFacts.Kind.WIDGET -> R.drawable.ms_widgets
    WakeFacts.Kind.ALARM -> R.drawable.ms_schedule
    WakeFacts.Kind.SYNC -> R.drawable.ms_sync_lock
    WakeFacts.Kind.JOBS -> R.drawable.ms_work
    WakeFacts.Kind.FGS -> R.drawable.ms_motion_photos_on
    WakeFacts.Kind.A11Y -> R.drawable.ms_touch_app
    WakeFacts.Kind.NOTIF_LISTENER -> R.drawable.ms_notifications
}

private fun wakeText(k: WakeFacts.Kind): Int = when (k) {
    WakeFacts.Kind.PUSH -> R.string.wake_push
    WakeFacts.Kind.BOOT -> R.string.wake_boot
    WakeFacts.Kind.WIDGET -> R.string.wake_widget
    WakeFacts.Kind.ALARM -> R.string.wake_alarm
    WakeFacts.Kind.SYNC -> R.string.wake_sync
    WakeFacts.Kind.JOBS -> R.string.wake_jobs
    WakeFacts.Kind.FGS -> R.string.wake_fgs
    WakeFacts.Kind.A11Y -> R.string.wake_a11y
    WakeFacts.Kind.NOTIF_LISTENER -> R.string.wake_listener
}

/** Reads the facts off the main thread (cached per app version). [preset] = known facts (screenshots). */
@Composable
fun rememberWakeFacts(pkg: String, preset: WakeFacts? = null): WakeFacts? {
    val ctx = LocalContext.current
    return produceState(preset, pkg) {
        if (preset == null) value = withContext(Dispatchers.IO) { runCatching { WakeInspector.inspect(ctx, pkg) }.getOrNull() }
    }.value
}

/** "Can wake up by itself": chips for push, boot, widget, exact alarms, sync, jobs, foreground service. */
@Composable
fun WakeChips(pkg: String, preset: WakeFacts? = null) {
    val facts = rememberWakeFacts(pkg, preset) ?: return
    val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(c.surfaceContainerHigh).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ms_bolt), null, tint = c.primary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.wake_title), style = MaterialTheme.typography.labelLarge, color = c.primary)
        }
        Spacer(Modifier.height(8.dp))
        if (facts.kinds.isEmpty()) {
            Text(stringResource(R.string.wake_none), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
            return@Column
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            facts.kinds.forEach { k ->
                val strong = k == WakeFacts.Kind.PUSH || k == WakeFacts.Kind.BOOT
                StatusPill(stringResource(wakeText(k)),
                    if (strong) Amber.copy(alpha = 0.16f) else c.secondaryContainer,
                    if (strong) amberInk() else c.onSecondaryContainer, icon = wakeIcon(k))
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.wake_note), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
    }
}

/** A small bell on app rows for apps that get push messages. */
@Composable
fun PushDot(pkg: String) {
    val f = rememberWakeFacts(pkg) ?: return
    if (!f.push) return
    Icon(painterResource(R.drawable.ms_notifications), stringResource(R.string.wake_push), tint = amberInk(), modifier = Modifier.size(16.dp))
}

/**
 * Asks before keeping push / messenger apps on the Freeze list. [added] = apps just added; returns at once when none
 * of them get push messages.
 */
@Composable
fun PushWarning(added: Collection<String>, onDone: (remove: Set<String>) -> Unit) {
    val ctx = LocalContext.current
    val app = LocalApp.current
    val push by produceState<List<String>?>(null, added) {
        value = withContext(Dispatchers.IO) { runCatching { WakeInspector.pushApps(ctx, added) }.getOrDefault(emptyList()) }
    }
    val p = push ?: return
    if (p.isEmpty()) { androidx.compose.runtime.LaunchedEffect(Unit) { onDone(emptySet()) }; return }
    val names = p.take(4).joinToString("، ".takeIf { AppLocale.isPersian() } ?: ", ") { app.engine.inspector.label(it) } + if (p.size > 4) "…" else ""
    AlertDialog(
        onDismissRequest = { onDone(emptySet()) },
        icon = { Icon(painterResource(R.drawable.ms_notifications_off), null) },
        title = { Text(stringResource(R.string.push_warn_title)) },
        text = { Text(stringResource(R.string.push_warn_body, names)) },
        confirmButton = { TextButton(onClick = { onDone(emptySet()) }) { Text(stringResource(R.string.push_warn_keep)) } },
        dismissButton = { TextButton(onClick = { onDone(p.toSet()) }) { Text(stringResource(R.string.push_warn_remove)) } },
    )
}

// ---- rarely used --------------------------------------------------------------------------------------------------

/**
 * "Rarely used apps": apps not opened for N days, one tap to add them to the Freeze list (or review them first).
 * [preset] = a prepared result (screenshots).
 */
@Composable
fun SuggestionsCard(modifier: Modifier = Modifier, preset: RarelyUsed.Result? = null, onlyWhenSome: Boolean = false) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val c = MaterialTheme.colorScheme
    val days by app.data.settings.suggestDays.flow.collectAsState()
    val list by app.data.settings.frostList.flow.collectAsState()
    val exceptions by app.data.settings.exceptions.flow.collectAsState()
    val tick = rememberResumeTick()
    var review by remember { mutableStateOf(false) }
    var warn by remember { mutableStateOf<Set<String>?>(null) }
    val result by produceState(preset, days, list, exceptions, tick) {
        if (preset != null) { value = preset.copy(suggestions = preset.suggestions.filter { it.pkg !in list }); return@produceState }
        value = withContext(Dispatchers.IO) {
            val prot = app.data.settings.protectDefaults.value
            runCatching {
                val excluded = list + exceptions
                RarelyUsed.scan(ctx, days, excluded)?.let { r -> r.copy(suggestions = r.suggestions.filterNot { app.engine.guard.isProtected(it.pkg, prot) }) }
            }.getOrNull()
        }
    }
    val r = result
    if (onlyWhenSome && (r == null || r.suggestions.isEmpty())) return
    SectionCard(stringResource(R.string.suggest_title), modifier, icon = R.drawable.ms_snooze,
        subtitle = stringResource(R.string.suggest_sub, num(days))) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(3, 7, 14, 30).forEach { d ->
                FrostChip(stringResource(R.string.suggest_days, num(d)), d == days, { app.data.settings.suggestDays.value = d })
            }
        }
        Spacer(Modifier.height(12.dp))
        when {
            r == null -> {
                Text(stringResource(R.string.suggest_need_usage), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
                TextButton(onClick = { openUsageAccess(ctx) }) { Text(stringResource(R.string.usage_card_allow)) }
            }
            r.suggestions.isEmpty() -> Text(stringResource(R.string.suggest_none, num(days)), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
            else -> {
                Text(stringResource(R.string.suggest_count, num(r.suggestions.size), num(days)), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    r.suggestions.take(6).forEach { s ->
                        AppIcon(s.pkg, 34.dp)
                        Spacer(Modifier.width(6.dp))
                    }
                    if (r.suggestions.size > 6) Box(Modifier.size(34.dp).clip(CircleShape).background(c.surfaceContainerHighest), contentAlignment = Alignment.Center) {
                        Text("+" + num(r.suggestions.size - 6), style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant)
                    }
                }
                if (r.historyDays in 1 until days) {
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.suggest_history, num(r.historyDays)), style = MaterialTheme.typography.bodySmall, color = amberInk())
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = { review = true }, shape = CircleShape, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.suggest_review)) }
                    Button(onClick = {
                        val add = r.suggestions.map { it.pkg }.toSet()
                        app.data.settings.frostList.value = app.data.settings.frostList.value + add
                        Toast.makeText(ctx, ctx.getString(R.string.suggest_added, num(add.size)), Toast.LENGTH_SHORT).show()
                        warn = add
                    }, shape = CircleShape, modifier = Modifier.weight(1f)) {
                        Icon(painterResource(R.drawable.ms_add), null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.suggest_add_all))
                    }
                }
            }
        }
    }
    if (review && r != null) {
        val before = app.data.settings.frostList.value
        AppPickerSheet(stringResource(R.string.frost_list), before, onDone = { sel ->
            app.data.settings.frostList.value = sel
            review = false
            warn = sel - before
        }, onDismiss = { review = false }, preselect = before + r.suggestions.map { it.pkg })
    }
    warn?.let { added ->
        PushWarning(added) { remove ->
            if (remove.isNotEmpty()) app.data.settings.frostList.value = app.data.settings.frostList.value - remove
            warn = null
        }
    }
}

// ---- restart offenders ----------------------------------------------------------------------------------------------

/** Stats: apps that came back on their own after FrostPro stopped them. [preset] for screenshots. */
@Composable
fun OffendersCard(preset: List<RestartWatch.Offender>? = null) {
    val app = LocalApp.current
    val ui = LocalUi.current
    val ctx = LocalContext.current
    val c = MaterialTheme.colorScheme
    val list by produceState(preset) {
        if (preset != null) return@produceState
        value = withContext(Dispatchers.IO) {
            runCatching { com.milad.frostpro.core.Automation.checkRestarts(ctx) }
            RestartWatch.offenders(ctx)
        }
    }
    val l = list ?: return
    if (l.isEmpty()) return
    SectionCard(stringResource(R.string.offenders_title), icon = R.drawable.ms_refresh, subtitle = stringResource(R.string.offenders_sub)) {
        val top = l.take(8)
        val max = top.first().count.coerceAtLeast(1)
        top.forEach { o ->
            Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable { ui.detail = o.pkg }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                AppIcon(o.pkg, 32.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(app.engine.inspector.label(o.pkg), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(stringResource(R.string.offenders_times, num(o.count)), style = MaterialTheme.typography.labelLarge, color = c.error, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(4.dp))
                    Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(c.error.copy(alpha = 0.14f))) {
                        Box(Modifier.fillMaxWidth((o.count.toFloat() / max).coerceIn(0.04f, 1f)).fillMaxHeight().clip(CircleShape).background(c.error))
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.offenders_tip), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
    }
}

// ---- diagnostics ----------------------------------------------------------------------------------------------------

@Composable
fun ConflictsCard(preset: List<Conflicts.Found>? = null) {
    val ctx = LocalContext.current
    val tick = rememberResumeTick()
    val c = MaterialTheme.colorScheme
    val found = remember(tick, preset) { preset ?: runCatching { Conflicts.find(ctx) }.getOrDefault(emptyList()) }
    SectionCard(stringResource(R.string.diag_conflicts), icon = R.drawable.ms_compare_arrows) {
        if (found.isEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ms_check), null, tint = greenInk(), modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.diag_conflicts_none), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
            }
            return@SectionCard
        }
        NoticeCard(R.drawable.ms_warning, stringResource(R.string.diag_conflicts_found), amberContainer(), amberInk())
        Spacer(Modifier.height(8.dp))
        found.forEach { f ->
            ClickRow(f.label, f.pkg, R.drawable.ms_touch_app, tint = amberInk()) {
                runCatching { ctx.startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
        }
    }
}

fun exitText(reason: Int): Int = when (reason) {
    ExitReasons.USER_REQUESTED -> R.string.exit_force_stopped
    ExitReasons.USER_STOPPED -> R.string.exit_user_stopped
    ExitReasons.LOW_MEMORY -> R.string.exit_low_memory
    ExitReasons.CRASH, ExitReasons.CRASH_NATIVE -> R.string.exit_crash
    ExitReasons.ANR -> R.string.exit_anr
    ExitReasons.EXIT_SELF -> R.string.exit_self
    ExitReasons.SIGNALED -> R.string.exit_signaled
    ExitReasons.FREEZER -> R.string.exit_freezer
    ExitReasons.PACKAGE_UPDATED -> R.string.exit_updated
    ExitReasons.PERMISSION_CHANGE -> R.string.exit_permission
    ExitReasons.EXCESSIVE_RESOURCE_USAGE -> R.string.exit_resources
    else -> R.string.exit_other
}

@Composable
fun ExitReasonsCard(preset: List<ExitReasons.Exit>? = null) {
    val ctx = LocalContext.current
    val ui = LocalUi.current
    val c = MaterialTheme.colorScheme
    val exits = remember(preset) { preset ?: ExitReasons.read(ctx) }
    SectionCard(stringResource(R.string.diag_exits), icon = R.drawable.ms_history) {
        if (preset == null && Build.VERSION.SDK_INT < 30) { Text(stringResource(R.string.diag_exits_old), color = c.onSurfaceVariant); return@SectionCard }
        if (exits.isEmpty()) { Text(stringResource(R.string.diag_exits_none), color = c.onSurfaceVariant); return@SectionCard }
        if (ExitReasons.killedByForceStop(exits)) {
            NoticeCard(R.drawable.ms_warning, stringResource(R.string.diag_exits_forcestop), c.errorContainer, c.error) {
                TextButton(onClick = { ui.push(Route.Setup(com.milad.frostpro.engine.BackendId.ACCESSIBILITY)) }) { Text(stringResource(R.string.fix_it)) }
            }
            Spacer(Modifier.height(8.dp))
        }
        exits.take(8).forEach { e ->
            val bad = e.reason == ExitReasons.USER_REQUESTED || e.reason == ExitReasons.CRASH || e.reason == ExitReasons.ANR || e.reason == ExitReasons.CRASH_NATIVE
            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(if (bad) c.error else c.outline))
                Spacer(Modifier.width(10.dp))
                Text(stringResource(exitText(e.reason)), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f),
                    color = if (bad) c.error else c.onSurface)
                Text(localDate(e.at, withTime = true), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
            }
        }
    }
}

// ---- shortcuts & tiles ----------------------------------------------------------------------------------------------

@Composable
fun ShortcutsCard() {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val lockAfter by app.data.settings.lockAfterRuns.flow.collectAsState()
    var pick by remember { mutableStateOf(false) }
    val canPin = remember { Shortcuts.canPin(ctx) }
    SectionCard(stringResource(R.string.shortcuts_title), icon = R.drawable.ms_widgets, subtitle = stringResource(R.string.shortcuts_sub)) {
        SwitchRow(stringResource(R.string.lock_after), stringResource(R.string.lock_after_sub), lockAfter, {
            app.data.settings.lockAfterRuns.value = it
            if (it && !ScreenLock.available(ctx)) Toast.makeText(ctx, R.string.lock_unavailable, Toast.LENGTH_LONG).show()
        }, icon = R.drawable.ms_lock)
        if (canPin) {
            fun pinned(ok: Boolean) { if (!ok) Toast.makeText(ctx, R.string.failed, Toast.LENGTH_SHORT).show() }
            ClickRow(stringResource(R.string.pin_freeze_lock), stringResource(R.string.sc_freeze_lock_long), R.drawable.ms_lock, tint = MaterialTheme.colorScheme.primary) {
                pinned(Shortcuts.pinAction(ctx, "freeze_lock", R.string.tile_freeze_lock, R.string.sc_freeze_lock_long, R.drawable.sc_freeze_lock, Actions.FREEZE_LOCK))
            }
            ClickRow(stringResource(R.string.pin_boost_lock), stringResource(R.string.sc_boost_lock_long), R.drawable.ms_rocket_launch, tint = Amber) {
                pinned(Shortcuts.pinAction(ctx, "boost_lock", R.string.tile_boost_lock, R.string.sc_boost_lock_long, R.drawable.sc_boost_lock, Actions.BOOST_LOCK))
            }
            ClickRow(stringResource(R.string.pin_close_app), stringResource(R.string.sc_close_long), R.drawable.ms_close, tint = Color(0xFFE5484D)) {
                pinned(Shortcuts.pinAction(ctx, "close_last", R.string.sc_close_short, R.string.sc_close_long, R.drawable.sc_close, Actions.CLOSE_LAST))
            }
            ClickRow(stringResource(R.string.pin_boost_open), stringResource(R.string.pin_boost_open_sub), R.drawable.ms_sports_esports, tint = Color(0xFF6A4CE0)) { pick = true }
        }
        Spacer(Modifier.height(6.dp))
        Text(stringResource(R.string.tiles_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (Build.VERSION.SDK_INT >= 33) {
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    Triple(com.milad.frostpro.tiles.FreezeLockTileService::class.java, R.string.tile_freeze_lock, R.drawable.ic_tile_freeze_lock),
                    Triple(com.milad.frostpro.tiles.BoostLockTileService::class.java, R.string.tile_boost_lock, R.drawable.ic_tile_boost_lock),
                    Triple(com.milad.frostpro.tiles.CloseAppTileService::class.java, R.string.tile_close_app, R.drawable.ic_tile_close),
                ).forEach { (cls, label, icon) ->
                    OutlinedButton(onClick = { requestTile(ctx, cls, label, icon) }, shape = CircleShape) {
                        Icon(painterResource(R.drawable.ms_add), null, Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text(stringResource(label))
                    }
                }
            }
        }
    }
    if (pick) SingleAppPickerSheet(stringResource(R.string.pick_app), onPick = { a ->
        pick = false
        if (!Shortcuts.pinBoostOpen(ctx, a.pkg, a.label)) Toast.makeText(ctx, R.string.failed, Toast.LENGTH_SHORT).show()
    }, onDismiss = { pick = false })
}

private fun requestTile(ctx: android.content.Context, cls: Class<*>, label: Int, icon: Int) {
    if (Build.VERSION.SDK_INT < 33) return
    runCatching {
        ctx.getSystemService(android.app.StatusBarManager::class.java).requestAddTileService(
            android.content.ComponentName(ctx, cls), ctx.getString(label),
            android.graphics.drawable.Icon.createWithResource(ctx, icon), ctx.mainExecutor) { }
    }
}

/** Pick one launchable app (Boost & open). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SingleAppPickerSheet(title: String, onPick: (com.milad.frostpro.core.AppInfo) -> Unit, onDismiss: () -> Unit) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val apps by app.apps.apps.collectAsState()
    var query by remember { mutableStateOf("") }
    val shown = remember(apps, query) {
        apps.orEmpty().filter { it.launchable && it.pkg != ctx.packageName && (query.isBlank() || it.label.contains(query, true) || it.pkg.contains(query, true)) }
            .sortedWith(compareBy<com.milad.frostpro.core.AppInfo> { it.system }.thenBy { it.label.lowercase() })
    }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.88f).padding(horizontal = 16.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(12.dp))
            SearchPill(query, { query = it }, stringResource(R.string.search_apps))
            Spacer(Modifier.height(8.dp))
            LazyColumn(Modifier.weight(1f).navigationBarsPadding()) {
                items(shown, key = { it.pkg }) { a ->
                    Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable { onPick(a) }.padding(vertical = 8.dp, horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        AppIcon(a.pkg, 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(a.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            com.milad.frostpro.ui.components.LtrText(a.pkg)
                        }
                        IconTile(R.drawable.ms_rocket_launch, Amber.copy(alpha = 0.16f), amberInk(), 34.dp)
                    }
                }
            }
        }
    }
}

/** Home: another Accessibility force-stopper is on. */
@Composable
fun ConflictHomeNotice(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val ui = LocalUi.current
    val tick = rememberResumeTick()
    val found = remember(tick) { runCatching { Conflicts.find(ctx) }.getOrDefault(emptyList()) }
    if (found.isEmpty()) return
    NoticeCard(R.drawable.ms_compare_arrows, stringResource(R.string.conflict_home, found.joinToString(", ") { it.label }),
        amberContainer(), amberInk(), modifier) {
        TextButton(onClick = { ui.push(Route.Diagnostics) }) { Text(stringResource(R.string.details)) }
    }
}

/** Home / Setup: the service is off or stuck; with the permission FrostPro repairs it right here. */
@Composable
fun a11yCanSelfHeal(): Boolean {
    val ctx = LocalContext.current
    val tick = rememberResumeTick()
    return remember(tick) { A11ySelfHeal.canWrite(ctx) }
}

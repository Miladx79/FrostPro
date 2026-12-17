package com.milad.frostpro.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.milad.frostpro.R
import com.milad.frostpro.engine.FreezeEngine
import com.milad.frostpro.engine.Level
import com.milad.frostpro.engine.Method
import com.milad.frostpro.engine.PendingQueue
import com.milad.frostpro.ui.MainTab
import com.milad.frostpro.ui.LocalUi
import com.milad.frostpro.ui.Route
import com.milad.frostpro.ui.common.LocalApp
import com.milad.frostpro.ui.common.TabHeader
import com.milad.frostpro.ui.common.backendColor
import com.milad.frostpro.ui.common.backendIcon
import com.milad.frostpro.ui.common.backendTitle
import com.milad.frostpro.ui.common.levelTitle
import com.milad.frostpro.ui.common.num
import com.milad.frostpro.ui.common.pct
import com.milad.frostpro.ui.components.CircleIconButton
import com.milad.frostpro.ui.components.IconTile
import com.milad.frostpro.ui.components.NoticeCard
import com.milad.frostpro.ui.components.SectionCard
import com.milad.frostpro.ui.components.StatusPill
import com.milad.frostpro.ui.components.navClearance
import com.milad.frostpro.ui.components.pressScale
import com.milad.frostpro.ui.theme.LocalFrostExtras
import kotlinx.coroutines.delay

@Composable
fun HomeScreen() {
    val app = LocalApp.current
    val ui = LocalUi.current
    val ctx = LocalContext.current
    val apps by app.apps.apps.collectAsState()
    val running by app.apps.running.collectAsState()
    val records by app.data.frozen.records.collectAsState()
    val list by app.data.settings.frostList.flow.collectAsState()
    val changes by app.engine.changes.collectAsState()
    val progress by app.engine.progress.collectAsState()
    val autoOff by app.data.settings.autoOnScreenOff.flow.collectAsState()
    val themeMode by app.data.settings.themeMode.flow.collectAsState()

    val frozenCount = remember(apps, records) { (apps ?: emptyList()).count { it.frozen } }
    // "Running" = what Boost would stop right now (same rules: user apps, really running / recently used, minus
    // protected and busy apps), so the number on Home matches the Boost dialog. Computed off the main thread.
    val boostable by produceState<Int?>(null, apps, running, changes) {
        value = runCatching { app.engine.boostTargets().size }.getOrNull()
    }
    val runningCount = boostable ?: remember(apps, running) {
        val r = running
        if (r != null) (apps ?: emptyList()).count { it.pkg in r && !it.system && it.pkg != ctx.packageName }
        else (apps ?: emptyList()).count { !it.stopped && it.launchable && !it.system && it.pkg != ctx.packageName }
    }
    val status by produceState<List<FreezeEngine.BackendStatus>?>(null, changes) { value = app.engine.backendStatus() }
    // RAM, refreshed every few seconds while visible
    // (binder calls: kept off the main thread)
    var avail by remember { mutableLongStateOf(-1L) }
    var total by remember { mutableLongStateOf(-1L) }
    LaunchedEffect(changes) {
        while (true) {
            val (a, t) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { app.engine.availMem() to app.engine.totalMem() }
            avail = a; total = t
            delay(4000)
        }
    }
    val blocked by com.milad.frostpro.engine.a11y.FrostAccessibilityService.launchBlocked.collectAsState()
    val a11yOn by com.milad.frostpro.engine.a11y.FrostAccessibilityService.connected.collectAsState()
    val tick = com.milad.frostpro.ui.setup.rememberResumeTick()
    val popupsDenied = remember(tick, a11yOn) {
        a11yOn && com.milad.frostpro.engine.OemCompat.miuiBackgroundStart(ctx) == com.milad.frostpro.engine.OemCompat.Perm.DENIED
    }

    var help by remember { androidx.compose.runtime.mutableStateOf(false) }
    if (help) com.milad.frostpro.ui.common.HelpSheet { help = false }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = navClearance()),
    ) {
        TabHeader(stringResource(R.string.app_name), stringResource(R.string.home_subtitle)) {
            val dark = LocalFrostExtras.current.isDark
            CircleIconButton(if (dark) R.drawable.ms_sunny else R.drawable.ms_dark_mode, stringResource(R.string.toggle_theme), {
                app.data.settings.themeMode.value = if (dark) "light" else "dark"
            })
            CircleIconButton(R.drawable.ms_info, stringResource(R.string.help_open), { help = true })
            CircleIconButton(R.drawable.ms_history, stringResource(R.string.history), { ui.push(Route.History) })
        }
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            HeroCard(
                availBytes = avail, totalBytes = total, running = runningCount, busy = progress != null,
                onBoost = { ui.boost() }, onFreezeList = { ui.freezeList() },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CountTile(frozenCount.toString(), stringResource(R.string.count_frozen), R.drawable.ms_ac_unit, MaterialTheme.colorScheme.primary, Modifier.weight(1f)) { ui.tab = MainTab.FROZEN }
                CountTile(runningCount.toString(), stringResource(R.string.count_running), R.drawable.ms_bolt, Color(0xFFF59E0B), Modifier.weight(1f)) { ui.tab = MainTab.APPS }
                CountTile(list.size.toString(), stringResource(R.string.count_list), R.drawable.ms_checklist, Color(0xFF14B8A6), Modifier.weight(1f)) { ui.push(Route.Lists("frost")) }
            }
            com.milad.frostpro.ui.cache.CacheCard()
            val privileged = status?.any { it.ready && it.id != com.milad.frostpro.engine.BackendId.ACCESSIBILITY } == true
            AnimatedVisibility(blocked || (popupsDenied && !privileged), enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                NoticeCard(R.drawable.ms_warning, stringResource(if (blocked) R.string.blocked_text else R.string.popups_denied_home),
                    MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.error) {
                    TextButton(onClick = { ui.push(Route.FixBackground) }) { Text(stringResource(R.string.fix_it)) }
                }
            }
            // Accessibility switched on but not bound (ROM killed it): say so instead of failing silently (1.0.2).
            val a11yDead by produceState(false, tick, a11yOn) {
                if (a11yOn) { value = false; return@produceState }
                delay(2500) // give Android a moment to (re)bind after FrostPro's process starts
                value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    com.milad.frostpro.engine.a11y.FrostAccessibilityService.isEnabledButNotRunning(ctx)
                }
            }
            // 1.3.0: with WRITE_SECURE_SETTINGS FrostPro repairs it right away instead of sending the user to Settings
            val canHeal = com.milad.frostpro.ui.common.a11yCanSelfHeal()
            androidx.compose.runtime.LaunchedEffect(a11yDead, canHeal) {
                if (a11yDead && canHeal) runCatching { com.milad.frostpro.engine.a11y.A11ySelfHeal.heal(ctx, "home", force = true) }
            }
            AnimatedVisibility(a11yDead, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                if (canHeal) NoticeCard(R.drawable.ms_auto_awesome, stringResource(R.string.a11y_repairing),
                    MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.tertiary)
                else NoticeCard(R.drawable.ms_warning, stringResource(R.string.a11y_not_running_text),
                    MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.error) {
                    Row {
                        TextButton(onClick = { ui.push(Route.Setup(com.milad.frostpro.engine.BackendId.ACCESSIBILITY)) }) { Text(stringResource(R.string.a11y_set_up_heal)) }
                        TextButton(onClick = {
                            runCatching { ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        }) { Text(stringResource(R.string.open_a11y_settings)) }
                    }
                }
            }
            // 1.3.0: another Accessibility force-stopper is on
            com.milad.frostpro.ui.common.ConflictHomeNotice()
            // 1.1.0: Usage access tells Boost / Freeze list which apps really ran (no exact list without Shizuku/root).
            val hints by app.data.settings.hintsSeen.flow.collectAsState()
            val usageMissing by produceState(false, tick, privileged, hints) {
                value = !privileged && "usage_card" !in hints &&
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { !app.apps.hasUsageAccess() }
            }
            AnimatedVisibility(usageMissing, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                NoticeCard(R.drawable.ms_data_usage, stringResource(R.string.usage_card_text),
                    MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.secondary) {
                    Row {
                        TextButton(onClick = { app.data.settings.markHint("usage_card") }) { Text(stringResource(R.string.usage_card_later)) }
                        TextButton(onClick = { com.milad.frostpro.ui.common.openUsageAccess(ctx) }) { Text(stringResource(R.string.usage_card_allow)) }
                    }
                }
            }
            // 1.3.0: rarely used apps → Freeze list
            val suggestDays by app.data.settings.suggestDays.flow.collectAsState()
            val rarely by produceState(0, tick, list, hints, suggestDays) {
                value = if ("suggest_home" in hints) 0 else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    runCatching {
                        val prot = app.data.settings.protectDefaults.value
                        com.milad.frostpro.engine.RarelyUsed.scan(ctx, suggestDays, list + app.data.settings.exceptions.value)
                            ?.suggestions?.count { !app.engine.guard.isProtected(it.pkg, prot) } ?: 0
                    }.getOrDefault(0)
                }
            }
            AnimatedVisibility(rarely > 0, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                NoticeCard(R.drawable.ms_snooze, stringResource(R.string.suggest_home, com.milad.frostpro.ui.common.num(rarely)),
                    MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.secondary) {
                    Row {
                        TextButton(onClick = { app.data.settings.markHint("suggest_home") }) { Text(stringResource(R.string.usage_card_later)) }
                        TextButton(onClick = { ui.push(Route.Lists("frost")) }) { Text(stringResource(R.string.suggest_review)) }
                    }
                }
            }
            EngineCard(status, onSetup = { ui.push(Route.Backends) })
            val pending = remember(changes) { PendingQueue.size(ctx) }
            AnimatedVisibility(pending > 0, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                NoticeCard(R.drawable.ms_schedule, pluralStringResource(R.plurals.pending_queue, pending, pending),
                    MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.tertiary)
            }
            QuickActions(
                autoOn = autoOff,
                onAuto = {
                    app.data.settings.autoOnScreenOff.value = !autoOff
                    com.milad.frostpro.core.Automation.sync(ctx)
                },
            )
            LastRun()
        }
    }
}

@Composable
private fun HeroCard(availBytes: Long, totalBytes: Long, running: Int, busy: Boolean, onBoost: () -> Unit, onFreezeList: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    val used = if (totalBytes > 0 && availBytes >= 0) 1f - availBytes.toFloat() / totalBytes else 0f
    val sweep = remember { Animatable(0f) }
    LaunchedEffect(used) { sweep.animateTo(used, spring(dampingRatio = 0.7f, stiffness = 60f)) }
    val haptics = LocalHapticFeedback.current
    Box(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.extraLarge)
            .background(Brush.linearGradient(listOf(c.primary, lerpColor(c.primary, c.tertiary, 0.75f))))
            .padding(20.dp),
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(118.dp), contentAlignment = Alignment.Center) {
                    val track = c.onPrimary.copy(alpha = 0.18f)
                    val glow = c.onPrimary
                    Canvas(Modifier.size(118.dp)) {
                        val stroke = 12.dp.toPx()
                        val inset = stroke / 2
                        val arcSize = Size(size.width - stroke, size.height - stroke)
                        drawArc(track, 135f, 270f, false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
                        drawArc(
                            Brush.sweepGradient(listOf(glow.copy(alpha = 0.55f), glow, glow.copy(alpha = 0.55f))),
                            135f, 270f * sweep.value.coerceIn(0f, 1f), false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round),
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(pct((sweep.value * 100).toInt()), style = MaterialTheme.typography.headlineMedium, color = c.onPrimary, fontWeight = FontWeight.ExtraBold)
                        Text(stringResource(R.string.ram_used), style = MaterialTheme.typography.labelSmall, color = c.onPrimary.copy(alpha = 0.8f))
                    }
                }
                Spacer(Modifier.width(18.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.hero_title), style = MaterialTheme.typography.titleLarge, color = c.onPrimary)
                    Spacer(Modifier.height(4.dp))
                    if (availBytes > 0 && totalBytes > 0) Text(
                        stringResource(R.string.ram_free_of, com.milad.frostpro.ui.common.AppLocale.size(ctx, availBytes), com.milad.frostpro.ui.common.AppLocale.size(ctx, totalBytes)),
                        style = MaterialTheme.typography.bodyMedium, color = c.onPrimary.copy(alpha = 0.85f),
                    )
                    Text(pluralStringResource(R.plurals.hero_running, running, running), style = MaterialTheme.typography.bodyMedium, color = c.onPrimary.copy(alpha = 0.85f))
                }
            }
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val interaction = remember { MutableInteractionSource() }
                Row(
                    Modifier.weight(1.4f).height(56.dp).pressScale(interaction, 0.95f).clip(CircleShape).background(c.onPrimary)
                        .clickable(interaction, ripple(), enabled = !busy) { haptics.performHapticFeedback(HapticFeedbackType.Confirm); onBoost() },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(painterResource(R.drawable.ms_rocket_launch), null, tint = c.primary, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(if (busy) R.string.working else R.string.action_boost), style = MaterialTheme.typography.titleMedium, color = c.primary)
                }
                val i2 = remember { MutableInteractionSource() }
                Row(
                    Modifier.weight(1f).height(56.dp).pressScale(i2, 0.95f).clip(CircleShape).background(c.onPrimary.copy(alpha = 0.16f))
                        .clickable(i2, ripple(), enabled = !busy) { haptics.performHapticFeedback(HapticFeedbackType.Confirm); onFreezeList() },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(painterResource(R.drawable.ms_ac_unit), null, tint = c.onPrimary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.action_freeze_list_short), style = MaterialTheme.typography.titleSmall, color = c.onPrimary)
                }
            }
        }
    }
}

private fun lerpColor(a: Color, b: Color, t: Float) = androidx.compose.ui.graphics.lerp(a, b, t)

@Composable
private fun CountTile(value: String, label: String, icon: Int, tint: Color, modifier: Modifier, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier.pressScale(interaction).clip(MaterialTheme.shapes.large).background(c.surfaceContainerLow)
            .clickable(interaction, ripple(), onClick = onClick).padding(14.dp),
    ) {
        IconTile(icon, tint.copy(alpha = 0.16f), tint, 36.dp)
        Spacer(Modifier.height(10.dp))
        val animated by animateFloatAsState(value.toFloatOrNull() ?: 0f, tween(600), label = "count")
        Text(num(animated.toInt()), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
        Text(label, style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant, maxLines = 1)
    }
}

@Composable
private fun EngineCard(status: List<FreezeEngine.BackendStatus>?, onSetup: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val ready = status?.filter { it.ready }.orEmpty()
    val best = ready.firstOrNull()
    if (status != null && best == null) {
        NoticeCard(R.drawable.ms_warning, stringResource(R.string.engine_none), c.errorContainer, c.error) {
            TextButton(onClick = onSetup) { Text(stringResource(R.string.set_up)) }
        }
        return
    }
    SectionCard(stringResource(R.string.engine_title), icon = R.drawable.ms_speed,
        trailing = { TextButton(onClick = onSetup) { Text(stringResource(R.string.manage)) } }) {
        if (status == null) { Text(stringResource(R.string.checking), color = c.onSurfaceVariant); return@SectionCard }
        val methods = ready.flatMap { it.methods }.toSet()
        val level = when {
            Method.DISABLE in methods || Method.HIDE in methods -> Level.DEEP
            Method.SUSPEND in methods -> Level.SUSPEND
            Method.RESTRICT in methods -> Level.RESTRICT
            else -> Level.FORCE_STOP
        }
        Text(stringResource(R.string.engine_best, stringResource(levelTitle(level))), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ready.take(3).forEach { b ->
                val col = backendColor(b.id)
                StatusPill(stringResource(backendTitle(b.id)), col.copy(alpha = 0.16f), col, icon = backendIcon(b.id))
            }
        }
    }
}

@Composable
private fun QuickActions(autoOn: Boolean, onAuto: () -> Unit) {
    val ui = LocalUi.current
    data class QA(val icon: Int, val label: Int, val tint: Color, val active: Boolean = false, val onClick: () -> Unit)
    val items = listOf(
        QA(R.drawable.ms_apps, R.string.qa_drawer, Color(0xFF6A4CE0)) { ui.tab = MainTab.FROZEN },
        QA(R.drawable.ms_category, R.string.qa_groups, Color(0xFF14B8A6)) { ui.push(Route.Groups) },
        QA(R.drawable.ms_schedule, R.string.qa_schedules, Color(0xFF3B82F6)) { ui.push(Route.Schedules) },
        QA(R.drawable.ms_lock_clock, R.string.qa_auto, Color(0xFFF59E0B), active = autoOn, onClick = onAuto),
        QA(R.drawable.ms_insights, R.string.qa_stats, Color(0xFFE5484D)) { ui.push(Route.Stats) },
        QA(R.drawable.ms_lock_open, R.string.qa_unfreeze_all, Color(0xFF00A383)) { ui.unfreezeAll() },
    )
    SectionCard(stringResource(R.string.quick_actions), icon = R.drawable.ms_bolt) {
        items.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { qa ->
                    val interaction = remember { MutableInteractionSource() }
                    val c = MaterialTheme.colorScheme
                    Column(
                        Modifier.weight(1f).fillMaxHeight().pressScale(interaction, 0.94f).clip(RoundedCornerShape(20.dp))
                            .background(if (qa.active) qa.tint.copy(alpha = 0.22f) else c.surfaceContainerHigh)
                            .clickable(interaction, ripple(), onClick = qa.onClick).padding(vertical = 14.dp, horizontal = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        IconTile(qa.icon, qa.tint.copy(alpha = if (qa.active) 0.9f else 0.16f), if (qa.active) Color.White else qa.tint, 40.dp)
                        Spacer(Modifier.height(8.dp))
                        Text(stringResource(qa.label), style = MaterialTheme.typography.labelMedium, maxLines = 2,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun LastRun() {
    val app = LocalApp.current
    val ui = LocalUi.current
    val ctx = LocalContext.current
    val r by app.engine.lastReport.collectAsState()
    val report = r ?: return
    if (report.results.isEmpty()) return
    SectionCard(stringResource(R.string.last_run), icon = R.drawable.ms_task_alt,
        trailing = { TextButton(onClick = { ui.push(Route.History) }) { Text(stringResource(R.string.history)) } }) {
        Text(com.milad.frostpro.core.Actions.summary(ctx, report), style = MaterialTheme.typography.bodyMedium)
        if (report.failed.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            report.failed.take(3).forEach {
                Text("• ${app.engine.inspector.label(it.pkg)}: ${com.milad.frostpro.ui.common.Reasons.localize(ctx, it.error)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, maxLines = 2)
            }
        }
    }
}

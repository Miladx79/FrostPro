package com.milad.frostpro.ui.settings

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import com.milad.frostpro.BuildConfig
import com.milad.frostpro.R
import com.milad.frostpro.core.ApiReceiver
import com.milad.frostpro.core.Automation
import com.milad.frostpro.core.Notifications
import com.milad.frostpro.core.SelfUpdater
import com.milad.frostpro.engine.Level
import com.milad.frostpro.engine.Source
import com.milad.frostpro.ui.LocalUi
import com.milad.frostpro.ui.Route
import com.milad.frostpro.ui.apps.LevelPickerDialog
import com.milad.frostpro.ui.common.LocalApp
import com.milad.frostpro.ui.common.TabHeader
import com.milad.frostpro.ui.common.levelTitle
import com.milad.frostpro.ui.components.CircleIconButton
import com.milad.frostpro.ui.components.ClickRow
import com.milad.frostpro.ui.components.NoticeCard
import com.milad.frostpro.ui.components.SectionCard
import com.milad.frostpro.ui.components.SegmentedChoice
import com.milad.frostpro.ui.components.SwitchRow
import com.milad.frostpro.ui.components.groupShape
import com.milad.frostpro.ui.components.navClearance
import com.milad.frostpro.ui.components.pressScale
import com.milad.frostpro.ui.kit.ThemeKit
import com.milad.frostpro.ui.theme.LocalFrostExtras
import com.milad.frostpro.ui.theme.presetScheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Lets other screens open a specific settings page. */
object SettingsNav { val request = kotlinx.coroutines.flow.MutableStateFlow<String?>(null) }

data class SettingsCategory(val key: String, val title: Int, val subtitle: Int, val icon: Int, val tint: Color)

val SETTINGS_CATEGORIES = listOf(
    SettingsCategory("appearance", R.string.cat_appearance, R.string.cat_appearance_sub, R.drawable.ms_palette, Color(0xFF7C4DFF)),
    SettingsCategory("engine", R.string.cat_engine, R.string.cat_engine_sub, R.drawable.ms_ac_unit, Color(0xFF2459D1)),
    SettingsCategory("automation", R.string.cat_automation, R.string.cat_automation_sub, R.drawable.ms_schedule, Color(0xFF00A383)),
    SettingsCategory("lists", R.string.cat_lists, R.string.cat_lists_sub, R.drawable.ms_checklist, Color(0xFF14B8A6)),
    SettingsCategory("notifications", R.string.cat_notifications, R.string.cat_notifications_sub, R.drawable.ms_notifications, Color(0xFFFFB300)),
    SettingsCategory("backup", R.string.cat_backup, R.string.cat_backup_sub, R.drawable.ms_backup, Color(0xFFFF6D3A)),
    SettingsCategory("updates", R.string.cat_updates, R.string.cat_updates_sub, R.drawable.ms_system_update, Color(0xFF0EA5B7)),
    SettingsCategory("about", R.string.cat_about, R.string.cat_about_sub, R.drawable.ms_info, Color(0xFFE5484D)),
)

@Composable
fun SettingsScreen() {
    var page by rememberSaveable { mutableStateOf<String?>(null) }
    val requested by SettingsNav.request.collectAsState()
    LaunchedEffect(requested) { requested?.let { page = it; SettingsNav.request.value = null } }
    BackHandler(page != null) { page = null }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val glow = LocalFrostExtras.current.glow
    AnimatedContent(
        targetState = page,
        transitionSpec = {
            val forward = targetState != null
            val dir = if (forward != rtl) 1 else -1
            (slideInHorizontally(spring(dampingRatio = 0.86f, stiffness = 420f)) { it / 3 * dir } + fadeIn(spring(stiffness = 600f)))
                .togetherWith(slideOutHorizontally(spring(stiffness = 600f)) { -it / 4 * dir } + fadeOut(spring(stiffness = 900f)))
        },
        label = "settingsPage",
    ) { pg ->
        Column(
            Modifier.fillMaxSize().background(Brush.verticalGradient(0f to glow, 0.3f to Color.Transparent))
                .verticalScroll(rememberScrollState()).padding(bottom = navClearance()),
        ) {
            if (pg == null) {
                TabHeader(stringResource(R.string.nav_settings), stringResource(R.string.settings_sub))
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    SETTINGS_CATEGORIES.forEachIndexed { i, cat -> CategoryRow(cat, groupShape(i, SETTINGS_CATEGORIES.size)) { page = cat.key } }
                }
            } else {
                PageHeader(pg) { page = null }
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    when (pg) {
                        "appearance" -> AppearancePage()
                        "engine" -> EnginePage()
                        "automation" -> AutomationPage()
                        "lists" -> ListsPage()
                        "notifications" -> NotificationsPage()
                        "backup" -> BackupPage()
                        "updates" -> UpdatesPage()
                        "about" -> AboutPage()
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryRow(cat: SettingsCategory, shape: androidx.compose.ui.graphics.Shape, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    Row(
        Modifier.fillMaxWidth().pressScale(interaction).clip(shape).background(c.surfaceContainerLow)
            .clickable(interaction, ripple(), onClick = onClick).heightIn(min = 76.dp).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(52.dp).clip(RoundedCornerShape(18.dp)).background(cat.tint.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
            Icon(painterResource(cat.icon), null, tint = cat.tint, modifier = Modifier.size(30.dp))
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(cat.title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(stringResource(cat.subtitle), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 2)
        }
        Icon(painterResource(R.drawable.ms_chevron_right), null, tint = c.onSurfaceVariant)
    }
}

@Composable
private fun PageHeader(key: String, onBack: () -> Unit) {
    val cat = SETTINGS_CATEGORIES.firstOrNull { it.key == key } ?: return
    Row(Modifier.windowInsetsPadding(WindowInsets.statusBars).padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        CircleIconButton(R.drawable.ms_arrow_back, stringResource(R.string.back), onBack)
        Spacer(Modifier.width(12.dp))
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(16.dp)).background(cat.tint.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
            Icon(painterResource(cat.icon), null, tint = cat.tint, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.width(12.dp))
        Text(stringResource(cat.title), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
    }
}

// ---- Appearance ------------------------------------------------------------------------------------------------

@Composable
private fun AppearancePage() {
    val s = LocalApp.current.data.settings
    val ctx = LocalContext.current
    val mode by s.themeMode.flow.collectAsState()
    val dynamic by s.dynamicColor.flow.collectAsState()
    val amoled by s.amoled.flow.collectAsState()
    val themeId by s.themeId.flow.collectAsState()
    val contrast by s.contrast.flow.collectAsState()
    val motion by s.motion.flow.collectAsState()
    val font by s.font.flow.collectAsState()
    val textScale by s.textScale.flow.collectAsState()
    val corners by s.corners.flow.collectAsState()
    val density by s.density.flow.collectAsState()
    val backdrop by s.backdrop.flow.collectAsState()
    val startTab by s.startTab.flow.collectAsState()
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current

    SectionCard(stringResource(R.string.theme), icon = R.drawable.ms_dark_mode) {
        SegmentedChoice(listOf("system" to stringResource(R.string.theme_system), "light" to stringResource(R.string.theme_light), "dark" to stringResource(R.string.theme_dark)),
            mode, { s.themeMode.value = it })
        Spacer(Modifier.height(6.dp))
        SwitchRow(stringResource(R.string.pure_black), stringResource(R.string.pure_black_sub), amoled, { s.amoled.value = it })
        if (Build.VERSION.SDK_INT >= 31) SwitchRow(stringResource(R.string.dynamic_color), stringResource(R.string.dynamic_color_sub), dynamic, { s.dynamicColor.value = it })
    }
    SectionCard(stringResource(R.string.palette), icon = R.drawable.ms_palette, subtitle = if (dynamic) stringResource(R.string.palette_dynamic_note) else null) {
        val dark = LocalFrostExtras.current.isDark
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ThemeKit.PRESETS.forEach { spec ->
                val sc = remember(spec.id, dark) { presetScheme(spec.id, dark) }
                val sel = spec.id == themeId && !dynamic
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(62.dp)) {
                    Box(
                        Modifier.size(56.dp).clip(CircleShape)
                            .background(Brush.sweepGradient(listOf(sc.primary, sc.tertiary, sc.secondaryContainer, sc.primary)))
                            .then(if (sel) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                            .clickable {
                                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.SegmentTick)
                                s.themeId.value = spec.id; if (dynamic) s.dynamicColor.value = false
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(Modifier.size(22.dp).clip(CircleShape).background(sc.surface), contentAlignment = Alignment.Center) {
                            if (sel) Icon(painterResource(R.drawable.ms_check), null, tint = sc.primary, modifier = Modifier.size(16.dp))
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(spec.name, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }
        }
    }
    SectionCard(stringResource(R.string.readability), icon = R.drawable.ms_contrast) {
        Text(stringResource(R.string.contrast), style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(6.dp))
        SegmentedChoice(listOf("system" to stringResource(R.string.theme_system), "standard" to stringResource(R.string.contrast_standard),
            "medium" to stringResource(R.string.contrast_medium), "high" to stringResource(R.string.contrast_high)), contrast, { s.contrast.value = it })
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.font), style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(6.dp))
        SegmentedChoice(listOf("vazirmatn" to "Vazirmatn", "system" to stringResource(R.string.font_system)), font, { s.font.value = it })
        Spacer(Modifier.height(12.dp))
        var scale by remember { mutableFloatStateOf(textScale) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.text_size), style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            Text("${(scale * 100).toInt()}%", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        Slider(scale, { scale = it }, valueRange = 0.85f..1.4f, steps = 10, onValueChangeFinished = { s.textScale.value = scale })
    }
    SectionCard(stringResource(R.string.layout_style), icon = R.drawable.ms_rounded_corner) {
        Text(stringResource(R.string.corners), style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(6.dp))
        SegmentedChoice(listOf("round" to stringResource(R.string.corners_round), "soft" to stringResource(R.string.corners_soft), "sharp" to stringResource(R.string.corners_sharp)),
            corners, { s.corners.value = it })
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.density), style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(6.dp))
        SegmentedChoice(listOf("compact" to stringResource(R.string.density_compact), "comfortable" to stringResource(R.string.density_comfortable), "roomy" to stringResource(R.string.density_roomy)),
            density, { s.density.value = it })
        Spacer(Modifier.height(6.dp))
        SwitchRow(stringResource(R.string.calm_motion), stringResource(R.string.calm_motion_sub), motion == "standard", { s.motion.value = if (it) "standard" else "expressive" })
        SwitchRow(stringResource(R.string.frost_backdrop), stringResource(R.string.frost_backdrop_sub), backdrop, { s.backdrop.value = it })
    }
    SectionCard(stringResource(R.string.language), icon = R.drawable.ms_language) {
        val current = AppCompatDelegate.getApplicationLocales().toLanguageTags().substringBefore(',').substringBefore('-')
        SegmentedChoice(listOf("" to stringResource(R.string.lang_system), "fa" to "فارسی", "en" to "English"), current, { tag ->
            AppCompatDelegate.setApplicationLocales(if (tag.isEmpty()) LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(tag))
        })
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.start_page), style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(6.dp))
        SegmentedChoice(listOf("home" to stringResource(R.string.nav_home), "apps" to stringResource(R.string.nav_apps), "frozen" to stringResource(R.string.nav_frozen)),
            startTab, { s.startTab.value = it })
    }
    TextButton(onClick = { s.resetAppearance(); Toast.makeText(ctx, R.string.reset_done, Toast.LENGTH_SHORT).show() }, modifier = Modifier.fillMaxWidth()) {
        Icon(painterResource(R.drawable.ms_restore_page), null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.reset_appearance))
    }
}

// ---- Engine ----------------------------------------------------------------------------------------------------

@Composable
private fun EnginePage() {
    val app = LocalApp.current
    val ui = LocalUi.current
    val s = app.data.settings
    val level by s.defaultLevel.flow.collectAsState()
    val boost by s.boostLevel.flow.collectAsState()
    val deep by s.deepMethod.flow.collectAsState()
    val restrict by s.restrictOnFreeze.flow.collectAsState()
    val protect by s.protectDefaults.flow.collectAsState()
    val boostSystem by s.boostIncludeSystem.flow.collectAsState()
    val skipBusy by s.skipMedia.flow.collectAsState()
    val recentHours by s.boostRecentHours.flow.collectAsState()
    var pick by remember { mutableStateOf<String?>(null) }
    SectionCard(stringResource(R.string.backends_title), icon = R.drawable.ms_speed) {
        ClickRow(stringResource(R.string.manage_backends), stringResource(R.string.manage_backends_sub), R.drawable.ms_tune) { ui.push(Route.Backends) }
    }
    SectionCard(stringResource(R.string.levels), icon = R.drawable.ms_ac_unit) {
        ClickRow(stringResource(R.string.default_level), stringResource(levelTitle(Level.of(level))), R.drawable.ms_ac_unit) { pick = "default" }
        ClickRow(stringResource(R.string.boost_level), stringResource(levelTitle(Level.of(boost))), R.drawable.ms_rocket_launch) { pick = "boost" }
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.deep_method), style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(6.dp))
        SegmentedChoice(listOf("disable" to stringResource(R.string.method_disable), "hide" to stringResource(R.string.method_hide)), deep, { s.deepMethod.value = it })
        Text(stringResource(R.string.deep_method_sub), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
        Spacer(Modifier.height(6.dp))
        SwitchRow(stringResource(R.string.restrict_on_freeze), stringResource(R.string.restrict_on_freeze_sub), restrict, { s.restrictOnFreeze.value = it })
        // 1.1.0: say plainly what a level means when only Accessibility is set up.
        val status by androidx.compose.runtime.produceState<List<com.milad.frostpro.engine.FreezeEngine.BackendStatus>?>(null) { value = app.engine.backendStatus() }
        val a11yOnly = status?.let { st -> st.none { it.ready && it.id != com.milad.frostpro.engine.BackendId.ACCESSIBILITY } } == true
        if (a11yOnly) NoticeCard(R.drawable.ms_info, stringResource(R.string.a11y_levels_note),
            MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.tertiary, Modifier.padding(top = 8.dp))
    }
    SectionCard(stringResource(R.string.boost_targets), icon = R.drawable.ms_rocket_launch, subtitle = stringResource(R.string.boost_targets_sub)) {
        SwitchRow(stringResource(R.string.boost_system), stringResource(R.string.boost_system_sub), boostSystem, { s.boostIncludeSystem.value = it })
        SwitchRow(stringResource(R.string.boost_skip_busy), stringResource(R.string.boost_skip_busy_sub), skipBusy, { s.skipMedia.value = it })
        val skipIdle by s.skipIdleApps.flow.collectAsState()
        SwitchRow(stringResource(R.string.skip_idle_title), stringResource(R.string.skip_idle_sub), skipIdle, { s.skipIdleApps.value = it })
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.boost_recent), style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(6.dp))
        SegmentedChoice(listOf("3" to com.milad.frostpro.ui.common.num(3) + stringResource(R.string.hours_short), "12" to com.milad.frostpro.ui.common.num(12) + stringResource(R.string.hours_short),
            "24" to com.milad.frostpro.ui.common.num(24) + stringResource(R.string.hours_short), "0" to stringResource(R.string.boost_recent_all)),
            recentHours.toString(), { s.boostRecentHours.value = it.toInt() })
        Text(stringResource(R.string.boost_recent_sub), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
    }
    SectionCard(stringResource(R.string.safety), icon = R.drawable.ms_verified_user) {
        SwitchRow(stringResource(R.string.protect_defaults), stringResource(R.string.protect_defaults_sub), protect, { s.protectDefaults.value = it })
        val lock by s.appLock.flow.collectAsState()
        SwitchRow(stringResource(R.string.app_lock), stringResource(R.string.app_lock_setting_sub), lock, { s.appLock.value = it }, icon = R.drawable.ms_fingerprint)
    }
    NoticeCard(R.drawable.ms_info, stringResource(R.string.android15_note), MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurfaceVariant)
    pick?.let { which ->
        LevelPickerDialog(stringResource(if (which == "boost") R.string.boost_level else R.string.default_level), onPick = { lv ->
            if (lv != null) { if (which == "boost") s.boostLevel.value = lv.key else s.defaultLevel.value = lv.key }
            pick = null
        }, onDismiss = { pick = null })
    }
}

// ---- Automation ------------------------------------------------------------------------------------------------

@Composable
private fun AutomationPage() {
    val app = LocalApp.current
    val ui = LocalUi.current
    val ctx = LocalContext.current
    val s = app.data.settings
    val screenOff by s.autoOnScreenOff.flow.collectAsState()
    val delay by s.screenOffDelaySec.flow.collectAsState()
    val bg by s.autoOnBackground.flow.collectAsState()
    val minutes by s.backgroundMinutes.flow.collectAsState()
    val charging by s.skipWhileCharging.flow.collectAsState()
    val pending by s.runPendingOnUnlock.flow.collectAsState()
    val refreeze by s.refreezeOnLeave.flow.collectAsState()
    val refreezeDelay by s.refreezeDelaySec.flow.collectAsState()
    val newApps by s.newInstallPrompt.flow.collectAsState()
    val persistent by s.persistentNotification.flow.collectAsState()
    var api by remember { mutableStateOf(ApiReceiver.isEnabled(ctx)) }
    fun sync() = Automation.sync(ctx)

    SectionCard(stringResource(R.string.auto_triggers), icon = R.drawable.ms_lock_clock, subtitle = stringResource(R.string.auto_triggers_sub)) {
        SwitchRow(stringResource(R.string.auto_screen_off), stringResource(R.string.auto_screen_off_sub, delay), screenOff, { s.autoOnScreenOff.value = it; sync() }, icon = R.drawable.ms_lock)
        AnimatedVisibility(screenOff) {
            SliderRow(stringResource(R.string.delay_seconds), delay.toFloat(), 0f..300f, 19, { "${it.toInt()} s" }) { s.screenOffDelaySec.value = it.toInt() }
        }
        SwitchRow(stringResource(R.string.auto_background), stringResource(R.string.auto_background_sub, minutes), bg, { s.autoOnBackground.value = it; sync() }, icon = R.drawable.ms_timer)
        AnimatedVisibility(bg) {
            SliderRow(stringResource(R.string.delay_minutes), minutes.toFloat(), 1f..120f, 0, { "${it.toInt()} min" }) { s.backgroundMinutes.value = it.toInt() }
        }
        SwitchRow(stringResource(R.string.skip_charging), stringResource(R.string.skip_charging_sub), charging, { s.skipWhileCharging.value = it })
        SwitchRow(stringResource(R.string.run_pending_unlock), stringResource(R.string.run_pending_unlock_sub), pending, { s.runPendingOnUnlock.value = it; sync() })
        Spacer(Modifier.height(6.dp))
        ClickRow(stringResource(R.string.frost_list), stringResource(R.string.frost_list_sub), R.drawable.ms_checklist) { ui.push(Route.Lists("frost")) }
    }
    // 1.3.0: Freeze & lock / Boost & lock / Close app / Boost & open
    com.milad.frostpro.ui.common.ShortcutsCard()
    SectionCard(stringResource(R.string.drawer_title), icon = R.drawable.ms_apps) {
        SwitchRow(stringResource(R.string.refreeze_leave), stringResource(R.string.refreeze_leave_sub, refreezeDelay), refreeze, { s.refreezeOnLeave.value = it })
        AnimatedVisibility(refreeze) {
            SliderRow(stringResource(R.string.delay_seconds), refreezeDelay.toFloat(), 0f..300f, 19, { "${it.toInt()} s" }) { s.refreezeDelaySec.value = it.toInt() }
        }
    }
    SectionCard(stringResource(R.string.schedules), icon = R.drawable.ms_schedule) {
        ClickRow(stringResource(R.string.manage_schedules), stringResource(R.string.schedules_sub), R.drawable.ms_calendar_month) { ui.push(Route.Schedules) }
    }
    SectionCard(stringResource(R.string.more), icon = R.drawable.ms_tune) {
        SwitchRow(stringResource(R.string.new_app_prompt), stringResource(R.string.new_app_prompt_sub), newApps, { s.newInstallPrompt.value = it })
        SwitchRow(stringResource(R.string.persistent_notif), stringResource(R.string.persistent_notif_sub), persistent, { s.persistentNotification.value = it; sync() })
        SwitchRow(stringResource(R.string.api_enable), stringResource(R.string.api_enable_sub), api, { api = it; ApiReceiver.setEnabled(ctx, it) })
        AnimatedVisibility(api) { com.milad.frostpro.ui.setup.CommandBox(API_HELP) }
    }
}

private const val API_HELP = """Broadcast to com.milad.frostpro:
  …action.FREEZE / UNFREEZE / TOGGLE   extra pkg or pkgs (a,b,c), level
  …action.BOOST / FREEZE_LIST / UNFREEZE_ALL
  …action.FREEZE_GROUP / UNFREEZE_GROUP   extra group (id)
(… = com.milad.frostpro)"""

@Composable
private fun SliderRow(title: String, value: Float, range: ClosedFloatingPointRange<Float>, steps: Int, label: (Float) -> String, onDone: (Float) -> Unit) {
    var v by remember(value) { mutableFloatStateOf(value) }
    Column(Modifier.padding(start = 54.dp, bottom = 6.dp)) {
        Row {
            Text(title, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(label(v), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        Slider(v, { v = it }, valueRange = range, steps = steps, onValueChangeFinished = { onDone(v) })
    }
}

// ---- Lists -----------------------------------------------------------------------------------------------------

@Composable
private fun ListsPage() {
    val app = LocalApp.current
    val ui = LocalUi.current
    val list by app.data.settings.frostList.flow.collectAsState()
    val exc by app.data.settings.exceptions.flow.collectAsState()
    val groups by app.data.groups.groups.collectAsState()
    SectionCard(null) {
        ClickRow(stringResource(R.string.frost_list), androidx.compose.ui.res.pluralStringResource(R.plurals.apps_count, list.size, list.size), R.drawable.ms_checklist, tint = Color(0xFF14B8A6)) { ui.push(Route.Lists("frost")) }
        ClickRow(stringResource(R.string.exceptions), androidx.compose.ui.res.pluralStringResource(R.plurals.apps_count, exc.size, exc.size), R.drawable.ms_shield, tint = Color(0xFF64748B)) { ui.push(Route.Lists("exceptions")) }
        ClickRow(stringResource(R.string.groups), androidx.compose.ui.res.pluralStringResource(R.plurals.groups_count, groups.size, groups.size), R.drawable.ms_category, tint = Color(0xFF6A4CE0)) { ui.push(Route.Groups) }
    }
    NoticeCard(R.drawable.ms_lightbulb, stringResource(R.string.lists_explain), MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.secondary)
}

// ---- Notifications ---------------------------------------------------------------------------------------------

@Composable
private fun NotificationsPage() {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val tick = com.milad.frostpro.ui.setup.rememberResumeTick()
    val allowed = remember(tick) { Notifications.canPost(ctx) }
    val results by app.data.settings.notifyResults.flow.collectAsState()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    SectionCard(stringResource(R.string.cat_notifications), icon = R.drawable.ms_notifications) {
        Text(stringResource(R.string.notif_why), style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(10.dp))
        Text(stringResource(if (allowed) R.string.notif_state_on else R.string.notif_state_off), style = MaterialTheme.typography.labelLarge,
            color = if (allowed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!allowed) Button(onClick = {
                if (Build.VERSION.SDK_INT >= 33) launcher.launch(android.Manifest.permission.POST_NOTIFICATIONS) else openNotifSettings(ctx)
            }, shape = CircleShape) { Text(stringResource(R.string.allow)) }
            FilledTonalButton(onClick = { openNotifSettings(ctx) }, shape = CircleShape) { Text(stringResource(R.string.notif_channels)) }
        }
        Spacer(Modifier.height(6.dp))
        SwitchRow(stringResource(R.string.notify_results), stringResource(R.string.notify_results_sub), results, { app.data.settings.notifyResults.value = it })
    }
}

private fun openNotifSettings(ctx: android.content.Context) {
    runCatching { ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

// ---- Backup ----------------------------------------------------------------------------------------------------

@Composable
private fun BackupPage() {
    val app = LocalApp.current
    val ui = LocalUi.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var restored by remember { mutableStateOf<com.milad.frostpro.data.FrostData.RestoreResult?>(null) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { ctx.contentResolver.openOutputStream(uri)?.use { it.write(app.data.exportBackup(BuildConfig.VERSION_NAME).toByteArray()) } != null }.getOrDefault(false)
            }
            Toast.makeText(ctx, if (ok) R.string.backup_saved else R.string.failed, Toast.LENGTH_SHORT).show()
        }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching { app.data.importBackup(ctx.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }) }.getOrNull()
            }
            if (r == null) Toast.makeText(ctx, R.string.backup_invalid, Toast.LENGTH_LONG).show()
            else {
                com.milad.frostpro.core.Schedules.rescheduleAll(ctx); Automation.sync(ctx); com.milad.frostpro.core.Shortcuts.publishDynamic(ctx)
                restored = r
            }
        }
    }
    SectionCard(stringResource(R.string.cat_backup), icon = R.drawable.ms_backup, subtitle = stringResource(R.string.backup_sub)) {
        ClickRow(stringResource(R.string.backup_export), stringResource(R.string.backup_export_sub), R.drawable.ms_upload) {
            export.launch("FrostPro-backup-${java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US).format(java.util.Date())}.json")
        }
        ClickRow(stringResource(R.string.backup_import), stringResource(R.string.backup_import_sub), R.drawable.ms_download) {
            import.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
        }
    }
    restored?.let { r ->
        AlertDialog(
            onDismissRequest = { restored = null },
            icon = { Icon(painterResource(R.drawable.ms_task_alt), null) },
            title = { Text(stringResource(R.string.backup_restored)) },
            text = { Text(stringResource(R.string.backup_restored_body, r.groups, r.schedules, r.frozenListed.size)) },
            confirmButton = {
                if (r.frozenListed.isNotEmpty()) TextButton(onClick = { ui.freeze(r.frozenListed, null, Source.USER); restored = null }) { Text(stringResource(R.string.refreeze_them)) }
            },
            dismissButton = { TextButton(onClick = { restored = null }) { Text(stringResource(R.string.close)) } },
        )
    }
}

// ---- Updates ---------------------------------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun UpdatesPage() {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val auto by app.data.settings.updateChecks.flow.collectAsState()
    val st by SelfUpdater.state.collectAsState()
    SectionCard(stringResource(R.string.cat_updates), icon = R.drawable.ms_system_update) {
        Text(stringResource(R.string.current_version, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(6.dp))
        SwitchRow(stringResource(R.string.auto_update_check), stringResource(R.string.auto_update_check_sub), auto, { app.data.settings.updateChecks.value = it })
        Spacer(Modifier.height(8.dp))
        when (val s = st) {
            SelfUpdater.State.Checking -> LinearWavyProgressIndicator(Modifier.fillMaxWidth())
            SelfUpdater.State.UpToDate -> Text(stringResource(R.string.up_to_date), color = MaterialTheme.colorScheme.primary)
            is SelfUpdater.State.Available -> {
                Text(stringResource(R.string.update_available_text, s.release.tag), style = MaterialTheme.typography.titleSmall)
                if (s.release.notes.isNotBlank()) Text(s.release.notes.take(800), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { scope.launch { SelfUpdater.download(ctx, s.release) } }, shape = CircleShape, enabled = s.release.apkUrl != null) { Text(stringResource(R.string.download)) }
                    TextButton(onClick = { app.data.settings.skippedUpdate.value = s.release.tag; SelfUpdater.reset() }) { Text(stringResource(R.string.skip)) }
                }
            }
            is SelfUpdater.State.Downloading -> LinearWavyProgressIndicator(progress = { s.fraction }, modifier = Modifier.fillMaxWidth())
            is SelfUpdater.State.ReadyToInstall -> Button(onClick = { SelfUpdater.install(ctx, s.file) }, shape = CircleShape) { Text(stringResource(R.string.install)) }
            is SelfUpdater.State.Failed -> Text(
                when (s.reason) { "not_public" -> stringResource(R.string.update_not_public); "rate_limited" -> stringResource(R.string.update_rate_limited); else -> s.reason },
                color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall,
            )
            SelfUpdater.State.Idle -> {}
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = { scope.launch { SelfUpdater.check(ctx) } }, shape = CircleShape, enabled = st != SelfUpdater.State.Checking) { Text(stringResource(R.string.check_now)) }
            TextButton(onClick = { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(SelfUpdater.RELEASES_PAGE)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }) { Text(stringResource(R.string.open_releases)) }
        }
    }
}

// ---- About -----------------------------------------------------------------------------------------------------

@Composable
private fun AboutPage() {
    val ui = LocalUi.current
    val ctx = LocalContext.current
    val c = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.extraLarge).background(Brush.linearGradient(listOf(c.primary, c.tertiary))).padding(24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(64.dp).clip(CircleShape).background(c.onPrimary.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ms_ac_unit), null, tint = c.onPrimary, modifier = Modifier.size(38.dp))
            }
            Spacer(Modifier.width(16.dp))
            Column {
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall, color = c.onPrimary)
                Text("${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", style = MaterialTheme.typography.bodyMedium, color = c.onPrimary.copy(alpha = 0.85f))
                Text(stringResource(R.string.about_tagline), style = MaterialTheme.typography.bodySmall, color = c.onPrimary.copy(alpha = 0.85f))
            }
        }
    }
    SectionCard(null) {
        ClickRow(stringResource(R.string.source_code), "github.com/Miladx79/FrostPro", R.drawable.ms_code) {
            runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/Miladx79/FrostPro")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
        ClickRow(stringResource(R.string.show_onboarding), null, R.drawable.ms_waving_hand) { ui.push(Route.Onboarding) }
        ClickRow(stringResource(R.string.diagnostics), stringResource(R.string.diagnostics_sub), R.drawable.ms_bug_report) { ui.push(Route.Diagnostics) }
        ClickRow(stringResource(R.string.licenses), stringResource(R.string.licenses_sub), R.drawable.ms_gavel) { ui.push(Route.Licenses) }
    }
    Text(stringResource(R.string.copyright), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, modifier = Modifier.fillMaxWidth().padding(8.dp),
        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
}

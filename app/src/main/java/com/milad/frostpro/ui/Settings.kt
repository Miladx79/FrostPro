package com.milad.frostpro.ui

import android.content.Intent
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.milad.frostpro.BuildConfig
import com.milad.frostpro.R
import com.milad.frostpro.core.AppIcons
import com.milad.frostpro.core.Automation
import com.milad.frostpro.core.LogExport
import com.milad.frostpro.core.Updater
import com.milad.frostpro.data.FrostSettings
import com.milad.frostpro.ui.theme.Accent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Settings tab: one root page and three sub-pages. */
@Composable
fun SettingsTab(state: AppState) {
    val page = state.settingsPage
    if (page != SettingsPage.ROOT) BackHandler { state.settingsPage = SettingsPage.ROOT }
    when (page) {
        SettingsPage.ROOT -> SettingsRoot(state.app.data.settings, open = { state.settingsPage = it }, onSetup = { state.onboarding = true },
            onAutoChanged = { Automation.sync(state.app) }, onListChanged = { state.refreshRunning() })
        SettingsPage.APPEARANCE -> AppearancePage(state.app.data.settings) { state.settingsPage = SettingsPage.ROOT }
        SettingsPage.NEVER_CLOSE -> NeverClosePage(state, null) { state.settingsPage = SettingsPage.ROOT }
        SettingsPage.ABOUT -> AboutPage { state.settingsPage = SettingsPage.ROOT }
    }
}

@Composable
fun SettingsRoot(s: FrostSettings, open: (SettingsPage) -> Unit, onSetup: () -> Unit, onAutoChanged: () -> Unit, onListChanged: () -> Unit) {
    val never by s.exceptions.flow.collectAsStateWithLifecycle()
    val system by s.stopSystemApps.flow.collectAsStateWithLifecycle()
    val vpn by s.keepVpn.flow.collectAsStateWithLifecycle()
    val auto by s.autoOnScreenOff.flow.collectAsStateWithLifecycle()
    val cacheSystem by s.cacheIncludeSystem.flow.collectAsStateWithLifecycle()
    val cacheAutoUntick by s.cacheAutoUntick.flow.collectAsStateWithLifecycle()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = ListBottomPadding) {
        item { PageTitle(stringResource(R.string.tab_settings)) }
        item {
            SectionLabel(stringResource(R.string.set_group_appearance))
            Group { Row1(stringResource(R.string.set_appearance), stringResource(R.string.set_appearance_sum), R.drawable.ms_palette, onClick = { open(SettingsPage.APPEARANCE) }) { Chevron() } }
        }
        item {
            SectionLabel(stringResource(R.string.set_group_stopping))
            Group {
                Row1(stringResource(R.string.set_never_close), stringResource(R.string.set_never_close_sum, AppLocale.num(never.size)), R.drawable.ms_shield,
                    onClick = { open(SettingsPage.NEVER_CLOSE) }) { Chevron() }
                SwitchRow(stringResource(R.string.set_system_apps), stringResource(R.string.set_system_apps_sum), system, R.drawable.ms_android) {
                    s.stopSystemApps.value = it; onListChanged()
                }
                SwitchRow(stringResource(R.string.set_keep_vpn), stringResource(R.string.set_keep_vpn_sum), vpn, R.drawable.ms_vpn_lock) {
                    s.keepVpn.value = it; onListChanged()
                }
                SwitchRow(stringResource(R.string.set_auto), stringResource(R.string.set_auto_sum), auto, R.drawable.ms_lock_clock) {
                    s.autoOnScreenOff.value = it; onAutoChanged()
                }
            }
        }
        item {
            SectionLabel(stringResource(R.string.set_group_cache))
            Group {
                SwitchRow(stringResource(R.string.set_cache_system), stringResource(R.string.set_cache_system_sum), cacheSystem, R.drawable.ms_cleaning_services) {
                    s.cacheIncludeSystem.value = it
                }
                SwitchRow(stringResource(R.string.set_cache_auto_untick), stringResource(R.string.set_cache_auto_untick_sum), cacheAutoUntick, R.drawable.ms_task_alt) {
                    s.cacheAutoUntick.value = it
                }
            }
        }
        item {
            SectionLabel(stringResource(R.string.set_group_about))
            Group {
                Row1(stringResource(R.string.set_setup), stringResource(R.string.set_setup_sum), R.drawable.ms_verified_user, onClick = onSetup) { Chevron() }
                Row1(stringResource(R.string.set_about), stringResource(R.string.set_about_sum, BuildConfig.VERSION_NAME), R.drawable.ms_info,
                    onClick = { open(SettingsPage.ABOUT) }) { Chevron() }
            }
        }
    }
}

@Composable
private fun Chevron() = Ico(R.drawable.ms_chevron_right, Modifier, size = 20.dp)

/** Sub-page header: back arrow + title. */
@Composable
fun SubHeader(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = Space.xs, end = Space.l, top = Space.s, bottom = Space.xs), verticalAlignment = Alignment.CenterVertically) {
        val back = stringResource(R.string.back)
        IconButton(onClick = onBack, modifier = Modifier.semantics { contentDescription = back }) {
            Ico(R.drawable.ms_arrow_back, Modifier, tint = MaterialTheme.colorScheme.onSurface)
        }
        Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppearancePage(s: FrostSettings, onBack: () -> Unit) {
    val mode by s.themeMode.flow.collectAsStateWithLifecycle()
    val accent by s.themeId.flow.collectAsStateWithLifecycle()
    val dynamic by s.dynamicColor.flow.collectAsStateWithLifecycle()
    var lang by remember { mutableStateOf(currentLanguage()) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = ListBottomPadding) {
        item { SubHeader(stringResource(R.string.set_appearance), onBack) }
        item {
            SectionLabel(stringResource(R.string.app_theme))
            val opts = listOf("system" to R.string.theme_system, "light" to R.string.theme_light, "dark" to R.string.theme_dark)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = Space.l)) {
                opts.forEachIndexed { i, (k, label) ->
                    SegmentedButton(selected = mode == k, onClick = { s.themeMode.value = k }, shape = SegmentedButtonDefaults.itemShape(i, opts.size)) {
                        Text(stringResource(label), maxLines = 1)
                    }
                }
            }
        }
        item {
            SectionLabel(stringResource(R.string.app_language))
            val opts = listOf("" to R.string.lang_system, "fa" to R.string.lang_fa, "en" to R.string.lang_en)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = Space.l)) {
                opts.forEachIndexed { i, (k, label) ->
                    SegmentedButton(selected = lang == k, onClick = {
                        lang = k
                        AppCompatDelegate.setApplicationLocales(if (k.isEmpty()) LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(k))
                    }, shape = SegmentedButtonDefaults.itemShape(i, opts.size)) { Text(stringResource(label), maxLines = 1) }
                }
            }
        }
        item {
            SectionLabel(stringResource(R.string.app_color))
            Row(Modifier.fillMaxWidth().padding(horizontal = Space.l), horizontalArrangement = Arrangement.SpaceEvenly) {
                Accent.entries.forEach { a ->
                    val selected = !dynamic && accent == a.id
                    Swatch(Color(a.seed), selected, stringResource(accentName(a))) { s.themeId.value = a.id; s.dynamicColor.value = false }
                }
            }
            if (Build.VERSION.SDK_INT >= 31) {
                Spacer(Modifier.height(Space.m))
                Group { SwitchRow(stringResource(R.string.app_dynamic), stringResource(R.string.app_dynamic_sum), dynamic, R.drawable.ms_auto_awesome) { s.dynamicColor.value = it } }
            }
        }
    }
}

private fun accentName(a: Accent) = when (a) {
    Accent.ICE -> R.string.accent_ice; Accent.TEAL -> R.string.accent_teal; Accent.VIOLET -> R.string.accent_violet
    Accent.ROSE -> R.string.accent_rose; Accent.AMBER -> R.string.accent_amber; Accent.GRAPHITE -> R.string.accent_graphite
}

@Composable
private fun Swatch(color: Color, selected: Boolean, name: String, onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(CircleShape)
            .border(if (selected) 3.dp else 0.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
            .padding(if (selected) 5.dp else 0.dp).clip(CircleShape).background(color)
            .clickable(role = Role.RadioButton, onClickLabel = name, onClick = onClick)
            .semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) { if (selected) Ico(R.drawable.ms_check, tint = Color.White, size = 20.dp) }
}

fun currentLanguage(): String = AppCompatDelegate.getApplicationLocales().takeIf { !it.isEmpty }?.get(0)?.language.orEmpty()

/** The "Never close" list: apps «بستن همه» always leaves alone. */
@Composable
fun NeverClosePage(state: AppState, preset: List<Pair<String, String>>? = null, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val s = state.app.data.settings
    val never by s.exceptions.flow.collectAsStateWithLifecycle()
    val showSystem by s.stopSystemApps.flow.collectAsStateWithLifecycle()
    var apps by remember { mutableStateOf(preset) }
    var query by remember { mutableStateOf("") }
    if (preset == null) LaunchedEffect(showSystem) {
        apps = withContext(Dispatchers.IO) { launchableApps(ctx, includeSystem = true).map { it to AppIcons.label(ctx, it) } }
    }
    val q = query.trim().lowercase()
    val list = apps.orEmpty().filter { q.isEmpty() || it.second.lowercase().contains(q) || it.first.contains(q) }
        .sortedWith(compareByDescending<Pair<String, String>> { it.first in never }.thenBy { it.second.lowercase() })
    LazyColumn(Modifier.fillMaxSize(), contentPadding = ListBottomPadding) {
        item { SubHeader(stringResource(R.string.set_never_close), onBack) }
        item {
            Text(stringResource(R.string.never_close_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = Space.page, vertical = Space.s))
        }
        item {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = Space.s),
                placeholder = { Text(stringResource(R.string.search_apps)) }, singleLine = true, shape = RoundedCornerShape(28.dp),
                leadingIcon = { Ico(R.drawable.ms_search) })
        }
        if (apps == null) item { Box(Modifier.fillMaxWidth().padding(Space.xxl), contentAlignment = Alignment.Center) { androidx.compose.material3.CircularProgressIndicator() } }
        items(list, key = { it.first }) { (pkg, label) ->
            val on = pkg in never
            AppRow(pkg, label, onClick = { state.neverClose(pkg, !on) },
                trailing = { Checkbox(checked = on, onCheckedChange = null) })
        }
    }
}

/** Installed apps with a launcher icon (FrostPro itself excluded). */
fun launchableApps(ctx: android.content.Context, includeSystem: Boolean): List<String> = runCatching {
    val pm = ctx.packageManager
    pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        .map { it.activityInfo.applicationInfo }
        .filter { it.packageName != ctx.packageName && (includeSystem || it.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM == 0) }
        .map { it.packageName }.distinct()
}.getOrDefault(emptyList())

@Composable
fun AboutPage(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var update by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = ListBottomPadding) {
        item { SubHeader(stringResource(R.string.set_about), onBack) }
        item {
            Column(Modifier.fillMaxWidth().padding(vertical = Space.xl), horizontalAlignment = Alignment.CenterHorizontally) {
                AppIcon(ctx.packageName, 72.dp)
                Spacer(Modifier.height(Space.m))
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.about_version, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            Group {
                Row1(stringResource(R.string.about_update), update ?: stringResource(if (checking) R.string.about_checking else R.string.about_update_sum),
                    R.drawable.ms_system_update, onClick = {
                        if (checking) return@Row1
                        checking = true
                        scope.launch {
                            val r = Updater.check()
                            checking = false
                            update = when (r) {
                                is Updater.Result.UpToDate -> ctx.getString(R.string.about_up_to_date)
                                is Updater.Result.Available -> { Updater.open(ctx, r.page); ctx.getString(R.string.about_available, r.tag) }
                                is Updater.Result.Failed -> ctx.getString(R.string.about_check_failed)
                            }
                        }
                    })
                HorizontalDivider(Modifier.padding(horizontal = Space.l), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Row1(stringResource(R.string.about_send_log), stringResource(if (sharing) R.string.preparing else R.string.about_send_log_sum),
                    R.drawable.ms_bug_report, onClick = {
                        if (sharing) return@Row1
                        sharing = true
                        scope.launch { runCatching { LogExport.share(ctx) }; sharing = false }
                    })
                HorizontalDivider(Modifier.padding(horizontal = Space.l), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Row1(stringResource(R.string.about_source), "github.com/${Updater.REPO}", R.drawable.ms_code, onClick = { Updater.open(ctx, Updater.SOURCE_PAGE) })
            }
        }
        item {
            Text(stringResource(R.string.about_license), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = Space.page + Space.xs, vertical = Space.l))
        }
    }
}

package com.milad.frostpro.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.milad.frostpro.R
import com.milad.frostpro.core.CacheTexts
import com.milad.frostpro.core.Perms
import com.milad.frostpro.core.Summaries
import com.milad.frostpro.core.WorkService
import com.milad.frostpro.engine.Source
import com.milad.frostpro.engine.cache.CacheSelection
import kotlinx.coroutines.launch

@Composable
fun FrostRoot(state: AppState) {
    if (state.onboarding) { OnboardingFlow(onFinish = { state.finishOnboarding() }); return }
    val ctx = LocalContext.current
    val engine = state.app.engine
    val progress by engine.progress.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        WorkService.finished.collect { f ->
            state.onFinished(f)
            val text = f.report?.let { Summaries.stop(ctx, it) } ?: f.cache?.let { CacheTexts.summary(ctx, it) }
            if (text != null) launch { snackbar.showSnackbar(text) }
        }
    }
    // Back from Cache / Settings goes to Home first (Settings sub-pages handle their own Back).
    androidx.activity.compose.BackHandler(enabled = state.tab != Tab.HOME && state.settingsPage == SettingsPage.ROOT) { state.selectTab(Tab.HOME) }
    MainScaffold(state.tab, { state.selectTab(it) }, snackbar) {
        when (state.tab) {
            Tab.HOME -> {
                val never by state.app.data.settings.exceptions.flow.collectAsStateWithLifecycle()
                HomeScreen(
                    HomeUi(state.running, state.perms, state.ramAvail, state.ramTotal, state.lastStop?.let { Summaries.stop(ctx, it) },
                        progress?.takeIf { it.verb == com.milad.frostpro.engine.Progress.Verb.STOP }, progress?.verb == com.milad.frostpro.engine.Progress.Verb.STOP && engine.busy, never.size),
                    onStop = { state.stopAll() },
                    onKeep = { state.neverClose(it, true) },
                    onFix = { fixFirst(state) },
                    onOpenNeverClose = { state.selectTab(Tab.SETTINGS); state.settingsPage = SettingsPage.NEVER_CLOSE },
                )
            }
            Tab.CACHE -> CacheTabHost(state, progress)
            Tab.SETTINGS -> SettingsTab(state)
        }
    }
}

/** The frame of every main screen: content above the three-tab bottom bar. */
@Composable
fun MainScaffold(tab: Tab, onSelect: (Tab) -> Unit, snackbar: SnackbarHostState = remember { SnackbarHostState() }, content: @Composable () -> Unit) {
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = { BottomBar(tab, onSelect) },
        contentWindowInsets = WindowInsets(0),
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad).statusBarsPadding()) { content() }
    }
}

private fun fixFirst(state: AppState) {
    val c = state.app
    when {
        !state.perms.a11y || state.perms.a11yStuck -> Perms.openAccessibility(c)
        state.perms.xiaomiDenied -> Perms.openXiaomi(c)
        else -> Perms.openAccessibility(c)
    }
}

@Composable
private fun BottomBar(tab: Tab, onSelect: (Tab) -> Unit) {
    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        listOf(
            Triple(Tab.HOME, R.drawable.ms_power_settings_new, R.string.tab_home),
            Triple(Tab.CACHE, R.drawable.ms_cleaning_services, R.string.tab_cache),
            Triple(Tab.SETTINGS, R.drawable.ms_settings, R.string.tab_settings),
        ).forEach { (t, icon, label) ->
            NavigationBarItem(
                selected = tab == t, onClick = { onSelect(t) },
                icon = { Ico(icon, tint = if (tab == t) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant) },
                label = { Text(stringResource(label), style = MaterialTheme.typography.labelMedium) },
                colors = NavigationBarItemDefaults.colors(),
            )
        }
    }
}

@Composable
private fun CacheTabHost(state: AppState, progress: com.milad.frostpro.engine.Progress?) {
    val ctx = LocalContext.current
    val app = state.app
    val cleaner = app.engine.cache
    val scan by cleaner.scan.collectAsStateWithLifecycle()
    val scanning by cleaner.scanning.collectAsStateWithLifecycle()
    val scanProgress by cleaner.scanProgress.collectAsStateWithLifecycle()
    val report by cleaner.lastReport.collectAsStateWithLifecycle()
    val excluded by app.data.settings.cacheExclusions.flow.collectAsStateWithLifecycle()
    val includeSystem by app.data.settings.cacheIncludeSystem.flow.collectAsStateWithLifecycle()
    LaunchedEffect(state.perms.usage) { if (cleaner.scan.value == null || !cleaner.scan.value!!.sizesKnown) runCatching { cleaner.rescan() } }
    val items = scan?.items?.filter { it.cacheBytes > com.milad.frostpro.engine.cache.CacheVerify.EMPTY_BYTES && (includeSystem || !it.system) }
        ?.sortedByDescending { it.cacheBytes }
    val ticked = items?.map { it.pkg }?.filter { it !in excluded }?.toSet().orEmpty()
    val busy = app.engine.busy && progress?.verb == com.milad.frostpro.engine.Progress.Verb.CLEAN_CACHE
    val rowResults = remember(report) { report?.let { CacheTexts.perApp(ctx, it) }.orEmpty() }
    val unfreed = report?.failed?.filter { it.error == com.milad.frostpro.engine.cache.CacheText.NOT_FREED && it.pkg in ticked }?.map { it.pkg }.orEmpty()
    CacheScreen(
        CacheUi(items, scan?.sizesKnown ?: true, ticked, scanning, scanProgress, busy, progress, report?.let { CacheTexts.summary(ctx, it) }, state.perms,
            rowResults, unfreed),
        onToggle = { pkg, on -> app.data.settings.toggleIn(app.data.settings.cacheExclusions, pkg, !on) },
        onAll = { on ->
            val all = items.orEmpty().map { it.pkg }
            app.data.settings.cacheExclusions.value = if (on) excluded - all.toSet() else excluded + all
        },
        onClean = {
            if (!state.perms.a11y) { Perms.openAccessibility(ctx); return@CacheScreen }
            WorkService.confirmedCache = items.orEmpty().filter { it.pkg in ticked }.map { it.pkg }
            WorkService.start(ctx, WorkService.CLEAN_CACHE, Source.USER)
        },
        onFixUsage = { Perms.openUsage(ctx) },
        onFixA11y = { Perms.openAccessibility(ctx) },
        onUntick = { cleaner.untick(it) },
    )
    val r = report
    var dismissed by remember(r) { mutableStateOf(false) }
    if (r != null && r.trial && r.trialRemaining.isNotEmpty() && !dismissed) {
        val tested = r.cleaned.firstOrNull()?.pkg ?: r.results.firstOrNull { it.pkg !in r.trialRemaining }?.pkg
        CacheTrialDialog(tested?.let { com.milad.frostpro.core.AppIcons.label(ctx, it) } ?: "", r.trialRemaining.size,
            onContinue = {
                dismissed = true
                val rest = r.trialRemaining
                cleaner.approveTrial()
                WorkService.confirmedCache = rest
                WorkService.start(ctx, WorkService.CLEAN_CACHE, Source.USER)
            },
            onStop = { dismissed = true; cleaner.dismissTrial() })
    }
    @Suppress("UNUSED_VARIABLE") val unused = CacheSelection
}

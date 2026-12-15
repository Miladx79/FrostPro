package com.milad.frostpro.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.milad.frostpro.R
import com.milad.frostpro.engine.Progress
import com.milad.frostpro.ui.apps.AppDetailSheet
import com.milad.frostpro.ui.apps.AppsScreen
import com.milad.frostpro.ui.common.LocalApp
import com.milad.frostpro.ui.common.backendTitle
import com.milad.frostpro.ui.common.ember
import com.milad.frostpro.ui.components.FrostBackdrop
import com.milad.frostpro.ui.frozen.FrozenScreen
import com.milad.frostpro.ui.groups.GroupEditScreen
import com.milad.frostpro.ui.groups.GroupsScreen
import com.milad.frostpro.ui.history.HistoryScreen
import com.milad.frostpro.ui.history.StatsScreen
import com.milad.frostpro.ui.home.HomeScreen
import com.milad.frostpro.ui.lists.ListsScreen
import com.milad.frostpro.ui.onboarding.OnboardingScreen
import com.milad.frostpro.ui.schedules.ScheduleEditScreen
import com.milad.frostpro.ui.schedules.SchedulesScreen
import com.milad.frostpro.ui.settings.DiagnosticsScreen
import com.milad.frostpro.ui.settings.LicensesScreen
import com.milad.frostpro.ui.settings.SettingsScreen
import com.milad.frostpro.ui.setup.BackendsScreen
import com.milad.frostpro.ui.setup.SetupScreen
import com.milad.frostpro.ui.theme.Brand
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

@Composable
fun FrostRoot(ui: FrostUi, openRequest: String?, onOpenConsumed: () -> Unit) {
    val app = LocalApp.current
    val onboarded by app.data.settings.onboardingDone.flow.collectAsState()
    val hazeState = rememberHazeState()
    val tabHolder = rememberSaveableStateHolder()
    val records by app.data.frozen.records.collectAsState()
    val frozenCount = remember(records) { records.values.count { com.milad.frostpro.engine.Method.of(it.method)?.persistent == true } }

    LaunchedEffect(openRequest) {
        val req = openRequest ?: return@LaunchedEffect
        when {
            req == "frozen" -> ui.tab = MainTab.FROZEN
            req == "history" -> ui.push(Route.History)
            req == "cache" -> ui.push(Route.Cache)
            req == "fix_background" -> ui.push(Route.FixBackground)
            req == "updates" -> { ui.tab = MainTab.SETTINGS; com.milad.frostpro.ui.settings.SettingsNav.request.value = "updates" }
            req.startsWith("app:") -> { ui.tab = MainTab.APPS; ui.detail = req.removePrefix("app:") }
        }
        onOpenConsumed()
    }

    BackHandler(enabled = ui.stack.isNotEmpty() || ui.tab != MainTab.HOME) {
        if (ui.stack.isNotEmpty()) ui.pop() else ui.tab = MainTab.HOME
    }

    CompositionLocalProvider(LocalUi provides ui) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            if (!onboarded && ui.stack.isEmpty()) {
                OnboardingScreen(onDone = { app.data.settings.onboardingDone.value = true })
                BannerHost(Modifier.align(Alignment.TopCenter))
                return@Box
            }
            val top = ui.stack.lastOrNull()
            AnimatedContent(
                targetState = top,
                transitionSpec = {
                    val forward = targetState != null && (initialState == null || ui.stack.contains(initialState))
                    if (forward) {
                        (fadeIn(spring(stiffness = 380f)) + slideInVertically(spring(dampingRatio = 0.85f, stiffness = 380f)) { it / 8 })
                            .togetherWith(fadeOut(spring(stiffness = 1600f)))
                    } else {
                        fadeIn(spring(stiffness = 800f)).togetherWith(fadeOut(spring(stiffness = 800f)) + slideOutVertically(spring(stiffness = 600f)) { it / 10 })
                    }
                },
                label = "routes",
            ) { route ->
                when (route) {
                    null -> Box(Modifier.fillMaxSize()) {
                        Box(Modifier.fillMaxSize().hazeSource(hazeState)) {
                            FrostBackdrop()
                            AnimatedContent(
                                targetState = ui.tab,
                                transitionSpec = { fadeIn(spring(stiffness = 800f)).togetherWith(fadeOut(spring(stiffness = 1600f))) },
                                modifier = Modifier.fillMaxSize(),
                                label = "tabs",
                            ) { t ->
                                tabHolder.SaveableStateProvider(t.name) {
                                    when (t) {
                                        MainTab.HOME -> HomeScreen()
                                        MainTab.APPS -> AppsScreen()
                                        MainTab.FROZEN -> FrozenScreen()
                                        MainTab.SETTINGS -> SettingsScreen()
                                    }
                                }
                            }
                        }
                        AnimatedVisibility(
                            visible = !(ui.selecting && ui.tab == MainTab.APPS),
                            modifier = Modifier.align(Alignment.BottomCenter),
                            enter = slideInVertically(spring(dampingRatio = 0.75f, stiffness = 500f)) { it } + fadeIn(),
                            exit = slideOutVertically(spring(stiffness = 700f)) { it } + fadeOut(),
                        ) {
                            FloatingNav(
                                selected = ui.tab,
                                onSelect = { ui.tab = it },
                                badges = mapOf(MainTab.FROZEN to frozenCount),
                                modifier = Modifier.navigationBarsPadding().padding(bottom = 14.dp),
                                blur = Modifier.hazeBlur(HazeInput.Sources(hazeState), style = rememberToolbarStyle()),
                            )
                        }
                    }
                    Route.Groups -> GroupsScreen()
                    is Route.GroupEdit -> GroupEditScreen(route.id)
                    Route.Schedules -> SchedulesScreen()
                    is Route.ScheduleEdit -> ScheduleEditScreen(route.id)
                    Route.History -> HistoryScreen()
                    Route.Stats -> StatsScreen()
                    is Route.Setup -> SetupScreen(route.backend)
                    Route.Backends -> BackendsScreen()
                    is Route.Lists -> ListsScreen(route.kind)
                    Route.Diagnostics -> DiagnosticsScreen()
                    Route.Onboarding -> OnboardingScreen(onDone = { ui.pop() })
                    Route.Licenses -> LicensesScreen()
                    Route.FixBackground -> com.milad.frostpro.ui.setup.FixBackgroundScreen()
                    Route.Cache -> com.milad.frostpro.ui.cache.CacheScreen()
                }
            }
            ProgressCard(Modifier.align(Alignment.BottomCenter))
            BannerHost(Modifier.align(Alignment.TopCenter))
            ui.boostConfirm?.let { plan -> BoostConfirmDialog(plan, onStart = { ui.startBoost(plan) }, onDismiss = { ui.boostConfirm = null }) }
            ui.cacheTrial?.let { r -> com.milad.frostpro.ui.cache.CacheTrialDialog(r, onContinue = { ui.continueCacheTrial(r) }, onStop = { ui.stopCacheTrial() }) }
            ui.cacheConfirm?.let { pkgs -> com.milad.frostpro.ui.cache.CacheConfirmDialog(pkgs, onStart = { ui.startCleanCache(pkgs) }, onDismiss = { ui.cacheConfirm = null }) }
            LaunchedEffect(Unit) { ui.listenForResults() }
            ui.detail?.let { pkg -> AppDetailSheet(pkg, onDismiss = { ui.detail = null }) }
        }
    }
}

@Composable
private fun rememberToolbarStyle(): HazeBlurStyle {
    val c = MaterialTheme.colorScheme
    return remember(c.surfaceContainer) {
        HazeBlurStyle {
            blurRadius(22.dp)
            noiseFactor(0.06f)
            backgroundColor(c.surface)
            colorEffects(listOf(HazeColorEffect.tint(c.surfaceContainer.copy(alpha = 0.72f))))
            fallbackColorEffect(HazeColorEffect.tint(c.surfaceContainer.copy(alpha = 0.96f)))
        }
    }
}

/** Pill navigation floating over the content; the selected item grows to show its label (from the Mi Cloner design). */
@Composable
private fun FloatingNav(
    selected: MainTab,
    onSelect: (MainTab) -> Unit,
    badges: Map<MainTab, Int>,
    modifier: Modifier = Modifier,
    blur: Modifier = Modifier,
) {
    val c = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    Row(
        modifier
            .shadow(12.dp, CircleShape, ambientColor = Color.Black.copy(alpha = 0.18f), spotColor = Color.Black.copy(alpha = 0.22f))
            .clip(CircleShape)
            .then(blur)
            // Translucent fallback so the pill stays legible where blur is unavailable (API < 31, Robolectric, battery saver).
            .background(c.surfaceContainer.copy(alpha = 0.82f))
            .border(1.dp, c.outlineVariant.copy(alpha = 0.55f), CircleShape)
            .padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MainTab.entries.forEach { t ->
            val sel = t == selected
            val bg by animateColorAsState(if (sel) c.primary else Color.Transparent, spring(stiffness = 1600f), label = "bg")
            val fg by animateColorAsState(if (sel) c.onPrimary else c.onSurfaceVariant, spring(stiffness = 1600f), label = "fg")
            Row(
                Modifier.clip(CircleShape).background(bg)
                    .clickable(remember { MutableInteractionSource() }, indication = ripple()) {
                        if (!sel) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        onSelect(t)
                    }
                    .animateContentSize(spring(dampingRatio = 0.6f, stiffness = 800f))
                    .padding(horizontal = if (sel) 18.dp else 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box {
                    Icon(painterResource(t.icon), contentDescription = stringResource(t.label), tint = fg, modifier = Modifier.size(22.dp))
                    val badge = badges[t] ?: 0
                    val badgeScale by animateFloatAsState(if (badge > 0) 1f else 0f, spring(dampingRatio = 0.45f, stiffness = 700f), label = "b")
                    if (badgeScale > 0.01f) {
                        Box(
                            Modifier.align(Alignment.TopEnd).offset(x = 7.dp, y = (-5).dp)
                                .graphicsLayer { scaleX = badgeScale; scaleY = badgeScale }
                                .clip(CircleShape).background(ember())
                                .padding(horizontal = 4.dp).height(15.dp).widthIn(min = 15.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(com.milad.frostpro.ui.common.num(badge.coerceAtMost(99)), style = MaterialTheme.typography.labelSmall, color = Brand.PolarNight)
                        }
                    }
                }
                AnimatedVisibility(sel, enter = fadeIn() + scaleIn(initialScale = 0.6f), exit = fadeOut() + scaleOut(targetScale = 0.6f)) {
                    Row {
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(t.label), color = fg, style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

/** Floating card while a batch runs (engine progress). */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ProgressCard(modifier: Modifier) {
    val app = LocalApp.current
    val p by app.engine.progress.collectAsState()
    val ui = LocalUi.current
    AnimatedVisibility(
        visible = p != null,
        modifier = modifier.navigationBarsPadding().padding(bottom = if (ui.stack.isEmpty()) 96.dp else 24.dp, start = 16.dp, end = 16.dp),
        enter = slideInVertically(spring(dampingRatio = 0.8f, stiffness = 500f)) { it } + fadeIn(),
        exit = slideOutVertically(spring(stiffness = 700f)) { it } + fadeOut(),
    ) {
        val last = remember { arrayOfNulls<Progress>(1) }
        val cur = p ?: last[0] ?: return@AnimatedVisibility
        last[0] = cur
        Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.inverseSurface, shadowElevation = 8.dp) {
            Row(Modifier.padding(horizontal = 18.dp, vertical = 14.dp).widthIn(max = 480.dp), verticalAlignment = Alignment.CenterVertically) {
                val frac by animateFloatAsState(if (cur.total > 0) (cur.index.toFloat() / cur.total).coerceIn(0f, 1f) else 0f, label = "pf")
                CircularWavyProgressIndicator(progress = { frac.coerceAtLeast(0.04f) }, modifier = Modifier.size(40.dp),
                    color = MaterialTheme.colorScheme.inversePrimary, trackColor = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.2f))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    val verb = when (cur.verb) {
                        Progress.Verb.FREEZE -> R.string.progress_freezing
                        Progress.Verb.UNFREEZE -> R.string.progress_unfreezing
                        Progress.Verb.BOOST -> R.string.progress_boosting
                        Progress.Verb.CLEAN_CACHE -> R.string.progress_cleaning
                    }
                    Text(stringResource(verb), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.inverseOnSurface)
                    Text(
                        com.milad.frostpro.ui.kit.TextBidi.join(listOfNotNull(cur.label, cur.backend?.let { stringResource(backendTitle(it)) }), com.milad.frostpro.ui.common.AppLocale.isRtl()),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.75f),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    stringResource(R.string.progress_of, com.milad.frostpro.ui.common.num((cur.index + 1).coerceAtMost(cur.total)), com.milad.frostpro.ui.common.num(cur.total)),
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.inverseOnSurface,
                )
                Spacer(Modifier.width(6.dp))
                androidx.compose.material3.IconButton(onClick = { app.engine.cancel() }) {
                    Icon(painterResource(R.drawable.ms_close), stringResource(R.string.cancel), tint = MaterialTheme.colorScheme.inverseOnSurface)
                }
            }
        }
    }
}

@Composable
private fun BannerHost(modifier: Modifier) {
    val ui = LocalUi.current
    val b = ui.banner
    AnimatedContent(
        targetState = b,
        modifier = modifier.windowInsetsPadding(WindowInsets.statusBars).padding(top = 8.dp, start = 12.dp, end = 12.dp),
        transitionSpec = {
            (slideInVertically(spring(dampingRatio = 0.7f, stiffness = 500f)) { -it } + fadeIn())
                .togetherWith(slideOutVertically(spring(stiffness = 800f)) { -it } + fadeOut())
        },
        label = "banner",
    ) { cur ->
        if (cur == null) { Spacer(Modifier.height(0.dp)); return@AnimatedContent }
        val c = MaterialTheme.colorScheme
        Surface(
            shape = MaterialTheme.shapes.large,
            color = if (cur.error) c.errorContainer else c.primaryContainer,
            shadowElevation = 6.dp,
            modifier = Modifier.fillMaxWidth().widthIn(max = 560.dp).clickable { ui.dismissBanner() },
        ) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(cur.icon), null, tint = if (cur.error) c.onErrorContainer else c.onPrimaryContainer, modifier = Modifier.size(26.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(cur.title, style = MaterialTheme.typography.titleSmall, color = if (cur.error) c.onErrorContainer else c.onPrimaryContainer)
                    Text(cur.message, style = MaterialTheme.typography.bodySmall, color = (if (cur.error) c.onErrorContainer else c.onPrimaryContainer).copy(alpha = 0.85f), maxLines = 3)
                }
                if (cur.actionLabel != null && cur.action != null) {
                    TextButton(onClick = { ui.dismissBanner(); cur.action.invoke() }) { Text(cur.actionLabel) }
                }
            }
        }
    }
}


/** Boost shows how many apps it will stop before it starts. */
@Composable
private fun BoostConfirmDialog(plan: com.milad.frostpro.engine.BoostTargets.Selection, onStart: () -> Unit, onDismiss: () -> Unit) {
    val app = LocalApp.current
    val targets = plan.targets
    val labels = remember(targets) { targets.take(6).map { app.engine.inspector.label(it) } }
    val busy = remember(plan.skippedBusy) { plan.skippedBusy.take(5).map { app.engine.inspector.label(it) } }
    val sep = "، ".takeIf { com.milad.frostpro.ui.common.AppLocale.isPersian() } ?: ", "
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(painterResource(R.drawable.ms_rocket_launch), null) },
        title = { Text(androidx.compose.ui.res.pluralStringResource(R.plurals.boost_confirm_title, targets.size, com.milad.frostpro.ui.common.num(targets.size))) },
        text = {
            Column {
                Text(stringResource(R.string.boost_confirm_text), style = MaterialTheme.typography.bodyMedium)
                if (labels.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        com.milad.frostpro.ui.kit.TextBidi.join(labels + if (targets.size > labels.size) listOf("…") else emptyList(), com.milad.frostpro.ui.common.AppLocale.isRtl(), "، ".takeIf { com.milad.frostpro.ui.common.AppLocale.isPersian() } ?: ", "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3,
                    )
                }
                if (busy.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    val names = com.milad.frostpro.ui.kit.TextBidi.join(busy + if (plan.skippedBusy.size > busy.size) listOf("…") else emptyList(), com.milad.frostpro.ui.common.AppLocale.isRtl(), sep)
                    Text(stringResource(R.string.boost_skipped_busy, names), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary, maxLines = 4)
                }
            }
        },
        confirmButton = { androidx.compose.material3.Button(onClick = onStart) { Text(stringResource(R.string.action_boost)) } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

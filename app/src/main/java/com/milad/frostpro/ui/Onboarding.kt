package com.milad.frostpro.ui

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.milad.frostpro.R
import com.milad.frostpro.core.Perms
import com.milad.frostpro.core.Perms.Step
import kotlinx.coroutines.delay

/** One wizard page: Welcome, one per permission, Done. */
sealed interface WizardPage {
    data object Welcome : WizardPage
    data class Perm(val step: Step) : WizardPage
    data object Done : WizardPage
}

fun wizardPages(): List<WizardPage> = listOf(WizardPage.Welcome) + Perms.steps().map { WizardPage.Perm(it) } + WizardPage.Done

/**
 * First-run setup, one permission per page (studied from KillApps, Greenify, SD Maid SE, Hail, App Manager, Brevent —
 * see research/redesign-2.0.md): big picture, one sentence why, one button that opens exactly the right system screen,
 * automatic detection with a check mark when the user comes back, progress dots, Skip only on optional pages.
 */
@Composable
fun OnboardingFlow(onFinish: () -> Unit) {
    val ctx = LocalContext.current
    val pages = remember { wizardPages() }
    var index by rememberSaveable { mutableIntStateOf(0) }
    var tick by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { tick++; onPauseOrDispose { } }
    val page = pages[index]
    val granted = remember(tick, index) { (page as? WizardPage.Perm)?.let { Perms.granted(ctx, it.step) } ?: false }
    // 2.0.1: Android 13+ "Allow restricted settings" (step 1 of the Accessibility page), re-read on every return
    val restricted = remember(tick, index) { if (page == WizardPage.Perm(Step.ACCESSIBILITY)) Perms.restricted(ctx) else Perms.Restricted.NOT_NEEDED }
    var justGranted by remember(index) { mutableStateOf(false) }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    fun next() { if (index < pages.lastIndex) index++ else onFinish() }
    // Came back from Settings with the permission on: show the check mark, then move on by itself.
    LaunchedEffect(granted, index) {
        if (granted && page is WizardPage.Perm) { justGranted = true; delay(750); next() }
    }
    if (index > 0) BackHandler { index-- }
    WizardScreen(
        page = page, index = index, total = pages.size, granted = granted || justGranted,
        onAction = {
            when (page) {
                WizardPage.Welcome -> next()
                WizardPage.Done -> onFinish()
                is WizardPage.Perm -> when (page.step) {
                    Step.ACCESSIBILITY -> if (restricted == Perms.Restricted.NEEDED) Perms.openAppInfo(ctx) else Perms.openAccessibility(ctx)
                    Step.USAGE -> Perms.openUsage(ctx)
                    Step.NOTIFICATIONS -> if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS) else next()
                    Step.XIAOMI -> Perms.openXiaomi(ctx)
                }
            }
        },
        onSkip = { next() },
        onAppInfo = { Perms.openAppInfo(ctx) },
        restricted = restricted,
        xiaomi = Perms.xiaomiNeeded(),
        onAccessibility = { Perms.openAccessibility(ctx) },
    )
}

@Composable
fun WizardScreen(
    page: WizardPage, index: Int, total: Int, granted: Boolean, onAction: () -> Unit, onSkip: () -> Unit, onAppInfo: () -> Unit,
    restricted: Perms.Restricted = if (Build.VERSION.SDK_INT >= 33) Perms.Restricted.UNKNOWN else Perms.Restricted.NOT_NEEDED,
    xiaomi: Boolean = false,
    onAccessibility: () -> Unit = onAction,
) {
    val cs = MaterialTheme.colorScheme
    // 2.0.1: on Android 13+ the Accessibility page is two explicit steps (allow restricted settings, then Accessibility)
    val steps = page == WizardPage.Perm(Step.ACCESSIBILITY) && restricted != Perms.Restricted.NOT_NEEDED
    Column(Modifier.fillMaxSize().background(cs.background).statusBarsPadding().navigationBarsPadding()) {
        Dots(index, total, Modifier.padding(top = Space.xl).align(Alignment.CenterHorizontally))
        AnimatedContent(page, transitionSpec = { fadeIn() togetherWith fadeOut() }, modifier = Modifier.weight(1f), label = "page") { p ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.xxl),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
            ) {
                val c = content(p)
                if (steps && p == page) {
                    A11ySteps(granted, restricted, xiaomi, onAppInfo, onAccessibility)
                } else {
                Spacer(Modifier.height(Space.xxl))
                Box(Modifier.size(128.dp).clip(CircleShape).background(if (granted) cs.primary else cs.primaryContainer), contentAlignment = Alignment.Center) {
                    Ico(if (granted) R.drawable.ms_check else c.icon, tint = if (granted) cs.onPrimary else cs.onPrimaryContainer, size = 60.dp)
                }
                Spacer(Modifier.height(Space.xxl))
                if (c.tag != null) {
                    Text(stringResource(c.tag), style = MaterialTheme.typography.labelLarge, color = cs.primary)
                    Spacer(Modifier.height(Space.s))
                }
                Text(stringResource(c.title), style = MaterialTheme.typography.headlineSmall, color = cs.onBackground, textAlign = TextAlign.Center)
                Spacer(Modifier.height(Space.m))
                Text(stringResource(c.text), style = MaterialTheme.typography.bodyLarge, color = cs.onSurfaceVariant, textAlign = TextAlign.Center)
                if (c.note != null) {
                    Spacer(Modifier.height(Space.l))
                    Surface(shape = RoundedCornerShape(16.dp), color = cs.surfaceContainerLow) {
                        Text(stringResource(c.note), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                            modifier = Modifier.padding(Space.l), textAlign = TextAlign.Start)
                    }
                }
                }
                Spacer(Modifier.height(Space.xl))
            }
        }
        val c = content(page)
        Column(Modifier.fillMaxWidth().padding(horizontal = Space.xl, vertical = Space.l), horizontalAlignment = Alignment.CenterHorizontally) {
            Button(onClick = onAction, enabled = !granted || page !is WizardPage.Perm, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                val label = when {
                    granted && page is WizardPage.Perm -> R.string.ob_granted
                    steps && restricted == Perms.Restricted.NEEDED -> R.string.ob_rs_main_action
                    steps && restricted == Perms.Restricted.ALLOWED -> R.string.ob_a11y_step2_action
                    else -> c.action
                }
                Text(stringResource(label), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            }
            Box(Modifier.height(48.dp), contentAlignment = Alignment.Center) {
                if (c.skippable && !granted) TextButton(onClick = onSkip) { Text(stringResource(c.skipText)) }
            }
        }
    }
}

@Composable
private fun Dots(index: Int, total: Int, modifier: Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(total) { i ->
            val w by animateDpAsState(if (i == index) 24.dp else 8.dp, label = "dot")
            Box(Modifier.height(8.dp).width(w).clip(CircleShape).background(if (i <= index) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant))
        }
    }
}

private class PageContent(val icon: Int, val title: Int, val text: Int, val action: Int, val skippable: Boolean, val tag: Int? = null, val note: Int? = null, val skipText: Int = R.string.ob_skip)

private fun content(p: WizardPage): PageContent = when (p) {
    WizardPage.Welcome -> PageContent(R.drawable.ms_ac_unit, R.string.ob_welcome_title, R.string.ob_welcome_text, R.string.ob_start, false)
    WizardPage.Done -> PageContent(R.drawable.ms_task_alt, R.string.ob_done_title, R.string.ob_done_text, R.string.ob_done_action, false)
    is WizardPage.Perm -> when (p.step) {
        Step.ACCESSIBILITY -> PageContent(R.drawable.ms_touch_app, R.string.ob_a11y_title, R.string.ob_a11y_text, R.string.ob_a11y_action, false,
            R.string.ob_required, R.string.ob_a11y_note)
        Step.USAGE -> PageContent(R.drawable.ms_data_usage, R.string.ob_usage_title, R.string.ob_usage_text, R.string.ob_usage_action, true,
            R.string.ob_recommended, R.string.ob_usage_note)
        Step.NOTIFICATIONS -> PageContent(R.drawable.ms_notifications, R.string.ob_notif_title, R.string.ob_notif_text, R.string.ob_notif_action, true,
            R.string.ob_optional)
        Step.XIAOMI -> PageContent(R.drawable.ms_open_in_new, R.string.ob_xiaomi_title, R.string.ob_xiaomi_text, R.string.ob_xiaomi_action, true,
            R.string.ob_xiaomi_tag, R.string.ob_xiaomi_note, R.string.ob_xiaomi_done)
    }
}

/**
 * 2.0.1: the Accessibility page on Android 13+ as two numbered steps. Step 1 "Allow restricted settings" (FrostPro's App
 * info; HyperOS: Advanced settings switch, stock Android: ⋮ menu) ticks itself when Android reports it allowed; step 2
 * "Turn on Accessibility". The user asked for step 1 to be explicit: sideloaded apps cannot be switched on before it.
 */
@Composable
private fun A11ySteps(granted: Boolean, restricted: Perms.Restricted, xiaomi: Boolean, onAppInfo: () -> Unit, onAccessibility: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val step1Done = granted || restricted == Perms.Restricted.ALLOWED
    Spacer(Modifier.height(Space.xl))
    Text(stringResource(R.string.ob_required), style = MaterialTheme.typography.labelLarge, color = cs.primary)
    Spacer(Modifier.height(Space.s))
    Text(stringResource(R.string.ob_a11y_title), style = MaterialTheme.typography.headlineSmall, color = cs.onBackground, textAlign = TextAlign.Center)
    Spacer(Modifier.height(Space.s))
    Text(stringResource(R.string.ob_a11y_steps_text), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.Center)
    Spacer(Modifier.height(Space.l))
    StepCard(
        number = 1, done = step1Done, active = !step1Done,
        title = stringResource(R.string.ob_rs_title),
        body = stringResource(if (xiaomi) R.string.ob_rs_text_xiaomi else R.string.ob_rs_text_stock),
        status = when {
            step1Done -> stringResource(R.string.ob_rs_done)
            restricted == Perms.Restricted.UNKNOWN -> stringResource(R.string.ob_rs_unknown)
            else -> null
        },
        action = if (step1Done) null else stringResource(R.string.ob_rs_open) to onAppInfo,
    ) { if (!step1Done) RestrictedMock(xiaomi) }
    Spacer(Modifier.height(Space.m))
    StepCard(
        number = 2, done = granted, active = step1Done && !granted,
        title = stringResource(R.string.ob_a11y_step2_title),
        body = stringResource(R.string.ob_a11y_step2_text),
        status = if (granted) stringResource(R.string.ob_granted) else null,
        action = if (granted) null else stringResource(R.string.ob_a11y_action) to onAccessibility,
    )
    Spacer(Modifier.height(Space.m))
    Surface(shape = RoundedCornerShape(16.dp), color = cs.surfaceContainerLow) {
        Text(stringResource(R.string.ob_a11y_privacy), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
            modifier = Modifier.padding(Space.m), textAlign = TextAlign.Start)
    }
}

@Composable
private fun StepCard(
    number: Int, done: Boolean, active: Boolean, title: String, body: String, status: String?,
    action: Pair<String, () -> Unit>?, extra: @Composable () -> Unit = {},
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = if (active) cs.surfaceContainerHigh else cs.surfaceContainerLow,
        border = if (active) androidx.compose.foundation.BorderStroke(1.5.dp, cs.primary) else null,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(Space.l)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(32.dp).clip(CircleShape).background(if (done) cs.primary else if (active) cs.primaryContainer else cs.surfaceVariant),
                    contentAlignment = Alignment.Center) {
                    if (done) Ico(R.drawable.ms_check, tint = cs.onPrimary, size = 20.dp)
                    else Text(localDigits(number), style = MaterialTheme.typography.titleMedium,
                        color = if (active) cs.onPrimaryContainer else cs.onSurfaceVariant)
                }
                Spacer(Modifier.width(Space.m))
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                    if (status != null) Text(status, style = MaterialTheme.typography.labelMedium, color = if (done) cs.primary else cs.tertiary)
                }
            }
            if (!done) {
                Spacer(Modifier.height(Space.s))
                Text(body, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                extra()
                if (action != null) {
                    Spacer(Modifier.height(Space.m))
                    androidx.compose.material3.FilledTonalButton(onClick = action.second, modifier = Modifier.fillMaxWidth()) {
                        Text(action.first, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}

/** Locale digits for the step numbers (Persian digits in fa). */
@Composable
private fun localDigits(n: Int): String {
    val loc = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    return java.text.NumberFormat.getInstance(loc).format(n)
}

/**
 * A small drawn picture of where the switch is: HyperOS / MIUI App info → "Advanced settings" card with the
 * "Allow restricted settings" switch (from the user's screenshot); stock Android → App info's ⋮ menu.
 */
@Composable
private fun RestrictedMock(xiaomi: Boolean) {
    val cs = MaterialTheme.colorScheme
    Spacer(Modifier.height(Space.m))
    Surface(shape = RoundedCornerShape(14.dp), color = cs.surface, border = androidx.compose.foundation.BorderStroke(1.dp, cs.outlineVariant),
        modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(Space.m)) {
            Text(stringResource(if (xiaomi) R.string.ob_rs_mock_where_xiaomi else R.string.ob_rs_mock_where_stock),
                style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
            Spacer(Modifier.height(Space.s))
            if (xiaomi) {
                Text(stringResource(R.string.ob_rs_mock_advanced), style = MaterialTheme.typography.labelMedium, color = cs.primary)
                Spacer(Modifier.height(Space.xs))
                Surface(shape = RoundedCornerShape(12.dp), color = cs.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(horizontal = Space.m, vertical = Space.s)) {
                        Text(stringResource(R.string.ob_rs_mock_defaults), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                        Spacer(Modifier.height(Space.s))
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(cs.primaryContainer).padding(horizontal = Space.s, vertical = Space.xs),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.ob_rs_title), style = MaterialTheme.typography.bodyMedium, color = cs.onPrimaryContainer, modifier = Modifier.weight(1f))
                            MockSwitch()
                        }
                    }
                }
            } else {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Ico(R.drawable.ms_arrow_back, tint = cs.onSurfaceVariant, size = 18.dp)
                    Spacer(Modifier.width(Space.s))
                    Text(stringResource(R.string.ob_rs_mock_appinfo), style = MaterialTheme.typography.bodyMedium, color = cs.onSurface, modifier = Modifier.weight(1f))
                    Box(Modifier.size(28.dp).clip(CircleShape).background(cs.primaryContainer), contentAlignment = Alignment.Center) {
                        Text("⋮", style = MaterialTheme.typography.titleMedium, color = cs.onPrimaryContainer)
                    }
                }
                Spacer(Modifier.height(Space.s))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Surface(shape = RoundedCornerShape(10.dp), color = cs.surfaceContainerHigh, shadowElevation = 2.dp) {
                        Column(Modifier.padding(horizontal = Space.m, vertical = Space.s)) {
                            Text(stringResource(R.string.ob_rs_mock_uninstall_updates), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                            Spacer(Modifier.height(Space.xs))
                            Text(stringResource(R.string.ob_rs_title), style = MaterialTheme.typography.bodyMedium, color = cs.onPrimaryContainer,
                                modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(cs.primaryContainer).padding(horizontal = Space.s, vertical = Space.xs))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MockSwitch() {
    val cs = MaterialTheme.colorScheme
    Box(Modifier.width(40.dp).height(22.dp).clip(CircleShape).background(cs.primary).padding(3.dp), contentAlignment = Alignment.CenterEnd) {
        Box(Modifier.size(16.dp).clip(CircleShape).background(cs.onPrimary))
    }
}

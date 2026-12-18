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
                    Step.ACCESSIBILITY -> Perms.openAccessibility(ctx)
                    Step.USAGE -> Perms.openUsage(ctx)
                    Step.NOTIFICATIONS -> if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS) else next()
                    Step.XIAOMI -> Perms.openXiaomi(ctx)
                }
            }
        },
        onSkip = { next() },
        onAppInfo = { Perms.openAppInfo(ctx) },
    )
}

@Composable
fun WizardScreen(page: WizardPage, index: Int, total: Int, granted: Boolean, onAction: () -> Unit, onSkip: () -> Unit, onAppInfo: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().background(cs.background).statusBarsPadding().navigationBarsPadding()) {
        Dots(index, total, Modifier.padding(top = Space.xl).align(Alignment.CenterHorizontally))
        AnimatedContent(page, transitionSpec = { fadeIn() togetherWith fadeOut() }, modifier = Modifier.weight(1f), label = "page") { p ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.xxl),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
            ) {
                val c = content(p)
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
                if (p == WizardPage.Perm(Step.ACCESSIBILITY) && Build.VERSION.SDK_INT >= 33) {
                    TextButton(onClick = onAppInfo) { Text(stringResource(R.string.ob_a11y_restricted), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center) }
                }
                Spacer(Modifier.height(Space.xl))
            }
        }
        val c = content(page)
        Column(Modifier.fillMaxWidth().padding(horizontal = Space.xl, vertical = Space.l), horizontalAlignment = Alignment.CenterHorizontally) {
            Button(onClick = onAction, enabled = !granted || page !is WizardPage.Perm, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                Text(stringResource(if (granted && page is WizardPage.Perm) R.string.ob_granted else c.action), style = MaterialTheme.typography.titleMedium)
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

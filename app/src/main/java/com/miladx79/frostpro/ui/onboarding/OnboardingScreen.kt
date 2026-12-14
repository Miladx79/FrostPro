package com.miladx79.frostpro.ui.onboarding

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.miladx79.frostpro.R
import com.miladx79.frostpro.engine.BackendId
import com.miladx79.frostpro.engine.Level
import com.miladx79.frostpro.ui.LocalUi
import com.miladx79.frostpro.ui.Route
import com.miladx79.frostpro.ui.common.LocalApp
import com.miladx79.frostpro.ui.common.backendColor
import com.miladx79.frostpro.ui.common.backendDesc
import com.miladx79.frostpro.ui.common.backendIcon
import com.miladx79.frostpro.ui.common.backendTitle
import com.miladx79.frostpro.ui.common.levelColor
import com.miladx79.frostpro.ui.common.levelDesc
import com.miladx79.frostpro.ui.common.levelIcon
import com.miladx79.frostpro.ui.common.levelTitle
import com.miladx79.frostpro.ui.components.FrostBackdrop
import com.miladx79.frostpro.ui.components.IconTile
import com.miladx79.frostpro.ui.components.SectionCard
import com.miladx79.frostpro.ui.components.StatusPill
import com.miladx79.frostpro.ui.components.groupShape
import com.miladx79.frostpro.ui.components.pressScale
import com.miladx79.frostpro.ui.setup.rememberBackendStatus

/** First-run wizard: welcome → kill levels → choose a method (each backend explained) → permissions → done. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    val steps = 4
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        FrostBackdrop(intensity = 1.4f)
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(steps) { i ->
                        val w by animateDpAsState(if (i == step) 28.dp else 8.dp, spring(dampingRatio = 0.6f, stiffness = 600f), label = "dot")
                        val col by animateColorAsState(if (i <= step) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, label = "dotc")
                        Box(Modifier.height(8.dp).width(w).clip(CircleShape).background(col))
                    }
                }
                if (step < steps - 1) TextButton(onClick = onDone) { Text(stringResource(R.string.skip)) }
            }
            AnimatedContent(
                targetState = step, modifier = Modifier.weight(1f),
                transitionSpec = {
                    val dir = (if (targetState > initialState) 1 else -1) * (if (rtl) -1 else 1)
                    (slideInHorizontally(spring(dampingRatio = 0.86f, stiffness = 400f)) { it / 3 * dir } + fadeIn())
                        .togetherWith(slideOutHorizontally(spring(stiffness = 600f)) { -it / 4 * dir } + fadeOut())
                },
                label = "onb",
            ) { s ->
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
                    when (s) {
                        0 -> Welcome()
                        1 -> Levels()
                        2 -> Methods()
                        else -> Permissions()
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                if (step > 0) TextButton(onClick = { step-- }) { Text(stringResource(R.string.back)) }
                Spacer(Modifier.weight(1f))
                Button(onClick = { if (step < steps - 1) step++ else onDone() }, shape = CircleShape, modifier = Modifier.height(56.dp)) {
                    Text(stringResource(if (step < steps - 1) R.string.next else R.string.get_started), style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.width(8.dp))
                    Icon(painterResource(if (step < steps - 1) R.drawable.ms_arrow_forward else R.drawable.ms_check), null)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Welcome() {
    val c = MaterialTheme.colorScheme
    val t = rememberInfiniteTransition(label = "w")
    val angle by t.animateFloat(0f, 360f, infiniteRepeatable(tween(24_000, easing = LinearEasing), RepeatMode.Restart), label = "a")
    val bob by t.animateFloat(-6f, 6f, infiniteRepeatable(tween(2400), RepeatMode.Reverse), label = "b")
    Column(Modifier.fillMaxWidth().padding(top = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(200.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(200.dp).graphicsLayer { rotationZ = angle }.clip(MaterialShapes.Cookie12Sided.toShape())
                .background(Brush.linearGradient(listOf(c.primary, c.tertiary))))
            Icon(painterResource(R.drawable.ms_ac_unit), null, tint = c.onPrimary, modifier = Modifier.size(96.dp).graphicsLayer { translationY = bob })
        }
        Spacer(Modifier.height(32.dp))
        Text(stringResource(R.string.onb_welcome_title), style = MaterialTheme.typography.displaySmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.onb_welcome_body), style = MaterialTheme.typography.bodyLarge, color = c.onSurfaceVariant, textAlign = TextAlign.Center)
        Spacer(Modifier.height(24.dp))
        listOf(R.drawable.ms_rocket_launch to R.string.onb_point_1, R.drawable.ms_speed to R.string.onb_point_2, R.drawable.ms_shield to R.string.onb_point_3).forEach { (i, s) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconTile(i, c.primaryContainer, c.onPrimaryContainer, 40.dp)
                Spacer(Modifier.width(14.dp))
                Text(stringResource(s), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun Levels() {
    val c = MaterialTheme.colorScheme
    Column(Modifier.padding(top = 12.dp)) {
        Text(stringResource(R.string.onb_levels_title), style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.onb_levels_body), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
        Spacer(Modifier.height(20.dp))
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Level.entries.forEachIndexed { i, l ->
                val col = levelColor(l)
                Row(Modifier.fillMaxWidth().clip(groupShape(i, Level.entries.size)).background(c.surfaceContainerLow).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconTile(levelIcon(l), col.copy(alpha = 0.16f), col, 48.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(levelTitle(l)), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(levelDesc(l)), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                    }
                    Text("${i + 1}", style = MaterialTheme.typography.headlineSmall, color = col.copy(alpha = 0.6f))
                }
            }
        }
    }
}

@Composable
private fun Methods() {
    val c = MaterialTheme.colorScheme
    val ui = LocalUi.current
    val status = rememberBackendStatus()
    Column(Modifier.padding(top = 12.dp)) {
        Text(stringResource(R.string.onb_methods_title), style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.onb_methods_body), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
        Spacer(Modifier.height(20.dp))
        val order = listOf(BackendId.ACCESSIBILITY, BackendId.SHIZUKU, BackendId.ROOT, BackendId.DHIZUKU, BackendId.OWNER)
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            order.forEachIndexed { i, b ->
                val ready = status?.firstOrNull { it.id == b }?.ready == true
                val col = backendColor(b)
                val interaction = remember { MutableInteractionSource() }
                Row(
                    Modifier.fillMaxWidth().pressScale(interaction).clip(groupShape(i, order.size)).background(c.surfaceContainerLow)
                        .clickable(interaction, ripple()) { ui.push(Route.Setup(b)) }.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconTile(backendIcon(b), col.copy(alpha = 0.16f), col, 48.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(backendTitle(b)), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(backendDesc(b)), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                        Spacer(Modifier.height(4.dp))
                        Text(stringResource(onbHint(b)), style = MaterialTheme.typography.labelSmall, color = col)
                    }
                    if (ready) StatusPill(stringResource(R.string.ready), Color(0xFF00A383).copy(alpha = 0.16f), com.miladx79.frostpro.ui.common.greenInk(), icon = R.drawable.ms_check)
                    else Icon(painterResource(R.drawable.ms_chevron_right), null, tint = c.onSurfaceVariant)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.onb_methods_later), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
    }
}

private fun onbHint(b: BackendId): Int = when (b) {
    BackendId.ACCESSIBILITY -> R.string.onb_hint_a11y
    BackendId.SHIZUKU -> R.string.onb_hint_shizuku
    BackendId.ROOT -> R.string.onb_hint_root
    BackendId.DHIZUKU -> R.string.onb_hint_dhizuku
    BackendId.OWNER -> R.string.onb_hint_owner
}

@Composable
private fun Permissions() {
    val c = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    val app = LocalApp.current
    val tick = com.miladx79.frostpro.ui.setup.rememberResumeTick()
    val notif = remember(tick) { com.miladx79.frostpro.core.Notifications.canPost(ctx) }
    val usage = remember(tick) { app.apps.hasUsageAccess() }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    Column(Modifier.padding(top = 12.dp)) {
        Text(stringResource(R.string.onb_perms_title), style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.onb_perms_body), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
        Spacer(Modifier.height(20.dp))
        PermRow(R.drawable.ms_notifications, R.string.perm_notifications, R.string.perm_notifications_sub, notif) {
            if (Build.VERSION.SDK_INT >= 33) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            else runCatching { ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, ctx.packageName).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
        Spacer(Modifier.height(10.dp))
        PermRow(R.drawable.ms_data_usage, R.string.perm_usage, R.string.perm_usage_sub, usage) {
            runCatching { ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
        Spacer(Modifier.height(20.dp))
        SectionCard(stringResource(R.string.onb_ready_title), icon = R.drawable.ms_celebration) {
            Text(stringResource(R.string.onb_ready_body), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
        }
    }
}

@Composable
private fun PermRow(icon: Int, title: Int, sub: Int, granted: Boolean, onGrant: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(c.surfaceContainerLow).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        IconTile(icon, c.secondaryContainer, c.onSecondaryContainer, 44.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(sub), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
        }
        if (granted) StatusPill(stringResource(R.string.granted), Color(0xFF00A383).copy(alpha = 0.16f), com.miladx79.frostpro.ui.common.greenInk(), icon = R.drawable.ms_check)
        else TextButton(onClick = onGrant) { Text(stringResource(R.string.allow)) }
    }
}

package com.milad.frostpro.ui.setup

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.milad.frostpro.R
import com.milad.frostpro.engine.BackendId
import com.milad.frostpro.engine.OemCompat
import com.milad.frostpro.engine.a11y.FrostAccessibilityService
import com.milad.frostpro.ui.LocalUi
import com.milad.frostpro.ui.Route
import com.milad.frostpro.ui.common.RouteHeader
import com.milad.frostpro.ui.components.NoticeCard
import com.milad.frostpro.ui.components.SectionCard
import com.milad.frostpro.ui.components.StatusPill

/**
 * Guided fix for "App info never opens" (seen on Xiaomi / HyperOS in 1.0.0): the phone refuses activities started by
 * FrostPro while it is in the background, so the accessibility force-stop cannot reach the Force-stop button.
 */
@Composable
fun FixBackgroundScreen() {
    val ui = LocalUi.current
    val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize()) {
        RouteHeader(stringResource(R.string.fix_bg_title), { ui.pop() }, subtitle = stringResource(R.string.fix_bg_sub))
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            NoticeCard(R.drawable.ms_info, stringResource(if (OemCompat.isXiaomi) R.string.fix_bg_why_xiaomi else R.string.fix_bg_why), c.secondaryContainer, c.secondary)
            OemChecklist(showA11y = true)
            NoticeCard(R.drawable.ms_lightbulb, stringResource(R.string.fix_bg_shizuku_tip), c.tertiaryContainer, c.tertiary) {
                androidx.compose.material3.TextButton(onClick = { ui.push(Route.Setup(BackendId.SHIZUKU)) }) { Text(stringResource(R.string.set_up)) }
            }
            Button(onClick = { FrostAccessibilityService.clearLaunchBlocked(); ui.pop(); ui.boost() }, shape = CircleShape, modifier = Modifier.padding(top = 4.dp)) {
                Text(stringResource(R.string.fix_bg_try_again))
            }
        }
    }
}

/** Phone-specific checklist: Xiaomi pop-up/background-start permission, autostart, battery. */
@Composable
fun OemChecklist(showA11y: Boolean = false) {
    val ctx = LocalContext.current
    val tick = rememberResumeTick()
    val c = MaterialTheme.colorScheme
    val connected by FrostAccessibilityService.connected.collectAsState()
    val bgStart = remember(tick) { OemCompat.miuiBackgroundStart(ctx) }
    val battery = remember(tick) { OemCompat.ignoringBatteryOptimizations(ctx) }
    val autostart = remember { OemCompat.autostartIntents(ctx) }
    fun open(intents: List<android.content.Intent>) {
        if (!OemCompat.openFirst(ctx, intents)) Toast.makeText(ctx, R.string.failed, Toast.LENGTH_SHORT).show()
    }
    SectionCard(stringResource(R.string.oem_title), icon = R.drawable.ms_tablet_android,
        subtitle = OemCompat.romName() ?: (android.os.Build.MANUFACTURER.replaceFirstChar { it.uppercase() } + " · Android " + android.os.Build.VERSION.RELEASE)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            var n = 0
            if (showA11y) {
                StepCard(++n, stringResource(R.string.oem_step_a11y), stringResource(R.string.oem_step_a11y_body), done = connected) {
                    if (!connected) FilledTonalButton(onClick = { openA11ySettings(ctx) }, shape = CircleShape) { Text(stringResource(R.string.open_a11y_settings)) }
                }
            }
            if (OemCompat.isXiaomi) {
                StepCard(++n, stringResource(R.string.oem_step_popups), stringResource(R.string.oem_step_popups_body),
                    done = bgStart == OemCompat.Perm.ALLOWED) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val (t, col) = when (bgStart) {
                            OemCompat.Perm.ALLOWED -> stringResource(R.string.perm_allowed) to Color(0xFF00A383)
                            OemCompat.Perm.DENIED -> stringResource(R.string.perm_denied) to c.error
                            OemCompat.Perm.UNKNOWN -> stringResource(R.string.perm_unknown) to Color(0xFFF59E0B)
                        }
                        StatusPill(t, col.copy(alpha = 0.16f), col)
                        FilledTonalButton(onClick = { open(OemCompat.otherPermissionsIntents(ctx)) }, shape = CircleShape) { Text(stringResource(R.string.oem_open_other_perms)) }
                    }
                }
            }
            if (autostart.isNotEmpty()) {
                StepCard(++n, stringResource(R.string.oem_step_autostart), stringResource(R.string.oem_step_autostart_body)) {
                    FilledTonalButton(onClick = { open(autostart) }, shape = CircleShape) { Text(stringResource(R.string.oem_open_autostart)) }
                }
            }
            StepCard(++n, stringResource(R.string.oem_step_battery), stringResource(if (OemCompat.isXiaomi) R.string.oem_step_battery_body_xiaomi else R.string.oem_step_battery_body),
                done = battery) {
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!battery) FilledTonalButton(onClick = { open(OemCompat.batteryIntents(ctx)) }, shape = CircleShape) { Text(stringResource(R.string.oem_open_battery)) }
                    // 1.3.0: HyperOS per-app battery saver page → "No restrictions"
                    if (OemCompat.isXiaomi) FilledTonalButton(onClick = {
                        open(OemCompat.batterySaverIntents(ctx, ctx.packageName, ctx.getString(R.string.app_name)))
                    }, shape = CircleShape) { Text(stringResource(R.string.oem_open_battery_saver)) }
                }
            }
            // 1.3.0: Android 11+ "Pause app activity if unused" would take back Usage access and Accessibility
            val unusedOff = remember(tick) { OemCompat.unusedRestrictionsOff(ctx) }
            if (unusedOff != null) StepCard(++n, stringResource(R.string.oem_step_unused), stringResource(R.string.oem_step_unused_body), done = unusedOff) {
                if (!unusedOff) FilledTonalButton(onClick = { open(OemCompat.unusedRestrictionsIntents(ctx)) }, shape = CircleShape) { Text(stringResource(R.string.oem_open_unused)) }
            }
            if (OemCompat.isXiaomi) StepCard(++n, stringResource(R.string.oem_step_lock), stringResource(R.string.oem_step_lock_body))
        }
    }
}

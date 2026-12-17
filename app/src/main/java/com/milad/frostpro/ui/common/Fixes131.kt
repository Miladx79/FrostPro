package com.milad.frostpro.ui.common

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.milad.frostpro.R
import com.milad.frostpro.engine.BackendId
import com.milad.frostpro.engine.ExitHints
import com.milad.frostpro.engine.ExitReasons
import com.milad.frostpro.engine.Level
import com.milad.frostpro.engine.Messengers
import com.milad.frostpro.engine.OemCompat
import com.milad.frostpro.ui.LocalUi
import com.milad.frostpro.ui.Route
import com.milad.frostpro.ui.components.NoticeCard
import com.milad.frostpro.ui.components.SectionCard

/** Screenshot tests set what the composables below would read from the engine (Robolectric has no backends). */
object Preview131 {
    @Volatile var effective: Level? = null
    @Volatile var vpnOwners: Set<String>? = null
}

private fun levelName(level: Level): Int = when (level) {
    Level.FORCE_STOP -> R.string.level_force_stop
    Level.RESTRICT -> R.string.level_restrict
    Level.SUSPEND -> R.string.level_suspend
    Level.DEEP -> R.string.level_deep
}

/**
 * 1.3.1: one notice when the chosen freeze level cannot run with the backends ready now (Accessibility only → force
 * stop). Replaces the note 1.3.0 repeated on every History row.
 */
@Composable
fun LevelFallbackNotice(level: Level, modifier: Modifier = Modifier) {
    val app = LocalApp.current
    val ui = LocalUi.current
    val effective by produceState<Level?>(Preview131.effective ?: level, level) {
        value = Preview131.effective ?: runCatching { app.engine.effectiveLevel(level) }.getOrNull() ?: level
    }
    val eff = effective ?: return
    if (eff == level || eff.rank > level.rank) return
    NoticeCard(R.drawable.ms_info, stringResource(R.string.level_fallback_notice, stringResource(levelName(level)), stringResource(levelName(eff))),
        amberContainer(), amberInk(), modifier) {
        TextButton(onClick = { ui.push(Route.Setup(BackendId.SHIZUKU)) }) { Text(stringResource(R.string.level_fallback_setup)) }
    }
}

/** 1.3.1: the connected VPN's app is on the Freeze list: freezing the list will disconnect it (kept as the user chose). */
@Composable
fun VpnOnListWarning(pkgs: Set<String>, modifier: Modifier = Modifier) {
    val app = LocalApp.current
    val owners by produceState(Preview131.vpnOwners ?: emptySet(), pkgs) {
        value = Preview131.vpnOwners ?: runCatching { app.engine.vpnOwners() }.getOrDefault(emptySet())
    }
    val hit = owners.filter { it in pkgs }
    if (hit.isEmpty()) return
    val names = hit.joinToString("، ") { app.engine.inspector.label(it) }
    NoticeCard(R.drawable.ms_warning, stringResource(R.string.vpn_on_freeze_list, names), amberContainer(), amberInk(), modifier)
}

/** 1.3.1: installed messengers that are not on the Exceptions list yet ("never touch"), one tap to add. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MessengerSuggestions(exceptions: Set<String>, modifier: Modifier = Modifier) {
    val app = LocalApp.current
    val apps by app.apps.apps.collectAsState()
    val all = apps.orEmpty()
    val suggested = Messengers.suggest(all.map { it.pkg }, exceptions)
    if (suggested.isEmpty()) return
    val byPkg = all.associateBy { it.pkg }
    SectionCard(stringResource(R.string.messengers_title), modifier, icon = R.drawable.ms_shield, subtitle = stringResource(R.string.messengers_sub)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            suggested.take(12).forEach { p ->
                AssistChip(onClick = { app.data.settings.exceptions.value = app.data.settings.exceptions.value + p },
                    label = { Text(byPkg[p]?.label ?: p, maxLines = 1) },
                    leadingIcon = { AppIconBadged(p, 20.dp, false) })
            }
        }
        Spacer(Modifier.height(6.dp))
        FilledTonalButton(onClick = { app.data.settings.exceptions.value = app.data.settings.exceptions.value + suggested }, shape = CircleShape) {
            Text(stringResource(R.string.messengers_add_all))
        }
    }
}

/**
 * 1.3.1: HyperOS killed FrostPro because it was swiped away in Recents ("SwipeUpClean"): say so in plain words and
 * show how to lock FrostPro in Recents and allow Autostart.
 */
@Composable
fun RecentsKillCard(preset: List<ExitReasons.Exit>? = null, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val exits = preset ?: androidx.compose.runtime.remember { ExitReasons.read(ctx) }
    if (!ExitHints.killedFromRecents(exits)) return
    val c = MaterialTheme.colorScheme
    SectionCard(stringResource(R.string.recents_kill_title), modifier, icon = R.drawable.ms_warning) {
        Text(stringResource(R.string.recents_kill_body), style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(R.string.recents_kill_step1, R.string.recents_kill_step2, R.string.recents_kill_step3).forEachIndexed { i, s ->
                Row(verticalAlignment = Alignment.Top) {
                    Text(AppLocale.num(i + 1) + ".", color = c.primary, modifier = Modifier.width(22.dp))
                    Text(stringResource(s), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        val autostart = OemCompat.autostartIntents(ctx)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (autostart.isNotEmpty()) FilledTonalButton(onClick = {
                if (!OemCompat.openFirst(ctx, autostart)) Toast.makeText(ctx, R.string.failed, Toast.LENGTH_SHORT).show()
            }, shape = CircleShape) { Text(stringResource(R.string.oem_open_autostart)) }
            FilledTonalButton(onClick = {
                runCatching {
                    // open Recents so the user can long-press FrostPro's card and lock it
                    val svc = com.milad.frostpro.engine.a11y.FrostAccessibilityService.instance
                    if (svc == null || !svc.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_RECENTS))
                        Toast.makeText(ctx, R.string.recents_kill_open_manual, Toast.LENGTH_LONG).show()
                }
            }, shape = CircleShape) { Text(stringResource(R.string.recents_kill_open)) }
        }
        Spacer(Modifier.size(2.dp))
    }
}

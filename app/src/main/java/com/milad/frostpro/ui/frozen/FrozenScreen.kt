package com.milad.frostpro.ui.frozen

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.animation.core.spring
import com.milad.frostpro.R
import com.milad.frostpro.core.AppInfo
import com.milad.frostpro.engine.Method
import com.milad.frostpro.ui.LocalUi
import com.milad.frostpro.ui.MainTab
import com.milad.frostpro.ui.common.AppIcon
import com.milad.frostpro.ui.common.AppIconBadged
import com.milad.frostpro.ui.common.LocalApp
import com.milad.frostpro.ui.common.SearchPill
import com.milad.frostpro.ui.common.TabHeader
import com.milad.frostpro.ui.components.CircleIconButton
import com.milad.frostpro.ui.components.EmptyHint
import com.milad.frostpro.ui.components.NoticeCard
import com.milad.frostpro.ui.components.navClearance
import com.milad.frostpro.ui.components.pressScale

/**
 * The frozen-apps drawer: a launcher for apps you keep frozen. Tap = unfreeze and open (frozen again when you leave it,
 * if "Re-freeze on leave" is on); long-press = more.
 */
@Composable
fun FrozenScreen() {
    val app = LocalApp.current
    val ui = LocalUi.current
    val apps by app.apps.apps.collectAsState()
    val records by app.data.frozen.records.collectAsState()
    val refreeze by app.data.settings.refreezeOnLeave.flow.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }

    val frozen = remember(apps, query) {
        apps.orEmpty().filter { it.frozen && (query.isBlank() || it.label.contains(query, true)) }.sortedBy { it.label.lowercase() }
    }
    val stopped = remember(apps, records) {
        val byPkg = apps.orEmpty().associateBy { it.pkg }
        records.values.filter { Method.of(it.method) == Method.FORCE_STOP }.mapNotNull { byPkg[it.pkg] }
            .filter { it.stopped && !it.frozen }.distinctBy { it.pkg }.sortedBy { it.label.lowercase() }
    }
    // 1.1.0: clones / channels with the same name (Chrome Beta ×2, MT Manager + MT Manager Canary) looked like
    // duplicates — each tile is a different package, so show its package tail under the name.
    val sameName = remember(frozen, stopped) {
        (frozen + stopped).groupBy { it.label.trim().lowercase() }.filterValues { g -> g.map { it.pkg }.distinct().size > 1 }
            .values.flatten().map { it.pkg }.toSet()
    }

    Column(Modifier.fillMaxSize()) {
        TabHeader(stringResource(R.string.nav_frozen), pluralStringResource(R.plurals.frozen_count, frozen.size, frozen.size)) {
            if (frozen.isNotEmpty()) CircleIconButton(R.drawable.ms_lock_open, stringResource(R.string.qa_unfreeze_all), { ui.unfreezeAll() })
        }
        if (frozen.isEmpty() && stopped.isEmpty() && query.isBlank()) {
            EmptyHint(R.drawable.ms_ac_unit, stringResource(R.string.frozen_empty), title = stringResource(R.string.frozen_empty_title),
                actionLabel = stringResource(R.string.browse_apps), onAction = { ui.tab = MainTab.APPS })
            return@Column
        }
        if (frozen.size > 8 || query.isNotBlank()) SearchPill(query, { query = it }, stringResource(R.string.search_frozen), Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        LazyVerticalGrid(
            GridCells.Adaptive(92.dp), Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = navClearance()),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                NoticeCard(R.drawable.ms_touch_app,
                    stringResource(if (refreeze) R.string.drawer_hint_refreeze else R.string.drawer_hint),
                    MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.secondary, Modifier.padding(4.dp))
            }
            items(frozen, key = { it.pkg }) { a ->
                DrawerCell(a, Modifier.animateItem(placementSpec = spring(0.8f, 380f)), tag = if (a.pkg in sameName) pkgTag(a.pkg) else null)
            }
            if (stopped.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(stringResource(R.string.recently_stopped), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 8.dp, top = 18.dp, bottom = 6.dp))
                }
                items(stopped, key = { "s_" + it.pkg }) { a -> DrawerCell(a, Modifier.animateItem(), stoppedOnly = true, tag = if (a.pkg in sameName) pkgTag(a.pkg) else null) }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DrawerCell(a: AppInfo, modifier: Modifier, stoppedOnly: Boolean = false, tag: String? = null) {
    val ui = LocalUi.current
    val haptics = LocalHapticFeedback.current
    var menu by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    Box(modifier) {
        Column(
            Modifier.fillMaxWidth().padding(4.dp).pressScale(interaction, 0.92f).clip(MaterialTheme.shapes.large)
                .combinedClickable(interaction, ripple(),
                    onClick = { haptics.performHapticFeedback(HapticFeedbackType.ContextClick); ui.launch(a.pkg) },
                    onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); menu = true })
                .padding(vertical = 12.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (stoppedOnly) AppIcon(a.pkg, 54.dp) else AppIconBadged(a.pkg, 54.dp, true)
            Spacer(Modifier.height(8.dp))
            Text(a.label, style = MaterialTheme.typography.labelMedium, maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
            if (tag != null) Text("\u2066$tag\u2069", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
        }
        DropdownMenu(menu, onDismissRequest = { menu = false }, shape = MaterialTheme.shapes.large) {
            DropdownMenuItem(text = { Text(stringResource(R.string.action_open)) }, leadingIcon = { Icon(painterResource(R.drawable.ms_play_arrow), null) },
                onClick = { menu = false; ui.launch(a.pkg) })
            if (!stoppedOnly) DropdownMenuItem(text = { Text(stringResource(R.string.action_unfreeze)) }, leadingIcon = { Icon(painterResource(R.drawable.ms_lock_open), null) },
                onClick = { menu = false; ui.unfreeze(listOf(a.pkg)) })
            DropdownMenuItem(text = { Text(stringResource(R.string.details)) }, leadingIcon = { Icon(painterResource(R.drawable.ms_info), null) },
                onClick = { menu = false; ui.detail = a.pkg })
        }
    }
}

/** The distinctive end of a package name ("com.chrome.betu" → "betu", "bin.mt.plus.canary" → "canary"). */
private fun pkgTag(pkg: String): String = pkg.substringAfterLast('.')

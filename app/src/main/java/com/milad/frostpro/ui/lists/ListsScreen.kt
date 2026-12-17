package com.milad.frostpro.ui.lists

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.milad.frostpro.R
import com.milad.frostpro.ui.LocalUi
import com.milad.frostpro.ui.common.AppIconBadged
import com.milad.frostpro.ui.common.AppPickerSheet
import com.milad.frostpro.ui.common.LocalApp
import com.milad.frostpro.ui.common.RouteHeader
import com.milad.frostpro.ui.components.CircleIconButton
import com.milad.frostpro.ui.components.EmptyHint
import com.milad.frostpro.ui.components.LtrText
import com.milad.frostpro.ui.components.NoticeCard

/** Manage the Frost list (auto-freeze targets) or the exceptions (never touched by Boost / automation). */
@Composable
fun ListsScreen(kind: String) {
    val app = LocalApp.current
    val ui = LocalUi.current
    val frost = kind == "frost"
    val pref = if (frost) app.data.settings.frostList else app.data.settings.exceptions
    val pkgs by pref.flow.collectAsState()
    val apps by app.apps.apps.collectAsState()
    var picker by remember { mutableStateOf(false) }
    var pushCheck by remember { mutableStateOf<Set<String>?>(null) }
    val rows = remember(pkgs, apps) {
        val byPkg = apps.orEmpty().associateBy { it.pkg }
        pkgs.map { it to byPkg[it] }.sortedBy { (it.second?.label ?: it.first).lowercase() }
    }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            RouteHeader(stringResource(if (frost) R.string.frost_list else R.string.exceptions), { ui.pop() }) {
                if (frost && pkgs.isNotEmpty()) CircleIconButton(R.drawable.ms_ac_unit, stringResource(R.string.action_freeze_list), { ui.freezeList() }, accent = true)
            }
            NoticeCard(if (frost) R.drawable.ms_checklist else R.drawable.ms_shield,
                stringResource(if (frost) R.string.frost_list_explain else R.string.exceptions_explain),
                MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.secondary, Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp)) {
                // 1.3.1: the Freeze list's level, said once (Accessibility only → force stop), and the connected VPN warning
                if (frost) item(key = "level") {
                    val lv by app.data.settings.defaultLevel.flow.collectAsState()
                    com.milad.frostpro.ui.common.LevelFallbackNotice(com.milad.frostpro.engine.Level.of(lv), Modifier.padding(vertical = 4.dp)) {
                        ui.push(com.milad.frostpro.ui.Route.Setup(com.milad.frostpro.engine.BackendId.SHIZUKU))
                    }
                }
                if (frost) item(key = "vpn") { com.milad.frostpro.ui.common.VpnOnListWarning(pkgs, Modifier.padding(vertical = 4.dp)) }
                // 1.3.1: messengers as "never touch" suggestions
                if (!frost) item(key = "messengers") { com.milad.frostpro.ui.common.MessengerSuggestions(pkgs, Modifier.padding(vertical = 8.dp)) }
                if (!frost && rows.isEmpty()) item(key = "empty") {
                    EmptyHint(R.drawable.ms_shield, stringResource(R.string.list_empty), actionLabel = stringResource(R.string.add_apps), onAction = { picker = true })
                }
                // 1.3.0: rarely used apps, one tap to add them
                if (frost) item(key = "suggest") {
                    com.milad.frostpro.ui.common.SuggestionsCard(Modifier.padding(vertical = 8.dp), ListsPreview.suggestions)
                }
                if (frost && rows.isEmpty()) item(key = "empty") {
                    EmptyHint(R.drawable.ms_checklist, stringResource(R.string.list_empty), actionLabel = stringResource(R.string.add_apps), onAction = { picker = true })
                }
                items(rows, key = { it.first }) { (pkg, info) ->
                    Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).clickable { ui.detail = pkg }.padding(vertical = 8.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        AppIconBadged(pkg, 42.dp, info?.frozen == true)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(info?.label ?: pkg, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            LtrText(pkg)
                        }
                        Icon(painterResource(R.drawable.ms_close), stringResource(R.string.remove),
                            Modifier.size(40.dp).clip(CircleShape).clickable { pref.value = pkgs - pkg }.padding(9.dp))
                    }
                }
            }
        }
        ExtendedFloatingActionButton(
            onClick = { picker = true },
            icon = { Icon(painterResource(R.drawable.ms_add), null) }, text = { Text(stringResource(R.string.add_apps)) },
            modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(20.dp),
        )
    }
    if (picker) AppPickerSheet(stringResource(if (frost) R.string.frost_list else R.string.exceptions), pkgs,
        onDone = { val before = pkgs; pref.value = it; picker = false; if (frost) pushCheck = it - before }, onDismiss = { picker = false })
    pushCheck?.let { added ->
        com.milad.frostpro.ui.common.PushWarning(added) { remove ->
            if (remove.isNotEmpty()) pref.value = pref.value - remove
            pushCheck = null
        }
    }
}

/** Screenshot tests put a prepared suggestion result here (Robolectric has no usage history); null in the app. */
object ListsPreview { @Volatile var suggestions: com.milad.frostpro.engine.RarelyUsed.Result? = null }

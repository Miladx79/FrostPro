package com.miladx79.frostpro.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.miladx79.frostpro.R
import com.miladx79.frostpro.ui.components.LtrText

/** Multi-select app picker in a bottom sheet (search + user/system toggle). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppPickerSheet(title: String, initial: Set<String>, onDone: (Set<String>) -> Unit, onDismiss: () -> Unit) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val apps by app.apps.apps.collectAsState()
    var sel by remember { mutableStateOf(initial) }
    var query by remember { mutableStateOf("") }
    var system by remember { mutableStateOf(false) }
    val shown = remember(apps, query, system, sel) {
        apps.orEmpty().filter { it.pkg != ctx.packageName && (system || !it.system || it.pkg in sel) }
            .filter { query.isBlank() || it.label.contains(query, true) || it.pkg.contains(query, true) }
            .sortedWith(compareByDescending<com.miladx79.frostpro.core.AppInfo> { it.pkg in initial }.thenBy { it.label.lowercase() })
    }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.92f).padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleLarge)
                    Text(pluralStringResource(R.plurals.selected_count, sel.size, sel.size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Button(onClick = { onDone(sel) }, shape = CircleShape) { Text(stringResource(R.string.done)) }
            }
            Spacer(Modifier.height(12.dp))
            SearchPill(query, { query = it }, stringResource(R.string.search_apps))
            Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FrostChip(stringResource(R.string.filter_user), !system, { system = false })
                FrostChip(stringResource(R.string.filter_all), system, { system = true })
            }
            LazyColumn(Modifier.weight(1f).navigationBarsPadding()) {
                items(shown, key = { it.pkg }) { a ->
                    val checked = a.pkg in sel
                    Row(
                        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
                            .clickable { sel = if (checked) sel - a.pkg else sel + a.pkg }.padding(vertical = 8.dp, horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AppIcon(a.pkg, 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(a.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            LtrText(a.pkg)
                        }
                        Checkbox(checked = checked, onCheckedChange = { sel = if (checked) sel - a.pkg else sel + a.pkg })
                    }
                }
            }
        }
    }
}

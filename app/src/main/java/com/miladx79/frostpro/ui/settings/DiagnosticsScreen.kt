package com.miladx79.frostpro.ui.settings

import android.content.Intent
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.miladx79.frostpro.R
import com.miladx79.frostpro.core.CrashLog
import com.miladx79.frostpro.engine.a11y.LabelSource
import com.miladx79.frostpro.ui.LocalUi
import com.miladx79.frostpro.ui.common.LocalApp
import com.miladx79.frostpro.ui.common.RouteHeader
import com.miladx79.frostpro.ui.components.CircleIconButton
import com.miladx79.frostpro.ui.components.SectionCard
import com.miladx79.frostpro.ui.setup.rememberBackendStatus

@Composable
fun DiagnosticsScreen() {
    val ui = LocalUi.current
    val app = LocalApp.current
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    val status = rememberBackendStatus()
    val crashes = remember(tick) { CrashLog.read(ctx) }
    val labels = remember { runCatching { LabelSource.get(ctx) }.getOrNull() }
    val report = buildString {
        appendLine(CrashLog.deviceSummary())
        appendLine("ROM: ${Build.DISPLAY}  ·  ${Build.FINGERPRINT.take(80)}")
        appendLine()
        appendLine("Backends:")
        status?.forEach { appendLine("  ${it.id.key}: ${if (it.ready) it.methods.joinToString { m -> m.key } else "not ready"}") }
        appendLine()
        appendLine("Accessibility labels (force stop): ${labels?.forceStop?.take(12)?.joinToString(" | ")}")
        appendLine("Accessibility labels (confirm): ${labels?.confirm?.take(12)?.joinToString(" | ")}")
        appendLine()
        appendLine("Frozen records: ${app.data.frozen.records.value.size}")
        appendLine("Frost list: ${app.data.settings.frostList.value.size}  ·  exceptions: ${app.data.settings.exceptions.value.size}")
    }
    Column(Modifier.fillMaxSize()) {
        RouteHeader(stringResource(R.string.diagnostics), { ui.pop() }) {
            CircleIconButton(R.drawable.ms_share, stringResource(R.string.share), {
                val text = report + "\n\n" + crashes + "\n\nHistory:\n" + app.data.history.exportText().take(20_000)
                runCatching { ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            })
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SectionCard(stringResource(R.string.diag_device), icon = R.drawable.ms_developer_mode) {
                SelectionContainer { Text(report, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr)) }
            }
            SectionCard(stringResource(R.string.diag_crashes), icon = R.drawable.ms_bug_report,
                trailing = { if (crashes.isNotBlank()) TextButton(onClick = { CrashLog.clear(ctx); tick++ }) { Text(stringResource(R.string.clear)) } }) {
                if (crashes.isBlank()) Text(stringResource(R.string.diag_no_crashes), color = MaterialTheme.colorScheme.onSurfaceVariant)
                else SelectionContainer { Text(crashes.takeLast(12_000), style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr)) }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
fun LicensesScreen() {
    val ui = LocalUi.current
    val ctx = LocalContext.current
    val text = remember { runCatching { ctx.assets.open("licenses/THIRD_PARTY_NOTICES.txt").bufferedReader().use { it.readText() } }.getOrDefault("") }
    Column(Modifier.fillMaxSize()) {
        RouteHeader(stringResource(R.string.licenses), { ui.pop() })
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 40.dp)) {
            SectionCard(null) {
                SelectionContainer { Text(text, style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr)) }
            }
        }
    }
}

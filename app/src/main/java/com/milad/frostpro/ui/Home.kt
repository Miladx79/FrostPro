package com.milad.frostpro.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.milad.frostpro.R
import com.milad.frostpro.engine.Progress
import com.milad.frostpro.ui.theme.LocalFrostExtras

/** Everything Home shows, as plain values (the screenshot tests build it by hand). */
data class HomeUi(
    val items: List<RunItem>?,
    val perms: PermSnapshot,
    val ramAvail: Long,
    val ramTotal: Long,
    /** Result line of the last run ("12 apps closed · 480 MB freed"), null before the first run. */
    val result: String?,
    val progress: Progress?,
    val busy: Boolean,
    val neverCloseCount: Int,
)

@Composable
fun HomeScreen(ui: HomeUi, onStop: () -> Unit, onKeep: (String) -> Unit, onFix: () -> Unit, onOpenNeverClose: () -> Unit) {
    val closable = ui.items?.filter { it.kept == null }.orEmpty()
    val kept = ui.items?.filter { it.kept != null }.orEmpty()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = ListBottomPadding) {
        item { PageTitle(stringResource(R.string.app_name)) }
        item { HomeFixBanner(ui.perms, onFix) }
        item {
            Column(Modifier.fillMaxWidth().padding(top = Space.m, bottom = Space.s), horizontalAlignment = Alignment.CenterHorizontally) {
                StopButton(count = closable.size, loading = ui.items == null, progress = ui.progress, busy = ui.busy, onClick = onStop)
                Spacer(Modifier.height(Space.xl))
                if (ui.result != null && !ui.busy) { ResultChip(ui.result); Spacer(Modifier.height(Space.l)) }
                RamLine(ui.ramAvail, ui.ramTotal)
            }
        }
        if (ui.items != null) {
            item {
                SectionLabel(
                    if (closable.isEmpty()) stringResource(R.string.home_running_none_label)
                    else pluralStringResource(R.plurals.home_running, closable.size, AppLocale.num(closable.size)),
                ) {
                    TextButton(onClick = onOpenNeverClose) {
                        Text(stringResource(R.string.home_never_close, AppLocale.num(ui.neverCloseCount)), style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            if (closable.isEmpty()) item {
                EmptyState(R.drawable.ms_task_alt, stringResource(R.string.home_calm_title), stringResource(R.string.home_calm_text))
            }
            items(closable, key = { it.pkg }) { a ->
                val keepCd = stringResource(R.string.home_keep_cd, a.label)
                AppRow(a.pkg, a.label, trailing = {
                    IconButton(onClick = { onKeep(a.pkg) }, modifier = Modifier.semantics { contentDescription = keepCd }) {
                        Ico(R.drawable.ms_shield, tint = MaterialTheme.colorScheme.onSurfaceVariant, size = 22.dp)
                    }
                })
            }
            if (kept.isNotEmpty()) {
                item { SectionLabel(stringResource(R.string.home_kept_label)) }
                items(kept, key = { "k" + it.pkg }) { a ->
                    AppRow(a.pkg, a.label, summary = stringResource(if (a.kept == Kept.VPN) R.string.home_kept_vpn else R.string.home_kept_busy), dim = true)
                }
            }
        }
    }
}

@Composable
fun HomeFixBanner(p: PermSnapshot, onFix: () -> Unit) {
    val text = when {
        !p.a11y -> stringResource(R.string.fix_a11y_off)
        p.a11yStuck -> stringResource(R.string.fix_a11y_stuck)
        p.xiaomiDenied -> stringResource(R.string.fix_xiaomi)
        else -> null
    } ?: return
    FixBanner(text, stringResource(R.string.fix), onFix)
}

/** The big round «بستن همه» button: the number of apps it will close, or the run's progress with Cancel. */
@Composable
fun StopButton(count: Int, loading: Boolean, progress: Progress?, busy: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val label = stringResource(if (busy) R.string.cancel else R.string.stop_all)
    val frac by animateFloatAsState(
        if (progress != null && progress.total > 0) (progress.index.toFloat() / progress.total).coerceIn(0f, 1f) else 0f,
        tween(300), label = "progress",
    )
    Box(Modifier.size(232.dp), contentAlignment = Alignment.Center) {
        // soft halo
        Box(Modifier.size(232.dp).clip(CircleShape).background(cs.primary.copy(alpha = 0.07f)))
        Box(Modifier.size(204.dp).clip(CircleShape).background(cs.primary.copy(alpha = 0.12f)))
        if (busy) CircularProgressIndicator(
            progress = { frac }, modifier = Modifier.size(204.dp), strokeWidth = 6.dp, color = cs.primary,
            trackColor = cs.primary.copy(alpha = 0.12f), strokeCap = StrokeCap.Round,
        )
        Box(
            Modifier.size(176.dp).shadow(10.dp, CircleShape, ambientColor = cs.primary, spotColor = cs.primary)
                .clip(CircleShape).background(cs.primary)
                .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                when {
                    busy -> {
                        val i = ((progress?.index ?: 0) + 1).coerceAtMost((progress?.total ?: 1).coerceAtLeast(1))
                        Text(AppLocale.num(if (progress != null && progress.total > 0) i else 0), style = MaterialTheme.typography.displaySmall, color = cs.onPrimary)
                        if (progress != null && progress.total > 0) Text(stringResource(R.string.home_of_total, AppLocale.num(progress.total)),
                            style = MaterialTheme.typography.bodyMedium, color = cs.onPrimary.copy(alpha = 0.85f))
                    }
                    loading -> CircularProgressIndicator(Modifier.size(36.dp), color = cs.onPrimary, strokeWidth = 3.dp)
                    else -> Text(AppLocale.num(count), style = MaterialTheme.typography.displayMedium, color = cs.onPrimary)
                }
                Spacer(Modifier.height(Space.xs))
                Text(label, style = MaterialTheme.typography.titleMedium, color = cs.onPrimary, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun RamLine(avail: Long, total: Long) {
    if (avail <= 0 || total <= 0) return
    val ctx = LocalContext.current
    val used = (1f - avail.toFloat() / total).coerceIn(0f, 1f)
    Column(Modifier.width(240.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(R.string.home_ram, AppLocale.size(ctx, avail), AppLocale.size(ctx, total)),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(Space.s))
        LinearProgressIndicator(
            progress = { used }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
            color = MaterialTheme.colorScheme.primary, trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            strokeCap = StrokeCap.Round, gapSize = 0.dp, drawStopIndicator = {},
        )
    }
}

@Composable
private fun ResultChip(text: String) {
    val x = LocalFrostExtras.current
    Surface(shape = RoundedCornerShape(50), color = x.successContainer, contentColor = x.onSuccessContainer) {
        Row(Modifier.padding(horizontal = Space.l, vertical = Space.s), verticalAlignment = Alignment.CenterVertically) {
            Ico(R.drawable.ms_check, tint = x.onSuccessContainer, size = 18.dp)
            Spacer(Modifier.width(Space.s))
            Text(text, style = MaterialTheme.typography.labelLarge)
        }
    }
}

package com.milad.frostpro.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.milad.frostpro.R

/**
 * "How it works" (1.1.0): Boost vs Freeze vs levels, the picker filters, what a greyed Force-stop button means and why
 * Usage access helps. The user asked what the difference between Boost and Freeze is and what "All" means.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpSheet(onDismiss: () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        HelpContent(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding())
    }
}

@Composable
fun HelpContent(modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.help_title), style = MaterialTheme.typography.headlineSmall)
        HelpItem(R.drawable.ms_rocket_launch, Color(0xFFF59E0B), R.string.help_boost_title, R.string.help_boost)
        HelpItem(R.drawable.ms_ac_unit, c.primary, R.string.help_freeze_title, R.string.help_freeze)
        HelpItem(R.drawable.ms_bar_chart, Color(0xFF8B5CF6), R.string.help_levels_title, R.string.help_levels)
        HelpItem(R.drawable.ms_apps, Color(0xFF14B8A6), R.string.help_filters_title, R.string.help_filters)
        HelpItem(R.drawable.ms_info, Color(0xFF64748B), R.string.help_greyed_title, R.string.help_greyed)
        HelpItem(R.drawable.ms_cleaning_services, Color(0xFF10B981), R.string.help_cache_title, R.string.help_cache)
        HelpItem(R.drawable.ms_verified_user, Color(0xFF16A34A), R.string.help_cache_safety_title, R.string.help_cache_safety)
        HelpItem(R.drawable.ms_data_usage, Color(0xFF0EA5E9), R.string.help_usage_title, R.string.help_usage)
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun HelpItem(icon: Int, tint: Color, title: Int, body: Int) {
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(14.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(tint.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), null, tint = tint, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(2.dp))
            Text(stringResource(body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Opens Android's Usage-access page (FrostPro's own entry where the ROM supports it). */
fun openUsageAccess(context: android.content.Context) {
    val base = android.content.Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    val own = android.content.Intent(base).setData(android.net.Uri.fromParts("package", context.packageName, null))
    if (runCatching { context.startActivity(own); true }.getOrDefault(false)) return
    runCatching { context.startActivity(base) }
}

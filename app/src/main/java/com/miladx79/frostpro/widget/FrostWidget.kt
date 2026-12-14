package com.miladx79.frostpro.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.action.actionStartActivity
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.miladx79.frostpro.FrostApp
import com.miladx79.frostpro.MainActivity
import com.miladx79.frostpro.R
import com.miladx79.frostpro.core.Actions
import com.miladx79.frostpro.engine.Source

/** Home-screen widget: frozen count, free RAM and one-tap Boost / Freeze list (Glance). */
class FrostWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = FrostApp.from(context)
        val frozen = app.data.frozen.records.value.count { com.miladx79.frostpro.engine.Method.of(it.value.method)?.persistent == true }
        val avail = app.engine.availMem()
        val total = app.engine.totalMem()
        val ramText = if (avail > 0 && total > 0) context.getString(R.string.widget_ram, com.miladx79.frostpro.ui.common.AppLocale.size(context, avail)) else ""
        provideContent {
            GlanceTheme { Content(context, frozen, ramText) }
        }
    }

    @Composable
    private fun Content(context: Context, frozen: Int, ram: String) {
        Column(
            GlanceModifier.fillMaxSize().cornerRadius(24.dp).background(GlanceTheme.colors.widgetBackground).padding(14.dp)
                .clickable(actionStartActivity<MainActivity>()),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(ImageProvider(R.drawable.ic_notification), null, GlanceModifier.size(20.dp), colorFilter = ColorFilter.tint(GlanceTheme.colors.primary))
                Spacer(GlanceModifier.width(8.dp))
                Text(context.getString(R.string.app_name), style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 15.sp, fontWeight = FontWeight.Bold))
            }
            Spacer(GlanceModifier.height(6.dp))
            Text(context.resources.getQuantityString(R.plurals.widget_frozen, frozen, frozen), style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp))
            if (ram.isNotEmpty()) Text(ram, style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp))
            Spacer(GlanceModifier.defaultWeight())
            Row(GlanceModifier.fillMaxWidth()) {
                Pill(context.getString(R.string.action_boost), R.drawable.ic_tile_boost, actionRunCallback<BoostCallback>(), GlanceModifier.defaultWeight())
                Spacer(GlanceModifier.width(8.dp))
                Pill(context.getString(R.string.widget_freeze), R.drawable.ic_tile_freeze, actionRunCallback<FreezeListCallback>(), GlanceModifier.defaultWeight())
            }
        }
    }

    @Composable
    private fun Pill(text: String, icon: Int, action: androidx.glance.action.Action, modifier: GlanceModifier) {
        Box(modifier.height(44.dp).cornerRadius(22.dp).background(GlanceTheme.colors.primaryContainer).clickable(action), contentAlignment = Alignment.Center) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(ImageProvider(icon), null, GlanceModifier.size(18.dp), colorFilter = ColorFilter.tint(GlanceTheme.colors.onPrimaryContainer))
                Spacer(GlanceModifier.width(6.dp))
                Text(text, style = TextStyle(color = GlanceTheme.colors.onPrimaryContainer, fontSize = 13.sp, fontWeight = FontWeight.Medium), maxLines = 1)
            }
        }
    }

    companion object {
        suspend fun updateAll(context: Context) = FrostWidget().updateAll(context)
    }
}

class FrostWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = FrostWidget()
}

class BoostCallback : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        com.miladx79.frostpro.core.WorkService.start(context, com.miladx79.frostpro.core.WorkService.BOOST, Source.WIDGET)
    }
}

class FreezeListCallback : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        com.miladx79.frostpro.core.WorkService.start(context, com.miladx79.frostpro.core.WorkService.FREEZE_LIST, Source.WIDGET)
    }
}

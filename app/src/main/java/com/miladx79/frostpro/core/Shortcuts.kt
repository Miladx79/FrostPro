package com.miladx79.frostpro.core

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.content.pm.PackageManager
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.IconCompat
import com.miladx79.frostpro.FrostApp
import com.miladx79.frostpro.R

/** Launcher shortcuts: dynamic group shortcuts and pinned per-app "unfreeze & launch" shortcuts. */
object Shortcuts {

    fun publishDynamic(context: Context) {
        val app = FrostApp.from(context)
        val max = ShortcutManagerCompat.getMaxShortcutCountPerActivity(context).coerceAtMost(4)
        val groups = app.data.groups.groups.value.take((max - 3).coerceAtLeast(0))
        val list = groups.mapIndexed { i, g ->
            ShortcutInfoCompat.Builder(context, "group_${g.id}")
                .setShortLabel(g.name.ifBlank { context.getString(R.string.group) })
                .setLongLabel(context.getString(R.string.sc_freeze_group, g.name))
                .setIcon(IconCompat.createWithResource(context, R.drawable.sc_freeze))
                .setRank(10 + i)
                .setIntent(Intent(context, ActionActivity::class.java).setAction(Actions.FREEZE_GROUP).putExtra("group", g.id))
                .build()
        }
        runCatching { ShortcutManagerCompat.setDynamicShortcuts(context, list) }
    }

    fun canPin(context: Context) = ShortcutManagerCompat.isRequestPinShortcutSupported(context)

    /** Pins an icon that unfreezes [pkg] (if needed) and opens it; greyed while the app is frozen is not possible, so it
     *  carries a small frost badge instead. */
    fun pinLaunch(context: Context, pkg: String, label: String): Boolean {
        if (!canPin(context)) return false
        val icon = runCatching { badgedIcon(context, pkg) }.getOrNull()
        val info = ShortcutInfoCompat.Builder(context, "launch_$pkg")
            .setShortLabel(label)
            .setLongLabel(label)
            .setIcon(icon?.let { IconCompat.createWithAdaptiveBitmap(it) } ?: IconCompat.createWithResource(context, R.drawable.sc_freeze))
            .setIntent(Intent(context, ActionActivity::class.java).setAction(Actions.LAUNCH).putExtra("pkg", pkg))
            .build()
        return runCatching { ShortcutManagerCompat.requestPinShortcut(context, info, null) }.getOrDefault(false)
    }

    /** The app's icon on an adaptive-safe canvas with a small snowflake badge. */
    private fun badgedIcon(context: Context, pkg: String): Bitmap {
        val pm = context.packageManager
        val d = pm.getApplicationIcon(pm.getApplicationInfo(pkg, PackageManager.MATCH_UNINSTALLED_PACKAGES or PackageManager.MATCH_DISABLED_COMPONENTS))
        val size = 216
        val bmp = createBitmap(size, size)
        val c = Canvas(bmp)
        c.drawColor(0xFFF4F8FD.toInt())
        val inset = (size * 0.22f).toInt()
        val layer = createBitmap(size, size)
        d.setBounds(inset, inset, size - inset, size - inset)
        d.draw(Canvas(layer))
        c.drawBitmap(layer, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0.65f) }) })
        val badge = androidx.core.content.ContextCompat.getDrawable(context, R.drawable.sc_freeze)
        val b = (size * 0.26f).toInt()
        badge?.setBounds(size - inset - b + b / 4, size - inset - b + b / 4, size - inset + b / 4, size - inset + b / 4)
        badge?.draw(c)
        return bmp
    }
}

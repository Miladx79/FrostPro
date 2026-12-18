package com.milad.frostpro.core

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.milad.frostpro.MainActivity
import com.milad.frostpro.R
import com.milad.frostpro.engine.Source

/**
 * Invisible trampoline for the launcher shortcut «بستن همه». 1.x shortcuts that users pinned (Boost, Freeze list,
 * Freeze & lock) map to "Stop all"; anything else opens the app.
 */
class ActionActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        when (intent?.action) {
            ACTION_STOP_ALL, "com.milad.frostpro.BOOST", "com.milad.frostpro.FREEZE_LIST", "com.milad.frostpro.FREEZE_LOCK",
            "com.milad.frostpro.BOOST_LOCK" -> WorkService.start(this, WorkService.STOP_ALL, Source.SHORTCUT)
            else -> startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        finish()
    }

    companion object { const val ACTION_STOP_ALL = "com.milad.frostpro.STOP_ALL" }
}

/** Keeps "close after the screen turns off" alive across reboots and app updates. */
class SystemReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> runCatching { Automation.sync(context) }
        }
    }
}

/** The one Quick Settings tile: «بستن همه». */
class StopAllTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        val t = qsTile ?: return
        t.state = Tile.STATE_INACTIVE
        t.label = getString(R.string.stop_all)
        t.icon = Icon.createWithResource(this, R.drawable.ic_tile_stop)
        if (Build.VERSION.SDK_INT >= 29) t.subtitle = Summaries.last
        t.updateTile()
    }

    override fun onClick() {
        super.onClick()
        WorkService.start(this, WorkService.STOP_ALL, Source.TILE)
        // Close the shade so App info can open on top (Android 14+ collapses it by itself after this call).
        if (Build.VERSION.SDK_INT < 34) runCatching {
            @Suppress("DEPRECATION") sendBroadcast(Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS))
        }
    }
}

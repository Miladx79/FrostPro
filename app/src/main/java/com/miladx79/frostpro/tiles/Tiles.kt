package com.miladx79.frostpro.tiles

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.miladx79.frostpro.FrostApp
import com.miladx79.frostpro.R
import com.miladx79.frostpro.core.Actions
import com.miladx79.frostpro.core.Automation
import com.miladx79.frostpro.engine.Source
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Base for one-shot tiles: shows "Working…" while the engine runs, then a short result as the subtitle. */
abstract class ActionTile : TileService() {
    abstract val label: Int
    abstract suspend fun run(): com.miladx79.frostpro.engine.Report

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply { state = Tile.STATE_INACTIVE; label = getString(this@ActionTile.label); setSubtitleCompat(null); updateTile() }
    }

    override fun onClick() {
        super.onClick()
        val go = {
            val app = FrostApp.from(this)
            qsTile?.apply { state = Tile.STATE_ACTIVE; setSubtitleCompat(getString(R.string.working)); updateTile() }
            app.scope.launch {
                val r = runCatching { run() }.getOrNull()
                withContext(Dispatchers.Main) {
                    qsTile?.apply {
                        state = Tile.STATE_INACTIVE
                        setSubtitleCompat(r?.let { Actions.summary(this@ActionTile, it) })
                        updateTile()
                    }
                }
            }
            Unit
        }
        if (isLocked) unlockAndRun { go() } else go()
    }

    protected fun Tile.setSubtitleCompat(text: String?) {
        if (android.os.Build.VERSION.SDK_INT >= 29) subtitle = text
    }
}

class BoostTileService : ActionTile() {
    override val label = R.string.tile_boost
    override suspend fun run() = Actions.boost(applicationContext, Source.TILE, toast = false)
}

class FreezeListTileService : ActionTile() {
    override val label = R.string.tile_freeze_list
    override suspend fun run() = Actions.freezeList(applicationContext, Source.TILE, toast = false)
}

/** Toggle for "freeze the Frost list when the screen turns off". */
class AutoFreezeTileService : TileService() {
    private fun refresh() {
        val on = FrostApp.from(this).data.settings.autoOnScreenOff.value
        qsTile?.apply {
            state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            label = getString(R.string.tile_auto)
            if (android.os.Build.VERSION.SDK_INT >= 29) subtitle = getString(if (on) R.string.on else R.string.off)
            updateTile()
        }
    }

    override fun onStartListening() { super.onStartListening(); refresh() }

    override fun onClick() {
        super.onClick()
        val s = FrostApp.from(this).data.settings
        s.autoOnScreenOff.value = !s.autoOnScreenOff.value
        Automation.sync(this)
        refresh()
    }
}

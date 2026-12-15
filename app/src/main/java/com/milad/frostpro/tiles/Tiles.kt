package com.milad.frostpro.tiles

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.milad.frostpro.FrostApp
import com.milad.frostpro.R
import com.milad.frostpro.core.ActionTileState
import com.milad.frostpro.core.WorkService
import com.milad.frostpro.core.Automation
import com.milad.frostpro.engine.Source

/** Base for one-shot tiles: hands the job to [WorkService] (progress + Cancel in the notification), result as subtitle. */
abstract class ActionTile : TileService() {
    abstract val label: Int
    abstract val action: String

    override fun onStartListening() {
        super.onStartListening()
        val busy = FrostApp.from(this).engine.busy
        qsTile?.apply {
            state = if (busy) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            label = getString(this@ActionTile.label)
            setSubtitleCompat(if (busy) getString(R.string.working) else ActionTileState.last)
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        val go = {
            qsTile?.apply { state = Tile.STATE_ACTIVE; setSubtitleCompat(getString(R.string.working)); updateTile() }
            WorkService.start(applicationContext, action, Source.TILE)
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
    override val action = WorkService.BOOST
}

class FreezeListTileService : ActionTile() {
    override val label = R.string.tile_freeze_list
    override val action = WorkService.FREEZE_LIST
}

/** 1.2.0: clears the caches of the automatic selection (exclusions skipped), result as the subtitle. */
class CacheTileService : ActionTile() {
    override val label = R.string.tile_cache
    override val action = WorkService.CLEAN_CACHE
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

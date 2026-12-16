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

/** 1.3.0: Freeze list, then lock the phone (Accessibility can't work behind the lock screen). */
class FreezeLockTileService : ActionTile() {
    override val label = R.string.tile_freeze_lock
    override val action = WorkService.FREEZE_LOCK
}

/** 1.3.0: Boost, then lock the phone. */
class BoostLockTileService : ActionTile() {
    override val label = R.string.tile_boost_lock
    override val action = WorkService.BOOST_LOCK
}

/** 1.3.0: force-stop the app under the shade. The subtitle names it. */
class CloseAppTileService : TileService() {
    private fun target(): String? = com.milad.frostpro.engine.ForegroundPicker.pick(
        com.milad.frostpro.engine.a11y.FrostAccessibilityService.recentForeground(),
        com.milad.frostpro.engine.ForegroundPicker.exclusions(this),
    )

    override fun onStartListening() {
        super.onStartListening()
        val pkg = runCatching { target() }.getOrNull()
        qsTile?.apply {
            state = if (pkg != null) Tile.STATE_INACTIVE else Tile.STATE_UNAVAILABLE
            label = getString(R.string.tile_close_app)
            if (android.os.Build.VERSION.SDK_INT >= 29) subtitle = pkg?.let { FrostApp.from(this@CloseAppTileService).engine.inspector.label(it) }
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        // decided now, while the app is still under the shade (without Accessibility: Usage access in the service)
        val pkg = runCatching { target() }.getOrNull()
        val go = { WorkService.start(applicationContext, WorkService.CLOSE_CURRENT, Source.TILE, pkg); Unit }
        if (isLocked) unlockAndRun { go() } else go()
    }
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

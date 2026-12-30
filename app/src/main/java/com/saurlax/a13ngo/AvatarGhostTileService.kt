package com.saurlax.a13ngo

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** Quick Settings tile that toggles tap-through (ghost) mode for the floating Nix avatar. */
class AvatarGhostTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        update()
    }

    override fun onClick() {
        super.onClick()
        val action = Runnable {
            val next = !AvatarPrefs.isGhost(this)
            AvatarPrefs.setGhost(this, next)
            FloatingAvatarService.syncGhost(this)
            update()
        }
        if (isLocked) unlockAndRun(action) else action.run()
    }

    private fun update() {
        val tile = qsTile ?: return
        val ghost = AvatarPrefs.isGhost(this)
        tile.label = getString(R.string.tile_ghost)
        tile.state = if (ghost) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.subtitle = getString(if (ghost) R.string.tile_ghost_on else R.string.tile_ghost_off)
        tile.updateTile()
    }
}

package com.vani.assistant

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

class VaniTileService : TileService() {
    private val power get() = (application as VaniApplication).power
    private var observer: AutoCloseable? = null

    override fun onStartListening() {
        super.onStartListening()
        observer?.close()
        observer = power.observe { updateTile() }
        updateTile()
    }

    override fun onStopListening() {
        observer?.close()
        observer = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        if (power.enabled) power.setEnabled(false)
        else if (isLocked) unlockAndRun { power.setEnabled(true); updateTile() }
        else power.setEnabled(true)
        updateTile()
    }

    override fun onDestroy() {
        observer?.close()
        super.onDestroy()
    }

    private fun updateTile() {
        qsTile?.apply {
            state = if (power.enabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            subtitle = if (power.enabled) "Ready" else "Paused"
            updateTile()
        }
    }
}

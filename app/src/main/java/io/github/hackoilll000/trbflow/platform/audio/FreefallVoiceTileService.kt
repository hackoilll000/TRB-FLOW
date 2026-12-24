package io.github.hackoilll000.trbflow.platform.audio

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

class FreefallVoiceTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = if (BackgroundVoiceControlService.isActive.value) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        BackgroundVoiceControlService.toggle(this)
        qsTile?.apply {
            state = if (BackgroundVoiceControlService.isActive.value) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            updateTile()
        }
    }
}

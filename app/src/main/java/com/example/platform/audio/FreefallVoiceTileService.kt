package com.example.platform.audio

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.example.FreefallApplication
import com.example.platform.overlay.FloatingOverlayService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Native Android Quick Settings tile letting the user turn Freefall's offline
 * voice-to-control + live AI cursor on or off right from the Home screen / shade
 * without opening the Freefall app.
 */
class FreefallVoiceTileService : TileService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartListening() {
        super.onStartListening()
        syncTileState()
    }

    override fun onClick() {
        super.onClick()
        val app = applicationContext as? FreefallApplication ?: return
        val turningOn = !BackgroundVoiceControlService.isRunning.value
        scope.launch {
            app.container.settingsRepository.setBackgroundVoiceEnabled(turningOn)
        }
        if (turningOn) {
            if (android.provider.Settings.canDrawOverlays(this)) {
                FloatingOverlayService.start(this)
            }
            BackgroundVoiceControlService.start(this)
        } else {
            BackgroundVoiceControlService.stop(this)
        }
        syncTileState(overrideActive = turningOn)
    }

    private fun syncTileState(overrideActive: Boolean? = null) {
        val tile = qsTile ?: return
        val active = overrideActive ?: BackgroundVoiceControlService.isRunning.value
        tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = if (active) "TRB Flow Voice ON" else "TRB Flow Voice"
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            tile.subtitle = if (active) "Listening offline" else "Tap to start"
        }
        tile.updateTile()
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }
}

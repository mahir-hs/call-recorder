package dev.opencallrecorder

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dev.opencallrecorder.ui.MainActivity

/** Starts and stops a recording from the quick settings. */
class RecordTile : TileService() {
    override fun onStartListening() {
        val on = VoiceService.state.value != null
        qsTile?.apply {
            state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            label = getString(if (on) R.string.stop else R.string.record)
            updateTile()
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated") // The new way does not exist before Android 14.
    override fun onClick() {
        if (VoiceService.state.value != null) return VoiceService.send(this, VoiceService.STOP)
        // Android only allows the microphone to be opened from the screen, and the user should see that it is on.
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(RecordWidget.record(this))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(Intent().setClassName(this, MainActivity.RECORD_NOW).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}

package com.example.tallyup.quick

import android.app.PendingIntent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * Quick Settings tile. Quick Settings can be pulled down over the lock screen; on a secure lock screen Android
 * asks for the PIN, fingerprint or face first ([unlockAndRun]), then this opens the entry screen directly.
 */
class QuickTileService : TileService() {
    override fun onStartListening() {
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            label = "Quick expense"
            updateTile()
        }
    }

    override fun onClick() {
        if (isLocked) unlockAndRun { launch() } else launch()
    }

    @Suppress("DEPRECATION")
    private fun launch() {
        val intent = QuickExpenseActivity.intent(this, income = false)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 11, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        } else {
            startActivityAndCollapse(intent)
        }
    }
}

package com.clipvault.app.service

import android.content.Intent
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.clipvault.app.features.quickaccess.CaptureActivity
import com.clipvault.app.features.quickaccess.TileLogic

/**
 * Quick Settings action tile that launches [CaptureActivity] to read and save
 * the current clipboard text in one tap.
 */
class ClipTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        val intent = Intent(this, CaptureActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        TileLogic.launchFromTile(this, intent)
    }
}


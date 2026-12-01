package com.clipvault.app.features.quickaccess

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.TileService

/**
 * Shared execution helpers for Quick Settings action tiles.
 */
object TileLogic {

    /**
     * Safely launches an activity from a [TileService], handling API 34+ PendingIntent requirement
     * and locked device authentication before launching.
     */
    @SuppressLint("StartActivityAndCollapseDeprecated")
    fun launchFromTile(
        tileService: TileService,
        intent: Intent,
        requestCode: Int = 0,
    ) {
        val launchBlock = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pendingIntent = PendingIntent.getActivity(
                    tileService,
                    requestCode,
                    intent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                tileService.startActivityAndCollapse(pendingIntent)
            } else {
                @Suppress("DEPRECATION")
                tileService.startActivityAndCollapse(intent)
            }
        }

        if (tileService.isLocked) {
            tileService.unlockAndRun(launchBlock)
        } else {
            launchBlock()
        }
    }
}


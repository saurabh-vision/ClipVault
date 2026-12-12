package com.clipvault.app.features.quickaccess

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.saurabhvision.clipvault.R
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manages the optional ongoing "Save copied text" notification for Mode 2 capture
 * when ClipVault Keyboard is not the active IME.
 */
@Singleton
class CaptureNotificationHelper @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val notificationManager: NotificationManager?
        get() = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager

    fun syncNotification(enabled: Boolean) {
        if (enabled) {
            showOngoingNotification()
        } else {
            cancelOngoingNotification()
        }
    }

    fun showOngoingNotification() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val manager = notificationManager ?: return
        ensureChannel(manager)

        val captureIntent = Intent(context, CaptureActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            REQUEST_CODE_CAPTURE,
            captureIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_qs_clip)
            .setContentTitle(context.getString(R.string.notif_quick_save_title))
            .setContentText(context.getString(R.string.notif_quick_save_text))
            .setContentIntent(pendingIntent)
            .addAction(
                R.drawable.ic_qs_clip,
                context.getString(R.string.notif_quick_save_action),
                pendingIntent,
            )
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        try {
            manager.notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // Permission revoked concurrently; fail closed
        }
    }

    fun cancelOngoingNotification() {
        notificationManager?.cancel(NOTIFICATION_ID)
    }

    private fun ensureChannel(manager: NotificationManager) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.notif_quick_save_channel),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
    }

    companion object {
        private const val CHANNEL_ID = "clipvault_quick_save"
        private const val NOTIFICATION_ID = 4102
        private const val REQUEST_CODE_CAPTURE = 4103
    }
}

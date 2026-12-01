package com.clipvault.app.service

import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import com.clipvault.app.features.quickaccess.PinnedClipsWidget

/**
 * Receiver binding [PinnedClipsWidget] to system widget updates.
 */
class PinnedClipsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = PinnedClipsWidget()
}


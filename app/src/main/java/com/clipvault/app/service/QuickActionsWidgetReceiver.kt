package com.clipvault.app.service

import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import com.clipvault.app.features.quickaccess.QuickActionsWidget

/**
 * Receiver binding [QuickActionsWidget] to system widget updates.
 */
class QuickActionsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = QuickActionsWidget()
}


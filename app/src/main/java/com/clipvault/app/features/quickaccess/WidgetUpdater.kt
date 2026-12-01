package com.clipvault.app.features.quickaccess

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.updateAll
import com.clipvault.app.di.ApplicationScope
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Triggers debounced background updates of home-screen widgets when clips change.
 *
 * Rules:
 * - Debounces updates by ~2 seconds.
 * - Skips updates when no widget instances are placed.
 * - Swallows any background widget update exceptions safely.
 */
@Singleton
class WidgetUpdater @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:ApplicationScope private val scope: CoroutineScope,
) {
    private var updateJob: Job? = null

    fun triggerDebouncedUpdate(debounceMs: Long = DEBOUNCE_MS) {
        updateJob?.cancel()
        updateJob = scope.launch {
            delay(debounceMs)
            try {
                val manager = GlanceAppWidgetManager(context)
                val glanceIds = manager.getGlanceIds(PinnedClipsWidget::class.java)
                if (glanceIds.isNotEmpty()) {
                    PinnedClipsWidget().updateAll(context)
                }
            } catch (_: Exception) {
                // Safely ignored
            }
        }
    }

    companion object {
        const val DEBOUNCE_MS = 2000L
    }
}


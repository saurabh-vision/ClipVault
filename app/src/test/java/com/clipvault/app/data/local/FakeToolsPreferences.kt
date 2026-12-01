package com.clipvault.app.data.local

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * In-memory fake implementation of [ToolsPreferences] for fast unit testing.
 */
class FakeToolsPreferences(
    initial: ToolsSettings = ToolsSettings(),
) : ToolsPreferences {

    private val state = MutableStateFlow(initial)

    override val toolsSettingsFlow: Flow<ToolsSettings> = state.asStateFlow()

    override suspend fun setShowActionButton(show: Boolean) {
        state.update { it.copy(showActionButton = show) }
    }

    override suspend fun setStripTrackingOnOpen(strip: Boolean) {
        state.update { it.copy(stripTrackingOnOpen = strip) }
    }

    override suspend fun setWarnLookalikeLinks(warn: Boolean) {
        state.update { it.copy(warnLookalikeLinks = warn) }
    }
}


package com.clipvault.app.data.local

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * In-memory fake implementation of [ScanPreferences] for unit testing.
 */
class FakeScanPreferences(
    initial: ScanSettings = ScanSettings(),
) : ScanPreferences {

    private val state = MutableStateFlow(initial)

    override val scanSettingsFlow: Flow<ScanSettings> = state.asStateFlow()

    override suspend fun setOcrLanguage(language: String) {
        state.update { it.copy(ocrLanguage = language) }
    }

    override suspend fun setEnhanceContrast(enhance: Boolean) {
        state.update { it.copy(enhanceContrast = enhance) }
    }

    override suspend fun setCopyOcrResultAutomatically(autoCopy: Boolean) {
        state.update { it.copy(copyOcrResultAutomatically = autoCopy) }
    }

    override suspend fun setWidgetClipCount(count: Int) {
        state.update { it.copy(widgetClipCount = count) }
    }

    override suspend fun setWidgetIncludeFavorites(include: Boolean) {
        state.update { it.copy(widgetIncludeFavorites = include) }
    }

    override suspend fun setWidgetShowText(show: Boolean) {
        state.update { it.copy(widgetShowText = show) }
    }
}


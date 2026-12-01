package com.clipvault.app.data.local

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanPreferencesTest {

    @Test
    fun defaultSettings_haveExpectedValues() {
        val prefs = FakeScanPreferences()
        val defaults = ScanSettings()

        assertEquals("eng", defaults.ocrLanguage)
        assertTrue(defaults.enhanceContrast)
        assertFalse(defaults.copyOcrResultAutomatically)
        assertEquals(5, defaults.widgetClipCount)
        assertFalse(defaults.widgetIncludeFavorites)
        assertTrue(defaults.widgetShowText)
    }

    @Test
    fun updatePreferences_updatesFlowState() {
        runTest {
        val prefs = FakeScanPreferences()

        prefs.setOcrLanguage("hin")
        prefs.setEnhanceContrast(false)
        prefs.setCopyOcrResultAutomatically(true)
        prefs.setWidgetClipCount(10)
        prefs.setWidgetIncludeFavorites(true)
        prefs.setWidgetShowText(false)

        val updated = prefs.scanSettingsFlow.first()
        assertEquals("hin", updated.ocrLanguage)
        assertFalse(updated.enhanceContrast)
        assertTrue(updated.copyOcrResultAutomatically)
        assertEquals(10, updated.widgetClipCount)
        assertTrue(updated.widgetIncludeFavorites)
        assertFalse(updated.widgetShowText)
    }
    }
}


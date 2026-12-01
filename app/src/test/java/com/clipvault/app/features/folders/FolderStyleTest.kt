package com.clipvault.app.features.folders

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderStyleTest {

    @Test
    fun presetHexList_containsExactly18CuratedColors() {
        assertEquals(18, FolderColors.PRESET_HEX_LIST.size)
        FolderColors.PRESET_HEX_LIST.forEach { hex ->
            assertTrue("Preset $hex must be valid hex", FolderColors.isValid(hex))
            val normalized = FolderColors.parseAndNormalizeHex(hex)
            assertEquals("Preset $hex must be normalized uppercase #RRGGBB", hex, normalized)
        }
    }

    @Test
    fun parseAndNormalizeHex_3digitHex_expandsTo6DigitUppercase() {
        assertEquals("#FF0000", FolderColors.parseAndNormalizeHex("#f00"))
        assertEquals("#AABBCC", FolderColors.parseAndNormalizeHex("abc"))
        assertEquals("#112233", FolderColors.parseAndNormalizeHex("#123"))
    }

    @Test
    fun parseAndNormalizeHex_6digitHex_normalizesToUppercaseWithHash() {
        assertEquals("#1E88E5", FolderColors.parseAndNormalizeHex("1e88e5"))
        assertEquals("#1E88E5", FolderColors.parseAndNormalizeHex("#1e88e5"))
        assertEquals("#FFFFFF", FolderColors.parseAndNormalizeHex("#ffffff"))
        assertEquals("#000000", FolderColors.parseAndNormalizeHex("#000000"))
    }

    @Test
    fun parseAndNormalizeHex_invalidFormats_returnsNull() {
        assertNull(FolderColors.parseAndNormalizeHex(null))
        assertNull(FolderColors.parseAndNormalizeHex(""))
        assertNull(FolderColors.parseAndNormalizeHex("   "))
        assertNull(FolderColors.parseAndNormalizeHex("#1"))
        assertNull(FolderColors.parseAndNormalizeHex("#12"))
        assertNull(FolderColors.parseAndNormalizeHex("#1234")) // 4-char alpha rejected
        assertNull(FolderColors.parseAndNormalizeHex("#12345"))
        assertNull(FolderColors.parseAndNormalizeHex("#1234567"))
        assertNull(FolderColors.parseAndNormalizeHex("#12345678")) // 8-char alpha rejected
        assertNull(FolderColors.parseAndNormalizeHex("#xyz123"))
    }

    @Test
    fun calculateLuminance_pureWhiteAndBlack_bounds() {
        val whiteLum = FolderColors.calculateLuminance(255, 255, 255)
        val blackLum = FolderColors.calculateLuminance(0, 0, 0)
        assertEquals(1.0, whiteLum, 0.001)
        assertEquals(0.0, blackLum, 0.001)
    }

    @Test
    fun calculateLuminance_perceptualOrdering() {
        val yellowLum = FolderColors.calculateLuminance(255, 255, 0)
        val blueLum = FolderColors.calculateLuminance(0, 0, 255)
        assertTrue("Yellow relative luminance must exceed blue luminance", yellowLum > blueLum)
    }

    @Test
    fun calculateContrastRatio_extremeValues() {
        val maxContrast = FolderColors.calculateContrastRatio(1.0, 0.0)
        assertEquals(21.0, maxContrast, 0.001)

        val minContrast = FolderColors.calculateContrastRatio(0.5, 0.5)
        assertEquals(1.0, minContrast, 0.001)
    }

    @Test
    fun calculateContrastRatio_isSymmetric() {
        val c1 = FolderColors.calculateContrastRatio(0.8, 0.2)
        val c2 = FolderColors.calculateContrastRatio(0.2, 0.8)
        assertEquals(c1, c2, 0.0001)
    }

    @Test
    fun isLightTextPreferred_lightVsDarkBackgrounds() {
        // Dark indigo (#1A237E) -> white text is preferred
        assertTrue(FolderColors.isLightTextPreferred(0x1A, 0x23, 0x7E))
        // Very light yellow (#FFFDE7) -> dark text preferred
        assertFalse(FolderColors.isLightTextPreferred(0xFF, 0xFD, 0xE7))
    }

    @Test
    fun folderIcons_allKeysAreValidAndDistinct() {
        assertEquals(24, FolderIcons.ALL_KEYS.size)
        val distinctKeys = FolderIcons.ALL_KEYS.toSet()
        assertEquals(24, distinctKeys.size)
        FolderIcons.ALL_KEYS.forEach { key ->
            assertTrue("Icon key $key must be valid", FolderIcons.isValid(key))
            assertNotNull("Icon key $key must resolve to non-null ImageVector", FolderIcons.resolveIcon(key))
        }
    }

    @Test
    fun folderIcons_unrecognizedKey_fallsBackToDefault() {
        assertFalse(FolderIcons.isValid("unknown_key_xyz"))
        val fallbackIcon = FolderIcons.resolveIcon("unknown_key_xyz")
        val defaultIcon = FolderIcons.resolveIcon(FolderIcons.DEFAULT_KEY)
        assertEquals(defaultIcon, fallbackIcon)
    }
}


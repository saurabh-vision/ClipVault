package com.clipvault.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.clipvault.app.data.local.entity.ClipType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min

class ThemeColorMappingTest {

    @Test
    fun accentFor_mapsEveryClipTypeInLightAndDarkWithAaContrast() {
        for (palette in listOf(LightClipVaultColors, DarkClipVaultColors)) {
            for (type in ClipType.entries) {
                val (bg, fg) = palette.accentFor(type)
                val ratio = contrastRatio(bg, fg)
                assertTrue(
                    "Contrast ratio $ratio < 4.5 for $type",
                    ratio >= 4.5,
                )
            }
        }
    }

    @Test
    fun semanticColors_meetAaContrast() {
        for (palette in listOf(LightClipVaultColors, DarkClipVaultColors)) {
            assertTrue(contrastRatio(palette.success, palette.onSuccess) >= 4.5)
            assertTrue(contrastRatio(palette.warning, palette.onWarning) >= 4.5)
            assertTrue(contrastRatio(palette.danger, palette.onDanger) >= 4.5)
            assertTrue(contrastRatio(palette.info, palette.onInfo) >= 4.5)
        }
    }

    @Test
    fun spacingAndElevationTokens_matchDesignScale() {
        val spacing = Spacing()
        assertEquals(4.dp, spacing.xs)
        assertEquals(8.dp, spacing.sm)
        assertEquals(12.dp, spacing.smMd)
        assertEquals(16.dp, spacing.md)
        assertEquals(24.dp, spacing.lg)

        val elevation = Elevation()
        assertEquals(0.dp, elevation.none)
        assertEquals(1.dp, elevation.low)
        assertEquals(3.dp, elevation.medium)
        assertEquals(6.dp, elevation.high)
    }

    private fun contrastRatio(a: Color, b: Color): Double {
        val l1 = a.luminance().toDouble()
        val l2 = b.luminance().toDouble()
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }
}

package com.clipvault.app.features.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EnglishQwertyLayoutTest {

    @Test
    fun `default layout has 4 rows for letters and symbols layers`() {
        val layout = EnglishQwertyLayout.createLayout(KeyboardInputContext())
        assertEquals("English (US)", layout.languageName)
        assertEquals("en_US", layout.languageCode)

        // Letters layer
        assertEquals(4, layout.lettersLayer.rows.size)
        assertEquals(10, layout.lettersLayer.rows[0].keys.size)
        assertEquals("q", layout.lettersLayer.rows[0].keys[0].output)
        assertEquals(9, layout.lettersLayer.rows[1].keys.size)
        assertEquals("a", layout.lettersLayer.rows[1].keys[0].output)
        assertEquals(9, layout.lettersLayer.rows[2].keys.size)
        assertEquals(KeyType.SHIFT, layout.lettersLayer.rows[2].keys[0].type)
        assertEquals(KeyType.BACKSPACE, layout.lettersLayer.rows[2].keys.last().type)

        // Bottom row
        val bottomRow = layout.lettersLayer.rows[3]
        assertTrue(bottomRow.keys.any { it.type == KeyType.LAYER_SWITCH })
        assertTrue(bottomRow.keys.any { it.type == KeyType.SPACE })
        assertTrue(bottomRow.keys.any { it.type == KeyType.ENTER })

        // Optional Number row
        val layoutWithNumberRow = EnglishQwertyLayout.createLayout(
            inputContext = KeyboardInputContext(),
            includeNumberRow = true,
        )
        assertNotNull(layoutWithNumberRow.numberRow)
        assertEquals(10, layoutWithNumberRow.numberRow?.keys?.size)
    }

    @Test
    fun `email field adds at symbol to bottom row`() {
        val layout = EnglishQwertyLayout.createLayout(KeyboardInputContext(isEmailField = true))
        val bottomRow = layout.lettersLayer.rows[3]
        assertTrue(bottomRow.keys.any { it.output == "@" })
    }

    @Test
    fun `uri field adds slash and dot com to bottom row`() {
        val layout = EnglishQwertyLayout.createLayout(KeyboardInputContext(isUriField = true))
        val bottomRow = layout.lettersLayer.rows[3]
        assertTrue(bottomRow.keys.any { it.output == "/" })
        assertTrue(bottomRow.keys.any { it.output == ".com" })
    }

    @Test
    fun `phone field provides phone layout`() {
        val layout = EnglishQwertyLayout.createLayout(KeyboardInputContext(isPhoneField = true))
        assertNotNull(layout.phoneLayer)
        val phoneLayer = layout.phoneLayer!!
        assertEquals(4, phoneLayer.rows.size)
        assertEquals("1", phoneLayer.rows[0].keys[0].output)
        assertEquals("2", phoneLayer.rows[0].keys[1].output)
        assertEquals("3", phoneLayer.rows[0].keys[2].output)
    }

    @Test
    fun `vowels and punctuation contain alternates`() {
        val layout = EnglishQwertyLayout.createLayout(KeyboardInputContext())
        val aKey = layout.lettersLayer.rows[1].keys.first { it.output == "a" }
        assertTrue(aKey.longPressAlternates.contains("á"))
        assertTrue(aKey.longPressAlternates.contains("à"))

        val eKey = layout.lettersLayer.rows[0].keys.first { it.output == "e" }
        assertTrue(eKey.longPressAlternates.contains("é"))
        assertTrue(eKey.longPressAlternates.contains("è"))
    }
}


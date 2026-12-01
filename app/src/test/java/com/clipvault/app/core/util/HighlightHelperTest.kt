package com.clipvault.app.core.util

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HighlightHelperTest {

    private val highlightColor = Color.Yellow
    private val textColor = Color.Black

    @Test
    fun highlight_singleOccurrence_addsStyle() {
        val text = "The quick brown fox"
        val annotated = HighlightHelper.highlight(
            text = text,
            terms = listOf("brown"),
            highlightColor = highlightColor,
            textColor = textColor,
        )

        assertEquals(text, annotated.text)
        val styles = annotated.spanStyles
        assertEquals(1, styles.size)
        assertEquals(10, styles.first().start)
        assertEquals(15, styles.first().end)
        assertEquals(highlightColor, styles.first().item.background)
        assertEquals(FontWeight.SemiBold, styles.first().item.fontWeight)
    }

    @Test
    fun highlight_caseInsensitiveMatch() {
        val text = "Kotlin is fun, kotlin rocks"
        val annotated = HighlightHelper.highlight(
            text = text,
            terms = listOf("KOTLIN"),
            highlightColor = highlightColor,
        )

        val styles = annotated.spanStyles
        assertEquals(2, styles.size)
        assertEquals(0, styles[0].start)
        assertEquals(6, styles[0].end)
        assertEquals(15, styles[1].start)
        assertEquals(21, styles[1].end)
    }

    @Test
    fun highlight_overlappingRanges_merged() {
        val text = "banana"
        // "ana" occurs at 1..4 and 3..6. These overlap, so should merge into 1..6.
        val annotated = HighlightHelper.highlight(
            text = text,
            terms = listOf("ana"),
            highlightColor = highlightColor,
        )

        val styles = annotated.spanStyles
        assertEquals(1, styles.size)
        assertEquals(1, styles.first().start)
        assertEquals(6, styles.first().end)
    }

    @Test
    fun highlight_emptyTermsOrEmptyText_returnsPlainAnnotatedString() {
        val emptyTerms = HighlightHelper.highlight("Sample", emptyList(), highlightColor)
        assertTrue(emptyTerms.spanStyles.isEmpty())

        val emptyText = HighlightHelper.highlight("", listOf("word"), highlightColor)
        assertTrue(emptyText.spanStyles.isEmpty())
        assertEquals("", emptyText.text)
    }
}


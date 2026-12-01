package com.clipvault.app.core.util

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight

/**
 * Pure utility for highlighting matched search terms within content strings.
 */
object HighlightHelper {

    /**
     * Highlights all case-insensitive occurrences of [terms] in [text].
     * Merges overlapping or contiguous matching spans into unified styles.
     */
    fun highlight(
        text: String,
        terms: List<String>,
        highlightColor: Color,
        textColor: Color = Color.Unspecified,
    ): AnnotatedString {
        if (terms.isEmpty() || text.isEmpty()) {
            return AnnotatedString(text)
        }

        val ranges = mutableListOf<IntRange>()
        val lowerText = text.lowercase()

        for (term in terms) {
            val lowerTerm = term.lowercase()
            if (lowerTerm.isEmpty()) continue

            var startIndex = 0
            while (startIndex < lowerText.length) {
                val index = lowerText.indexOf(lowerTerm, startIndex)
                if (index < 0) break
                ranges.add(index until (index + lowerTerm.length))
                startIndex = index + 1
            }
        }

        if (ranges.isEmpty()) {
            return AnnotatedString(text)
        }

        val mergedRanges = mergeRanges(ranges)

        return buildAnnotatedString {
            append(text)
            for (range in mergedRanges) {
                addStyle(
                    style = SpanStyle(
                        background = highlightColor,
                        color = textColor,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    start = range.first,
                    end = range.last + 1,
                )
            }
        }
    }

    private fun mergeRanges(ranges: List<IntRange>): List<IntRange> {
        val sorted = ranges.sortedBy { it.first }
        val merged = mutableListOf<IntRange>()

        for (range in sorted) {
            if (merged.isEmpty()) {
                merged.add(range)
            } else {
                val last = merged.last()
                if (range.first <= last.last + 1) {
                    merged[merged.size - 1] = last.first..maxOf(last.last, range.last)
                } else {
                    merged.add(range)
                }
            }
        }

        return merged
    }
}


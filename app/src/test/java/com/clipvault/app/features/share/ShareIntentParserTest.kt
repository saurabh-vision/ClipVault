package com.clipvault.app.features.share

import android.content.Intent
import com.clipvault.app.data.local.entity.ClipSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareIntentParserTest {

    private data class FakeShareIntentData(
        override val action: String? = Intent.ACTION_SEND,
        override val type: String? = "text/plain",
        override val textExtra: CharSequence? = null,
        override val processTextExtra: CharSequence? = null,
        override val hasStreamExtra: Boolean = false,
    ) : ShareIntentData

    @Test
    fun parse_actionSendWithValidText_returnsTextParsedShare() {
        val data = FakeShareIntentData(
            action = Intent.ACTION_SEND,
            type = "text/plain",
            textExtra = "Hello world from share sheet",
        )
        val result = ShareIntentParser.parse(data)
        assertTrue(result is ParsedShare.Text)
        val textResult = result as ParsedShare.Text
        assertEquals("Hello world from share sheet", textResult.content)
        assertEquals(ClipSource.SHARE, textResult.origin)
    }

    @Test
    fun parse_actionSendBlankOrEmptyText_returnsEmpty() {
        val emptyData = FakeShareIntentData(
            action = Intent.ACTION_SEND,
            type = "text/plain",
            textExtra = "",
        )
        assertEquals(ParsedShare.Empty, ShareIntentParser.parse(emptyData))

        val blankData = FakeShareIntentData(
            action = Intent.ACTION_SEND,
            type = "text/plain",
            textExtra = "   \n\t  ",
        )
        assertEquals(ParsedShare.Empty, ShareIntentParser.parse(blankData))

        val nullData = FakeShareIntentData(
            action = Intent.ACTION_SEND,
            type = "text/plain",
            textExtra = null,
        )
        assertEquals(ParsedShare.Empty, ShareIntentParser.parse(nullData))
    }

    @Test
    fun parse_actionSendNonTextMimeType_returnsUnsupportedNonText() {
        val pngData = FakeShareIntentData(
            action = Intent.ACTION_SEND,
            type = "image/png",
            textExtra = "Some caption",
        )
        val result = ShareIntentParser.parse(pngData)
        assertEquals(ParsedShare.Unsupported(UnsupportedReason.NON_TEXT_MIME_TYPE), result)

        val pdfData = FakeShareIntentData(
            action = Intent.ACTION_SEND,
            type = "application/pdf",
            textExtra = "PDF description",
        )
        assertEquals(ParsedShare.Unsupported(UnsupportedReason.NON_TEXT_MIME_TYPE), ShareIntentParser.parse(pdfData))
    }

    @Test
    fun parse_actionSendWildcardMimeType_allowedForText() {
        val wildcardData = FakeShareIntentData(
            action = Intent.ACTION_SEND,
            type = "*/*",
            textExtra = "Shared text with wildcard type",
        )
        val result = ShareIntentParser.parse(wildcardData)
        assertTrue(result is ParsedShare.Text)
        assertEquals("Shared text with wildcard type", (result as ParsedShare.Text).content)
    }

    @Test
    fun parse_actionSendStreamExtraWithoutText_returnsUnsupportedNonText() {
        val streamData = FakeShareIntentData(
            action = Intent.ACTION_SEND,
            type = "text/plain",
            textExtra = null,
            hasStreamExtra = true,
        )
        val result = ShareIntentParser.parse(streamData)
        assertEquals(ParsedShare.Unsupported(UnsupportedReason.NON_TEXT_MIME_TYPE), result)
    }

    @Test
    fun parse_actionProcessTextValid_returnsProcessTextParsedShare() {
        val data = FakeShareIntentData(
            action = Intent.ACTION_PROCESS_TEXT,
            processTextExtra = "Selected text from browser",
        )
        val result = ShareIntentParser.parse(data)
        assertTrue(result is ParsedShare.Text)
        val textResult = result as ParsedShare.Text
        assertEquals("Selected text from browser", textResult.content)
        assertEquals(ClipSource.PROCESS_TEXT, textResult.origin)
    }

    @Test
    fun parse_actionProcessTextEmptyOrBlank_returnsEmpty() {
        val emptyData = FakeShareIntentData(
            action = Intent.ACTION_PROCESS_TEXT,
            processTextExtra = "",
        )
        assertEquals(ParsedShare.Empty, ShareIntentParser.parse(emptyData))

        val blankData = FakeShareIntentData(
            action = Intent.ACTION_PROCESS_TEXT,
            processTextExtra = "   ",
        )
        assertEquals(ParsedShare.Empty, ShareIntentParser.parse(blankData))

        val nullData = FakeShareIntentData(
            action = Intent.ACTION_PROCESS_TEXT,
            processTextExtra = null,
        )
        assertEquals(ParsedShare.Empty, ShareIntentParser.parse(nullData))
    }

    @Test
    fun parse_unsupportedActionOrNullAction_returnsUnsupportedAction() {
        val viewAction = FakeShareIntentData(
            action = "android.intent.action.VIEW",
            textExtra = "https://example.com",
        )
        assertEquals(ParsedShare.Unsupported(UnsupportedReason.UNSUPPORTED_ACTION), ShareIntentParser.parse(viewAction))

        val nullAction = FakeShareIntentData(
            action = null,
            textExtra = "Some text",
        )
        assertEquals(ParsedShare.Unsupported(UnsupportedReason.UNSUPPORTED_ACTION), ShareIntentParser.parse(nullAction))
    }

    @Test
    fun parse_oversizedContent_capsAtMaxShareLength() {
        val hugeString = "A".repeat(ShareIntentParser.MAX_SHARE_LENGTH + 500)
        val data = FakeShareIntentData(
            action = Intent.ACTION_SEND,
            type = "text/plain",
            textExtra = hugeString,
        )
        val result = ShareIntentParser.parse(data)
        assertTrue(result is ParsedShare.Text)
        val textResult = result as ParsedShare.Text
        assertEquals(ShareIntentParser.MAX_SHARE_LENGTH, textResult.content.length)
        assertEquals("A".repeat(ShareIntentParser.MAX_SHARE_LENGTH), textResult.content)
    }

    @Test
    fun parse_processTextOversizedContent_capsAtMaxShareLength() {
        val hugeString = "B".repeat(ShareIntentParser.MAX_SHARE_LENGTH + 100)
        val data = FakeShareIntentData(
            action = Intent.ACTION_PROCESS_TEXT,
            processTextExtra = hugeString,
        )
        val result = ShareIntentParser.parse(data)
        assertTrue(result is ParsedShare.Text)
        val textResult = result as ParsedShare.Text
        assertEquals(ShareIntentParser.MAX_SHARE_LENGTH, textResult.content.length)
    }
}


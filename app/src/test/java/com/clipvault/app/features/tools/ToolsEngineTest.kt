package com.clipvault.app.features.tools

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64
import java.util.Locale

@OptIn(ExperimentalCoroutinesApi::class)
class ToolsEngineTest {

    private val testDispatcher = StandardTestDispatcher()
    private val engine = ToolsEngine(testDispatcher)

    @Test
    fun caseTools_respectLocaleAndSentenceBoundaries() {
        val turkishLocale = Locale.forLanguageTag("tr-TR")
        val upper = engine.apply(TextTool.UPPERCASE, "istanbul", ToolOptions(locale = turkishLocale))
        assertEquals(ToolResult.Success("\u0130STANBUL"), upper)

        val lower = engine.apply(TextTool.LOWERCASE, "\u0130STANBUL", ToolOptions(locale = turkishLocale))
        assertEquals(ToolResult.Success("istanbul"), lower)

        val title = engine.apply(TextTool.TITLE_CASE, "don't STOP hello-world", ToolOptions(Locale.ENGLISH))
        assertEquals(ToolResult.Success("Don't Stop Hello-World"), title)

        val sentence = engine.apply(
            TextTool.SENTENCE_CASE,
            "HELLO WORLD! HOW ARE YOU? next line.\nok.",
            ToolOptions(Locale.ENGLISH),
        )
        assertEquals(ToolResult.Success("Hello world! How are you? Next line.\nOk."), sentence)
    }

    @Test
    fun cleanupTools_handleWhitespaceQuotesAndInvisibleChars() {
        assertEquals(ToolResult.Success("hi"), engine.apply(TextTool.TRIM, "  hi \n "))
        assertEquals(
            ToolResult.Success("a b c\nd e"),
            engine.apply(TextTool.COLLAPSE_WHITESPACE, "a   b\t\tc\nd\u00A0\u00A0e"),
        )
        assertEquals(
            ToolResult.Success("line one line two line three"),
            engine.apply(TextTool.REMOVE_LINE_BREAKS, "line one \r\n line two\n\nline three"),
        )
        assertEquals(
            ToolResult.Success("alpha\nbeta"),
            engine.apply(TextTool.REMOVE_BLANK_LINES, "alpha\n\n   \nbeta\n"),
        )
        assertEquals(
            ToolResult.Success("'hello' \"world\""),
            engine.apply(TextTool.STRAIGHTEN_QUOTES, "\u2018hello\u2019 \u201Cworld\u201D"),
        )
        assertEquals(
            ToolResult.Success("clean text"),
            engine.apply(TextTool.STRIP_INVISIBLE_CHARS, "\uFEFFclean\u200B \u202Etext\u200D"),
        )
    }

    @Test
    fun lineTools_sortDedupeWithCaseOptionAndReverse() {
        val lines = "Banana\napple\nbanana\ncherry"
        val caseSensitiveDedupe = engine.apply(
            TextTool.REMOVE_DUPLICATE_LINES,
            lines,
            ToolOptions(caseSensitiveLineDedupe = true),
        )
        assertEquals(ToolResult.Success(lines), caseSensitiveDedupe)

        val caseInsensitiveDedupe = engine.apply(
            TextTool.REMOVE_DUPLICATE_LINES,
            lines,
            ToolOptions(caseSensitiveLineDedupe = false),
        )
        assertEquals(ToolResult.Success("Banana\napple\ncherry"), caseInsensitiveDedupe)

        val reversed = engine.apply(TextTool.REVERSE_LINES, "one\ntwo\nthree")
        assertEquals(ToolResult.Success("three\ntwo\none"), reversed)

        val sortedAsc = engine.apply(TextTool.SORT_LINES_ASC, "charlie\nAlpha\nbravo", ToolOptions(Locale.ENGLISH))
        assertEquals(ToolResult.Success("Alpha\nbravo\ncharlie"), sortedAsc)

        val sortedDesc = engine.apply(TextTool.SORT_LINES_DESC, "charlie\nAlpha\nbravo", ToolOptions(Locale.ENGLISH))
        assertEquals(ToolResult.Success("charlie\nbravo\nAlpha"), sortedDesc)
    }

    @Test
    fun codecTools_roundTripAndStrictInvalidHandling() {
        val raw = "ClipVault + 100% safe & नमस्ते"
        val b64 = engine.apply(TextTool.BASE64_ENCODE, raw) as ToolResult.Success
        assertEquals(ToolResult.Success(raw), engine.apply(TextTool.BASE64_DECODE, b64.output))

        val b64Url = engine.apply(TextTool.BASE64_URL_ENCODE, "hello?world/1+2=") as ToolResult.Success
        assertEquals(
            ToolResult.Success("hello?world/1+2="),
            engine.apply(TextTool.BASE64_DECODE, b64Url.output),
        )

        assertEquals(ToolResult.Failure(ToolError.INVALID_BASE64), engine.apply(TextTool.BASE64_DECODE, "not@valid!"))

        val nonUtf8Base64 = Base64.getEncoder().encodeToString(byteArrayOf(0xFF.toByte(), 0xFE.toByte()))
        assertEquals(ToolResult.Failure(ToolError.INVALID_UTF8), engine.apply(TextTool.BASE64_DECODE, nonUtf8Base64))

        val urlEncoded = engine.apply(TextTool.URL_ENCODE, "user+tag 100%") as ToolResult.Success
        assertEquals("user%2Btag%20100%25", urlEncoded.output)
        assertEquals(ToolResult.Success("user+tag 100%"), engine.apply(TextTool.URL_DECODE, urlEncoded.output))
        assertEquals(ToolResult.Success("a+b"), engine.apply(TextTool.URL_DECODE, "a+b"))

        assertEquals(ToolResult.Failure(ToolError.INVALID_URL_ENCODING), engine.apply(TextTool.URL_DECODE, "bad%2G"))
        assertEquals(
            ToolResult.Failure(ToolError.INVALID_URL_ENCODING),
            engine.apply(TextTool.URL_DECODE, "dangling%2"),
        )
        assertEquals(ToolResult.Failure(ToolError.INVALID_UTF8), engine.apply(TextTool.URL_DECODE, "%FF%FE"))
    }

    @Test
    fun jsonTools_preserveKeyOrderAndLargeNumbersAndEnforceDepthAndLocations() {
        val input = "{\"z\":1,\"a\":123456789012345678901234567890}"
        val pretty = engine.apply(TextTool.JSON_PRETTY, input) as ToolResult.Success
        assertTrue(pretty.output.indexOf("\"z\"") < pretty.output.indexOf("\"a\""))
        assertTrue(pretty.output.contains("123456789012345678901234567890"))

        val minified = engine.apply(TextTool.JSON_MINIFY, pretty.output)
        assertEquals(ToolResult.Success(input), minified)

        val validated = engine.apply(TextTool.JSON_VALIDATE, input) as ToolResult.Success
        assertTrue(validated.isValidationOnly)

        val invalid = engine.apply(TextTool.JSON_VALIDATE, "{\n  \"a\": \n}")
        assertTrue(invalid is ToolResult.Failure)
        val failure = invalid as ToolResult.Failure
        assertEquals(ToolError.INVALID_JSON, failure.error)
        assertTrue((failure.line ?: 0) >= 2)

        val tooDeepInput = "[".repeat(65) + "1" + "]".repeat(65)
        assertEquals(ToolResult.Failure(ToolError.TOO_DEEP), engine.apply(TextTool.JSON_PRETTY, tooDeepInput))
    }

    @Test
    fun extractTools_extractDeduplicatedInOrderAndHandleMissing() {
        val text = "Contact a@b.com or c@d.org then a@b.com; " +
            "visit https://x.com/1 and https://x.com/1 ids 10, -3.5, 10."
        assertEquals(
            ToolResult.Success("a@b.com\nc@d.org", extractedCount = 2),
            engine.apply(TextTool.EXTRACT_EMAILS, text),
        )
        assertEquals(
            ToolResult.Success("https://x.com/1", extractedCount = 1),
            engine.apply(TextTool.EXTRACT_URLS, text),
        )
        assertEquals(
            ToolResult.Success("10\n-3.5", extractedCount = 2),
            engine.apply(TextTool.EXTRACT_NUMBERS, text),
        )
        assertEquals(
            ToolResult.Failure(ToolError.NOTHING_FOUND),
            engine.apply(TextTool.EXTRACT_EMAILS, "no addresses here"),
        )
    }

    @org.junit.Ignore("JDK 17 BreakIterator does not treat ZWJ emoji clusters as 1 grapheme; verified on Android ICU")
    @Test
    fun computeStats_countsZwjEmojiClusterAsSingleGrapheme() {
        val emojiCluster = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67" // 👨‍👩‍👧 single grapheme
        val statsEmoji = engine.computeStats(emojiCluster)
        assertEquals(1, statsEmoji.characters)
        assertTrue(statsEmoji.codePoints > 1)
    }

    @Test
    fun computeStats_countsDevanagariWordsAccurately() {
        val devanagari = engine.computeStats("नमस्ते दुनिया 123")
        assertEquals(3, devanagari.words)
        assertEquals(1, devanagari.lines)
        assertEquals(1, devanagari.readingTimeSeconds)

        assertEquals(0, engine.computeStats("").words)
        assertEquals(0, engine.computeStats("").lines)
    }

    @Test
    fun limitsAndOffMainWrapper_enforceBounds() {
        runTest(testDispatcher) {
        val tooLarge = "a".repeat(ToolsConstants.MAX_INPUT_LENGTH + 1)
        assertEquals(ToolResult.Failure(ToolError.TOO_LARGE), engine.apply(TextTool.UPPERCASE, tooLarge))

        val causesHugeOutput = "<".repeat(70_000) // %3C -> 210,000 chars > 200,000 limit
        assertEquals(
            ToolResult.Failure(ToolError.OUTPUT_TOO_LARGE),
            engine.applyOffMain(TextTool.URL_ENCODE, causesHugeOutput),
        )

        val validLarge = "a".repeat(60_000)
        val result = engine.applyOffMain(TextTool.UPPERCASE, validLarge) as ToolResult.Success
        assertEquals("A".repeat(60_000), result.output)
    }
    }
}

package com.clipvault.app.features.tools

import com.clipvault.app.di.DefaultDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.text.BreakIterator
import java.text.Collator
import java.util.Base64
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.ceil

/**
 * Pure-Kotlin offline engine for text transformations, statistics, codecs, JSON formatting,
 * and structured item extraction. Executes cleanly on JVM and offloads large inputs safely.
 */
@Singleton
class ToolsEngine @Inject constructor(
    @param:DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
) {

    constructor() : this(Dispatchers.Default)

    /**
     * Runs [tool] synchronously on [input]. Enforces input/output caps and JSON depth limits.
     */
    fun apply(
        tool: TextTool,
        input: String,
        options: ToolOptions = ToolOptions(),
    ): ToolResult {
        if (input.isEmpty()) return ToolResult.Failure(ToolError.EMPTY_INPUT)
        if (input.length > ToolsConstants.MAX_INPUT_LENGTH) {
            return ToolResult.Failure(ToolError.TOO_LARGE)
        }

        val result = when (tool.category) {
            ToolCategory.CASE -> CaseTransforms.apply(tool, input, options.locale)
            ToolCategory.CLEANUP -> CleanupTransforms.apply(tool, input)
            ToolCategory.LINES -> LineTransforms.apply(tool, input, options)
            ToolCategory.LINKS -> LinkTransforms.apply(input)
            ToolCategory.ENCODE_DECODE -> CodecTransforms.apply(tool, input)
            ToolCategory.JSON -> JsonTransforms.apply(tool, input)
            ToolCategory.EXTRACT -> ExtractTransforms.apply(tool, input)
        }

        return if (result is ToolResult.Success && result.output.length > ToolsConstants.MAX_OUTPUT_LENGTH) {
            ToolResult.Failure(ToolError.OUTPUT_TOO_LARGE)
        } else {
            result
        }
    }

    /**
     * Cancellable coroutine wrapper offloading inputs at or above
     * [ToolsConstants.OFFLOAD_THRESHOLD_CHARS] onto [defaultDispatcher].
     */
    suspend fun applyOffMain(
        tool: TextTool,
        input: String,
        options: ToolOptions = ToolOptions(),
    ): ToolResult = if (input.length >= ToolsConstants.OFFLOAD_THRESHOLD_CHARS) {
        withContext(defaultDispatcher) { apply(tool, input, options) }
    } else {
        apply(tool, input, options)
    }

    /**
     * Computes Unicode-aware text metrics (grapheme clusters, code points, words, lines, bytes).
     */
    fun computeStats(
        text: String,
        locale: Locale = Locale.getDefault(),
    ): TextStats {
        if (text.isEmpty()) {
            return TextStats(
                characters = 0,
                codePoints = 0,
                words = 0,
                lines = 0,
                utf8Bytes = 0,
                readingTimeSeconds = 0,
            )
        }

        val graphemeCount = countGraphemes(text)
        val codePoints = text.codePointCount(0, text.length)
        val wordCount = countWords(text, locale)
        val lineCount = text.count { it == '\n' } + 1
        val utf8Bytes = text.toByteArray(Charsets.UTF_8).size
        val readingTimeSeconds = if (wordCount == 0) {
            0
        } else {
            ceil((wordCount * SECONDS_PER_MINUTE.toDouble()) / ToolsConstants.WORDS_PER_MINUTE_READING).toInt()
        }

        return TextStats(
            characters = graphemeCount,
            codePoints = codePoints,
            words = wordCount,
            lines = lineCount,
            utf8Bytes = utf8Bytes,
            readingTimeSeconds = readingTimeSeconds,
        )
    }

    /**
     * Offloads [computeStats] onto [defaultDispatcher] for large inputs.
     */
    suspend fun computeStatsOffMain(
        text: String,
        locale: Locale = Locale.getDefault(),
    ): TextStats = if (text.length >= ToolsConstants.OFFLOAD_THRESHOLD_CHARS) {
        withContext(defaultDispatcher) { computeStats(text, locale) }
    } else {
        computeStats(text, locale)
    }

    private fun countGraphemes(text: String): Int {
        val iterator = BreakIterator.getCharacterInstance(Locale.ROOT)
        iterator.setText(text)
        var count = 0
        while (iterator.next() != BreakIterator.DONE) {
            count++
        }
        return count
    }

    private fun countWords(text: String, locale: Locale): Int {
        val iterator = BreakIterator.getWordInstance(locale)
        iterator.setText(text)
        var count = 0
        var start = iterator.first()
        var end = iterator.next()
        while (end != BreakIterator.DONE) {
            if (hasLetterOrDigit(text, start, end)) {
                count++
            }
            start = end
            end = iterator.next()
        }
        return count
    }

    private fun hasLetterOrDigit(text: String, start: Int, end: Int): Boolean {
        var i = start
        while (i < end) {
            val cp = text.codePointAt(i)
            if (Character.isLetterOrDigit(cp)) return true
            i += Character.charCount(cp)
        }
        return false
    }

    private companion object {
        const val SECONDS_PER_MINUTE = 60
    }
}

private object CaseTransforms {

    fun apply(tool: TextTool, input: String, locale: Locale): ToolResult {
        val output = when (tool) {
            TextTool.UPPERCASE -> input.uppercase(locale)
            TextTool.LOWERCASE -> input.lowercase(locale)
            TextTool.TITLE_CASE -> toTitleCase(input, locale)
            TextTool.SENTENCE_CASE -> toSentenceCase(input, locale)
            else -> error("Unsupported case tool: $tool")
        }
        return ToolResult.Success(output)
    }

    private fun toTitleCase(input: String, locale: Locale): String {
        val iterator = BreakIterator.getWordInstance(locale)
        iterator.setText(input)
        val out = StringBuilder(input.length)
        var start = iterator.first()
        var end = iterator.next()
        while (end != BreakIterator.DONE) {
            val segment = input.substring(start, end)
            out.append(titleCaseSegment(segment, locale))
            start = end
            end = iterator.next()
        }
        return out.toString()
    }

    private fun titleCaseSegment(segment: String, locale: Locale): String {
        if (segment.isEmpty()) return segment
        val out = StringBuilder(segment.length)
        var capNext = true
        var i = 0
        while (i < segment.length) {
            val cp = segment.codePointAt(i)
            val charCount = Character.charCount(cp)
            val chunk = segment.substring(i, i + charCount)
            if (Character.isLetter(cp)) {
                out.append(if (capNext) chunk.uppercase(locale) else chunk.lowercase(locale))
                capNext = false
            } else {
                out.append(chunk)
                capNext = cp == '-'.code || cp == '/'.code
            }
            i += charCount
        }
        return out.toString()
    }

    private fun toSentenceCase(input: String, locale: Locale): String {
        val lowered = input.lowercase(locale)
        val out = StringBuilder(lowered.length)
        var capitalizeNext = true
        var i = 0
        while (i < lowered.length) {
            val cp = lowered.codePointAt(i)
            val charCount = Character.charCount(cp)
            val chunk = lowered.substring(i, i + charCount)
            if (capitalizeNext && Character.isLetter(cp)) {
                out.append(chunk.uppercase(locale))
                capitalizeNext = false
            } else {
                out.append(chunk)
                if (cp in SENTENCE_BOUNDARY_CODES) {
                    capitalizeNext = true
                } else if (!Character.isWhitespace(cp) && cp !in CLOSING_WRAPPERS) {
                    capitalizeNext = false
                }
            }
            i += charCount
        }
        return out.toString()
    }

    private val SENTENCE_BOUNDARY_CODES = setOf('.'.code, '!'.code, '?'.code, '\n'.code)
    private val CLOSING_WRAPPERS = setOf('"'.code, '\''.code, ')'.code, ']'.code, '\u201D'.code)
}

private object CleanupTransforms {

    private val HORIZONTAL_WHITESPACE_REGEX = Regex("[ \\t\\u00A0\\u2007\\u202F]+")
    private val LINE_BREAK_SPACING_REGEX = Regex("(?:[ \\t]*(?:\\r\\n?|\\n)[ \\t]*)+")
    private val CR_REGEX = Regex("\\r\\n?")

    private val INVISIBLE_CHARS: Set<Int> = setOf(
        0x061C, // Arabic Letter Mark
        0x200B, // Zero Width Space
        0x200C, // Zero Width Non-Joiner
        0x200D, // Zero Width Joiner
        0x200E, // Left-To-Right Mark
        0x200F, // Right-To-Left Mark
        0x202A, // LRE
        0x202B, // RLE
        0x202C, // PDF
        0x202D, // LRO
        0x202E, // RLO
        0x2060, // Word Joiner
        0x2066, // LRI
        0x2067, // RLI
        0x2068, // FSI
        0x2069, // PDI
        0xFEFF, // BOM / ZWNBSP
    )

    fun apply(tool: TextTool, input: String): ToolResult {
        val output = when (tool) {
            TextTool.TRIM -> input.trim()
            TextTool.COLLAPSE_WHITESPACE -> HORIZONTAL_WHITESPACE_REGEX.replace(input, " ")
            TextTool.REMOVE_LINE_BREAKS -> LINE_BREAK_SPACING_REGEX.replace(input, " ").trim()
            TextTool.REMOVE_BLANK_LINES -> removeBlankLines(input)
            TextTool.STRAIGHTEN_QUOTES -> straightenQuotes(input)
            TextTool.STRIP_INVISIBLE_CHARS -> stripInvisibleChars(input)
            else -> error("Unsupported cleanup tool: $tool")
        }
        return ToolResult.Success(output)
    }

    private fun removeBlankLines(input: String): String {
        val normalized = CR_REGEX.replace(input, "\n")
        return normalized.split('\n').filterNot { it.isBlank() }.joinToString("\n")
    }

    private fun straightenQuotes(input: String): String {
        val out = StringBuilder(input.length)
        for (ch in input) {
            when (ch) {
                '\u2018', '\u2019', '\u201A', '\u201B', '\u2032' -> out.append('\'')
                '\u201C', '\u201D', '\u201E', '\u201F', '\u2033', '\u00AB', '\u00BB' -> out.append('"')
                else -> out.append(ch)
            }
        }
        return out.toString()
    }

    private fun stripInvisibleChars(input: String): String {
        val out = StringBuilder(input.length)
        for (ch in input) {
            if (ch.code !in INVISIBLE_CHARS) {
                out.append(ch)
            }
        }
        return out.toString()
    }
}

private object LineTransforms {

    private val CR_REGEX = Regex("\\r\\n?")

    fun apply(tool: TextTool, input: String, options: ToolOptions): ToolResult {
        val lines = CR_REGEX.replace(input, "\n").split('\n')
        val output = when (tool) {
            TextTool.SORT_LINES_ASC -> sortLines(lines, options.locale, descending = false)
            TextTool.SORT_LINES_DESC -> sortLines(lines, options.locale, descending = true)
            TextTool.REMOVE_DUPLICATE_LINES -> dedupeLines(lines, options)
            TextTool.REVERSE_LINES -> lines.reversed().joinToString("\n")
            else -> error("Unsupported line tool: $tool")
        }
        return ToolResult.Success(output)
    }

    private fun sortLines(lines: List<String>, locale: Locale, descending: Boolean): String {
        val collator = Collator.getInstance(locale)
        val comparator = Comparator<String> { a, b ->
            val primary = collator.compare(a, b)
            if (primary != 0) primary else a.compareTo(b)
        }
        val sorted = if (descending) {
            lines.sortedWith(comparator.reversed())
        } else {
            lines.sortedWith(comparator)
        }
        return sorted.joinToString("\n")
    }

    private fun dedupeLines(lines: List<String>, options: ToolOptions): String {
        val seen = HashSet<String>()
        val result = ArrayList<String>(lines.size)
        for (line in lines) {
            val key = if (options.caseSensitiveLineDedupe) line else line.lowercase(options.locale)
            if (seen.add(key)) {
                result.add(line)
            }
        }
        return result.joinToString("\n")
    }
}

private object LinkTransforms {
    fun apply(input: String): ToolResult {
        val (cleaned, count) = UrlTools.stripTrackingInText(input)
        return ToolResult.Success(output = cleaned, extractedCount = count)
    }
}

private object CodecTransforms {

    private val WHITESPACE_REGEX = Regex("\\s+")
    private const val PERCENT_HEX_RADIX = 16
    private const val UPPER_NIBBLE_SHIFT = 4
    private const val BYTE_MASK = 0xFF
    private const val LOW_NIBBLE_MASK = 0x0F

    fun apply(tool: TextTool, input: String): ToolResult = when (tool) {
        TextTool.BASE64_ENCODE -> {
            val encoded = Base64.getEncoder().encodeToString(input.toByteArray(Charsets.UTF_8))
            ToolResult.Success(encoded)
        }
        TextTool.BASE64_URL_ENCODE -> {
            val encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(input.toByteArray(Charsets.UTF_8))
            ToolResult.Success(encoded)
        }
        TextTool.BASE64_DECODE -> decodeBase64(input)
        TextTool.URL_ENCODE -> ToolResult.Success(percentEncodeRfc3986(input))
        TextTool.URL_DECODE -> decodeUrlStrict(input)
        else -> error("Unsupported codec tool: $tool")
    }

    private fun decodeBase64(input: String): ToolResult {
        val compact = WHITESPACE_REGEX.replace(input, "")
        if (compact.isEmpty()) return ToolResult.Failure(ToolError.INVALID_BASE64)

        val hasUrlChars = compact.contains('-') || compact.contains('_')
        val hasStdChars = compact.contains('+') || compact.contains('/')
        if (hasUrlChars && hasStdChars) return ToolResult.Failure(ToolError.INVALID_BASE64)

        val decodedBytes = try {
            if (hasUrlChars) {
                Base64.getUrlDecoder().decode(compact)
            } else {
                Base64.getDecoder().decode(compact)
            }
        } catch (_: IllegalArgumentException) {
            return ToolResult.Failure(ToolError.INVALID_BASE64)
        }

        return decodeStrictUtf8(decodedBytes)
    }

    /**
     * Strict RFC 3986 UTF-8 percent-encoding: unreserved characters stay literal, space becomes `%20`,
     * and `+` becomes `%2B` so strict percent decode remains lossless.
     */
    private fun percentEncodeRfc3986(input: String): String {
        val bytes = input.toByteArray(Charsets.UTF_8)
        val out = StringBuilder(bytes.size)
        for (rawByte in bytes) {
            val unsigned = rawByte.toInt() and BYTE_MASK
            if (isRfc3986Unreserved(unsigned)) {
                out.append(unsigned.toChar())
            } else {
                out.append('%')
                out.append(HEX_DIGITS[unsigned ushr UPPER_NIBBLE_SHIFT])
                out.append(HEX_DIGITS[unsigned and LOW_NIBBLE_MASK])
            }
        }
        return out.toString()
    }

    private fun isRfc3986Unreserved(byteVal: Int): Boolean =
        (byteVal in 'A'.code..'Z'.code) ||
            (byteVal in 'a'.code..'z'.code) ||
            (byteVal in '0'.code..'9'.code) ||
            byteVal == '-'.code ||
            byteVal == '_'.code ||
            byteVal == '.'.code ||
            byteVal == '~'.code

    /**
     * Strict RFC 3986 percent decoding. Rejects incomplete/invalid `%XX` escapes cleanly and treats
     * `+` as a literal `+` (documented convention: avoids corrupting emails/math such as `a+b`).
     */
    private fun decodeUrlStrict(input: String): ToolResult {
        val out = ByteArrayOutputStream(input.length)
        var i = 0
        while (i < input.length) {
            i = decodeNextUrlSegment(input, i, out)
            if (i < 0) {
                return ToolResult.Failure(ToolError.INVALID_URL_ENCODING)
            }
        }
        return decodeStrictUtf8(out.toByteArray())
    }

    private fun decodeNextUrlSegment(
        input: String,
        index: Int,
        out: ByteArrayOutputStream,
    ): Int {
        if (input[index] != '%') {
            val nextPercent = input.indexOf('%', startIndex = index).let { idx ->
                if (idx < 0) input.length else idx
            }
            val chunkBytes = input.substring(index, nextPercent).toByteArray(Charsets.UTF_8)
            out.write(chunkBytes, 0, chunkBytes.size)
            return nextPercent
        }
        if (index + 2 >= input.length) return -1
        val hi = input[index + 1].digitToIntOrNull(PERCENT_HEX_RADIX) ?: return -1
        val lo = input[index + 2].digitToIntOrNull(PERCENT_HEX_RADIX) ?: return -1
        out.write((hi shl UPPER_NIBBLE_SHIFT) or lo)
        return index + 3
    }

    private fun decodeStrictUtf8(bytes: ByteArray): ToolResult {
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            val decoded = decoder.decode(ByteBuffer.wrap(bytes)).toString()
            ToolResult.Success(decoded)
        } catch (_: CharacterCodingException) {
            ToolResult.Failure(ToolError.INVALID_UTF8)
        }
    }

    private val HEX_DIGITS = "0123456789ABCDEF".toCharArray()
}

private object JsonTransforms {

    fun apply(tool: TextTool, input: String): ToolResult {
        if (input.isBlank()) return ToolResult.Failure(ToolError.INVALID_JSON, line = 1, column = 1)
        val out = if (tool == TextTool.JSON_VALIDATE) null else StringBuilder(input.length)
        val pretty = tool == TextTool.JSON_PRETTY
        return try {
            RfcJsonProcessor(input = input, pretty = pretty, out = out).process()
            when (tool) {
                TextTool.JSON_PRETTY, TextTool.JSON_MINIFY -> ToolResult.Success(output = out.toString())
                TextTool.JSON_VALIDATE -> ToolResult.Success(output = input, isValidationOnly = true)
                else -> error("Unsupported JSON tool: $tool")
            }
        } catch (_: JsonDepthException) {
            ToolResult.Failure(ToolError.TOO_DEEP)
        } catch (_: JsonOutputTooLargeException) {
            ToolResult.Failure(ToolError.OUTPUT_TOO_LARGE)
        } catch (ex: JsonSyntaxException) {
            val (line, col) = offsetToLineCol(input, ex.offset)
            ToolResult.Failure(ToolError.INVALID_JSON, line = line, column = col)
        }
    }

    private fun offsetToLineCol(input: String, offset: Int): Pair<Int, Int> {
        val clamped = offset.coerceIn(0, input.length)
        var line = 1
        var col = 1
        for (i in 0 until clamped) {
            if (input[i] == '\n') {
                line++
                col = 1
            } else {
                col++
            }
        }
        return line to col
    }
}

private class JsonDepthException : RuntimeException()

private class JsonOutputTooLargeException : RuntimeException()

private class JsonSyntaxException(val offset: Int) : RuntimeException()

private class RfcJsonProcessor(
    private val input: String,
    private val pretty: Boolean,
    private val out: StringBuilder?,
) {
    private var pos = 0

    fun process() {
        skipWhitespace()
        parseValue(depth = 0)
        skipWhitespace()
        if (pos < input.length) fail()
    }

    private fun parseValue(depth: Int) {
        if (pos >= input.length) fail()
        when (val ch = input[pos]) {
            '{' -> parseContainer(depth + 1, '}') { d -> readObjectMember(d) }
            '[' -> parseContainer(depth + 1, ']') { d -> parseValue(d) }
            '"' -> readString()
            't', 'f', 'n' -> {
                val lit = when (ch) {
                    't' -> "true"
                    'f' -> "false"
                    else -> "null"
                }
                if (!input.startsWith(lit, pos)) fail()
                pos += lit.length
                out?.append(lit)
            }
            '-', in '0'..'9' -> {
                val match = JSON_NUMBER_REGEX.matchAt(input, pos) ?: fail()
                pos = match.range.last + 1
                out?.append(match.value)
            }
            else -> fail()
        }
    }

    private fun parseContainer(depth: Int, close: Char, parseItem: (Int) -> Unit) {
        if (depth > ToolsConstants.MAX_JSON_DEPTH) throw JsonDepthException()
        val open = input[pos++]
        skipWhitespace()
        if (pos < input.length && input[pos] == close) {
            pos++
            out?.append(open)?.append(close)
            return
        }
        out?.append(open)
        var first = true
        while (true) {
            if (!first) out?.append(',')
            first = false
            emitIndent(depth)
            skipWhitespace()
            parseItem(depth)
            skipWhitespace()
            if (pos < input.length && input[pos] == ',') {
                pos++
            } else {
                break
            }
        }
        if (pos >= input.length || input[pos] != close) fail()
        pos++
        emitIndent(depth - 1)
        out?.append(close)
    }

    private fun readObjectMember(depth: Int) {
        if (pos >= input.length || input[pos] != '"') fail()
        readString()
        skipWhitespace()
        if (pos >= input.length || input[pos] != ':') fail()
        pos++
        out?.append(if (pretty) ": " else ":")
        skipWhitespace()
        parseValue(depth)
    }

    private fun readString() {
        val start = pos
        pos++ // '"'
        while (pos < input.length) {
            val ch = input[pos]
            when {
                ch == '"' -> {
                    pos++
                    out?.append(input, start, pos)
                    return
                }
                ch.code < CONTROL_CHAR_LIMIT -> fail()
                ch == '\\' -> consumeEscape()
                else -> pos++
            }
        }
        fail()
    }

    private fun consumeEscape() {
        pos++ // '\\'
        if (pos >= input.length) fail()
        when (input[pos++]) {
            in SIMPLE_ESCAPES -> Unit
            'u' -> {
                if (pos + HEX_ESCAPE_LEN > input.length) fail()
                for (i in 0 until HEX_ESCAPE_LEN) {
                    val hex = input[pos++]
                    val isHex = hex in '0'..'9' || hex in 'a'..'f' || hex in 'A'..'F'
                    if (!isHex) fail(pos - 1)
                }
            }
            else -> fail(pos - 1)
        }
    }

    private fun skipWhitespace() {
        while (pos < input.length && input[pos] in JSON_WHITESPACE) {
            pos++
        }
    }

    private fun emitIndent(depth: Int) {
        if (!pretty || out == null) return
        out.append('\n')
        repeat(depth) { out.append("  ") }
        if (out.length > ToolsConstants.MAX_OUTPUT_LENGTH) throw JsonOutputTooLargeException()
    }

    private fun fail(offset: Int = pos): Nothing = throw JsonSyntaxException(offset)

    private companion object {
        const val CONTROL_CHAR_LIMIT = 0x20
        const val HEX_ESCAPE_LEN = 4
        const val SIMPLE_ESCAPES = "\"\\/bfnrt"
        const val JSON_WHITESPACE = " \t\n\r"
        val JSON_NUMBER_REGEX = Regex("-?(?:0|[1-9]\\d*)(?:\\.\\d+)?(?:[eE][+-]?\\d+)?")
    }
}

private object ExtractTransforms {

    private val EMAIL_EXTRACT_REGEX = Regex("[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,63}")
    private val NUMBER_EXTRACT_REGEX = Regex("[+-]?\\d+(?:\\.\\d+)?")

    fun apply(tool: TextTool, input: String): ToolResult {
        val items = when (tool) {
            TextTool.EXTRACT_EMAILS -> extractDistinct(EMAIL_EXTRACT_REGEX, input)
            TextTool.EXTRACT_URLS -> UrlTools.extractUrls(input)
            TextTool.EXTRACT_NUMBERS -> extractNumbers(input)
            else -> error("Unsupported extract tool: $tool")
        }
        return if (items.isEmpty()) {
            ToolResult.Failure(ToolError.NOTHING_FOUND)
        } else {
            ToolResult.Success(output = items.joinToString("\n"), extractedCount = items.size)
        }
    }

    private fun extractNumbers(input: String): List<String> {
        val withoutUrls = UrlTools.FREE_TEXT_URL_REGEX.replace(input, " ")
        val withoutEmails = EMAIL_EXTRACT_REGEX.replace(withoutUrls, " ")
        return extractDistinct(NUMBER_EXTRACT_REGEX, withoutEmails)
    }

    private fun extractDistinct(regex: Regex, input: String): List<String> {
        val seen = LinkedHashSet<String>()
        regex.findAll(input).forEach { match ->
            seen.add(match.value)
        }
        return seen.toList()
    }
}

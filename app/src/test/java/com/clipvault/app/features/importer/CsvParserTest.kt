package com.clipvault.app.features.importer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets

class CsvParserTest {

    @Test
    fun `strips utf8 bom handles crlf multiline quotes escaped quotes and unicode`() {
        val csv = "\uFEFF" +
            "Name,Url,Notes\r\n" +
            "\"Café \"\"One\"\"\",https://example.com,\"Line 1\nLine 2\"\r" +
            "Emoji 🔐,https://unicode.example.org,\"Plain\""
        val outcome = CsvParser.parseStream(ByteArrayInputStream(csv.toByteArray(StandardCharsets.UTF_8)))
        assertTrue(outcome is CsvParseOutcome.Success)
        val table = (outcome as CsvParseOutcome.Success).table
        assertEquals(listOf("name", "url", "notes"), table.normalizedHeaders)
        assertEquals(2, table.rows.size)
        assertEquals("Café \"One\"", table.rows[0][0])
        assertEquals("Line 1\nLine 2", table.rows[0][2])
        assertEquals("Emoji 🔐", table.rows[1][0])
        assertEquals(0, table.raggedRowCount)
    }

    @Test
    fun `ragged short and long rows increment counter and normalize columns`() {
        val csv = "a,b,c\n1,2\n1,2,3,4\n"
        val outcome = CsvParser.parseStream(ByteArrayInputStream(csv.toByteArray(StandardCharsets.UTF_8)))
        val table = (outcome as CsvParseOutcome.Success).table
        assertEquals(2, table.raggedRowCount)
        assertEquals(listOf("1", "2", ""), table.rows[0])
        assertEquals(listOf("1", "2", "3", "4"), table.rows[1])
    }

    @Test
    fun `unterminated quote returns malformed error`() {
        val csv = "name,password\n\"unterminated,secret"
        val outcome = CsvParser.parseStream(ByteArrayInputStream(csv.toByteArray(StandardCharsets.UTF_8)))
        assertEquals(CsvParseOutcome.Failure(ImportError.MALFORMED), outcome)
    }

    @Test
    fun `invalid utf8 sequences return invalid encoding`() {
        val badBytes = byteArrayOf('a'.code.toByte(), '\n'.code.toByte(), 0xFF.toByte(), 0xFE.toByte())
        val outcome = CsvParser.parseStream(ByteArrayInputStream(badBytes))
        assertEquals(CsvParseOutcome.Failure(ImportError.INVALID_ENCODING), outcome)
    }

    @Test
    fun `enforces byte field row and column limits cleanly`() {
        val overByteStream = ByteArrayInputStream(ByteArray(128))
        assertEquals(
            CsvParseOutcome.Failure(ImportError.TOO_LARGE),
            CsvParser.parseStream(overByteStream, maxBytes = 64L),
        )

        val tooManyCols = (1..101).joinToString(",") { "c$it" } + "\n" + (1..101).joinToString(",") { "v$it" }
        assertEquals(
            CsvParseOutcome.Failure(ImportError.MALFORMED),
            CsvParser.parseStream(ByteArrayInputStream(tooManyCols.toByteArray(StandardCharsets.UTF_8))),
        )

        val hugeField = "a,b\n1," + "x".repeat(ImportLimits.MAX_FIELD_BYTES + 10)
        assertEquals(
            CsvParseOutcome.Failure(ImportError.TOO_LARGE),
            CsvParser.parseStream(ByteArrayInputStream(hugeField.toByteArray(StandardCharsets.UTF_8))),
        )

        val tooManyRows = buildString {
            appendLine("title,password")
            repeat(ImportLimits.MAX_DATA_ROWS + 1) { idx -> appendLine("t$idx,p$idx") }
        }
        assertEquals(
            CsvParseOutcome.Failure(ImportError.TOO_MANY_ENTRIES),
            CsvParser.parseStream(ByteArrayInputStream(tooManyRows.toByteArray(StandardCharsets.UTF_8))),
        )
    }
}


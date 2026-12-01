package com.clipvault.app.features.importer

import com.clipvault.app.core.util.TimeProvider
import com.clipvault.app.features.totp.TotpEngine
import com.clipvault.app.features.vault.LoginPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.kxml2.io.KXmlParser
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.nio.charset.StandardCharsets

class KeePassXmlParserTest {

    private val totpEngine = TotpEngine(object : TimeProvider {
        override fun nowMillis(): Long = 1_700_000_000_000L
        override fun elapsedRealtime(): Long = 0L
    })

    private val parser = KeePassXmlParser(totpEngine) { KXmlParser() }

    private fun openFixture(name: String): InputStream =
        requireNotNull(javaClass.getResourceAsStream("/importer/$name"))

    @Test
    fun `rejects xxe docdecl and custom entities immediately`() {
        val xxeOutcome = openFixture("keepass_xxe.xml").use { parser.parse(it) }
        assertEquals(ParserOutcome.Failure(ImportError.MALFORMED), xxeOutcome)

        val billionLaughs = """
            <?xml version="1.0"?>
            <!DOCTYPE lolz [ <!ENTITY lol "lol"> ]>
            <KeePassFile><Root><Group><Name>A</Name><Entry><String><Key>Title</Key><Value>&lol;</Value></String></Entry></Group></Root></KeePassFile>
        """.trimIndent()
        assertEquals(
            ParserOutcome.Failure(ImportError.MALFORMED),
            parser.parse(ByteArrayInputStream(billionLaughs.toByteArray(StandardCharsets.UTF_8))),
        )
    }

    @Test
    fun `parses entries ignores history and binary preserves protected fields and filters recycle bin`() {
        val excludedRes = openFixture("keepass.xml").use { parser.parse(it, includeRecycleBin = false) }
        assertTrue(excludedRes is ParserOutcome.Success)
        val parsed = (excludedRes as ParserOutcome.Success).result
        assertEquals(1, parsed.entries.size)
        val entry = parsed.entries.single()
        assertEquals("Bastion Host", entry.title)
        assertEquals("SysAdmin", entry.folderName)
        val payload = entry.payload as LoginPayload
        assertEquals("admin@example.internal", payload.username)
        assertEquals("synthetic-KeePass-Pass#7", payload.password)
        assertEquals("JBSWY3DPEHPK3PXP", payload.totpSecret)
        assertEquals(1, payload.customFields.size)
        assertEquals("PIN", payload.customFields[0].label)
        assertTrue(payload.customFields[0].isHidden)
        assertTrue(parsed.warnings.any { it.reason == ImportWarningReason.RECYCLE_BIN_SKIPPED })

        val includedRes = openFixture("keepass.xml").use { parser.parse(it, includeRecycleBin = true) }
        assertEquals(2, (includedRes as ParserOutcome.Success).result.entries.size)
    }

    @Test
    fun `rejects excessive xml nesting depth`() {
        val deepXml = "<KeePassFile>" + "<Group>".repeat(40) + "</Group>".repeat(40) + "</KeePassFile>"
        assertEquals(
            ParserOutcome.Failure(ImportError.MALFORMED),
            parser.parse(ByteArrayInputStream(deepXml.toByteArray(StandardCharsets.UTF_8))),
        )
    }

    @Test
    fun `keepassxc csv strips root prefix parses totp and filters recycle bin`() {
        val kpCsv = openFixture("keepassxc.csv").use {
            KeePassXcCsvParser(totpEngine).parse(it, includeRecycleBin = false)
        } as ParserOutcome.Success
        assertEquals(1, kpCsv.result.entries.size)
        assertEquals("Banking", kpCsv.result.entries[0].folderName)
        assertEquals("JBSWY3DPEHPK3PXP", (kpCsv.result.entries[0].payload as LoginPayload).totpSecret)
    }
}


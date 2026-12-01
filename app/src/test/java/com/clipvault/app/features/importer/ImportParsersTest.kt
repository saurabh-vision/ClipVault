package com.clipvault.app.features.importer

import com.clipvault.app.core.util.TimeProvider
import com.clipvault.app.features.totp.TotpEngine
import com.clipvault.app.features.vault.CardPayload
import com.clipvault.app.features.vault.IdentityPayload
import com.clipvault.app.features.vault.LoginPayload
import com.clipvault.app.features.vault.SecureNotePayload
import com.clipvault.app.features.vault.VaultEntryType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.nio.charset.StandardCharsets

class ImportParsersTest {

    private val totpEngine = TotpEngine(object : TimeProvider {
        override fun nowMillis(): Long = 1_700_000_000_000L
        override fun elapsedRealtime(): Long = 0L
    })

    private fun openFixture(name: String): InputStream =
        requireNotNull(javaClass.getResourceAsStream("/importer/$name")) {
            "Missing test resource /importer/$name"
        }

    @Test
    fun `format detector identifies kdbx magic bytes and all supported formats`() {
        val kdbx = byteArrayOf(0x03.toByte(), 0xD9.toByte(), 0xA2.toByte(), 0x9A.toByte(), 0x67)
        assertEquals(
            FormatDetectionOutcome.Failure(ImportError.UNSUPPORTED_FORMAT),
            ImportFormatDetector.detect { ByteArrayInputStream(kdbx) },
        )

        assertEquals(
            ImportFormat.BITWARDEN_JSON,
            (
                ImportFormatDetector.detect { openFixture("bitwarden.json") }
                    as FormatDetectionOutcome.Detected
                ).format,
        )
        assertEquals(
            ImportFormat.BITWARDEN_CSV,
            (
                ImportFormatDetector.detect { openFixture("bitwarden.csv") }
                    as FormatDetectionOutcome.Detected
                ).format,
        )
        assertEquals(
            ImportFormat.CHROME_CSV,
            (
                ImportFormatDetector.detect { openFixture("chrome.csv") }
                    as FormatDetectionOutcome.Detected
                ).format,
        )
        assertEquals(
            ImportFormat.FIREFOX_CSV,
            (
                ImportFormatDetector.detect { openFixture("firefox.csv") }
                    as FormatDetectionOutcome.Detected
                ).format,
        )
        assertEquals(
            ImportFormat.KEEPASS_XML,
            (
                ImportFormatDetector.detect { openFixture("keepass.xml") }
                    as FormatDetectionOutcome.Detected
                ).format,
        )
        assertEquals(
            ImportFormat.KEEPASSXC_CSV,
            (
                ImportFormatDetector.detect { openFixture("keepassxc.csv") }
                    as FormatDetectionOutcome.Detected
                ).format,
        )
        assertEquals(
            ImportFormat.GENERIC_CSV,
            (
                ImportFormatDetector.detect { openFixture("generic.csv") }
                    as FormatDetectionOutcome.Detected
                ).format,
        )
    }

    @Test
    fun `bitwarden json rejects encrypted export and parses all 4 item types`() {
        val encrypted = """{"encrypted": true, "items": []}"""
        assertEquals(
            ParserOutcome.Failure(ImportError.ENCRYPTED_EXPORT_NOT_SUPPORTED),
            BitwardenJsonParser(totpEngine).parse(ByteArrayInputStream(encrypted.toByteArray(StandardCharsets.UTF_8))),
        )

        val outcome = openFixture("bitwarden.json").use { BitwardenJsonParser(totpEngine).parse(it) }
        assertTrue(outcome is ParserOutcome.Success)
        val entries = (outcome as ParserOutcome.Success).result.entries
        assertEquals(4, entries.size)

        val login = entries[0]
        assertEquals(VaultEntryType.LOGIN, login.type)
        assertEquals("Work", login.folderName)
        assertTrue(login.isFavorite)
        val loginPayload = login.payload as LoginPayload
        assertEquals("alex.demo@example.com", loginPayload.username)
        assertEquals("JBSWY3DPEHPK3PXP", loginPayload.totpSecret)
        assertEquals(2, loginPayload.customFields.size)
        assertTrue(loginPayload.customFields[1].isHidden)
        assertFalse(loginPayload.toString().contains("synthetic-Bitwarden-Password#1"))

        assertEquals(VaultEntryType.SECURE_NOTE, entries[1].type)
        assertTrue(entries[1].payload is SecureNotePayload)

        assertEquals(VaultEntryType.CARD, entries[2].type)
        val cardPayload = entries[2].payload as CardPayload
        assertEquals("4111111111111111", cardPayload.number)
        assertEquals(12, cardPayload.expiryMonth)
        assertEquals(2029, cardPayload.expiryYear)
        assertTrue(cardPayload.notes.orEmpty().contains("Visa"))

        assertEquals(VaultEntryType.IDENTITY, entries[3].type)
        assertEquals("Alex Demo", (entries[3].payload as IdentityPayload).fullName)
    }

    @Test
    fun `bitwarden json enforces max depth guard cleanly`() {
        val deepJson = "{\"a\":".repeat(40) + "1" + "}".repeat(40)
        val res = BitwardenJsonParser(totpEngine).parse(
            ByteArrayInputStream(deepJson.toByteArray(StandardCharsets.UTF_8)),
        )
        assertEquals(ParserOutcome.Failure(ImportError.MALFORMED), res)
    }

    @Test
    fun `bitwarden csv chrome and firefox parse expected fields and valid passwordChangedAt`() {
        val bwCsv = openFixture("bitwarden.csv").use { BitwardenCsvParser(totpEngine).parse(it) }
            as ParserOutcome.Success
        assertEquals(2, bwCsv.result.entries.size)
        assertTrue(bwCsv.result.entries[0].isFavorite)
        assertEquals("DevTools", bwCsv.result.entries[0].folderName)

        val chrome = openFixture("chrome.csv").use { BrowserCsvParser.parseChrome(it) }
            as ParserOutcome.Success
        assertEquals(3, chrome.result.entries.size)
        assertEquals("cloud.example.net", chrome.result.entries[1].title)
        assertTrue(chrome.result.warnings.any { it.reason == ImportWarningReason.NO_PASSWORD_LOGIN })

        val firefox = openFixture("firefox.csv").use { BrowserCsvParser.parseFirefox(it) }
            as ParserOutcome.Success
        assertEquals(2, firefox.result.entries.size)
        assertEquals(1720000000000L, (firefox.result.entries[0].payload as LoginPayload).passwordChangedAt)
        assertNull((firefox.result.entries[1].payload as LoginPayload).passwordChangedAt)
    }

    @Test
    fun `generic csv masks passwords in sample rows and maps target columns`() {
        val mapper = GenericCsvMapper(totpEngine)
        val table = (openFixture("generic.csv").use { CsvParser.parseStream(it) } as CsvParseOutcome.Success).table
        val mapping = GenericCsvMapping(
            mapOf(
                0 to GenericFieldTarget.TITLE,
                1 to GenericFieldTarget.USERNAME,
                2 to GenericFieldTarget.PASSWORD,
                3 to GenericFieldTarget.URL,
                4 to GenericFieldTarget.NOTES,
                5 to GenericFieldTarget.FOLDER,
            ),
        )
        val samples = mapper.buildMaskedSampleRows(table, mapping)
        assertEquals(GenericCsvMapper.MASKED_PASSWORD, samples[0][2])
        assertEquals("Demo Hosting", samples[0][0])

        val parsed = mapper.mapTable(table, mapping) as ParserOutcome.Success
        assertEquals(2, parsed.result.entries.size)
        assertEquals("Infra", parsed.result.entries[0].folderName)
        assertEquals("synthetic-Gen-Pass!4", (parsed.result.entries[0].payload as LoginPayload).password)
    }
}

package com.clipvault.app.features.autofill

import com.clipvault.app.core.util.SystemTimeProvider
import com.clipvault.app.features.importer.BitwardenCsvParser
import com.clipvault.app.features.importer.BitwardenJsonParser
import com.clipvault.app.features.importer.KeePassXcCsvParser
import com.clipvault.app.features.importer.KeePassXmlParser
import com.clipvault.app.features.importer.ParserOutcome
import com.clipvault.app.features.totp.TotpEngine
import com.clipvault.app.features.vault.LoginPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class AutofillImporterTest {

    private val totpEngine = TotpEngine(SystemTimeProvider())

    @Test
    fun `BitwardenJsonParser maps androidapp URIs into linkedApps`() {
        val json = """
            {
                "items": [
                    {
                        "type": 1,
                        "name": "Bank App",
                        "login": {
                            "username": "alice",
                            "password": "pwd",
                            "uris": [
                                {"uri": "https://bank.example.com"},
                                {"uri": "androidapp://com.example.bank"}
                            ]
                        }
                    }
                ]
            }
        """.trimIndent()

        val parser = BitwardenJsonParser(totpEngine)
        val outcome = parser.parse(ByteArrayInputStream(json.toByteArray(Charsets.UTF_8)))
        assertTrue(outcome is ParserOutcome.Success)

        val entries = (outcome as ParserOutcome.Success).result.entries
        assertEquals(1, entries.size)

        val payload = entries[0].payload as LoginPayload
        assertEquals(listOf("https://bank.example.com"), payload.urls)
        assertEquals(listOf("com.example.bank"), payload.linkedApps)
    }

    @Test
    fun `BitwardenCsvParser maps androidapp URIs into linkedApps`() {
        val csv = """
            folder,favorite,type,name,notes,fields,reprompt,login_uri,login_username,login_password,login_totp
            ,0,login,Test App,,,,"androidapp://com.test.app,https://test.com",user,pass,
        """.trimIndent()

        val parser = BitwardenCsvParser(totpEngine)
        val outcome = parser.parse(ByteArrayInputStream(csv.toByteArray(Charsets.UTF_8)))
        assertTrue(outcome is ParserOutcome.Success)

        val entries = (outcome as ParserOutcome.Success).result.entries
        assertEquals(1, entries.size)

        val payload = entries[0].payload as LoginPayload
        assertEquals(listOf("https://test.com"), payload.urls)
        assertEquals(listOf("com.test.app"), payload.linkedApps)
    }

    @Test
    fun `KeePassXcCsvParser maps androidapp URIs into linkedApps`() {
        val csv = """
            Group,Title,Username,Password,URL,Notes,TOTP,Icon,Last Modified,Created
            Root,KeePass App,user,pass,androidapp://com.keepass.app,notes,,0,,
        """.trimIndent()

        val parser = KeePassXcCsvParser(totpEngine)
        val outcome = parser.parse(ByteArrayInputStream(csv.toByteArray(Charsets.UTF_8)))
        assertTrue(outcome is ParserOutcome.Success)

        val entries = (outcome as ParserOutcome.Success).result.entries
        assertEquals(1, entries.size)

        val payload = entries[0].payload as LoginPayload
        assertTrue(payload.urls.isEmpty())
        assertEquals(listOf("com.keepass.app"), payload.linkedApps)
    }
}


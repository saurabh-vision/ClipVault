package com.clipvault.app.features.vault

import com.clipvault.app.features.totp.TotpAlgorithm
import com.clipvault.app.features.totp.TotpConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultPayloadSerializationTest {

    @Test
    fun roundTrip_allPayloadTypes() {
        val login = LoginPayload(
            username = "alice",
            password = "secretPassword123!",
            urls = listOf("https://example.com"),
            notes = "Work account",
            totpSecret = "JBSWY3DPEHPK3PXP",
            customFields = listOf(CustomField("PIN", "9999", isHidden = true)),
        )
        val loginBytes = VaultPayloadJson.encodeToBytes(login)
        val loginDecoded = (VaultPayloadJson.decodeFromBytes(loginBytes) as PayloadDecodeResult.Success).payload
        assertEquals(login, loginDecoded)

        val note = SecureNotePayload("Top secret confidential memo content.")
        val noteBytes = VaultPayloadJson.encodeToBytes(note)
        val noteDecoded = (VaultPayloadJson.decodeFromBytes(noteBytes) as PayloadDecodeResult.Success).payload
        assertEquals(note, noteDecoded)

        val card = CardPayload(
            cardholder = "Alice Smith",
            number = "4111222233334444",
            expiryMonth = 11,
            expiryYear = 2028,
            cvv = "123",
            pin = "4321",
            notes = "Corporate Visa",
        )
        val cardBytes = VaultPayloadJson.encodeToBytes(card)
        val cardDecoded = (VaultPayloadJson.decodeFromBytes(cardBytes) as PayloadDecodeResult.Success).payload
        assertEquals(card, cardDecoded)

        val wifi = WifiPayload(
            ssid = "HQ-Secure-5G",
            password = "WPA3SecretPassword",
            security = WifiSecurity.WPA3,
            notes = "Guest network access",
        )
        val wifiBytes = VaultPayloadJson.encodeToBytes(wifi)
        val wifiDecoded = (VaultPayloadJson.decodeFromBytes(wifiBytes) as PayloadDecodeResult.Success).payload
        assertEquals(wifi, wifiDecoded)

        val identity = IdentityPayload(
            label = "Passport",
            idNumber = "AB1234567",
            fullName = "Alice Smith",
            dateOfBirth = "1990-01-01",
            notes = "Issued 2022",
            customFields = listOf(CustomField("Country", "US", isHidden = false)),
        )
        val identityBytes = VaultPayloadJson.encodeToBytes(identity)
        val identityDecoded = (VaultPayloadJson.decodeFromBytes(identityBytes) as PayloadDecodeResult.Success).payload
        assertEquals(identity, identityDecoded)
    }

    @Test
    fun tolerantParsing_unknownFieldsIgnored() {
        val jsonWithExtraFields = """
            {
              "type": "LOGIN",
              "schemaVersion": 1,
              "username": "bob",
              "password": "mypassword",
              "futureFeatureFlag": true,
              "unrecognizedObject": { "nested": 1234 }
            }
        """.trimIndent()

        val result = VaultPayloadJson.decodeFromString(jsonWithExtraFields)
        assertTrue(result is PayloadDecodeResult.Success)
        val payload = (result as PayloadDecodeResult.Success).payload as LoginPayload
        assertEquals("bob", payload.username)
        assertEquals("mypassword", payload.password)
        assertTrue(payload.urls.isEmpty())
        assertNull(payload.notes)
    }

    @Test
    fun tolerantParsing_missingFieldsDefaultGracefully() {
        val minimalLoginJson = """
            {
              "type": "LOGIN",
              "username": "charlie"
            }
        """.trimIndent()

        val result = VaultPayloadJson.decodeFromString(minimalLoginJson)
        assertTrue(result is PayloadDecodeResult.Success)
        val payload = (result as PayloadDecodeResult.Success).payload as LoginPayload
        assertEquals("charlie", payload.username)
        assertNull(payload.password)
        assertTrue(payload.urls.isEmpty())
        assertTrue(payload.customFields.isEmpty())
    }

    @Test
    fun unknownPayloadVersion_returnsTypedError() {
        val futureVersionJson = """
            {
              "type": "SECURE_NOTE",
              "schemaVersion": 999,
              "body": "Note from the future"
            }
        """.trimIndent()

        val result = VaultPayloadJson.decodeFromString(futureVersionJson)
        assertTrue(result is PayloadDecodeResult.UnsupportedVersion)
        assertEquals(999, (result as PayloadDecodeResult.UnsupportedVersion).version)
    }

    @Test
    fun malformedJson_returnsMalformedError() {
        val result = VaultPayloadJson.decodeFromString("{ not valid json at all ...")
        assertTrue(result is PayloadDecodeResult.Malformed)
    }

    @Test
    fun memoryHygiene_toStringRedactsAllSecrets() {
        val secretPass = "SuperSecretPassword#123"
        val login = LoginPayload(username = "admin", password = secretPass)
        assertFalse(login.toString().contains(secretPass))
        assertFalse(login.toString().contains("admin"))
        assertEquals("LoginPayload(<redacted>)", login.toString())

        val noteBody = "Very confidential notes"
        val note = SecureNotePayload(body = noteBody)
        assertFalse(note.toString().contains(noteBody))
        assertEquals("SecureNotePayload(<redacted>)", note.toString())

        val cardNum = "4111222233334444"
        val card = CardPayload(number = cardNum, pin = "9988", cvv = "789")
        assertFalse(card.toString().contains(cardNum))
        assertFalse(card.toString().contains("9988"))
        assertEquals("CardPayload(<redacted>)", card.toString())

        val wifi = WifiPayload(ssid = "Office", password = "WPA_Secret")
        assertFalse(wifi.toString().contains("WPA_Secret"))
        assertEquals("WifiPayload(<redacted>)", wifi.toString())

        val identity = IdentityPayload(idNumber = "SECRET_ID_99")
        assertFalse(identity.toString().contains("SECRET_ID_99"))
        assertEquals("IdentityPayload(<redacted>)", identity.toString())

        val customField = CustomField(label = "PIN", value = "9988", isHidden = true)
        assertFalse(customField.toString().contains("9988"))
        assertTrue(customField.toString().contains("<redacted>"))
    }

    @Test
    fun loginPayload_totpConfigAndIssuer_roundTripsAndRedacts() {
        val secret = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"
        val login = LoginPayload(
            username = "ops",
            password = "pw",
            totpSecret = secret,
            totpConfig = TotpConfig(algorithm = TotpAlgorithm.SHA256, digits = 8, periodSeconds = 60),
            totpIssuer = "Cloudflare",
        )
        val encoded = VaultPayloadJson.encodeToBytes(login)
        val decoded = (VaultPayloadJson.decodeFromBytes(encoded) as PayloadDecodeResult.Success).payload as LoginPayload
        assertEquals(login, decoded)
        assertEquals(TotpAlgorithm.SHA256, decoded.totpConfig?.algorithm)
        assertEquals(8, decoded.totpConfig?.digits)
        assertEquals(60, decoded.totpConfig?.periodSeconds)
        assertEquals("Cloudflare", decoded.totpIssuer)
        assertFalse(decoded.toString().contains(secret))
        assertFalse(decoded.toString().contains("Cloudflare"))

        // Backward compat: legacy JSON without totpConfig/totpIssuer decodes nulls gracefully
        val legacyJson = """{"type":"LOGIN","schemaVersion":1,"totpSecret":"$secret"}"""
        val legacyRes = VaultPayloadJson.decodeFromString(legacyJson) as PayloadDecodeResult.Success
        val legacyDecoded = legacyRes.payload as LoginPayload
        assertEquals(secret, legacyDecoded.totpSecret)
        assertNull(legacyDecoded.totpConfig)
        assertNull(legacyDecoded.totpIssuer)
    }
}


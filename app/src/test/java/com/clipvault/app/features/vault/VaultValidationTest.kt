package com.clipvault.app.features.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultValidationTest {

    @Test
    fun validate_emptyOrBlankTitle_fails() {
        val payload = SecureNotePayload("note")
        val bytes = byteArrayOf(1, 2, 3)

        val err1 = VaultValidation.validate("", payload, bytes)
        assertNotNull(err1)
        assertTrue(err1!!.reason.contains("empty"))

        val err2 = VaultValidation.validate("   ", payload, bytes)
        assertNotNull(err2)
    }

    @Test
    fun validate_titleExceeding200Chars_fails() {
        val longTitle = "a".repeat(201)
        val payload = SecureNotePayload("note")
        val bytes = byteArrayOf(1, 2, 3)

        val err = VaultValidation.validate(longTitle, payload, bytes)
        assertNotNull(err)
        assertTrue(err!!.reason.contains("200"))
    }

    @Test
    fun validate_payloadExceeding64KB_fails() {
        val hugeBytes = ByteArray(65 * 1024)
        val payload = SecureNotePayload("note")

        val err = VaultValidation.validate("Title", payload, hugeBytes)
        assertNotNull(err)
        assertTrue(err!!.reason.contains("64 KB"))
    }

    @Test
    fun validate_wifiSsidExceeding32Bytes_fails() {
        val longSsid = "a".repeat(33)
        val payload = WifiPayload(ssid = longSsid)
        val bytes = byteArrayOf(1, 2, 3)

        val err = VaultValidation.validate("Wifi", payload, bytes)
        assertNotNull(err)
        assertTrue(err!!.reason.contains("32 bytes"))
    }

    @Test
    fun validate_cardExpiryRanges_validatesProperly() {
        val payloadBadMonth = CardPayload(expiryMonth = 13, expiryYear = 2028)
        val errMonth = VaultValidation.validate("Card", payloadBadMonth, byteArrayOf(1))
        assertNotNull(errMonth)
        assertTrue(errMonth!!.reason.contains("month"))

        val payloadBadYear = CardPayload(expiryMonth = 5, expiryYear = 1999)
        val errYear = VaultValidation.validate("Card", payloadBadYear, byteArrayOf(1))
        assertNotNull(errYear)
        assertTrue(errYear!!.reason.contains("year"))

        val payloadValid = CardPayload(expiryMonth = 12, expiryYear = 2029)
        val ok = VaultValidation.validate("Card", payloadValid, byteArrayOf(1))
        assertNull(ok)
    }

    @Test
    fun checkLuhn_validAndInvalidCards() {
        // Standard test card numbers passing Luhn
        assertTrue(VaultValidation.checkLuhn("49927398716"))
        assertTrue(VaultValidation.checkLuhn("49927398716 "))
        assertTrue(VaultValidation.checkLuhn("79927398713"))

        // Invalid numbers failing Luhn
        assertFalse(VaultValidation.checkLuhn("49927398717"))
        assertFalse(VaultValidation.checkLuhn("1234567812345678"))

        // Blank returns true (advisory / warning check only)
        assertTrue(VaultValidation.checkLuhn(""))
        assertTrue(VaultValidation.checkLuhn(null))
    }

    @Test
    fun escapeSqlLike_escapesWildcardsProperly() {
        assertEquals("test", VaultValidation.escapeSqlLike("test"))
        assertEquals("100\\%", VaultValidation.escapeSqlLike("100%"))
        assertEquals("user\\_name", VaultValidation.escapeSqlLike("user_name"))
        assertEquals("C:\\\\path", VaultValidation.escapeSqlLike("C:\\path"))
        assertEquals("50\\% off\\_sale\\\\today", VaultValidation.escapeSqlLike("50% off_sale\\today"))
    }
}


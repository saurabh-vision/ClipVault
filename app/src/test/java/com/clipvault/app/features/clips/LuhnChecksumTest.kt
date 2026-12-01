package com.clipvault.app.features.clips

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LuhnChecksumTest {

    @Test
    fun validCards_passLuhn() {
        // Standard Visa 16-digit test card
        assertTrue(LuhnChecksum.isValid("4111 1111 1111 1111"))
        assertTrue(LuhnChecksum.isValid("4111-1111-1111-1111"))
        assertTrue(LuhnChecksum.isValid("4111111111111111"))

        // Standard 13-digit Visa
        assertTrue(LuhnChecksum.isValid("4012888888881"))

        // Standard 15-digit Amex
        assertTrue(LuhnChecksum.isValid("378282246310005"))
    }

    @Test
    fun invalidCards_failLuhn() {
        // Last digit modified
        assertFalse(LuhnChecksum.isValid("4111 1111 1111 1112"))
        assertFalse(LuhnChecksum.isValid("378282246310006"))

        // Too short (< 13 digits)
        assertFalse(LuhnChecksum.isValid("123456789012"))

        // Too long (> 19 digits)
        assertFalse(LuhnChecksum.isValid("12345678901234567890"))

        // Non-digit characters
        assertFalse(LuhnChecksum.isValid("4111 1111 1111 111A"))
        assertFalse(LuhnChecksum.isValid("4111_1111_1111_1111"))
    }
}


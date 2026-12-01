package com.clipvault.app.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PassphraseStrengthTest {

    @Test
    fun evaluate_tooShort_isRejected() {
        val result = PassphraseQualityHelper.evaluate("short".toCharArray())
        assertFalse(result.isAcceptable)
        assertEquals(PassphraseStrength.VERY_WEAK, result.strength)
        assertNotNull(result.rejectionReason)
    }

    @Test
    fun evaluate_commonPattern_isRejected() {
        val result = PassphraseQualityHelper.evaluate("password123".toCharArray())
        assertFalse(result.isAcceptable)
        assertEquals(PassphraseStrength.VERY_WEAK, result.strength)
        assertTrue(result.rejectionReason?.contains("predictable") == true)
    }

    @Test
    fun evaluate_repeatedCharacter_isRejected() {
        val result = PassphraseQualityHelper.evaluate("aaaaaaaaaaaa".toCharArray())
        assertFalse(result.isAcceptable)
        assertEquals(PassphraseStrength.VERY_WEAK, result.strength)
    }

    @Test
    fun evaluate_acceptableLengthWeak_passesWithWeak() {
        val result = PassphraseQualityHelper.evaluate("Uncommonwords".toCharArray())
        assertTrue(result.isAcceptable)
        assertEquals(PassphraseStrength.WEAK, result.strength)
    }

    @Test
    fun evaluate_highDiversityLong_ratedStrong() {
        val strongPassphrase = "Correct-Horse-Battery-Staple-99!".toCharArray()
        val result = PassphraseQualityHelper.evaluate(strongPassphrase)
        assertTrue(result.isAcceptable)
        assertEquals(PassphraseStrength.STRONG, result.strength)
    }
}


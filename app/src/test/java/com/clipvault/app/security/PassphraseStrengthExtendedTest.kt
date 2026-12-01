package com.clipvault.app.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PassphraseStrengthExtendedTest {

    @Test
    fun fromEntropy_mapsThresholdsCorrectly() {
        assertEquals(PassphraseStrength.VERY_WEAK, PassphraseQualityHelper.fromEntropy(0.0))
        assertEquals(PassphraseStrength.VERY_WEAK, PassphraseQualityHelper.fromEntropy(35.9))
        assertEquals(PassphraseStrength.WEAK, PassphraseQualityHelper.fromEntropy(36.0))
        assertEquals(PassphraseStrength.WEAK, PassphraseQualityHelper.fromEntropy(59.9))
        assertEquals(PassphraseStrength.FAIR, PassphraseQualityHelper.fromEntropy(60.0))
        assertEquals(PassphraseStrength.FAIR, PassphraseQualityHelper.fromEntropy(79.9))
        assertEquals(PassphraseStrength.GOOD, PassphraseQualityHelper.fromEntropy(80.0))
        assertEquals(PassphraseStrength.GOOD, PassphraseQualityHelper.fromEntropy(99.9))
        assertEquals(PassphraseStrength.STRONG, PassphraseQualityHelper.fromEntropy(100.0))
        assertEquals(PassphraseStrength.STRONG, PassphraseQualityHelper.fromEntropy(128.0))
    }

    @Test
    fun evaluate_sequentialPatterns_penalized() {
        // "abcdef123456" has length 12 but contains purely ascending sequences
        val result = PassphraseQualityHelper.evaluate("abcdef123456".toCharArray())
        assertFalse(result.isAcceptable)
        assertEquals(PassphraseStrength.VERY_WEAK, result.strength)
        assertTrue(result.rejectionReason?.contains("predictable") == true)
    }

    @Test
    fun evaluate_repeatedPatterns_penalized() {
        // "abcabcabcabc" has repeated triples
        val result = PassphraseQualityHelper.evaluate("abcabcabcabc".toCharArray())
        assertFalse(result.isAcceptable)
        assertEquals(PassphraseStrength.VERY_WEAK, result.strength)
    }

    @Test
    fun evaluate_goodStrength_assignedAppropriately() {
        // Good diversity, decent length (15+ chars with lower, upper, digit)
        val result = PassphraseQualityHelper.evaluate("MyPassword2026ok".toCharArray())
        assertTrue(result.isAcceptable)
        assertTrue(
            result.strength == PassphraseStrength.GOOD ||
                result.strength == PassphraseStrength.STRONG,
        )
    }
}


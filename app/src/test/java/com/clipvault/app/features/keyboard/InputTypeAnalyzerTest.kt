package com.clipvault.app.features.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InputTypeAnalyzerTest {

    @Test
    fun analyze_zeroInputType_returnsSafeDefaults() {
        val result = InputTypeAnalyzer.analyze(
            inputType = 0,
            imeOptions = 0,
            packageName = null,
        )

        assertFalse(result.isPasswordField)
        assertFalse(result.isIncognito)
        assertFalse(result.isMultiline)
        assertFalse(result.isEmailField)
        assertFalse(result.isUriField)
        assertFalse(result.isPhoneField)
        assertFalse(result.isNumberField)
        assertFalse(result.looksLikeOtpField)
        assertEquals(0, result.imeAction)
        assertEquals(null, result.sourcePackage)
    }

    @Test
    fun analyze_textPasswordVariations_detectsPassword() {
        val variations = listOf(
            InputTypeAnalyzer.TYPE_TEXT_VARIATION_PASSWORD,
            InputTypeAnalyzer.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputTypeAnalyzer.TYPE_TEXT_VARIATION_WEB_PASSWORD,
        )

        variations.forEach { variation ->
            val inputType = InputTypeAnalyzer.TYPE_CLASS_TEXT or variation
            val result = InputTypeAnalyzer.analyze(inputType, 0, "com.example.app")
            assertTrue("Expected password for variation $variation", result.isPasswordField)
            assertEquals("com.example.app", result.sourcePackage)
        }
    }

    @Test
    fun analyze_numberPasswordVariation_detectsPassword() {
        val inputType = InputTypeAnalyzer.TYPE_CLASS_NUMBER or InputTypeAnalyzer.TYPE_NUMBER_VARIATION_PASSWORD
        val result = InputTypeAnalyzer.analyze(inputType, 0, "com.bank.app")
        assertTrue(result.isPasswordField)
        assertTrue(result.isNumberField)
    }

    @Test
    fun analyze_normalTextAndMultiline() {
        val inputType = InputTypeAnalyzer.TYPE_CLASS_TEXT or InputTypeAnalyzer.TYPE_TEXT_FLAG_MULTI_LINE
        val result = InputTypeAnalyzer.analyze(inputType, 0, "com.note.app")
        assertFalse(result.isPasswordField)
        assertTrue(result.isMultiline)
    }

    @Test
    fun analyze_incognitoFlag_detectsIncognito() {
        val result = InputTypeAnalyzer.analyze(
            inputType = InputTypeAnalyzer.TYPE_CLASS_TEXT,
            imeOptions = InputTypeAnalyzer.IME_FLAG_NO_PERSONALIZED_LEARNING,
            packageName = "org.chromium.chrome",
        )
        assertTrue(result.isIncognito)
    }

    @Test
    fun analyze_emailVariations_detectsEmail() {
        val inputTypeStandard = InputTypeAnalyzer.TYPE_CLASS_TEXT or InputTypeAnalyzer.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        val resultStandard = InputTypeAnalyzer.analyze(inputTypeStandard, 0, null)
        assertTrue(resultStandard.isEmailField)

        val inputTypeWeb = InputTypeAnalyzer.TYPE_CLASS_TEXT or InputTypeAnalyzer.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS
        val resultWeb = InputTypeAnalyzer.analyze(inputTypeWeb, 0, null)
        assertTrue(resultWeb.isEmailField)
    }

    @Test
    fun analyze_uriVariation_detectsUri() {
        val inputType = InputTypeAnalyzer.TYPE_CLASS_TEXT or InputTypeAnalyzer.TYPE_TEXT_VARIATION_URI
        val result = InputTypeAnalyzer.analyze(inputType, 0, null)
        assertTrue(result.isUriField)
    }

    @Test
    fun analyze_phoneClass_detectsPhone() {
        val result = InputTypeAnalyzer.analyze(InputTypeAnalyzer.TYPE_CLASS_PHONE, 0, null)
        assertTrue(result.isPhoneField)
    }

    @Test
    fun analyze_numberClass_detectsOtpCandidate() {
        val result = InputTypeAnalyzer.analyze(InputTypeAnalyzer.TYPE_CLASS_NUMBER, 0, null)
        assertTrue(result.isNumberField)
        assertTrue(result.looksLikeOtpField)
    }

    @Test
    fun analyze_hintKeywords_detectsOtp() {
        val keywords = listOf(
            "Enter OTP code",
            "Verification PIN",
            "Your 2fa code",
            "Security Token",
        )

        keywords.forEach { hint ->
            val result = InputTypeAnalyzer.analyze(
                inputType = InputTypeAnalyzer.TYPE_CLASS_TEXT,
                imeOptions = 0,
                packageName = null,
                hintText = hint,
            )
            assertTrue("Expected OTP detection for hint: $hint", result.looksLikeOtpField)
        }
    }
}


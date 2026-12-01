package com.clipvault.app.features.clips

import com.clipvault.app.data.local.entity.ClipType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultClipClassifierTest {

    private val classifier = DefaultClipClassifier()

    // 1. OTP / Verification Code tests
    @Test
    fun classify_otp_pureDigitsAndMessages() {
        val testCases = listOf(
            "123456" to "123456",
            "482915" to "482915",
            "9999" to "9999",
            "12345678" to "12345678",
            "Your OTP is 482915. Do not share" to "482915",
            "G-123456 is your Google verification code" to "123456",
            "kripya 918273 otp kisi se sajha na kare" to "918273",
            "Use passcode 847291 to verify your account" to "847291",
            "Your security code is 739182." to "739182",
            "Your one-time pin is 3819." to "3819",
        )

        for ((input, expectedExtraction) in testCases) {
            val result = classifier.classify(input)
            assertEquals("Failed for: $input", ClipType.OTP, result.type)
            assertEquals("Extraction failed for: $input", expectedExtraction, result.extractedValue)
            assertEquals(DefaultClipClassifier.OTP_EXPIRY_MILLIS, result.expiresInMillis)
            assertEquals(SensitivityHint.NONE, result.sensitivity)
        }
    }

    @Test
    fun classify_otp_disambiguationAndRejection() {
        // Years alone (1900-2100) must remain TEXT
        assertEquals(ClipType.TEXT, classifier.classify("2024").type)
        assertEquals(ClipType.TEXT, classifier.classify("1999").type)
        assertEquals(ClipType.TEXT, classifier.classify("1900").type)
        assertEquals(ClipType.TEXT, classifier.classify("2100").type)

        // Year with OTP keyword is accepted
        val yearWithKeyword = classifier.classify("Your verification code is 2024")
        assertEquals(ClipType.OTP, yearWithKeyword.type)
        assertEquals("2024", yearWithKeyword.extractedValue)

        // Longer or shorter numbers alone are not OTP
        assertEquals(ClipType.TEXT, classifier.classify("123").type)
        assertEquals(ClipType.TEXT, classifier.classify("123456789").type)

        // Phone numbers are not OTP
        assertEquals(ClipType.TEXT, classifier.classify("my number 9876543210").type)
    }

    // 2. URL tests
    @Test
    fun classify_url_validFormats() {
        val urlCases = listOf(
            "https://example.com/path?x=1",
            "http://example.com",
            "www.example.com",
            "example.com",
            "sub.domain.example.org/feed",
            "clipvault.app",
            "antigravity.dev",
            "https://sub.domain.co.in/path/to/resource",
            "http://192.168.1.1:8080/admin",
            "192.168.0.1",
        )

        for (url in urlCases) {
            val result = classifier.classify(url)
            assertEquals("Failed for URL: $url", ClipType.URL, result.type)
            assertEquals(url, result.extractedValue)
            assertNull(result.expiresInMillis)
        }
    }

    @Test
    fun classify_url_embeddedAndRejections() {
        // Sentence with embedded URL: type is TEXT, extractedValue is URL
        val embeddedResult = classifier.classify("check https://a.com now")
        assertEquals(ClipType.TEXT, embeddedResult.type)
        assertEquals("https://a.com", embeddedResult.extractedValue)

        // Non-URLs must remain TEXT without extraction
        assertEquals(ClipType.TEXT, classifier.classify("not a url.").type)
        assertNull(classifier.classify("not a url.").extractedValue)

        assertEquals(ClipType.TEXT, classifier.classify("file.txt").type)
        assertNull(classifier.classify("file.txt").extractedValue)

        // mailto: and tel: are excluded from URL
        val mailtoResult = classifier.classify("mailto:user@example.com")
        assertTrue(mailtoResult.type != ClipType.URL)

        val telResult = classifier.classify("tel:+14155552671")
        assertTrue(telResult.type != ClipType.URL)
    }

    // 3. EMAIL vs UPI tests
    @Test
    fun classify_emailVsUpi_disambiguation() {
        // Valid emails (must contain dot in domain)
        val emails = listOf(
            "a@b.com",
            "user@sub.domain.co.in",
            "john.doe@company.org",
            "contact_us+support@mail.service.net",
        )
        for (email in emails) {
            val result = classifier.classify(email)
            assertEquals("Failed email: $email", ClipType.EMAIL, result.type)
            assertEquals(email, result.extractedValue)
        }

        // Valid UPI VPAs (NO dot after @) and UPI URIs
        val upis = listOf(
            "name@okhdfcbank",
            "9876543210@ybl",
            "merchant@paytm",
            "user.name@icici",
            "upi://pay?pa=test@upi&pn=TestMerchant&am=100",
        )
        for (upi in upis) {
            val result = classifier.classify(upi)
            assertEquals("Failed UPI: $upi", ClipType.UPI, result.type)
            assertEquals(upi, result.extractedValue)
        }
    }

    // 4. PHONE tests
    @Test
    fun classify_phone_validAndInvalid() {
        val validPhones = listOf(
            "+91 98765 43210",
            "+919876543210",
            "098765-43210",
            "09876543210",
            "9876543210",
            "+14155552671",
            "+44 20 7946 0958",
            "+33 1 42 68 55 55",
        )
        for (phone in validPhones) {
            val result = classifier.classify(phone)
            assertEquals("Failed phone: $phone", ClipType.PHONE, result.type)
            assertNotNull("Missing extraction for: $phone", result.extractedValue)
        }

        // Invalid Indian mobile starting digits (must start 6-9)
        val nonMobiles = listOf(
            "5876543210",
            "1234567890",
            "01234567890",
            "4876543210",
        )
        for (nonMobile in nonMobiles) {
            val result = classifier.classify(nonMobile)
            assertEquals("Should not be phone: $nonMobile", ClipType.TEXT, result.type)
        }
    }

    // 5. IFSC tests
    @Test
    fun classify_ifsc_validation() {
        val validIfscs = listOf(
            "HDFC0001234" to "HDFC0001234",
            "sbin0000300" to "SBIN0000300",
            "ICIC0000001" to "ICIC0000001",
            "barb0dbdhar" to "BARB0DBDHAR",
        )
        for ((input, expected) in validIfscs) {
            val result = classifier.classify(input)
            assertEquals("Failed IFSC: $input", ClipType.IFSC, result.type)
            assertEquals(expected, result.extractedValue)
        }

        // 5th character must be '0'
        assertEquals(ClipType.TEXT, classifier.classify("HDFC1001234").type)
        // Length must be 11
        assertEquals(ClipType.TEXT, classifier.classify("HDF0001234").type)
        assertEquals(ClipType.TEXT, classifier.classify("HDFCA001234").type)
    }

    // 6. TRACKING tests
    @Test
    fun classify_tracking_formats() {
        val validTracking = listOf(
            "1Z999AA10123456784" to "1Z999AA10123456784",
            "1z999aa10123456784" to "1Z999AA10123456784",
            "EE123456789IN" to "EE123456789IN",
            "CP123456789US" to "CP123456789US",
            "AWB 9876543210AB" to "9876543210AB",
            "tracking: TRK123456789" to "TRK123456789",
        )
        for ((input, expected) in validTracking) {
            val result = classifier.classify(input)
            assertEquals("Failed tracking: $input", ClipType.TRACKING, result.type)
            assertEquals(expected, result.extractedValue)
        }

        // Bare number strings must NOT be classified as tracking
        assertEquals(ClipType.TEXT, classifier.classify("1234567890").type)
        assertEquals(ClipType.TEXT, classifier.classify("987654321012345").type)
    }

    // 7. Sensitivity tests
    @Test
    fun classify_sensitivity_hints() {
        // Payment Cards (valid Luhn -> POSSIBLE_CARD)
        val cardResult = classifier.classify("4111 1111 1111 1111")
        assertEquals(SensitivityHint.POSSIBLE_CARD, cardResult.sensitivity)
        assertEquals(ClipType.TEXT, cardResult.type) // Card must not be phone or OTP

        val hyphenCard = classifier.classify("4111-1111-1111-1111")
        assertEquals(SensitivityHint.POSSIBLE_CARD, hyphenCard.sensitivity)

        // Invalid Luhn 16 digits: no hint
        val invalidCard = classifier.classify("4111 1111 1111 1112")
        assertEquals(SensitivityHint.NONE, invalidCard.sensitivity)

        // Aadhaar: 12 digits, first 2-9
        val aadhaarGrouped = classifier.classify("2345 6789 0123")
        assertEquals(SensitivityHint.POSSIBLE_AADHAAR, aadhaarGrouped.sensitivity)
        assertEquals(ClipType.TEXT, aadhaarGrouped.type)

        val aadhaarHyphen = classifier.classify("9876-5432-1098")
        assertEquals(SensitivityHint.POSSIBLE_AADHAAR, aadhaarHyphen.sensitivity)

        // PAN: 5 letters, 4 digits, 1 letter
        val panResult = classifier.classify("ABCDE1234F")
        assertEquals(SensitivityHint.POSSIBLE_PAN, panResult.sensitivity)
        assertEquals(ClipType.TEXT, panResult.type)

        val panLower = classifier.classify("abcde1234f")
        assertEquals(SensitivityHint.POSSIBLE_PAN, panLower.sensitivity)

        // Secret tokens
        val githubToken = classifier.classify("ghp_1234567890abcdef1234567890abcdef1234")
        assertEquals(SensitivityHint.POSSIBLE_SECRET, githubToken.sensitivity)

        val openAiToken = classifier.classify("sk-proj-1234567890abcdef1234567890")
        assertEquals(SensitivityHint.POSSIBLE_SECRET, openAiToken.sensitivity)

        val awsKey = classifier.classify("AKIAIOSFODNN7EXAMPLE")
        assertEquals(SensitivityHint.POSSIBLE_SECRET, awsKey.sensitivity)

        val privateKey = classifier.classify(
            "-----BEGIN RSA PRIVATE KEY-----\n" +
                "MIIEowIBAAKCAQEA0\n" +
                "-----END RSA PRIVATE KEY-----",
        )
        assertEquals(SensitivityHint.POSSIBLE_SECRET, privateKey.sensitivity)

        // otpauth:// and otpauth-migration:// whole clip & leading token (case-insensitive)
        val otpAuthLower = classifier.classify("otpauth://totp/GitHub:alice?secret=JBSWY3DPEHPK3PXP")
        assertEquals(ClipType.TEXT, otpAuthLower.type)
        assertEquals(SensitivityHint.POSSIBLE_SECRET, otpAuthLower.sensitivity)

        val otpAuthMixedLeading = classifier.classify("  OTPAUTH://totp/Demo?secret=ABC some extra note")
        assertEquals(ClipType.TEXT, otpAuthMixedLeading.type)
        assertEquals(SensitivityHint.POSSIBLE_SECRET, otpAuthMixedLeading.sensitivity)

        val otpAuthMigration = classifier.classify("OtpAuth-Migration://offline?data=XYZ")
        assertEquals(ClipType.TEXT, otpAuthMigration.type)
        assertEquals(SensitivityHint.POSSIBLE_SECRET, otpAuthMigration.sensitivity)
    }

    // 8. Edge cases tests
    @Test
    fun classify_edgeCases() {
        // Blank and whitespace
        val emptyResult = classifier.classify("")
        assertEquals(ClipType.TEXT, emptyResult.type)
        assertNull(emptyResult.extractedValue)
        assertEquals(SensitivityHint.NONE, emptyResult.sensitivity)

        val wsResult = classifier.classify("   \t  \n  ")
        assertEquals(ClipType.TEXT, wsResult.type)

        // Unicode, Emoji, and Multilingual
        val emojiResult = classifier.classify("Hello World \uD83D\uDE00 \uD83C\uDF89")
        assertEquals(ClipType.TEXT, emojiResult.type)

        val arabicResult = classifier.classify("مرحبا بالعالم")
        assertEquals(ClipType.TEXT, arabicResult.type)

        val hebrewResult = classifier.classify("שלום עולם")
        assertEquals(ClipType.TEXT, hebrewResult.type)

        // Trailing whitespace and newline handling
        val trailingUrl = classifier.classify("  https://example.com  \n")
        assertEquals(ClipType.URL, trailingUrl.type)
        assertEquals("https://example.com", trailingUrl.extractedValue)
    }

    // 9. ReDoS / Performance test
    @Test(timeout = 1000)
    fun classify_performance_largeAdversarialString() {
        // 100,000-character adversarial string with repetitive delimiters and backtracking triggers
        val repeated = "a".repeat(100) + "@" + "b".repeat(100) + "."
        val adversarial = repeated.repeat(500) // 100,500 characters

        val startTime = System.currentTimeMillis()
        val result = classifier.classify(adversarial)
        val elapsed = System.currentTimeMillis() - startTime

        assertEquals(ClipType.TEXT, result.type)
        assertTrue("Analysis took too long ($elapsed ms)", elapsed < 500)
    }
}


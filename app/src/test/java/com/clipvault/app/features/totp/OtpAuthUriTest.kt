package com.clipvault.app.features.totp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OtpAuthUriTest {

    private val valid20ByteSecret = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"

    @Test
    fun parse_fullValidUri_extractsAllFieldsAndPrefersIssuerParam() {
        val uri = "otpauth://totp/OldLabelIssuer:alice%2Bwork@example.com" +
            "?secret=gezd-gnbv%20gy3t%20qojq%20gezd%20gnbv%20gy3t%20qojq" +
            "&issuer=GitHub%20Enterprise" +
            "&algorithm=SHA-256" +
            "&digits=8" +
            "&period=60" +
            "&extraIgnored=hello#fragment"

        val result = OtpAuthUri.parse(uri)
        assertTrue(result is OtpAuthResult.Success)
        val parsed = (result as OtpAuthResult.Success).value

        assertEquals("OldLabelIssuer:alice+work@example.com", parsed.label)
        assertEquals("alice+work@example.com", parsed.accountName)
        assertEquals("GitHub Enterprise", parsed.issuer)
        assertEquals(valid20ByteSecret, parsed.normalizedSecret)
        assertEquals(TotpAlgorithm.SHA256, parsed.config.algorithm)
        assertEquals(8, parsed.config.digits)
        assertEquals(60, parsed.config.periodSeconds)
        assertEquals(20, parsed.secretByteLength)
        assertFalse(parsed.isShortSecretWarning)
        assertFalse(parsed.toString().contains(valid20ByteSecret))
    }

    @Test
    fun parse_fallsBackToLabelPrefixIssuerWhenParamMissing() {
        val uri = "otpauth://totp/Cloudflare:ops@company.org?secret=$valid20ByteSecret"
        val result = OtpAuthUri.parse(uri) as OtpAuthResult.Success
        assertEquals("Cloudflare", result.value.issuer)
        assertEquals("ops@company.org", result.value.accountName)
        assertEquals(TotpConfig(), result.value.config)
    }

    @Test
    fun parse_shortTenByteSecretAcceptedWithWarning() {
        val uri = "otpauth://totp/Demo:me?secret=JBSWY3DPEHPK3PXP"
        val result = OtpAuthUri.parse(uri) as OtpAuthResult.Success
        assertEquals(10, result.value.secretByteLength)
        assertTrue(result.value.isShortSecretWarning)
    }

    @Test
    fun parse_preservesLiteralPlusInPercentDecoding() {
        val uri = "otpauth://totp/Service:user+tag@example.com?secret=$valid20ByteSecret&issuer=My+App"
        val result = OtpAuthUri.parse(uri) as OtpAuthResult.Success
        assertEquals("user+tag@example.com", result.value.accountName)
        assertEquals("My+App", result.value.issuer)
    }

    @Test
    fun parse_rejectsHotpMigrationAndNonOtpAuth() {
        assertEquals(
            OtpAuthError.NOT_SUPPORTED_HOTP,
            (OtpAuthUri.parse("otpauth://hotp/Test:a?secret=$valid20ByteSecret") as OtpAuthResult.Failure).error,
        )
        assertEquals(
            OtpAuthError.NOT_SUPPORTED_YET,
            (OtpAuthUri.parse("otpauth-migration://offline?data=ABC") as OtpAuthResult.Failure).error,
        )
        assertEquals(
            OtpAuthError.NOT_OTPAUTH,
            (OtpAuthUri.parse("https://example.com?secret=$valid20ByteSecret") as OtpAuthResult.Failure).error,
        )
        assertEquals(
            OtpAuthError.EMPTY,
            (OtpAuthUri.parse("   ") as OtpAuthResult.Failure).error,
        )
    }

    @Test
    fun parse_rejectsHostileInputsAndDuplicateSecret() {
        // Oversized > 2000 chars
        val oversized = "otpauth://totp/Test?secret=$valid20ByteSecret&note=" + "a".repeat(2005)
        assertEquals(OtpAuthError.TOO_LONG, (OtpAuthUri.parse(oversized) as OtpAuthResult.Failure).error)

        // > 20 query parameters
        val tooManyParams = buildString {
            append("otpauth://totp/Test?secret=$valid20ByteSecret")
            for (i in 1..22) append("&p$i=v$i")
        }
        assertEquals(
            OtpAuthError.TOO_MANY_PARAMS,
            (OtpAuthUri.parse(tooManyParams) as OtpAuthResult.Failure).error,
        )

        // Duplicate secret param
        val dupSecret = "otpauth://totp/Test?secret=$valid20ByteSecret&secret=$valid20ByteSecret"
        assertEquals(OtpAuthError.DUPLICATE_SECRET, (OtpAuthUri.parse(dupSecret) as OtpAuthResult.Failure).error)

        // Malformed %XX percent encoding
        val badPercent = "otpauth://totp/Test%ZZ?secret=$valid20ByteSecret"
        assertEquals(OtpAuthError.INVALID_FORMAT, (OtpAuthUri.parse(badPercent) as OtpAuthResult.Failure).error)

        val badParamPercent = "otpauth://totp/Test?secret=$valid20ByteSecret&issuer=Bad%2G"
        assertEquals(
            OtpAuthError.INVALID_FORMAT,
            (OtpAuthUri.parse(badParamPercent) as OtpAuthResult.Failure).error,
        )

        // Unsupported config options
        val badAlgoUri = "otpauth://totp/T?secret=$valid20ByteSecret&algorithm=MD5"
        assertEquals(
            OtpAuthError.UNSUPPORTED_ALGORITHM,
            (OtpAuthUri.parse(badAlgoUri) as OtpAuthResult.Failure).error,
        )
        assertEquals(
            OtpAuthError.UNSUPPORTED_DIGITS,
            (OtpAuthUri.parse("otpauth://totp/T?secret=$valid20ByteSecret&digits=9") as OtpAuthResult.Failure).error,
        )
        assertEquals(
            OtpAuthError.UNSUPPORTED_PERIOD,
            (OtpAuthUri.parse("otpauth://totp/T?secret=$valid20ByteSecret&period=5") as OtpAuthResult.Failure).error,
        )
        assertEquals(
            OtpAuthError.MISSING_SECRET,
            (OtpAuthUri.parse("otpauth://totp/T?issuer=Foo") as OtpAuthResult.Failure).error,
        )
    }

    @Test
    fun roundTrip_toOtpAuthUri_andBackThroughParse() {
        val uri = OtpAuthUri.toOtpAuthUri(
            accountName = "alice+dev@example.com",
            secretBase32 = valid20ByteSecret,
            issuer = "GitHub Enterprise",
            config = TotpConfig(algorithm = TotpAlgorithm.SHA512, digits = 7, periodSeconds = 60),
        )
        val reparsed = (OtpAuthUri.parse(uri) as OtpAuthResult.Success).value
        assertEquals("alice+dev@example.com", reparsed.accountName)
        assertEquals("GitHub Enterprise", reparsed.issuer)
        assertEquals(valid20ByteSecret, reparsed.normalizedSecret)
        assertEquals(TotpAlgorithm.SHA512, reparsed.config.algorithm)
        assertEquals(7, reparsed.config.digits)
        assertEquals(60, reparsed.config.periodSeconds)
    }
}

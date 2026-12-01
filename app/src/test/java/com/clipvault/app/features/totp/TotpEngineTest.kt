package com.clipvault.app.features.totp

import com.clipvault.app.core.util.FakeTimeProvider
import com.clipvault.app.data.local.ClearDelay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets

class TotpEngineTest {

    // RFC 4226 / RFC 6238 standard 20-byte ASCII secret "12345678901234567890"
    private val rfcSha1Bytes = "12345678901234567890".toByteArray(StandardCharsets.US_ASCII)

    // RFC 6238 Appendix B 32-byte ASCII secret
    private val rfcSha256Bytes = "12345678901234567890123456789012".toByteArray(StandardCharsets.US_ASCII)

    // RFC 6238 Appendix B 64-byte ASCII secret
    private val rfcSha512Bytes =
        "1234567890123456789012345678901234567890123456789012345678901234".toByteArray(StandardCharsets.US_ASCII)

    private val timeProvider = FakeTimeProvider(59_000L)
    private val engine = TotpEngine(timeProvider)

    @Test
    fun hotp_rfc4226_appendixD_vectors() {
        val expected = listOf(
            "755224",
            "287082",
            "359152",
            "969429",
            "338314",
            "254676",
            "287922",
            "162583",
            "399871",
            "520489",
        )
        expected.forEachIndexed { counter, expectedOtp ->
            val result = engine.generateHotp(
                secretBytes = rfcSha1Bytes,
                counter = counter.toLong(),
                algorithm = TotpAlgorithm.SHA1,
                digits = 6,
            )
            assertTrue(result is TotpResult.Success)
            assertEquals("Mismatch at counter=$counter", expectedOtp, result.getOrNull())
        }
    }

    @Test
    fun totp_rfc6238_appendixB_sha1_8digits() {
        val base32 = Base32Codec.encode(rfcSha1Bytes)
        val config = TotpConfig(algorithm = TotpAlgorithm.SHA1, digits = 8, periodSeconds = 30)
        val handle = engine.openHandle(base32, config).getOrNull()!!

        val vectors = listOf(
            59_000L to "94287082",
            1_111_111_109_000L to "07081804",
            1_111_111_111_000L to "14050471",
            1_234_567_890_000L to "89005924",
            2_000_000_000_000L to "69279037",
            20_000_000_000_000L to "65353130",
        )
        vectors.forEach { (millis, expected) ->
            assertEquals(expected, engine.generate(handle, millis).getOrNull())
        }
        handle.close()
    }

    @Test
    fun totp_rfc6238_appendixB_sha256_8digits() {
        val base32 = Base32Codec.encode(rfcSha256Bytes)
        val config = TotpConfig(algorithm = TotpAlgorithm.SHA256, digits = 8, periodSeconds = 30)
        val handle = engine.openHandle(base32, config).getOrNull()!!

        val vectors = listOf(
            59_000L to "46119246",
            1_111_111_109_000L to "68084774",
            1_111_111_111_000L to "67062674",
            1_234_567_890_000L to "91819424",
            2_000_000_000_000L to "90698825",
            20_000_000_000_000L to "77737706",
        )
        vectors.forEach { (millis, expected) ->
            assertEquals(expected, engine.generate(handle, millis).getOrNull())
        }
        handle.close()
    }

    @Test
    fun totp_rfc6238_appendixB_sha512_8digits() {
        val base32 = Base32Codec.encode(rfcSha512Bytes)
        val config = TotpConfig(algorithm = TotpAlgorithm.SHA512, digits = 8, periodSeconds = 30)
        val handle = engine.openHandle(base32, config).getOrNull()!!

        val vectors = listOf(
            59_000L to "90693936",
            1_111_111_109_000L to "25091201",
            1_111_111_111_000L to "99943326",
            1_234_567_890_000L to "93441116",
            2_000_000_000_000L to "38618901",
            20_000_000_000_000L to "47863826",
        )
        vectors.forEach { (millis, expected) ->
            assertEquals(expected, engine.generate(handle, millis).getOrNull())
        }
        handle.close()
    }

    @Test
    fun base32_handlesFormattingPaddingAndRejections() {
        // Case-insensitive, whitespace & hyphen stripping (16 chars -> 0 '=' pads per RFC 4648)
        val normalized = engine.normalizeSecret(" jbsw-y3dp ehpk 3pxp ")
        assertEquals("JBSWY3DPEHPK3PXP", normalized.getOrNull())

        // Valid RFC 4648 padded 12-byte Base32 (20 chars + 4 '=')
        val normalizedPadded12 = engine.normalizeSecret(" gezdgnbvgy3tqojqgeza==== ")
        assertEquals("GEZDGNBVGY3TQOJQGEZA", normalizedPadded12.getOrNull())

        // Known RFC 4648 decode: JBSWY3DPEHPK3PXP -> 10 bytes
        val tenByteHandle = engine.openHandle("JBSWY3DPEHPK3PXP").getOrNull()!!
        assertEquals(10, tenByteHandle.byteLength)
        assertTrue(tenByteHandle.isShortSecretWarning)
        tenByteHandle.close()

        // 16 bytes -> no short warning
        val padded20Byte = Base32Codec.encode(rfcSha1Bytes, pad = true)
        val twentyHandle = engine.openHandle(padded20Byte).getOrNull()!!
        assertEquals(20, twentyHandle.byteLength)
        assertFalse(twentyHandle.isShortSecretWarning)
        twentyHandle.close()

        // Errors
        assertEquals(TotpError.EMPTY_SECRET, engine.normalizeSecret("   ").errorOrNull())
        assertEquals(TotpError.INVALID_BASE32, engine.normalizeSecret("JBSW1234====").errorOrNull())
        assertEquals(TotpError.INVALID_BASE32, engine.normalizeSecret("JBSW=Y3DP").errorOrNull())
        assertEquals(TotpError.INVALID_BASE32, engine.normalizeSecret("JBSWY3DP=").errorOrNull())

        // Secret length bounds: < 10 rejected, > 128 rejected
        val nineBytes = Base32Codec.encode(ByteArray(9) { 1 })
        assertEquals(TotpError.SECRET_TOO_SHORT, engine.openHandle(nineBytes).errorOrNull())

        val tooLongBytes = Base32Codec.encode(ByteArray(129) { 2 })
        assertEquals(TotpError.SECRET_TOO_LONG, engine.openHandle(tooLongBytes).errorOrNull())
    }

    @Test
    fun boundaryTicks_snapshotAndKeyboardSelection() {
        val base32 = Base32Codec.encode(rfcSha1Bytes)
        val handle = engine.openHandle(base32, TotpConfig()).getOrNull()!!

        // t = 24_999 -> remaining 6s, not expiring soon
        val snap6 = engine.generateSnapshot(handle, 24_999L).getOrNull()!!
        assertEquals(6, snap6.secondsRemaining)
        assertFalse(snap6.isExpiringSoon)

        // t = 25_000 -> remaining 5s, expiring soon
        val snap5 = engine.generateSnapshot(handle, 25_000L).getOrNull()!!
        assertEquals(5, snap5.secondsRemaining)
        assertTrue(snap5.isExpiringSoon)

        // t = 28_000 -> remaining 2s, keyboard uses CURRENT code
        val kbd2 = engine.generateForKeyboard(handle, 28_000L).getOrNull()!!
        assertEquals(2, kbd2.secondsRemaining)
        assertFalse(kbd2.usedNextPeriod)
        assertEquals(snap5.code, kbd2.codeToCommit)

        // t = 29_000 -> remaining 1s (< 2s), keyboard switches to NEXT code
        val kbd1 = engine.generateForKeyboard(handle, 29_000L).getOrNull()!!
        assertEquals(1, kbd1.secondsRemaining)
        assertTrue(kbd1.usedNextPeriod)
        assertEquals(snap5.nextCode, kbd1.codeToCommit)

        // t = 29_999 -> still counter 0, remaining 1s
        val snapLastMs = engine.generateSnapshot(handle, 29_999L).getOrNull()!!
        assertEquals(0L, snapLastMs.counter)
        assertEquals(1, snapLastMs.secondsRemaining)

        // t = 30_000 -> counter rolls to 1, current equals previous nextCode, remaining 30s
        val snapNextWindow = engine.generateSnapshot(handle, 30_000L).getOrNull()!!
        assertEquals(1L, snapNextWindow.counter)
        assertEquals(30, snapNextWindow.secondsRemaining)
        assertFalse(snapNextWindow.isExpiringSoon)
        assertEquals(snap5.nextCode, snapNextWindow.code)

        handle.close()
    }

    @Test
    fun nextSecondDelay_andPeriodVariations() {
        assertEquals(1000L, totpNextSecondDelayMillis(30_000L))
        assertEquals(50L, totpNextSecondDelayMillis(30_999L))
        assertEquals(250L, totpNextSecondDelayMillis(30_750L))

        assertEquals(15, totpSecondsRemaining(0L, periodSeconds = 15))
        assertEquals(1, totpSecondsRemaining(14_999L, periodSeconds = 15))
        assertEquals(60, totpSecondsRemaining(0L, periodSeconds = 60))
        assertEquals(1, totpSecondsRemaining(59_000L, periodSeconds = 60))
    }

    @Test
    fun handleClose_wipesBytesAndBlocksSubsequentGeneration() {
        val secretBase32 = Base32Codec.encode(rfcSha1Bytes)
        val handle = engine.openHandle(secretBase32).getOrNull()!!
        assertFalse(handle.isClosed)
        assertFalse(handle.toString().contains(secretBase32))

        val snap = engine.generateSnapshot(handle, 59_000L).getOrNull()!!
        assertFalse(snap.toString().contains(snap.code))

        val kbd = engine.generateForKeyboard(handle, 59_000L).getOrNull()!!
        assertFalse(kbd.toString().contains(kbd.codeToCommit))

        handle.close()
        assertTrue(handle.isClosed)
        assertEquals(TotpError.SECRET_WIPED, engine.generate(handle, 59_000L).errorOrNull())
        assertEquals(TotpError.SECRET_WIPED, engine.generateSnapshot(handle, 59_000L).errorOrNull())
        assertEquals(TotpError.SECRET_WIPED, engine.generateForKeyboard(handle, 59_000L).errorOrNull())
    }

    @Test
    fun formattingAndClipboardClearCapHelpers() {
        assertEquals("123 456", formatTotpCode("123456", groupDigits = true))
        assertEquals("123 4567", formatTotpCode("1234567", groupDigits = true))
        assertEquals("1234 5678", formatTotpCode("12345678", groupDigits = true))
        assertEquals("123456", formatTotpCode("123456", groupDigits = false))

        assertEquals(ClearDelay.OFF, capTotpClearDelay(ClearDelay.OFF))
        assertEquals(ClearDelay.SEC_15, capTotpClearDelay(ClearDelay.SEC_15))
        assertEquals(ClearDelay.SEC_30, capTotpClearDelay(ClearDelay.SEC_30))
        assertEquals(ClearDelay.SEC_60, capTotpClearDelay(ClearDelay.SEC_60))
        assertEquals(ClearDelay.MIN_2, capTotpClearDelay(ClearDelay.MIN_2))
    }
}


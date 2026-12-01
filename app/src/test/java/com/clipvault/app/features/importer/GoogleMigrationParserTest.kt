package com.clipvault.app.features.importer

import com.clipvault.app.features.totp.Base32Codec
import com.clipvault.app.features.totp.TotpAlgorithm
import com.clipvault.app.features.vault.LoginPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.Base64

class GoogleMigrationParserTest {

    @Test
    fun `decodes standard sha1 totp and multiline sha256 8-digit entries while skipping hotp and md5`() {
        val secret1 = "12345678901234567890".toByteArray(StandardCharsets.US_ASCII)
        val secret2 = "ABCDEFGHIJKLMNOPQRST".toByteArray(StandardCharsets.US_ASCII)

        val uri1 = buildMigrationUri(
            batchSize = 2,
            batchIndex = 0,
            batchId = 777L,
            otps = listOf(
                TestOtp(secret1, "GitHub:alex@example.com", "GitHub", algo = 1, digits = 1, type = 2),
                TestOtp(secret1, "LegacyHOTP:u", "Legacy", algo = 1, digits = 1, type = 1),
            ),
        )
        val uri2 = buildMigrationUri(
            batchSize = 2,
            batchIndex = 1,
            batchId = 777L,
            otps = listOf(
                TestOtp(secret2, "Bank:alex", "Bank", algo = 2, digits = 2, type = 2),
                TestOtp(secret2, "WeakMD5:u", "Weak", algo = 4, digits = 1, type = 2),
            ),
            urlSafeUnpadded = true,
        )

        val res = GoogleMigrationParser.parseText("$uri1\n$uri2")
        assertTrue(res is ParserOutcome.Success)
        val result = (res as ParserOutcome.Success).result
        assertEquals(2, result.entries.size)
        assertTrue(result.missingBatchNotices.isEmpty())

        val first = result.entries[0]
        assertEquals("GitHub", first.title)
        val p1 = first.payload as LoginPayload
        assertEquals("alex@example.com", p1.username)
        assertEquals(Base32Codec.encode(secret1, pad = false), p1.totpSecret)
        assertEquals(TotpAlgorithm.SHA1, p1.totpConfig?.algorithm)
        assertEquals(6, p1.totpConfig?.digits)

        val second = result.entries[1].payload as LoginPayload
        assertEquals(TotpAlgorithm.SHA256, second.totpConfig?.algorithm)
        assertEquals(8, second.totpConfig?.digits)

        assertEquals(1, result.skippedCounts[ImportSkipReason.HOTP_NOT_SUPPORTED])
        assertEquals(1, result.skippedCounts[ImportSkipReason.UNSUPPORTED_ALGORITHM_MD5])
        assertTrue(result.warnings.any { it.reason == ImportWarningReason.HOTP_SKIPPED })
        assertTrue(result.warnings.any { it.reason == ImportWarningReason.MD5_TOTP_SKIPPED })
    }

    @Test
    fun `detects missing migration batches cleanly without blocking valid entries`() {
        val secret1 = "12345678901234567890".toByteArray(StandardCharsets.US_ASCII)
        val partialUri = buildMigrationUri(
            batchSize = 3,
            batchIndex = 0,
            batchId = 42L,
            otps = listOf(TestOtp(secret1, "Cloud:dev", "Cloud", algo = 1, digits = 1, type = 2)),
        )
        val res = GoogleMigrationParser.parseText(partialUri) as ParserOutcome.Success
        assertEquals(1, res.result.entries.size)
        assertEquals(listOf("Batch 2 of 3 missing", "Batch 3 of 3 missing"), res.result.missingBatchNotices)
        assertTrue(res.result.warnings.any { it.reason == ImportWarningReason.MISSING_MIGRATION_BATCH })
    }

    private data class TestOtp(
        val secret: ByteArray,
        val name: String,
        val issuer: String,
        val algo: Int,
        val digits: Int,
        val type: Int,
    )

    private fun buildMigrationUri(
        batchSize: Int,
        batchIndex: Int,
        batchId: Long,
        otps: List<TestOtp>,
        urlSafeUnpadded: Boolean = false,
    ): String {
        val payload = ByteArrayOutputStream()
        for (otp in otps) {
            val item = ByteArrayOutputStream()
            writeBytes(item, 1, otp.secret)
            writeBytes(item, 2, otp.name.toByteArray(StandardCharsets.UTF_8))
            writeBytes(item, 3, otp.issuer.toByteArray(StandardCharsets.UTF_8))
            writeVarintField(item, 4, otp.algo.toLong())
            writeVarintField(item, 5, otp.digits.toLong())
            writeVarintField(item, 6, otp.type.toLong())
            writeBytes(payload, 1, item.toByteArray())
        }
        writeVarintField(payload, 2, 1L)
        writeVarintField(payload, 3, batchSize.toLong())
        writeVarintField(payload, 4, batchIndex.toLong())
        writeVarintField(payload, 5, batchId)
        val b64 = if (urlSafeUnpadded) {
            Base64.getUrlEncoder().withoutPadding().encodeToString(payload.toByteArray())
        } else {
            Base64.getEncoder().encodeToString(payload.toByteArray())
        }
        return "otpauth-migration://offline?data=$b64"
    }

    private fun writeBytes(out: ByteArrayOutputStream, field: Int, data: ByteArray) {
        writeVarintRaw(out, ((field shl 3) or 2).toLong())
        writeVarintRaw(out, data.size.toLong())
        out.write(data)
    }

    private fun writeVarintField(out: ByteArrayOutputStream, field: Int, value: Long) {
        writeVarintRaw(out, ((field shl 3) or 0).toLong())
        writeVarintRaw(out, value)
    }

    private fun writeVarintRaw(out: ByteArrayOutputStream, v0: Long) {
        var v = v0
        while ((v and 0x7FL.inv()) != 0L) {
            out.write(((v and 0x7F) or 0x80).toInt())
            v = v ushr 7
        }
        out.write(v.toInt())
    }
}


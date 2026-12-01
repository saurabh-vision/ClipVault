package com.clipvault.app.security

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CryptoEnvelopeTest {

    @Test
    fun roundTripSerialization_success() {
        val iv = ByteArray(CryptoEnvelope.IV_LENGTH_BYTES) { (it + 1).toByte() }
        val ciphertext = ByteArray(32) { (it * 2).toByte() }

        val envelope = CryptoEnvelope(
            version = CryptoEnvelope.CURRENT_VERSION,
            algorithmId = CryptoEnvelope.ALGORITHM_AES_256_GCM,
            iv = iv,
            ciphertextAndTag = ciphertext,
        )

        val serialized = envelope.toByteArray()
        assertEquals(CryptoEnvelope.HEADER_LENGTH + ciphertext.size, serialized.size)

        val deserializedResult = CryptoEnvelope.parse(serialized)
        assertTrue(deserializedResult is CryptoResult.Success)
        val deserialized = (deserializedResult as CryptoResult.Success).data

        assertEquals(CryptoEnvelope.CURRENT_VERSION, deserialized.version)
        assertEquals(CryptoEnvelope.ALGORITHM_AES_256_GCM, deserialized.algorithmId)
        assertArrayEquals(iv, deserialized.iv)
        assertArrayEquals(ciphertext, deserialized.ciphertextAndTag)
        assertEquals(envelope, deserialized)
    }

    @Test
    fun fromByteArray_tooShort_failsWithMalformed() {
        val tooShort = ByteArray(CryptoEnvelope.MIN_ENVELOPE_LENGTH - 1)
        val result = CryptoEnvelope.parse(tooShort)
        assertTrue(result is CryptoResult.Failure)
        assertEquals(CryptoError.MALFORMED, (result as CryptoResult.Failure).error)
    }

    @Test
    fun fromByteArray_invalidVersion_failsWithUnsupportedVersion() {
        val valid = CryptoEnvelope(
            version = CryptoEnvelope.CURRENT_VERSION,
            algorithmId = CryptoEnvelope.ALGORITHM_AES_256_GCM,
            iv = ByteArray(CryptoEnvelope.IV_LENGTH_BYTES),
            ciphertextAndTag = ByteArray(16),
        ).toByteArray()

        valid[0] = 0x02 // Alter version byte
        val result = CryptoEnvelope.parse(valid)
        assertTrue(result is CryptoResult.Failure)
        assertEquals(CryptoError.UNSUPPORTED_VERSION, (result as CryptoResult.Failure).error)
    }

    @Test
    fun fromByteArray_invalidAlgorithm_failsWithMalformed() {
        val valid = CryptoEnvelope(
            version = CryptoEnvelope.CURRENT_VERSION,
            algorithmId = CryptoEnvelope.ALGORITHM_AES_256_GCM,
            iv = ByteArray(CryptoEnvelope.IV_LENGTH_BYTES),
            ciphertextAndTag = ByteArray(16),
        ).toByteArray()

        valid[1] = 0x99.toByte() // Alter algorithm byte
        val result = CryptoEnvelope.parse(valid)
        assertTrue(result is CryptoResult.Failure)
        assertEquals(CryptoError.MALFORMED, (result as CryptoResult.Failure).error)
    }
}


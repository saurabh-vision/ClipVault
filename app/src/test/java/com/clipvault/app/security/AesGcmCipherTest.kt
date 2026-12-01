package com.clipvault.app.security

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.security.SecureRandom

class AesGcmCipherTest {

    private lateinit var cipher: JcaAesGcmCipher
    private val secureRandom = SecureRandom()

    @Before
    fun setUp() {
        cipher = JcaAesGcmCipher(secureRandom)
    }

    private fun generateKey(): SecretBytes {
        val keyBytes = ByteArray(32)
        secureRandom.nextBytes(keyBytes)
        return SecretBytes.wrapAndWipeSource(keyBytes)
    }

    @Test
    fun encryptDecrypt_roundTrip_succeeds() {
        val key = generateKey()
        val plaintext = "ClipVault AES-GCM Confidential Record".toByteArray(Charsets.UTF_8)
        val aad = "record_metadata".toByteArray(Charsets.UTF_8)

        val encryptResult = cipher.encrypt(key, plaintext, aad)
        assertTrue(encryptResult is CryptoResult.Success)
        val envelope = (encryptResult as CryptoResult.Success).data

        assertEquals(CryptoEnvelope.CURRENT_VERSION, envelope.version)
        assertEquals(CryptoEnvelope.ALGORITHM_AES_256_GCM, envelope.algorithmId)
        assertEquals(CryptoEnvelope.IV_LENGTH_BYTES, envelope.iv.size)

        val decryptResult = cipher.decrypt(key, envelope, aad)
        assertTrue(decryptResult is CryptoResult.Success)
        assertArrayEquals(plaintext, (decryptResult as CryptoResult.Success).data)

        key.wipe()
    }

    @Test
    fun decrypt_withWrongKey_failsTamperedOrWrongKey() {
        val key1 = generateKey()
        val key2 = generateKey()
        val plaintext = "Sensitive user token".toByteArray(Charsets.UTF_8)

        val encryptResult = cipher.encrypt(key1, plaintext)
        val envelope = (encryptResult as CryptoResult.Success).data

        val decryptResult = cipher.decrypt(key2, envelope)
        assertTrue(decryptResult is CryptoResult.Failure)
        assertEquals(CryptoError.WRONG_KEY_OR_TAMPERED, (decryptResult as CryptoResult.Failure).error)

        key1.wipe()
        key2.wipe()
    }

    @Test
    fun decrypt_withTamperedCiphertext_failsTampered() {
        val key = generateKey()
        val plaintext = "Payment card number".toByteArray(Charsets.UTF_8)

        val encryptResult = cipher.encrypt(key, plaintext)
        val envelope = (encryptResult as CryptoResult.Success).data

        // Tamper with first byte of ciphertext
        val tamperedCiphertext = envelope.ciphertextAndTag.copyOf()
        tamperedCiphertext[0] = (tamperedCiphertext[0].toInt() xor 0xFF).toByte()

        val tamperedEnvelope = envelope.copy(ciphertextAndTag = tamperedCiphertext)
        val decryptResult = cipher.decrypt(key, tamperedEnvelope)

        assertTrue(decryptResult is CryptoResult.Failure)
        assertEquals(CryptoError.WRONG_KEY_OR_TAMPERED, (decryptResult as CryptoResult.Failure).error)

        key.wipe()
    }

    @Test
    fun decrypt_withTamperedIv_failsTampered() {
        val key = generateKey()
        val plaintext = "Secret payload".toByteArray(Charsets.UTF_8)

        val encryptResult = cipher.encrypt(key, plaintext)
        val envelope = (encryptResult as CryptoResult.Success).data

        val tamperedIv = envelope.iv.copyOf()
        tamperedIv[0] = (tamperedIv[0].toInt() xor 0x01).toByte()

        val tamperedEnvelope = envelope.copy(iv = tamperedIv)
        val decryptResult = cipher.decrypt(key, tamperedEnvelope)

        assertTrue(decryptResult is CryptoResult.Failure)
        assertEquals(CryptoError.WRONG_KEY_OR_TAMPERED, (decryptResult as CryptoResult.Failure).error)

        key.wipe()
    }

    @Test
    fun decrypt_withMismatchedAad_failsTampered() {
        val key = generateKey()
        val plaintext = "Payload with AAD".toByteArray(Charsets.UTF_8)
        val aadCorrect = "clip_id_42".toByteArray(Charsets.UTF_8)
        val aadTampered = "clip_id_43".toByteArray(Charsets.UTF_8)

        val encryptResult = cipher.encrypt(key, plaintext, aadCorrect)
        val envelope = (encryptResult as CryptoResult.Success).data

        val decryptResult = cipher.decrypt(key, envelope, aadTampered)
        assertTrue(decryptResult is CryptoResult.Failure)
        assertEquals(CryptoError.WRONG_KEY_OR_TAMPERED, (decryptResult as CryptoResult.Failure).error)

        key.wipe()
    }

    @Test
    fun ivGeneration_isUniqueAcrossInvocations() {
        val key = generateKey()
        val plaintext = "Constant plaintext".toByteArray(Charsets.UTF_8)
        val seenIvs = mutableSetOf<String>()

        for (i in 0 until 100) {
            val result = cipher.encrypt(key, plaintext)
            assertTrue(result is CryptoResult.Success)
            val ivHex = (result as CryptoResult.Success).data.iv.joinToString("") { "%02x".format(it) }
            assertFalse("IV collision detected at iteration $i", seenIvs.contains(ivHex))
            seenIvs.add(ivHex)
        }

        key.wipe()
    }
}

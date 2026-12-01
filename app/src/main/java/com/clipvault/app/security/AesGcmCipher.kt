package com.clipvault.app.security

import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.BadPaddingException
import javax.crypto.Cipher
import javax.crypto.IllegalBlockSizeException
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Contract for authenticated symmetric encryption and decryption using AES-256-GCM.
 */
interface AesGcmCipher {

    fun encrypt(
        key: SecretBytes,
        plaintext: ByteArray,
        aad: ByteArray? = null,
    ): CryptoResult<CryptoEnvelope>

    fun decrypt(
        key: SecretBytes,
        envelope: CryptoEnvelope,
        aad: ByteArray? = null,
    ): CryptoResult<ByteArray>
}

/**
 * Standard JCA implementation of [AesGcmCipher] using AES/GCM/NoPadding.
 */
@Singleton
@Suppress("TooGenericExceptionCaught")
class JcaAesGcmCipher @Inject constructor(
    private val secureRandom: SecureRandom,
) : AesGcmCipher {

    constructor() : this(SecureRandom())

    override fun encrypt(
        key: SecretBytes,
        plaintext: ByteArray,
        aad: ByteArray?,
    ): CryptoResult<CryptoEnvelope> {
        val iv = ByteArray(CryptoEnvelope.IV_LENGTH_BYTES)
        secureRandom.nextBytes(iv)
        return encryptInternal(key, plaintext, iv, aad)
    }

    internal fun encryptWithExplicitIv(
        key: SecretBytes,
        plaintext: ByteArray,
        iv: ByteArray,
        aad: ByteArray? = null,
    ): CryptoResult<CryptoEnvelope> {
        return encryptInternal(key, plaintext, iv, aad)
    }

    private fun encryptInternal(
        key: SecretBytes,
        plaintext: ByteArray,
        iv: ByteArray,
        aad: ByteArray?,
    ): CryptoResult<CryptoEnvelope> {
        return try {
            key.useDirect { rawKey ->
                val secretKey = SecretKeySpec(rawKey, KEY_ALGORITHM)
                val spec = GCMParameterSpec(TAG_LENGTH_BITS, iv)
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.ENCRYPT_MODE, secretKey, spec)

                if (aad != null && aad.isNotEmpty()) {
                    cipher.updateAAD(aad)
                }

                val ciphertextAndTag = cipher.doFinal(plaintext)
                CryptoResult.Success(
                    CryptoEnvelope(
                        version = CryptoEnvelope.CURRENT_VERSION,
                        algorithmId = CryptoEnvelope.ALGORITHM_AES_256_GCM,
                        iv = iv,
                        ciphertextAndTag = ciphertextAndTag,
                    ),
                )
            }
        } catch (e: Exception) {
            CryptoResult.Failure(
                error = CryptoError.UNKNOWN,
                message = "Encryption failed: ${e.javaClass.simpleName}",
                cause = e,
            )
        }
    }

    override fun decrypt(
        key: SecretBytes,
        envelope: CryptoEnvelope,
        aad: ByteArray?,
    ): CryptoResult<ByteArray> {
        return try {
            key.useDirect { rawKey ->
                val secretKey = SecretKeySpec(rawKey, KEY_ALGORITHM)
                val spec = GCMParameterSpec(TAG_LENGTH_BITS, envelope.iv)
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, secretKey, spec)

                if (aad != null && aad.isNotEmpty()) {
                    cipher.updateAAD(aad)
                }

                val plaintext = cipher.doFinal(envelope.ciphertextAndTag)
                CryptoResult.Success(plaintext)
            }
        } catch (e: GeneralSecurityException) {
            when (e) {
                is AEADBadTagException,
                is BadPaddingException,
                is IllegalBlockSizeException,
                -> CryptoResult.Failure(
                    error = CryptoError.WRONG_KEY_OR_TAMPERED,
                    message = "Ciphertext authentication failed (invalid key or tampered data)",
                    cause = e,
                )
                else -> CryptoResult.Failure(
                    error = CryptoError.UNKNOWN,
                    message = "Decryption error: ${e.javaClass.simpleName}",
                    cause = e,
                )
            }
        } catch (e: Exception) {
            CryptoResult.Failure(
                error = CryptoError.UNKNOWN,
                message = "Decryption failed unexpectedly: ${e.javaClass.simpleName}",
                cause = e,
            )
        }
    }

    companion object {
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val KEY_ALGORITHM = "AES"
        private const val TAG_LENGTH_BITS = 128
    }
}


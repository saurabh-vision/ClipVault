package com.clipvault.app.security

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class FakeKeystoreProvider(
    private val isStrongBoxSupported: Boolean = false,
) : KeystoreProvider {

    private val keys = mutableMapOf<String, SecretKey>()
    private val secureRandom = SecureRandom()

    override fun ensureKey(alias: String, spec: KeystoreKeySpec): CryptoResult<Unit> {
        if (!keys.containsKey(alias)) {
            val keyGen = KeyGenerator.getInstance("AES")
            keyGen.init(256)
            keys[alias] = keyGen.generateKey()
        }
        return CryptoResult.Success(Unit)
    }

    override fun hasKey(alias: String): Boolean = keys.containsKey(alias)

    override fun deleteKey(alias: String): CryptoResult<Unit> {
        keys.remove(alias)
        return CryptoResult.Success(Unit)
    }

    override fun isStrongBoxBacked(alias: String): Boolean = isStrongBoxSupported

    override fun wrapKey(alias: String, keyToWrap: SecretBytes): CryptoResult<CryptoEnvelope> {
        val secretKey = keys[alias]
            ?: return CryptoResult.Failure(CryptoError.KEY_UNAVAILABLE, "Key not found: $alias")

        return try {
            val iv = ByteArray(12).also { secureRandom.nextBytes(it) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(128, iv))
            val ciphertext = keyToWrap.useDirect { cipher.doFinal(it) }
            CryptoResult.Success(
                CryptoEnvelope(
                    version = CryptoEnvelope.CURRENT_VERSION,
                    algorithmId = CryptoEnvelope.ALGORITHM_AES_256_GCM,
                    iv = iv,
                    ciphertextAndTag = ciphertext,
                ),
            )
        } catch (e: Exception) {
            CryptoResult.Failure(CryptoError.UNKNOWN, "Failed to wrap key", e)
        }
    }

    override fun unwrapKey(alias: String, envelope: CryptoEnvelope): CryptoResult<SecretBytes> {
        val secretKey = keys[alias]
            ?: return CryptoResult.Failure(CryptoError.KEY_UNAVAILABLE, "Key not found: $alias")

        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(128, envelope.iv))
            val plaintext = cipher.doFinal(envelope.ciphertextAndTag)
            CryptoResult.Success(SecretBytes.wrapAndWipeSource(plaintext))
        } catch (e: Exception) {
            CryptoResult.Failure(CryptoError.WRONG_KEY_OR_TAMPERED, "Failed to unwrap key", e)
        }
    }

    override fun initAuthEncryptCipher(alias: String): CryptoResult<Cipher> {
        val secretKey = keys[alias]
            ?: return CryptoResult.Failure(CryptoError.KEY_UNAVAILABLE, "Key not found: $alias")

        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            CryptoResult.Success(cipher)
        } catch (e: Exception) {
            CryptoResult.Failure(CryptoError.UNKNOWN, "Failed to init auth encrypt cipher", e)
        }
    }

    override fun initAuthDecryptCipher(alias: String, iv: ByteArray): CryptoResult<Cipher> {
        val secretKey = keys[alias]
            ?: return CryptoResult.Failure(CryptoError.KEY_UNAVAILABLE, "Key not found: $alias")

        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(128, iv))
            CryptoResult.Success(cipher)
        } catch (e: Exception) {
            CryptoResult.Failure(CryptoError.UNKNOWN, "Failed to init auth decrypt cipher", e)
        }
    }

    override fun wrapWithCipher(cipher: Cipher, keyToWrap: SecretBytes): CryptoResult<CryptoEnvelope> {
        return try {
            val ciphertext = keyToWrap.useDirect { cipher.doFinal(it) }
            val iv = cipher.iv ?: return CryptoResult.Failure(CryptoError.MALFORMED, "Cipher missing IV")
            CryptoResult.Success(
                CryptoEnvelope(
                    version = CryptoEnvelope.CURRENT_VERSION,
                    algorithmId = CryptoEnvelope.ALGORITHM_AES_256_GCM,
                    iv = iv,
                    ciphertextAndTag = ciphertext,
                ),
            )
        } catch (e: Exception) {
            CryptoResult.Failure(CryptoError.UNKNOWN, "Failed to wrap with cipher", e)
        }
    }

    override fun unwrapWithCipher(cipher: Cipher, envelope: CryptoEnvelope): CryptoResult<SecretBytes> {
        return try {
            val plaintext = cipher.doFinal(envelope.ciphertextAndTag)
            CryptoResult.Success(SecretBytes.wrapAndWipeSource(plaintext))
        } catch (e: Exception) {
            CryptoResult.Failure(CryptoError.WRONG_KEY_OR_TAMPERED, "Failed to unwrap with cipher", e)
        }
    }
}


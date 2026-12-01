package com.clipvault.app.security

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import android.security.keystore.UserNotAuthenticatedException
import java.security.KeyFactory
import java.security.KeyStore
import java.security.ProviderException
import javax.crypto.AEADBadTagException
import javax.crypto.BadPaddingException
import javax.crypto.Cipher
import javax.crypto.IllegalBlockSizeException
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Specification for AndroidKeyStore key creation.
 */
sealed interface KeystoreKeySpec {
    data object DbWrapSpec : KeystoreKeySpec
    data object VaultWrapSpec : KeystoreKeySpec
}

/**
 * Contract abstracting AndroidKeyStore operations.
 */
interface KeystoreProvider {

    fun ensureKey(alias: String, spec: KeystoreKeySpec): CryptoResult<Unit>
    fun hasKey(alias: String): Boolean
    fun deleteKey(alias: String): CryptoResult<Unit>
    fun isStrongBoxBacked(alias: String): Boolean
    fun wrapKey(alias: String, keyToWrap: SecretBytes): CryptoResult<CryptoEnvelope>
    fun unwrapKey(alias: String, envelope: CryptoEnvelope): CryptoResult<SecretBytes>
    fun initAuthEncryptCipher(alias: String): CryptoResult<Cipher>
    fun initAuthDecryptCipher(alias: String, iv: ByteArray): CryptoResult<Cipher>
    fun wrapWithCipher(cipher: Cipher, keyToWrap: SecretBytes): CryptoResult<CryptoEnvelope>
    fun unwrapWithCipher(cipher: Cipher, envelope: CryptoEnvelope): CryptoResult<SecretBytes>

    companion object {
        const val DB_WRAP_KEY_ALIAS = "clipvault_db_wrap"
        const val VAULT_WRAP_KEY_ALIAS = "clipvault_vault_wrap"
    }
}

/**
 * Production implementation of [KeystoreProvider] leveraging the hardware-backed AndroidKeyStore.
 */
@Singleton
@Suppress(
    "TooManyFunctions",
    "TooGenericExceptionCaught",
    "InstanceOfCheckForException",
    "UseCheckOrError",
)
class AndroidKeystoreProvider @Inject constructor() : KeystoreProvider {

    private val keyStore: KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply {
        load(null)
    }

    override fun ensureKey(alias: String, spec: KeystoreKeySpec): CryptoResult<Unit> {
        return try {
            if (hasKey(alias)) {
                return CryptoResult.Success(Unit)
            }
            generateKey(alias, spec)
            CryptoResult.Success(Unit)
        } catch (e: Exception) {
            mapKeystoreException(e)
        }
    }

    override fun hasKey(alias: String): Boolean {
        return try {
            keyStore.containsAlias(alias)
        } catch (_: Exception) {
            false
        }
    }

    override fun deleteKey(alias: String): CryptoResult<Unit> {
        return try {
            if (keyStore.containsAlias(alias)) {
                keyStore.deleteEntry(alias)
            }
            CryptoResult.Success(Unit)
        } catch (e: Exception) {
            mapKeystoreException(e)
        }
    }

    override fun isStrongBoxBacked(alias: String): Boolean {
        return try {
            val key = keyStore.getKey(alias, null) as? SecretKey ?: return false
            val factory = KeyFactory.getInstance(key.algorithm, ANDROID_KEYSTORE)
            val keyInfo = factory.getKeySpec(key, KeyInfo::class.java)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                keyInfo.securityLevel == KeyProperties.SECURITY_LEVEL_STRONGBOX
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                @Suppress("DEPRECATION")
                keyInfo.isInsideSecureHardware
            } else {
                @Suppress("DEPRECATION")
                keyInfo.isInsideSecureHardware
            }
        } catch (_: Exception) {
            false
        }
    }

    override fun wrapKey(alias: String, keyToWrap: SecretBytes): CryptoResult<CryptoEnvelope> {
        return try {
            val secretKey = getSecretKey(alias)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            val iv = cipher.iv ?: return CryptoResult.Failure(CryptoError.UNKNOWN, "Cipher IV was null")

            val ciphertextAndTag = keyToWrap.useDirect { rawKey ->
                cipher.doFinal(rawKey)
            }

            CryptoResult.Success(
                CryptoEnvelope(
                    version = CryptoEnvelope.CURRENT_VERSION,
                    algorithmId = CryptoEnvelope.ALGORITHM_AES_256_GCM,
                    iv = iv,
                    ciphertextAndTag = ciphertextAndTag,
                ),
            )
        } catch (e: Exception) {
            mapKeystoreException(e)
        }
    }

    override fun unwrapKey(alias: String, envelope: CryptoEnvelope): CryptoResult<SecretBytes> {
        return try {
            val secretKey = getSecretKey(alias)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(TAG_LENGTH_BITS, envelope.iv))

            val unwrappedBytes = cipher.doFinal(envelope.ciphertextAndTag)
            CryptoResult.Success(SecretBytes.wrapAndWipeSource(unwrappedBytes))
        } catch (e: Exception) {
            mapKeystoreException(e)
        }
    }

    override fun initAuthEncryptCipher(alias: String): CryptoResult<Cipher> {
        return try {
            val secretKey = getSecretKey(alias)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            CryptoResult.Success(cipher)
        } catch (e: Exception) {
            mapKeystoreException(e)
        }
    }

    override fun initAuthDecryptCipher(alias: String, iv: ByteArray): CryptoResult<Cipher> {
        return try {
            val secretKey = getSecretKey(alias)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(TAG_LENGTH_BITS, iv))
            CryptoResult.Success(cipher)
        } catch (e: Exception) {
            mapKeystoreException(e)
        }
    }

    override fun wrapWithCipher(cipher: Cipher, keyToWrap: SecretBytes): CryptoResult<CryptoEnvelope> {
        return try {
            val iv = cipher.iv ?: return CryptoResult.Failure(CryptoError.UNKNOWN, "Cipher IV is missing")
            val ciphertextAndTag = keyToWrap.useDirect { rawKey ->
                cipher.doFinal(rawKey)
            }
            CryptoResult.Success(
                CryptoEnvelope(
                    version = CryptoEnvelope.CURRENT_VERSION,
                    algorithmId = CryptoEnvelope.ALGORITHM_AES_256_GCM,
                    iv = iv,
                    ciphertextAndTag = ciphertextAndTag,
                ),
            )
        } catch (e: Exception) {
            mapKeystoreException(e)
        }
    }

    override fun unwrapWithCipher(cipher: Cipher, envelope: CryptoEnvelope): CryptoResult<SecretBytes> {
        return try {
            val rawKey = cipher.doFinal(envelope.ciphertextAndTag)
            CryptoResult.Success(SecretBytes.wrapAndWipeSource(rawKey))
        } catch (e: Exception) {
            mapKeystoreException(e)
        }
    }

    private fun getSecretKey(alias: String): SecretKey {
        return (keyStore.getKey(alias, null) as? SecretKey)
            ?: throw IllegalStateException("Key alias '$alias' does not exist in AndroidKeyStore")
    }

    private fun generateKey(alias: String, spec: KeystoreKeySpec) {
        when (spec) {
            KeystoreKeySpec.DbWrapSpec -> generateDbWrapKey(alias)
            KeystoreKeySpec.VaultWrapSpec -> generateVaultWrapKey(alias)
        }
    }

    private fun generateDbWrapKey(alias: String) {
        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(KEY_SIZE_BITS)
            .setUserAuthenticationRequired(false)
            .build()

        keyGenerator.init(spec)
        keyGenerator.generateKey()
    }

    private fun generateVaultWrapKey(alias: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                generateVaultWrapKeyInternal(alias, useStrongBox = true)
                return
            } catch (e: Exception) {
                if (e is StrongBoxUnavailableException ||
                    e is ProviderException && e.message?.contains("strongbox", ignoreCase = true) == true
                ) {
                    // Fall back to TEE
                } else {
                    throw e
                }
            }
        }
        generateVaultWrapKeyInternal(alias, useStrongBox = false)
    }

    private fun generateVaultWrapKeyInternal(alias: String, useStrongBox: Boolean) {
        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val builder = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(KEY_SIZE_BITS)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(false)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setUserAuthenticationParameters(
                0,
                KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL,
            )
        } else {
            @Suppress("DEPRECATION")
            builder.setUserAuthenticationValidityDurationSeconds(-1)
        }

        if (useStrongBox && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            builder.setIsStrongBoxBacked(true)
        }

        keyGenerator.init(builder.build())
        keyGenerator.generateKey()
    }

    private fun <T> mapKeystoreException(e: Exception): CryptoResult<T> {
        val error = when (e) {
            is KeyPermanentlyInvalidatedException -> CryptoError.KEY_INVALIDATED
            is UserNotAuthenticatedException -> CryptoError.AUTH_REQUIRED
            is AEADBadTagException,
            is BadPaddingException,
            is IllegalBlockSizeException,
            -> CryptoError.WRONG_KEY_OR_TAMPERED
            else -> CryptoError.KEY_UNAVAILABLE
        }
        return CryptoResult.Failure(
            error = error,
            message = "AndroidKeyStore operation failed: ${e.javaClass.simpleName}",
            cause = e,
        )
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val KEY_SIZE_BITS = 256
        private const val TAG_LENGTH_BITS = 128
    }
}


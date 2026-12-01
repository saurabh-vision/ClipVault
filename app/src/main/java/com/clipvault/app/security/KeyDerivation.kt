package com.clipvault.app.security

import com.clipvault.app.di.DefaultDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.ceil

/**
 * Key derivation interfaces and standard cryptographic implementations for PBKDF2 and HKDF.
 */
interface KeyDerivation {

    suspend fun deriveFromPassphrase(
        passphrase: CharArray,
        salt: ByteArray,
        iterations: Int = DEFAULT_PBKDF2_ITERATIONS,
        keyLengthBits: Int = DEFAULT_KEY_LENGTH_BITS,
    ): SecretBytes

    fun deriveSubkey(
        ikm: SecretBytes,
        salt: ByteArray? = null,
        info: ByteArray? = null,
        outputLengthBytes: Int = DEFAULT_KEY_LENGTH_BYTES,
    ): SecretBytes

    companion object {
        const val DEFAULT_PBKDF2_ITERATIONS: Int = 600_000
        const val DEFAULT_KEY_LENGTH_BITS: Int = 256
        const val DEFAULT_KEY_LENGTH_BYTES: Int = 32
        const val SALT_LENGTH_BYTES: Int = 16

        val INFO_ENTRIES: ByteArray = "clipvault_vault_entries".toByteArray(Charsets.UTF_8)
        val INFO_BACKUP: ByteArray = "clipvault_vault_backup".toByteArray(Charsets.UTF_8)
        val INFO_KEY_CHECK: ByteArray = "clipvault_vault_keycheck".toByteArray(Charsets.UTF_8)
    }
}

/**
 * Production implementation of [KeyDerivation] using standard JCA PBKDF2 and HKDF-SHA256.
 */
@Singleton
class DefaultKeyDerivation @Inject constructor(
    @param:DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
) : KeyDerivation {

    constructor() : this(Dispatchers.Default)

    override suspend fun deriveFromPassphrase(
        passphrase: CharArray,
        salt: ByteArray,
        iterations: Int,
        keyLengthBits: Int,
    ): SecretBytes = withContext(defaultDispatcher) {
        val keySpec = PBEKeySpec(passphrase, salt, iterations, keyLengthBits)
        try {
            val factory = SecretKeyFactory.getInstance(PBKDF2_ALGORITHM)
            val derived = factory.generateSecret(keySpec).encoded
            SecretBytes.wrapAndWipeSource(derived)
        } finally {
            keySpec.clearPassword()
        }
    }

    override fun deriveSubkey(
        ikm: SecretBytes,
        salt: ByteArray?,
        info: ByteArray?,
        outputLengthBytes: Int,
    ): SecretBytes {
        val prk = hkdfExtract(ikm, salt)
        val okm = try {
            hkdfExpand(prk, info, outputLengthBytes)
        } finally {
            prk.wipe()
        }
        return SecretBytes.wrapAndWipeSource(okm)
    }

    private fun hkdfExtract(ikm: SecretBytes, salt: ByteArray?): SecretBytes {
        val effectiveSalt = if (salt == null || salt.isEmpty()) {
            ByteArray(HMAC_SHA256_HASH_LEN)
        } else {
            salt
        }

        val mac = Mac.getInstance(HMAC_SHA256_ALGORITHM)
        mac.init(SecretKeySpec(effectiveSalt, HMAC_SHA256_ALGORITHM))

        val prkBytes = ikm.useDirect { rawKey ->
            mac.doFinal(rawKey)
        }
        return SecretBytes.wrapAndWipeSource(prkBytes)
    }

    private fun hkdfExpand(prk: SecretBytes, info: ByteArray?, lengthBytes: Int): ByteArray {
        require(lengthBytes <= 255 * HMAC_SHA256_HASH_LEN) { "Requested HKDF length is too large" }

        val n = ceil(lengthBytes.toDouble() / HMAC_SHA256_HASH_LEN).toInt()
        val okm = ByteArray(lengthBytes)
        val safeInfo = info ?: ByteArray(0)

        var tPrev = ByteArray(0)
        var bytesWritten = 0

        prk.useDirect { rawPrk ->
            val mac = Mac.getInstance(HMAC_SHA256_ALGORITHM)
            val prkKey = SecretKeySpec(rawPrk, HMAC_SHA256_ALGORITHM)

            for (i in 1..n) {
                mac.init(prkKey)
                if (tPrev.isNotEmpty()) {
                    mac.update(tPrev)
                }
                mac.update(safeInfo)
                mac.update(i.toByte())

                tPrev = mac.doFinal()
                val copyLen = minOf(tPrev.size, lengthBytes - bytesWritten)
                System.arraycopy(tPrev, 0, okm, bytesWritten, copyLen)
                bytesWritten += copyLen
            }
        }

        return okm
    }

    companion object {
        private const val PBKDF2_ALGORITHM = "PBKDF2WithHmacSHA256"
        private const val HMAC_SHA256_ALGORITHM = "HmacSHA256"
        private const val HMAC_SHA256_HASH_LEN = 32
    }
}


package com.clipvault.app.security

import com.clipvault.app.features.vault.VaultEntryType
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.Arrays

/**
 * Standard typed errors emitted by the ClipVault cryptographic subsystem.
 */
enum class CryptoError {
    WRONG_KEY_OR_TAMPERED,
    UNSUPPORTED_VERSION,
    MALFORMED,
    KEY_UNAVAILABLE,
    AUTH_REQUIRED,
    KEY_INVALIDATED,
    UNSUPPORTED_DEVICE,
    THROTTLED,
    WEAK_PASSPHRASE,
    UNKNOWN,
}

/**
 * Robust sealed result container ensuring the crypto layer never leaks raw platform exceptions to callers.
 */
sealed interface CryptoResult<out T> {

    data class Success<T>(val data: T) : CryptoResult<T>

    data class Failure(
        val error: CryptoError,
        val message: String? = null,
        val cause: Throwable? = null,
    ) : CryptoResult<Nothing> {
        override fun toString(): String = "CryptoResult.Failure(error=$error, message=$message)"
    }

    val isSuccess: Boolean
        get() = this is Success

    val isFailure: Boolean
        get() = this is Failure

    fun getOrNull(): T? = when (this) {
        is Success -> data
        is Failure -> null
    }

    fun getOrThrow(): T = when (this) {
        is Success -> data
        is Failure -> throw IllegalStateException("Crypto operation failed: $error - $message", cause)
    }
}

inline fun <T, R> CryptoResult<T>.map(transform: (T) -> R): CryptoResult<R> = when (this) {
    is CryptoResult.Success -> CryptoResult.Success(transform(data))
    is CryptoResult.Failure -> this
}

inline fun <T, R> CryptoResult<T>.flatMap(transform: (T) -> CryptoResult<R>): CryptoResult<R> = when (this) {
    is CryptoResult.Success -> transform(data)
    is CryptoResult.Failure -> this
}

/**
 * Memory-conscious wrapper around sensitive raw cryptographic key material.
 */
class SecretBytes(rawBytes: ByteArray) : AutoCloseable {

    private val payload: ByteArray = rawBytes.clone()

    @Volatile
    var isWiped: Boolean = false
        private set

    val size: Int
        get() = useDirect { it.size }

    fun copyBytes(): ByteArray {
        check(!isWiped) { "SecretBytes has already been wiped" }
        return payload.clone()
    }

    fun <T> useDirect(block: (ByteArray) -> T): T {
        check(!isWiped) { "SecretBytes has already been wiped" }
        return block(payload)
    }

    fun wipe() {
        if (!isWiped) {
            Arrays.fill(payload, 0.toByte())
            isWiped = true
        }
    }

    override fun close() {
        wipe()
    }

    fun constantTimeEquals(other: SecretBytes): Boolean {
        if (isWiped || other.isWiped) return false
        return MessageDigest.isEqual(this.payload, other.payload)
    }

    override fun toString(): String = "SecretBytes(size=${payload.size}, wiped=$isWiped)"

    override fun hashCode(): Int = System.identityHashCode(this)

    override fun equals(other: Any?): Boolean = this === other

    companion object {
        fun wrapAndWipeSource(source: ByteArray): SecretBytes {
            val secret = SecretBytes(source)
            Arrays.fill(source, 0.toByte())
            return secret
        }
    }
}

fun CharArray.wipe() {
    Arrays.fill(this, '\u0000')
}

/**
 * Self-describing versioned binary envelope for authenticated encrypted payloads.
 */
data class CryptoEnvelope(
    val version: Byte = CURRENT_VERSION,
    val algorithmId: Byte = ALGORITHM_AES_256_GCM,
    val iv: ByteArray,
    val ciphertextAndTag: ByteArray,
) {
    fun toByteArray(): ByteArray {
        val output = ByteArray(HEADER_LENGTH + ciphertextAndTag.size)
        output[0] = version
        output[1] = algorithmId
        System.arraycopy(iv, 0, output, 2, IV_LENGTH_BYTES)
        System.arraycopy(ciphertextAndTag, 0, output, HEADER_LENGTH, ciphertextAndTag.size)
        return output
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CryptoEnvelope) return false
        return version == other.version &&
            algorithmId == other.algorithmId &&
            iv.contentEquals(other.iv) &&
            ciphertextAndTag.contentEquals(other.ciphertextAndTag)
    }

    override fun hashCode(): Int {
        var result = version.toInt()
        result = 31 * result + algorithmId.toInt()
        result = 31 * result + iv.contentHashCode()
        result = 31 * result + ciphertextAndTag.contentHashCode()
        return result
    }

    companion object {
        const val CURRENT_VERSION: Byte = 0x01
        const val ALGORITHM_AES_256_GCM: Byte = 0x01
        const val IV_LENGTH_BYTES: Int = 12
        const val TAG_LENGTH_BYTES: Int = 16
        const val HEADER_LENGTH: Int = 2 + IV_LENGTH_BYTES
        const val MIN_ENVELOPE_LENGTH: Int = HEADER_LENGTH + TAG_LENGTH_BYTES

        fun parse(bytes: ByteArray): CryptoResult<CryptoEnvelope> {
            if (bytes.size < MIN_ENVELOPE_LENGTH) {
                return CryptoResult.Failure(
                    error = CryptoError.MALFORMED,
                    message = "Envelope size ${bytes.size} bytes is below minimum $MIN_ENVELOPE_LENGTH",
                )
            }

            val version = bytes[0]
            if (version != CURRENT_VERSION) {
                return CryptoResult.Failure(
                    error = CryptoError.UNSUPPORTED_VERSION,
                    message = "Unsupported envelope version: $version (expected $CURRENT_VERSION)",
                )
            }

            val algorithmId = bytes[1]
            if (algorithmId != ALGORITHM_AES_256_GCM) {
                return CryptoResult.Failure(
                    error = CryptoError.MALFORMED,
                    message = "Unsupported algorithm identifier: $algorithmId",
                )
            }

            val iv = ByteArray(IV_LENGTH_BYTES)
            System.arraycopy(bytes, 2, iv, 0, IV_LENGTH_BYTES)

            val ciphertextLength = bytes.size - HEADER_LENGTH
            val ciphertextAndTag = ByteArray(ciphertextLength)
            System.arraycopy(bytes, HEADER_LENGTH, ciphertextAndTag, 0, ciphertextLength)

            return CryptoResult.Success(
                CryptoEnvelope(
                    version = version,
                    algorithmId = algorithmId,
                    iv = iv,
                    ciphertextAndTag = ciphertextAndTag,
                ),
            )
        }
    }
}

/**
 * Computes deterministic Associated Authenticated Data (AAD) for vault entry encryption.
 */
object VaultAad {
    fun compute(id: Long, type: VaultEntryType): ByteArray {
        val typeBytes = type.name.toByteArray(Charsets.UTF_8)
        val buffer = ByteBuffer.allocate(java.lang.Long.BYTES + typeBytes.size)
        buffer.putLong(id)
        buffer.put(typeBytes)
        return buffer.array()
    }
}


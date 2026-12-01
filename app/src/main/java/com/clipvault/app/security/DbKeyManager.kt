package com.clipvault.app.security

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manages lifecycle and unwrapping of the 256-bit symmetric Room database key.
 *
 * Security Invariants:
 * 1. The wrapped DB key is stored in [Context.noBackupFilesDir] to prevent backup/restore leakage.
 * 2. If the wrapped blob is corrupted or the Keystore wrapping key is missing (e.g. after cloud restore
 *    to a new device), this manager fails closed with a typed [CryptoError].
 * 3. It NEVER silently regenerates a new key over existing encrypted database files, which would cause
 *    catastrophic, unrecoverable data loss.
 */
@Singleton
@Suppress("TooGenericExceptionCaught")
class DbKeyManager internal constructor(
    private val context: Context?,
    private val keystoreProvider: KeystoreProvider,
    private val secureRandom: SecureRandom,
    private val storageDir: File?,
) {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        keystoreProvider: KeystoreProvider,
        secureRandom: SecureRandom = SecureRandom(),
    ) : this(
        context = context,
        keystoreProvider = keystoreProvider,
        secureRandom = secureRandom,
        storageDir = null,
    )

    internal constructor(
        storageDir: File,
        keystoreProvider: KeystoreProvider,
        secureRandom: SecureRandom = SecureRandom(),
    ) : this(
        context = null,
        keystoreProvider = keystoreProvider,
        secureRandom = secureRandom,
        storageDir = storageDir,
    )

    private val lock = Any()
    private val keyFile: File by lazy {
        File(storageDir ?: context!!.noBackupFilesDir, DB_KEY_FILE_NAME)
    }

    /**
     * Retrieves the existing 256-bit database encryption key, or creates and wraps a new one
     * on the very first execution.
     */
    fun getOrCreateDbKey(): CryptoResult<SecretBytes> = synchronized(lock) {
        if (keyFile.exists()) {
            return unwrapExistingDbKey()
        }

        // Generate a new 256-bit key
        val rawKey = ByteArray(DB_KEY_LENGTH_BYTES)
        secureRandom.nextBytes(rawKey)
        val secretKey = SecretBytes.wrapAndWipeSource(rawKey)

        try {
            // Ensure the wrapping key exists in AndroidKeyStore
            val ensureResult = keystoreProvider.ensureKey(
                alias = KeystoreProvider.DB_WRAP_KEY_ALIAS,
                spec = KeystoreKeySpec.DbWrapSpec,
            )
            if (ensureResult.isFailure) {
                return CryptoResult.Failure(
                    error = (ensureResult as CryptoResult.Failure).error,
                    message = "Failed to ensure DB wrap key in Keystore",
                    cause = ensureResult.cause,
                )
            }

            // Wrap with the Keystore key
            val wrapResult = keystoreProvider.wrapKey(KeystoreProvider.DB_WRAP_KEY_ALIAS, secretKey)
            if (wrapResult.isFailure) {
                return CryptoResult.Failure(
                    error = (wrapResult as CryptoResult.Failure).error,
                    message = "Failed to wrap new DB key",
                    cause = wrapResult.cause,
                )
            }

            val envelope = (wrapResult as CryptoResult.Success).data
            persistEnvelopeAtomically(envelope)

            return CryptoResult.Success(secretKey)
        } catch (e: Exception) {
            secretKey.wipe()
            return CryptoResult.Failure(
                error = CryptoError.UNKNOWN,
                message = "Failed to create and persist DB key: ${e.javaClass.simpleName}",
                cause = e,
            )
        }
    }

    /**
     * Unconditionally deletes the persisted database key and its Keystore wrapping key.
     * CAUTION: Strictly intended for empty database initialization or complete app data wipe.
     */
    fun resetDbKey(): CryptoResult<Unit> = synchronized(lock) {
        if (keyFile.exists()) {
            keyFile.delete()
        }
        return keystoreProvider.deleteKey(KeystoreProvider.DB_WRAP_KEY_ALIAS)
    }

    private fun unwrapExistingDbKey(): CryptoResult<SecretBytes> {
        val bytes = try {
            FileInputStream(keyFile).use { it.readBytes() }
        } catch (e: Exception) {
            return CryptoResult.Failure(
                error = CryptoError.MALFORMED,
                message = "Could not read DB key file",
                cause = e,
            )
        }

        val parseResult = CryptoEnvelope.parse(bytes)
        if (parseResult.isFailure) {
            return CryptoResult.Failure(
                error = (parseResult as CryptoResult.Failure).error,
                message = "DB key file is malformed or corrupted",
                cause = parseResult.cause,
            )
        }

        val envelope = (parseResult as CryptoResult.Success).data
        return keystoreProvider.unwrapKey(KeystoreProvider.DB_WRAP_KEY_ALIAS, envelope)
    }

    private fun persistEnvelopeAtomically(envelope: CryptoEnvelope) {
        val bytes = envelope.toByteArray()
        val tempFile = File(keyFile.parentFile, "$DB_KEY_FILE_NAME.tmp")

        FileOutputStream(tempFile).use { out ->
            out.write(bytes)
            out.flush()
        }

        if (!tempFile.renameTo(keyFile)) {
            tempFile.copyTo(keyFile, overwrite = true)
            tempFile.delete()
        }
    }

    companion object {
        const val DB_KEY_FILE_NAME = "clipvault_db_key.bin"
        const val DB_KEY_LENGTH_BYTES = 32
    }
}


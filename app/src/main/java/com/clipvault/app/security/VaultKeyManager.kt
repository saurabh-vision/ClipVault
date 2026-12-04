package com.clipvault.app.security

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manages the generation, passphrase and Keystore wraps, verification, and unlocking of the
 * Vault Master Key (VMK).
 */
@Singleton
@Suppress("TooManyFunctions", "LongParameterList")
class VaultKeyManager internal constructor(
    private val context: Context?,
    private val keystoreProvider: KeystoreProvider,
    private val aesGcmCipher: AesGcmCipher,
    private val keyDerivation: KeyDerivation,
    private val attemptLimiter: PassphraseAttemptLimiter,
    private val secureRandom: SecureRandom,
    private val storageDir: File?,
) {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        keystoreProvider: KeystoreProvider,
        aesGcmCipher: AesGcmCipher,
        keyDerivation: KeyDerivation,
        attemptLimiter: PassphraseAttemptLimiter,
        secureRandom: SecureRandom = SecureRandom(),
    ) : this(
        context = context,
        keystoreProvider = keystoreProvider,
        aesGcmCipher = aesGcmCipher,
        keyDerivation = keyDerivation,
        attemptLimiter = attemptLimiter,
        secureRandom = secureRandom,
        storageDir = null,
    )

    internal constructor(
        storageDir: File,
        keystoreProvider: KeystoreProvider,
        aesGcmCipher: AesGcmCipher,
        keyDerivation: KeyDerivation,
        attemptLimiter: PassphraseAttemptLimiter,
        secureRandom: SecureRandom = SecureRandom(),
    ) : this(
        context = null,
        keystoreProvider = keystoreProvider,
        aesGcmCipher = aesGcmCipher,
        keyDerivation = keyDerivation,
        attemptLimiter = attemptLimiter,
        secureRandom = secureRandom,
        storageDir = storageDir,
    )

    private val lock = Any()
    private val keyFile: File by lazy {
        File(storageDir ?: context!!.noBackupFilesDir, VAULT_KEY_FILE_NAME)
    }

    fun isVaultSetUp(): Boolean = synchronized(lock) {
        val backupFile = File(keyFile.parentFile, "${keyFile.name}.bak")
        (keyFile.exists() && keyFile.length() > 0) || (backupFile.exists() && backupFile.length() > 0)
    }

    suspend fun createVault(
        passphrase: CharArray,
        keystoreCipher: Cipher? = null,
        pbkdf2Iterations: Int = KeyDerivation.DEFAULT_PBKDF2_ITERATIONS,
    ): CryptoResult<Unit> {
        val strength = PassphraseQualityHelper.evaluate(passphrase)
        if (!strength.isAcceptable) {
            return CryptoResult.Failure(
                error = CryptoError.WEAK_PASSPHRASE,
                message = strength.rejectionReason ?: "Passphrase does not meet security criteria",
            )
        }

        val vmkBytes = ByteArray(VMK_LENGTH_BYTES)
        secureRandom.nextBytes(vmkBytes)
        val vmk = SecretBytes.wrapAndWipeSource(vmkBytes)

        val salt = ByteArray(VaultKeyFile.SALT_LENGTH)
        secureRandom.nextBytes(salt)

        try {
            val kek = keyDerivation.deriveFromPassphrase(
                passphrase = passphrase,
                salt = salt,
                iterations = pbkdf2Iterations,
            )

            val passWrapResult = try {
                vmk.useDirect { rawVmk ->
                    aesGcmCipher.encrypt(kek, rawVmk)
                }
            } finally {
                kek.wipe()
            }
            if (passWrapResult.isFailure) {
                return CryptoResult.Failure(
                    error = (passWrapResult as CryptoResult.Failure).error,
                    message = "Failed to wrap VMK with passphrase KEK",
                    cause = passWrapResult.cause,
                )
            }

            val keystoreWrapEnvelope = if (keystoreCipher != null) {
                val wrapResult = keystoreProvider.wrapWithCipher(keystoreCipher, vmk)
                if (wrapResult.isFailure) {
                    return CryptoResult.Failure(
                        error = (wrapResult as CryptoResult.Failure).error,
                        message = "Failed to wrap VMK with Keystore cipher",
                        cause = wrapResult.cause,
                    )
                }
                (wrapResult as CryptoResult.Success).data
            } else {
                null
            }

            val checkSubkey = keyDerivation.deriveSubkey(
                ikm = vmk,
                salt = null,
                info = KeyDerivation.INFO_KEY_CHECK,
            )
            val keyCheckResult = try {
                aesGcmCipher.encrypt(checkSubkey, KEY_CHECK_PLAINTEXT)
            } finally {
                checkSubkey.wipe()
            }
            if (keyCheckResult.isFailure) {
                return CryptoResult.Failure(
                    error = (keyCheckResult as CryptoResult.Failure).error,
                    message = "Failed to create vault key check token",
                    cause = keyCheckResult.cause,
                )
            }

            val vaultFile = VaultKeyFile(
                version = VaultKeyFile.CURRENT_VERSION,
                kdfId = VaultKeyFile.KDF_PBKDF2_SHA256,
                kdfIterations = pbkdf2Iterations,
                salt = salt,
                passphraseWrappedVmk = (passWrapResult as CryptoResult.Success).data,
                keystoreWrappedVmk = keystoreWrapEnvelope,
                keyCheckEnvelope = (keyCheckResult as CryptoResult.Success).data,
            )

            return synchronized(lock) {
                if (keyFile.exists() && keyFile.length() > 0) {
                    CryptoResult.Failure(
                        error = CryptoError.MALFORMED,
                        message = "Vault key file already exists; will not silently overwrite",
                    )
                } else {
                    VaultKeyFile.writeAtomically(keyFile, vaultFile)
                }
            }
        } finally {
            vmk.wipe()
        }
    }

    suspend fun unlockWithPassphrase(passphrase: CharArray): CryptoResult<VaultSession> {
        if (attemptLimiter.isThrottled()) {
            val remaining = attemptLimiter.getRemainingThrottleMillis()
            return CryptoResult.Failure(
                error = CryptoError.THROTTLED,
                message = "Too many failed attempts. Try again in ${remaining / 1000} seconds.",
            )
        }

        val fileResult = synchronized(lock) {
            VaultKeyFile.readFromFile(keyFile)
        }
        if (fileResult.isFailure) {
            return CryptoResult.Failure(
                error = (fileResult as CryptoResult.Failure).error,
                message = fileResult.message,
                cause = fileResult.cause,
            )
        }

        val vaultKeyFile = (fileResult as CryptoResult.Success).data

        val kek = keyDerivation.deriveFromPassphrase(
            passphrase = passphrase,
            salt = vaultKeyFile.salt,
            iterations = vaultKeyFile.kdfIterations,
        )

        val vmkResult = try {
            val decryptedVmkBytesResult = aesGcmCipher.decrypt(
                key = kek,
                envelope = vaultKeyFile.passphraseWrappedVmk,
            )
            if (decryptedVmkBytesResult.isFailure) {
                attemptLimiter.recordFailure()
                return CryptoResult.Failure(
                    error = CryptoError.WRONG_KEY_OR_TAMPERED,
                    message = "Incorrect passphrase",
                )
            }
            SecretBytes.wrapAndWipeSource((decryptedVmkBytesResult as CryptoResult.Success).data)
        } finally {
            kek.wipe()
        }

        if (!verifyKeyCheck(vmkResult, vaultKeyFile.keyCheckEnvelope)) {
            vmkResult.wipe()
            attemptLimiter.recordFailure()
            return CryptoResult.Failure(
                error = CryptoError.WRONG_KEY_OR_TAMPERED,
                message = "Vault key verification failed",
            )
        }

        attemptLimiter.recordSuccess()
        return CryptoResult.Success(
            VaultSession(
                vmk = vmkResult,
                aesGcmCipher = aesGcmCipher,
                keyDerivation = keyDerivation,
            ),
        )
    }

    fun unlockWithKeystore(authenticatedCipher: Cipher): CryptoResult<VaultSession> = synchronized(lock) {
        val fileResult = VaultKeyFile.readFromFile(keyFile)
        if (fileResult.isFailure) {
            return CryptoResult.Failure(
                error = (fileResult as CryptoResult.Failure).error,
                message = fileResult.message,
                cause = fileResult.cause,
            )
        }

        val vaultKeyFile = (fileResult as CryptoResult.Success).data
        val keystoreEnvelope = vaultKeyFile.keystoreWrappedVmk
            ?: return CryptoResult.Failure(
                error = CryptoError.KEY_UNAVAILABLE,
                message = "Biometric unlock is not enabled for this vault",
            )

        val unwrapResult = keystoreProvider.unwrapWithCipher(authenticatedCipher, keystoreEnvelope)
        if (unwrapResult.isFailure) {
            return unwrapResult.map { null!! }
        }

        val vmk = (unwrapResult as CryptoResult.Success).data
        if (!verifyKeyCheck(vmk, vaultKeyFile.keyCheckEnvelope)) {
            vmk.wipe()
            return CryptoResult.Failure(
                error = CryptoError.WRONG_KEY_OR_TAMPERED,
                message = "Keystore unwrap verification failed",
            )
        }

        attemptLimiter.recordSuccess()
        return CryptoResult.Success(
            VaultSession(
                vmk = vmk,
                aesGcmCipher = aesGcmCipher,
                keyDerivation = keyDerivation,
            ),
        )
    }

    fun enableBiometricUnlock(
        session: VaultSession,
        authenticatedCipher: Cipher,
    ): CryptoResult<Unit> = synchronized(lock) {
        if (session.isLocked) {
            return CryptoResult.Failure(CryptoError.AUTH_REQUIRED, "Vault session is locked")
        }

        val fileResult = VaultKeyFile.readFromFile(keyFile)
        if (fileResult.isFailure) return fileResult.map { }
        val currentFile = (fileResult as CryptoResult.Success).data

        val wrapResult = session.wrapVmkWithKeystore(keystoreProvider, authenticatedCipher)
        if (wrapResult.isFailure) return wrapResult.map { }
        val wrapEnvelope = (wrapResult as CryptoResult.Success).data

        val updatedFile = currentFile.copy(keystoreWrappedVmk = wrapEnvelope)
        return VaultKeyFile.writeAtomically(keyFile, updatedFile)
    }

    fun isBiometricEnabled(): Boolean = synchronized(lock) {
        val fileResult = VaultKeyFile.readFromFile(keyFile)
        if (fileResult.isFailure) return false
        (fileResult as CryptoResult.Success).data.keystoreWrappedVmk != null
    }

    fun getKeystoreWrapEnvelope(): CryptoResult<CryptoEnvelope> = synchronized(lock) {
        val fileResult = VaultKeyFile.readFromFile(keyFile)
        if (fileResult.isFailure) return fileResult.map { null!! }
        val envelope = (fileResult as CryptoResult.Success).data.keystoreWrappedVmk
        return if (envelope != null) {
            CryptoResult.Success(envelope)
        } else {
            CryptoResult.Failure(CryptoError.KEY_UNAVAILABLE, "Biometric unlock not enabled")
        }
    }

    fun prepareBiometricEncryptCipher(): CryptoResult<Cipher> {
        val ensureResult = keystoreProvider.ensureKey(
            KeystoreProvider.VAULT_WRAP_KEY_ALIAS,
            KeystoreKeySpec.VaultWrapSpec,
        )
        if (ensureResult.isFailure) return ensureResult.map { null!! }
        return keystoreProvider.initAuthEncryptCipher(KeystoreProvider.VAULT_WRAP_KEY_ALIAS)
    }

    fun prepareBiometricDecryptCipher(): CryptoResult<Cipher> {
        val envelopeResult = getKeystoreWrapEnvelope()
        if (envelopeResult.isFailure) return envelopeResult.map { null!! }
        val envelope = (envelopeResult as CryptoResult.Success).data
        return keystoreProvider.initAuthDecryptCipher(
            KeystoreProvider.VAULT_WRAP_KEY_ALIAS,
            envelope.iv,
        )
    }

    fun disableBiometricUnlock(): CryptoResult<Unit> = synchronized(lock) {
        val fileResult = VaultKeyFile.readFromFile(keyFile)
        if (fileResult.isFailure) return fileResult.map { }
        val currentFile = (fileResult as CryptoResult.Success).data

        val updatedFile = currentFile.copy(keystoreWrappedVmk = null)
        val writeResult = VaultKeyFile.writeAtomically(keyFile, updatedFile)
        if (writeResult.isSuccess) {
            keystoreProvider.deleteKey(KeystoreProvider.VAULT_WRAP_KEY_ALIAS)
        }
        return writeResult
    }

    /**
     * Deletes local vault key files and the Keystore wrap alias during a full data reset.
     */
    fun wipeAllKeyMaterial(): Unit = synchronized(lock) {
        val backupFile = File(keyFile.parentFile, "${keyFile.name}.bak")
        if (keyFile.exists()) keyFile.delete()
        if (backupFile.exists()) backupFile.delete()
        keystoreProvider.deleteKey(KeystoreProvider.VAULT_WRAP_KEY_ALIAS)
    }

    suspend fun changePassphrase(
        oldPassphrase: CharArray,
        newPassphrase: CharArray,
        newIterations: Int = KeyDerivation.DEFAULT_PBKDF2_ITERATIONS,
    ): CryptoResult<Unit> {
        val strength = PassphraseQualityHelper.evaluate(newPassphrase)
        if (!strength.isAcceptable) {
            return CryptoResult.Failure(
                error = CryptoError.WEAK_PASSPHRASE,
                message = strength.rejectionReason ?: "New passphrase does not meet security criteria",
            )
        }

        val sessionResult = unlockWithPassphrase(oldPassphrase)
        if (sessionResult.isFailure) {
            return sessionResult.map { }
        }
        val session = (sessionResult as CryptoResult.Success).data

        try {
            val newSalt = ByteArray(VaultKeyFile.SALT_LENGTH)
            secureRandom.nextBytes(newSalt)

            val newKek = keyDerivation.deriveFromPassphrase(
                passphrase = newPassphrase,
                salt = newSalt,
                iterations = newIterations,
            )

            val newPassWrap = try {
                session.exportWrappedVmk(aesGcmCipher, newKek)
            } finally {
                newKek.wipe()
            }
            if (newPassWrap.isFailure) return newPassWrap.map { }

            synchronized(lock) {
                val fileResult = VaultKeyFile.readFromFile(keyFile)
                if (fileResult.isFailure) return fileResult.map { }
                val currentFile = (fileResult as CryptoResult.Success).data

                val updatedFile = currentFile.copy(
                    salt = newSalt,
                    kdfIterations = newIterations,
                    passphraseWrappedVmk = (newPassWrap as CryptoResult.Success).data,
                )

                return VaultKeyFile.writeAtomically(keyFile, updatedFile)
            }
        } finally {
            session.lock()
        }
    }

    suspend fun verifyPassphrase(passphrase: CharArray): CryptoResult<Boolean> {
        val unlockResult = unlockWithPassphrase(passphrase)
        return when (unlockResult) {
            is CryptoResult.Success -> {
                unlockResult.data.lock()
                CryptoResult.Success(true)
            }
            is CryptoResult.Failure -> {
                if (unlockResult.error == CryptoError.WRONG_KEY_OR_TAMPERED) {
                    CryptoResult.Success(false)
                } else {
                    CryptoResult.Failure(unlockResult.error, unlockResult.message, unlockResult.cause)
                }
            }
        }
    }

    private fun verifyKeyCheck(vmk: SecretBytes, checkEnvelope: CryptoEnvelope): Boolean {
        val checkSubkey = keyDerivation.deriveSubkey(
            ikm = vmk,
            salt = null,
            info = KeyDerivation.INFO_KEY_CHECK,
        )
        return try {
            val decrypted = aesGcmCipher.decrypt(checkSubkey, checkEnvelope)
            decrypted is CryptoResult.Success && decrypted.data.contentEquals(KEY_CHECK_PLAINTEXT)
        } finally {
            checkSubkey.wipe()
        }
    }

    companion object {
        const val VAULT_KEY_FILE_NAME = "clipvault_vault_key.bin"
        const val VMK_LENGTH_BYTES = 32
        val KEY_CHECK_PLAINTEXT: ByteArray = "CLIPVAULT_VCHECK".toByteArray(Charsets.UTF_8)
    }
}


package com.clipvault.app.security

import javax.crypto.Cipher

/**
 * Thread-safe, volatile in-memory container holding the decrypted Vault Master Key (VMK).
 */
class VaultSession(
    private var vmk: SecretBytes?,
    private val aesGcmCipher: AesGcmCipher,
    private val keyDerivation: KeyDerivation,
) : AutoCloseable {

    private val lockObj = Any()

    val isLocked: Boolean
        get() = synchronized(lockObj) { vmk == null || vmk?.isWiped == true }

    fun encryptItem(
        plaintext: ByteArray,
        aad: ByteArray? = null,
        purpose: String = PURPOSE_ENTRIES,
    ): CryptoResult<CryptoEnvelope> = synchronized(lockObj) {
        val currentVmk = vmk
        if (currentVmk == null || currentVmk.isWiped) {
            return CryptoResult.Failure(
                error = CryptoError.AUTH_REQUIRED,
                message = "Vault is locked. Authenticate to encrypt items.",
            )
        }

        val subkey = deriveSubkeyInternal(currentVmk, purpose)
        return try {
            aesGcmCipher.encrypt(subkey, plaintext, aad)
        } finally {
            subkey.wipe()
        }
    }

    fun decryptItem(
        envelope: CryptoEnvelope,
        aad: ByteArray? = null,
        purpose: String = PURPOSE_ENTRIES,
    ): CryptoResult<ByteArray> = synchronized(lockObj) {
        val currentVmk = vmk
        if (currentVmk == null || currentVmk.isWiped) {
            return CryptoResult.Failure(
                error = CryptoError.AUTH_REQUIRED,
                message = "Vault is locked. Authenticate to decrypt items.",
            )
        }

        val subkey = deriveSubkeyInternal(currentVmk, purpose)
        return try {
            aesGcmCipher.decrypt(subkey, envelope, aad)
        } finally {
            subkey.wipe()
        }
    }

    fun deriveSubkey(purpose: String): CryptoResult<SecretBytes> = synchronized(lockObj) {
        val currentVmk = vmk
        if (currentVmk == null || currentVmk.isWiped) {
            return CryptoResult.Failure(
                error = CryptoError.AUTH_REQUIRED,
                message = "Vault is locked",
            )
        }
        return CryptoResult.Success(deriveSubkeyInternal(currentVmk, purpose))
    }

    fun lock() = synchronized(lockObj) {
        vmk?.wipe()
        vmk = null
    }

    override fun close() {
        lock()
    }

    internal fun wrapVmkWithKeystore(
        keystoreProvider: KeystoreProvider,
        cipher: Cipher,
    ): CryptoResult<CryptoEnvelope> = synchronized(lockObj) {
        val currentVmk = vmk ?: return CryptoResult.Failure(CryptoError.AUTH_REQUIRED, "Vault is locked")
        return keystoreProvider.wrapWithCipher(cipher, currentVmk)
    }

    internal fun exportWrappedVmk(
        aesGcmCipher: AesGcmCipher,
        kek: SecretBytes,
    ): CryptoResult<CryptoEnvelope> = synchronized(lockObj) {
        val currentVmk = vmk ?: return CryptoResult.Failure(CryptoError.AUTH_REQUIRED, "Vault is locked")
        return currentVmk.useDirect { rawVmk ->
            aesGcmCipher.encrypt(kek, rawVmk)
        }
    }

    private fun deriveSubkeyInternal(masterKey: SecretBytes, purpose: String): SecretBytes {
        val info = "clipvault_vault_$purpose".toByteArray(Charsets.UTF_8)
        return keyDerivation.deriveSubkey(
            ikm = masterKey,
            salt = null,
            info = info,
        )
    }

    companion object {
        const val PURPOSE_ENTRIES = "entries"
        const val PURPOSE_BACKUP = "backup"
        const val PURPOSE_KEY_CHECK = "key_check"
    }
}


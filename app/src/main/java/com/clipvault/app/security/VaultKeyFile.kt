@file:Suppress("TooGenericExceptionCaught")

package com.clipvault.app.security

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Persisted binary structure encapsulating the dual-wrapped Vault Master Key (VMK).
 */
data class VaultKeyFile(
    val version: Byte = CURRENT_VERSION,
    val kdfId: Byte = KDF_PBKDF2_SHA256,
    val kdfIterations: Int = KeyDerivation.DEFAULT_PBKDF2_ITERATIONS,
    val salt: ByteArray,
    val passphraseWrappedVmk: CryptoEnvelope,
    val keystoreWrappedVmk: CryptoEnvelope?,
    val keyCheckEnvelope: CryptoEnvelope,
) {

    fun toByteArray(): ByteArray {
        val bos = ByteArrayOutputStream()
        val out = DataOutputStream(bos)

        out.write(MAGIC)
        out.writeByte(version.toInt())
        out.writeByte(kdfId.toInt())
        out.writeInt(kdfIterations)
        out.write(salt)

        val passBytes = passphraseWrappedVmk.toByteArray()
        out.writeInt(passBytes.size)
        out.write(passBytes)

        val keyBytes = keystoreWrappedVmk?.toByteArray()
        if (keyBytes != null) {
            out.writeInt(keyBytes.size)
            out.write(keyBytes)
        } else {
            out.writeInt(0)
        }

        val checkBytes = keyCheckEnvelope.toByteArray()
        out.writeInt(checkBytes.size)
        out.write(checkBytes)

        out.flush()
        return bos.toByteArray()
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is VaultKeyFile) return false
        return version == other.version &&
            kdfId == other.kdfId &&
            kdfIterations == other.kdfIterations &&
            salt.contentEquals(other.salt) &&
            passphraseWrappedVmk == other.passphraseWrappedVmk &&
            keystoreWrappedVmk == other.keystoreWrappedVmk &&
            keyCheckEnvelope == other.keyCheckEnvelope
    }

    override fun hashCode(): Int {
        var result = version.toInt()
        result = 31 * result + kdfId.toInt()
        result = 31 * result + kdfIterations
        result = 31 * result + salt.contentHashCode()
        result = 31 * result + passphraseWrappedVmk.hashCode()
        result = 31 * result + (keystoreWrappedVmk?.hashCode() ?: 0)
        result = 31 * result + keyCheckEnvelope.hashCode()
        return result
    }

    companion object {
        val MAGIC = byteArrayOf(0x43, 0x56, 0x56, 0x4B) // "CVVK"
        const val CURRENT_VERSION: Byte = 0x01
        const val KDF_PBKDF2_SHA256: Byte = 0x01
        const val SALT_LENGTH = 16

        @Suppress("ReturnCount", "TooGenericExceptionCaught")
        fun parse(bytes: ByteArray): CryptoResult<VaultKeyFile> {
            if (bytes.size < 4 + 1 + 1 + 4 + SALT_LENGTH + 4 + 4 + 4) {
                return CryptoResult.Failure(CryptoError.MALFORMED, "Vault key file is too small")
            }

            val dis = DataInputStream(ByteArrayInputStream(bytes))
            val magic = ByteArray(4)
            dis.readFully(magic)
            if (!magic.contentEquals(MAGIC)) {
                return CryptoResult.Failure(CryptoError.MALFORMED, "Invalid vault key file header")
            }

            val version = dis.readByte()
            if (version != CURRENT_VERSION) {
                return CryptoResult.Failure(
                    CryptoError.UNSUPPORTED_VERSION,
                    "Unsupported vault key version: $version (expected $CURRENT_VERSION)",
                )
            }

            val kdfId = dis.readByte()
            if (kdfId != KDF_PBKDF2_SHA256) {
                return CryptoResult.Failure(CryptoError.MALFORMED, "Unsupported KDF ID: $kdfId")
            }

            val iterations = dis.readInt()
            val salt = ByteArray(SALT_LENGTH)
            dis.readFully(salt)

            val passLen = dis.readInt()
            if (passLen <= 0 || passLen > bytes.size) {
                return CryptoResult.Failure(CryptoError.MALFORMED, "Invalid passphrase wrap length")
            }
            val passBytes = ByteArray(passLen)
            dis.readFully(passBytes)
            val passEnvelope = CryptoEnvelope.parse(passBytes)
            if (passEnvelope.isFailure) {
                return CryptoResult.Failure(
                    error = (passEnvelope as CryptoResult.Failure).error,
                    message = "Malformed passphrase-wrapped envelope",
                    cause = passEnvelope.cause,
                )
            }

            val keyLen = dis.readInt()
            val keyEnvelope = if (keyLen > 0) {
                if (keyLen > bytes.size) {
                    return CryptoResult.Failure(CryptoError.MALFORMED, "Invalid keystore wrap length")
                }
                val keyBytes = ByteArray(keyLen)
                dis.readFully(keyBytes)
                val parsed = CryptoEnvelope.parse(keyBytes)
                if (parsed.isFailure) {
                    return CryptoResult.Failure(
                        error = (parsed as CryptoResult.Failure).error,
                        message = "Malformed keystore-wrapped envelope",
                        cause = parsed.cause,
                    )
                }
                (parsed as CryptoResult.Success).data
            } else {
                null
            }

            val checkLen = dis.readInt()
            if (checkLen <= 0 || checkLen > bytes.size) {
                return CryptoResult.Failure(CryptoError.MALFORMED, "Invalid key check length")
            }
            val checkBytes = ByteArray(checkLen)
            dis.readFully(checkBytes)
            val checkEnvelope = CryptoEnvelope.parse(checkBytes)
            if (checkEnvelope.isFailure) {
                return CryptoResult.Failure(
                    error = (checkEnvelope as CryptoResult.Failure).error,
                    message = "Malformed key check envelope",
                    cause = checkEnvelope.cause,
                )
            }

            return CryptoResult.Success(
                VaultKeyFile(
                    version = version,
                    kdfId = kdfId,
                    kdfIterations = iterations,
                    salt = salt,
                    passphraseWrappedVmk = (passEnvelope as CryptoResult.Success).data,
                    keystoreWrappedVmk = keyEnvelope,
                    keyCheckEnvelope = (checkEnvelope as CryptoResult.Success).data,
                ),
            )
        }

        fun readFromFile(file: File): CryptoResult<VaultKeyFile> {
            val backupFile = File(file.parentFile, "${file.name}.bak")
            val targetFile = when {
                file.exists() && file.length() > 0 -> file
                backupFile.exists() && backupFile.length() > 0 -> {
                    backupFile.copyTo(file, overwrite = true)
                    file
                }
                else -> return CryptoResult.Failure(CryptoError.KEY_UNAVAILABLE, "Vault key file not found")
            }

            val bytes = try {
                FileInputStream(targetFile).use { it.readBytes() }
            } catch (e: Exception) {
                return CryptoResult.Failure(CryptoError.MALFORMED, "Failed to read vault key file", e)
            }

            return parse(bytes)
        }

        fun writeAtomically(file: File, keyFile: VaultKeyFile): CryptoResult<Unit> {
            return try {
                val bytes = keyFile.toByteArray()
                val dir = file.parentFile ?: File(".")
                val tmpFile = File(dir, "${file.name}.tmp")
                val backupFile = File(dir, "${file.name}.bak")

                FileOutputStream(tmpFile).use { out ->
                    out.write(bytes)
                    out.flush()
                }

                if (file.exists()) {
                    file.copyTo(backupFile, overwrite = true)
                }

                if (!tmpFile.renameTo(file)) {
                    tmpFile.copyTo(file, overwrite = true)
                    tmpFile.delete()
                }

                if (backupFile.exists()) {
                    backupFile.delete()
                }

                CryptoResult.Success(Unit)
            } catch (e: Exception) {
                CryptoResult.Failure(CryptoError.UNKNOWN, "Failed to write vault key file atomically", e)
            }
        }
    }
}


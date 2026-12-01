package com.clipvault.app.features.backup

import com.clipvault.app.security.KeyDerivation
import com.clipvault.app.security.SecretBytes
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.CodingErrorAction
import java.security.SecureRandom
import java.util.Arrays
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipException
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Parsed and bounds-validated plaintext header of a ClipVault backup file (v1).
 */
data class BackupHeader(
    val formatVersion: Int,
    val kdfId: Int,
    val iterations: Int,
    val salt: ByteArray,
    val chunkSize: Int,
    val noncePrefix: ByteArray,
    val headerBytes: ByteArray,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BackupHeader) return false
        return formatVersion == other.formatVersion &&
            kdfId == other.kdfId &&
            iterations == other.iterations &&
            salt.contentEquals(other.salt) &&
            chunkSize == other.chunkSize &&
            noncePrefix.contentEquals(other.noncePrefix) &&
            headerBytes.contentEquals(other.headerBytes)
    }

    override fun hashCode(): Int {
        var result = formatVersion
        result = 31 * result + kdfId
        result = 31 * result + iterations
        result = 31 * result + salt.contentHashCode()
        result = 31 * result + chunkSize
        result = 31 * result + noncePrefix.contentHashCode()
        result = 31 * result + headerBytes.contentHashCode()
        return result
    }
}

/**
 * Internal exception used to propagate typed [BackupError] during streaming processing.
 */
internal class BackupException(val error: BackupError, cause: Throwable? = null) : Exception(cause)

/**
 * Pure Kotlin cryptographic engine implementing the ClipVault Backup Format v1.
 *
 * Design and Security Guarantees:
 * 1. Plaintext Header (44 bytes fixed): magic "CVBK", version, KDF info, salt, chunk size, nonce prefix.
 *    The entire header is cryptographically bound into every chunk's AAD so any modification breaks decryption.
 * 2. Key Derivation: PBKDF2-HMAC-SHA256 (600,000 iterations default) -> HKDF-Expand with label "clipvault-backup-v1".
 * 3. AES-256-GCM Chunks: Plaintext JSON Lines compressed with GZIP, split into 64 KiB chunks.
 * 4. Nonces: 12 bytes = 4-byte random file prefix + 8-byte monotonic chunk counter (0L..N).
 * 5. AAD: Header bytes (44B) + chunk counter (8B BigEndian) + isFinal (1B).
 * 6. Truncation & Reordering Defense: The last chunk carries isFinal = true; any dropped or reordered chunk
 *    fails authentication immediately.
 * 7. Hostile Input Hardening: Caps on file size (500 MiB), decompressed size (256 MiB zip-bomb cap),
 *    record line length (10 MiB), and total records (100,000).
 */
@Suppress(
    "TooManyFunctions",
    "TooGenericExceptionCaught",
    "SwallowedException",
    "ThrowsCount",
    "LoopWithTooManyJumpStatements",
)
@Singleton
class BackupFormat @Inject constructor(
    private val keyDerivation: KeyDerivation,
    private val secureRandom: SecureRandom = SecureRandom(),
) {

    var minPbkdf2IterationsForTest: Int = BackupConstants.MIN_PBKDF2_ITERATIONS

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    // --- Header Writing and Reading ---

    fun writeHeader(
        out: OutputStream,
        iterations: Int = BackupConstants.DEFAULT_PBKDF2_ITERATIONS,
        salt: ByteArray? = null,
        chunkSize: Int = BackupConstants.DEFAULT_CHUNK_SIZE,
        noncePrefix: ByteArray? = null,
    ): BackupHeader {
        val effectiveSalt = salt ?: ByteArray(BackupConstants.SALT_LENGTH_BYTES).also { secureRandom.nextBytes(it) }
        val effectivePrefix = noncePrefix ?: ByteArray(BackupConstants.NONCE_PREFIX_LENGTH_BYTES).also {
            secureRandom.nextBytes(it)
        }

        val buffer = ByteBuffer.allocate(BackupConstants.HEADER_LENGTH_BYTES).order(ByteOrder.BIG_ENDIAN)
        buffer.put(BackupConstants.MAGIC.toByteArray(Charsets.US_ASCII))
        buffer.putInt(BackupConstants.CURRENT_FORMAT_VERSION)
        buffer.putInt(BackupConstants.KDF_ID_PBKDF2_SHA256)
        buffer.putInt(iterations)
        buffer.put(effectiveSalt)
        buffer.putInt(chunkSize)
        buffer.put(effectivePrefix)
        buffer.putInt(BackupConstants.HEADER_LENGTH_BYTES)

        val headerBytes = buffer.array()
        out.write(headerBytes)

        return BackupHeader(
            formatVersion = BackupConstants.CURRENT_FORMAT_VERSION,
            kdfId = BackupConstants.KDF_ID_PBKDF2_SHA256,
            iterations = iterations,
            salt = effectiveSalt,
            chunkSize = chunkSize,
            noncePrefix = effectivePrefix,
            headerBytes = headerBytes,
        )
    }

    fun readHeader(input: InputStream, fileSizeBytes: Long? = null): BackupHeader {
        if (fileSizeBytes != null) {
            if (fileSizeBytes < BackupConstants.HEADER_LENGTH_BYTES) {
                throw BackupException(BackupError.WrongPassphraseOrCorrupt)
            }
            if (fileSizeBytes > BackupConstants.MAX_FILE_SIZE_BYTES) {
                throw BackupException(BackupError.TooLarge("Backup file exceeds 500 MiB limit"))
            }
        }

        val headerBytes = ByteArray(BackupConstants.HEADER_LENGTH_BYTES)
        var readTotal = 0
        while (readTotal < headerBytes.size) {
            val count = input.read(headerBytes, readTotal, headerBytes.size - readTotal)
            if (count == -1) {
                throw BackupException(BackupError.WrongPassphraseOrCorrupt)
            }
            readTotal += count
        }

        val buffer = ByteBuffer.wrap(headerBytes).order(ByteOrder.BIG_ENDIAN)
        val magicBytes = ByteArray(4)
        buffer.get(magicBytes)
        val magic = String(magicBytes, Charsets.US_ASCII)
        if (magic != BackupConstants.MAGIC) {
            throw BackupException(BackupError.WrongPassphraseOrCorrupt)
        }

        val formatVersion = buffer.getInt()
        if (formatVersion != BackupConstants.CURRENT_FORMAT_VERSION) {
            throw BackupException(BackupError.UnsupportedVersion(formatVersion))
        }

        val kdfId = buffer.getInt()
        if (kdfId != BackupConstants.KDF_ID_PBKDF2_SHA256) {
            throw BackupException(BackupError.Malformed("Unsupported KDF ID: $kdfId"))
        }

        val iterations = buffer.getInt()
        if (iterations < minPbkdf2IterationsForTest || iterations > BackupConstants.MAX_PBKDF2_ITERATIONS) {
            throw BackupException(BackupError.Malformed("PBKDF2 iterations out of bounds: $iterations"))
        }

        val salt = ByteArray(BackupConstants.SALT_LENGTH_BYTES)
        buffer.get(salt)

        val chunkSize = buffer.getInt()
        if (chunkSize < BackupConstants.MIN_CHUNK_SIZE || chunkSize > BackupConstants.MAX_CHUNK_SIZE) {
            throw BackupException(BackupError.Malformed("Chunk size out of bounds: $chunkSize"))
        }

        val noncePrefix = ByteArray(BackupConstants.NONCE_PREFIX_LENGTH_BYTES)
        buffer.get(noncePrefix)

        val headerLength = buffer.getInt()
        if (headerLength != BackupConstants.HEADER_LENGTH_BYTES) {
            throw BackupException(BackupError.Malformed("Invalid header length declaration: $headerLength"))
        }

        return BackupHeader(
            formatVersion = formatVersion,
            kdfId = kdfId,
            iterations = iterations,
            salt = salt,
            chunkSize = chunkSize,
            noncePrefix = noncePrefix,
            headerBytes = headerBytes,
        )
    }

    // --- Key Derivation ---

    suspend fun deriveBackupKey(passphrase: CharArray, header: BackupHeader): SecretBytes {
        val masterKey = keyDerivation.deriveFromPassphrase(
            passphrase = passphrase,
            salt = header.salt,
            iterations = header.iterations,
            keyLengthBits = 256,
        )
        return try {
            keyDerivation.deriveSubkey(
                ikm = masterKey,
                salt = null,
                info = BackupConstants.HKDF_INFO_LABEL,
                outputLengthBytes = 32,
            )
        } finally {
            masterKey.wipe()
        }
    }

    // --- Chunk Encryption & Decryption Helpers ---

    internal fun buildNonce(prefix: ByteArray, chunkIndex: Long): ByteArray {
        val nonce = ByteArray(12)
        System.arraycopy(prefix, 0, nonce, 0, 4)
        val buffer = ByteBuffer.wrap(nonce, 4, 8).order(ByteOrder.BIG_ENDIAN)
        buffer.putLong(chunkIndex)
        return nonce
    }

    internal fun buildAad(headerBytes: ByteArray, chunkIndex: Long, isFinal: Boolean): ByteArray {
        val aad = ByteArray(headerBytes.size + 8 + 1)
        System.arraycopy(headerBytes, 0, aad, 0, headerBytes.size)
        val buffer = ByteBuffer.wrap(aad, headerBytes.size, 9).order(ByteOrder.BIG_ENDIAN)
        buffer.putLong(chunkIndex)
        buffer.put(if (isFinal) 1.toByte() else 0.toByte())
        return aad
    }

    internal fun encryptChunkPayload(
        key: SecretBytes,
        nonce: ByteArray,
        aad: ByteArray,
        plaintext: ByteArray,
        offset: Int,
        len: Int,
    ): ByteArray {
        return key.useDirect { rawKey ->
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            val keySpec = SecretKeySpec(rawKey, "AES")
            val gcmSpec = GCMParameterSpec(128, nonce)
            cipher.init(Cipher.ENCRYPT_MODE, keySpec, gcmSpec)
            cipher.updateAAD(aad)
            cipher.doFinal(plaintext, offset, len)
        }
    }

    internal fun decryptChunkPayload(
        key: SecretBytes,
        nonce: ByteArray,
        aad: ByteArray,
        ciphertextAndTag: ByteArray,
    ): ByteArray {
        return try {
            key.useDirect { rawKey ->
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                val keySpec = SecretKeySpec(rawKey, "AES")
                val gcmSpec = GCMParameterSpec(128, nonce)
                cipher.init(Cipher.DECRYPT_MODE, keySpec, gcmSpec)
                cipher.updateAAD(aad)
                cipher.doFinal(ciphertextAndTag)
            }
        } catch (_: AEADBadTagException) {
            throw BackupException(BackupError.WrongPassphraseOrCorrupt)
        } catch (e: Exception) {
            throw BackupException(BackupError.WrongPassphraseOrCorrupt, e)
        }
    }

    // --- Streaming Chunk I/O Streams ---

    internal inner class ChunkedCipherOutputStream(
        private val underlying: OutputStream,
        private val key: SecretBytes,
        private val header: BackupHeader,
    ) : OutputStream() {
        private val buffer = ByteArray(header.chunkSize)
        private var bufferPos = 0
        private var chunkIndex = 0L
        private var isFinished = false

        override fun write(b: Int) {
            buffer[bufferPos++] = b.toByte()
            if (bufferPos == buffer.size) {
                flushChunk(isFinal = false)
            }
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            var currentOff = off
            var remaining = len
            while (remaining > 0) {
                val toCopy = minOf(remaining, buffer.size - bufferPos)
                System.arraycopy(b, currentOff, buffer, bufferPos, toCopy)
                bufferPos += toCopy
                currentOff += toCopy
                remaining -= toCopy
                if (bufferPos == buffer.size) {
                    flushChunk(isFinal = false)
                }
            }
        }

        private fun flushChunk(isFinal: Boolean) {
            val nonce = buildNonce(header.noncePrefix, chunkIndex)
            val aad = buildAad(header.headerBytes, chunkIndex, isFinal)
            val encrypted = encryptChunkPayload(key, nonce, aad, buffer, 0, bufferPos)

            val metaBuffer = ByteBuffer.allocate(5).order(ByteOrder.BIG_ENDIAN)
            metaBuffer.putInt(encrypted.size)
            metaBuffer.put(if (isFinal) 1.toByte() else 0.toByte())

            underlying.write(metaBuffer.array())
            underlying.write(encrypted)
            bufferPos = 0
            chunkIndex++
        }

        fun finish() {
            if (isFinished) return
            isFinished = true
            flushChunk(isFinal = true)
            underlying.flush()
        }

        override fun close() {
            finish()
            underlying.close()
        }
    }

    internal inner class ChunkedCipherInputStream(
        private val underlying: InputStream,
        private val key: SecretBytes,
        private val header: BackupHeader,
    ) : InputStream() {
        private var currentChunkPlaintext: ByteArray = ByteArray(0)
        private var currentChunkPos = 0
        private var chunkIndex = 0L
        private var hasSeenFinal = false

        override fun read(): Int {
            if (currentChunkPos >= currentChunkPlaintext.size) {
                if (!loadNextChunk()) return -1
            }
            return currentChunkPlaintext[currentChunkPos++].toInt() and 0xFF
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (currentChunkPos >= currentChunkPlaintext.size) {
                if (!loadNextChunk()) return -1
            }
            val available = currentChunkPlaintext.size - currentChunkPos
            val toRead = minOf(len, available)
            System.arraycopy(currentChunkPlaintext, currentChunkPos, b, off, toRead)
            currentChunkPos += toRead
            return toRead
        }

        private fun loadNextChunk(): Boolean {
            if (hasSeenFinal) {
                // Ensure no trailing bytes exist in the underlying stream
                val trailing = underlying.read()
                if (trailing != -1) {
                    throw BackupException(BackupError.Malformed("Unexpected trailing data after final chunk"))
                }
                return false
            }

            val meta = ByteArray(5)
            var readMeta = 0
            while (readMeta < 5) {
                val count = underlying.read(meta, readMeta, 5 - readMeta)
                if (count == -1) {
                    if (readMeta == 0 && !hasSeenFinal) {
                        // Truncated: Stream ended before final chunk marker
                        throw BackupException(BackupError.WrongPassphraseOrCorrupt)
                    }
                    throw BackupException(BackupError.WrongPassphraseOrCorrupt)
                }
                readMeta += count
            }

            val metaBuffer = ByteBuffer.wrap(meta).order(ByteOrder.BIG_ENDIAN)
            val chunkSizeWithTag = metaBuffer.getInt()
            val isFinalByte = metaBuffer.get()
            val isFinal = isFinalByte.toInt() == 1

            if (chunkSizeWithTag < BackupConstants.GCM_TAG_LENGTH_BYTES ||
                chunkSizeWithTag > header.chunkSize + BackupConstants.GCM_TAG_LENGTH_BYTES
            ) {
                throw BackupException(BackupError.Malformed("Invalid chunk size: $chunkSizeWithTag"))
            }

            val encrypted = ByteArray(chunkSizeWithTag)
            var readEnc = 0
            while (readEnc < chunkSizeWithTag) {
                val count = underlying.read(encrypted, readEnc, chunkSizeWithTag - readEnc)
                if (count == -1) {
                    throw BackupException(BackupError.WrongPassphraseOrCorrupt)
                }
                readEnc += count
            }

            val nonce = buildNonce(header.noncePrefix, chunkIndex)
            val aad = buildAad(header.headerBytes, chunkIndex, isFinal)
            currentChunkPlaintext = decryptChunkPayload(key, nonce, aad, encrypted)
            currentChunkPos = 0
            chunkIndex++

            if (isFinal) {
                hasSeenFinal = true
            }

            return true
        }

        fun verifyCompleted() {
            if (!hasSeenFinal) {
                throw BackupException(BackupError.WrongPassphraseOrCorrupt)
            }
            val extra = underlying.read()
            if (extra != -1) {
                throw BackupException(BackupError.Malformed("Unexpected trailing data after final chunk"))
            }
        }
    }

    // --- JSON Lines Streaming Serialization & Deserialization ---

    fun createBackupOutputStream(
        outputStream: OutputStream,
        key: SecretBytes,
        header: BackupHeader,
    ): BackupWriter {
        val chunkStream = ChunkedCipherOutputStream(outputStream, key, header)
        val gzipStream = GZIPOutputStream(chunkStream)
        return BackupWriter(gzipStream, chunkStream, json)
    }

    fun openBackupInputStream(
        inputStream: InputStream,
        key: SecretBytes,
        header: BackupHeader,
    ): BackupReader {
        val chunkStream = ChunkedCipherInputStream(inputStream, key, header)
        val gzipStream = try {
            GZIPInputStream(chunkStream)
        } catch (_: ZipException) {
            throw BackupException(BackupError.WrongPassphraseOrCorrupt)
        }
        return BackupReader(gzipStream, chunkStream, json)
    }
}

/**
 * Handles sequential streaming writes of JSON Lines records into the compressed, encrypted backup stream.
 */
class BackupWriter internal constructor(
    private val gzipStream: GZIPOutputStream,
    private val chunkStream: BackupFormat.ChunkedCipherOutputStream,
    private val json: Json,
) : AutoCloseable {

    fun writeManifest(manifest: BackupManifest) {
        val line = json.encodeToString(BackupManifest.serializer(), manifest) + "\n"
        gzipStream.write(line.toByteArray(Charsets.UTF_8))
    }

    fun writeClip(clip: BackupClipRecord) {
        val line = json.encodeToString(BackupClipRecord.serializer(), clip) + "\n"
        gzipStream.write(line.toByteArray(Charsets.UTF_8))
    }

    fun writeVault(vault: BackupVaultRecord) {
        val line = json.encodeToString(BackupVaultRecord.serializer(), vault) + "\n"
        gzipStream.write(line.toByteArray(Charsets.UTF_8))
    }

    fun writeTemplate(template: BackupTemplateRecord) {
        val line = json.encodeToString(BackupTemplateRecord.serializer(), template) + "\n"
        gzipStream.write(line.toByteArray(Charsets.UTF_8))
    }

    fun writeFolder(folder: BackupFolderRecord) {
        val line = json.encodeToString(BackupFolderRecord.serializer(), folder) + "\n"
        gzipStream.write(line.toByteArray(Charsets.UTF_8))
    }

    fun finish() {
        gzipStream.finish()
        chunkStream.finish()
    }

    override fun close() {
        finish()
    }
}

/**
 * Handles streaming consumption of validated JSON Lines records with hostile-input bounds enforcement.
 */
@Suppress(
    "TooGenericExceptionCaught",
    "SwallowedException",
    "ThrowsCount",
    "LoopWithTooManyJumpStatements",
)
class BackupReader internal constructor(
    private val gzipStream: GZIPInputStream,
    private val chunkStream: BackupFormat.ChunkedCipherInputStream,
    private val json: Json,
) : AutoCloseable {

    private var totalDecompressedBytes = 0L
    private var recordCount = 0
    private var isClosed = false

    private val strictDecoder = Charsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)

    /**
     * Reads the next newline-delimited record from the uncompressed stream.
     * Enforces [BackupConstants.MAX_DECOMPRESSED_BYTES] and [BackupConstants.MAX_RECORD_LINE_LENGTH].
     */
    @Suppress("ThrowsCount")
    fun readNextRecord(): Any? {
        val line = readNextLineStrict() ?: return null
        recordCount++
        if (recordCount > BackupConstants.MAX_RECORD_COUNT) {
            throw BackupException(BackupError.TooLarge("Record count exceeds safe limit"))
        }

        return try {
            val element = json.parseToJsonElement(line).jsonObject
            val type = element["type"]?.jsonPrimitive?.content
            when (type) {
                "manifest" -> json.decodeFromJsonElement(BackupManifest.serializer(), element)
                "clip" -> json.decodeFromJsonElement(BackupClipRecord.serializer(), element)
                "vault" -> json.decodeFromJsonElement(BackupVaultRecord.serializer(), element)
                "template" -> json.decodeFromJsonElement(BackupTemplateRecord.serializer(), element)
                "folder" -> json.decodeFromJsonElement(BackupFolderRecord.serializer(), element)
                else -> null // Unknown record type: ignored for forward compatibility
            }
        } catch (e: BackupException) {
            throw e
        } catch (e: Exception) {
            throw BackupException(BackupError.Malformed("Failed to parse record JSON: ${e.message}"), e)
        }
    }

    @Suppress("ThrowsCount", "LoopWithTooManyJumpStatements")
    private fun readNextLineStrict(): String? {
        val lineBuffer = ByteArrayOutputStream()
        var byte: Int

        while (true) {
            byte = try {
                gzipStream.read()
            } catch (_: EOFException) {
                -1
            } catch (e: ZipException) {
                throw BackupException(BackupError.WrongPassphraseOrCorrupt, e)
            }

            if (byte == -1) {
                if (lineBuffer.size() == 0) return null
                break
            }

            totalDecompressedBytes++
            if (totalDecompressedBytes > BackupConstants.MAX_DECOMPRESSED_BYTES) {
                throw BackupException(BackupError.TooLarge("Decompressed size exceeds 256 MiB limit"))
            }

            if (byte == '\n'.code) {
                break
            }
            if (byte != '\r'.code) {
                lineBuffer.write(byte)
                if (lineBuffer.size() > BackupConstants.MAX_RECORD_LINE_LENGTH) {
                    throw BackupException(BackupError.Malformed("Record line length exceeds 10 MiB limit"))
                }
            }
        }

        val rawBytes = lineBuffer.toByteArray()
        return try {
            val byteBuffer = ByteBuffer.wrap(rawBytes)
            strictDecoder.decode(byteBuffer).toString()
        } catch (_: Exception) {
            throw BackupException(BackupError.Malformed("Invalid UTF-8 in record"))
        }
    }

    fun verifyEndMarker() {
        chunkStream.verifyCompleted()
    }

    override fun close() {
        if (!isClosed) {
            isClosed = true
            gzipStream.close()
        }
    }
}


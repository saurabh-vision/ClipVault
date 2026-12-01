package com.clipvault.app.data.local.migration

import java.io.File
import java.io.FileInputStream

/**
 * Result of database file header inspection.
 */
enum class DatabaseHeaderType {
    DOES_NOT_EXIST,
    EMPTY,
    PLAIN_SQLITE,
    ENCRYPTED_OR_OTHER,
}

/**
 * Detects whether a database file is unencrypted plain SQLite or encrypted SQLCipher.
 */
object DatabaseHeaderDetector {

    /**
     * Standard 16-byte SQLite 3 format header ("SQLite format 3\0").
     */
    val SQLITE_HEADER_MAGIC: ByteArray = byteArrayOf(
        0x53, 0x51, 0x4C, 0x69, 0x74, 0x65, 0x20, 0x66,
        0x6F, 0x72, 0x6D, 0x61, 0x74, 0x20, 0x33, 0x00,
    )

    /**
     * Inspects [file] and returns its [DatabaseHeaderType].
     */
    fun detect(file: File): DatabaseHeaderType {
        if (!file.exists()) return DatabaseHeaderType.DOES_NOT_EXIST
        val length = file.length()
        if (length == 0L) return DatabaseHeaderType.EMPTY
        if (length < SQLITE_HEADER_MAGIC.size) return DatabaseHeaderType.ENCRYPTED_OR_OTHER

        val header = ByteArray(SQLITE_HEADER_MAGIC.size)
        try {
            FileInputStream(file).use { input ->
                val bytesRead = input.read(header)
                if (bytesRead != SQLITE_HEADER_MAGIC.size) {
                    return DatabaseHeaderType.ENCRYPTED_OR_OTHER
                }
            }
        } catch (_: Exception) {
            return DatabaseHeaderType.ENCRYPTED_OR_OTHER
        }

        return if (header.contentEquals(SQLITE_HEADER_MAGIC)) {
            DatabaseHeaderType.PLAIN_SQLITE
        } else {
            DatabaseHeaderType.ENCRYPTED_OR_OTHER
        }
    }
}


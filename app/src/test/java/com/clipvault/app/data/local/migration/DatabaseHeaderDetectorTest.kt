package com.clipvault.app.data.local.migration

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream

class DatabaseHeaderDetectorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun detect_returnsDoesNotExist_whenFileMissing() {
        val missing = File(tempFolder.root, "missing.db")
        assertEquals(DatabaseHeaderType.DOES_NOT_EXIST, DatabaseHeaderDetector.detect(missing))
    }

    @Test
    fun detect_returnsEmpty_whenFileZeroBytes() {
        val empty = tempFolder.newFile("empty.db")
        assertEquals(DatabaseHeaderType.EMPTY, DatabaseHeaderDetector.detect(empty))
    }

    @Test
    fun detect_returnsEncryptedOrOther_whenFileShorterThan16Bytes() {
        val short = tempFolder.newFile("short.db")
        FileOutputStream(short).use { it.write("short".toByteArray()) }
        assertEquals(DatabaseHeaderType.ENCRYPTED_OR_OTHER, DatabaseHeaderDetector.detect(short))
    }

    @Test
    fun detect_returnsPlainSqlite_whenHeaderMatchesMagic() {
        val plain = tempFolder.newFile("plain.db")
        FileOutputStream(plain).use { out ->
            out.write(DatabaseHeaderDetector.SQLITE_HEADER_MAGIC)
            out.write(ByteArray(100))
        }
        assertEquals(DatabaseHeaderType.PLAIN_SQLITE, DatabaseHeaderDetector.detect(plain))
    }

    @Test
    fun detect_returnsEncryptedOrOther_whenHeaderIsRandomOrEncrypted() {
        val encrypted = tempFolder.newFile("encrypted.db")
        FileOutputStream(encrypted).use { out ->
            out.write("RANDOM_SALT_BYTES_NOT_SQLITE".toByteArray())
        }
        assertEquals(DatabaseHeaderType.ENCRYPTED_OR_OTHER, DatabaseHeaderDetector.detect(encrypted))
    }
}


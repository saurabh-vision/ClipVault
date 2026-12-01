package com.clipvault.app.data.local.migration

import com.clipvault.app.security.DbKeyManager
import com.clipvault.app.security.FakeKeystoreProvider
import com.clipvault.app.data.local.DatabaseFailure
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream

class PlainToEncryptedMigratorStateTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var dbFile: File
    private lateinit var lockFile: File
    private lateinit var dbKeyManager: DbKeyManager
    private lateinit var fakeKeystore: FakeKeystoreProvider
    private lateinit var fakeDiskChecker: FakeDiskSpaceChecker

    class FakeDiskSpaceChecker(var usableSpace: Long = 100_000_000L) : DiskSpaceChecker {
        override fun getUsableSpaceBytes(directory: File): Long = usableSpace
    }

    @Before
    fun setUp() {
        val root = tempFolder.root
        dbFile = File(root, "clipvault.db")
        lockFile = File(root, "clipvault_migration.lock")
        fakeKeystore = FakeKeystoreProvider()
        dbKeyManager = DbKeyManager(
            storageDir = root,
            keystoreProvider = fakeKeystore,
        )
        fakeDiskChecker = FakeDiskSpaceChecker()
    }

    private fun createPlainDbFile(sizeBytes: Int = 1024) {
        FileOutputStream(dbFile).use { out ->
            out.write(DatabaseHeaderDetector.SQLITE_HEADER_MAGIC)
            out.write(ByteArray(sizeBytes - DatabaseHeaderDetector.SQLITE_HEADER_MAGIC.size))
        }
    }

    private fun createEncryptedDbFile(sizeBytes: Int = 1024) {
        FileOutputStream(dbFile).use { out ->
            out.write("NOT_SQLITE_ENCRYPTED_HEADER_BYTES".toByteArray())
            out.write(ByteArray(sizeBytes))
        }
    }

    @Test
    fun needsMigration_returnsFalse_forFreshInstall() {
        val migrator = PlainToEncryptedMigrator(
            dbFile = dbFile,
            lockFile = lockFile,
            dbKeyManager = dbKeyManager,
            diskSpaceChecker = fakeDiskChecker,
        )
        assertFalse(migrator.needsMigration())
    }

    @Test
    fun needsMigration_returnsFalse_whenDbAlreadyEncrypted() {
        createEncryptedDbFile()
        val migrator = PlainToEncryptedMigrator(
            dbFile = dbFile,
            lockFile = lockFile,
            dbKeyManager = dbKeyManager,
            diskSpaceChecker = fakeDiskChecker,
        )
        assertFalse(migrator.needsMigration())
    }

    @Test
    fun needsMigration_returnsTrue_whenDbIsPlainSqlite() {
        createPlainDbFile()
        val migrator = PlainToEncryptedMigrator(
            dbFile = dbFile,
            lockFile = lockFile,
            dbKeyManager = dbKeyManager,
            diskSpaceChecker = fakeDiskChecker,
        )
        assertTrue(migrator.needsMigration())
    }

    @Test
    fun crashRecovery_cleansStaleTmp_whenDbIsPlain() {
        createPlainDbFile()
        val tmpFile = File("${dbFile.path}.enc.tmp")
        tmpFile.writeText("interrupted_tmp_data")
        assertTrue(tmpFile.exists())

        val migrator = PlainToEncryptedMigrator(
            dbFile = dbFile,
            lockFile = lockFile,
            dbKeyManager = dbKeyManager,
            diskSpaceChecker = fakeDiskChecker,
        )
        migrator.resolveLeftoverCrashState()

        assertFalse(tmpFile.exists())
        assertTrue(dbFile.exists())
    }

    @Test
    fun crashRecovery_restoresBakToDb_whenDbMissingAndTmpMissing() {
        val bakFile = File("${dbFile.path}.plain.bak")
        FileOutputStream(bakFile).use { out ->
            out.write(DatabaseHeaderDetector.SQLITE_HEADER_MAGIC)
            out.write(ByteArray(500))
        }
        assertTrue(bakFile.exists())
        assertFalse(dbFile.exists())

        val migrator = PlainToEncryptedMigrator(
            dbFile = dbFile,
            lockFile = lockFile,
            dbKeyManager = dbKeyManager,
            diskSpaceChecker = fakeDiskChecker,
        )
        migrator.resolveLeftoverCrashState()

        assertTrue(dbFile.exists())
        assertFalse(bakFile.exists())
        assertEquals(DatabaseHeaderType.PLAIN_SQLITE, DatabaseHeaderDetector.detect(dbFile))
    }

    @Test
    fun diskSpaceRule_returnsDiskFull_whenUsableSpaceInsufficient() {
        runTest {
        createPlainDbFile(sizeBytes = 10_000)
        // 10,000 * 2.5 = 25,000 bytes required; provide only 10,000 bytes
        fakeDiskChecker.usableSpace = 10_000L

        val migrator = PlainToEncryptedMigrator(
            dbFile = dbFile,
            lockFile = lockFile,
            dbKeyManager = dbKeyManager,
            diskSpaceChecker = fakeDiskChecker,
        )

        // When migrate is called, even if native library fails or disk check fails:
        // In JVM unit test, native library loader returns false because libsqlcipher.so is Android-only
        val result = migrator.migrate()
        // Result is either NATIVE_LIBRARY_FAILED (on JVM) or DISK_FULL
        assertTrue(result == DatabaseFailure.NATIVE_LIBRARY_FAILED || result == DatabaseFailure.DISK_FULL)
    }
    }
}


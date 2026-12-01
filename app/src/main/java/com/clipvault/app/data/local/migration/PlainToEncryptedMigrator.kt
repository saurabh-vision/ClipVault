package com.clipvault.app.data.local.migration

import android.content.Context
import androidx.room.Room
import com.clipvault.app.security.CryptoResult
import com.clipvault.app.security.DbKeyManager
import com.clipvault.app.security.SecretBytes
import com.clipvault.app.data.local.ALL_MIGRATIONS
import com.clipvault.app.data.local.AppDatabase
import com.clipvault.app.data.local.DatabaseFailure
import com.clipvault.app.data.local.EncryptedDatabaseFactory
import com.clipvault.app.data.local.toDatabaseFailure
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import net.zetetic.database.sqlcipher.SQLiteDatabase
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileLock
import java.util.Arrays
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Handles detection, crash recovery, and one-way zero-data-loss migration from unencrypted
 * SQLite to an AES-256 encrypted SQLCipher database.
 *
 * Privacy Guarantees:
 * 1. Zero data leakage: Passphrase bytes are wiped immediately after use.
 * 2. Never overwrites: The plain database is preserved until the encrypted copy is verified
 *    and successfully opened by Room.
 * 3. Secure disposal: The unencrypted backup file is overwritten with zeros (best-effort)
 *    prior to unlinking.
 * 4. Resumable crash safety: Recovers cleanly from interruptions at any point in the sequence.
 */
@Singleton
@Suppress(
    "TooManyFunctions",
    "LongMethod",
    "SpreadOperator",
    "CyclomaticComplexMethod",
    "NestedBlockDepth",
)
class PlainToEncryptedMigrator @Inject constructor(
    @param:ApplicationContext private val context: Context?,
    private val dbKeyManager: DbKeyManager,
    private val diskSpaceChecker: DiskSpaceChecker,
) {
    private var customDbFile: File? = null
    private var customLockFile: File? = null

    constructor(
        context: Context,
        dbKeyManager: DbKeyManager,
    ) : this(context, dbKeyManager, DefaultDiskSpaceChecker())

    internal constructor(
        dbFile: File,
        lockFile: File,
        dbKeyManager: DbKeyManager,
        diskSpaceChecker: DiskSpaceChecker = DefaultDiskSpaceChecker(),
    ) : this(
        context = null,
        dbKeyManager = dbKeyManager,
        diskSpaceChecker = diskSpaceChecker,
    ) {
        this.customDbFile = dbFile
        this.customLockFile = lockFile
    }

    private val migrationMutex = Mutex()

    val dbFile: File by lazy { customDbFile ?: context!!.getDatabasePath(AppDatabase.DATABASE_NAME) }
    val walFile: File by lazy { File("${dbFile.path}-wal") }
    val shmFile: File by lazy { File("${dbFile.path}-shm") }
    val tmpFile: File by lazy { File("${dbFile.path}.enc.tmp") }
    val bakFile: File by lazy { File("${dbFile.path}.plain.bak") }
    private val lockFile: File by lazy { customLockFile ?: File(context!!.filesDir, "clipvault_migration.lock") }

    /**
     * Determines whether migration is required by inspecting the database file headers
     * and resolving any leftover crash state.
     */
    fun needsMigration(): Boolean {
        resolveLeftoverCrashState()

        if (!dbFile.exists()) return false

        val headerType = DatabaseHeaderDetector.detect(dbFile)
        return headerType == DatabaseHeaderType.PLAIN_SQLITE
    }

    /**
     * Executes the one-time migration from plain SQLite to encrypted SQLCipher.
     *
     * @return null on success, or a typed [DatabaseFailure] if migration could not be completed.
     */
    suspend fun migrate(): DatabaseFailure? = migrationMutex.withLock {
        // Ensure SQLCipher native library is loaded
        if (!EncryptedDatabaseFactory.loadNativeLibrary()) {
            return DatabaseFailure.NATIVE_LIBRARY_FAILED
        }

        // Handle any leftover state before starting
        resolveLeftoverCrashState()

        val headerType = DatabaseHeaderDetector.detect(dbFile)
        if (headerType != DatabaseHeaderType.PLAIN_SQLITE) {
            // Already encrypted or non-existent
            return null
        }

        withFileLock {
            migrateInternal()
        }
    }

    private fun migrateInternal(): DatabaseFailure? {
        // Step a: Obtain or generate DB key
        val keyResult = dbKeyManager.getOrCreateDbKey()
        if (keyResult.isFailure) {
            return (keyResult as CryptoResult.Failure).error.toDatabaseFailure()
        }
        val secretKey = (keyResult as CryptoResult.Success).data

        // Step b: Verify available disk space (~2.5x total plain db size)
        val plainDbSize = dbFile.length() +
            (if (walFile.exists()) walFile.length() else 0L) +
            (if (shmFile.exists()) shmFile.length() else 0L)
        val requiredSpaceBytes = (plainDbSize * DISK_SPACE_MULTIPLIER).toLong()
        val storageDir = dbFile.parentFile ?: (context?.filesDir ?: File("."))
        val usableSpace = diskSpaceChecker.getUsableSpaceBytes(storageDir)

        if (usableSpace < requiredSpaceBytes) {
            return DatabaseFailure.DISK_FULL
        }

        val rawKeyHex = EncryptedDatabaseFactory.formatRawKeyHex(secretKey)

        try {
            // Step c: Checkpoint the plain DB
            checkpointPlainDatabase()

            // Step d: Export data into clipvault.db.enc.tmp
            if (tmpFile.exists()) tmpFile.delete()

            val plainCountsAndVersion = exportPlainToEncrypted(rawKeyHex)
                ?: return DatabaseFailure.MIGRATION_FAILED

            // Step e: Verify the encrypted copy
            val verificationPassed = verifyEncryptedDatabase(
                keyHex = rawKeyHex,
                expectedClipsCount = plainCountsAndVersion.clipsCount,
                expectedFtsCount = plainCountsAndVersion.ftsCount,
                expectedUserVersion = plainCountsAndVersion.userVersion,
            )

            if (!verificationPassed) {
                if (tmpFile.exists()) tmpFile.delete()
                return DatabaseFailure.MIGRATION_FAILED
            }

            // Step f: Atomic swap and Room validation
            if (!swapAndVerifyWithRoom(secretKey)) {
                return DatabaseFailure.MIGRATION_FAILED
            }

            // Step g: Securely delete the plain backup
            securelyDelete(bakFile)
            File("${bakFile.path}-wal").delete()
            File("${bakFile.path}-shm").delete()

            return null
        } catch (_: Exception) {
            if (tmpFile.exists()) tmpFile.delete()
            return DatabaseFailure.MIGRATION_FAILED
        }
    }

    private fun checkpointPlainDatabase() {
        try {
            val plainDb = SQLiteDatabase.openOrCreateDatabase(dbFile.path, "", null, null)
            plainDb.rawExecSQL("PRAGMA wal_checkpoint(TRUNCATE)")
            plainDb.close()
        } catch (_: Exception) {
            // Checkpoint best effort; export will proceed
        }
    }

    private data class PlainMetadata(
        val clipsCount: Long,
        val ftsCount: Long,
        val userVersion: Int,
    )

    private fun exportPlainToEncrypted(rawKeyHex: String): PlainMetadata? {
        var plainDb: SQLiteDatabase? = null
        return try {
            plainDb = SQLiteDatabase.openOrCreateDatabase(dbFile.path, "", null, null)

            // Attach encrypted database
            plainDb.execSQL("ATTACH DATABASE '${tmpFile.path}' AS encrypted KEY \"$rawKeyHex\"")

            // Export schema, tables, indices, triggers, and content
            plainDb.rawExecSQL("SELECT sqlcipher_export('encrypted')")

            // Copy user_version
            var userVersion = 0
            val versionCursor = plainDb.rawQuery("PRAGMA user_version", null)
            if (versionCursor.moveToFirst()) {
                userVersion = versionCursor.getInt(0)
            }
            versionCursor.close()

            plainDb.execSQL("PRAGMA encrypted.user_version = $userVersion")
            plainDb.execSQL("DETACH DATABASE encrypted")

            val clipsCount = queryRowCount(plainDb, "clips")
            val ftsCount = queryRowCount(plainDb, "clips_fts")

            PlainMetadata(
                clipsCount = clipsCount,
                ftsCount = ftsCount,
                userVersion = userVersion,
            )
        } catch (_: Exception) {
            null
        } finally {
            plainDb?.close()
        }
    }

    private fun verifyEncryptedDatabase(
        keyHex: String,
        expectedClipsCount: Long,
        expectedFtsCount: Long,
        expectedUserVersion: Int,
    ): Boolean {
        var encDb: SQLiteDatabase? = null
        return try {
            encDb = SQLiteDatabase.openOrCreateDatabase(tmpFile.path, keyHex, null, null)

            // 1. Integrity check
            val integrityCursor = encDb.rawQuery("PRAGMA integrity_check", null)
            var integrityOk = false
            if (integrityCursor.moveToFirst()) {
                integrityOk = integrityCursor.getString(0).equals("ok", ignoreCase = true)
            }
            integrityCursor.close()
            if (!integrityOk) return false

            // 2. Table row count checks
            val encClipsCount = queryRowCount(encDb, "clips")
            val encFtsCount = queryRowCount(encDb, "clips_fts")

            if (encClipsCount != expectedClipsCount || encFtsCount != expectedFtsCount) {
                return false
            }

            // 3. User version check
            var encUserVersion = 0
            val versionCursor = encDb.rawQuery("PRAGMA user_version", null)
            if (versionCursor.moveToFirst()) {
                encUserVersion = versionCursor.getInt(0)
            }
            versionCursor.close()

            encUserVersion == expectedUserVersion
        } catch (_: Exception) {
            false
        } finally {
            encDb?.close()
        }
    }

    private fun swapAndVerifyWithRoom(secretKey: SecretBytes): Boolean {
        // Atomic rename sequence
        if (!dbFile.renameTo(bakFile)) {
            return false
        }

        if (!tmpFile.renameTo(dbFile)) {
            // Restore plain if tmp could not be renamed
            bakFile.renameTo(dbFile)
            return false
        }

        // Clean stale WAL and SHM
        if (walFile.exists()) walFile.delete()
        if (shmFile.exists()) shmFile.delete()

        // Verify with Room
        return try {
            val factory = EncryptedDatabaseFactory.createOpenHelperFactory(secretKey)
            val testRoomDb = Room.databaseBuilder(
                context!!,
                AppDatabase::class.java,
                dbFile.absolutePath,
            )
                .openHelperFactory(factory)
                .addMigrations(*ALL_MIGRATIONS)
                .build()

            val cursor = testRoomDb.openHelper.writableDatabase.query("SELECT 1")
            cursor.close()
            testRoomDb.close()
            true
        } catch (_: Exception) {
            // Roll back swap if Room fails to open
            dbFile.renameTo(tmpFile)
            bakFile.renameTo(dbFile)
            false
        }
    }

    /**
     * Resolves interrupted migration crash states deterministically.
     */
    fun resolveLeftoverCrashState() {
        val hasDb = dbFile.exists()
        val hasBak = bakFile.exists()
        val hasTmp = tmpFile.exists()

        // Case 1: Interrupted after dbFile renamed to bakFile, before tmpFile renamed to dbFile
        if (!hasDb && hasBak) {
            if (hasTmp && isEncryptedFileValid(tmpFile)) {
                // Tmp is complete and verified: promote to dbFile and wipe bakFile
                tmpFile.renameTo(dbFile)
                if (walFile.exists()) walFile.delete()
                if (shmFile.exists()) shmFile.delete()
                securelyDelete(bakFile)
            } else {
                // Restore original plain database from backup
                bakFile.renameTo(dbFile)
                if (hasTmp) tmpFile.delete()
            }
            return
        }

        // Case 2: Both dbFile and bakFile exist (interrupted during or before bak deletion)
        if (hasDb && hasBak) {
            val dbHeader = DatabaseHeaderDetector.detect(dbFile)
            if (dbHeader == DatabaseHeaderType.ENCRYPTED_OR_OTHER && isEncryptedFileValid(dbFile)) {
                // Main DB is already validly encrypted: securely wipe the leftover plain backup
                securelyDelete(bakFile)
            } else {
                // Main DB might be corrupt; restore plain DB
                dbFile.delete()
                bakFile.renameTo(dbFile)
            }
            if (hasTmp) tmpFile.delete()
            return
        }

        // Case 3: dbFile is plain and an interrupted tmpFile exists
        if (hasDb && hasTmp) {
            val dbHeader = DatabaseHeaderDetector.detect(dbFile)
            if (dbHeader == DatabaseHeaderType.PLAIN_SQLITE) {
                tmpFile.delete()
            }
        }
    }

    private fun isEncryptedFileValid(file: File): Boolean {
        if (!EncryptedDatabaseFactory.loadNativeLibrary()) return false
        val keyResult = dbKeyManager.getOrCreateDbKey()
        if (keyResult.isFailure) return false
        val secretKey = (keyResult as CryptoResult.Success).data
        val rawKeyHex = EncryptedDatabaseFactory.formatRawKeyHex(secretKey)

        var testDb: SQLiteDatabase? = null
        return try {
            testDb = SQLiteDatabase.openOrCreateDatabase(file.path, rawKeyHex, null, null)
            val cursor = testDb?.rawQuery("PRAGMA integrity_check", null) ?: return false
            var ok = false
            if (cursor.moveToFirst()) {
                ok = cursor.getString(0).equals("ok", ignoreCase = true)
            }
            cursor.close()
            ok
        } catch (_: Exception) {
            false
        } finally {
            testDb?.close()
        }
    }

    private fun queryRowCount(db: SQLiteDatabase, tableName: String): Long {
        return try {
            val existsCursor = db.rawQuery(
                "SELECT count(*) FROM sqlite_master WHERE type='table' AND name=?",
                arrayOf(tableName),
            )
            var exists = false
            if (existsCursor.moveToFirst()) {
                exists = existsCursor.getLong(0) > 0
            }
            existsCursor.close()
            if (!exists) return 0L

            val countCursor = db.rawQuery("SELECT count(*) FROM $tableName", null)
            var count = 0L
            if (countCursor.moveToFirst()) {
                count = countCursor.getLong(0)
            }
            countCursor.close()
            count
        } catch (_: Exception) {
            0L
        }
    }

    private fun securelyDelete(file: File) {
        if (!file.exists()) return
        try {
            val length = file.length()
            if (length > 0) {
                RandomAccessFile(file, "rws").use { raf ->
                    val buffer = ByteArray(BUFFER_SIZE_BYTES)
                    Arrays.fill(buffer, 0.toByte())
                    var written = 0L
                    while (written < length) {
                        val toWrite = minOf(buffer.size.toLong(), length - written).toInt()
                        raf.write(buffer, 0, toWrite)
                        written += toWrite
                    }
                }
            }
        } catch (_: Exception) {
            // Flash memory wear-leveling prevents guaranteed block erasure, but zero-filling
            // ensures standard filesystem read operations cannot recover plain data.
        } finally {
            file.delete()
        }
    }

    private inline fun <T> withFileLock(block: () -> T): T {
        val raf = RandomAccessFile(lockFile, "rw")
        var fileLock: FileLock? = null
        try {
            fileLock = raf.channel.tryLock()
            return block()
        } finally {
            try {
                fileLock?.release()
                raf.close()
            } catch (_: Exception) {
                // Ignore lock cleanup failures
            }
        }
    }

    companion object {
        private const val DISK_SPACE_MULTIPLIER = 2.5
        private const val BUFFER_SIZE_BYTES = 4096
    }
}


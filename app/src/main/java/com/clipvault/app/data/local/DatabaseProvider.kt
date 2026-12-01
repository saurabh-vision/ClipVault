package com.clipvault.app.data.local

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import com.clipvault.app.data.local.migration.PlainToEncryptedMigrator
import com.clipvault.app.di.IoDispatcher
import com.clipvault.app.security.CryptoError
import com.clipvault.app.security.CryptoResult
import com.clipvault.app.security.DbKeyManager
import com.clipvault.app.security.SecretBytes
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import net.zetetic.database.sqlcipher.SQLiteDatabase
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Enumeration of categorized database opening and migration failure causes.
 * Note: Pure enum with zero secrets or user content.
 */
enum class DatabaseFailure {
    KEY_UNAVAILABLE,
    KEY_INVALIDATED,
    WRONG_KEY_OR_CORRUPT,
    NATIVE_LIBRARY_FAILED,
    MIGRATION_FAILED,
    DISK_FULL,
    UNKNOWN,
}

/**
 * Maps a cryptographic failure [CryptoError] to a corresponding [DatabaseFailure].
 */
fun CryptoError.toDatabaseFailure(): DatabaseFailure = when (this) {
    CryptoError.KEY_INVALIDATED -> DatabaseFailure.KEY_INVALIDATED
    CryptoError.KEY_UNAVAILABLE,
    CryptoError.AUTH_REQUIRED,
    CryptoError.THROTTLED -> DatabaseFailure.KEY_UNAVAILABLE
    CryptoError.WRONG_KEY_OR_TAMPERED,
    CryptoError.MALFORMED,
    CryptoError.UNSUPPORTED_VERSION,
    CryptoError.WEAK_PASSPHRASE -> DatabaseFailure.WRONG_KEY_OR_CORRUPT
    CryptoError.UNSUPPORTED_DEVICE,
    CryptoError.UNKNOWN -> DatabaseFailure.UNKNOWN
}

/**
 * Exception thrown when database access is attempted while in a non-ready state.
 */
class DatabaseUnavailableException(
    val reason: DatabaseFailure,
    cause: Throwable? = null,
) : IllegalStateException("ClipVault secure storage unavailable: $reason", cause)

/**
 * Observable lifecycle state of the encrypted SQLCipher database.
 */
sealed interface DatabaseState {
    data object Opening : DatabaseState
    data object Migrating : DatabaseState
    data class Ready(val database: AppDatabase) : DatabaseState
    data class Failed(val reason: DatabaseFailure) : DatabaseState
}

/**
 * Contract for managing the lifecycle, asynchronous loading, and error states
 * of the encrypted Room database without blocking the main thread.
 */
interface DatabaseProvider {

    /**
     * Observable lifecycle state of the database.
     */
    val state: StateFlow<DatabaseState>

    /**
     * Suspends until the database is [DatabaseState.Ready] and returns the active instance.
     * Throws [DatabaseUnavailableException] if the database fails to open.
     */
    suspend fun getDatabase(): AppDatabase

    /**
     * Unconditionally wipes all database files and cryptographic key envelopes,
     * resetting the application to a fresh encrypted state.
     *
     * Privacy & Safety Rule:
     * Strictly executed on explicit user confirmation from the error screen.
     * Never called automatically upon failure.
     */
    suspend fun resetDatabase(): Boolean

    /**
     * Retries database initialization from a [DatabaseState.Failed] state.
     */
    fun retry()
}

/**
 * Abstraction for executing database operations atomically within a transaction.
 */
interface TransactionRunner {
    suspend fun <R> inTransaction(block: suspend () -> R): R
}

/**
 * Production [TransactionRunner] delegating to Room's [withTransaction].
 */
@Singleton
class RoomTransactionRunner @Inject constructor(
    private val databaseProvider: DatabaseProvider,
) : TransactionRunner {
    override suspend fun <R> inTransaction(block: suspend () -> R): R {
        return databaseProvider.getDatabase().withTransaction {
            block()
        }
    }
}

/**
 * Factory for loading SQLCipher native libraries and creating [SupportOpenHelperFactory]
 * with raw 256-bit AES encryption keys.
 */
object EncryptedDatabaseFactory {

    @Volatile
    private var isLibraryLoaded: Boolean = false
    private val loadLock = Any()

    /**
     * Idempotently loads the SQLCipher native library (`libsqlcipher.so`).
     * Returns true on success, false if the library cannot be loaded.
     */
    fun loadNativeLibrary(): Boolean {
        if (isLibraryLoaded) return true
        return synchronized(loadLock) {
            if (isLibraryLoaded) return true
            try {
                System.loadLibrary("sqlcipher")
                isLibraryLoaded = true
                true
            } catch (_: UnsatisfiedLinkError) {
                false
            } catch (_: SecurityException) {
                false
            }
        }
    }

    /**
     * Formats a 256-bit [SecretBytes] into a raw hex-encoded SQLCipher key format (`x'<64 hex chars>'`).
     */
    fun formatRawKeyHex(dbKey: SecretBytes): String {
        val hexChars = "0123456789abcdef".toCharArray()
        return dbKey.useDirect { bytes ->
            val hex = StringBuilder(bytes.size * 2)
            for (b in bytes) {
                val octet = b.toInt() and 0xFF
                hex.append(hexChars[octet ushr 4])
                hex.append(hexChars[octet and 0x0F])
            }
            "x'$hex'"
        }
    }

    /**
     * Converts a 256-bit [SecretBytes] into a raw hex-encoded SQLCipher key format (`x'<64 hex chars>'`)
     * and instantiates [SupportOpenHelperFactory].
     */
    fun createOpenHelperFactory(dbKey: SecretBytes): SupportOpenHelperFactory {
        val rawKeyHex = formatRawKeyHex(dbKey)
        val rawBytes = rawKeyHex.toByteArray(Charsets.US_ASCII)

        try {
            return SupportOpenHelperFactory(rawBytes)
        } finally {
            java.util.Arrays.fill(rawBytes, 0.toByte())
        }
    }
}

/**
 * Production implementation of [DatabaseProvider].
 *
 * Coordinates SQLCipher native library loading, plain-to-encrypted migration gating,
 * Keystore key retrieval, and asynchronous [AppDatabase] construction.
 */
@Singleton
class DefaultDatabaseProvider @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val dbKeyManager: DbKeyManager,
    private val migrator: PlainToEncryptedMigrator,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : DatabaseProvider {

    private val providerScope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val initMutex = Mutex()

    private val _state = MutableStateFlow<DatabaseState>(DatabaseState.Opening)
    override val state: StateFlow<DatabaseState> = _state.asStateFlow()

    init {
        initialize()
    }

    override fun retry() {
        val current = _state.value
        if (current is DatabaseState.Failed) {
            initialize()
        }
    }

    @Suppress("SpreadOperator", "TooGenericExceptionCaught")
    private fun initialize() {
        providerScope.launch {
            initMutex.withLock {
                _state.value = DatabaseState.Opening

                if (!EncryptedDatabaseFactory.loadNativeLibrary()) {
                    _state.value = DatabaseState.Failed(DatabaseFailure.NATIVE_LIBRARY_FAILED)
                    return@launch
                }

                _state.value = DatabaseState.Migrating
                val migrationFailure = migrator.migrate()
                if (migrationFailure != null) {
                    _state.value = DatabaseState.Failed(migrationFailure)
                    return@launch
                }

                val keyResult = dbKeyManager.getOrCreateDbKey()
                val dbKey = when (keyResult) {
                    is CryptoResult.Success -> keyResult.data
                    is CryptoResult.Failure -> {
                        _state.value = DatabaseState.Failed(keyResult.error.toDatabaseFailure())
                        return@launch
                    }
                }

                try {
                    val factory = EncryptedDatabaseFactory.createOpenHelperFactory(dbKey)
                    val db = Room.databaseBuilder(
                        context.applicationContext,
                        AppDatabase::class.java,
                        AppDatabase.DATABASE_NAME,
                    )
                        .openHelperFactory(factory)
                        .addMigrations(*ALL_MIGRATIONS)
                        .build()

                    withContext(ioDispatcher) {
                        db.openHelper.writableDatabase
                    }

                    _state.value = DatabaseState.Ready(db)
                } catch (t: Throwable) {
                    val failure = when {
                        t.message?.contains("file is not a database", ignoreCase = true) == true ||
                            t.message?.contains("passphrase", ignoreCase = true) == true ->
                            DatabaseFailure.WRONG_KEY_OR_CORRUPT
                        t.message?.contains("disk", ignoreCase = true) == true ->
                            DatabaseFailure.DISK_FULL
                        else -> DatabaseFailure.UNKNOWN
                    }
                    _state.value = DatabaseState.Failed(failure)
                } finally {
                    dbKey.close()
                }
            }
        }
    }

    override suspend fun getDatabase(): AppDatabase {
        val current = _state.value
        if (current is DatabaseState.Ready) return current.database

        return _state
            .map { state ->
                when (state) {
                    is DatabaseState.Ready -> state.database
                    is DatabaseState.Failed -> throw DatabaseUnavailableException(state.reason)
                    else -> null
                }
            }
            .filter { it != null }
            .first()!!
    }

    override suspend fun resetDatabase(): Boolean = withContext(ioDispatcher) {
        initMutex.withLock {
            val currentState = _state.value
            if (currentState is DatabaseState.Ready) {
                currentState.database.close()
            }

            val dbFile = context.getDatabasePath(AppDatabase.DATABASE_NAME)
            val walFile = File(dbFile.path + "-wal")
            val shmFile = File(dbFile.path + "-shm")

            if (dbFile.exists()) dbFile.delete()
            if (walFile.exists()) walFile.delete()
            if (shmFile.exists()) shmFile.delete()

            dbKeyManager.resetDbKey()

            initialize()
            true
        }
    }
}

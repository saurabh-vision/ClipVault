package com.clipvault.app.features.vault

import com.clipvault.app.core.util.TimeProvider
import com.clipvault.app.data.local.TransactionRunner
import com.clipvault.app.data.local.dao.VaultDao
import com.clipvault.app.data.local.entity.VaultEntryEntity
import com.clipvault.app.di.IoDispatcher
import com.clipvault.app.security.CryptoEnvelope
import com.clipvault.app.security.CryptoResult
import com.clipvault.app.security.LockManager
import com.clipvault.app.security.LockState
import com.clipvault.app.security.VaultAad
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.util.Arrays
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Repository interface for managing encrypted vault entries.
 */
@Suppress("TooManyFunctions")
interface VaultRepository {
    suspend fun createEntry(
        type: VaultEntryType,
        title: String,
        payload: VaultPayload,
        folderId: Long? = null,
    ): VaultResult<Long>

    suspend fun getEntry(
        id: Long,
        markUsed: Boolean = false,
    ): VaultResult<VaultEntry>

    suspend fun updateEntry(entry: VaultEntry): VaultResult<Unit>
    suspend fun setFavorite(id: Long, isFavorite: Boolean): VaultResult<Unit>
    suspend fun moveToTrash(ids: List<Long>): VaultResult<Unit>
    suspend fun restore(ids: List<Long>): VaultResult<Unit>
    suspend fun deletePermanently(ids: List<Long>): VaultResult<Unit>
    suspend fun emptyTrash(): VaultResult<Unit>
    suspend fun search(titleQuery: String): VaultResult<List<VaultEntrySummary>>

    val changeVersion: StateFlow<Long>

    fun observeSummaries(
        type: VaultEntryType? = null,
        favoritesOnly: Boolean = false,
    ): Flow<VaultResult<List<VaultEntrySummary>>>

    fun observeTrash(): Flow<VaultResult<List<VaultEntrySummary>>>
    fun observeCounts(): Flow<VaultResult<Map<VaultEntryType, Int>>>
    suspend fun runMaintenance(trashRetentionDays: Int): VaultResult<Int>
}

/**
 * Production implementation of [VaultRepository].
 */
@Singleton
@OptIn(ExperimentalCoroutinesApi::class)
@Suppress("TooManyFunctions", "TooGenericExceptionCaught")
class DefaultVaultRepository @Inject constructor(
    private val vaultDao: VaultDao,
    private val lockManager: LockManager,
    private val transactionRunner: TransactionRunner,
    private val timeProvider: TimeProvider,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : VaultRepository {

    private val _changeVersion = MutableStateFlow(0L)
    override val changeVersion: StateFlow<Long> = _changeVersion.asStateFlow()

    private fun bumpChangeVersion() {
        _changeVersion.update { it + 1 }
    }

    override suspend fun createEntry(
        type: VaultEntryType,
        title: String,
        payload: VaultPayload,
        folderId: Long?,
    ): VaultResult<Long> = withContext(ioDispatcher) {
        val session = lockManager.getUnlockedSession() ?: return@withContext VaultResult.Locked

        val normalizedPayload = normalizeLoginTotpPayload(payload)
        val jsonBytes = VaultPayloadJson.encodeToBytes(normalizedPayload)
        try {
            val validationError = VaultValidation.validate(title, normalizedPayload, jsonBytes)
            if (validationError != null) {
                return@withContext VaultResult.Failure(validationError)
            }

            val subtitle = determineSubtitle(type, normalizedPayload)
            val now = timeProvider.nowMillis()

            try {
                val createdId = transactionRunner.inTransaction {
                    val placeholder = VaultEntryEntity(
                        type = type,
                        title = title.trim(),
                        subtitle = subtitle,
                        payloadBlob = ByteArray(0),
                        payloadVersion = normalizedPayload.schemaVersion,
                        folderId = folderId,
                        isFavorite = false,
                        createdAt = now,
                        updatedAt = now,
                    )
                    val id = vaultDao.insert(placeholder)

                    val aad = VaultAad.compute(id, type)
                    val encResult = session.encryptItem(jsonBytes, aad = aad)
                    if (encResult.isFailure) {
                        throw TransactionAbortException(
                            (encResult as CryptoResult.Failure).message ?: "Encryption failed",
                        )
                    }

                    val envelope = (encResult as CryptoResult.Success<CryptoEnvelope>).data
                    vaultDao.updateBlob(id, envelope.toByteArray(), normalizedPayload.schemaVersion, now)
                    id
                }
                bumpChangeVersion()
                VaultResult.Success(createdId)
            } catch (e: TransactionAbortException) {
                VaultResult.Failure(VaultError.CryptoFailure(e.message ?: "Failed to encrypt entry"))
            } catch (e: Exception) {
                VaultResult.Failure(VaultError.StorageError(e))
            }
        } finally {
            Arrays.fill(jsonBytes, 0.toByte())
        }
    }

    override suspend fun getEntry(
        id: Long,
        markUsed: Boolean,
    ): VaultResult<VaultEntry> = withContext(ioDispatcher) {
        val session = lockManager.getUnlockedSession() ?: return@withContext VaultResult.Locked

        val entity = vaultDao.getById(id) ?: return@withContext VaultResult.NotFound

        val aad = VaultAad.compute(entity.id, entity.type)
        val envelopeResult = CryptoEnvelope.parse(entity.payloadBlob)
        if (envelopeResult.isFailure) {
            return@withContext VaultResult.Failure(VaultError.Corrupted)
        }

        val envelope = (envelopeResult as CryptoResult.Success<CryptoEnvelope>).data
        val decryptResult = session.decryptItem(envelope, aad = aad)
        if (decryptResult.isFailure) {
            return@withContext VaultResult.Failure(VaultError.Corrupted)
        }

        val rawBytes = (decryptResult as CryptoResult.Success<ByteArray>).data
        val decodeResult = VaultPayloadJson.decodeFromBytes(rawBytes, wipeSource = true)

        when (decodeResult) {
            is PayloadDecodeResult.Success -> {
                val now = timeProvider.nowMillis()
                if (markUsed) {
                    vaultDao.markUsed(id, now)
                }
                VaultResult.Success(
                    VaultEntry(
                        id = entity.id,
                        type = entity.type,
                        title = entity.title,
                        payload = decodeResult.payload,
                        folderId = entity.folderId,
                        isFavorite = entity.isFavorite,
                        createdAt = entity.createdAt,
                        updatedAt = entity.updatedAt,
                        lastUsedAt = if (markUsed) now else entity.lastUsedAt,
                    ),
                )
            }
            is PayloadDecodeResult.UnsupportedVersion -> {
                VaultResult.Failure(VaultError.UnsupportedPayloadVersion(decodeResult.version))
            }
            is PayloadDecodeResult.Malformed -> {
                VaultResult.Failure(VaultError.Corrupted)
            }
        }
    }

    override suspend fun updateEntry(entry: VaultEntry): VaultResult<Unit> = withContext(ioDispatcher) {
        val session = lockManager.getUnlockedSession() ?: return@withContext VaultResult.Locked

        val existing = vaultDao.getById(entry.id) ?: return@withContext VaultResult.NotFound

        val normalizedPayload = normalizeLoginTotpPayload(entry.payload)
        val jsonBytes = VaultPayloadJson.encodeToBytes(normalizedPayload)
        try {
            val validationError = VaultValidation.validate(entry.title, normalizedPayload, jsonBytes)
            if (validationError != null) {
                return@withContext VaultResult.Failure(validationError)
            }

            val subtitle = determineSubtitle(entry.type, normalizedPayload)
            val aad = VaultAad.compute(entry.id, entry.type)
            val encResult = session.encryptItem(jsonBytes, aad = aad)
            if (encResult.isFailure) {
                val failureMsg = (encResult as CryptoResult.Failure).message ?: "Failed to encrypt payload"
                return@withContext VaultResult.Failure(VaultError.CryptoFailure(failureMsg))
            }

            val envelopeBytes = (encResult as CryptoResult.Success<CryptoEnvelope>).data.toByteArray()
            val now = timeProvider.nowMillis()

            val updatedEntity = existing.copy(
                type = entry.type,
                title = entry.title.trim(),
                subtitle = subtitle,
                payloadBlob = envelopeBytes,
                payloadVersion = normalizedPayload.schemaVersion,
                folderId = entry.folderId,
                isFavorite = entry.isFavorite,
                updatedAt = now,
            )

            vaultDao.update(updatedEntity)
            bumpChangeVersion()
            VaultResult.Success(Unit)
        } finally {
            Arrays.fill(jsonBytes, 0.toByte())
        }
    }

    override suspend fun setFavorite(id: Long, isFavorite: Boolean): VaultResult<Unit> = withContext(ioDispatcher) {
        if (lockManager.getUnlockedSession() == null) return@withContext VaultResult.Locked
        val now = timeProvider.nowMillis()
        val count = vaultDao.setFavorite(id, isFavorite, now)
        if (count > 0) {
            bumpChangeVersion()
            VaultResult.Success(Unit)
        } else {
            VaultResult.NotFound
        }
    }

    override suspend fun moveToTrash(ids: List<Long>): VaultResult<Unit> = withContext(ioDispatcher) {
        if (lockManager.getUnlockedSession() == null) return@withContext VaultResult.Locked
        if (ids.isEmpty()) return@withContext VaultResult.Success(Unit)
        val now = timeProvider.nowMillis()
        vaultDao.moveToTrash(ids, now)
        bumpChangeVersion()
        VaultResult.Success(Unit)
    }

    override suspend fun restore(ids: List<Long>): VaultResult<Unit> = withContext(ioDispatcher) {
        if (lockManager.getUnlockedSession() == null) return@withContext VaultResult.Locked
        if (ids.isEmpty()) return@withContext VaultResult.Success(Unit)
        val now = timeProvider.nowMillis()
        vaultDao.restore(ids, now)
        bumpChangeVersion()
        VaultResult.Success(Unit)
    }

    override suspend fun deletePermanently(ids: List<Long>): VaultResult<Unit> = withContext(ioDispatcher) {
        if (lockManager.getUnlockedSession() == null) return@withContext VaultResult.Locked
        if (ids.isEmpty()) return@withContext VaultResult.Success(Unit)
        vaultDao.deletePermanently(ids)
        bumpChangeVersion()
        VaultResult.Success(Unit)
    }

    override suspend fun emptyTrash(): VaultResult<Unit> = withContext(ioDispatcher) {
        if (lockManager.getUnlockedSession() == null) return@withContext VaultResult.Locked
        vaultDao.emptyTrash()
        bumpChangeVersion()
        VaultResult.Success(Unit)
    }

    override suspend fun search(titleQuery: String): VaultResult<List<VaultEntrySummary>> = withContext(ioDispatcher) {
        if (lockManager.getUnlockedSession() == null) return@withContext VaultResult.Locked
        val trimmed = titleQuery.trim()
        val escaped = VaultValidation.escapeSqlLike(trimmed)
        val pattern = "%$escaped%"
        val rows = vaultDao.searchByTitle(pattern)
        VaultResult.Success(rows.map { it.toSummary() })
    }

    override fun observeSummaries(
        type: VaultEntryType?,
        favoritesOnly: Boolean,
    ): Flow<VaultResult<List<VaultEntrySummary>>> {
        return lockManager.state.flatMapLatest { lockState ->
            when (lockState) {
                is LockState.Unlocked -> {
                    vaultDao.observeSummaries(type, favoritesOnly, includeTrashed = false)
                        .map { rows ->
                            VaultResult.Success(rows.map { it.toSummary() })
                        }
                }
                LockState.Locked, LockState.SetupRequired -> {
                    flowOf(VaultResult.Locked)
                }
            }
        }
    }

    override fun observeTrash(): Flow<VaultResult<List<VaultEntrySummary>>> {
        return lockManager.state.flatMapLatest { lockState ->
            when (lockState) {
                is LockState.Unlocked -> {
                    vaultDao.observeTrash().map { rows ->
                        VaultResult.Success(rows.map { it.toSummary() })
                    }
                }
                LockState.Locked, LockState.SetupRequired -> {
                    flowOf(VaultResult.Locked)
                }
            }
        }
    }

    override fun observeCounts(): Flow<VaultResult<Map<VaultEntryType, Int>>> {
        return lockManager.state.flatMapLatest { lockState ->
            when (lockState) {
                is LockState.Unlocked -> {
                    vaultDao.observeCounts().map { counts ->
                        val map = counts.associate { it.type to it.count }
                        VaultResult.Success(map)
                    }
                }
                LockState.Locked, LockState.SetupRequired -> {
                    flowOf(VaultResult.Locked)
                }
            }
        }
    }

    override suspend fun runMaintenance(trashRetentionDays: Int): VaultResult<Int> = withContext(ioDispatcher) {
        if (trashRetentionDays <= 0) return@withContext VaultResult.Success(0)
        val now = timeProvider.nowMillis()
        val cutoff = now - (trashRetentionDays.toLong() * MILLIS_PER_DAY)
        val deletedCount = vaultDao.deleteTrashedBefore(cutoff)
        if (deletedCount > 0) {
            bumpChangeVersion()
        }
        VaultResult.Success(deletedCount)
    }

    private fun determineSubtitle(type: VaultEntryType, payload: VaultPayload): String? {
        return when (type) {
            VaultEntryType.LOGIN -> (payload as? LoginPayload)?.let { VaultMasking.maskUsername(it.username) }
            VaultEntryType.CARD -> (payload as? CardPayload)?.let { VaultMasking.maskCardNumber(it.number) }
            VaultEntryType.WIFI -> (payload as? WifiPayload)?.let { VaultMasking.maskWifi(it.ssid) }
            VaultEntryType.IDENTITY -> (payload as? IdentityPayload)?.let { VaultMasking.maskIdentity(it.label) }
            VaultEntryType.SECURE_NOTE -> null
        }
    }

    private class TransactionAbortException(message: String) : RuntimeException(message)

    companion object {
        private const val MILLIS_PER_DAY = 24 * 60 * 60 * 1000L
    }
}

/**
 * Pure functions for generating non-sensitive, masked subtitle hints for vault entries.
 */
object VaultMasking {
    fun maskUsername(username: String?): String? {
        if (username.isNullOrBlank()) return null
        val trimmed = username.trim()
        val atIndex = trimmed.indexOf('@')
        return if (atIndex > 0 && atIndex < trimmed.length - 1) {
            val local = trimmed.substring(0, atIndex)
            val domain = trimmed.substring(atIndex + 1)
            val firstCodePoint = getFirstCodePoint(local)
            "$firstCodePoint***@$domain"
        } else {
            val firstCodePoint = getFirstCodePoint(trimmed)
            "$firstCodePoint***"
        }
    }

    fun maskCardNumber(number: String?): String? {
        if (number.isNullOrBlank()) return null
        val digits = number.filter { it.isDigit() }
        if (digits.isEmpty()) return null
        return if (digits.length <= 4) {
            "••••"
        } else {
            val last4 = digits.takeLast(4)
            "•••• $last4"
        }
    }

    fun maskWifi(ssid: String?): String? {
        if (ssid.isNullOrBlank()) return null
        return ssid.trim()
    }

    fun maskIdentity(label: String?): String? {
        if (label.isNullOrBlank()) return null
        return label.trim()
    }

    private fun getFirstCodePoint(text: String): String {
        if (text.isEmpty()) return ""
        val codePoint = text.codePointAt(0)
        val charCount = Character.charCount(codePoint)
        return text.substring(0, charCount)
    }
}

/**
 * Pure validation functions and SQLite escaping helpers for vault operations.
 */
object VaultValidation {
    const val MAX_TITLE_LENGTH = 200
    const val MAX_PAYLOAD_BYTES = 64 * 1024 // 64 KB
    const val MAX_WIFI_SSID_BYTES = 32
    const val MAX_LINKED_APPS = 10
    const val MAX_PACKAGE_NAME_LENGTH = 255
    val PACKAGE_NAME_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$")

    fun isValidPackageName(pkg: String): Boolean =
        pkg.length <= MAX_PACKAGE_NAME_LENGTH && PACKAGE_NAME_REGEX.matches(pkg)

    @Suppress("CyclomaticComplexMethod")
    fun validate(
        title: String,
        payload: VaultPayload,
        serializedBytes: ByteArray,
    ): VaultError.ValidationFailed? {
        val trimmedTitle = title.trim()
        if (trimmedTitle.isEmpty()) {
            return VaultError.ValidationFailed("Title cannot be empty")
        }
        if (trimmedTitle.length > MAX_TITLE_LENGTH) {
            return VaultError.ValidationFailed("Title cannot exceed $MAX_TITLE_LENGTH characters")
        }
        if (serializedBytes.size > MAX_PAYLOAD_BYTES) {
            return VaultError.ValidationFailed("Payload size exceeds maximum allowed limit (64 KB)")
        }

        when (payload) {
            is LoginPayload -> {
                if (payload.linkedApps.size > MAX_LINKED_APPS) {
                    return VaultError.ValidationFailed("Linked apps cannot exceed $MAX_LINKED_APPS packages")
                }
                for (pkg in payload.linkedApps) {
                    if (pkg.length > MAX_PACKAGE_NAME_LENGTH || !PACKAGE_NAME_REGEX.matches(pkg)) {
                        return VaultError.ValidationFailed("Invalid linked app package name: $pkg")
                    }
                }
            }
            is WifiPayload -> {
                val ssidBytes = payload.ssid.toByteArray(Charsets.UTF_8)
                if (ssidBytes.size > MAX_WIFI_SSID_BYTES) {
                    return VaultError.ValidationFailed("Wi-Fi SSID cannot exceed $MAX_WIFI_SSID_BYTES bytes")
                }
            }
            is CardPayload -> {
                if (payload.expiryMonth != null && (payload.expiryMonth < 1 || payload.expiryMonth > 12)) {
                    return VaultError.ValidationFailed("Card expiry month must be between 1 and 12")
                }
                if (payload.expiryYear != null && (payload.expiryYear < 2000 || payload.expiryYear > 2100)) {
                    return VaultError.ValidationFailed("Card expiry year must be between 2000 and 2100")
                }
            }
            else -> { /* no additional constraints */ }
        }

        return null
    }

    fun checkLuhn(number: String?): Boolean {
        if (number.isNullOrBlank()) return true
        val digits = number.filter { it.isDigit() }
        if (digits.length < 2) return false

        var sum = 0
        var alternate = false
        for (i in digits.length - 1 downTo 0) {
            var n = digits[i] - '0'
            if (alternate) {
                n *= 2
                if (n > 9) {
                    n -= 9
                }
            }
            sum += n
            alternate = !alternate
        }
        return (sum % 10 == 0)
    }

    fun escapeSqlLike(query: String): String {
        return query
            .replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_")
    }
}

private fun normalizeLoginTotpPayload(payload: VaultPayload): VaultPayload {
    if (payload !is LoginPayload) return payload
    val rawSecret = payload.totpSecret?.trim()?.takeIf { it.isNotEmpty() }
        ?: return payload.copy(totpSecret = null, totpConfig = null, totpIssuer = null)

    val decoded = com.clipvault.app.features.totp.Base32Codec.decode(rawSecret)
        as? com.clipvault.app.features.totp.TotpResult.Success
        ?: return payload.copy(
            totpSecret = rawSecret,
            totpIssuer = payload.totpIssuer?.trim()?.takeIf { it.isNotEmpty() },
        )

    val normalizedSecret = decoded.value.use { bytes ->
        if (com.clipvault.app.features.totp.validateSecretByteLength(bytes.size) == null) {
            bytes.useDirect { com.clipvault.app.features.totp.Base32Codec.encode(it, pad = false) }
        } else {
            rawSecret
        }
    }
    return payload.copy(
        totpSecret = normalizedSecret,
        totpIssuer = payload.totpIssuer?.trim()?.takeIf { it.isNotEmpty() },
    )
}


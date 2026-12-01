package com.clipvault.app.features.backup

import com.clipvault.app.data.local.entity.ClipEntity
import com.clipvault.app.data.local.entity.ClipSource
import com.clipvault.app.data.local.entity.ClipType
import com.clipvault.app.features.vault.VaultEntryType
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// --- Bitmask Flags for Clip Records ---
const val CLIP_FLAG_PINNED: Int = 1 shl 0
const val CLIP_FLAG_FAVORITE: Int = 1 shl 1
const val CLIP_FLAG_SENSITIVE: Int = 1 shl 2

fun ClipEntity.toBackupFlags(): Int =
    (if (isPinned) CLIP_FLAG_PINNED else 0) or
        (if (isFavorite) CLIP_FLAG_FAVORITE else 0) or
        (if (isSensitive) CLIP_FLAG_SENSITIVE else 0)

fun hasBackupFlag(flags: Int, flag: Int): Boolean = (flags and flag) != 0

// --- Backup Record Models for JSON Lines ---

@Serializable
data class BackupManifest(
    @SerialName("type") val type: String = "manifest",
    @SerialName("appVersion") val appVersion: Int,
    @SerialName("createdAt") val createdAt: Long,
    @SerialName("clipCount") val clipCount: Int,
    @SerialName("vaultCount") val vaultCount: Int,
    @SerialName("templateCount") val templateCount: Int = 0,
    @SerialName("folderCount") val folderCount: Int = 0,
    @SerialName("includeTrash") val includeTrash: Boolean = false,
    @SerialName("schemaVersion") val schemaVersion: Int,
)

@Serializable
data class BackupClipRecord(
    @SerialName("type") val type: String = "clip",
    @SerialName("content") val content: String,
    @SerialName("clipType") val clipType: String = ClipType.TEXT.name,
    @SerialName("source") val source: String = ClipSource.MANUAL.name,
    @SerialName("sourcePackage") val sourcePackage: String? = null,
    @SerialName("flags") val flags: Int = 0,
    @SerialName("copyCount") val copyCount: Int = 1,
    @SerialName("createdAt") val createdAt: Long,
    @SerialName("updatedAt") val updatedAt: Long,
    @SerialName("lastUsedAt") val lastUsedAt: Long? = null,
    @SerialName("expiresAt") val expiresAt: Long? = null,
    @SerialName("deletedAt") val deletedAt: Long? = null,
    @SerialName("folderRef") val folderRef: Int? = null,
) {
    val isPinned: Boolean get() = hasBackupFlag(flags, CLIP_FLAG_PINNED)
    val isFavorite: Boolean get() = hasBackupFlag(flags, CLIP_FLAG_FAVORITE)
    val isSensitive: Boolean get() = hasBackupFlag(flags, CLIP_FLAG_SENSITIVE)

    fun resolveClipType(): ClipType = try {
        ClipType.valueOf(clipType)
    } catch (_: Exception) {
        ClipType.OTHER
    }

    fun resolveClipSource(): ClipSource = try {
        ClipSource.valueOf(source)
    } catch (_: Exception) {
        ClipSource.IMPORT
    }

    override fun toString(): String = "BackupClipRecord(<redacted>)"
}

@Serializable
data class BackupVaultRecord(
    @SerialName("type") val type: String = "vault",
    @SerialName("entryType") val entryType: String,
    @SerialName("title") val title: String,
    @SerialName("payloadJson") val payloadJson: String,
    @SerialName("isFavorite") val isFavorite: Boolean = false,
    @SerialName("createdAt") val createdAt: Long,
    @SerialName("updatedAt") val updatedAt: Long,
    @SerialName("lastUsedAt") val lastUsedAt: Long? = null,
    @SerialName("folderRef") val folderRef: Int? = null,
) {
    fun resolveVaultEntryType(): VaultEntryType? = try {
        VaultEntryType.valueOf(entryType)
    } catch (_: Exception) {
        null
    }

    override fun toString(): String = "BackupVaultRecord(<redacted>)"
}

@Serializable
data class BackupTemplateRecord(
    @SerialName("type") val type: String = "template",
    @SerialName("title") val title: String,
    @SerialName("body") val body: String,
    @SerialName("isFavorite") val isFavorite: Boolean = false,
    @SerialName("useCount") val useCount: Int = 0,
    @SerialName("createdAt") val createdAt: Long,
    @SerialName("updatedAt") val updatedAt: Long,
    @SerialName("lastUsedAt") val lastUsedAt: Long? = null,
    @SerialName("folderRef") val folderRef: Int? = null,
) {
    override fun toString(): String = "BackupTemplateRecord(<redacted>)"
}

@Serializable
data class BackupFolderRecord(
    @SerialName("type") val type: String = "folder",
    @SerialName("scope") val scope: String,
    @SerialName("name") val name: String,
    @SerialName("iconKey") val iconKey: String = "folder",
    @SerialName("colorHex") val colorHex: String = "#1E88E5",
    @SerialName("sortOrder") val sortOrder: Int = 0,
    @SerialName("folderRef") val folderRef: Int,
) {
    fun resolveScope(): com.clipvault.app.features.folders.FolderScope = try {
        com.clipvault.app.features.folders.FolderScope.valueOf(scope)
    } catch (_: Exception) {
        com.clipvault.app.features.folders.FolderScope.CLIPS
    }

    override fun toString(): String = "BackupFolderRecord(scope=$scope, name=$name, ref=$folderRef)"
}

// --- Configuration & Options ---

data class BackupExportOptions(
    val includeClips: Boolean = true,
    val includeVault: Boolean = true,
    val includeTemplates: Boolean = true,
    val includeTrash: Boolean = false,
    val includeSensitiveClips: Boolean = true,
)

enum class RestoreMode {
    MERGE,
    REPLACE,
}

data class RestoreParts(
    val includeClips: Boolean = true,
    val includeVault: Boolean = true,
    val includeTemplates: Boolean = true,
)

data class BackupPreview(
    val backupDate: Long,
    val appVersion: Int,
    val schemaVersion: Int,
    val clipCount: Int,
    val vaultCount: Int,
    val templateCount: Int = 0,
    val folderCount: Int = 0,
    val includeTrash: Boolean,
    val fileSizeBytes: Long,
)

data class RestoreSummary(
    val clipsAdded: Int = 0,
    val clipsMerged: Int = 0,
    val clipsSkipped: Int = 0,
    val pinsLimited: Int = 0,
    val expiredSkipped: Int = 0,
    val vaultAdded: Int = 0,
    val vaultSkipped: Int = 0,
    val vaultRenamed: Int = 0,
    val templatesAdded: Int = 0,
    val templatesSkipped: Int = 0,
    val templatesMerged: Int = 0,
    val foldersAdded: Int = 0,
    val foldersMatched: Int = 0,
    val foldersOverflowCount: Int = 0,
)

enum class BackupStage {
    ENCRYPTING,
    VERIFYING,
    DERIVING_KEY,
    VALIDATING_BACKUP,
    RESTORING,
}

data class BackupProgress(
    val current: Int,
    val total: Int,
    val stage: BackupStage,
)

// --- Errors & Result Sealed Hierarchy ---

sealed interface BackupError {
    data object WrongPassphraseOrCorrupt : BackupError
    data class UnsupportedVersion(val version: Int) : BackupError
    data class TooNew(val schemaVersion: Int) : BackupError
    data class Malformed(val message: String) : BackupError
    data class TooLarge(val message: String) : BackupError
    data object VaultLocked : BackupError
    data object VaultNotSetUp : BackupError
    data class IoError(val message: String) : BackupError
    data object DiskFull : BackupError
    data object Cancelled : BackupError
    data class Unknown(val message: String) : BackupError
}

sealed interface BackupResult<out T> {
    data class Success<out T>(val data: T) : BackupResult<T>
    data class Failure(val error: BackupError) : BackupResult<Nothing>

    val isSuccess: Boolean get() = this is Success
    val isFailure: Boolean get() = this is Failure

    fun getOrNull(): T? = when (this) {
        is Success -> data
        is Failure -> null
    }
}

inline fun <T, R> BackupResult<T>.map(transform: (T) -> R): BackupResult<R> = when (this) {
    is BackupResult.Success -> BackupResult.Success(transform(data))
    is BackupResult.Failure -> BackupResult.Failure(error)
}

// --- Hardening Constraints ---

object BackupConstants {
    const val MAGIC: String = "CVBK"
    const val CURRENT_FORMAT_VERSION: Int = 1
    const val CURRENT_SCHEMA_VERSION: Int = 3
    const val KDF_ID_PBKDF2_SHA256: Int = 1
    const val DEFAULT_PBKDF2_ITERATIONS: Int = 600_000
    const val MIN_PBKDF2_ITERATIONS: Int = 600_000
    const val MAX_PBKDF2_ITERATIONS: Int = 5_000_000
    const val SALT_LENGTH_BYTES: Int = 16
    const val NONCE_PREFIX_LENGTH_BYTES: Int = 4
    const val CHUNK_COUNTER_LENGTH_BYTES: Int = 8
    const val GCM_TAG_LENGTH_BYTES: Int = 16
    const val DEFAULT_CHUNK_SIZE: Int = 64 * 1024 // 64 KiB
    const val MIN_CHUNK_SIZE: Int = 16 * 1024 // 16 KiB
    const val MAX_CHUNK_SIZE: Int = 1024 * 1024 // 1 MiB
    const val HEADER_LENGTH_BYTES: Int = 44

    const val MAX_FILE_SIZE_BYTES: Long = 500L * 1024L * 1024L // 500 MiB
    const val MAX_DECOMPRESSED_BYTES: Long = 256L * 1024L * 1024L // 256 MiB
    const val MAX_RECORD_LINE_LENGTH: Int = 10 * 1024 * 1024 // 10 MiB
    const val MAX_RECORD_COUNT: Int = 100_000
    const val DEFAULT_MAX_PINNED_CLIPS: Int = 25
    const val MIN_PASSPHRASE_LENGTH: Int = 10

    val HKDF_INFO_LABEL: ByteArray = "clipvault-backup-v1".toByteArray(Charsets.UTF_8)
}


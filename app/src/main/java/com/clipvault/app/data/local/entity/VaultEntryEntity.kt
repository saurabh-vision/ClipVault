package com.clipvault.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.clipvault.app.features.vault.VaultEntryType

/**
 * Room entity for stored vault items in table "vault_entries".
 *
 * Security Architecture & Threat Model Notes:
 * 1. [title] and [subtitle] are stored in plaintext within the encrypted database:
 *    - Title is required for search and listing while unlocked.
 *    - Subtitle contains only low-sensitivity, non-reversible masked hints (e.g. "•••• 1234", "j***").
 *    - Users are instructed not to place secret credentials or sensitive tokens in titles.
 * 2. [payloadBlob] holds the [com.clipvault.app.security.CryptoEnvelope] binary representation
 *    of the encrypted JSON payload, encrypted under an HKDF-derived subkey of the VMK using AES-256-GCM.
 * 3. Associated Authenticated Data (AAD) binds the AES-GCM tag to the row [id] and [type].
 * 4. Soft-delete is supported via [deletedAt] for the vault trash.
 */
@Entity(
    tableName = "vault_entries",
    indices = [
        Index(value = ["type"]),
        Index(value = ["isFavorite", "updatedAt"]),
        Index(value = ["deletedAt"]),
        Index(value = ["folderId"]),
        Index(value = ["title"]),
    ],
)
data class VaultEntryEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,

    @ColumnInfo(name = "type")
    val type: VaultEntryType,

    @ColumnInfo(name = "title")
    val title: String,

    @ColumnInfo(name = "subtitle")
    val subtitle: String? = null,

    @ColumnInfo(name = "payloadBlob", typeAffinity = ColumnInfo.BLOB)
    val payloadBlob: ByteArray,

    @ColumnInfo(name = "payloadVersion")
    val payloadVersion: Int,

    @ColumnInfo(name = "folderId")
    val folderId: Long? = null,

    @ColumnInfo(name = "isFavorite")
    val isFavorite: Boolean = false,

    @ColumnInfo(name = "createdAt")
    val createdAt: Long,

    @ColumnInfo(name = "updatedAt")
    val updatedAt: Long,

    @ColumnInfo(name = "lastUsedAt")
    val lastUsedAt: Long? = null,

    @ColumnInfo(name = "deletedAt")
    val deletedAt: Long? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is VaultEntryEntity) return false

        return id == other.id &&
            type == other.type &&
            title == other.title &&
            subtitle == other.subtitle &&
            payloadBlob.contentEquals(other.payloadBlob) &&
            payloadVersion == other.payloadVersion &&
            folderId == other.folderId &&
            isFavorite == other.isFavorite &&
            createdAt == other.createdAt &&
            updatedAt == other.updatedAt &&
            lastUsedAt == other.lastUsedAt &&
            deletedAt == other.deletedAt
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + type.hashCode()
        result = 31 * result + title.hashCode()
        result = 31 * result + (subtitle?.hashCode() ?: 0)
        result = 31 * result + payloadBlob.contentHashCode()
        result = 31 * result + payloadVersion
        result = 31 * result + (folderId?.hashCode() ?: 0)
        result = 31 * result + isFavorite.hashCode()
        result = 31 * result + createdAt.hashCode()
        result = 31 * result + updatedAt.hashCode()
        result = 31 * result + (lastUsedAt?.hashCode() ?: 0)
        result = 31 * result + (deletedAt?.hashCode() ?: 0)
        return result
    }
}


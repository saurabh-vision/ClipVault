package com.clipvault.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Represents a saved clipboard item in the local SQLite database.
 *
 * Index justifications:
 * - [contentHash]: O(1) duplicate lookup and deduplication during clipboard polling/ingestion.
 * - [isPinned, updatedAt]: Composite index optimizing the primary clipboard list query (pinned first, then latest).
 * - [deletedAt]: High-cardinality partition between active items and soft-deleted trash items.
 * - [folderId]: Accelerates folder filtering (planned in Prompt 26) without scanning all records.
 * - [expiresAt]: Accelerates background eviction queries for time-sensitive clips (such as OTP auto-expiry).
 */
@Entity(
    tableName = "clips",
    indices = [
        Index(value = ["contentHash"]),
        Index(value = ["isPinned", "updatedAt"]),
        Index(value = ["deletedAt"]),
        Index(value = ["folderId"]),
        Index(value = ["expiresAt"]),
    ],
)
data class ClipEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val content: String,
    val contentHash: String,
    val type: ClipType = ClipType.TEXT,
    val source: ClipSource,
    val sourcePackage: String? = null,
    val isPinned: Boolean = false,
    val isFavorite: Boolean = false,
    val isSensitive: Boolean = false,
    val copyCount: Int = 1,
    val folderId: Long? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val lastUsedAt: Long? = null,
    val expiresAt: Long? = null,
    val deletedAt: Long? = null,
)


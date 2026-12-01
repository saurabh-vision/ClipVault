package com.clipvault.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Room entity representing a reusable text snippet or canned response template.
 *
 * Invariants:
 * - [title] must be between 1 and 100 characters, trimmed.
 * - [body] must be between 1 and 20,000 characters.
 * - [isFavorite] allows prioritizing frequently used templates.
 * - [useCount] tracks usage frequency.
 * - [folderId] optionally groups templates (reserved for future folder organization).
 * - Indexed by [updatedAt], ([isFavorite], [updatedAt]), [folderId], and [title].
 */
@Entity(
    tableName = "templates",
    indices = [
        Index(value = ["updatedAt"]),
        Index(value = ["isFavorite", "updatedAt"]),
        Index(value = ["folderId"]),
        Index(value = ["title"]),
    ],
)
data class TemplateEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val title: String,
    val body: String,
    val isFavorite: Boolean = false,
    val useCount: Int = 0,
    val folderId: Long? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val lastUsedAt: Long? = null,
)


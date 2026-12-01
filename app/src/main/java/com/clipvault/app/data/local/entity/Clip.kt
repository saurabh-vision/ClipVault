package com.clipvault.app.data.local.entity

/**
 * Classifies clipboard item contents for filtering, formatting, and smart actions.
 */
enum class ClipType {
    TEXT,
    OTP,
    URL,
    PHONE,
    EMAIL,
    UPI,
    IFSC,
    TRACKING,
    OTHER,
}

/**
 * Captures how the clipboard item entered ClipVault.
 */
enum class ClipSource {
    KEYBOARD,
    SHARE,
    PROCESS_TEXT,
    MANUAL,
    OCR,
    IMPORT,
}

/**
 * Domain model representing a clipboard record.
 *
 * This clean entity is exposed to UI layers and external services without Room dependencies.
 */
data class Clip(
    val id: Long = 0,
    val content: String,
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
) {
    /**
     * Whether this clip is currently in the soft-delete trash.
     */
    val isTrashed: Boolean
        get() = deletedAt != null

    /**
     * Generates a sanitized, single-line preview string truncated to at most [maxChars] characters.
     */
    fun preview(maxChars: Int = DEFAULT_PREVIEW_LENGTH): String {
        val singleLine = content.replace(WHITESPACE_REGEX, " ").trim()
        return if (singleLine.length > maxChars) {
            singleLine.take(maxChars).trimEnd() + "…"
        } else {
            singleLine
        }
    }

    companion object {
        const val DEFAULT_PREVIEW_LENGTH: Int = 100
        private val WHITESPACE_REGEX = Regex("\\s+")
    }
}

/**
 * Converts a database [ClipEntity] to a domain [Clip] model.
 */
fun ClipEntity.toDomain(): Clip = Clip(
    id = id,
    content = content,
    type = type,
    source = source,
    sourcePackage = sourcePackage,
    isPinned = isPinned,
    isFavorite = isFavorite,
    isSensitive = isSensitive,
    copyCount = copyCount,
    folderId = folderId,
    createdAt = createdAt,
    updatedAt = updatedAt,
    lastUsedAt = lastUsedAt,
    expiresAt = expiresAt,
    deletedAt = deletedAt,
)

/**
 * Converts a domain [Clip] model to a database [ClipEntity].
 */
fun Clip.toEntity(contentHash: String): ClipEntity = ClipEntity(
    id = id,
    content = content,
    contentHash = contentHash,
    type = type,
    source = source,
    sourcePackage = sourcePackage,
    isPinned = isPinned,
    isFavorite = isFavorite,
    isSensitive = isSensitive,
    copyCount = copyCount,
    folderId = folderId,
    createdAt = createdAt,
    updatedAt = updatedAt,
    lastUsedAt = lastUsedAt,
    expiresAt = expiresAt,
    deletedAt = deletedAt,
)

/**
 * Maps a list of [ClipEntity] to a list of [Clip] domain models.
 */
fun List<ClipEntity>.toDomain(): List<Clip> = map { it.toDomain() }

/**
 * Alias for [toDomain] on a list of entities.
 */
fun List<ClipEntity>.toDomainList(): List<Clip> = toDomain()

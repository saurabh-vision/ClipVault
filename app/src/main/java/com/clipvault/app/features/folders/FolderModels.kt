package com.clipvault.app.features.folders

/**
 * Scope defining which domain entity category a folder belongs to.
 */
enum class FolderScope {
    CLIPS,
    TEMPLATES,
    VAULT,
}

/**
 * Domain representation of a user-defined organizational folder.
 */
data class Folder(
    val id: Long,
    val scope: FolderScope,
    val name: String,
    val iconKey: String,
    val colorHex: String,
    val sortOrder: Int,
    val createdAt: Long,
    val updatedAt: Long,
) {
    val displayOrder: Int get() = sortOrder
}

/**
 * Combined folder domain model with its computed active item count.
 */
data class FolderWithCount(
    val folder: Folder,
    val count: Int,
)

/**
 * Summary returned upon folder deletion detailing the items migrated to "No folder".
 */
data class FolderDeleteSummary(
    val folderId: Long,
    val scope: FolderScope,
    val name: String,
    val itemCount: Int,
    val affectedProtectedClipsCount: Int,
    val affectedRulesCount: Int = 0,
)

/**
 * Summary of records repaired during database folder reference integrity checks.
 */
data class IntegrityRepairResult(
    val clipsRepaired: Int,
    val templatesRepaired: Int,
    val vaultEntriesRepaired: Int,
) {
    val totalRepaired: Int get() = clipsRepaired + templatesRepaired + vaultEntriesRepaired
}

/**
 * Strongly typed validation errors for folder creation and updates.
 */
sealed interface FolderValidationError {
    data object BlankName : FolderValidationError
    data class NameTooLong(val actualLength: Int) : FolderValidationError
    data object ControlCharacters : FolderValidationError
    data class DuplicateName(val name: String) : FolderValidationError
    data object MaxFoldersReached : FolderValidationError
    data class InvalidIcon(val key: String) : FolderValidationError
    data class InvalidColor(val hex: String) : FolderValidationError
}

class FolderValidationException(
    val errors: List<FolderValidationError>,
) : IllegalArgumentException("Folder validation failed: ${errors.joinToString()}")

/**
 * Validation rules and limits for folders.
 */
object FolderValidation {
    const val MAX_NAME_LENGTH: Int = 40
    const val MAX_FOLDERS_PER_SCOPE: Int = 50

    /**
     * Validates name independently for live input field feedback.
     */
    fun validateName(name: String): FolderValidationError? {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return FolderValidationError.BlankName
        if (trimmed.length > MAX_NAME_LENGTH) return FolderValidationError.NameTooLong(trimmed.length)
        if (name.any { it.isISOControl() }) return FolderValidationError.ControlCharacters
        return null
    }

    /**
     * Pure validation function checking constraints against pure domain inputs.
     */
    fun validate(
        name: String,
        iconKey: String,
        colorHex: String,
        existingNamesLower: Set<String> = emptySet(),
        currentFolderCount: Int = 0,
        isEdit: Boolean = false,
    ): List<FolderValidationError> {
        val errors = mutableListOf<FolderValidationError>()
        val trimmed = name.trim()

        if (trimmed.isEmpty()) {
            errors.add(FolderValidationError.BlankName)
        } else if (trimmed.length > MAX_NAME_LENGTH) {
            errors.add(FolderValidationError.NameTooLong(trimmed.length))
        }

        if (name.any { it.isISOControl() }) {
            errors.add(FolderValidationError.ControlCharacters)
        }

        if (trimmed.isNotEmpty() && trimmed.lowercase() in existingNamesLower) {
            errors.add(FolderValidationError.DuplicateName(trimmed))
        }

        if (!isEdit && currentFolderCount >= MAX_FOLDERS_PER_SCOPE) {
            errors.add(FolderValidationError.MaxFoldersReached)
        }

        if (!FolderIcons.isValid(iconKey)) {
            errors.add(FolderValidationError.InvalidIcon(iconKey))
        }

        if (!FolderColors.isValid(colorHex)) {
            errors.add(FolderValidationError.InvalidColor(colorHex))
        }

        return errors
    }
}


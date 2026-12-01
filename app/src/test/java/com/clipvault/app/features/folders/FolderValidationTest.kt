package com.clipvault.app.features.folders

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderValidationTest {

    @Test
    fun validate_validInputs_returnsNoErrors() {
        val errors = FolderValidation.validate(
            name = "Work Documents",
            iconKey = "work",
            colorHex = "#1E88E5",
            existingNamesLower = emptySet(),
            currentFolderCount = 10,
            isEdit = false,
        )
        assertTrue("Expected no errors for valid folder", errors.isEmpty())
    }

    @Test
    fun validate_emptyOrBlankName_returnsBlankNameError() {
        val emptyErrors = FolderValidation.validate(
            name = "",
            iconKey = "folder",
            colorHex = "#1E88E5",
        )
        assertTrue(emptyErrors.any { it is FolderValidationError.BlankName })

        val blankErrors = FolderValidation.validate(
            name = "    ",
            iconKey = "folder",
            colorHex = "#1E88E5",
        )
        assertTrue(blankErrors.any { it is FolderValidationError.BlankName })
    }

    @Test
    fun validate_nameExceedsMaxLength_returnsNameTooLongError() {
        val longName = "A".repeat(FolderValidation.MAX_NAME_LENGTH + 1)
        val errors = FolderValidation.validate(
            name = longName,
            iconKey = "folder",
            colorHex = "#1E88E5",
        )
        assertTrue(errors.any { it is FolderValidationError.NameTooLong })
    }

    @Test
    fun validate_nameExactlyAtMaxLength_isAllowed() {
        val maxName = "A".repeat(FolderValidation.MAX_NAME_LENGTH)
        val errors = FolderValidation.validate(
            name = maxName,
            iconKey = "folder",
            colorHex = "#1E88E5",
        )
        assertFalse(errors.any { it is FolderValidationError.NameTooLong })
    }

    @Test
    fun validate_duplicateName_caseInsensitiveMatch_returnsDuplicateError() {
        val existing = setOf("personal", "work")
        val errors = FolderValidation.validate(
            name = "Work",
            iconKey = "work",
            colorHex = "#1E88E5",
            existingNamesLower = existing,
        )
        assertTrue(errors.any { it is FolderValidationError.DuplicateName })
    }

    @Test
    fun validate_controlCharacters_returnsControlCharactersError() {
        val errors = FolderValidation.validate(
            name = "Project\u0000Alpha",
            iconKey = "folder",
            colorHex = "#1E88E5",
        )
        assertTrue(errors.any { it is FolderValidationError.ControlCharacters })
    }

    @Test
    fun validate_maxFoldersPerScope_createMode_returnsMaxReachedError() {
        val errors = FolderValidation.validate(
            name = "New Folder",
            iconKey = "folder",
            colorHex = "#1E88E5",
            currentFolderCount = FolderValidation.MAX_FOLDERS_PER_SCOPE,
            isEdit = false,
        )
        assertTrue(errors.any { it is FolderValidationError.MaxFoldersReached })
    }

    @Test
    fun validate_maxFoldersPerScope_editMode_doesNotReturnMaxReachedError() {
        val errors = FolderValidation.validate(
            name = "Existing Folder",
            iconKey = "folder",
            colorHex = "#1E88E5",
            currentFolderCount = FolderValidation.MAX_FOLDERS_PER_SCOPE,
            isEdit = true,
        )
        assertFalse(errors.any { it is FolderValidationError.MaxFoldersReached })
    }

    @Test
    fun validate_invalidIconKey_returnsInvalidIconError() {
        val errors = FolderValidation.validate(
            name = "Folder",
            iconKey = "non_existent_icon_key_12345",
            colorHex = "#1E88E5",
        )
        assertTrue(errors.any { it is FolderValidationError.InvalidIcon })
    }

    @Test
    fun validate_invalidColorHex_returnsInvalidColorError() {
        val errors = FolderValidation.validate(
            name = "Folder",
            iconKey = "folder",
            colorHex = "not_a_hex",
        )
        assertTrue(errors.any { it is FolderValidationError.InvalidColor })
    }
}


package com.clipvault.app.features.generator

import com.clipvault.app.data.local.ClearDelay
import com.clipvault.app.security.PassphraseStrength

/**
 * Generation modes supported by ClipVault.
 */
enum class GeneratorMode {
    PASSWORD,
    PASSPHRASE,
}

/**
 * Separator characters for passphrase word separation.
 */
enum class PassphraseSeparator(val value: String) {
    HYPHEN("-"),
    PERIOD("."),
    UNDERSCORE("_"),
    SPACE(" "),
    NONE(""),
}

/**
 * Configuration options for generating randomized passwords.
 */
data class PasswordOptions(
    val length: Int = 20,
    val includeUppercase: Boolean = true,
    val includeLowercase: Boolean = true,
    val includeDigits: Boolean = true,
    val includeSymbols: Boolean = true,
    val excludeAmbiguous: Boolean = true,
    val excludeSimilarSymbols: Boolean = false,
    val minDigits: Int = 0,
    val minSymbols: Int = 0,
    val customExcluded: String = "",
) {
    companion object {
        const val MIN_LENGTH = 8
        const val MAX_LENGTH = 128
        const val DEFAULT_LENGTH = 20
    }
}

/**
 * Configuration options for generating Diceware-style passphrases.
 */
data class PassphraseOptions(
    val wordCount: Int = 5,
    val separator: PassphraseSeparator = PassphraseSeparator.HYPHEN,
    val capitalize: Boolean = false,
    val includeNumber: Boolean = false,
) {
    companion object {
        const val MIN_WORDS = 3
        const val MAX_WORDS = 10
        const val DEFAULT_WORDS = 5
    }
}

/**
 * Encapsulates a generated secret in memory with explicit wipe capability.
 */
class GeneratedSecret(
    val characters: CharArray,
    val entropyBits: Double,
    val isPassphrase: Boolean = false,
) {
    val text: String get() = String(characters)

    fun wipe() {
        characters.fill('\u0000')
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is GeneratedSecret) return false
        return characters.contentEquals(other.characters) &&
            entropyBits == other.entropyBits &&
            isPassphrase == other.isPassphrase
    }

    override fun hashCode(): Int {
        var result = characters.contentHashCode()
        result = 31 * result + entropyBits.hashCode()
        result = 31 * result + isPassphrase.hashCode()
        return result
    }
}

/**
 * Typed validation errors during password or passphrase generation.
 */
sealed interface GeneratorValidationError {
    data object NoCharacterSetsEnabled : GeneratorValidationError
    data class LengthTooShortForMinimums(val minRequired: Int) : GeneratorValidationError
    data class LengthOutOfRange(val length: Int, val min: Int, val max: Int) : GeneratorValidationError
    data class WordCountOutOfRange(val count: Int, val min: Int, val max: Int) : GeneratorValidationError
    data object CharacterPoolEmpty : GeneratorValidationError
    data object WordlistUnavailable : GeneratorValidationError
}

/**
 * UI State for the Generator Screen and Sheet.
 */
data class GeneratorUiState(
    val mode: GeneratorMode = GeneratorMode.PASSWORD,
    val passwordOptions: PasswordOptions = PasswordOptions(),
    val passphraseOptions: PassphraseOptions = PassphraseOptions(),
    val generatedValue: String = "",
    val entropyBits: Double = 0.0,
    val strength: PassphraseStrength = PassphraseStrength.VERY_WEAK,
    val validationError: GeneratorValidationError? = null,
    val showAdvanced: Boolean = false,
    val isWordlistLoading: Boolean = false,
    val copiedSnackbarDelay: ClearDelay? = null,
)


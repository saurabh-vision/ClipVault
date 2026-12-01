package com.clipvault.app.features.generator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class GeneratorEngineTest {

    private val engine = GeneratorEngine()
    private val testWordlist = listOf(
        "abacus", "abdomen", "ability", "ablaze", "academic",
        "battery", "blanket", "bicycle", "border", "breeze",
        "candle", "carpet", "camera", "channel", "clover",
        "dolphin", "dragon", "dinner", "dancer", "doctor",
    )

    @Test
    fun generatePassword_defaultOptions_success() {
        val options = PasswordOptions()
        val result = engine.generatePassword(options)

        assertTrue(result.isSuccess)
        val secret = result.getOrThrow()
        assertEquals(20, secret.characters.size)
        assertEquals(20, secret.text.length)
        assertTrue(secret.entropyBits > 90.0)
        assertFalse(secret.isPassphrase)

        val text = secret.text
        assertTrue("Must contain uppercase", text.any { it.isUpperCase() })
        assertTrue("Must contain lowercase", text.any { it.isLowerCase() })
        assertTrue("Must contain digit", text.any { it.isDigit() })
        assertTrue("Must contain symbol", text.any { it in GeneratorEngine.SYMBOL_CHARS })
    }

    @Test
    fun generatePassword_excludeAmbiguous_neverContainsAmbiguousChars() {
        val options = PasswordOptions(
            length = 50,
            excludeAmbiguous = true,
        )
        val ambiguousChars = GeneratorEngine.AMBIGUOUS_CHARS.toSet()

        repeat(20) {
            val result = engine.generatePassword(options)
            val text = result.getOrThrow().text
            assertTrue(text.none { it in ambiguousChars })
        }
    }

    @Test
    fun generatePassword_excludeSimilarSymbols_neverContainsSimilarSymbols() {
        val options = PasswordOptions(
            length = 50,
            excludeSimilarSymbols = true,
        )
        val similarSymbols = GeneratorEngine.SIMILAR_SYMBOLS.toSet()

        repeat(20) {
            val result = engine.generatePassword(options)
            val text = result.getOrThrow().text
            assertTrue(text.none { it in similarSymbols })
        }
    }

    @Test
    fun generatePassword_customExcluded_filtersRequestedChars() {
        val options = PasswordOptions(
            length = 50,
            customExcluded = "abcABC123!@",
        )
        val excludedChars = "abcABC123!@".toSet()

        repeat(20) {
            val result = engine.generatePassword(options)
            val text = result.getOrThrow().text
            assertTrue(text.none { it in excludedChars })
        }
    }

    @Test
    fun generatePassword_minimumGuarantees_enforced() {
        val options = PasswordOptions(
            length = 25,
            minDigits = 6,
            minSymbols = 5,
        )

        repeat(15) {
            val text = engine.generatePassword(options).getOrThrow().text
            val digitsCount = text.count { it.isDigit() }
            val symbolsCount = text.count { it in GeneratorEngine.SYMBOL_CHARS }

            assertTrue("Digits must be at least 6: was $digitsCount", digitsCount >= 6)
            assertTrue("Symbols must be at least 5: was $symbolsCount", symbolsCount >= 5)
        }
    }

    @Test
    fun generatePassword_noCharacterSetsEnabled_failsValidation() {
        val options = PasswordOptions(
            includeUppercase = false,
            includeLowercase = false,
            includeDigits = false,
            includeSymbols = false,
        )
        val result = engine.generatePassword(options)
        assertTrue(result.isFailure)
        val exception = result.exceptionOrNull() as GeneratorException
        assertEquals(GeneratorValidationError.NoCharacterSetsEnabled, exception.error)
    }

    @Test
    fun generatePassword_lengthOutOfRange_failsValidation() {
        val tooShort = engine.generatePassword(PasswordOptions(length = 7))
        assertTrue(tooShort.isFailure)

        val tooLong = engine.generatePassword(PasswordOptions(length = 129))
        assertTrue(tooLong.isFailure)
    }

    @Test
    fun generatePassword_lengthTooShortForMinimums_failsValidation() {
        val options = PasswordOptions(
            length = 8,
            minDigits = 5,
            minSymbols = 5,
        )
        val result = engine.generatePassword(options)
        assertTrue(result.isFailure)
        val exception = result.exceptionOrNull() as GeneratorException
        assertTrue(exception.error is GeneratorValidationError.LengthTooShortForMinimums)
    }

    @Test
    fun generatePassword_poolEmpty_failsValidation() {
        val options = PasswordOptions(
            includeUppercase = false,
            includeLowercase = false,
            includeDigits = true,
            includeSymbols = false,
            customExcluded = "0123456789",
        )
        val result = engine.generatePassword(options)
        assertTrue(result.isFailure)
        val exception = result.exceptionOrNull() as GeneratorException
        assertEquals(GeneratorValidationError.CharacterPoolEmpty, exception.error)
    }

    @Test
    fun generatePassphrase_defaultOptions_success() {
        val options = PassphraseOptions()
        val result = engine.generatePassphrase(options, testWordlist)

        assertTrue(result.isSuccess)
        val secret = result.getOrThrow()
        assertTrue(secret.isPassphrase)

        val words = secret.text.split("-")
        assertEquals(5, words.size)
        assertTrue(words.all { it in testWordlist })
        assertTrue(secret.entropyBits > 20.0)
    }

    @Test
    fun generatePassphrase_separators_formattedProperly() {
        val separators = listOf(
            PassphraseSeparator.HYPHEN to "-",
            PassphraseSeparator.PERIOD to ".",
            PassphraseSeparator.UNDERSCORE to "_",
            PassphraseSeparator.SPACE to " ",
        )

        for ((sep, char) in separators) {
            val options = PassphraseOptions(separator = sep)
            val text = engine.generatePassphrase(options, testWordlist).getOrThrow().text
            val parts = text.split(char)
            assertEquals(5, parts.size)
        }

        val noneOptions = PassphraseOptions(separator = PassphraseSeparator.NONE)
        val noneText = engine.generatePassphrase(noneOptions, testWordlist).getOrThrow().text
        assertFalse(noneText.contains("-"))
        assertFalse(noneText.contains(" "))
    }

    @Test
    fun generatePassphrase_capitalization_formatsWords() {
        val options = PassphraseOptions(capitalize = true)
        val text = engine.generatePassphrase(options, testWordlist).getOrThrow().text
        val words = text.split("-")
        assertTrue(words.all { it.first().isUpperCase() })
    }

    @Test
    fun generatePassphrase_includeNumber_appendsDigit() {
        val options = PassphraseOptions(includeNumber = true)
        val text = engine.generatePassphrase(options, testWordlist).getOrThrow().text
        val parts = text.split("-")
        assertEquals(6, parts.size)
        assertTrue(parts.last().length == 1 && parts.last().first().isDigit())
    }

    @Test
    fun generatePassphrase_emptyWordlist_failsValidation() {
        val result = engine.generatePassphrase(PassphraseOptions(), emptyList())
        assertTrue(result.isFailure)
        val exception = result.exceptionOrNull() as GeneratorException
        assertEquals(GeneratorValidationError.WordlistUnavailable, exception.error)
    }

    @Test
    fun generatedSecret_wipe_zeroesCharacters() {
        val secret = engine.generatePassword(PasswordOptions(length = 16)).getOrThrow()
        val originalText = secret.text
        assertNotEquals(0, originalText.length)

        secret.wipe()
        assertTrue(secret.characters.all { it == '\u0000' })
    }

    @Test
    fun entropyCalculation_matchesExpectedFormulas() {
        // Password with pool size 64 and length 20 -> 20 * 6 = 120 bits
        val pwdEntropy = GeneratorEngine.calculatePasswordEntropy(poolSize = 64, length = 20)
        assertEquals(120.0, pwdEntropy, 0.001)

        // Passphrase with 5 words from 7776 -> 5 * 12.9248 = ~64.62 bits
        val passEntropy = GeneratorEngine.calculatePassphraseEntropy(
            wordCount = 5,
            wordlistSize = 7776,
            includeNumber = false,
        )
        assertEquals(64.624, passEntropy, 0.01)

        val passEntropyWithNum = GeneratorEngine.calculatePassphraseEntropy(
            wordCount = 5,
            wordlistSize = 7776,
            includeNumber = true,
        )
        assertEquals(64.624 + 3.322, passEntropyWithNum, 0.01)
    }

    @Test
    fun statisticalUniformity_distributionIsBalanced() {
        // Sample digits 0-9 over 10,000 runs, each digit expected ~1,000 times
        val counts = IntArray(10)
        val rng = SecureRandomSource()
        val trials = 10_000

        repeat(trials) {
            val digit = rng.nextInt(10)
            counts[digit]++
        }

        val expected = trials / 10.0
        for (i in counts.indices) {
            val deviation = abs(counts[i] - expected) / expected
            // Deviation should not exceed 10% on 10,000 trials
            assertTrue("Digit $i count ${counts[i]} deviated too much: $deviation", deviation < 0.10)
        }
    }
}


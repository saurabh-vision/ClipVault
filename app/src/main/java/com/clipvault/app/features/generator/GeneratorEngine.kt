package com.clipvault.app.features.generator

import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.ln

/**
 * Abstraction over random number generation to permit deterministic testing
 * and mathematically verified uniform sampling without modulo bias.
 */
interface RandomSource {
    /**
     * Returns a pseudorandom, uniformly distributed int value between 0 (inclusive)
     * and the specified bound (exclusive).
     */
    fun nextInt(bound: Int): Int

    /**
     * Generates user-specified number of random bytes.
     */
    fun nextBytes(bytes: ByteArray)
}

/**
 * Production implementation of [RandomSource] backed by [SecureRandom].
 *
 * Mathematical Guarantee:
 * [SecureRandom.nextInt] internally implements rejection sampling when bound is not a power of 2,
 * discarding bit sequences that fall outside the largest multiple of bound. This eliminates
 * modulo bias entirely.
 */
@Singleton
class SecureRandomSource @Inject constructor() : RandomSource {
    private val secureRandom: SecureRandom = SecureRandom()

    override fun nextInt(bound: Int): Int {
        require(bound > 0) { "bound must be positive: $bound" }
        return secureRandom.nextInt(bound)
    }

    override fun nextBytes(bytes: ByteArray) {
        secureRandom.nextBytes(bytes)
    }
}

/**
 * Wrapper exception carrying a typed [GeneratorValidationError].
 */
class GeneratorException(
    val error: GeneratorValidationError,
) : Exception("Generator error: $error")

/**
 * Offline, cryptographically secure password and passphrase generator engine.
 * Pure Kotlin, JVM-testable without Android framework dependencies.
 */
@Singleton
class GeneratorEngine @Inject constructor(
    private val randomSource: RandomSource,
) {
    constructor() : this(SecureRandomSource())

    companion object {
        const val UPPERCASE_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
        const val LOWERCASE_CHARS = "abcdefghijklmnopqrstuvwxyz"
        const val DIGIT_CHARS = "0123456789"
        const val SYMBOL_CHARS = "!@#$%^&*()-_=+[]{}|;:,.<>?/~"
        const val AMBIGUOUS_CHARS = "0Oo1lI|"
        const val SIMILAR_SYMBOLS = "{}[]()/\\'\"`~,;:.<>"
        const val EFF_LARGE_WORDLIST_SIZE = 7776

        private val LN_2 = ln(2.0)

        /**
         * Computes Shannon entropy in bits for a password sampled from [poolSize] characters.
         * Formula: length * log2(poolSize)
         */
        fun calculatePasswordEntropy(poolSize: Int, length: Int): Double {
            if (poolSize <= 1 || length <= 0) return 0.0
            return length * (ln(poolSize.toDouble()) / LN_2)
        }

        /**
         * Computes Shannon entropy in bits for a Diceware-style passphrase.
         * Formula: wordCount * log2(wordlistSize) + log2(10 if includeNumber else 1)
         */
        fun calculatePassphraseEntropy(
            wordCount: Int,
            wordlistSize: Int = EFF_LARGE_WORDLIST_SIZE,
            includeNumber: Boolean = false,
        ): Double {
            if (wordlistSize <= 1 || wordCount <= 0) return 0.0
            val baseEntropy = wordCount * (ln(wordlistSize.toDouble()) / LN_2)
            val numberEntropy = if (includeNumber) (ln(10.0) / LN_2) else 0.0
            return baseEntropy + numberEntropy
        }
    }

    private fun hasAnyCharacterSetEnabled(options: PasswordOptions): Boolean =
        options.includeUppercase || options.includeLowercase ||
            options.includeDigits || options.includeSymbols

    private fun isAnyEnabledPoolEmpty(
        options: PasswordOptions,
        upper: String,
        lower: String,
        digits: String,
        symbols: String,
    ): Boolean {
        if (options.includeUppercase && upper.isEmpty()) return true
        if (options.includeLowercase && lower.isEmpty()) return true
        if (options.includeDigits && digits.isEmpty()) return true
        if (options.includeSymbols && symbols.isEmpty()) return true
        return false
    }

    private data class CharacterPools(
        val upper: String,
        val lower: String,
        val digits: String,
        val symbols: String,
    ) {
        val union: String get() = upper + lower + digits + symbols
    }

    private fun buildPools(options: PasswordOptions): CharacterPools {
        val excluded = buildSet {
            if (options.excludeAmbiguous) addAll(AMBIGUOUS_CHARS.asIterable())
            if (options.excludeSimilarSymbols) addAll(SIMILAR_SYMBOLS.asIterable())
            addAll(options.customExcluded.asIterable())
        }

        return CharacterPools(
            upper = if (options.includeUppercase) UPPERCASE_CHARS.filter { it !in excluded } else "",
            lower = if (options.includeLowercase) LOWERCASE_CHARS.filter { it !in excluded } else "",
            digits = if (options.includeDigits) DIGIT_CHARS.filter { it !in excluded } else "",
            symbols = if (options.includeSymbols) SYMBOL_CHARS.filter { it !in excluded } else "",
        )
    }

    /**
     * Generates a randomized password respecting the provided [PasswordOptions].
     *
     * Guarantee:
     * - Satisfies all enabled character class minimums (at least 1 per enabled class).
     * - Satisfies [PasswordOptions.minDigits] and [PasswordOptions.minSymbols].
     * - Applies Fisher-Yates shuffle with [RandomSource] to eliminate position bias.
     */
    @Suppress("ReturnCount")
    fun generatePassword(options: PasswordOptions): Result<GeneratedSecret> {
        if (!hasAnyCharacterSetEnabled(options)) {
            return Result.failure(GeneratorException(GeneratorValidationError.NoCharacterSetsEnabled))
        }

        if (options.length !in PasswordOptions.MIN_LENGTH..PasswordOptions.MAX_LENGTH) {
            return Result.failure(
                GeneratorException(
                    GeneratorValidationError.LengthOutOfRange(
                        options.length,
                        PasswordOptions.MIN_LENGTH,
                        PasswordOptions.MAX_LENGTH,
                    ),
                ),
            )
        }

        val pools = buildPools(options)
        if (isAnyEnabledPoolEmpty(options, pools.upper, pools.lower, pools.digits, pools.symbols)) {
            return Result.failure(GeneratorException(GeneratorValidationError.CharacterPoolEmpty))
        }

        val minUpper = if (options.includeUppercase) 1 else 0
        val minLower = if (options.includeLowercase) 1 else 0
        val minDigits = if (options.includeDigits) maxOf(1, options.minDigits) else 0
        val minSymbols = if (options.includeSymbols) maxOf(1, options.minSymbols) else 0

        val requiredLength = minUpper + minLower + minDigits + minSymbols
        if (options.length < requiredLength) {
            return Result.failure(
                GeneratorException(GeneratorValidationError.LengthTooShortForMinimums(requiredLength)),
            )
        }

        val unionPool = pools.union
        if (unionPool.isEmpty()) {
            return Result.failure(GeneratorException(GeneratorValidationError.CharacterPoolEmpty))
        }

        val chars = CharArray(options.length)
        var cursor = 0

        repeat(minUpper) { chars[cursor++] = pools.upper[randomSource.nextInt(pools.upper.length)] }
        repeat(minLower) { chars[cursor++] = pools.lower[randomSource.nextInt(pools.lower.length)] }
        repeat(minDigits) { chars[cursor++] = pools.digits[randomSource.nextInt(pools.digits.length)] }
        repeat(minSymbols) { chars[cursor++] = pools.symbols[randomSource.nextInt(pools.symbols.length)] }

        while (cursor < options.length) {
            chars[cursor++] = unionPool[randomSource.nextInt(unionPool.length)]
        }

        // Uniform Fisher-Yates shuffle
        for (i in chars.indices.reversed()) {
            val j = randomSource.nextInt(i + 1)
            val temp = chars[i]
            chars[i] = chars[j]
            chars[j] = temp
        }

        val entropy = calculatePasswordEntropy(unionPool.length, options.length)
        return Result.success(
            GeneratedSecret(
                characters = chars,
                entropyBits = entropy,
                isPassphrase = false,
            ),
        )
    }

    /**
     * Generates a Diceware-style passphrase using words sampled from [wordlist].
     */
    fun generatePassphrase(
        options: PassphraseOptions,
        wordlist: List<String>,
    ): Result<GeneratedSecret> {
        if (options.wordCount !in PassphraseOptions.MIN_WORDS..PassphraseOptions.MAX_WORDS) {
            return Result.failure(
                GeneratorException(
                    GeneratorValidationError.WordCountOutOfRange(
                        options.wordCount,
                        PassphraseOptions.MIN_WORDS,
                        PassphraseOptions.MAX_WORDS,
                    ),
                ),
            )
        }

        if (wordlist.isEmpty()) {
            return Result.failure(GeneratorException(GeneratorValidationError.WordlistUnavailable))
        }

        val words = ArrayList<String>(options.wordCount)
        repeat(options.wordCount) {
            val pickedWord = wordlist[randomSource.nextInt(wordlist.size)]
            val formattedWord = if (options.capitalize) {
                pickedWord.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
            } else {
                pickedWord
            }
            words.add(formattedWord)
        }

        val joined = words.joinToString(separator = options.separator.value)
        val fullText = if (options.includeNumber) {
            val digit = randomSource.nextInt(10)
            if (options.separator != PassphraseSeparator.NONE) {
                "$joined${options.separator.value}$digit"
            } else {
                "$joined$digit"
            }
        } else {
            joined
        }

        val entropy = calculatePassphraseEntropy(
            wordCount = options.wordCount,
            wordlistSize = wordlist.size,
            includeNumber = options.includeNumber,
        )

        return Result.success(
            GeneratedSecret(
                characters = fullText.toCharArray(),
                entropyBits = entropy,
                isPassphrase = true,
            ),
        )
    }
}


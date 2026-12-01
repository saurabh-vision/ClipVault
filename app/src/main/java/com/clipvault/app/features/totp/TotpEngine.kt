package com.clipvault.app.features.totp

import com.clipvault.app.core.util.TimeProvider
import com.clipvault.app.security.SecretBytes
import java.util.Arrays
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * In-memory holder for a decoded TOTP shared secret backed by wipeable [SecretBytes].
 *
 * Security notes:
 * - Never keeps a plaintext Base32 String in memory.
 * - Call [close] when collapsing a keyboard row, locking the vault, or leaving a screen.
 */
class TotpSecretHandle internal constructor(
    private val secretBytes: SecretBytes,
    val config: TotpConfig,
    val byteLength: Int,
) : AutoCloseable {

    val isShortSecretWarning: Boolean
        get() = byteLength < TotpConstants.RECOMMENDED_SECRET_BYTES

    val isClosed: Boolean
        get() = secretBytes.isWiped

    internal fun <R> useSecretBytes(block: (ByteArray) -> R): TotpResult<R> {
        if (secretBytes.isWiped) return TotpResult.Failure(TotpError.SECRET_WIPED)
        return try {
            TotpResult.Success(secretBytes.useDirect(block))
        } catch (_: IllegalStateException) {
            TotpResult.Failure(TotpError.SECRET_WIPED)
        }
    }

    override fun close() {
        secretBytes.close()
    }

    override fun toString(): String = "TotpSecretHandle(<redacted>)"
}

/**
 * Pure Kotlin RFC 4648 Base32 encoder and strict decoder.
 */
object Base32Codec {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
    private const val BYTE_MASK = 0xFF
    private const val BITS_PER_CHAR = 5
    private const val BITS_PER_BYTE = 8
    private const val CHAR_MASK = 0x1F
    private const val QUANTUM_CHARS = 8
    private const val PAD_1_LEN = 7
    private const val PAD_3_LEN = 5
    private const val PAD_4_LEN = 4
    private const val PAD_6_LEN = 2

    private val DECODE_TABLE = IntArray(128) { -1 }.apply {
        for (i in ALPHABET.indices) {
            val upper = ALPHABET[i]
            val lower = upper.lowercaseChar()
            this[upper.code] = i
            this[lower.code] = i
        }
    }

    /**
     * Decodes a Base32 string into [SecretBytes].
     *
     * Rules:
     * - Case-insensitive (`a-z`, `A-Z`, `2-7`).
     * - Ignores whitespace and `-` separators anywhere in the string.
     * - Accepts optional trailing RFC 4648 `=` padding and strictly rejects malformed padding
     *   or non-Base32 characters.
     */
    fun decode(input: String): TotpResult<SecretBytes> {
        val values = IntArray(input.length)
        try {
            val counts = scanBase32Symbols(input, values)
                ?: return TotpResult.Failure(TotpError.INVALID_BASE32)
            val shapeError = validateShape(dataLen = counts.first, padCount = counts.second)
            if (shapeError != null) return TotpResult.Failure(shapeError)

            val output = unpackFiveBitSymbols(values, counts.first)
            return TotpResult.Success(SecretBytes(output))
        } finally {
            Arrays.fill(values, 0)
        }
    }

    private fun scanBase32Symbols(input: String, values: IntArray): Pair<Int, Int>? {
        var dataLen = 0
        var padCount = 0
        var sawPadding = false

        for (ch in input) {
            when {
                ch.isWhitespace() || ch == '-' -> Unit
                ch == '=' -> {
                    sawPadding = true
                    padCount++
                }
                else -> {
                    val symbol = if (!sawPadding && ch.code < DECODE_TABLE.size) DECODE_TABLE[ch.code] else -1
                    if (symbol < 0) return null
                    values[dataLen++] = symbol
                }
            }
        }
        return dataLen to padCount
    }

    /**
     * Encodes raw bytes to uppercase RFC 4648 Base32 (without padding unless [pad] is true).
     */
    fun encode(bytes: ByteArray, pad: Boolean = false): String {
        if (bytes.isEmpty()) return ""
        val result = StringBuilder(((bytes.size * BITS_PER_BYTE) + BITS_PER_CHAR - 1) / BITS_PER_CHAR)
        var buffer = 0
        var bitsLeft = 0

        for (b in bytes) {
            buffer = (buffer shl BITS_PER_BYTE) or (b.toInt() and BYTE_MASK)
            bitsLeft += BITS_PER_BYTE
            while (bitsLeft >= BITS_PER_CHAR) {
                bitsLeft -= BITS_PER_CHAR
                result.append(ALPHABET[(buffer shr bitsLeft) and CHAR_MASK])
            }
        }
        if (bitsLeft > 0) {
            result.append(ALPHABET[(buffer shl (BITS_PER_CHAR - bitsLeft)) and CHAR_MASK])
        }
        if (pad) {
            while (result.length % QUANTUM_CHARS != 0) {
                result.append('=')
            }
        }
        return result.toString()
    }

    private fun validateShape(dataLen: Int, padCount: Int): TotpError? {
        if (dataLen == 0) {
            return if (padCount > 0) TotpError.INVALID_BASE32 else TotpError.EMPTY_SECRET
        }
        val rem = dataLen % QUANTUM_CHARS
        val expectedPad = when (rem) {
            0 -> 0
            PAD_6_LEN -> 6
            PAD_4_LEN -> 4
            PAD_3_LEN -> 3
            PAD_1_LEN -> 1
            else -> return TotpError.INVALID_BASE32
        }
        if (padCount != 0 && padCount != expectedPad) {
            return TotpError.INVALID_BASE32
        }
        return null
    }

    private fun unpackFiveBitSymbols(values: IntArray, dataLen: Int): ByteArray {
        val outLen = (dataLen * BITS_PER_CHAR) / BITS_PER_BYTE
        val out = ByteArray(outLen)
        var buffer = 0
        var bitsLeft = 0
        var outIndex = 0
        for (i in 0 until dataLen) {
            buffer = (buffer shl BITS_PER_CHAR) or values[i]
            bitsLeft += BITS_PER_CHAR
            if (bitsLeft >= BITS_PER_BYTE) {
                bitsLeft -= BITS_PER_BYTE
                out[outIndex++] = ((buffer shr bitsLeft) and BYTE_MASK).toByte()
            }
        }
        return out
    }
}

/**
 * Pure Kotlin RFC 4226 (HOTP) and RFC 6238 (TOTP) cryptographic generator.
 *
 * Uses [TimeProvider] exclusively for all wall-clock calculations and wipes sensitive
 * HMAC/secret buffers after use.
 */
@Singleton
class TotpEngine @Inject constructor(
    val timeProvider: TimeProvider,
) {

    /**
     * Validates [secretBase32] and [config], returning a wipeable [TotpSecretHandle].
     */
    fun openHandle(
        secretBase32: String,
        config: TotpConfig = TotpConfig(),
    ): TotpResult<TotpSecretHandle> {
        val configError = validateTotpConfig(config)
        if (configError != null) return TotpResult.Failure(configError)

        val decoded = when (val res = Base32Codec.decode(secretBase32)) {
            is TotpResult.Success -> res.value
            is TotpResult.Failure -> return res
        }

        val lengthError = validateSecretByteLength(decoded.size)
        if (lengthError != null) {
            decoded.close()
            return TotpResult.Failure(lengthError)
        }

        return TotpResult.Success(
            TotpSecretHandle(
                secretBytes = decoded,
                config = config,
                byteLength = decoded.size,
            ),
        )
    }

    /**
     * Validates a Base32 secret against RFC 4648 and length limits (`10..128` bytes),
     * returning canonical uppercase unpadded Base32 with spaces/dashes stripped.
     */
    fun normalizeSecret(secretBase32: String): TotpResult<String> {
        return when (val opened = openHandle(secretBase32)) {
            is TotpResult.Failure -> opened
            is TotpResult.Success -> opened.value.use { handle ->
                handle.useSecretBytes { bytes -> Base32Codec.encode(bytes, pad = false) }
            }
        }
    }

    /**
     * Generates a single TOTP code for [timestampMillis] using an open [handle].
     */
    fun generate(
        handle: TotpSecretHandle,
        timestampMillis: Long = timeProvider.nowMillis(),
    ): TotpResult<String> {
        if (timestampMillis < 0L) return TotpResult.Failure(TotpError.INVALID_TIME)
        val configError = validateTotpConfig(handle.config)
        if (configError != null) return TotpResult.Failure(configError)

        val counter = totpCounterAt(timestampMillis, handle.config.periodSeconds)
        return when (
            val inner = handle.useSecretBytes { secret ->
                computeHotp(secret, counter, handle.config.algorithm, handle.config.digits)
            }
        ) {
            is TotpResult.Success -> TotpResult.Success(inner.value)
            is TotpResult.Failure -> inner
        }
    }

    /**
     * Generates a live [TotpCodeSnapshot] containing current code, next window code, and timing progress.
     */
    fun generateSnapshot(
        handle: TotpSecretHandle,
        timestampMillis: Long = timeProvider.nowMillis(),
    ): TotpResult<TotpCodeSnapshot> {
        if (timestampMillis < 0L) return TotpResult.Failure(TotpError.INVALID_TIME)
        val configError = validateTotpConfig(handle.config)
        if (configError != null) return TotpResult.Failure(configError)

        val period = handle.config.periodSeconds
        val counter = totpCounterAt(timestampMillis, period)
        val remaining = totpSecondsRemaining(timestampMillis, period)
        val fraction = totpProgressFraction(timestampMillis, period)

        return when (
            val pairResult = handle.useSecretBytes { secret ->
                val current = computeHotp(secret, counter, handle.config.algorithm, handle.config.digits)
                val next = computeHotp(secret, counter + 1L, handle.config.algorithm, handle.config.digits)
                current to next
            }
        ) {
            is TotpResult.Failure -> pairResult
            is TotpResult.Success -> {
                val (current, next) = pairResult.value
                TotpResult.Success(
                    TotpCodeSnapshot(
                        code = current,
                        nextCode = next,
                        secondsRemaining = remaining,
                        progressFraction = fraction,
                        counter = counter,
                        isExpiringSoon = remaining <= TotpConstants.EXPIRING_WARNING_SECONDS,
                    ),
                )
            }
        }
    }

    /**
     * Generates the code to commit from the ClipVault keyboard: commits the NEXT period's code
     * if fewer than [TotpConstants.KEYBOARD_NEXT_CODE_THRESHOLD_SECONDS] seconds remain.
     */
    fun generateForKeyboard(
        handle: TotpSecretHandle,
        timestampMillis: Long = timeProvider.nowMillis(),
    ): TotpResult<KeyboardTotpSelection> {
        return when (val snapshotResult = generateSnapshot(handle, timestampMillis)) {
            is TotpResult.Failure -> snapshotResult
            is TotpResult.Success -> {
                val snap = snapshotResult.value
                val useNext = snap.secondsRemaining < TotpConstants.KEYBOARD_NEXT_CODE_THRESHOLD_SECONDS
                TotpResult.Success(
                    KeyboardTotpSelection(
                        codeToCommit = if (useNext) snap.nextCode else snap.code,
                        secondsRemaining = snap.secondsRemaining,
                        usedNextPeriod = useNext,
                    ),
                )
            }
        }
    }

    /**
     * Convenience helper that validates a Base32 secret string and generates a snapshot without
     * retaining secret material after returning.
     */
    fun generatePreview(
        secretBase32: String,
        config: TotpConfig = TotpConfig(),
        timestampMillis: Long = timeProvider.nowMillis(),
    ): TotpResult<TotpCodeSnapshot> {
        return when (val handleResult = openHandle(secretBase32, config)) {
            is TotpResult.Failure -> handleResult
            is TotpResult.Success -> handleResult.value.use { handle ->
                generateSnapshot(handle, timestampMillis)
            }
        }
    }

    /**
     * RFC 4226 HOTP generation from raw secret bytes and a 64-bit counter.
     */
    fun generateHotp(
        secretBytes: ByteArray,
        counter: Long,
        algorithm: TotpAlgorithm = TotpAlgorithm.SHA1,
        digits: Int = TotpConstants.DEFAULT_DIGITS,
    ): TotpResult<String> {
        val lengthError = validateSecretByteLength(secretBytes.size)
        if (lengthError != null) return TotpResult.Failure(lengthError)
        if (digits !in TotpConstants.MIN_DIGITS..TotpConstants.MAX_DIGITS) {
            return TotpResult.Failure(TotpError.UNSUPPORTED_DIGITS)
        }
        return TotpResult.Success(computeHotp(secretBytes, counter, algorithm, digits))
    }

    private fun computeHotp(
        secretBytes: ByteArray,
        counter: Long,
        algorithm: TotpAlgorithm,
        digits: Int,
    ): String {
        val counterBytes = ByteArray(COUNTER_BYTE_SIZE)
        var value = counter
        for (i in COUNTER_BYTE_SIZE - 1 downTo 0) {
            counterBytes[i] = (value and LOW_BYTE_MASK).toByte()
            value = value ushr BITS_IN_BYTE
        }

        val mac = Mac.getInstance(algorithm.hmacName)
        var digest: ByteArray? = null
        try {
            mac.init(SecretKeySpec(secretBytes, algorithm.hmacName))
            digest = mac.doFinal(counterBytes)
            val offset = digest[digest.size - 1].toInt() and TRUNCATION_OFFSET_MASK
            val binary = ((digest[offset].toInt() and MSB_MASK) shl SHIFT_24) or
                ((digest[offset + 1].toInt() and BYTE_INT_MASK) shl SHIFT_16) or
                ((digest[offset + 2].toInt() and BYTE_INT_MASK) shl SHIFT_8) or
                (digest[offset + 3].toInt() and BYTE_INT_MASK)
            val otp = binary % POWERS_OF_TEN[digits]
            return otp.toString().padStart(digits, '0')
        } finally {
            Arrays.fill(counterBytes, 0.toByte())
            if (digest != null) Arrays.fill(digest, 0.toByte())
        }
    }

    private companion object {
        const val COUNTER_BYTE_SIZE = 8
        const val LOW_BYTE_MASK = 0xFFL
        const val BYTE_INT_MASK = 0xFF
        const val MSB_MASK = 0x7F
        const val TRUNCATION_OFFSET_MASK = 0x0F
        const val BITS_IN_BYTE = 8
        const val SHIFT_24 = 24
        const val SHIFT_16 = 16
        const val SHIFT_8 = 8
        val POWERS_OF_TEN = intArrayOf(
            1,
            10,
            100,
            1_000,
            10_000,
            100_000,
            1_000_000,
            10_000_000,
            100_000_000,
        )
    }
}

fun validateSecretByteLength(byteLength: Int): TotpError? = when {
    byteLength < TotpConstants.MIN_SECRET_BYTES -> TotpError.SECRET_TOO_SHORT
    byteLength > TotpConstants.MAX_SECRET_BYTES -> TotpError.SECRET_TOO_LONG
    else -> null
}

fun validateTotpConfig(config: TotpConfig): TotpError? = when {
    config.digits !in TotpConstants.MIN_DIGITS..TotpConstants.MAX_DIGITS -> TotpError.UNSUPPORTED_DIGITS
    config.periodSeconds !in TotpConstants.MIN_PERIOD_SECONDS..TotpConstants.MAX_PERIOD_SECONDS ->
        TotpError.UNSUPPORTED_PERIOD
    else -> null
}

fun totpCounterAt(
    timestampMillis: Long,
    periodSeconds: Int = TotpConstants.DEFAULT_PERIOD_SECONDS,
): Long {
    val safePeriod = periodSeconds.coerceIn(TotpConstants.MIN_PERIOD_SECONDS, TotpConstants.MAX_PERIOD_SECONDS)
    val safeMillis = timestampMillis.coerceAtLeast(0L)
    return (safeMillis / TotpConstants.MILLIS_PER_SECOND) / safePeriod.toLong()
}

fun totpSecondsRemaining(
    timestampMillis: Long,
    periodSeconds: Int = TotpConstants.DEFAULT_PERIOD_SECONDS,
): Int {
    val safePeriod = periodSeconds.coerceIn(TotpConstants.MIN_PERIOD_SECONDS, TotpConstants.MAX_PERIOD_SECONDS)
    val safeMillis = timestampMillis.coerceAtLeast(0L)
    val unixSeconds = safeMillis / TotpConstants.MILLIS_PER_SECOND
    val elapsedInWindow = (unixSeconds % safePeriod.toLong()).toInt()
    return safePeriod - elapsedInWindow
}

fun totpProgressFraction(
    timestampMillis: Long,
    periodSeconds: Int = TotpConstants.DEFAULT_PERIOD_SECONDS,
): Float {
    val safePeriod = periodSeconds.coerceIn(TotpConstants.MIN_PERIOD_SECONDS, TotpConstants.MAX_PERIOD_SECONDS)
    val safeMillis = timestampMillis.coerceAtLeast(0L)
    val periodMillis = safePeriod.toLong() * TotpConstants.MILLIS_PER_SECOND
    val elapsedMillis = safeMillis % periodMillis
    return ((periodMillis - elapsedMillis).toFloat() / periodMillis.toFloat()).coerceIn(0f, 1f)
}

fun totpNextCounterStartMillis(
    timestampMillis: Long,
    periodSeconds: Int = TotpConstants.DEFAULT_PERIOD_SECONDS,
): Long {
    val safePeriod = periodSeconds.coerceIn(TotpConstants.MIN_PERIOD_SECONDS, TotpConstants.MAX_PERIOD_SECONDS)
    val counter = totpCounterAt(timestampMillis, safePeriod)
    return (counter + 1L) * safePeriod.toLong() * TotpConstants.MILLIS_PER_SECOND
}

fun totpNextSecondDelayMillis(timestampMillis: Long): Long {
    val safeMillis = timestampMillis.coerceAtLeast(0L)
    val rem = safeMillis % TotpConstants.MILLIS_PER_SECOND
    return (TotpConstants.MILLIS_PER_SECOND - rem).coerceIn(50L, TotpConstants.MILLIS_PER_SECOND)
}

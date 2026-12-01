package com.clipvault.app.security

import android.content.Context
import com.clipvault.app.core.util.TimeProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Categorical strength rating for master passphrases and generated secrets.
 */
enum class PassphraseStrength {
    VERY_WEAK,
    WEAK,
    FAIR,
    GOOD,
    STRONG,
}

data class PassphraseStrengthResult(
    val strength: PassphraseStrength,
    val isAcceptable: Boolean,
    val rejectionReason: String? = null,
)

/**
 * Pure Kotlin estimator for evaluating vault master passphrase quality.
 */
object PassphraseQualityHelper {

    const val MIN_PASSPHRASE_LENGTH = 10

    private val COMMON_PATTERNS = setOf(
        "1234567890",
        "0987654321",
        "password12",
        "password123",
        "password1234",
        "qwertyuiop",
        "asdfghjkl;",
        "zxcvbnm,./",
        "1111111111",
        "0000000000",
        "1234512345",
        "admin12345",
        "administrator",
        "iloveyou12",
        "iloveyou123",
        "letmein1234",
        "welcome1234",
        "monkey1234",
        "football12",
        "dragon1234",
        "master1234",
        "secret1234",
        "clipvault12",
        "clipvault123",
        "correcthorsebatterystaple",
        "trustnoone1",
        "starwars123",
        "princess12",
        "superman12",
        "shadow1234",
        "sunshine12",
        "charlie123",
        "donald1234",
        "whatever12",
        "passphrase",
        "passphrase1",
        "mysecretpass",
        "changeme123",
        "testpass123",
        "default1234",
    )

    private val SEQUENCES = listOf(
        "0123", "1234", "2345", "3456", "4567", "5678", "6789", "7890",
        "0987", "9876", "8765", "7654", "6543", "5432", "4321", "3210",
        "abcd", "bcde", "cdef", "defg", "efgh", "fghi", "ghij", "hijk",
        "ijkl", "jklm", "klmn", "lmno", "mnop", "nopq", "opqr", "pqrs",
        "qrst", "rstu", "stuv", "tuvw", "uvwx", "vwxy", "wxyz",
        "dcba", "edcb", "fedc", "gfed", "hgfe", "ihgf", "jihg", "kjih",
        "lkji", "mlkj", "nmlk", "onml", "ponm", "qpon", "rqpo", "srqp",
        "tsrq", "utsr", "vuts", "wvut", "xwvu", "yxwv", "zyxw",
        "qwer", "wert", "erty", "rtyu", "tyui", "yuio", "uiop",
        "asdf", "sdfg", "dfgh", "fghj", "ghjk", "hjkl",
        "zxcv", "xcvb", "cvbn", "vbnm",
    )

    private fun hasRepetitiveChars(passphrase: CharArray): Boolean {
        if (passphrase.size < 4) return false
        var consecutive = 1
        for (i in 1 until passphrase.size) {
            if (passphrase[i].lowercaseChar() == passphrase[i - 1].lowercaseChar()) {
                consecutive++
                if (consecutive >= 4) return true
            } else {
                consecutive = 1
            }
        }
        return false
    }

    private fun hasSequence(text: String): Boolean {
        val lower = text.lowercase()
        return SEQUENCES.any { lower.contains(it) }
    }

    /**
     * Determines categorical strength directly from Shannon entropy bits (for generated secrets).
     */
    fun fromEntropy(bits: Double): PassphraseStrength {
        return when {
            bits >= 100.0 -> PassphraseStrength.STRONG
            bits >= 80.0 -> PassphraseStrength.GOOD
            bits >= 60.0 -> PassphraseStrength.FAIR
            bits >= 36.0 -> PassphraseStrength.WEAK
            else -> PassphraseStrength.VERY_WEAK
        }
    }

    @Suppress("CyclomaticComplexMethod")
    fun evaluate(passphrase: CharArray): PassphraseStrengthResult {
        if (passphrase.size < MIN_PASSPHRASE_LENGTH) {
            return PassphraseStrengthResult(
                strength = PassphraseStrength.VERY_WEAK,
                isAcceptable = false,
                rejectionReason = "Passphrase must be at least $MIN_PASSPHRASE_LENGTH characters long",
            )
        }

        val text = String(passphrase).lowercase()
        if (COMMON_PATTERNS.contains(text)) {
            return PassphraseStrengthResult(
                strength = PassphraseStrength.VERY_WEAK,
                isAcceptable = false,
                rejectionReason = "Passphrase is too predictable or easily guessed",
            )
        }

        val uniqueChars = passphrase.distinct().size
        if (uniqueChars <= 2) {
            return PassphraseStrengthResult(
                strength = PassphraseStrength.VERY_WEAK,
                isAcceptable = false,
                rejectionReason = "Passphrase lacks character variety",
            )
        }

        val hasRepetition = hasRepetitiveChars(passphrase)
        val hasSeq = hasSequence(text)

        if (hasRepetition && uniqueChars <= 3) {
            return PassphraseStrengthResult(
                strength = PassphraseStrength.VERY_WEAK,
                isAcceptable = false,
                rejectionReason = "Passphrase contains repeated characters",
            )
        }

        var hasUpper = false
        var hasLower = false
        var hasDigit = false
        var hasSpecial = false

        for (c in passphrase) {
            when {
                c.isUpperCase() -> hasUpper = true
                c.isLowerCase() -> hasLower = true
                c.isDigit() -> hasDigit = true
                else -> hasSpecial = true
            }
        }

        var categories = 0
        if (hasUpper) categories++
        if (hasLower) categories++
        if (hasDigit) categories++
        if (hasSpecial) categories++

        val length = passphrase.size
        var baseStrength = when {
            length >= 16 && categories >= 3 -> PassphraseStrength.STRONG
            length >= 14 && categories >= 3 -> PassphraseStrength.GOOD
            length >= 12 && categories >= 3 -> PassphraseStrength.FAIR
            length >= 14 && categories >= 2 -> PassphraseStrength.FAIR
            length >= 10 && categories >= 2 -> PassphraseStrength.WEAK
            else -> PassphraseStrength.VERY_WEAK
        }

        // Apply penalty for repeated characters or known sequences
        if (hasRepetition || hasSeq) {
            baseStrength = when (baseStrength) {
                PassphraseStrength.STRONG -> PassphraseStrength.GOOD
                PassphraseStrength.GOOD -> PassphraseStrength.FAIR
                PassphraseStrength.FAIR -> PassphraseStrength.WEAK
                PassphraseStrength.WEAK -> PassphraseStrength.VERY_WEAK
                PassphraseStrength.VERY_WEAK -> PassphraseStrength.VERY_WEAK
            }
        }

        return PassphraseStrengthResult(
            strength = baseStrength,
            isAcceptable = baseStrength >= PassphraseStrength.WEAK,
            rejectionReason = if (baseStrength < PassphraseStrength.WEAK) {
                if (hasSeq) {
                    "Passphrase contains predictable sequences"
                } else if (hasRepetition) {
                    "Passphrase contains repeated characters"
                } else {
                    "Passphrase is too weak"
                }
            } else {
                null
            },
        )
    }
}

/**
 * Throttles brute-force passphrase unlock attempts with escalating cool-down delays.
 */
@Singleton
class PassphraseAttemptLimiter internal constructor(
    private val context: Context?,
    private val timeProvider: TimeProvider,
    private val storageDir: File?,
) {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        timeProvider: TimeProvider,
    ) : this(
        context = context,
        timeProvider = timeProvider,
        storageDir = null,
    )

    internal constructor(
        storageDir: File,
        timeProvider: TimeProvider,
    ) : this(
        context = null,
        timeProvider = timeProvider,
        storageDir = storageDir,
    )

    private val lock = Any()
    private val stateFile: File by lazy {
        File(storageDir ?: context!!.noBackupFilesDir, THROTTLE_STATE_FILE)
    }

    private var cachedFailureCount: Int = 0
    private var cachedLastFailureEpochMs: Long = 0L

    init {
        loadState()
    }

    fun isThrottled(nowMillis: Long = timeProvider.nowMillis()): Boolean {
        return getRemainingThrottleMillis(nowMillis) > 0L
    }

    fun getRemainingThrottleMillis(nowMillis: Long = timeProvider.nowMillis()): Long {
        synchronized(lock) {
            val requiredDelay = getRequiredDelayMillis(cachedFailureCount)
            if (requiredDelay == 0L) return 0L

            val elapsed = nowMillis - cachedLastFailureEpochMs
            if (elapsed < 0L) {
                return requiredDelay
            }
            return (requiredDelay - elapsed).coerceAtLeast(0L)
        }
    }

    fun recordFailure(nowMillis: Long = timeProvider.nowMillis()) {
        synchronized(lock) {
            cachedFailureCount++
            cachedLastFailureEpochMs = nowMillis
            persistState()
        }
    }

    fun recordSuccess() {
        synchronized(lock) {
            cachedFailureCount = 0
            cachedLastFailureEpochMs = 0L
            if (stateFile.exists()) {
                stateFile.delete()
            }
        }
    }

    private fun getRequiredDelayMillis(failures: Int): Long {
        return when {
            failures < 3 -> 0L
            failures == 3 -> 5_000L
            failures == 4 -> 30_000L
            failures == 5 -> 60_000L
            failures == 6 -> 300_000L
            failures == 7 -> 900_000L
            else -> 3_600_000L
        }
    }

    private fun persistState() {
        try {
            val tmp = File(stateFile.parentFile, "$THROTTLE_STATE_FILE.tmp")
            DataOutputStream(FileOutputStream(tmp)).use { out ->
                out.writeInt(STATE_VERSION)
                out.writeInt(cachedFailureCount)
                out.writeLong(cachedLastFailureEpochMs)
            }
            if (!tmp.renameTo(stateFile)) {
                tmp.copyTo(stateFile, overwrite = true)
                tmp.delete()
            }
        } catch (_: Exception) {
            // Best effort persistence
        }
    }

    private fun loadState() {
        synchronized(lock) {
            if (!stateFile.exists()) return
            try {
                DataInputStream(FileInputStream(stateFile)).use { input ->
                    val version = input.readInt()
                    if (version == STATE_VERSION) {
                        cachedFailureCount = input.readInt()
                        cachedLastFailureEpochMs = input.readLong()
                    }
                }
            } catch (_: Exception) {
                cachedFailureCount = 0
                cachedLastFailureEpochMs = 0L
            }
        }
    }

    companion object {
        private const val THROTTLE_STATE_FILE = "clipvault_vault_throttle.bin"
        private const val STATE_VERSION = 1
    }
}


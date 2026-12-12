package com.clipvault.app.features.totp

import android.content.Context
import android.provider.Settings
import androidx.annotation.StringRes
import com.saurabhvision.clipvault.R
import com.clipvault.app.data.local.ClearDelay
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.Serializable
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Constants and bounds governing offline TOTP key validation, timing, and UI safety.
 */
object TotpConstants {
    const val MIN_SECRET_BYTES = 10
    const val RECOMMENDED_SECRET_BYTES = 16
    const val MAX_SECRET_BYTES = 128

    const val MIN_DIGITS = 6
    const val MAX_DIGITS = 8
    const val DEFAULT_DIGITS = 6

    const val MIN_PERIOD_SECONDS = 15
    const val MAX_PERIOD_SECONDS = 120
    const val DEFAULT_PERIOD_SECONDS = 30

    const val EXPIRING_WARNING_SECONDS = 5
    const val KEYBOARD_NEXT_CODE_THRESHOLD_SECONDS = 2

    const val MAX_OTPAUTH_URI_LENGTH = 2000
    const val MAX_OTPAUTH_QUERY_PARAMS = 20

    const val MAX_TOTP_CLIPBOARD_CLEAR_MILLIS = 120_000L
    const val MILLIS_PER_SECOND = 1000L
}

/**
 * Supported HMAC algorithms for RFC 6238 TOTP code generation.
 */
@Serializable
enum class TotpAlgorithm(
    val hmacName: String,
    val uriValue: String,
    val displayLabel: String,
) {
    SHA1(hmacName = "HmacSHA1", uriValue = "SHA1", displayLabel = "SHA-1"),
    SHA256(hmacName = "HmacSHA256", uriValue = "SHA256", displayLabel = "SHA-256"),
    SHA512(hmacName = "HmacSHA512", uriValue = "SHA512", displayLabel = "SHA-512"),
}

/**
 * Parameters describing how TOTP codes are generated for an account.
 */
@Serializable
data class TotpConfig(
    val algorithm: TotpAlgorithm = TotpAlgorithm.SHA1,
    val digits: Int = TotpConstants.DEFAULT_DIGITS,
    val periodSeconds: Int = TotpConstants.DEFAULT_PERIOD_SECONDS,
) {
    val isDefault: Boolean
        get() = algorithm == TotpAlgorithm.SHA1 &&
            digits == TotpConstants.DEFAULT_DIGITS &&
            periodSeconds == TotpConstants.DEFAULT_PERIOD_SECONDS
}

/**
 * Typed failures produced by the Base32 codec and HOTP/TOTP engine. Never contains secrets.
 */
enum class TotpError {
    EMPTY_SECRET,
    INVALID_BASE32,
    SECRET_TOO_SHORT,
    SECRET_TOO_LONG,
    UNSUPPORTED_DIGITS,
    UNSUPPORTED_PERIOD,
    SECRET_WIPED,
    INVALID_TIME,
}

/**
 * Result wrapper for TOTP operations so invalid inputs fail cleanly without throwing.
 */
sealed interface TotpResult<out T> {
    data class Success<T>(val value: T) : TotpResult<T>
    data class Failure(val error: TotpError) : TotpResult<Nothing>

    fun getOrNull(): T? = (this as? Success<T>)?.value
    fun errorOrNull(): TotpError? = (this as? Failure)?.error
}

/**
 * Live snapshot of the current and next TOTP codes and remaining window time.
 */
data class TotpCodeSnapshot(
    val code: String,
    val nextCode: String,
    val secondsRemaining: Int,
    val progressFraction: Float,
    val counter: Long,
    val isExpiringSoon: Boolean,
) {
    override fun toString(): String =
        "TotpCodeSnapshot(remaining=${secondsRemaining}s, counter=$counter, code=<redacted>)"
}

/**
 * Keyboard commit payload choosing either the current code or the next period's code
 * when fewer than [TotpConstants.KEYBOARD_NEXT_CODE_THRESHOLD_SECONDS] seconds remain.
 */
data class KeyboardTotpSelection(
    val codeToCommit: String,
    val secondsRemaining: Int,
    val usedNextPeriod: Boolean,
) {
    override fun toString(): String =
        "KeyboardTotpSelection(remaining=${secondsRemaining}s, usedNext=$usedNextPeriod, code=<redacted>)"
}

/**
 * Reasons an `otpauth://` URI cannot be parsed or supported.
 */
enum class OtpAuthError {
    EMPTY,
    TOO_LONG,
    NOT_OTPAUTH,
    NOT_SUPPORTED_HOTP,
    NOT_SUPPORTED_YET,
    INVALID_FORMAT,
    MISSING_SECRET,
    DUPLICATE_SECRET,
    INVALID_SECRET,
    SECRET_TOO_SHORT,
    SECRET_TOO_LONG,
    UNSUPPORTED_ALGORITHM,
    UNSUPPORTED_DIGITS,
    UNSUPPORTED_PERIOD,
    TOO_MANY_PARAMS,
}

/**
 * Parsed fields extracted from an `otpauth://totp/...` URI.
 */
data class ParsedOtpAuth(
    val label: String,
    val accountName: String,
    val issuer: String?,
    val normalizedSecret: String,
    val config: TotpConfig,
    val secretByteLength: Int,
    val isShortSecretWarning: Boolean,
) {
    override fun toString(): String = "ParsedOtpAuth(<redacted>)"
}

/**
 * Result of parsing a pasted or shared `otpauth://` URI.
 */
sealed interface OtpAuthResult {
    data class Success(val value: ParsedOtpAuth) : OtpAuthResult
    data class Failure(val error: OtpAuthError) : OtpAuthResult
}

/**
 * Abstracts Android's automatic network time setting for testability without calling ContentResolver in JVM tests.
 */
fun interface AutoTimeChecker {
    fun isAutoTimeEnabled(): Boolean
}

/**
 * Production [AutoTimeChecker] reading `Settings.Global.AUTO_TIME`.
 * Fails open (`true`) if system settings cannot be queried so normal UI is not blocked.
 */
@Singleton
class DefaultAutoTimeChecker @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : AutoTimeChecker {
    @Suppress("TooGenericExceptionCaught")
    override fun isAutoTimeEnabled(): Boolean {
        return try {
            Settings.Global.getInt(context.contentResolver, Settings.Global.AUTO_TIME, 1) == 1
        } catch (_: Exception) {
            true
        }
    }
}

/**
 * Formats a TOTP code with middle spacing when [groupDigits] is enabled (e.g. `"123 456"` or `"1234 5678"`).
 */
fun formatTotpCode(code: String, groupDigits: Boolean): String {
    if (!groupDigits || code.length < 4) return code
    val splitIndex = code.length / 2
    return "${code.substring(0, splitIndex)} ${code.substring(splitIndex)}"
}

/**
 * Caps a user's clipboard auto-clear delay so timed TOTP clears never exceed 2 minutes.
 */
fun capTotpClearDelay(delay: ClearDelay): ClearDelay =
    if (delay.durationMillis > TotpConstants.MAX_TOTP_CLIPBOARD_CLEAR_MILLIS) ClearDelay.MIN_2 else delay

/**
 * Maps [ClearDelay] to the Prompt 21 localized snackbar string resource.
 */
@StringRes
fun clearDelaySnackbarRes(delay: ClearDelay): Int = when (delay) {
    ClearDelay.OFF -> R.string.snackbar_copied
    ClearDelay.SEC_15 -> R.string.snackbar_copied_clears_15s
    ClearDelay.SEC_30 -> R.string.snackbar_copied_clears_30s
    ClearDelay.SEC_60 -> R.string.snackbar_copied_clears_60s
    ClearDelay.MIN_2 -> R.string.snackbar_copied_clears_2m
}

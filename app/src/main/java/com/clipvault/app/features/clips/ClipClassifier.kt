package com.clipvault.app.features.clips

import com.clipvault.app.data.local.entity.ClipType
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Indicators for sensitive data that may require special handling or masking.
 */
enum class SensitivityHint {
    NONE,
    POSSIBLE_CARD,
    POSSIBLE_AADHAAR,
    POSSIBLE_PAN,
    POSSIBLE_SECRET,
}

/**
 * Result of content classification on clipboard text.
 *
 * @property type Classified semantic type for the clipboard text.
 * @property extractedValue Normalised key entity extracted (e.g. clean URL, phone, OTP digits, IFSC).
 * @property sensitivity Sensitivity hint flagging payment cards, national IDs, or secrets.
 * @property expiresInMillis Optional relative expiry duration in milliseconds (e.g. 10 minutes for OTPs).
 */
data class ClassificationResult(
    val type: ClipType,
    val extractedValue: String? = null,
    val sensitivity: SensitivityHint = SensitivityHint.NONE,
    val expiresInMillis: Long? = null,
)

/**
 * Contract for classifying copied clipboard text and detecting sensitive patterns.
 */
interface ClipClassifier {
    /**
     * Inspects [text] and returns a [ClassificationResult] containing the semantic type,
     * any extracted key values, sensitivity hints, and automatic expiration durations.
     */
    fun classify(text: String): ClassificationResult
}

/**
 * Utility for verifying payment card numbers using the Luhn modulus 10 algorithm.
 */
object LuhnChecksum {
    private const val MIN_CARD_DIGITS = 13
    private const val MAX_CARD_DIGITS = 19
    private const val DOUBLE_DIGIT_SUBTRACT = 9
    private const val MODULUS = 10

    /**
     * Validates whether digits extracted from [number] satisfy the Luhn checksum.
     * Standard payment card numbers must contain between 13 and 19 digits.
     */
    fun isValid(number: String): Boolean {
        var sum = 0
        var alternate = false
        var digitCount = 0

        for (i in number.length - 1 downTo 0) {
            val char = number[i]
            if (char.isWhitespace() || char == '-') continue
            if (!char.isDigit()) return false

            digitCount++
            var d = char - '0'
            if (alternate) {
                d *= 2
                if (d > DOUBLE_DIGIT_SUBTRACT) {
                    d -= DOUBLE_DIGIT_SUBTRACT
                }
            }
            sum += d
            alternate = !alternate
        }

        return digitCount in MIN_CARD_DIGITS..MAX_CARD_DIGITS && sum % MODULUS == 0
    }
}

/**
 * Pure Kotlin, zero-dependency content classifier and entity extractor.
 *
 * Accuracy takes priority over cleverness: ambiguous inputs remain [ClipType.TEXT].
 */
@Singleton
class DefaultClipClassifier @Inject constructor() : ClipClassifier {

    override fun classify(text: String): ClassificationResult {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            return ClassificationResult(type = ClipType.TEXT)
        }

        val analysisTarget = if (trimmed.length > MAX_ANALYSIS_LENGTH) {
            trimmed.substring(0, MAX_ANALYSIS_LENGTH)
        } else {
            trimmed
        }

        val sensitivity = detectSensitivity(analysisTarget)
        val (classifiedType, extracted) = determineTypeAndValue(analysisTarget, sensitivity)

        // Safety override: sensitive numbers must never be flagged as OTP or PHONE
        val finalType = if (sensitivity != SensitivityHint.NONE &&
            (classifiedType == ClipType.OTP || classifiedType == ClipType.PHONE)
        ) {
            ClipType.TEXT
        } else {
            classifiedType
        }

        val expiresInMillis = if (finalType == ClipType.OTP) OTP_EXPIRY_MILLIS else null

        return ClassificationResult(
            type = finalType,
            extractedValue = extracted,
            sensitivity = sensitivity,
            expiresInMillis = expiresInMillis,
        )
    }

    private fun detectSensitivity(input: String): SensitivityHint {
        if (CARD_CANDIDATE_REGEX.matches(input) && LuhnChecksum.isValid(input)) {
            return SensitivityHint.POSSIBLE_CARD
        }

        if (AADHAAR_REGEX.matches(input)) {
            return SensitivityHint.POSSIBLE_AADHAAR
        }

        if (PAN_REGEX.matches(input)) {
            return SensitivityHint.POSSIBLE_PAN
        }

        if (isSecretPattern(input)) {
            return SensitivityHint.POSSIBLE_SECRET
        }

        return SensitivityHint.NONE
    }

    private fun determineTypeAndValue(
        input: String,
        sensitivity: SensitivityHint,
    ): Pair<ClipType, String?> {
        // 0. TOTP provisioning/migration URIs stay plain TEXT with POSSIBLE_SECRET hint
        if (isOtpAuthPattern(input)) {
            return Pair(ClipType.TEXT, null)
        }

        // 1. Email check
        if (EMAIL_REGEX.matches(input)) {
            return Pair(ClipType.EMAIL, input)
        }

        // 2. UPI check (no dot after @, or upi:// URI)
        val upiMatch = extractUpi(input)
        if (upiMatch != null) {
            return Pair(ClipType.UPI, upiMatch)
        }

        // 3. URL check
        val (isWholeUrl, urlValue) = extractUrl(input)
        if (isWholeUrl) {
            return Pair(ClipType.URL, urlValue)
        }

        // 4. IFSC check
        if (IFSC_REGEX.matches(input)) {
            return Pair(ClipType.IFSC, input.uppercase())
        }

        // 5. Phone check (excluded if card or aadhaar)
        if (sensitivity != SensitivityHint.POSSIBLE_CARD && sensitivity != SensitivityHint.POSSIBLE_AADHAAR) {
            val phone = extractPhone(input)
            if (phone != null) {
                return Pair(ClipType.PHONE, phone)
            }
        }

        // 6. OTP check
        val otp = extractOtp(input)
        if (otp != null) {
            return Pair(ClipType.OTP, otp)
        }

        // 7. Tracking check
        val tracking = extractTracking(input)
        if (tracking != null) {
            return Pair(ClipType.TRACKING, tracking)
        }

        // 8. Plain text (may have embedded URL extracted)
        return Pair(ClipType.TEXT, urlValue)
    }

    private fun extractUpi(input: String): String? {
        if (UPI_URI_REGEX.matches(input) || UPI_HANDLE_REGEX.matches(input)) {
            return input
        }
        return null
    }

    private fun extractUrl(input: String): Pair<Boolean, String?> {
        if (input.startsWith("mailto:", ignoreCase = true) || input.startsWith("tel:", ignoreCase = true)) {
            return Pair(false, null)
        }

        val isWholeUrl = HTTP_URL_REGEX.matches(input) ||
            WWW_URL_REGEX.matches(input) ||
            BARE_DOMAIN_REGEX.matches(input) ||
            BARE_IP_REGEX.matches(input)

        if (isWholeUrl) {
            return Pair(true, input)
        }

        val embeddedMatch = EMBEDDED_URL_REGEX.find(input)
        val cleanEmbedded = embeddedMatch?.value?.trimEnd('.', ',', ';', '!', '?', ')')
        return Pair(false, cleanEmbedded)
    }

    private fun extractPhone(input: String): String? {
        if (!PHONE_CHARS_REGEX.matches(input)) return null

        val hasLeadingPlus = input.startsWith("+")
        val digits = input.filter { it.isDigit() }

        // Indian mobile with country prefix (+91 or 91)
        if (digits.length == INDIAN_PHONE_WITH_PREFIX_LEN && digits.startsWith("91") && digits[2] in '6'..'9') {
            return if (hasLeadingPlus) "+$digits" else digits
        }

        // Indian mobile with trunk prefix (0)
        if (digits.length == INDIAN_PHONE_WITH_TRUNK_LEN && digits.startsWith("0") && digits[1] in '6'..'9') {
            return digits
        }

        // Plain Indian mobile (10 digits starting with 6-9)
        if (!hasLeadingPlus && digits.length == INDIAN_PHONE_LEN && digits[0] in '6'..'9') {
            return digits
        }

        // Generic international E.164 phone
        if (hasLeadingPlus && digits.length in MIN_E164_DIGITS..MAX_E164_DIGITS) {
            return "+$digits"
        }

        return null
    }

    private fun extractOtp(input: String): String? {
        val isAllDigits = input.all { it.isDigit() }
        if (isAllDigits && input.length in MIN_OTP_DIGITS..MAX_OTP_DIGITS) {
            // Disambiguate standalone 4-digit years (1900..2100)
            if (input.length == 4) {
                val year = input.toIntOrNull()
                if (year != null && year in YEAR_LOWER_BOUND..YEAR_UPPER_BOUND) {
                    return null
                }
            }
            return input
        }

        if (OTP_KEYWORD_REGEX.containsMatchIn(input)) {
            val match = OTP_GROUP_REGEX.find(input)
            if (match != null) {
                return match.groupValues.getOrNull(1) ?: match.value
            }
        }

        return null
    }

    private fun extractTracking(input: String): String? {
        if (UPS_TRACKING_REGEX.matches(input)) {
            return input.uppercase()
        }

        if (S10_TRACKING_REGEX.matches(input)) {
            return input.uppercase()
        }

        val match = KEYWORD_TRACKING_REGEX.find(input)
        if (match != null) {
            val candidate = match.groupValues[1]
            // Must contain at least one letter and one digit to avoid bare number matches
            if (candidate.any { it.isDigit() } && candidate.any { it.isLetter() }) {
                return candidate.uppercase()
            }
        }

        return null
    }

    private fun isSecretPattern(input: String): Boolean {
        if (isOtpAuthPattern(input)) {
            return true
        }

        if (input.contains("-----BEGIN") && input.contains("PRIVATE KEY-----")) {
            return true
        }

        if (input.startsWith("sk-") && input.length >= MIN_SECRET_PREFIX_LEN) {
            return true
        }

        if (GITHUB_TOKEN_REGEX.matches(input)) {
            return true
        }

        if (AWS_KEY_REGEX.matches(input)) {
            return true
        }

        return isHighEntropyToken(input)
    }

    private fun isHighEntropyToken(input: String): Boolean {
        if (input.length !in MIN_ENTROPY_TOKEN_LEN..MAX_ENTROPY_TOKEN_LEN) return false
        if (input.any { it.isWhitespace() }) return false

        // Exclude obvious non-secrets
        if (input.contains("@") || input.contains("://") || input.startsWith("www.")) return false

        val hasLetters = input.any { it.isLetter() }
        val hasDigits = input.any { it.isDigit() }
        if (!hasLetters || !hasDigits) return false

        val hasMixedCase = input.any { it.isLowerCase() } && input.any { it.isUpperCase() }
        val hasSymbols = input.any { it in SECRET_SYMBOLS }

        return hasMixedCase || hasSymbols
    }

    companion object {
        const val MAX_ANALYSIS_LENGTH: Int = 10_000
        const val OTP_EXPIRY_MILLIS: Long = 10 * 60 * 1000L // 10 minutes

        private const val MIN_OTP_DIGITS = 4
        private const val MAX_OTP_DIGITS = 8
        private const val YEAR_LOWER_BOUND = 1900
        private const val YEAR_UPPER_BOUND = 2100

        private const val INDIAN_PHONE_LEN = 10
        private const val INDIAN_PHONE_WITH_TRUNK_LEN = 11
        private const val INDIAN_PHONE_WITH_PREFIX_LEN = 12
        private const val MIN_E164_DIGITS = 8
        private const val MAX_E164_DIGITS = 15

        private const val MIN_SECRET_PREFIX_LEN = 20
        private const val MIN_ENTROPY_TOKEN_LEN = 20
        private const val MAX_ENTROPY_TOKEN_LEN = 256
        private val SECRET_SYMBOLS = setOf('_', '-', '/', '+', '=')

        // Payment card candidate format (13-19 digits, allowing spaces and dashes)
        private val CARD_CANDIDATE_REGEX = Regex("^[0-9 -]{13,30}$")

        // 12-digit Indian Aadhaar number with optional 4-4-4 grouping
        private val AADHAAR_REGEX = Regex("^[2-9][0-9]{3}[ -]?[0-9]{4}[ -]?[0-9]{4}$")

        // 10-character Indian PAN number (5 letters, 4 digits, 1 letter)
        private val PAN_REGEX = Regex("^[A-Za-z]{5}[0-9]{4}[A-Za-z]$")

        // GitHub personal and service token prefixes
        private val GITHUB_TOKEN_REGEX = Regex("^(?:ghp_|gho_|ghu_|ghs_|ghr_)[A-Za-z0-9_]{20,}$")

        // AWS standard IAM access key format
        private val AWS_KEY_REGEX = Regex("^AKIA[0-9A-Z]{16}$")

        // Standard practical email address pattern
        private val EMAIL_REGEX = Regex("^[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,63}$")

        // Indian UPI Virtual Payment Address (handle@bank with NO dot after @)
        private val UPI_HANDLE_REGEX = Regex("^[a-zA-Z0-9._-]+@[a-zA-Z0-9]+$")

        // Standard UPI intent URI
        private val UPI_URI_REGEX = Regex("^upi://pay\\?.+$", RegexOption.IGNORE_CASE)

        // HTTP / HTTPS whole-clip URL pattern
        private val HTTP_URL_REGEX = Regex(
            "^https?://(?:[a-zA-Z0-9-._~%!$&'()*+,;=:]+@)?" +
                "(?:[a-zA-Z0-9.-]+|(?:\\d{1,3}\\.){3}\\d{1,3})" +
                "(?::[0-9]{1,5})?(?:/[^\\s]*)?$",
            RegexOption.IGNORE_CASE,
        )

        // World-Wide-Web prefixed whole-clip URL pattern
        private val WWW_URL_REGEX = Regex(
            "^www\\.[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,63}(?::[0-9]{1,5})?(?:/[^\\s]*)?$",
            RegexOption.IGNORE_CASE,
        )

        // Bare domain with recognized common top-level domain
        private val BARE_DOMAIN_REGEX = Regex(
            "^[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?" +
                "(?:\\.[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?)*\\." +
                "(?:com|org|net|edu|gov|mil|io|in|co|ai|app|dev|me|info|biz|tech|online|store|site|xyz|cloud|cc|tv|" +
                "uk|us|de|fr|jp|ca|au|co\\.in|org\\.in|ac\\.in)(?:/[^\\s]*)?$",
            RegexOption.IGNORE_CASE,
        )

        // Raw IPv4 address with optional port and path
        private val BARE_IP_REGEX = Regex("^(?:\\d{1,3}\\.){3}\\d{1,3}(?::[0-9]{1,5})?(?:/[^\\s]*)?$")

        // Scans for first embedded URL in arbitrary body of text
        private val EMBEDDED_URL_REGEX = Regex("https?://[^\\s]+|www\\.[^\\s]+")

        // Indian Financial System Code (IFSC: 4 letters, '0', 6 alphanumeric characters)
        private val IFSC_REGEX = Regex("^[A-Za-z]{4}0[A-Za-z0-9]{6}$")

        // Standalone phone number character validation pattern
        private val PHONE_CHARS_REGEX = Regex("^[+]?[0-9 ()-]{7,25}$")

        // Keywords signifying one-time passwords and verification codes
        private val OTP_KEYWORD_REGEX = Regex(
            "(?i)\\b(?:otp|code|verification|verify|passcode|pin|one-time|security\\s+code|kripya)\\b",
        )

        // 4-8 digit OTP group pattern (optional single letter prefix e.g. G-123456)
        private val OTP_GROUP_REGEX = Regex("(?:[A-Za-z]-)?\\b([0-9]{4,8})\\b")

        // UPS tracking number (1Z + 16 alphanumeric characters)
        private val UPS_TRACKING_REGEX = Regex("^1Z[0-9A-Za-z]{16}$", RegexOption.IGNORE_CASE)

        // Universal Postal Union S10 standard (2 letters + 9 digits + 2 letters)
        private val S10_TRACKING_REGEX = Regex("^[A-Za-z]{2}[0-9]{9}[A-Za-z]{2}$")

        // Keywords preceding airway bill or parcel tracking identifier
        private val KEYWORD_TRACKING_REGEX = Regex("(?i)\\b(?:awb|tracking)\\b[\\s:#=-]*([A-Za-z0-9]{10,20})\\b")
    }
}

private fun isOtpAuthPattern(input: String): Boolean {
    val firstToken = input.trimStart().takeWhile { !it.isWhitespace() }
    return firstToken.startsWith("otpauth://", ignoreCase = true) ||
        firstToken.startsWith("otpauth-migration://", ignoreCase = true)
}


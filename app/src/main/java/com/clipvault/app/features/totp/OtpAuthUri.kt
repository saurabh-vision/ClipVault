package com.clipvault.app.features.totp

import androidx.annotation.VisibleForTesting
import java.io.ByteArrayOutputStream
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Hardened parser for `otpauth://totp/...` URIs.
 *
 * Security & Robustness Guarantees:
 * - Rejects empty or oversized (> [TotpConstants.MAX_OTPAUTH_URI_LENGTH]) strings cleanly.
 * - Rejects `otpauth://hotp/...` with [OtpAuthError.NOT_SUPPORTED_HOTP].
 * - Rejects `otpauth-migration://` with [OtpAuthError.NOT_SUPPORTED_YET].
 * - Caps query parameter count ([TotpConstants.MAX_OTPAUTH_QUERY_PARAMS]), rejects duplicate `secret`,
 *   ignores unknown parameters, uses zero recursion, and never throws.
 * - Prefers explicit `issuer=` query parameter over label prefix when both exist.
 */
object OtpAuthUri {
    private const val SCHEME_OTPAUTH = "otpauth://"
    private const val TYPE_TOTP = "totp"
    private const val TYPE_HOTP = "hotp"

    fun parse(rawUri: String): OtpAuthResult {
        val trimmed = rawUri.trim()
        val preCheck = checkSchemeAndBounds(trimmed)
        if (preCheck != null) return OtpAuthResult.Failure(preCheck)

        val remainder = trimmed.substring(SCHEME_OTPAUTH.length)
        val withoutFragment = remainder.substringBefore('#')
        val authorityAndPath = withoutFragment.substringBefore('?')
        val queryString = if ('?' in withoutFragment) withoutFragment.substringAfter('?') else ""

        val slashIndex = authorityAndPath.indexOf('/')
        val type = if (slashIndex >= 0) authorityAndPath.substring(0, slashIndex) else authorityAndPath
        when {
            type.equals(TYPE_HOTP, ignoreCase = true) ->
                return OtpAuthResult.Failure(OtpAuthError.NOT_SUPPORTED_HOTP)
            !type.equals(TYPE_TOTP, ignoreCase = true) ->
                return OtpAuthResult.Failure(OtpAuthError.INVALID_FORMAT)
        }

        val rawLabel = if (slashIndex >= 0) authorityAndPath.substring(slashIndex + 1) else ""
        val decodedLabel = decodePercentUtf8(rawLabel)?.trim()
            ?: return OtpAuthResult.Failure(OtpAuthError.INVALID_FORMAT)

        val params = parseQueryParams(queryString)
            ?: return OtpAuthResult.Failure(OtpAuthError.TOO_MANY_PARAMS)

        return buildParsedResult(decodedLabel, params)
    }

    /**
     * Builds an `otpauth://totp/...` URI from components.
     * Restricted to tests and documentation only — ClipVault never displays or exports QR/URIs in UI.
     */
    @VisibleForTesting
    fun toOtpAuthUri(
        accountName: String,
        secretBase32: String,
        issuer: String? = null,
        config: TotpConfig = TotpConfig(),
    ): String {
        val trimmedAccount = accountName.trim()
        val trimmedIssuer = issuer?.trim()?.takeIf { it.isNotEmpty() }
        val rawLabel = if (trimmedIssuer != null && trimmedAccount.isNotEmpty()) {
            "$trimmedIssuer:$trimmedAccount"
        } else {
            trimmedAccount
        }
        val encodedLabel = encodePercentUtf8(rawLabel)
        val params = buildList {
            add("secret=${encodePercentUtf8(secretBase32)}")
            if (trimmedIssuer != null) {
                add("issuer=${encodePercentUtf8(trimmedIssuer)}")
            }
            add("algorithm=${config.algorithm.uriValue}")
            add("digits=${config.digits}")
            add("period=${config.periodSeconds}")
        }.joinToString("&")
        return "$SCHEME_OTPAUTH$TYPE_TOTP/$encodedLabel?$params"
    }
}

private const val HEX_RADIX = 16

private fun checkSchemeAndBounds(trimmed: String): OtpAuthError? = when {
    trimmed.isEmpty() -> OtpAuthError.EMPTY
    trimmed.length > TotpConstants.MAX_OTPAUTH_URI_LENGTH -> OtpAuthError.TOO_LONG
    trimmed.startsWith("otpauth-migration://", ignoreCase = true) -> OtpAuthError.NOT_SUPPORTED_YET
    !trimmed.startsWith("otpauth://", ignoreCase = true) -> OtpAuthError.NOT_OTPAUTH
    else -> null
}

private fun buildParsedResult(
    decodedLabel: String,
    params: QueryExtraction,
): OtpAuthResult {
    params.formatError?.let { return OtpAuthResult.Failure(it) }
    if (params.duplicateSecret) return OtpAuthResult.Failure(OtpAuthError.DUPLICATE_SECRET)
    val rawSecret = params.secret?.trim()?.takeIf { it.isNotEmpty() }
        ?: return OtpAuthResult.Failure(OtpAuthError.MISSING_SECRET)

    val decodedSecret = when (val decoded = Base32Codec.decode(rawSecret)) {
        is TotpResult.Failure -> return OtpAuthResult.Failure(mapSecretDecodeError(decoded.error))
        is TotpResult.Success -> decoded.value
    }

    return decodedSecret.use { secretBytes ->
        val lenError = validateSecretByteLength(secretBytes.size)
        if (lenError != null) {
            return@use OtpAuthResult.Failure(mapSecretDecodeError(lenError))
        }
        val configResult = parseConfig(params.algorithm, params.digits, params.period)
            ?: return@use OtpAuthResult.Failure(determineConfigError(params.algorithm, params.digits))

        val (labelIssuer, accountName) = splitLabel(decodedLabel)
        val resolvedIssuer = params.issuer?.trim()?.takeIf { it.isNotEmpty() }
            ?: labelIssuer?.takeIf { it.isNotEmpty() }

        val normalizedSecret = secretBytes.useDirect { Base32Codec.encode(it, pad = false) }
        OtpAuthResult.Success(
            ParsedOtpAuth(
                label = decodedLabel,
                accountName = accountName,
                issuer = resolvedIssuer,
                normalizedSecret = normalizedSecret,
                config = configResult,
                secretByteLength = secretBytes.size,
                isShortSecretWarning = secretBytes.size < TotpConstants.RECOMMENDED_SECRET_BYTES,
            ),
        )
    }
}

private fun parseQueryParams(query: String): QueryExtraction? {
    if (query.isEmpty()) return QueryExtraction()
    val segments = query.split('&')
    val acc = QueryExtraction()
    var count = 0

    for (segment in segments) {
        if (segment.isEmpty()) continue
        count++
        if (count > TotpConstants.MAX_OTPAUTH_QUERY_PARAMS) return null

        val eqIndex = segment.indexOf('=')
        val rawKey = if (eqIndex >= 0) segment.substring(0, eqIndex) else segment
        val rawVal = if (eqIndex >= 0) segment.substring(eqIndex + 1) else ""
        val key = decodePercentUtf8(rawKey)?.lowercase()
        val value = decodePercentUtf8(rawVal)
        if (key == null || value == null) {
            return QueryExtraction().apply { formatError = OtpAuthError.INVALID_FORMAT }
        }
        acc.recordParam(key, value)
    }
    return acc
}

private fun parseConfig(algorithmRaw: String?, digitsRaw: String?, periodRaw: String?): TotpConfig? {
    val algorithm = parseAlgorithm(algorithmRaw) ?: return null
    val digits = parseDigits(digitsRaw) ?: return null
    val period = parsePeriod(periodRaw) ?: return null
    return TotpConfig(algorithm = algorithm, digits = digits, periodSeconds = period)
}

private fun determineConfigError(algorithmRaw: String?, digitsRaw: String?): OtpAuthError =
    when {
        parseAlgorithm(algorithmRaw) == null -> OtpAuthError.UNSUPPORTED_ALGORITHM
        parseDigits(digitsRaw) == null -> OtpAuthError.UNSUPPORTED_DIGITS
        else -> OtpAuthError.UNSUPPORTED_PERIOD
    }

private fun parseAlgorithm(raw: String?): TotpAlgorithm? {
    val clean = raw?.trim().orEmpty()
    if (clean.isEmpty()) return TotpAlgorithm.SHA1
    return when (clean.uppercase()) {
        "SHA1", "SHA-1" -> TotpAlgorithm.SHA1
        "SHA256", "SHA-256" -> TotpAlgorithm.SHA256
        "SHA512", "SHA-512" -> TotpAlgorithm.SHA512
        else -> null
    }
}

private fun parseDigits(raw: String?): Int? {
    val clean = raw?.trim().orEmpty()
    if (clean.isEmpty()) return TotpConstants.DEFAULT_DIGITS
    val parsed = clean.toIntOrNull() ?: return null
    return parsed.takeIf { it in TotpConstants.MIN_DIGITS..TotpConstants.MAX_DIGITS }
}

private fun parsePeriod(raw: String?): Int? {
    val clean = raw?.trim().orEmpty()
    if (clean.isEmpty()) return TotpConstants.DEFAULT_PERIOD_SECONDS
    val parsed = clean.toIntOrNull() ?: return null
    return parsed.takeIf { it in TotpConstants.MIN_PERIOD_SECONDS..TotpConstants.MAX_PERIOD_SECONDS }
}

private fun splitLabel(decodedLabel: String): Pair<String?, String> {
    val colonIndex = decodedLabel.indexOf(':')
    if (colonIndex < 0) return null to decodedLabel.trim()
    val issuer = decodedLabel.substring(0, colonIndex).trim()
    val account = decodedLabel.substring(colonIndex + 1).trim()
    return issuer to account
}

private fun mapSecretDecodeError(error: TotpError): OtpAuthError = when (error) {
    TotpError.SECRET_TOO_SHORT -> OtpAuthError.SECRET_TOO_SHORT
    TotpError.SECRET_TOO_LONG -> OtpAuthError.SECRET_TOO_LONG
    TotpError.EMPTY_SECRET -> OtpAuthError.MISSING_SECRET
    else -> OtpAuthError.INVALID_SECRET
}

private fun decodePercentUtf8(raw: String): String? {
    if ('%' !in raw) return raw
    val bytes = ByteArrayOutputStream(raw.length)
    var i = 0
    while (i < raw.length) {
        val ch = raw[i]
        if (ch == '%') {
            if (i + 2 >= raw.length) return null
            val hi = Character.digit(raw[i + 1], HEX_RADIX)
            val lo = Character.digit(raw[i + 2], HEX_RADIX)
            if (hi < 0 || lo < 0) return null
            bytes.write((hi shl 4) or lo)
            i += 3
        } else {
            val utf8 = ch.toString().toByteArray(StandardCharsets.UTF_8)
            bytes.write(utf8)
            i++
        }
    }
    return bytes.toByteArray().toString(StandardCharsets.UTF_8)
}

private fun encodePercentUtf8(value: String): String =
    URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")

private class QueryExtraction {
    var secret: String? = null
    var duplicateSecret: Boolean = false
    var issuer: String? = null
    var algorithm: String? = null
    var digits: String? = null
    var period: String? = null
    var formatError: OtpAuthError? = null
    fun recordParam(key: String, value: String) {
        when (key) {
            "secret" -> {
                if (secret != null) {
                    duplicateSecret = true
                } else {
                    secret = value
                }
            }
            "issuer" -> if (issuer == null) issuer = value
            "algorithm" -> if (algorithm == null) algorithm = value
            "digits" -> if (digits == null) digits = value
            "period" -> if (period == null) period = value
        }
    }
}

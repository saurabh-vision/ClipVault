package com.clipvault.app.features.scan

import com.clipvault.app.features.tools.SmartActions
import com.clipvault.app.features.tools.UrlRisk
import com.clipvault.app.features.tools.UrlTools
import com.clipvault.app.features.totp.OtpAuthError
import com.clipvault.app.features.totp.OtpAuthResult
import com.clipvault.app.features.totp.OtpAuthUri
import com.clipvault.app.features.totp.ParsedOtpAuth
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Locale

/**
 * Wi-Fi network security protocol types.
 */
enum class WifiSecurity {
    WPA_WPA2,
    WEP,
    OPEN,
    UNKNOWN,
}

/**
 * Strongly typed QR code classification result.
 */
sealed class QrContent {
    data class OtpAuthTotp(val uri: String, val parsed: ParsedOtpAuth) : QrContent()
    data class OtpAuthMigration(val rawUri: String) : QrContent()
    data class Url(
        val rawUrl: String,
        val normalizedUrl: String,
        val host: String,
        val risks: Set<UrlRisk>,
    ) : QrContent()
    data class Wifi(
        val ssid: String,
        val password: String?,
        val security: WifiSecurity,
        val hidden: Boolean,
    ) : QrContent()
    data class Upi(
        val payee: String,
        val name: String?,
        val amount: String?,
        val rawUri: String,
    ) : QrContent()
    data class Phone(val number: String) : QrContent()
    data class Sms(val number: String, val body: String?) : QrContent()
    data class Email(val address: String, val subject: String?, val body: String?) : QrContent()
    data class Geo(val latitude: Double, val longitude: Double, val query: String?) : QrContent()
    data class PlainText(val text: String) : QrContent()
    data class Unsupported(val rawContent: String, val reason: String) : QrContent()

    val isSecretBearing: Boolean
        get() = this is OtpAuthTotp ||
            this is OtpAuthMigration ||
            (this is Wifi && !password.isNullOrEmpty())
}

/**
 * Hardened, offline classifier for scanned QR code payloads.
 *
 * Rules:
 * - Pure Kotlin function; never throws exceptions.
 * - Caps maximum payload length at 4,096 characters.
 * - Robust unescaping for Wi-Fi and URI schemes.
 */
@Suppress("TooManyFunctions")
object QrClassifier {

    const val MAX_PAYLOAD_LENGTH = 4096

    @Suppress("CyclomaticComplexMethod")
    fun classify(raw: String): QrContent {
        if (raw.length > MAX_PAYLOAD_LENGTH) {
            return QrContent.Unsupported(
                rawContent = raw.take(100),
                reason = "Payload exceeds maximum length of 4,096 characters.",
            )
        }

        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            return QrContent.PlainText("")
        }

        return try {
            when {
                trimmed.startsWith("otpauth-migration://", ignoreCase = true) -> {
                    QrContent.OtpAuthMigration(trimmed)
                }
                trimmed.startsWith("otpauth://", ignoreCase = true) -> {
                    classifyOtpAuth(trimmed)
                }
                trimmed.startsWith("WIFI:", ignoreCase = true) -> {
                    parseWifi(trimmed) ?: QrContent.PlainText(trimmed)
                }
                trimmed.startsWith("upi://", ignoreCase = true) -> {
                    classifyUpi(trimmed)
                }
                trimmed.startsWith("tel:", ignoreCase = true) -> {
                    classifyTel(trimmed)
                }
                trimmed.startsWith("sms:", ignoreCase = true) || trimmed.startsWith("smsto:", ignoreCase = true) -> {
                    classifySms(trimmed)
                }
                trimmed.startsWith("mailto:", ignoreCase = true) -> {
                    classifyMailto(trimmed)
                }
                trimmed.startsWith("geo:", ignoreCase = true) -> {
                    classifyGeo(trimmed)
                }
                trimmed.startsWith("http://", ignoreCase = true) ||
                    trimmed.startsWith("https://", ignoreCase = true) -> {
                    classifyUrl(trimmed)
                }
                else -> {
                    // Check if bare UPI handle or bare URL
                    val upi = classifyUpi(trimmed)
                    if (upi !is QrContent.PlainText) return upi

                    val url = UrlTools.normalizeForOpen(trimmed)
                    if (url != null && (trimmed.startsWith("www.", ignoreCase = true) || !trimmed.contains(' '))) {
                        classifyUrl(trimmed)
                    } else {
                        QrContent.PlainText(trimmed)
                    }
                }
            }
        } catch (_: Exception) {
            QrContent.PlainText(trimmed)
        }
    }

    private fun classifyOtpAuth(uri: String): QrContent {
        return when (val result = OtpAuthUri.parse(uri)) {
            is OtpAuthResult.Success -> QrContent.OtpAuthTotp(uri, result.value)
            is OtpAuthResult.Failure -> {
                when (result.error) {
                    OtpAuthError.NOT_SUPPORTED_HOTP ->
                        QrContent.Unsupported(uri, "HOTP and Steam Guard codes are not supported.")
                    OtpAuthError.NOT_SUPPORTED_YET ->
                        QrContent.OtpAuthMigration(uri)
                    else -> QrContent.PlainText(uri)
                }
            }
        }
    }

    private fun classifyUpi(raw: String): QrContent {
        val upiInfo = SmartActions.parseUpiPaymentInfo(raw) ?: return QrContent.PlainText(raw)
        return QrContent.Upi(
            payee = upiInfo.payeeAddress,
            name = upiInfo.payeeName,
            amount = upiInfo.amount,
            rawUri = upiInfo.launchUri,
        )
    }

    private fun classifyUrl(url: String): QrContent {
        val normalized = UrlTools.normalizeForOpen(url) ?: url
        val assessment = UrlTools.assessUrl(normalized)
        return QrContent.Url(
            rawUrl = url,
            normalizedUrl = assessment.normalizedUrl,
            host = assessment.displayHost,
            risks = assessment.risks,
        )
    }

    private fun classifyTel(uri: String): QrContent {
        val number = uri.substringAfter("tel:").substringBefore('?').trim()
        return if (number.isNotEmpty()) QrContent.Phone(number) else QrContent.PlainText(uri)
    }

    private fun classifySms(uri: String): QrContent {
        val prefix = if (uri.startsWith("smsto:", ignoreCase = true)) "smsto:" else "sms:"
        val remainder = uri.substring(prefix.length)
        val (number, body) = when {
            remainder.contains('?') -> {
                val num = remainder.substringBefore('?').trim()
                val query = remainder.substringAfter('?')
                num to extractQueryParam(query, "body")
            }
            remainder.contains(':') -> {
                val num = remainder.substringBefore(':').trim()
                val b = remainder.substringAfter(':').trim().takeIf { it.isNotEmpty() }
                num to b
            }
            else -> remainder.trim() to null
        }
        return if (number.isNotEmpty()) QrContent.Sms(number, body) else QrContent.PlainText(uri)
    }

    private fun classifyMailto(uri: String): QrContent {
        val remainder = uri.substringAfter("mailto:")
        val address = remainder.substringBefore('?').trim()
        val query = if (remainder.contains('?')) remainder.substringAfter('?') else null
        val subject = query?.let { extractQueryParam(it, "subject") }
        val body = query?.let { extractQueryParam(it, "body") }
        return if (address.isNotEmpty()) QrContent.Email(address, subject, body) else QrContent.PlainText(uri)
    }

    private fun classifyGeo(uri: String): QrContent {
        val remainder = uri.substringAfter("geo:").trim()
        val coordsPart = remainder.substringBefore('?')
        val queryPart = if (remainder.contains('?')) remainder.substringAfter('?') else null
        val query = queryPart?.let { extractQueryParam(it, "q") }

        val latLng = coordsPart.split(',')
        if (latLng.size >= 2) {
            val lat = latLng[0].trim().toDoubleOrNull()
            val lng = latLng[1].trim().toDoubleOrNull()
            if (lat != null && lng != null) {
                return QrContent.Geo(lat, lng, query)
            }
        }
        return QrContent.PlainText(uri)
    }

    /**
     * Parses `WIFI:T:WPA;S:MySSID;P:mypass;H:false;;` standard QR configuration strings.
     */
    fun parseWifi(raw: String): QrContent.Wifi? {
        if (!raw.startsWith("WIFI:", ignoreCase = true)) return null
        val content = raw.substring(5)

        val fields = splitWifiFields(content)
        val type = fields["T"]?.uppercase(Locale.ROOT)
        val rawSsid = fields["S"] ?: return null
        val password = fields["P"]
        val hidden = fields["H"]?.equals("true", ignoreCase = true) ?: false

        val ssid = unescapeWifiString(rawSsid)
        val unescapedPassword = password?.let { unescapeWifiString(it) }

        val security = when (type) {
            "WPA", "WPA2", "WPA/WPA2", "WPA3", "WPA2-EAP" -> WifiSecurity.WPA_WPA2
            "WEP" -> WifiSecurity.WEP
            "NOPASS", "", null -> WifiSecurity.OPEN
            else -> WifiSecurity.UNKNOWN
        }

        return QrContent.Wifi(
            ssid = ssid,
            password = unescapedPassword,
            security = security,
            hidden = hidden,
        )
    }

    private fun splitWifiFields(content: String): Map<String, String> {
        val fields = mutableMapOf<String, String>()
        val current = StringBuilder()
        var isEscaped = false

        for (i in content.indices) {
            val c = content[i]
            if (isEscaped) {
                current.append(c)
                isEscaped = false
            } else if (c == '\\') {
                current.append(c)
                isEscaped = true
            } else if (c == ';') {
                val fieldStr = current.toString()
                val colonIdx = fieldStr.indexOf(':')
                if (colonIdx > 0) {
                    val key = fieldStr.substring(0, colonIdx)
                    val value = fieldStr.substring(colonIdx + 1)
                    fields[key] = value
                }
                current.clear()
            } else {
                current.append(c)
            }
        }
        return fields
    }

    private fun unescapeWifiString(input: String): String {
        // Strip surrounding quotes if present
        val stripped = if (input.startsWith("\"") && input.endsWith("\"") && input.length >= 2) {
            input.substring(1, input.length - 1)
        } else {
            input
        }

        val out = StringBuilder()
        var isEscaped = false
        for (c in stripped) {
            if (isEscaped) {
                out.append(c)
                isEscaped = false
            } else if (c == '\\') {
                isEscaped = true
            } else {
                out.append(c)
            }
        }
        return out.toString()
    }

    private fun extractQueryParam(query: String, paramName: String): String? {
        val segments = query.split('&')
        for (seg in segments) {
            val key = seg.substringBefore('=')
            if (key.equals(paramName, ignoreCase = true)) {
                val value = seg.substringAfter('=', "")
                return try {
                    URLDecoder.decode(value, StandardCharsets.UTF_8.name())
                } catch (_: Exception) {
                    value
                }
            }
        }
        return null
    }
}

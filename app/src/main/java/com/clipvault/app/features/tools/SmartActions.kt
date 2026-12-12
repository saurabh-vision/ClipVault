package com.clipvault.app.features.tools

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.saurabhvision.clipvault.R
import com.clipvault.app.data.local.entity.Clip
import com.clipvault.app.data.local.entity.ClipType
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Pure-Kotlin derivation of explicit smart actions for clipboard items and UPI/coordinate parsing.
 */
object SmartActions {

    private const val PERCENT_HEX_RADIX = 16
    private const val UPPER_NIBBLE_SHIFT = 4
    private const val MAX_LATITUDE = 90.0
    private const val MAX_LONGITUDE = 180.0

    private val UPI_HANDLE_REGEX = Regex("^[a-zA-Z0-9._-]+@[a-zA-Z0-9]+$")
    private val COORD_REGEX = Regex(
        "^\\s*([+-]?\\d{1,3}(?:\\.\\d+)?)\\s*,\\s*([+-]?\\d{1,3}(?:\\.\\d+)?)\\s*$",
    )
    private val AMOUNT_REGEX = Regex("^\\d+(?:\\.\\d{1,2})?$")
    private val HEX = "0123456789ABCDEF".toCharArray()

    /**
     * Returns all explicit smart actions available for [clip].
     * Returns an empty list for sensitive clips, trashed clips, OTPs, and IFSC codes.
     */
    fun actionsFor(clip: Clip): List<SmartAction> {
        if (clip.isSensitive || clip.isTrashed) return emptyList()

        return when (clip.type) {
            ClipType.URL -> SmartActionBuilders.actionsForUrl(clip)
            ClipType.PHONE -> SmartActionBuilders.actionsForPhone(clip)
            ClipType.EMAIL -> SmartActionBuilders.actionsForEmail(clip)
            ClipType.UPI -> SmartActionBuilders.actionsForUpi(clip)
            ClipType.TRACKING -> SmartActionBuilders.actionsForTracking(clip)
            ClipType.TEXT, ClipType.OTHER -> SmartActionBuilders.actionsForTextOrOther(clip)
            ClipType.OTP, ClipType.IFSC -> emptyList()
        }
    }

    /**
     * Returns the single primary quick-action candidate suitable for a trailing card button
     * (strictly URL, PHONE, EMAIL, and UPI).
     */
    fun primaryActionFor(clip: Clip): SmartAction? =
        actionsFor(clip).firstOrNull { it.isPrimaryEligible }

    /**
     * Parses a bare UPI VPA (`user@bank`) or `upi://pay?...` URI into structured payment details.
     * Returns `null` if the URI is missing a valid payee address (`pa`), and NEVER invents an amount.
     */
    fun parseUpiPaymentInfo(raw: String): UpiPaymentInfo? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return null

        if (trimmed.startsWith("upi://", ignoreCase = true)) {
            val qIdx = trimmed.indexOf('?')
            if (qIdx < 0 || !trimmed.substring(0, qIdx).equals("upi://pay", ignoreCase = true)) {
                return null
            }
            val rawQuery = trimmed.substring(qIdx + 1)
            if (rawQuery.isBlank()) return null

            val params = SmartActionBuilders.parseRawQueryParams(rawQuery)
            val pa = params["pa"]?.trim()?.takeIf { it.isNotEmpty() && it.contains('@') } ?: return null
            val pn = params["pn"]?.trim()?.takeIf { it.isNotEmpty() }
            val am = params["am"]?.trim()?.takeIf {
                AMOUNT_REGEX.matches(it) && (it.toDoubleOrNull() ?: 0.0) > 0.0
            }
            val cu = params["cu"]?.trim()?.takeIf { it.isNotEmpty() }
            val safeLaunchUri = "upi://pay?${trimmed.substring(qIdx + 1)}"

            return UpiPaymentInfo(
                payeeAddress = pa,
                payeeName = pn,
                amount = am,
                currency = cu,
                launchUri = safeLaunchUri,
            )
        }

        if (UPI_HANDLE_REGEX.matches(trimmed)) {
            val launchUri = "upi://pay?pa=${percentEncodeParam(trimmed)}&cu=INR"
            return UpiPaymentInfo(
                payeeAddress = trimmed,
                payeeName = null,
                amount = null,
                currency = "INR",
                launchUri = launchUri,
            )
        }

        return null
    }

    /**
     * Parses strict `latitude, longitude` strings within `[-90, 90]` and `[-180, 180]`.
     */
    fun parseCoordinates(raw: String): Pair<Double, Double>? {
        val match = COORD_REGEX.matchEntire(raw) ?: return null
        val lat = match.groupValues[1].toDoubleOrNull() ?: return null
        val lng = match.groupValues[2].toDoubleOrNull() ?: return null
        if (lat.isNaN() || lng.isNaN()) return null
        if (lat !in -MAX_LATITUDE..MAX_LATITUDE || lng !in -MAX_LONGITUDE..MAX_LONGITUDE) return null
        return lat to lng
    }

    internal fun percentEncodeParam(value: String): String {
        val bytes = value.toByteArray(StandardCharsets.UTF_8)
        val out = StringBuilder(bytes.size)
        for (b in bytes) {
            val u = b.toInt() and 0xFF
            val isUnreserved = (u in 'A'.code..'Z'.code) ||
                (u in 'a'.code..'z'.code) ||
                (u in '0'.code..'9'.code) ||
                u == '-'.code || u == '_'.code || u == '.'.code || u == '~'.code
            if (isUnreserved) {
                out.append(u.toChar())
            } else {
                out.append('%')
                out.append(HEX[u ushr UPPER_NIBBLE_SHIFT])
                out.append(HEX[u and 0x0F])
            }
        }
        return out.toString()
    }
}

private object SmartActionBuilders {

    private const val MIN_PHONE_DIGITS = 7
    private const val PERCENT_HEX_RADIX = 16
    private const val UPPER_NIBBLE_SHIFT = 4
    private const val MAX_LATITUDE = 90.0
    private const val MAX_LONGITUDE = 180.0

    private val UPS_TRACKING_REGEX = Regex("^1Z[0-9A-Za-z]{16}$", RegexOption.IGNORE_CASE)
    private val EMAIL_REGEX = Regex("^[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,63}$")

    fun actionsForUrl(clip: Clip): List<SmartAction> {
        val normalized = UrlTools.normalizeForOpen(clip.content) ?: return emptyList()
        return buildList {
            add(
                SmartAction(
                    type = SmartActionType.OPEN_LINK,
                    target = normalized,
                    secondaryValue = UrlTools.assessUrl(normalized).displayHost,
                    isPrimaryEligible = true,
                ),
            )
            if (UrlTools.hasTrackingParams(normalized)) {
                add(
                    SmartAction(
                        type = SmartActionType.COPY_CLEAN_LINK,
                        target = UrlTools.removeTrackingParams(normalized),
                        isPrimaryEligible = false,
                    ),
                )
            }
        }
    }

    fun actionsForPhone(clip: Clip): List<SmartAction> {
        val display = clip.content.trim()
        val dialTarget = buildDialableTarget(display) ?: return emptyList()
        return listOf(
            SmartAction(
                type = SmartActionType.DIAL,
                target = "tel:$dialTarget",
                secondaryValue = display,
                isPrimaryEligible = true,
            ),
            SmartAction(
                type = SmartActionType.SEND_SMS,
                target = "smsto:$dialTarget",
                secondaryValue = display,
                isPrimaryEligible = false,
            ),
        )
    }

    fun actionsForEmail(clip: Clip): List<SmartAction> {
        val trimmed = clip.content.trim()
        if (!EMAIL_REGEX.matches(trimmed)) return emptyList()
        return listOf(
            SmartAction(
                type = SmartActionType.SEND_EMAIL,
                target = "mailto:$trimmed",
                secondaryValue = trimmed,
                isPrimaryEligible = true,
            ),
        )
    }

    fun actionsForUpi(clip: Clip): List<SmartAction> {
        val info = SmartActions.parseUpiPaymentInfo(clip.content) ?: return emptyList()
        return listOf(
            SmartAction(
                type = SmartActionType.UPI_PAY,
                target = info.launchUri,
                secondaryValue = info.payeeAddress,
                isPrimaryEligible = true,
            ),
        )
    }

    fun actionsForTracking(clip: Clip): List<SmartAction> {
        val candidate = clip.content.trim()
        if (!UPS_TRACKING_REGEX.matches(candidate)) return emptyList()
        val upsId = candidate.uppercase(Locale.ROOT)
        return listOf(
            SmartAction(
                type = SmartActionType.TRACK_UPS,
                target = "${ToolsConstants.UPS_TRACK_URL_PREFIX}$upsId",
                secondaryValue = upsId,
                isPrimaryEligible = false,
            ),
        )
    }

    fun actionsForTextOrOther(clip: Clip): List<SmartAction> {
        val trimmed = clip.content.trim()
        if (trimmed.isEmpty()) return emptyList()

        val coords = SmartActions.parseCoordinates(trimmed)
        if (coords != null) {
            val (lat, lng) = coords
            return listOf(
                SmartAction(
                    type = SmartActionType.OPEN_COORDINATES,
                    target = "geo:$lat,$lng?q=$lat,$lng",
                    secondaryValue = "$lat, $lng",
                    isPrimaryEligible = false,
                ),
            )
        }

        if (trimmed.length <= ToolsConstants.MAX_MAPS_QUERY_LENGTH) {
            return listOf(
                SmartAction(
                    type = SmartActionType.SEARCH_MAPS,
                    target = "geo:0,0?q=${SmartActions.percentEncodeParam(trimmed)}",
                    secondaryValue = trimmed,
                    isPrimaryEligible = false,
                ),
            )
        }

        return emptyList()
    }

    private fun buildDialableTarget(raw: String): String? {
        if (raw.any { it == '\n' || it == '\r' }) return null
        val out = StringBuilder(raw.length)
        var digitCount = 0
        for ((index, ch) in raw.withIndex()) {
            if (ch == '+' && index == 0) {
                out.append('+')
            } else if (ch in '0'..'9') {
                out.append(ch)
                digitCount++
            }
        }
        return if (digitCount >= MIN_PHONE_DIGITS) out.toString() else null
    }

    fun parseRawQueryParams(rawQuery: String): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        for (part in rawQuery.split('&')) {
            if (part.isEmpty()) continue
            val eqIdx = part.indexOf('=')
            val key = (if (eqIdx >= 0) part.substring(0, eqIdx) else part).lowercase(Locale.ROOT)
            val rawVal = if (eqIdx >= 0) part.substring(eqIdx + 1) else ""
            val decodedVal = safePercentDecode(rawVal)
            if (key.isNotEmpty()) {
                result[key] = decodedVal
            }
        }
        return result
    }

    private fun safePercentDecode(value: String): String {
        val out = ByteArrayOutputStream(value.length)
        var i = 0
        while (i < value.length) {
            if (value[i] == '%' && i + 2 < value.length) {
                val hi = value[i + 1].digitToIntOrNull(PERCENT_HEX_RADIX)
                val lo = value[i + 2].digitToIntOrNull(PERCENT_HEX_RADIX)
                if (hi != null && lo != null) {
                    out.write((hi shl UPPER_NIBBLE_SHIFT) or lo)
                    i += 3
                    continue
                }
            }
            val chBytes = value[i].toString().toByteArray(StandardCharsets.UTF_8)
            out.write(chBytes, 0, chBytes.size)
            i++
        }
        return out.toString(StandardCharsets.UTF_8.name())
    }
}

/**
 * Pure specification for an outbound Android intent validated before dispatch.
 */
data class IntentRequest(
    val action: String,
    val uriString: String? = null,
    val plainText: String? = null,
    val useChooser: Boolean = false,
)

/**
 * Pure JVM-testable validator building safe [IntentRequest] specs without Android dependencies.
 */
object SmartIntentValidator {

    const val ACTION_VIEW: String = "android.intent.action.VIEW"
    const val ACTION_DIAL: String = "android.intent.action.DIAL"
    const val ACTION_SENDTO: String = "android.intent.action.SENDTO"
    const val ACTION_SEND: String = "android.intent.action.SEND"

    fun buildOpenUrlRequest(url: String): IntentRequest? {
        val safeUrl = UrlTools.normalizeForOpen(url) ?: return null
        return IntentRequest(action = ACTION_VIEW, uriString = safeUrl, useChooser = false)
    }

    fun buildDialRequest(telUri: String): IntentRequest? {
        val trimmed = telUri.trim()
        if (!trimmed.startsWith("tel:", ignoreCase = true) || trimmed.length <= 4) return null
        if (trimmed.any { it.isWhitespace() }) return null
        return IntentRequest(
            action = ACTION_DIAL,
            uriString = "tel:${trimmed.substring(4)}",
            useChooser = false,
        )
    }

    fun buildSmsRequest(smsUri: String): IntentRequest? {
        val trimmed = smsUri.trim()
        if (!trimmed.startsWith("smsto:", ignoreCase = true) || trimmed.length <= 6) return null
        if (trimmed.any { it.isWhitespace() }) return null
        return IntentRequest(
            action = ACTION_SENDTO,
            uriString = "smsto:${trimmed.substring(6)}",
            useChooser = true,
        )
    }

    fun buildEmailRequest(mailtoUri: String): IntentRequest? {
        val trimmed = mailtoUri.trim()
        if (!trimmed.startsWith("mailto:", ignoreCase = true) || !trimmed.contains('@')) return null
        if (trimmed.any { it.isWhitespace() }) return null
        return IntentRequest(
            action = ACTION_SENDTO,
            uriString = "mailto:${trimmed.substring(7)}",
            useChooser = true,
        )
    }

    fun buildUpiRequest(upiUri: String): IntentRequest? {
        val info = SmartActions.parseUpiPaymentInfo(upiUri) ?: return null
        return IntentRequest(
            action = ACTION_VIEW,
            uriString = info.launchUri,
            useChooser = true,
        )
    }

    fun buildMapsRequest(geoUri: String): IntentRequest? {
        val trimmed = geoUri.trim()
        if (!trimmed.startsWith("geo:", ignoreCase = true) || trimmed.length <= 4) return null
        if (trimmed.any { it == '\n' || it == '\r' }) return null
        return IntentRequest(
            action = ACTION_VIEW,
            uriString = "geo:${trimmed.substring(4)}",
            useChooser = true,
        )
    }

    fun buildShareRequest(text: String): IntentRequest? {
        if (text.isEmpty()) return null
        return IntentRequest(
            action = ACTION_SEND,
            plainText = text,
            useChooser = true,
        )
    }
}

/**
 * Platform boundary dispatching validated external intents without logging user content or probing packages.
 */
interface SmartActionLauncher {
    fun openUrl(url: String): LaunchResult
    fun dial(telUri: String): LaunchResult
    fun sendSms(smsUri: String): LaunchResult
    fun sendEmail(mailtoUri: String): LaunchResult
    fun openUpi(upiUri: String): LaunchResult
    fun openMaps(geoUri: String): LaunchResult
    fun shareText(text: String): LaunchResult
}

/**
 * Default Android implementation of [SmartActionLauncher].
 * Uses explicit chooser prompts where appropriate, catches [ActivityNotFoundException] /
 * [SecurityException], and never logs clip content, URLs, or package data.
 */
@Singleton
class DefaultSmartActionLauncher @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : SmartActionLauncher {

    override fun openUrl(url: String): LaunchResult =
        dispatch(
            request = SmartIntentValidator.buildOpenUrlRequest(url),
            rejectionReason = RejectionReason.UNSUPPORTED_SCHEME,
        )

    override fun dial(telUri: String): LaunchResult =
        dispatch(SmartIntentValidator.buildDialRequest(telUri))

    override fun sendSms(smsUri: String): LaunchResult =
        dispatch(SmartIntentValidator.buildSmsRequest(smsUri))

    override fun sendEmail(mailtoUri: String): LaunchResult =
        dispatch(SmartIntentValidator.buildEmailRequest(mailtoUri))

    override fun openUpi(upiUri: String): LaunchResult =
        dispatch(
            request = SmartIntentValidator.buildUpiRequest(upiUri),
            chooserTitle = context.getString(R.string.smart_action_upi_chooser_title),
        )

    override fun openMaps(geoUri: String): LaunchResult =
        dispatch(
            request = SmartIntentValidator.buildMapsRequest(geoUri),
            chooserTitle = context.getString(R.string.smart_action_maps_chooser_title),
        )

    override fun shareText(text: String): LaunchResult =
        dispatch(SmartIntentValidator.buildShareRequest(text))

    private fun dispatch(
        request: IntentRequest?,
        rejectionReason: RejectionReason = RejectionReason.INVALID_TARGET,
        chooserTitle: String? = null,
    ): LaunchResult {
        if (request == null) return LaunchResult.Rejected(rejectionReason)

        val baseIntent = if (request.action == SmartIntentValidator.ACTION_SEND) {
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, request.plainText)
            }
        } else {
            Intent(request.action, Uri.parse(request.uriString))
        }

        val finalIntent = if (request.useChooser) {
            Intent.createChooser(baseIntent, chooserTitle)
        } else {
            baseIntent
        }

        if (context !is Activity) {
            finalIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        return try {
            context.startActivity(finalIntent)
            LaunchResult.Launched
        } catch (_: ActivityNotFoundException) {
            LaunchResult.NoApp
        } catch (_: SecurityException) {
            LaunchResult.Failed
        }
    }
}

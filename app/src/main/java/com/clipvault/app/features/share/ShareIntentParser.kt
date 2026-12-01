package com.clipvault.app.features.share

import android.content.Intent
import com.clipvault.app.data.local.entity.ClipSource

/**
 * Reasons why an incoming share intent could not be parsed into saveable text.
 */
enum class UnsupportedReason {
    UNSUPPORTED_ACTION,
    NON_TEXT_MIME_TYPE,
    MALFORMED_DATA,
}

/**
 * Result of parsing an incoming Android Intent from the system Share Sheet or Text Selection menu.
 */
sealed interface ParsedShare {
    data class Text(
        val content: String,
        val origin: ClipSource,
    ) : ParsedShare

    data class Unsupported(val reason: UnsupportedReason) : ParsedShare

    data object Empty : ParsedShare
}

/**
 * Abstraction over Android's [Intent] extras allowing pure Kotlin JVM unit testing.
 */
interface ShareIntentData {
    val action: String?
    val type: String?
    val textExtra: CharSequence?
    val processTextExtra: CharSequence?
    val hasStreamExtra: Boolean
}

/**
 * Android framework adapter reading extras safely from [Intent].
 * Catches [ClassCastException] or platform deserialization errors to fail closed.
 */
class AndroidShareIntentData(private val intent: Intent) : ShareIntentData {
    override val action: String? get() = intent.action
    override val type: String? get() = intent.type

    override val textExtra: CharSequence? get() = try {
        intent.getCharSequenceExtra(Intent.EXTRA_TEXT)
    } catch (_: Exception) {
        null
    }

    override val processTextExtra: CharSequence? get() = try {
        intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)
    } catch (_: Exception) {
        null
    }

    override val hasStreamExtra: Boolean get() = try {
        intent.hasExtra(Intent.EXTRA_STREAM)
    } catch (_: Exception) {
        false
    }
}

/**
 * Pure Kotlin parser for incoming text shares and process-text selections.
 *
 * Privacy Invariants:
 * 1. Reads ONLY plain text from [Intent.EXTRA_TEXT] or [Intent.EXTRA_PROCESS_TEXT].
 * 2. Ignores [Intent.EXTRA_SUBJECT] to keep content exact as shared by the user.
 * 3. Strictly ignores [Intent.EXTRA_STREAM] and URIs: never resolves content providers or file streams.
 * 4. Never logs clip content.
 * 5. Caps length at [MAX_SHARE_LENGTH] to prevent memory exhaustion on oversized payloads.
 */
object ShareIntentParser {

    const val MAX_SHARE_LENGTH = 100_000

    fun parse(intent: Intent): ParsedShare = parse(AndroidShareIntentData(intent))

    fun parse(data: ShareIntentData): ParsedShare {
        val action = data.action ?: return ParsedShare.Unsupported(UnsupportedReason.UNSUPPORTED_ACTION)

        return when (action) {
            Intent.ACTION_SEND -> parseSendAction(data)
            Intent.ACTION_PROCESS_TEXT -> parseProcessTextAction(data)
            else -> ParsedShare.Unsupported(UnsupportedReason.UNSUPPORTED_ACTION)
        }
    }

    private fun parseSendAction(data: ShareIntentData): ParsedShare {
        // Reject stream-only shares (images, files, binaries)
        if (data.hasStreamExtra && data.textExtra == null) {
            return ParsedShare.Unsupported(UnsupportedReason.NON_TEXT_MIME_TYPE)
        }

        // Validate MIME type
        val type = data.type
        if (type != null && !type.startsWith("text/") && type != "*/*") {
            return ParsedShare.Unsupported(UnsupportedReason.NON_TEXT_MIME_TYPE)
        }

        val rawText = data.textExtra?.toString()
        if (rawText.isNullOrBlank()) {
            return ParsedShare.Empty
        }

        val sanitized = if (rawText.length > MAX_SHARE_LENGTH) {
            rawText.substring(0, MAX_SHARE_LENGTH)
        } else {
            rawText
        }

        return ParsedShare.Text(
            content = sanitized,
            origin = ClipSource.SHARE,
        )
    }

    private fun parseProcessTextAction(data: ShareIntentData): ParsedShare {
        val rawText = data.processTextExtra?.toString()
        if (rawText.isNullOrBlank()) {
            return ParsedShare.Empty
        }

        val sanitized = if (rawText.length > MAX_SHARE_LENGTH) {
            rawText.substring(0, MAX_SHARE_LENGTH)
        } else {
            rawText
        }

        return ParsedShare.Text(
            content = sanitized,
            origin = ClipSource.PROCESS_TEXT,
        )
    }
}


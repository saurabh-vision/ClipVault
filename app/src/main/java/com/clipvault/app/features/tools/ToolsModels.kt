package com.clipvault.app.features.tools

import java.util.Locale

/**
 * Operational safety limits and thresholds for ClipVault's offline tools and smart actions.
 */
object ToolsConstants {
    const val MAX_INPUT_LENGTH: Int = 100_000
    const val MAX_OUTPUT_LENGTH: Int = 200_000
    const val MAX_JSON_DEPTH: Int = 64
    const val OFFLOAD_THRESHOLD_CHARS: Int = 50_000
    const val PREVIEW_DIFF_LIMIT: Int = 2_000
    const val MAX_KEYBOARD_PASTE_LENGTH: Int = 10_000
    const val MAX_MERGE_CLIPS: Int = 200
    const val MAX_MERGE_CHARS: Int = 100_000
    const val MAX_CUSTOM_SEPARATOR_LENGTH: Int = 10
    const val MAX_MAPS_QUERY_LENGTH: Int = 200
    const val KEYBOARD_RECENT_CLIPS_COUNT: Int = 5
    const val WORDS_PER_MINUTE_READING: Int = 200
    const val UPS_TRACK_URL_PREFIX: String = "https://www.ups.com/track?tracknum="
}

/**
 * Grouping of offline text tools by user workflow.
 */
enum class ToolCategory {
    CASE,
    CLEANUP,
    LINES,
    LINKS,
    ENCODE_DECODE,
    JSON,
    EXTRACT,
}

/**
 * All supported offline text transformations, formatters, validators, and extractors.
 */
enum class TextTool(
    val key: String,
    val category: ToolCategory,
    val isKeyboardQuickTool: Boolean = false,
) {
    // Case
    UPPERCASE("uppercase", ToolCategory.CASE, isKeyboardQuickTool = true),
    LOWERCASE("lowercase", ToolCategory.CASE, isKeyboardQuickTool = true),
    TITLE_CASE("title_case", ToolCategory.CASE, isKeyboardQuickTool = true),
    SENTENCE_CASE("sentence_case", ToolCategory.CASE, isKeyboardQuickTool = false),

    // Cleanup
    TRIM("trim", ToolCategory.CLEANUP, isKeyboardQuickTool = true),
    COLLAPSE_WHITESPACE("collapse_whitespace", ToolCategory.CLEANUP, isKeyboardQuickTool = false),
    REMOVE_LINE_BREAKS("remove_line_breaks", ToolCategory.CLEANUP, isKeyboardQuickTool = true),
    REMOVE_BLANK_LINES("remove_blank_lines", ToolCategory.CLEANUP, isKeyboardQuickTool = false),
    STRAIGHTEN_QUOTES("straighten_quotes", ToolCategory.CLEANUP, isKeyboardQuickTool = false),
    STRIP_INVISIBLE_CHARS("strip_invisible_chars", ToolCategory.CLEANUP, isKeyboardQuickTool = false),

    // Lines
    SORT_LINES_ASC("sort_lines_asc", ToolCategory.LINES, isKeyboardQuickTool = false),
    SORT_LINES_DESC("sort_lines_desc", ToolCategory.LINES, isKeyboardQuickTool = false),
    REMOVE_DUPLICATE_LINES("remove_duplicate_lines", ToolCategory.LINES, isKeyboardQuickTool = false),
    REVERSE_LINES("reverse_lines", ToolCategory.LINES, isKeyboardQuickTool = false),

    // Links
    STRIP_TRACKING_PARAMS("strip_tracking_params", ToolCategory.LINKS, isKeyboardQuickTool = true),

    // Encode / Decode
    BASE64_ENCODE("base64_encode", ToolCategory.ENCODE_DECODE, isKeyboardQuickTool = true),
    BASE64_URL_ENCODE("base64_url_encode", ToolCategory.ENCODE_DECODE, isKeyboardQuickTool = false),
    BASE64_DECODE("base64_decode", ToolCategory.ENCODE_DECODE, isKeyboardQuickTool = false),
    URL_ENCODE("url_encode", ToolCategory.ENCODE_DECODE, isKeyboardQuickTool = true),
    URL_DECODE("url_decode", ToolCategory.ENCODE_DECODE, isKeyboardQuickTool = false),

    // JSON
    JSON_PRETTY("json_pretty", ToolCategory.JSON, isKeyboardQuickTool = false),
    JSON_MINIFY("json_minify", ToolCategory.JSON, isKeyboardQuickTool = false),
    JSON_VALIDATE("json_validate", ToolCategory.JSON, isKeyboardQuickTool = false),

    // Extract
    EXTRACT_EMAILS("extract_emails", ToolCategory.EXTRACT, isKeyboardQuickTool = false),
    EXTRACT_URLS("extract_urls", ToolCategory.EXTRACT, isKeyboardQuickTool = false),
    EXTRACT_NUMBERS("extract_numbers", ToolCategory.EXTRACT, isKeyboardQuickTool = false),
    ;

    companion object {
        val KEYBOARD_QUICK_TOOLS: List<TextTool> = entries.filter { it.isKeyboardQuickTool }
    }
}

/**
 * Execution options controlling locale behavior and tool toggles.
 */
data class ToolOptions(
    val locale: Locale = Locale.getDefault(),
    val caseSensitiveLineDedupe: Boolean = true,
)

/**
 * Structured error codes produced by [ToolsEngine].
 */
enum class ToolError {
    EMPTY_INPUT,
    TOO_LARGE,
    OUTPUT_TOO_LARGE,
    INVALID_BASE64,
    INVALID_UTF8,
    INVALID_URL_ENCODING,
    INVALID_JSON,
    TOO_DEEP,
    NOTHING_FOUND,
}

/**
 * Result of executing an offline [TextTool].
 */
sealed interface ToolResult {
    data class Success(
        val output: String,
        val isValidationOnly: Boolean = false,
        val extractedCount: Int = 0,
    ) : ToolResult

    data class Failure(
        val error: ToolError,
        val line: Int? = null,
        val column: Int? = null,
    ) : ToolResult
}

/**
 * Local Unicode-aware text statistics computed offline.
 */
data class TextStats(
    val characters: Int,
    val codePoints: Int,
    val words: Int,
    val lines: Int,
    val utf8Bytes: Int,
    val readingTimeSeconds: Int,
)

/**
 * Local heuristic flags for URL lookalike / deception warnings (never proof of malice).
 */
enum class UrlRisk {
    PUNYCODE_HOST,
    MIXED_SCRIPT_HOST,
    USERINFO_IN_URL,
    IP_HOST,
    NON_STANDARD_PORT,
}

/**
 * Result of locally inspecting a normalized URL before opening.
 */
data class UrlAssessment(
    val normalizedUrl: String,
    val rawHost: String,
    val displayHost: String,
    val risks: Set<UrlRisk>,
)

/**
 * Parsed UPI payment intent details displayed to the user for explicit confirmation.
 */
data class UpiPaymentInfo(
    val payeeAddress: String,
    val payeeName: String?,
    val amount: String?,
    val currency: String?,
    val launchUri: String,
)

/**
 * Supported explicit one-tap smart actions on non-sensitive active clips.
 */
enum class SmartActionType {
    OPEN_LINK,
    COPY_CLEAN_LINK,
    DIAL,
    SEND_SMS,
    SEND_EMAIL,
    UPI_PAY,
    TRACK_UPS,
    OPEN_COORDINATES,
    SEARCH_MAPS,
}

/**
 * Explicit smart action descriptor for a specific clip.
 */
data class SmartAction(
    val type: SmartActionType,
    val target: String,
    val secondaryValue: String? = null,
    val isPrimaryEligible: Boolean = true,
)

/**
 * Failure classifications when validating or rejecting external intents.
 */
enum class RejectionReason {
    UNSUPPORTED_SCHEME,
    INVALID_TARGET,
}

/**
 * Result of attempting to launch a smart action or share chooser.
 */
sealed interface LaunchResult {
    data object Launched : LaunchResult
    data object NoApp : LaunchResult
    data class Rejected(val reason: RejectionReason) : LaunchResult
    data object Failed : LaunchResult
}

/**
 * Ordering strategies for multi-select clip merge.
 */
enum class MergeOrder {
    SELECTION_ORDER,
    CHRONOLOGICAL_NEWEST_FIRST,
    CHRONOLOGICAL_OLDEST_FIRST,
}

/**
 * Preset separators for multi-select clip merge.
 */
enum class MergeSeparator(val literal: String) {
    NEWLINE("\n"),
    DOUBLE_NEWLINE("\n\n"),
    SPACE(" "),
    COMMA_SPACE(", "),
    CUSTOM(""),
}

/**
 * User configuration for merging multiple selected clips into a single text block.
 */
data class MergeConfig(
    val order: MergeOrder = MergeOrder.SELECTION_ORDER,
    val separator: MergeSeparator = MergeSeparator.NEWLINE,
    val customSeparator: String = "",
    val trimEach: Boolean = true,
    val removeDuplicates: Boolean = false,
)

/**
 * Output and audit counters for merging selected clips.
 */
data class MergeResult(
    val text: String,
    val mergedCount: Int,
    val skippedSensitiveCount: Int,
    val droppedDuplicateCount: Int,
    val truncatedByCountLimit: Boolean = false,
    val truncatedByCharLimit: Boolean = false,
)


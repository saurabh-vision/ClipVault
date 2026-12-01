package com.clipvault.app.features.importer

import com.clipvault.app.features.folders.FolderValidation
import com.clipvault.app.features.totp.OtpAuthResult
import com.clipvault.app.features.totp.OtpAuthUri
import com.clipvault.app.features.totp.TotpConfig
import com.clipvault.app.features.totp.TotpEngine
import com.clipvault.app.features.totp.TotpResult
import com.clipvault.app.features.vault.CardPayload
import com.clipvault.app.features.vault.CustomField
import com.clipvault.app.features.vault.IdentityPayload
import com.clipvault.app.features.vault.LoginPayload
import com.clipvault.app.features.vault.SecureNotePayload
import com.clipvault.app.features.vault.VaultEntryType
import com.clipvault.app.features.vault.VaultPayload
import com.clipvault.app.features.vault.VaultPayloadJson
import com.clipvault.app.features.vault.VaultValidation
import com.clipvault.app.features.vault.WifiPayload
import java.net.URI
import java.util.Arrays
import java.util.Locale

/**
 * Safety limits enforced across all ClipVault offline import parsers and pipelines.
 */
object ImportLimits {
    const val MAX_FILE_BYTES: Long = 20L * 1024L * 1024L
    const val MAX_DATA_ROWS: Int = 5_000
    const val MAX_FIELD_BYTES: Int = 64 * 1024
    const val MAX_COLUMNS: Int = 100
    const val MAX_JSON_DEPTH: Int = 32
    const val MAX_XML_DEPTH: Int = 32
    const val MAX_PREVIEW_TITLES: Int = 50
    const val MAX_TEXT_CHARS: Int = 32_000
    const val MAX_URL_CHARS: Int = 2_048
    const val MAX_SHORT_TEXT_CHARS: Int = 1_000
    const val MAX_PASSWORD_CHARS: Int = 4_096
    const val MAX_CUSTOM_FIELDS_PER_ENTRY: Int = 50
    const val MAX_MIGRATION_URI_CHARS: Int = 64 * 1024
    const val MIN_VALID_EPOCH_MS: Long = 1L
    const val MAX_VALID_EPOCH_MS: Long = 4_102_444_800_000L // 2100-01-01T00:00:00Z
    const val DUPE_CHECK_BATCH_SIZE: Int = 25
}

/**
 * User-selectable source categories in the Import wizard.
 */
enum class ImportSource {
    BITWARDEN,
    CHROME_FAMILY,
    FIREFOX,
    KEEPASS,
    GOOGLE_AUTHENTICATOR,
    GENERIC_CSV,
}

/**
 * Concrete export formats supported for parsing and auto-detection.
 */
enum class ImportFormat {
    BITWARDEN_JSON,
    BITWARDEN_CSV,
    CHROME_CSV,
    FIREFOX_CSV,
    KEEPASS_XML,
    KEEPASSXC_CSV,
    GOOGLE_MIGRATION,
    GENERIC_CSV,
}

/**
 * Typed failure reasons returned by import parsers without leaking input contents.
 */
enum class ImportError {
    UNSUPPORTED_FORMAT,
    ENCRYPTED_EXPORT_NOT_SUPPORTED,
    INVALID_ENCODING,
    MALFORMED,
    TOO_LARGE,
    TOO_MANY_ENTRIES,
    EMPTY,
    UNKNOWN,
}

/**
 * Non-fatal warning categories surfaced in import previews and summaries.
 */
enum class ImportWarningReason {
    TRUNCATED_FIELD,
    HOTP_SKIPPED,
    STEAM_TOTP_SKIPPED,
    MD5_TOTP_SKIPPED,
    UNSUPPORTED_TOTP_SKIPPED,
    NO_PASSWORD_LOGIN,
    RAGGED_CSV_ROW,
    MISSING_MIGRATION_BATCH,
    RECYCLE_BIN_SKIPPED,
}

/**
 * Reasons individual entries may be omitted while still importing the rest of a valid file.
 */
enum class ImportSkipReason {
    EMPTY_ENTRY,
    UNSUPPORTED_TYPE,
    INVALID_TOTP,
    VALIDATION_FAILED,
    CORRUPTED_ROW,
    UNSUPPORTED_ALGORITHM_MD5,
    HOTP_NOT_SUPPORTED,
    DUPLICATE,
}

/**
 * Policy controlling how entries matching existing active vault entries are handled.
 */
enum class DuplicatesPolicy {
    SKIP,
    IMPORT_ALL;

    companion object {
        val DEFAULT: DuplicatesPolicy = SKIP

        fun fromString(value: String?): DuplicatesPolicy {
            if (value == null) return DEFAULT
            return try {
                valueOf(value)
            } catch (_: IllegalArgumentException) {
                DEFAULT
            }
        }
    }
}

/**
 * Target vault field choices for the generic CSV column mapper.
 */
enum class GenericFieldTarget {
    IGNORE,
    TITLE,
    USERNAME,
    PASSWORD,
    URL,
    NOTES,
    TOTP,
    FOLDER,
    TYPE,
}

/**
 * UI steps for the multi-stage import wizard.
 */
enum class ImportStep {
    CHOOSE_SOURCE,
    PROVIDE_INPUT,
    MAP_COLUMNS,
    PREVIEW,
    IMPORTING,
    RESULT,
}

/**
 * Progress phases reported while analyzing or committing an import.
 */
enum class ImportStage {
    PARSING,
    CHECKING_DUPLICATES,
    WRITING,
}

/**
 * Counted warning event containing zero secrets or user strings.
 */
data class ImportWarning(
    val reason: ImportWarningReason,
    val count: Int = 1,
    val detailCode: String? = null,
)

/**
 * Decrypted in-memory candidate produced by a parser prior to atomic vault encryption.
 */
data class ImportCandidate(
    val type: VaultEntryType,
    val title: String,
    val payload: VaultPayload,
    val folderName: String? = null,
    val isFavorite: Boolean = false,
    val sourceCreatedAt: Long? = null,
    val sourceUpdatedAt: Long? = null,
    val originFormat: ImportFormat = ImportFormat.GENERIC_CSV,
) {
    override fun toString(): String =
        "ImportCandidate(type=$type, isFavorite=$isFavorite, hasFolder=${folderName != null}, payload=<redacted>)"
}

/**
 * Successful output from a format parser containing candidates, warnings, and skip counters.
 */
data class ParseResult(
    val format: ImportFormat,
    val entries: List<ImportCandidate>,
    val warnings: List<ImportWarning> = emptyList(),
    val skippedCounts: Map<ImportSkipReason, Int> = emptyMap(),
    val missingBatchNotices: List<String> = emptyList(),
) {
    override fun toString(): String =
        "ParseResult(format=$format, entryCount=${entries.size}, warnings=$warnings, skipped=$skippedCounts)"
}

/**
 * Typed parser result union.
 */
sealed interface ParserOutcome {
    data class Success(val result: ParseResult) : ParserOutcome
    data class Failure(val error: ImportError) : ParserOutcome
}

/**
 * Column index mapping for [GenericFieldTarget]; held in memory only and never persisted.
 */
data class GenericCsvMapping(
    val columnToTarget: Map<Int, GenericFieldTarget> = emptyMap(),
) {
    override fun toString(): String = "GenericCsvMapping(mappedColumns=${columnToTarget.size})"
}

/**
 * Options controlling duplicate handling, folders, TOTP handling, and Recycle Bin inclusion.
 */
data class ImportOptions(
    val duplicatesPolicy: DuplicatesPolicy = DuplicatesPolicy.SKIP,
    val createFolders: Boolean = true,
    val includeRecycleBin: Boolean = false,
    val importFavorites: Boolean = true,
    val importTotp: Boolean = true,
    val alwaysCreateTotpEntries: Boolean = false,
)

/**
 * Non-secret summary row for displaying up to [ImportLimits.MAX_PREVIEW_TITLES] items in preview.
 */
data class PreviewEntrySummary(
    val title: String,
    val type: VaultEntryType,
)

/**
 * Pass 1 preview summary containing zero passwords, secrets, or sensitive credentials.
 */
data class ImportPreview(
    val format: ImportFormat,
    val totalParsed: Int,
    val countsByType: Map<VaultEntryType, Int>,
    val duplicateCount: Int,
    val skippedCounts: Map<ImportSkipReason, Int>,
    val warningCounts: Map<ImportWarningReason, Int>,
    val missingBatchNotices: List<String>,
    val foldersToCreate: Map<String, Int>,
    val existingFolderReusedCount: Int,
    val folderCapOverflowCount: Int,
    val totpCount: Int,
    val totpAttachCount: Int,
    val totpCreateNewCount: Int,
    val sampleEntries: List<PreviewEntrySummary>,
    val totalImportableCount: Int,
) {
    override fun toString(): String =
        "ImportPreview(format=$format, totalParsed=$totalParsed, duplicateCount=$duplicateCount, " +
            "totalImportableCount=$totalImportableCount, folders=${foldersToCreate.size})"
}

/**
 * Live progress event emitted during Pass 1 analysis and Pass 2 write.
 */
data class ImportProgress(
    val stage: ImportStage,
    val current: Int,
    val total: Int,
)

/**
 * Final summary returned after a committed Pass 2 transaction. Contains zero secrets.
 */
data class ImportResultSummary(
    val importedByType: Map<VaultEntryType, Int>,
    val skippedDuplicates: Int,
    val skippedByReason: Map<ImportSkipReason, Int>,
    val totpAttached: Int,
    val totpCreated: Int,
    val foldersCreated: Int,
    val foldersOverflowCount: Int,
    val warningCounts: Map<ImportWarningReason, Int>,
    val missingBatchNotices: List<String>,
) {
    val totalImported: Int get() = importedByType.values.sum()
}

/**
 * Operation-level result union returned by [ImportService].
 */
sealed interface ImportServiceResult<out T> {
    data class Success<out T>(val data: T) : ImportServiceResult<T>
    data object Locked : ImportServiceResult<Nothing>
    data object Cancelled : ImportServiceResult<Nothing>
    data class Failure(
        val error: ImportError,
        val isIoError: Boolean = false,
    ) : ImportServiceResult<Nothing>
}

/**
 * Shared pure normalization, length-capping, and validation helpers for all import parsers.
 */
@Suppress("TooManyFunctions")
internal object ImportNormalizer {

    fun incrementWarning(
        warnings: MutableMap<ImportWarningReason, Int>,
        reason: ImportWarningReason,
        delta: Int = 1,
    ) {
        if (delta > 0) {
            warnings[reason] = (warnings[reason] ?: 0) + delta
        }
    }

    fun incrementSkip(
        skipped: MutableMap<ImportSkipReason, Int>,
        reason: ImportSkipReason,
        delta: Int = 1,
    ) {
        if (delta > 0) {
            skipped[reason] = (skipped[reason] ?: 0) + delta
        }
    }

    fun toWarningList(warnings: Map<ImportWarningReason, Int>): List<ImportWarning> =
        warnings.entries
            .filter { it.value > 0 }
            .map { ImportWarning(reason = it.key, count = it.value) }

    fun capLength(
        value: String,
        maxChars: Int,
        warnings: MutableMap<ImportWarningReason, Int>,
    ): String {
        if (value.length <= maxChars) return value
        incrementWarning(warnings, ImportWarningReason.TRUNCATED_FIELD)
        return value.take(maxChars)
    }

    fun normalizeOptionalText(
        raw: String?,
        maxChars: Int,
        warnings: MutableMap<ImportWarningReason, Int>,
    ): String? {
        val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return capLength(trimmed, maxChars, warnings)
    }

    fun normalizeFolderName(
        raw: String?,
        warnings: MutableMap<ImportWarningReason, Int>,
    ): String? {
        val cleaned = raw
            ?.map { ch -> if (ch.isISOControl()) ' ' else ch }
            ?.joinToString("")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: return null
        if (cleaned.equals("no folder", ignoreCase = true)) return null
        return if (cleaned.length > FolderValidation.MAX_NAME_LENGTH) {
            incrementWarning(warnings, ImportWarningReason.TRUNCATED_FIELD)
            cleaned.take(FolderValidation.MAX_NAME_LENGTH).trim().takeIf { it.isNotEmpty() }
        } else {
            cleaned
        }
    }

    fun partitionUrlsAndLinkedApps(rawUris: List<String>): Pair<List<String>, List<String>> {
        val urls = mutableListOf<String>()
        val linkedApps = mutableListOf<String>()
        for (raw in rawUris) {
            val trimmed = raw.trim()
            if (trimmed.startsWith("androidapp://", ignoreCase = true)) {
                val pkg = trimmed.substring(13).substringBefore('/').trim()
                if (VaultValidation.isValidPackageName(pkg) &&
                    !linkedApps.contains(pkg) &&
                    linkedApps.size < VaultValidation.MAX_LINKED_APPS
                ) {
                    linkedApps.add(pkg)
                }
            } else if (trimmed.isNotEmpty()) {
                urls.add(trimmed)
            }
        }
        return urls to linkedApps
    }

    fun extractHost(urlRaw: String?): String? {
        val trimmed = urlRaw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val candidate = if ("://" in trimmed) trimmed else "https://$trimmed"
        val host = try {
            URI(candidate).host
        } catch (_: Exception) {
            null
        }
        val resolved = host?.trim()?.takeIf { it.isNotEmpty() }
            ?: trimmed.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore(':')
                .trim().takeIf { it.isNotEmpty() }
            ?: return null
        return resolved.lowercase(Locale.ROOT).removePrefix("www.")
    }

    fun resolveTitle(
        rawTitle: String?,
        firstUrl: String?,
        username: String?,
        warnings: MutableMap<ImportWarningReason, Int>,
        fallback: String = "Imported item",
    ): String {
        val base = rawTitle?.trim()?.takeIf { it.isNotEmpty() }
            ?: extractHost(firstUrl)
            ?: username?.trim()?.takeIf { it.isNotEmpty() }
            ?: fallback
        return capLength(base, VaultValidation.MAX_TITLE_LENGTH, warnings)
    }

    fun normalizeCardNumber(raw: String?): String? {
        val digits = raw?.filter { it.isDigit() }?.takeIf { it.isNotEmpty() } ?: return null
        return digits
    }

    fun parseCardMonth(raw: String?): Int? {
        val clean = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return clean.toIntOrNull()?.takeIf { it in 1..12 }
    }

    fun parseCardYear(raw: String?): Int? {
        val clean = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val parsed = clean.toIntOrNull() ?: return null
        val expanded = if (parsed in 0..99) 2000 + parsed else parsed
        return expanded.takeIf { it in 2000..2100 }
    }

    fun parseValidEpochMillis(raw: String?): Long? {
        val parsed = raw?.trim()?.toLongOrNull() ?: return null
        return parsed.takeIf { it in ImportLimits.MIN_VALID_EPOCH_MS..ImportLimits.MAX_VALID_EPOCH_MS }
    }

    fun parseTotpField(
        raw: String?,
        totpEngine: TotpEngine,
        warnings: MutableMap<ImportWarningReason, Int>,
    ): Triple<String?, TotpConfig?, String?> {
        val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return Triple(null, null, null)
        return when {
            trimmed.startsWith("steam://", ignoreCase = true) -> {
                incrementWarning(warnings, ImportWarningReason.STEAM_TOTP_SKIPPED)
                Triple(null, null, null)
            }
            trimmed.startsWith("otpauth://hotp/", ignoreCase = true) -> {
                incrementWarning(warnings, ImportWarningReason.HOTP_SKIPPED)
                Triple(null, null, null)
            }
            trimmed.startsWith("otpauth://", ignoreCase = true) -> {
                when (val parsed = OtpAuthUri.parse(trimmed)) {
                    is OtpAuthResult.Success -> {
                        val v = parsed.value
                        Triple(v.normalizedSecret, v.config, v.issuer)
                    }
                    is OtpAuthResult.Failure -> {
                        val isHotp = parsed.error == com.clipvault.app.features.totp.OtpAuthError.NOT_SUPPORTED_HOTP
                        val warnReason = if (isHotp) {
                            ImportWarningReason.HOTP_SKIPPED
                        } else {
                            ImportWarningReason.UNSUPPORTED_TOTP_SKIPPED
                        }
                        incrementWarning(warnings, warnReason)
                        Triple(null, null, null)
                    }
                }
            }
            else -> {
                when (val norm = totpEngine.normalizeSecret(trimmed)) {
                    is TotpResult.Success -> Triple(norm.value, TotpConfig(), null)
                    is TotpResult.Failure -> {
                        incrementWarning(warnings, ImportWarningReason.UNSUPPORTED_TOTP_SKIPPED)
                        Triple(null, null, null)
                    }
                }
            }
        }
    }

    fun sanitizeCandidate(
        candidate: ImportCandidate,
        warnings: MutableMap<ImportWarningReason, Int>,
        skipped: MutableMap<ImportSkipReason, Int>,
    ): ImportCandidate? {
        val safeTitle = capLength(candidate.title.trim(), VaultValidation.MAX_TITLE_LENGTH, warnings)
        if (safeTitle.isEmpty()) {
            incrementSkip(skipped, ImportSkipReason.VALIDATION_FAILED)
            return null
        }

        val cappedPayload = shrinkPayloadIfNeeded(candidate.payload, warnings)
        val bytes = VaultPayloadJson.encodeToBytes(cappedPayload)
        return try {
            val validationError = VaultValidation.validate(safeTitle, cappedPayload, bytes)
            if (validationError != null) {
                incrementSkip(skipped, ImportSkipReason.VALIDATION_FAILED)
                null
            } else {
                candidate.copy(title = safeTitle, payload = cappedPayload)
            }
        } finally {
            Arrays.fill(bytes, 0.toByte())
        }
    }

    private fun shrinkPayloadIfNeeded(
        payload: VaultPayload,
        warnings: MutableMap<ImportWarningReason, Int>,
    ): VaultPayload {
        val initialBytes = VaultPayloadJson.encodeToBytes(payload)
        val initialSize = initialBytes.size
        Arrays.fill(initialBytes, 0.toByte())
        if (initialSize <= VaultValidation.MAX_PAYLOAD_BYTES) return payload

        incrementWarning(warnings, ImportWarningReason.TRUNCATED_FIELD)
        return when (payload) {
            is LoginPayload -> payload.copy(
                notes = payload.notes?.take(8_000),
                customFields = payload.customFields.take(20).map {
                    it.copy(label = it.label.take(120), value = it.value.take(500))
                },
                urls = payload.urls.take(10).map { it.take(512) },
            )
            is SecureNotePayload -> payload.copy(body = payload.body.take(40_000))
            is CardPayload -> payload.copy(notes = payload.notes?.take(8_000))
            is IdentityPayload -> payload.copy(
                notes = payload.notes?.take(8_000),
                customFields = payload.customFields.take(20).map {
                    it.copy(label = it.label.take(120), value = it.value.take(500))
                },
            )
            is WifiPayload -> payload.copy(notes = payload.notes?.take(8_000))
        }
    }

    fun splitCustomFieldLines(raw: String?, warnings: MutableMap<ImportWarningReason, Int>): List<CustomField> {
        val text = raw?.takeIf { it.isNotBlank() } ?: return emptyList()
        val parsed = text.lineSequence()
            .map { it.trim() }
            .mapNotNull { line ->
                val colonIdx = line.indexOf(':')
                if (colonIdx <= 0) {
                    null
                } else {
                    val label = capLength(line.substring(0, colonIdx).trim(), 200, warnings)
                    val value = capLength(
                        line.substring(colonIdx + 1).trim(),
                        ImportLimits.MAX_SHORT_TEXT_CHARS,
                        warnings,
                    )
                    CustomField(label = label, value = value, isHidden = false)
                }
            }
            .toList()
        if (parsed.size > ImportLimits.MAX_CUSTOM_FIELDS_PER_ENTRY) {
            incrementWarning(warnings, ImportWarningReason.TRUNCATED_FIELD)
            return parsed.take(ImportLimits.MAX_CUSTOM_FIELDS_PER_ENTRY)
        }
        return parsed
    }
}

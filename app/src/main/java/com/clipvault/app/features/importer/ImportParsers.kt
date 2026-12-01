package com.clipvault.app.features.importer

import com.clipvault.app.features.totp.TotpConfig
import com.clipvault.app.features.totp.TotpEngine
import com.clipvault.app.features.vault.CardPayload
import com.clipvault.app.features.vault.CustomField
import com.clipvault.app.features.vault.IdentityPayload
import com.clipvault.app.features.vault.LoginPayload
import com.clipvault.app.features.vault.SecureNotePayload
import com.clipvault.app.features.vault.VaultEntryType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.InputStream
import java.util.EnumMap
import java.util.Locale

/**
 * Detection outcome identifying the export format or a typed early failure.
 */
sealed interface FormatDetectionOutcome {
    data class Detected(val format: ImportFormat, val csvTable: CsvTable? = null) : FormatDetectionOutcome
    data class Failure(val error: ImportError) : FormatDetectionOutcome
}

/**
 * Content-based format detector checking KDBX magic bytes, XML/JSON prefixes, and CSV header signatures.
 */
@Suppress("TooManyFunctions")
object ImportFormatDetector {

    private val KDBX_MAGIC_2 = byteArrayOf(0x03.toByte(), 0xD9.toByte(), 0xA2.toByte(), 0x9A.toByte())
    private val KDBX_MAGIC_1 = byteArrayOf(0x03.toByte(), 0xD9.toByte(), 0xA2.toByte(), 0x9B.toByte())

    fun detect(streamOpener: () -> InputStream): FormatDetectionOutcome {
        if (hasKdbxMagic(streamOpener)) {
            return FormatDetectionOutcome.Failure(ImportError.UNSUPPORTED_FORMAT)
        }

        val (prefix, prefixErr) = readPrefix(streamOpener)
        if (prefixErr != null) {
            return FormatDetectionOutcome.Failure(prefixErr)
        }
        val trimmed = prefix.orEmpty().removePrefix("\uFEFF").trimStart()
        if (trimmed.isEmpty()) {
            return FormatDetectionOutcome.Failure(ImportError.EMPTY)
        }

        if (looksLikeGoogleMigration(trimmed)) {
            return FormatDetectionOutcome.Detected(ImportFormat.GOOGLE_MIGRATION)
        }
        if (trimmed.startsWith("<")) {
            return detectXmlFormat(trimmed)
        }
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            return detectJsonFormat(streamOpener)
        }

        return detectCsvFormat(streamOpener)
    }

    fun detectCsvHeaderFormat(normalizedHeaders: List<String>): ImportFormat {
        val cols = normalizedHeaders.toSet()
        return when {
            isBitwardenCsv(cols) -> ImportFormat.BITWARDEN_CSV
            isKeePassXcCsv(cols) -> ImportFormat.KEEPASSXC_CSV
            isFirefoxCsv(cols) -> ImportFormat.FIREFOX_CSV
            isChromeCsv(cols) -> ImportFormat.CHROME_CSV
            else -> ImportFormat.GENERIC_CSV
        }
    }

    private fun isBitwardenCsv(cols: Set<String>): Boolean =
        "type" in cols &&
            "name" in cols &&
            ("login_username" in cols || "login_password" in cols || "login_uri" in cols || "login_totp" in cols)

    private fun isKeePassXcCsv(cols: Set<String>): Boolean =
        "group" in cols && "title" in cols && "username" in cols && "password" in cols

    private fun isFirefoxCsv(cols: Set<String>): Boolean =
        "url" in cols &&
            "username" in cols &&
            "password" in cols &&
            (
                "timepasswordchanged" in cols ||
                    "timecreated" in cols ||
                    "httprealm" in cols ||
                    "formactionorigin" in cols ||
                    "guid" in cols
                )

    private fun isChromeCsv(cols: Set<String>): Boolean =
        "url" in cols && "username" in cols && "password" in cols

    private fun looksLikeGoogleMigration(trimmed: String): Boolean =
        trimmed.startsWith("otpauth-migration://", ignoreCase = true)

    private fun detectXmlFormat(trimmed: String): FormatDetectionOutcome {
        val isXml = trimmed.startsWith("<?xml", ignoreCase = true) ||
            trimmed.startsWith("<!DOCTYPE", ignoreCase = true) ||
            trimmed.startsWith("<KeePassFile", ignoreCase = false)
        return if (isXml) {
            FormatDetectionOutcome.Detected(ImportFormat.KEEPASS_XML)
        } else {
            FormatDetectionOutcome.Failure(ImportError.UNSUPPORTED_FORMAT)
        }
    }

    private fun detectJsonFormat(streamOpener: () -> InputStream): FormatDetectionOutcome {
        val (text, readErr) = streamOpener().use { CsvParser.readStrictUtf8Text(it) }
        if (readErr != null) return FormatDetectionOutcome.Failure(readErr)
        val clean = text.orEmpty().removePrefix("\uFEFF").trim()
        if (!clean.startsWith("{")) {
            return FormatDetectionOutcome.Failure(ImportError.UNSUPPORTED_FORMAT)
        }
        val root = BitwardenJsonParser.parseJsonRoot(clean)
            ?: return FormatDetectionOutcome.Failure(ImportError.MALFORMED)
        if (BitwardenJsonParser.isEncryptedExport(root)) {
            return FormatDetectionOutcome.Failure(ImportError.ENCRYPTED_EXPORT_NOT_SUPPORTED)
        }
        return if (root["items"] is JsonArray) {
            FormatDetectionOutcome.Detected(ImportFormat.BITWARDEN_JSON)
        } else {
            FormatDetectionOutcome.Failure(ImportError.UNSUPPORTED_FORMAT)
        }
    }

    private fun detectCsvFormat(streamOpener: () -> InputStream): FormatDetectionOutcome {
        return when (val outcome = streamOpener().use { CsvParser.parseStream(it) }) {
            is CsvParseOutcome.Failure -> FormatDetectionOutcome.Failure(outcome.error)
            is CsvParseOutcome.Success -> {
                val format = detectCsvHeaderFormat(outcome.table.normalizedHeaders)
                FormatDetectionOutcome.Detected(format, outcome.table)
            }
        }
    }

    @Suppress("TooGenericExceptionCaught")
    private fun hasKdbxMagic(streamOpener: () -> InputStream): Boolean {
        return try {
            streamOpener().use { input ->
                val header = readExactPrefixBytes(input, 4) ?: return false
                header.contentEquals(KDBX_MAGIC_2) || header.contentEquals(KDBX_MAGIC_1)
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun readExactPrefixBytes(input: InputStream, len: Int): ByteArray? {
        val header = ByteArray(len)
        var read = 0
        while (read < len) {
            val count = input.read(header, read, len - read)
            if (count <= 0) return null
            read += count
        }
        return header
    }

    @Suppress("TooGenericExceptionCaught")
    private fun readPrefix(streamOpener: () -> InputStream): Pair<String?, ImportError?> {
        return try {
            streamOpener().use { input ->
                CsvParser.openStrictUtf8Reader(input).use { reader ->
                    readUpToChars(reader, 4096) to null
                }
            }
        } catch (e: ImportStreamLimitException) {
            null to e.error
        } catch (_: java.nio.charset.CharacterCodingException) {
            null to ImportError.INVALID_ENCODING
        } catch (_: Exception) {
            null to ImportError.UNKNOWN
        }
    }

    private fun readUpToChars(reader: java.io.Reader, limit: Int): String {
        val buf = CharArray(limit)
        val total = StringBuilder()
        var done = false
        while (total.length < limit && !done) {
            val n = reader.read(buf, 0, limit - total.length)
            if (n == -1) done = true else total.append(buf, 0, n)
        }
        return total.toString()
    }
}

/**
 * Parser for unencrypted Bitwarden JSON exports with depth/size limits and forward-tolerant fields.
 */
class BitwardenJsonParser(
    private val totpEngine: TotpEngine,
) {
    fun parse(
        inputStream: InputStream,
        importTotp: Boolean = true,
    ): ParserOutcome {
        val (rawText, err) = CsvParser.readStrictUtf8Text(inputStream)
        if (err != null) return ParserOutcome.Failure(err)
        val clean = rawText.orEmpty().removePrefix("\uFEFF").trim()
        if (clean.isEmpty()) return ParserOutcome.Failure(ImportError.EMPTY)

        val root = parseJsonRoot(clean) ?: return ParserOutcome.Failure(ImportError.MALFORMED)
        if (isEncryptedExport(root)) {
            return ParserOutcome.Failure(ImportError.ENCRYPTED_EXPORT_NOT_SUPPORTED)
        }
        val items = root["items"] as? JsonArray
            ?: return ParserOutcome.Failure(ImportError.UNSUPPORTED_FORMAT)
        if (items.isEmpty()) return ParserOutcome.Failure(ImportError.EMPTY)
        if (items.size > ImportLimits.MAX_DATA_ROWS) return ParserOutcome.Failure(ImportError.TOO_MANY_ENTRIES)

        val warnings = mutableMapOf<ImportWarningReason, Int>()
        val skipped = mutableMapOf<ImportSkipReason, Int>()
        val folderMap = extractFolderMap(root["folders"] as? JsonArray, warnings)
        val entries = collectParsedItems(items, folderMap, importTotp, warnings, skipped)

        if (entries.isEmpty() && skipped.isEmpty()) {
            return ParserOutcome.Failure(ImportError.EMPTY)
        }
        return ParserOutcome.Success(
            ParseResult(
                format = ImportFormat.BITWARDEN_JSON,
                entries = entries,
                warnings = ImportNormalizer.toWarningList(warnings),
                skippedCounts = skipped,
            ),
        )
    }

    private fun collectParsedItems(
        items: JsonArray,
        folderMap: Map<String, String>,
        importTotp: Boolean,
        warnings: MutableMap<ImportWarningReason, Int>,
        skipped: MutableMap<ImportSkipReason, Int>,
    ): List<ImportCandidate> {
        val entries = ArrayList<ImportCandidate>(items.size)
        for (element in items) {
            val item = element as? JsonObject
            if (item == null) {
                ImportNormalizer.incrementSkip(skipped, ImportSkipReason.CORRUPTED_ROW)
            } else {
                val candidate = parseItem(item, folderMap, importTotp, warnings, skipped)
                candidate?.let { ImportNormalizer.sanitizeCandidate(it, warnings, skipped) }?.let(entries::add)
            }
        }
        return entries
    }

    private fun extractFolderMap(
        folders: JsonArray?,
        warnings: MutableMap<ImportWarningReason, Int>,
    ): Map<String, String> {
        if (folders == null) return emptyMap()
        val map = LinkedHashMap<String, String>()
        for (el in folders.filterIsInstance<JsonObject>()) {
            val id = el.stringOrNull("id") ?: continue
            val name = ImportNormalizer.normalizeFolderName(el.stringOrNull("name"), warnings)
            if (name != null) map[id] = name
        }
        return map
    }

    @Suppress("ReturnCount")
    private fun parseItem(
        item: JsonObject,
        folderMap: Map<String, String>,
        importTotp: Boolean,
        warnings: MutableMap<ImportWarningReason, Int>,
        skipped: MutableMap<ImportSkipReason, Int>,
    ): ImportCandidate? {
        val typeCode = (item["type"] as? JsonPrimitive)?.intOrNull
        val rawTitle = item.stringOrNull("name")
        val folderName = item.stringOrNull("folderId")?.let { folderMap[it] }
        val isFavorite = (item["favorite"] as? JsonPrimitive)?.booleanOrNull ?: false
        val notes = ImportNormalizer.normalizeOptionalText(
            item.stringOrNull("notes"),
            ImportLimits.MAX_TEXT_CHARS,
            warnings,
        )
        val customFields = extractCustomFields(item["fields"] as? JsonArray, warnings)

        return when (typeCode) {
            TYPE_LOGIN -> buildLoginCandidate(
                item = item,
                rawTitle = rawTitle,
                notes = notes,
                customFields = customFields,
                folderName = folderName,
                isFavorite = isFavorite,
                importTotp = importTotp,
                warnings = warnings,
                skipped = skipped,
            )
            TYPE_NOTE -> buildNoteCandidate(rawTitle, notes, customFields, folderName, isFavorite, warnings, skipped)
            TYPE_CARD -> buildCardCandidate(
                item,
                rawTitle,
                notes,
                customFields,
                folderName,
                isFavorite,
                warnings,
                skipped,
            )
            TYPE_IDENTITY -> buildIdentityCandidate(
                item = item,
                rawTitle = rawTitle,
                notes = notes,
                extraFields = customFields,
                folderName = folderName,
                isFavorite = isFavorite,
                warnings = warnings,
                skipped = skipped,
            )
            else -> {
                ImportNormalizer.incrementSkip(skipped, ImportSkipReason.UNSUPPORTED_TYPE)
                null
            }
        }
    }

    @Suppress("LongParameterList", "ReturnCount", "CyclomaticComplexMethod")
    private fun buildLoginCandidate(
        item: JsonObject,
        rawTitle: String?,
        notes: String?,
        customFields: List<CustomField>,
        folderName: String?,
        isFavorite: Boolean,
        importTotp: Boolean,
        warnings: MutableMap<ImportWarningReason, Int>,
        skipped: MutableMap<ImportSkipReason, Int>,
    ): ImportCandidate? {
        val login = item["login"] as? JsonObject
        val username = ImportNormalizer.normalizeOptionalText(
            login?.stringOrNull("username"),
            ImportLimits.MAX_SHORT_TEXT_CHARS,
            warnings,
        )
        val password = ImportNormalizer.normalizeOptionalText(
            login?.stringOrNull("password"),
            ImportLimits.MAX_PASSWORD_CHARS,
            warnings,
        )
        val rawUris = (login?.get("uris") as? JsonArray).orEmpty().mapNotNull { el ->
            val rawUri = (el as? JsonObject)?.stringOrNull("uri")?.trim()
                ?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            ImportNormalizer.capLength(rawUri, ImportLimits.MAX_URL_CHARS, warnings)
        }
        val (urls, linkedApps) = ImportNormalizer.partitionUrlsAndLinkedApps(rawUris)
        val (totpSecret, totpConfig, totpIssuer) = if (importTotp) {
            ImportNormalizer.parseTotpField(login?.stringOrNull("totp"), totpEngine, warnings)
        } else {
            Triple(null, null, null)
        }

        val hasAnyContent = listOfNotNull(rawTitle?.takeIf { it.isNotBlank() }, username, password, notes, totpSecret)
            .isNotEmpty() || urls.isNotEmpty() || linkedApps.isNotEmpty() || customFields.isNotEmpty()
        if (!hasAnyContent) {
            ImportNormalizer.incrementSkip(skipped, ImportSkipReason.EMPTY_ENTRY)
            return null
        }

        val hasOtherLoginData = customFields.isNotEmpty() || totpSecret != null || notes != null
        val hasLoginId = username != null || urls.isNotEmpty() || linkedApps.isNotEmpty()
        if (password == null && hasLoginId) {
            ImportNormalizer.incrementWarning(warnings, ImportWarningReason.NO_PASSWORD_LOGIN)
        } else if (password == null && !hasOtherLoginData) {
            ImportNormalizer.incrementSkip(skipped, ImportSkipReason.EMPTY_ENTRY)
            return null
        }

        val title = ImportNormalizer.resolveTitle(rawTitle, urls.firstOrNull(), username, warnings)
        return ImportCandidate(
            type = VaultEntryType.LOGIN,
            title = title,
            payload = LoginPayload(
                username = username,
                password = password,
                urls = urls,
                linkedApps = linkedApps,
                notes = notes,
                totpSecret = totpSecret,
                totpConfig = totpConfig,
                totpIssuer = totpIssuer,
                customFields = customFields,
                passwordChangedAt = null,
            ),
            folderName = folderName,
            isFavorite = isFavorite,
            originFormat = ImportFormat.BITWARDEN_JSON,
        )
    }

    @Suppress("LongParameterList")
    private fun buildNoteCandidate(
        rawTitle: String?,
        notes: String?,
        customFields: List<CustomField>,
        folderName: String?,
        isFavorite: Boolean,
        warnings: MutableMap<ImportWarningReason, Int>,
        skipped: MutableMap<ImportSkipReason, Int>,
    ): ImportCandidate? {
        val extrasText = customFields.joinToString("\n") { "${it.label}: ${it.value}" }.trim()
        val combinedBody = listOfNotNull(notes, extrasText.takeIf { it.isNotEmpty() }).joinToString("\n\n").trim()
        if (rawTitle.isNullOrBlank() && combinedBody.isEmpty()) {
            ImportNormalizer.incrementSkip(skipped, ImportSkipReason.EMPTY_ENTRY)
            return null
        }
        val title = ImportNormalizer.resolveTitle(rawTitle, null, null, warnings, fallback = "Secure Note")
        return ImportCandidate(
            type = VaultEntryType.SECURE_NOTE,
            title = title,
            payload = SecureNotePayload(
                body = ImportNormalizer.capLength(combinedBody, ImportLimits.MAX_TEXT_CHARS, warnings),
            ),
            folderName = folderName,
            isFavorite = isFavorite,
            originFormat = ImportFormat.BITWARDEN_JSON,
        )
    }

    @Suppress("LongParameterList")
    private fun buildCardCandidate(
        item: JsonObject,
        rawTitle: String?,
        notes: String?,
        customFields: List<CustomField>,
        folderName: String?,
        isFavorite: Boolean,
        warnings: MutableMap<ImportWarningReason, Int>,
        skipped: MutableMap<ImportSkipReason, Int>,
    ): ImportCandidate? {
        val card = item["card"] as? JsonObject
        val cardholder = ImportNormalizer.normalizeOptionalText(
            card?.stringOrNull("cardholderName"),
            ImportLimits.MAX_SHORT_TEXT_CHARS,
            warnings,
        )
        val number = ImportNormalizer.normalizeCardNumber(card?.stringOrNull("number"))
        val expMonth = ImportNormalizer.parseCardMonth(card?.stringOrNull("expMonth"))
        val expYear = ImportNormalizer.parseCardYear(card?.stringOrNull("expYear"))
        val cvv = ImportNormalizer.normalizeOptionalText(card?.stringOrNull("code"), 32, warnings)
        val brand = ImportNormalizer.normalizeOptionalText(card?.stringOrNull("brand"), 120, warnings)
        val extras = customFields.joinToString("\n") { "${it.label}: ${it.value}" }.trim().takeIf { it.isNotEmpty() }
        val combinedNotes = listOfNotNull(
            brand?.let { "Brand: $it" },
            notes,
            extras,
        ).joinToString("\n").trim().takeIf { it.isNotEmpty() }
            ?.let { ImportNormalizer.capLength(it, ImportLimits.MAX_TEXT_CHARS, warnings) }

        val hasAny = rawTitle?.isNotBlank() == true ||
            cardholder != null ||
            number != null ||
            cvv != null ||
            combinedNotes != null
        if (!hasAny) {
            ImportNormalizer.incrementSkip(skipped, ImportSkipReason.EMPTY_ENTRY)
            return null
        }

        val last4Fallback = number?.takeLast(4)?.let { "Card •••• $it" } ?: "Payment Card"
        val title = ImportNormalizer.resolveTitle(rawTitle, null, cardholder, warnings, fallback = last4Fallback)
        return ImportCandidate(
            type = VaultEntryType.CARD,
            title = title,
            payload = CardPayload(
                cardholder = cardholder,
                number = number,
                expiryMonth = expMonth,
                expiryYear = expYear,
                cvv = cvv,
                notes = combinedNotes,
            ),
            folderName = folderName,
            isFavorite = isFavorite,
            originFormat = ImportFormat.BITWARDEN_JSON,
        )
    }

    @Suppress("LongParameterList")
    private fun buildIdentityCandidate(
        item: JsonObject,
        rawTitle: String?,
        notes: String?,
        extraFields: List<CustomField>,
        folderName: String?,
        isFavorite: Boolean,
        warnings: MutableMap<ImportWarningReason, Int>,
        skipped: MutableMap<ImportSkipReason, Int>,
    ): ImportCandidate? {
        val id = item["identity"] as? JsonObject
        val first = id?.stringOrNull("firstName")?.trim().orEmpty()
        val middle = id?.stringOrNull("middleName")?.trim().orEmpty()
        val last = id?.stringOrNull("lastName")?.trim().orEmpty()
        val fullName = listOf(first, middle, last).filter { it.isNotEmpty() }.joinToString(" ").trim()
            .takeIf { it.isNotEmpty() }
            ?.let { ImportNormalizer.capLength(it, ImportLimits.MAX_SHORT_TEXT_CHARS, warnings) }
        val label = ImportNormalizer.normalizeOptionalText(id?.stringOrNull("title"), 120, warnings)
        val ssn = ImportNormalizer.normalizeOptionalText(id?.stringOrNull("ssn"), 200, warnings)
        val passport = ImportNormalizer.normalizeOptionalText(id?.stringOrNull("passportNumber"), 200, warnings)
        val license = ImportNormalizer.normalizeOptionalText(id?.stringOrNull("licenseNumber"), 200, warnings)
        val primaryId = ssn ?: passport ?: license

        val mappedFields = ArrayList<CustomField>()
        appendIdentityExtras(id, primaryId, mappedFields, warnings)
        mappedFields.addAll(extraFields)

        val hasAny = rawTitle?.isNotBlank() == true ||
            fullName != null ||
            primaryId != null ||
            notes != null ||
            mappedFields.isNotEmpty()
        if (!hasAny) {
            ImportNormalizer.incrementSkip(skipped, ImportSkipReason.EMPTY_ENTRY)
            return null
        }

        val title = ImportNormalizer.resolveTitle(rawTitle, null, fullName, warnings, fallback = label ?: "Identity")
        return ImportCandidate(
            type = VaultEntryType.IDENTITY,
            title = title,
            payload = IdentityPayload(
                label = label,
                idNumber = primaryId,
                fullName = fullName,
                notes = notes,
                customFields = mappedFields.take(ImportLimits.MAX_CUSTOM_FIELDS_PER_ENTRY),
            ),
            folderName = folderName,
            isFavorite = isFavorite,
            originFormat = ImportFormat.BITWARDEN_JSON,
        )
    }

    private fun appendIdentityExtras(
        id: JsonObject?,
        primaryId: String?,
        out: MutableList<CustomField>,
        warnings: MutableMap<ImportWarningReason, Int>,
    ) {
        if (id == null) return
        val knownHandled = setOf(
            "title",
            "firstName",
            "middleName",
            "lastName",
            "ssn",
            "passportNumber",
            "licenseNumber",
        )
        val sensitiveKeys = setOf("ssn", "passportNumber", "licenseNumber")
        var primaryUsed = false
        for ((key, valueEl) in id) {
            val valueStr = (valueEl as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            val skipPrimary = key in sensitiveKeys && !primaryUsed && valueStr == primaryId
            if (skipPrimary) primaryUsed = true
            val shouldEmit = valueStr != null && !skipPrimary && (key !in knownHandled || key in sensitiveKeys)
            if (shouldEmit && valueStr != null) {
                out.add(
                    CustomField(
                        label = ImportNormalizer.capLength(key, 120, warnings),
                        value = ImportNormalizer.capLength(valueStr, ImportLimits.MAX_SHORT_TEXT_CHARS, warnings),
                        isHidden = key in sensitiveKeys,
                    ),
                )
            }
        }
    }

    private fun extractCustomFields(
        fields: JsonArray?,
        warnings: MutableMap<ImportWarningReason, Int>,
    ): List<CustomField> {
        if (fields == null) return emptyList()
        val parsed = fields.filterIsInstance<JsonObject>().mapNotNull { obj ->
            val name = obj.stringOrNull("name")?.trim().orEmpty()
            val value = obj.stringOrNull("value")?.trim().orEmpty()
            if (name.isEmpty() && value.isEmpty()) {
                null
            } else {
                val isHidden = (obj["type"] as? JsonPrimitive)?.intOrNull == FIELD_TYPE_HIDDEN
                CustomField(
                    label = ImportNormalizer.capLength(name, 200, warnings),
                    value = ImportNormalizer.capLength(value, ImportLimits.MAX_SHORT_TEXT_CHARS, warnings),
                    isHidden = isHidden,
                )
            }
        }
        if (parsed.size > ImportLimits.MAX_CUSTOM_FIELDS_PER_ENTRY) {
            ImportNormalizer.incrementWarning(warnings, ImportWarningReason.TRUNCATED_FIELD)
            return parsed.take(ImportLimits.MAX_CUSTOM_FIELDS_PER_ENTRY)
        }
        return parsed
    }

    companion object {
        private const val TYPE_LOGIN = 1
        private const val TYPE_NOTE = 2
        private const val TYPE_CARD = 3
        private const val TYPE_IDENTITY = 4
        private const val FIELD_TYPE_HIDDEN = 1

        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

        fun isEncryptedExport(root: JsonObject): Boolean {
            val enc = root["encrypted"] as? JsonPrimitive ?: return false
            return enc.booleanOrNull == true || enc.content.equals("true", ignoreCase = true)
        }

        @Suppress("TooGenericExceptionCaught")
        fun parseJsonRoot(text: String): JsonObject? {
            if (!checkJsonMaxDepth(text, ImportLimits.MAX_JSON_DEPTH)) return null
            return try {
                json.parseToJsonElement(text) as? JsonObject
            } catch (_: Exception) {
                null
            }
        }

        fun checkJsonMaxDepth(text: String, maxDepth: Int): Boolean {
            var depth = 0
            var inString = false
            var escaped = false
            for (ch in text) {
                if (escaped) {
                    escaped = false
                } else if (inString) {
                    if (ch == '\\') escaped = true else if (ch == '"') inString = false
                } else {
                    depth = updateJsonDepth(ch, depth)
                    if (depth < 0 || depth > maxDepth) return false
                    if (ch == '"') inString = true
                }
            }
            return !inString
        }

        private fun updateJsonDepth(ch: Char, depth: Int): Int = when (ch) {
            '{', '[' -> depth + 1
            '}', ']' -> depth - 1
            else -> depth
        }
    }
}

private fun JsonObject.stringOrNull(key: String): String? =
    (this[key] as? JsonPrimitive)?.contentOrNull

/**
 * Parser for Bitwarden CSV exports (`folder,favorite,type,name,notes,fields,reprompt,login_*`).
 */
class BitwardenCsvParser(
    private val totpEngine: TotpEngine,
) {
    fun parse(inputStream: InputStream, importTotp: Boolean = true): ParserOutcome {
        return when (val csv = CsvParser.parseStream(inputStream)) {
            is CsvParseOutcome.Failure -> ParserOutcome.Failure(csv.error)
            is CsvParseOutcome.Success -> parseTable(csv.table, importTotp)
        }
    }

    fun parseTable(table: CsvTable, importTotp: Boolean = true): ParserOutcome {
        val idx = table.normalizedHeaders.withIndex().associate { it.value to it.index }
        if ("type" !in idx && "login_username" !in idx && "login_password" !in idx) {
            return ParserOutcome.Failure(ImportError.UNSUPPORTED_FORMAT)
        }
        val warnings = mutableMapOf<ImportWarningReason, Int>()
        val skipped = mutableMapOf<ImportSkipReason, Int>()
        if (table.raggedRowCount > 0) {
            ImportNormalizer.incrementWarning(warnings, ImportWarningReason.RAGGED_CSV_ROW, table.raggedRowCount)
        }

        val entries = table.rows.mapNotNull { row ->
            parseBitwardenRow(row, idx, importTotp, warnings, skipped)
                ?.let { ImportNormalizer.sanitizeCandidate(it, warnings, skipped) }
        }

        return ParserOutcome.Success(
            ParseResult(
                format = ImportFormat.BITWARDEN_CSV,
                entries = entries,
                warnings = ImportNormalizer.toWarningList(warnings),
                skippedCounts = skipped,
            ),
        )
    }

    private fun parseBitwardenRow(
        row: List<String>,
        idx: Map<String, Int>,
        importTotp: Boolean,
        warnings: MutableMap<ImportWarningReason, Int>,
        skipped: MutableMap<ImportSkipReason, Int>,
    ): ImportCandidate? {
        val typeStr = row.cell(idx["type"]).lowercase(Locale.ROOT)
        val folderName = ImportNormalizer.normalizeFolderName(row.cell(idx["folder"]), warnings)
        val favRaw = row.cell(idx["favorite"])
        val isFavorite = favRaw == "1" || favRaw.equals("true", ignoreCase = true)
        val rawName = row.cell(idx["name"])
        val notes = ImportNormalizer.normalizeOptionalText(
            row.cell(idx["notes"]),
            ImportLimits.MAX_TEXT_CHARS,
            warnings,
        )
        val customFields = ImportNormalizer.splitCustomFieldLines(row.cell(idx["fields"]), warnings)

        return when (typeStr) {
            "", "login" -> buildLoginRow(
                row,
                idx,
                rawName,
                notes,
                customFields,
                folderName,
                isFavorite,
                importTotp,
                warnings,
                skipped,
            )
            "note", "secure note", "secure_note" -> {
                val extras = customFields.joinToString("\n") { "${it.label}: ${it.value}" }.trim()
                val body = listOfNotNull(notes, extras.takeIf { it.isNotEmpty() }).joinToString("\n\n").trim()
                if (rawName.isBlank() && body.isEmpty()) {
                    ImportNormalizer.incrementSkip(skipped, ImportSkipReason.EMPTY_ENTRY)
                    null
                } else {
                    ImportCandidate(
                        type = VaultEntryType.SECURE_NOTE,
                        title = ImportNormalizer.resolveTitle(rawName, null, null, warnings, "Secure Note"),
                        payload = SecureNotePayload(
                            body = ImportNormalizer.capLength(body, ImportLimits.MAX_TEXT_CHARS, warnings),
                        ),
                        folderName = folderName,
                        isFavorite = isFavorite,
                        originFormat = ImportFormat.BITWARDEN_CSV,
                    )
                }
            }
            else -> {
                ImportNormalizer.incrementSkip(skipped, ImportSkipReason.UNSUPPORTED_TYPE)
                null
            }
        }
    }

    @Suppress("LongParameterList")
    private fun buildLoginRow(
        row: List<String>,
        idx: Map<String, Int>,
        rawName: String,
        notes: String?,
        customFields: List<CustomField>,
        folderName: String?,
        isFavorite: Boolean,
        importTotp: Boolean,
        warnings: MutableMap<ImportWarningReason, Int>,
        skipped: MutableMap<ImportSkipReason, Int>,
    ): ImportCandidate? {
        val username = ImportNormalizer.normalizeOptionalText(
            row.cell(idx["login_username"]),
            ImportLimits.MAX_SHORT_TEXT_CHARS,
            warnings,
        )
        val password = ImportNormalizer.normalizeOptionalText(
            row.cell(idx["login_password"]),
            ImportLimits.MAX_PASSWORD_CHARS,
            warnings,
        )
        val uris = splitUriCell(row.cell(idx["login_uri"]), warnings)
        val (totpSecret, totpConfig, totpIssuer) = if (importTotp) {
            ImportNormalizer.parseTotpField(row.cell(idx["login_totp"]), totpEngine, warnings)
        } else {
            Triple(null, null, null)
        }
        val (urls, linkedApps) = ImportNormalizer.partitionUrlsAndLinkedApps(uris)
        val isEmptyRow = listOf(rawName.takeIf { it.isNotBlank() }, username, password, notes, totpSecret)
            .all { it == null } && urls.isEmpty() && linkedApps.isEmpty()
        if (isEmptyRow) {
            ImportNormalizer.incrementSkip(skipped, ImportSkipReason.EMPTY_ENTRY)
            return null
        }
        val hasLoginId = username != null || urls.isNotEmpty() || linkedApps.isNotEmpty()
        if (password == null && hasLoginId) {
            ImportNormalizer.incrementWarning(warnings, ImportWarningReason.NO_PASSWORD_LOGIN)
        }
        return ImportCandidate(
            type = VaultEntryType.LOGIN,
            title = ImportNormalizer.resolveTitle(rawName, urls.firstOrNull(), username, warnings),
            payload = LoginPayload(
                username = username,
                password = password,
                urls = urls,
                linkedApps = linkedApps,
                notes = notes,
                totpSecret = totpSecret,
                totpConfig = totpConfig,
                totpIssuer = totpIssuer,
                customFields = customFields,
                passwordChangedAt = null,
            ),
            folderName = folderName,
            isFavorite = isFavorite,
            originFormat = ImportFormat.BITWARDEN_CSV,
        )
    }

    private fun splitUriCell(raw: String, warnings: MutableMap<ImportWarningReason, Int>): List<String> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return emptyList()
        return trimmed.split('\n')
            .flatMap { it.split(Regex(",\\s*(?=(?:https?|androidapp)://)")) }
            .mapNotNull { u ->
                u.trim().takeIf { it.isNotEmpty() }
                    ?.let { ImportNormalizer.capLength(it, ImportLimits.MAX_URL_CHARS, warnings) }
            }
    }
}

/**
 * Parser for Chromium (Chrome/Edge/Brave/Opera) and Firefox login CSV exports.
 */
object BrowserCsvParser {

    fun parseChrome(inputStream: InputStream): ParserOutcome {
        return when (val csv = CsvParser.parseStream(inputStream)) {
            is CsvParseOutcome.Failure -> ParserOutcome.Failure(csv.error)
            is CsvParseOutcome.Success -> parseChromeTable(csv.table)
        }
    }

    fun parseFirefox(inputStream: InputStream): ParserOutcome {
        return when (val csv = CsvParser.parseStream(inputStream)) {
            is CsvParseOutcome.Failure -> ParserOutcome.Failure(csv.error)
            is CsvParseOutcome.Success -> parseFirefoxTable(csv.table)
        }
    }

    fun parseChromeTable(table: CsvTable): ParserOutcome {
        val idx = table.normalizedHeaders.withIndex().associate { it.value to it.index }
        if ("url" !in idx && "username" !in idx && "password" !in idx) {
            return ParserOutcome.Failure(ImportError.UNSUPPORTED_FORMAT)
        }
        val warnings = mutableMapOf<ImportWarningReason, Int>()
        val skipped = mutableMapOf<ImportSkipReason, Int>()
        if (table.raggedRowCount > 0) {
            ImportNormalizer.incrementWarning(warnings, ImportWarningReason.RAGGED_CSV_ROW, table.raggedRowCount)
        }

        val entries = table.rows.mapNotNull { row ->
            parseChromeRow(row, idx, warnings, skipped)
                ?.let { ImportNormalizer.sanitizeCandidate(it, warnings, skipped) }
        }

        return ParserOutcome.Success(
            ParseResult(
                format = ImportFormat.CHROME_CSV,
                entries = entries,
                warnings = ImportNormalizer.toWarningList(warnings),
                skippedCounts = skipped,
            ),
        )
    }

    private fun parseChromeRow(
        row: List<String>,
        idx: Map<String, Int>,
        warnings: MutableMap<ImportWarningReason, Int>,
        skipped: MutableMap<ImportSkipReason, Int>,
    ): ImportCandidate? {
        val rawName = row.cell(idx["name"])
        val url = ImportNormalizer.normalizeOptionalText(row.cell(idx["url"]), ImportLimits.MAX_URL_CHARS, warnings)
        val username = ImportNormalizer.normalizeOptionalText(
            row.cell(idx["username"]),
            ImportLimits.MAX_SHORT_TEXT_CHARS,
            warnings,
        )
        val password = ImportNormalizer.normalizeOptionalText(
            row.cell(idx["password"]),
            ImportLimits.MAX_PASSWORD_CHARS,
            warnings,
        )
        val noteRaw = row.cell(idx["note"]).ifBlank { row.cell(idx["notes"]) }
        val notes = ImportNormalizer.normalizeOptionalText(noteRaw, ImportLimits.MAX_TEXT_CHARS, warnings)

        if (listOf(rawName.takeIf { it.isNotBlank() }, url, username, password, notes).all { it == null }) {
            ImportNormalizer.incrementSkip(skipped, ImportSkipReason.EMPTY_ENTRY)
            return null
        }
        if (password == null && (username != null || url != null)) {
            ImportNormalizer.incrementWarning(warnings, ImportWarningReason.NO_PASSWORD_LOGIN)
        }
        val title = ImportNormalizer.resolveTitle(rawName, url, username, warnings)
        return ImportCandidate(
            type = VaultEntryType.LOGIN,
            title = title,
            payload = LoginPayload(
                username = username,
                password = password,
                urls = listOfNotNull(url),
                notes = notes,
                passwordChangedAt = null,
            ),
            originFormat = ImportFormat.CHROME_CSV,
        )
    }

    fun parseFirefoxTable(table: CsvTable): ParserOutcome {
        val idx = table.normalizedHeaders.withIndex().associate { it.value to it.index }
        if ("url" !in idx && "username" !in idx && "password" !in idx) {
            return ParserOutcome.Failure(ImportError.UNSUPPORTED_FORMAT)
        }
        val warnings = mutableMapOf<ImportWarningReason, Int>()
        val skipped = mutableMapOf<ImportSkipReason, Int>()
        if (table.raggedRowCount > 0) {
            ImportNormalizer.incrementWarning(warnings, ImportWarningReason.RAGGED_CSV_ROW, table.raggedRowCount)
        }

        val entries = table.rows.mapNotNull { row ->
            parseFirefoxRow(row, idx, warnings, skipped)
                ?.let { ImportNormalizer.sanitizeCandidate(it, warnings, skipped) }
        }

        return ParserOutcome.Success(
            ParseResult(
                format = ImportFormat.FIREFOX_CSV,
                entries = entries,
                warnings = ImportNormalizer.toWarningList(warnings),
                skippedCounts = skipped,
            ),
        )
    }

    private fun parseFirefoxRow(
        row: List<String>,
        idx: Map<String, Int>,
        warnings: MutableMap<ImportWarningReason, Int>,
        skipped: MutableMap<ImportSkipReason, Int>,
    ): ImportCandidate? {
        val url = ImportNormalizer.normalizeOptionalText(row.cell(idx["url"]), ImportLimits.MAX_URL_CHARS, warnings)
        val username = ImportNormalizer.normalizeOptionalText(
            row.cell(idx["username"]),
            ImportLimits.MAX_SHORT_TEXT_CHARS,
            warnings,
        )
        val password = ImportNormalizer.normalizeOptionalText(
            row.cell(idx["password"]),
            ImportLimits.MAX_PASSWORD_CHARS,
            warnings,
        )
        val realm = row.cell(idx["httprealm"]).trim()
        val actionOrigin = row.cell(idx["formactionorigin"]).trim()
        val passwordChangedAt = ImportNormalizer.parseValidEpochMillis(row.cell(idx["timepasswordchanged"]))
        val createdAt = ImportNormalizer.parseValidEpochMillis(row.cell(idx["timecreated"]))

        if (url == null && username == null && password == null) {
            ImportNormalizer.incrementSkip(skipped, ImportSkipReason.EMPTY_ENTRY)
            return null
        }
        if (password == null && (username != null || url != null)) {
            ImportNormalizer.incrementWarning(warnings, ImportWarningReason.NO_PASSWORD_LOGIN)
        }
        val titleHint = realm.ifBlank { actionOrigin.ifBlank { null } }
        val title = ImportNormalizer.resolveTitle(null, url ?: titleHint, username, warnings)
        return ImportCandidate(
            type = VaultEntryType.LOGIN,
            title = title,
            payload = LoginPayload(
                username = username,
                password = password,
                urls = listOfNotNull(url),
                passwordChangedAt = passwordChangedAt,
            ),
            sourceCreatedAt = createdAt,
            originFormat = ImportFormat.FIREFOX_CSV,
        )
    }
}

/**
 * Column mapper applying transient user-selected mappings over arbitrary CSV exports.
 */
class GenericCsvMapper(
    private val totpEngine: TotpEngine,
) {
    fun buildMaskedSampleRows(
        table: CsvTable,
        mapping: GenericCsvMapping,
        maxRows: Int = 5,
    ): List<List<String>> {
        return table.rows.take(maxRows).map { row ->
            table.normalizedHeaders.indices.map { colIdx ->
                val raw = row.cell(colIdx)
                val target = mapping.columnToTarget[colIdx]
                if (target == GenericFieldTarget.PASSWORD && raw.isNotEmpty()) {
                    MASKED_PASSWORD
                } else {
                    raw
                }
            }
        }
    }

    fun suggestInitialMapping(normalizedHeaders: List<String>): GenericCsvMapping {
        val map = LinkedHashMap<Int, GenericFieldTarget>()
        normalizedHeaders.forEachIndexed { idx, col ->
            val target = when {
                col in setOf("title", "name", "service", "account") -> GenericFieldTarget.TITLE
                col in setOf("username", "user", "login", "email", "login_username") -> GenericFieldTarget.USERNAME
                col in setOf("password", "pass", "login_password") -> GenericFieldTarget.PASSWORD
                col in setOf("url", "uri", "website", "login_uri") -> GenericFieldTarget.URL
                col in setOf("notes", "note", "comment", "extra") -> GenericFieldTarget.NOTES
                col in setOf("totp", "otp", "2fa", "login_totp") -> GenericFieldTarget.TOTP
                col in setOf("folder", "group", "category") -> GenericFieldTarget.FOLDER
                col == "type" -> GenericFieldTarget.TYPE
                else -> GenericFieldTarget.IGNORE
            }
            if (target != GenericFieldTarget.IGNORE && target !in map.values) {
                map[idx] = target
            }
        }
        return GenericCsvMapping(map)
    }

    @Suppress("CyclomaticComplexMethod")
    fun mapTable(
        table: CsvTable,
        mapping: GenericCsvMapping,
        importTotp: Boolean = true,
    ): ParserOutcome {
        val warnings = mutableMapOf<ImportWarningReason, Int>()
        val skipped = mutableMapOf<ImportSkipReason, Int>()
        if (table.raggedRowCount > 0) {
            ImportNormalizer.incrementWarning(warnings, ImportWarningReason.RAGGED_CSV_ROW, table.raggedRowCount)
        }

        val entries = ArrayList<ImportCandidate>(table.rows.size)
        for (row in table.rows) {
            val acc = RowAccumulator()
            for ((colIdx, target) in mapping.columnToTarget) {
                val cell = row.getOrNull(colIdx)?.trim().orEmpty()
                if (cell.isEmpty()) continue
                acc.add(target, cell)
            }

            val candidate = buildMappedCandidate(acc, importTotp, warnings, skipped) ?: continue
            ImportNormalizer.sanitizeCandidate(candidate, warnings, skipped)?.let { entries.add(it) }
        }

        return ParserOutcome.Success(
            ParseResult(
                format = ImportFormat.GENERIC_CSV,
                entries = entries,
                warnings = ImportNormalizer.toWarningList(warnings),
                skippedCounts = skipped,
            ),
        )
    }

    private class RowAccumulator {
        private val firstValues = EnumMap<GenericFieldTarget, String>(GenericFieldTarget::class.java)
        val urls = mutableListOf<String>()
        val notes = mutableListOf<String>()

        val title: String? get() = firstValues[GenericFieldTarget.TITLE]
        val username: String? get() = firstValues[GenericFieldTarget.USERNAME]
        val password: String? get() = firstValues[GenericFieldTarget.PASSWORD]
        val totp: String? get() = firstValues[GenericFieldTarget.TOTP]
        val folder: String? get() = firstValues[GenericFieldTarget.FOLDER]
        val typeRaw: String? get() = firstValues[GenericFieldTarget.TYPE]

        fun add(target: GenericFieldTarget, value: String) {
            when (target) {
                GenericFieldTarget.IGNORE -> Unit
                GenericFieldTarget.URL -> urls.add(value)
                GenericFieldTarget.NOTES -> notes.add(value)
                else -> firstValues.putIfAbsent(target, value)
            }
        }
    }

    @Suppress("ReturnCount")
    private fun buildMappedCandidate(
        acc: RowAccumulator,
        importTotp: Boolean,
        warnings: MutableMap<ImportWarningReason, Int>,
        skipped: MutableMap<ImportSkipReason, Int>,
    ): ImportCandidate? {
        val folderName = ImportNormalizer.normalizeFolderName(acc.folder, warnings)
        val combinedNotes = acc.notes.joinToString("\n").trim().takeIf { it.isNotEmpty() }
            ?.let { ImportNormalizer.capLength(it, ImportLimits.MAX_TEXT_CHARS, warnings) }
        val normalizedType = acc.typeRaw?.trim()?.lowercase(Locale.ROOT)
        if (normalizedType in setOf("note", "secure note", "secure_note")) {
            return buildMappedNote(acc, combinedNotes, folderName, warnings, skipped)
        }

        val username = ImportNormalizer.normalizeOptionalText(acc.username, ImportLimits.MAX_SHORT_TEXT_CHARS, warnings)
        val password = ImportNormalizer.normalizeOptionalText(acc.password, ImportLimits.MAX_PASSWORD_CHARS, warnings)
        val urls = acc.urls.map { ImportNormalizer.capLength(it, ImportLimits.MAX_URL_CHARS, warnings) }
        val (totpSecret, totpConfig, totpIssuer) = if (importTotp) {
            ImportNormalizer.parseTotpField(acc.totp, totpEngine, warnings)
        } else {
            Triple(null, null, null)
        }

        val hasAny = listOfNotNull(acc.title?.takeIf { it.isNotBlank() }, username, password, combinedNotes, totpSecret)
            .isNotEmpty() || urls.isNotEmpty()
        if (!hasAny) {
            ImportNormalizer.incrementSkip(skipped, ImportSkipReason.EMPTY_ENTRY)
            return null
        }
        if (password == null && (username != null || urls.isNotEmpty())) {
            ImportNormalizer.incrementWarning(warnings, ImportWarningReason.NO_PASSWORD_LOGIN)
        }

        return ImportCandidate(
            type = VaultEntryType.LOGIN,
            title = ImportNormalizer.resolveTitle(acc.title, urls.firstOrNull(), username, warnings),
            payload = LoginPayload(
                username = username,
                password = password,
                urls = urls,
                notes = combinedNotes,
                totpSecret = totpSecret,
                totpConfig = totpConfig,
                totpIssuer = totpIssuer,
                passwordChangedAt = null,
            ),
            folderName = folderName,
            originFormat = ImportFormat.GENERIC_CSV,
        )
    }

    private fun buildMappedNote(
        acc: RowAccumulator,
        combinedNotes: String?,
        folderName: String?,
        warnings: MutableMap<ImportWarningReason, Int>,
        skipped: MutableMap<ImportSkipReason, Int>,
    ): ImportCandidate? {
        val body = listOfNotNull(combinedNotes, acc.password).joinToString("\n").trim()
        if (acc.title.isNullOrBlank() && body.isEmpty()) {
            ImportNormalizer.incrementSkip(skipped, ImportSkipReason.EMPTY_ENTRY)
            return null
        }
        return ImportCandidate(
            type = VaultEntryType.SECURE_NOTE,
            title = ImportNormalizer.resolveTitle(acc.title, null, null, warnings, "Secure Note"),
            payload = SecureNotePayload(
                body = ImportNormalizer.capLength(body, ImportLimits.MAX_TEXT_CHARS, warnings),
            ),
            folderName = folderName,
            originFormat = ImportFormat.GENERIC_CSV,
        )
    }

    companion object {
        const val MASKED_PASSWORD = "••••••••"
    }
}

private fun List<String>.cell(index: Int?): String =
    if (index != null && index in indices) this[index].trim() else ""

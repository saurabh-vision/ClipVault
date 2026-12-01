package com.clipvault.app.features.importer

import android.util.Xml
import com.clipvault.app.features.totp.TotpEngine
import com.clipvault.app.features.vault.CustomField
import com.clipvault.app.features.vault.LoginPayload
import com.clipvault.app.features.vault.VaultEntryType
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import java.io.IOException
import java.io.InputStream
import java.nio.charset.CharacterCodingException
import java.time.Instant

/**
 * Streaming, XXE-hardened KeePass 2.x XML parser using [XmlPullParser.nextToken].
 *
 * Security controls:
 * - Disables DOCDECL processing where supported and aborts immediately on any DOCDECL token.
 * - Rejects custom XML entity references to block billion-laughs and external entity attacks.
 * - Enforces byte-size, XML element depth, and entry-count bounds.
 */
@Suppress("TooManyFunctions")
class KeePassXmlParser(
    private val totpEngine: TotpEngine,
    private val parserFactory: () -> XmlPullParser = { Xml.newPullParser() },
) {

    @Suppress("TooGenericExceptionCaught")
    fun parse(
        inputStream: InputStream,
        includeRecycleBin: Boolean = false,
    ): ParserOutcome {
        return try {
            CsvParser.openStrictUtf8Reader(inputStream, ImportLimits.MAX_FILE_BYTES).use { reader ->
                val parser = parserFactory().apply {
                    runCatching { setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false) }
                    runCatching { setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false) }
                    setInput(reader)
                }
                parseDocument(parser, includeRecycleBin)
            }
        } catch (e: ImportStreamLimitException) {
            ParserOutcome.Failure(e.error)
        } catch (_: CharacterCodingException) {
            ParserOutcome.Failure(ImportError.INVALID_ENCODING)
        } catch (_: XmlPullParserException) {
            ParserOutcome.Failure(ImportError.MALFORMED)
        } catch (_: IOException) {
            ParserOutcome.Failure(ImportError.MALFORMED)
        } catch (_: RuntimeException) {
            ParserOutcome.Failure(ImportError.MALFORMED)
        }
    }

    private fun parseDocument(
        parser: XmlPullParser,
        includeRecycleBin: Boolean,
    ): ParserOutcome {
        val state = XmlParseState(includeRecycleBin = includeRecycleBin)
        val tracker = XmlDocTracker()

        var token = parser.nextToken()
        while (token != XmlPullParser.END_DOCUMENT) {
            val err = handleXmlToken(parser, token, state, tracker)
            if (err != null) return ParserOutcome.Failure(err)
            token = parser.nextToken()
        }

        if (!tracker.rootValidated) {
            return ParserOutcome.Failure(ImportError.EMPTY)
        }

        return ParserOutcome.Success(
            ParseResult(
                format = ImportFormat.KEEPASS_XML,
                entries = state.candidates,
                warnings = ImportNormalizer.toWarningList(state.warnings),
                skippedCounts = state.skipped.filterValues { it > 0 },
            ),
        )
    }

    private fun handleXmlToken(
        parser: XmlPullParser,
        token: Int,
        state: XmlParseState,
        tracker: XmlDocTracker,
    ): ImportError? {
        return when (token) {
            XmlPullParser.DOCDECL -> ImportError.MALFORMED
            XmlPullParser.ENTITY_REF -> {
                val entity = decodeSafePredefinedEntity(parser.name) ?: return ImportError.MALFORMED
                state.appendText(entity)
                null
            }
            XmlPullParser.TEXT, XmlPullParser.CDSECT -> {
                state.appendText(parser.text.orEmpty())
                null
            }
            XmlPullParser.START_TAG -> onXmlStartTag(parser, state, tracker)
            XmlPullParser.END_TAG -> {
                state.onEndTag(parser.name.orEmpty(), tracker.depth)
                tracker.depth--
                null
            }
            else -> null
        }
    }

    private fun onXmlStartTag(
        parser: XmlPullParser,
        state: XmlParseState,
        tracker: XmlDocTracker,
    ): ImportError? {
        tracker.depth++
        if (tracker.depth > ImportLimits.MAX_XML_DEPTH) return ImportError.MALFORMED
        val tagName = parser.name.orEmpty()
        if (!tracker.rootValidated) {
            if (tagName != TAG_KEEPASS_FILE) return ImportError.UNSUPPORTED_FORMAT
            tracker.rootValidated = true
        }
        return state.onStartTag(parser, tagName, tracker.depth)
    }

    private class XmlDocTracker {
        var depth = 0
        var rootValidated = false
    }

    private fun decodeSafePredefinedEntity(name: String?): String? {
        if (name.isNullOrEmpty()) return null
        return when (name) {
            "amp" -> "&"
            "lt" -> "<"
            "gt" -> ">"
            "quot" -> "\""
            "apos" -> "'"
            else -> decodeNumericEntity(name)
        }
    }

    private fun decodeNumericEntity(name: String): String? {
        if (!name.startsWith("#")) return null
        val codePoint = if (name.startsWith("#x", ignoreCase = true)) {
            name.substring(2).toIntOrNull(HEX_RADIX)
        } else {
            name.substring(1).toIntOrNull()
        } ?: return null
        if (!Character.isValidCodePoint(codePoint)) return null
        return String(Character.toChars(codePoint))
    }

    private inner class XmlParseState(
        private val includeRecycleBin: Boolean,
    ) {
        val candidates = mutableListOf<ImportCandidate>()
        val warnings = mutableMapOf<ImportWarningReason, Int>()
        val skipped = mutableMapOf<ImportSkipReason, Int>()

        private val groupStack = ArrayDeque<GroupFrame>()
        private val textBuffer = StringBuilder()

        private var inMeta = false
        private var metaTag: String? = null
        private var recycleBinUuid: String? = null

        private var ignoredSubtreeDepth: Int? = null
        private var activeEntry: EntryAccumulator? = null
        private var currentEntryTimesTag: String? = null
        private var currentStringKey: String? = null
        private var currentStringValue: String? = null
        private var currentStringProtected = false
        private var activeStringTag: String? = null
        private var entryCount = 0

        fun appendText(text: String) {
            if (ignoredSubtreeDepth != null) return
            if (shouldBufferText()) {
                if (textBuffer.length < ImportLimits.MAX_FIELD_BYTES) {
                    val remaining = ImportLimits.MAX_FIELD_BYTES - textBuffer.length
                    textBuffer.append(if (text.length <= remaining) text else text.take(remaining))
                }
            }
        }

        private fun shouldBufferText(): Boolean {
            val topGroup = groupStack.lastOrNull()
            val readingGroupMeta = topGroup != null && activeEntry == null && topGroup.pendingTag != null
            return (inMeta && metaTag != null) ||
                readingGroupMeta ||
                activeStringTag != null ||
                currentEntryTimesTag != null
        }

        @Suppress("ReturnCount")
        fun onStartTag(
            parser: XmlPullParser,
            tagName: String,
            depth: Int,
        ): ImportError? {
            if (ignoredSubtreeDepth != null) return null
            textBuffer.setLength(0)

            if (isIgnoredContainerTag(tagName)) {
                ignoredSubtreeDepth = depth
                return null
            }
            if (handleMetaStartTag(tagName)) return null
            return handleGroupOrEntryStartTag(parser, tagName, depth)
        }

        private fun isIgnoredContainerTag(tagName: String): Boolean =
            tagName == TAG_HISTORY || tagName == TAG_BINARY || tagName == TAG_MEMORY_PROTECTION

        private fun handleMetaStartTag(tagName: String): Boolean {
            if (tagName == TAG_META && activeEntry == null && groupStack.isEmpty()) {
                inMeta = true
                return true
            }
            if (!inMeta) return false
            if (tagName == TAG_RECYCLE_BIN_UUID) {
                metaTag = tagName
            }
            return true
        }

        @Suppress("ReturnCount")
        private fun handleGroupOrEntryStartTag(
            parser: XmlPullParser,
            tagName: String,
            depth: Int,
        ): ImportError? {
            if (tagName == TAG_GROUP && activeEntry == null) {
                val parentRecycle = groupStack.lastOrNull()?.isRecycleBin == true
                groupStack.addLast(GroupFrame(depth = depth, isRecycleBin = parentRecycle))
                return null
            }
            val topGroup = groupStack.lastOrNull()
            if (topGroup != null && activeEntry == null && depth == topGroup.depth + 1) {
                if (tagName == TAG_NAME || tagName == TAG_UUID) topGroup.pendingTag = tagName
                if (tagName == TAG_ENTRY) return startEntry()
                return null
            }
            if (activeEntry == null && tagName == TAG_ENTRY) return startEntry()
            activeEntry?.let { handleEntryStartTag(parser, tagName, it) }
            return null
        }

        private fun startEntry(): ImportError? {
            entryCount++
            if (entryCount > ImportLimits.MAX_DATA_ROWS) {
                return ImportError.TOO_MANY_ENTRIES
            }
            activeEntry = EntryAccumulator()
            return null
        }

        private fun handleEntryStartTag(
            parser: XmlPullParser,
            tagName: String,
            entry: EntryAccumulator,
        ) {
            when (tagName) {
                TAG_STRING -> {
                    currentStringKey = null
                    currentStringValue = null
                    currentStringProtected = false
                }
                TAG_KEY -> activeStringTag = TAG_KEY
                TAG_VALUE -> {
                    activeStringTag = TAG_VALUE
                    val protectedAttr = parser.getAttributeValue(null, ATTR_PROTECTED)
                    currentStringProtected = protectedAttr.equals("True", ignoreCase = true) ||
                        protectedAttr == "1"
                }
                TAG_CREATION_TIME, TAG_LAST_MODIFICATION_TIME -> currentEntryTimesTag = tagName
            }
            entry.seenAnyTag = true
        }

        fun onEndTag(
            tagName: String,
            depth: Int,
        ) {
            val ignoredAt = ignoredSubtreeDepth
            if (ignoredAt != null) {
                if (depth == ignoredAt) ignoredSubtreeDepth = null
                return
            }
            if (inMeta) {
                onMetaEndTag(tagName)
                textBuffer.setLength(0)
                return
            }
            val entry = activeEntry
            if (entry != null) {
                onEntryEndTag(tagName, entry)
                textBuffer.setLength(0)
                return
            }
            onGroupEndTag(tagName, depth)
            textBuffer.setLength(0)
        }

        private fun onMetaEndTag(tagName: String) {
            if (tagName == TAG_META) {
                inMeta = false
                metaTag = null
            } else if (tagName == metaTag) {
                if (tagName == TAG_RECYCLE_BIN_UUID) {
                    recycleBinUuid = textBuffer.toString().trim().takeIf { it.isNotEmpty() }
                }
                metaTag = null
            }
        }

        private fun onGroupEndTag(tagName: String, depth: Int) {
            val topGroup = groupStack.lastOrNull() ?: return
            if (tagName == TAG_GROUP && depth == topGroup.depth) {
                groupStack.removeLast()
                return
            }
            if (tagName != topGroup.pendingTag || depth != topGroup.depth + 1) return
            val value = textBuffer.toString().trim()
            if (tagName == TAG_NAME) {
                topGroup.name = value.takeIf { it.isNotEmpty() }
                if (value.equals(RECYCLE_BIN_NAME, ignoreCase = true)) topGroup.isRecycleBin = true
            } else if (tagName == TAG_UUID) {
                topGroup.uuid = value.takeIf { it.isNotEmpty() }
                if (recycleBinUuid != null && value == recycleBinUuid) topGroup.isRecycleBin = true
            }
            topGroup.pendingTag = null
        }

        private fun onEntryEndTag(
            tagName: String,
            entry: EntryAccumulator,
        ) {
            when (tagName) {
                TAG_KEY -> {
                    if (activeStringTag == TAG_KEY) {
                        currentStringKey = textBuffer.toString().trim()
                        activeStringTag = null
                    }
                }
                TAG_VALUE -> {
                    if (activeStringTag == TAG_VALUE) {
                        currentStringValue = textBuffer.toString()
                        activeStringTag = null
                    }
                }
                TAG_STRING -> {
                    val key = currentStringKey
                    val value = currentStringValue.orEmpty()
                    if (!key.isNullOrEmpty()) {
                        entry.addField(key, value, currentStringProtected)
                    }
                    currentStringKey = null
                    currentStringValue = null
                    currentStringProtected = false
                }
                TAG_CREATION_TIME -> {
                    if (currentEntryTimesTag == TAG_CREATION_TIME) {
                        entry.createdAt = parseIsoTimestamp(textBuffer.toString())
                        currentEntryTimesTag = null
                    }
                }
                TAG_LAST_MODIFICATION_TIME -> {
                    if (currentEntryTimesTag == TAG_LAST_MODIFICATION_TIME) {
                        entry.updatedAt = parseIsoTimestamp(textBuffer.toString())
                        currentEntryTimesTag = null
                    }
                }
                TAG_ENTRY -> {
                    finalizeEntry(entry)
                    activeEntry = null
                }
            }
        }

        private fun finalizeEntry(entry: EntryAccumulator) {
            val currentGroup = groupStack.lastOrNull()
            if (currentGroup?.isRecycleBin == true && !includeRecycleBin) {
                ImportNormalizer.incrementWarning(warnings, ImportWarningReason.RECYCLE_BIN_SKIPPED)
                return
            }

            if (entry.isBlank()) {
                ImportNormalizer.incrementSkip(skipped, ImportSkipReason.EMPTY_ENTRY)
                return
            }

            val rawGroupName = currentGroup?.name?.takeUnless {
                groupStack.size == 1 && it.equals("Root", ignoreCase = true)
            }
            val folderName = ImportNormalizer.normalizeFolderName(rawGroupName, warnings)
            val rawUrls = entry.url?.trim()?.takeIf { it.isNotEmpty() }
                ?.let { listOf(ImportNormalizer.capLength(it, ImportLimits.MAX_URL_CHARS, warnings)) }
                ?: emptyList()
            val (urls, linkedApps) = ImportNormalizer.partitionUrlsAndLinkedApps(rawUrls)
            val title = ImportNormalizer.resolveTitle(
                rawTitle = entry.title,
                firstUrl = urls.firstOrNull(),
                username = entry.username,
                warnings = warnings,
            )
            val username = ImportNormalizer.normalizeOptionalText(
                entry.username,
                ImportLimits.MAX_SHORT_TEXT_CHARS,
                warnings,
            )
            val password = entry.password
                ?.takeIf { it.isNotEmpty() }
                ?.let { ImportNormalizer.capLength(it, ImportLimits.MAX_PASSWORD_CHARS, warnings) }
            val notes = ImportNormalizer.normalizeOptionalText(entry.notes, ImportLimits.MAX_TEXT_CHARS, warnings)
            val (totpSecret, totpConfig, totpIssuer) =
                ImportNormalizer.parseTotpField(entry.totpRaw, totpEngine, warnings)

            if (password == null) {
                ImportNormalizer.incrementWarning(warnings, ImportWarningReason.NO_PASSWORD_LOGIN)
            }

            val customFields = entry.customFields.take(ImportLimits.MAX_CUSTOM_FIELDS_PER_ENTRY).map { cf ->
                CustomField(
                    label = ImportNormalizer.capLength(cf.label, 200, warnings),
                    value = ImportNormalizer.capLength(cf.value, ImportLimits.MAX_SHORT_TEXT_CHARS, warnings),
                    isHidden = cf.isHidden,
                )
            }
            if (entry.customFields.size > ImportLimits.MAX_CUSTOM_FIELDS_PER_ENTRY) {
                ImportNormalizer.incrementWarning(warnings, ImportWarningReason.TRUNCATED_FIELD)
            }

            val candidate = ImportCandidate(
                type = VaultEntryType.LOGIN,
                title = title,
                payload = LoginPayload(
                    username = username,
                    password = password,
                    urls = urls,
                    linkedApps = linkedApps,
                    notes = notes,
                    customFields = customFields,
                    totpSecret = totpSecret,
                    totpConfig = totpConfig,
                    totpIssuer = totpIssuer,
                ),
                folderName = folderName,
                sourceCreatedAt = entry.createdAt,
                sourceUpdatedAt = entry.updatedAt,
                originFormat = ImportFormat.KEEPASS_XML,
            )
            ImportNormalizer.sanitizeCandidate(candidate, warnings, skipped)?.let(candidates::add)
        }
    }

    private fun parseIsoTimestamp(raw: String): Long? {
        val trimmed = raw.trim().takeIf { it.isNotEmpty() } ?: return null
        return try {
            val epochMs = Instant.parse(trimmed).toEpochMilli()
            epochMs.takeIf { it in ImportLimits.MIN_VALID_EPOCH_MS..ImportLimits.MAX_VALID_EPOCH_MS }
        } catch (_: Exception) {
            null
        }
    }

    private class GroupFrame(
        val depth: Int,
        var isRecycleBin: Boolean,
        var name: String? = null,
        var uuid: String? = null,
        var pendingTag: String? = null,
    )

    private class EntryAccumulator {
        var title: String? = null
        var username: String? = null
        var password: String? = null
        var url: String? = null
        var notes: String? = null
        var totpRaw: String? = null
        var createdAt: Long? = null
        var updatedAt: Long? = null
        var seenAnyTag = false
        val customFields = mutableListOf<CustomField>()

        fun addField(key: String, value: String, isProtected: Boolean) {
            when (key.lowercase()) {
                "title" -> title = value
                "username" -> username = value
                "password" -> password = value
                "url" -> url = value
                "notes" -> notes = value
                "otp", "totp", "totp seed" -> totpRaw = value
                else -> {
                    if (value.isNotEmpty()) {
                        customFields.add(CustomField(label = key, value = value, isHidden = isProtected))
                    }
                }
            }
        }

        fun isBlank(): Boolean =
            title.isNullOrBlank() &&
                username.isNullOrBlank() &&
                password.isNullOrEmpty() &&
                url.isNullOrBlank() &&
                notes.isNullOrBlank() &&
                totpRaw.isNullOrBlank() &&
                customFields.isEmpty()
    }

    companion object {
        private const val TAG_KEEPASS_FILE = "KeePassFile"
        private const val TAG_META = "Meta"
        private const val TAG_RECYCLE_BIN_UUID = "RecycleBinUUID"
        private const val TAG_MEMORY_PROTECTION = "MemoryProtection"
        private const val TAG_GROUP = "Group"
        private const val TAG_NAME = "Name"
        private const val TAG_UUID = "UUID"
        private const val TAG_ENTRY = "Entry"
        private const val TAG_HISTORY = "History"
        private const val TAG_BINARY = "Binary"
        private const val TAG_STRING = "String"
        private const val TAG_KEY = "Key"
        private const val TAG_VALUE = "Value"
        private const val TAG_CREATION_TIME = "CreationTime"
        private const val TAG_LAST_MODIFICATION_TIME = "LastModificationTime"
        private const val ATTR_PROTECTED = "Protected"
        private const val RECYCLE_BIN_NAME = "Recycle Bin"
        private const val HEX_RADIX = 16
    }
}

/**
 * Parser for KeePassXC CSV exports:
 * `Group,Title,Username,Password,URL,Notes,TOTP,Icon,Last Modified,Created`.
 */
class KeePassXcCsvParser(
    private val totpEngine: TotpEngine,
) {

    fun parse(
        inputStream: InputStream,
        includeRecycleBin: Boolean = false,
    ): ParserOutcome {
        return when (val csv = CsvParser.parseStream(inputStream)) {
            is CsvParseOutcome.Failure -> ParserOutcome.Failure(csv.error)
            is CsvParseOutcome.Success -> parseTable(csv.table, includeRecycleBin)
        }
    }

    fun parseTable(
        table: CsvTable,
        includeRecycleBin: Boolean = false,
    ): ParserOutcome {
        val headers = table.normalizedHeaders
        val idx = REQUIRED_COLUMNS.plus(OPTIONAL_COLUMNS).associateWith { headers.indexOf(it) }
        if (REQUIRED_COLUMNS.any { (idx[it] ?: -1) < 0 }) {
            return ParserOutcome.Failure(ImportError.UNSUPPORTED_FORMAT)
        }

        val candidates = mutableListOf<ImportCandidate>()
        val warnings = mutableMapOf<ImportWarningReason, Int>()
        val skipped = mutableMapOf<ImportSkipReason, Int>()
        if (table.raggedRowCount > 0) {
            ImportNormalizer.incrementWarning(warnings, ImportWarningReason.RAGGED_CSV_ROW, table.raggedRowCount)
        }

        for (row in table.rows) {
            val candidate = parseCsvRow(row, idx, includeRecycleBin, warnings, skipped)
            if (candidate != null) {
                ImportNormalizer.sanitizeCandidate(candidate, warnings, skipped)?.let(candidates::add)
            }
        }

        return ParserOutcome.Success(
            ParseResult(
                format = ImportFormat.KEEPASSXC_CSV,
                entries = candidates,
                warnings = ImportNormalizer.toWarningList(warnings),
                skippedCounts = skipped.filterValues { it > 0 },
            ),
        )
    }

    private fun List<String>.col(idx: Map<String, Int>, key: String): String? =
        idx[key]?.let { getOrNull(it) }

    private fun parseCsvRow(
        row: List<String>,
        idx: Map<String, Int>,
        includeRecycleBin: Boolean,
        warnings: MutableMap<ImportWarningReason, Int>,
        skipped: MutableMap<ImportSkipReason, Int>,
    ): ImportCandidate? {
        val rawGroup = row.col(idx, "group")?.trim().orEmpty()
        if (!includeRecycleBin && isRecycleBinPath(rawGroup)) {
            ImportNormalizer.incrementWarning(warnings, ImportWarningReason.RECYCLE_BIN_SKIPPED)
            return null
        }

        val titleRaw = row.col(idx, "title")?.trim()
        val usernameRaw = row.col(idx, "username")?.trim()
        val passwordRaw = row.col(idx, "password").orEmpty()
        val urlRaw = row.col(idx, "url")?.trim()
        val notesRaw = row.col(idx, "notes")
        val totpRaw = row.col(idx, "totp")

        if (listOf(titleRaw, usernameRaw, passwordRaw, urlRaw, notesRaw, totpRaw).all { it.isNullOrBlank() }) {
            ImportNormalizer.incrementSkip(skipped, ImportSkipReason.EMPTY_ENTRY)
            return null
        }

        val folderName = ImportNormalizer.normalizeFolderName(stripRootPrefix(rawGroup), warnings)
        val rawUrls = urlRaw?.takeIf { it.isNotEmpty() }
            ?.let { listOf(ImportNormalizer.capLength(it, ImportLimits.MAX_URL_CHARS, warnings)) }
            ?: emptyList()
        val (urls, linkedApps) = ImportNormalizer.partitionUrlsAndLinkedApps(rawUrls)
        val title = ImportNormalizer.resolveTitle(titleRaw, urls.firstOrNull(), usernameRaw, warnings)
        val username = ImportNormalizer.normalizeOptionalText(
            usernameRaw,
            ImportLimits.MAX_SHORT_TEXT_CHARS,
            warnings,
        )
        val password = passwordRaw.takeIf { it.isNotEmpty() }
            ?.let { ImportNormalizer.capLength(it, ImportLimits.MAX_PASSWORD_CHARS, warnings) }
        if (password == null) {
            ImportNormalizer.incrementWarning(warnings, ImportWarningReason.NO_PASSWORD_LOGIN)
        }
        val notes = ImportNormalizer.normalizeOptionalText(notesRaw, ImportLimits.MAX_TEXT_CHARS, warnings)
        val (totpSecret, totpConfig, totpIssuer) = ImportNormalizer.parseTotpField(totpRaw, totpEngine, warnings)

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
            ),
            folderName = folderName,
            originFormat = ImportFormat.KEEPASSXC_CSV,
        )
    }

    private companion object {
        val REQUIRED_COLUMNS = listOf("group", "title", "username", "password")
        val OPTIONAL_COLUMNS = listOf("url", "notes", "totp")
    }

    private fun isRecycleBinPath(rawGroup: String): Boolean {
        if (rawGroup.isEmpty()) return false
        return rawGroup.split('/')
            .any { segment -> segment.trim().equals("Recycle Bin", ignoreCase = true) }
    }

    private fun stripRootPrefix(rawGroup: String): String? {
        val trimmed = rawGroup.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.equals("Root", ignoreCase = true)) return null
        return if (trimmed.startsWith("Root/", ignoreCase = true)) {
            trimmed.substring(5).trim().takeIf { it.isNotEmpty() }
        } else {
            trimmed
        }
    }
}

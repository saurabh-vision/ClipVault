package com.clipvault.app.features.importer

import com.clipvault.app.features.totp.Base32Codec
import com.clipvault.app.features.totp.TotpAlgorithm
import com.clipvault.app.features.totp.TotpConfig
import com.clipvault.app.features.totp.TotpConstants
import com.clipvault.app.features.totp.validateSecretByteLength
import com.clipvault.app.features.vault.LoginPayload
import com.clipvault.app.features.vault.VaultEntryType
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.util.Arrays

/**
 * Pure-Kotlin parser for Google Authenticator `otpauth-migration://offline?data=...` exports.
 *
 * Implements a bounded, non-recursive RFC 4648 Base64 decoder (both standard and URL-safe,
 * padded or unpadded) and a bounded protobuf wire reader with zero third-party protobuf
 * dependencies. Secret byte arrays are zeroed immediately after Base32 encoding.
 */
@Suppress("TooManyFunctions")
object GoogleMigrationParser {

    private const val SCHEME_MIGRATION = "otpauth-migration://offline"
    private const val WIRE_VARINT = 0
    private const val WIRE_64BIT = 1
    private const val WIRE_LENGTH_DELIMITED = 2
    private const val WIRE_32BIT = 5
    private const val MAX_VARINT_BYTES = 10
    private const val TAG_WIRE_MASK = 0x07
    private const val TAG_FIELD_SHIFT = 3
    private const val MAX_BATCH_SIZE_TRACKED = 1_000

    private val BASE64_DECODE = IntArray(256) { -1 }.apply {
        for (i in 0..25) {
            this['A'.code + i] = i
            this['a'.code + i] = 26 + i
        }
        for (i in 0..9) {
            this['0'.code + i] = 52 + i
        }
        this['+'.code] = 62
        this['-'.code] = 62
        this['/'.code] = 63
        this['_'.code] = 63
    }

    fun parseStream(inputStream: InputStream): ParserOutcome {
        val (text, err) = CsvParser.readStrictUtf8Text(inputStream, ImportLimits.MAX_FILE_BYTES)
        if (err != null) return ParserOutcome.Failure(err)
        return parseText(text.orEmpty())
    }

    fun parseText(rawText: String): ParserOutcome {
        val lines = rawText.removePrefix("\uFEFF")
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toList()
        if (lines.isEmpty()) return ParserOutcome.Failure(ImportError.EMPTY)

        val acc = MigrationAccumulator()
        for (line in lines) {
            val earlyError = processMigrationLine(line, lines.size, acc)
            if (earlyError != null) return ParserOutcome.Failure(earlyError)
            if (acc.candidates.size > ImportLimits.MAX_DATA_ROWS) {
                return ParserOutcome.Failure(ImportError.TOO_MANY_ENTRIES)
            }
        }
        if (acc.validUriCount == 0) return ParserOutcome.Failure(ImportError.MALFORMED)

        val missingNotices = buildMissingBatchNotices(acc.batches, acc.warnings)
        return ParserOutcome.Success(
            ParseResult(
                format = ImportFormat.GOOGLE_MIGRATION,
                entries = acc.candidates,
                warnings = ImportNormalizer.toWarningList(acc.warnings),
                skippedCounts = acc.skipped.filterValues { it > 0 },
                missingBatchNotices = missingNotices,
            ),
        )
    }

    private fun processMigrationLine(
        line: String,
        totalLines: Int,
        acc: MigrationAccumulator,
    ): ImportError? {
        if (line.length > ImportLimits.MAX_MIGRATION_URI_CHARS) return ImportError.TOO_LARGE

        val dataParam = extractDataParam(line)
        if (dataParam == null) {
            if (totalLines == 1) {
                return if (line.startsWith(SCHEME_MIGRATION, ignoreCase = true)) {
                    ImportError.MALFORMED
                } else {
                    ImportError.UNSUPPORTED_FORMAT
                }
            }
            ImportNormalizer.incrementSkip(acc.skipped, ImportSkipReason.CORRUPTED_ROW)
            return null
        }

        val payloadBytes = decodeBase64Flexible(dataParam)
        if (payloadBytes == null) {
            if (totalLines == 1) return ImportError.MALFORMED
            ImportNormalizer.incrementSkip(acc.skipped, ImportSkipReason.CORRUPTED_ROW)
            return null
        }

        val parsedOk = try {
            parseMigrationPayloadBytes(payloadBytes, acc)
        } finally {
            Arrays.fill(payloadBytes, 0.toByte())
        }
        if (!parsedOk) {
            if (totalLines == 1) return ImportError.MALFORMED
            ImportNormalizer.incrementSkip(acc.skipped, ImportSkipReason.CORRUPTED_ROW)
            return null
        }
        acc.validUriCount++
        return null
    }

    private fun extractDataParam(uri: String): String? {
        if (!uri.startsWith(SCHEME_MIGRATION, ignoreCase = true)) return null
        val query = uri.substringAfter('?', "").substringBefore('#')
        if (query.isEmpty()) return null
        for (segment in query.split('&').filter { it.isNotEmpty() }) {
            val eq = segment.indexOf('=')
            val key = (if (eq >= 0) segment.substring(0, eq) else segment)
                .let(::decodePercentPreservingPlus)
                ?: return null
            if (key.equals("data", ignoreCase = true)) {
                val rawVal = if (eq >= 0) segment.substring(eq + 1) else ""
                return decodePercentPreservingPlus(rawVal)?.takeIf { it.isNotBlank() }
            }
        }
        return null
    }

    private fun decodePercentPreservingPlus(raw: String): String? {
        if ('%' !in raw) return raw
        val out = ByteArrayOutputStream(raw.length)
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            if (ch == '%') {
                if (i + 2 >= raw.length) return null
                val hi = raw[i + 1].digitToIntOrNull(16) ?: return null
                val lo = raw[i + 2].digitToIntOrNull(16) ?: return null
                out.write((hi shl 4) or lo)
                i += 3
            } else {
                out.write(ch.toString().toByteArray(StandardCharsets.UTF_8))
                i++
            }
        }
        return out.toString(StandardCharsets.UTF_8.name())
    }

    internal fun decodeBase64Flexible(input: String): ByteArray? {
        val compact = input.filterNot { it.isWhitespace() }
        val withoutPad = compact.trimEnd('=')
        val padCount = compact.length - withoutPad.length
        val validShape = compact.isNotEmpty() &&
            padCount <= 2 &&
            withoutPad.length % 4 != 1 &&
            (padCount == 0 || compact.length % 4 == 0)
        if (!validShape) return null

        val out = ByteArray((withoutPad.length * 3) / 4)
        var outIdx = 0
        var i = 0
        while (i + 4 <= withoutPad.length) {
            val decoded = decodeFourB64Chars(withoutPad, i) ?: return null
            out[outIdx++] = (decoded ushr 16).toByte()
            out[outIdx++] = (decoded ushr 8).toByte()
            out[outIdx++] = decoded.toByte()
            i += 4
        }
        outIdx = decodeB64Tail(withoutPad, i, out, outIdx) ?: return null
        return if (outIdx == out.size) out else out.copyOf(outIdx)
    }

    private fun decodeFourB64Chars(src: String, offset: Int): Int? {
        val c0 = lookupB64(src[offset]) ?: return null
        val c1 = lookupB64(src[offset + 1]) ?: return null
        val c2 = lookupB64(src[offset + 2]) ?: return null
        val c3 = lookupB64(src[offset + 3]) ?: return null
        return (c0 shl 18) or (c1 shl 12) or (c2 shl 6) or c3
    }

    private fun decodeB64Tail(src: String, offset: Int, out: ByteArray, startOut: Int): Int? {
        var outIdx = startOut
        val remaining = src.length - offset
        if (remaining == 2) {
            val c0 = lookupB64(src[offset]) ?: return null
            val c1 = lookupB64(src[offset + 1]) ?: return null
            out[outIdx++] = (((c0 shl 18) or (c1 shl 12)) ushr 16).toByte()
        } else if (remaining == 3) {
            val c0 = lookupB64(src[offset]) ?: return null
            val c1 = lookupB64(src[offset + 1]) ?: return null
            val c2 = lookupB64(src[offset + 2]) ?: return null
            val chunk = (c0 shl 18) or (c1 shl 12) or (c2 shl 6)
            out[outIdx++] = (chunk ushr 16).toByte()
            out[outIdx++] = (chunk ushr 8).toByte()
        }
        return outIdx
    }

    private fun lookupB64(ch: Char): Int? {
        val code = ch.code
        if (code >= BASE64_DECODE.size) return null
        return BASE64_DECODE[code].takeIf { it >= 0 }
    }

    private fun parseMigrationPayloadBytes(
        bytes: ByteArray,
        acc: MigrationAccumulator,
    ): Boolean {
        val reader = ProtoReader(bytes, 0, bytes.size)
        val meta = MigrationPayloadMeta()
        val otpSlices = mutableListOf<Pair<Int, Int>>()

        while (reader.hasNext()) {
            val tag = reader.readVarint() ?: return false
            val fieldNumber = (tag ushr TAG_FIELD_SHIFT).toInt()
            val wireType = (tag and TAG_WIRE_MASK.toLong()).toInt()
            val ok = readMigrationField(fieldNumber, wireType, reader, meta, otpSlices)
            if (!ok || acc.candidates.size + otpSlices.size > ImportLimits.MAX_DATA_ROWS) return false
        }

        if (meta.sawBatchMeta && meta.batchSize in 2..MAX_BATCH_SIZE_TRACKED) {
            val tracker = acc.batches.getOrPut(meta.batchId) { BatchTracker(meta.batchSize) }
            tracker.record(meta.batchIndex)
        }

        return otpSlices.all { (start, end) -> parseOtpParameters(bytes, start, end, acc) }
    }

    private fun readMigrationField(
        fieldNumber: Int,
        wireType: Int,
        reader: ProtoReader,
        meta: MigrationPayloadMeta,
        otpSlices: MutableList<Pair<Int, Int>>,
    ): Boolean {
        return when (fieldNumber) {
            1 -> readDelimitedField(wireType, reader) { otpSlices.add(it) }
            2 -> readVarintField(wireType, reader) { }
            3 -> readVarintField(wireType, reader) { v ->
                meta.batchSize = v.toInt()
                meta.sawBatchMeta = true
            }
            4 -> readVarintField(wireType, reader) { v ->
                meta.batchIndex = v.toInt()
                meta.sawBatchMeta = true
            }
            5 -> readVarintField(wireType, reader) { v ->
                meta.batchId = v
                meta.sawBatchMeta = true
            }
            else -> reader.skipField(wireType)
        }
    }

    private fun parseOtpParameters(
        bytes: ByteArray,
        start: Int,
        end: Int,
        acc: MigrationAccumulator,
    ): Boolean {
        val reader = ProtoReader(bytes, start, end)
        val raw = OtpRawFields()

        while (reader.hasNext()) {
            val tag = reader.readVarint() ?: return false
            val fieldNumber = (tag ushr TAG_FIELD_SHIFT).toInt()
            val wireType = (tag and TAG_WIRE_MASK.toLong()).toInt()
            if (!readOtpField(fieldNumber, wireType, reader, raw)) return false
        }

        val candidate = buildCandidateFromOtp(bytes, raw, acc.warnings, acc.skipped)
        if (candidate != null) {
            ImportNormalizer.sanitizeCandidate(candidate, acc.warnings, acc.skipped)?.let(acc.candidates::add)
        }
        return true
    }

    private fun readOtpField(
        fieldNumber: Int,
        wireType: Int,
        reader: ProtoReader,
        raw: OtpRawFields,
    ): Boolean {
        return when (fieldNumber) {
            1 -> readDelimitedField(wireType, reader) { raw.secretSlice = it }
            2 -> {
                if (wireType != WIRE_LENGTH_DELIMITED) return false
                raw.name = reader.readUtf8String(ImportLimits.MAX_SHORT_TEXT_CHARS) ?: return false
                true
            }
            3 -> {
                if (wireType != WIRE_LENGTH_DELIMITED) return false
                raw.issuer = reader.readUtf8String(ImportLimits.MAX_SHORT_TEXT_CHARS) ?: return false
                true
            }
            4 -> readVarintField(wireType, reader) { raw.algo = it.toInt() }
            5 -> readVarintField(wireType, reader) { raw.digits = it.toInt() }
            6 -> readVarintField(wireType, reader) { raw.type = it.toInt() }
            else -> reader.skipField(wireType)
        }
    }

    private inline fun readVarintField(
        wireType: Int,
        reader: ProtoReader,
        onValue: (Long) -> Unit,
    ): Boolean {
        if (wireType != WIRE_VARINT) return false
        val value = reader.readVarint() ?: return false
        onValue(value)
        return true
    }

    private inline fun readDelimitedField(
        wireType: Int,
        reader: ProtoReader,
        onSlice: (Pair<Int, Int>) -> Unit,
    ): Boolean {
        if (wireType != WIRE_LENGTH_DELIMITED) return false
        val slice = reader.readLengthDelimitedSlice() ?: return false
        onSlice(slice)
        return true
    }

    private fun buildCandidateFromOtp(
        bytes: ByteArray,
        raw: OtpRawFields,
        warnings: MutableMap<ImportWarningReason, Int>,
        skipped: MutableMap<ImportSkipReason, Int>,
    ): ImportCandidate? {
        if (!validateOtpType(raw.type, warnings, skipped)) return null
        val algorithm = mapAlgorithm(raw.algo, warnings, skipped) ?: return null
        val digits = mapDigits(raw.digits, warnings, skipped) ?: return null
        val secretBase32 = extractBase32Secret(bytes, raw.secretSlice, skipped) ?: return null

        val (labelIssuer, accountName) = splitLabel(raw.name)
        val issuer = ImportNormalizer.normalizeOptionalText(raw.issuer, ImportLimits.MAX_SHORT_TEXT_CHARS, warnings)
            ?: ImportNormalizer.normalizeOptionalText(labelIssuer, ImportLimits.MAX_SHORT_TEXT_CHARS, warnings)
        val username = ImportNormalizer.normalizeOptionalText(
            accountName,
            ImportLimits.MAX_SHORT_TEXT_CHARS,
            warnings,
        )
        val title = ImportNormalizer.resolveTitle(
            rawTitle = issuer,
            firstUrl = null,
            username = username,
            warnings = warnings,
            fallback = "Authenticator",
        )

        return ImportCandidate(
            type = VaultEntryType.LOGIN,
            title = title,
            payload = LoginPayload(
                username = username,
                password = null,
                totpSecret = secretBase32,
                totpConfig = TotpConfig(
                    algorithm = algorithm,
                    digits = digits,
                    periodSeconds = TotpConstants.DEFAULT_PERIOD_SECONDS,
                ),
                totpIssuer = issuer,
            ),
            originFormat = ImportFormat.GOOGLE_MIGRATION,
        )
    }

    private fun validateOtpType(
        rawType: Int,
        warnings: MutableMap<ImportWarningReason, Int>,
        skipped: MutableMap<ImportSkipReason, Int>,
    ): Boolean {
        return when (rawType) {
            OTP_TYPE_UNSPECIFIED, OTP_TYPE_TOTP -> true
            OTP_TYPE_HOTP -> {
                ImportNormalizer.incrementWarning(warnings, ImportWarningReason.HOTP_SKIPPED)
                ImportNormalizer.incrementSkip(skipped, ImportSkipReason.HOTP_NOT_SUPPORTED)
                false
            }
            else -> {
                ImportNormalizer.incrementWarning(warnings, ImportWarningReason.UNSUPPORTED_TOTP_SKIPPED)
                ImportNormalizer.incrementSkip(skipped, ImportSkipReason.INVALID_TOTP)
                false
            }
        }
    }

    private fun mapAlgorithm(
        rawAlgo: Int,
        warnings: MutableMap<ImportWarningReason, Int>,
        skipped: MutableMap<ImportSkipReason, Int>,
    ): TotpAlgorithm? {
        return when (rawAlgo) {
            ALGO_UNSPECIFIED, ALGO_SHA1 -> TotpAlgorithm.SHA1
            ALGO_SHA256 -> TotpAlgorithm.SHA256
            ALGO_SHA512 -> TotpAlgorithm.SHA512
            ALGO_MD5 -> {
                ImportNormalizer.incrementWarning(warnings, ImportWarningReason.MD5_TOTP_SKIPPED)
                ImportNormalizer.incrementSkip(skipped, ImportSkipReason.UNSUPPORTED_ALGORITHM_MD5)
                null
            }
            else -> {
                ImportNormalizer.incrementWarning(warnings, ImportWarningReason.UNSUPPORTED_TOTP_SKIPPED)
                ImportNormalizer.incrementSkip(skipped, ImportSkipReason.INVALID_TOTP)
                null
            }
        }
    }

    private fun mapDigits(
        rawDigits: Int,
        warnings: MutableMap<ImportWarningReason, Int>,
        skipped: MutableMap<ImportSkipReason, Int>,
    ): Int? {
        return when (rawDigits) {
            DIGITS_UNSPECIFIED, DIGITS_SIX -> 6
            DIGITS_EIGHT -> 8
            else -> {
                ImportNormalizer.incrementWarning(warnings, ImportWarningReason.UNSUPPORTED_TOTP_SKIPPED)
                ImportNormalizer.incrementSkip(skipped, ImportSkipReason.INVALID_TOTP)
                null
            }
        }
    }

    private fun extractBase32Secret(
        bytes: ByteArray,
        secretSlice: Pair<Int, Int>?,
        skipped: MutableMap<ImportSkipReason, Int>,
    ): String? {
        val slice = secretSlice ?: run {
            ImportNormalizer.incrementSkip(skipped, ImportSkipReason.INVALID_TOTP)
            return null
        }
        val secretBytes = bytes.copyOfRange(slice.first, slice.second)
        return try {
            if (validateSecretByteLength(secretBytes.size) != null) {
                ImportNormalizer.incrementSkip(skipped, ImportSkipReason.INVALID_TOTP)
                null
            } else {
                Base32Codec.encode(secretBytes, pad = false)
            }
        } finally {
            Arrays.fill(secretBytes, 0.toByte())
        }
    }

    private fun splitLabel(label: String): Pair<String?, String> {
        val trimmed = label.trim()
        val colonIdx = trimmed.indexOf(':')
        if (colonIdx <= 0) return null to trimmed
        val prefix = trimmed.substring(0, colonIdx).trim().takeIf { it.isNotEmpty() }
        val account = trimmed.substring(colonIdx + 1).trim()
        return prefix to account
    }

    private fun buildMissingBatchNotices(
        batches: Map<Long, BatchTracker>,
        warnings: MutableMap<ImportWarningReason, Int>,
    ): List<String> {
        val incomplete = batches.values.filter { it.expectedSize > it.seenIndices.size }
        if (incomplete.isEmpty()) return emptyList()

        ImportNormalizer.incrementWarning(warnings, ImportWarningReason.MISSING_MIGRATION_BATCH)
        return incomplete.flatMap { tracker ->
            (0 until tracker.expectedSize)
                .filter { it !in tracker.seenIndices }
                .map { idx -> "Batch ${idx + 1} of ${tracker.expectedSize} missing" }
        }
    }

    private class MigrationAccumulator {
        val candidates = mutableListOf<ImportCandidate>()
        val warnings = mutableMapOf<ImportWarningReason, Int>()
        val skipped = mutableMapOf<ImportSkipReason, Int>()
        val batches = linkedMapOf<Long, BatchTracker>()
        var validUriCount = 0
    }

    private class MigrationPayloadMeta {
        var batchSize = 0
        var batchIndex = 0
        var batchId = 0L
        var sawBatchMeta = false
    }

    private class OtpRawFields {
        var secretSlice: Pair<Int, Int>? = null
        var name = ""
        var issuer = ""
        var algo = 0
        var digits = 0
        var type = 0
    }

    private class BatchTracker(val expectedSize: Int) {
        val seenIndices = linkedSetOf<Int>()
        fun record(index: Int) {
            if (index in 0 until expectedSize) {
                seenIndices.add(index)
            }
        }
    }

    private class ProtoReader(
        private val bytes: ByteArray,
        private var pos: Int,
        private val end: Int,
    ) {
        fun hasNext(): Boolean = pos < end

        fun readVarint(): Long? {
            var result = 0L
            var shift = 0
            repeat(MAX_VARINT_BYTES) {
                if (pos >= end) return null
                val b = bytes[pos++].toInt() and 0xFF
                result = result or ((b and 0x7F).toLong() shl shift)
                if ((b and 0x80) == 0) return result
                shift += 7
            }
            return null
        }

        fun readLengthDelimitedSlice(): Pair<Int, Int>? {
            val lenLong = readVarint() ?: return null
            if (lenLong < 0L || lenLong > (end - pos).toLong()) return null
            val start = pos
            val sliceEnd = pos + lenLong.toInt()
            pos = sliceEnd
            return start to sliceEnd
        }

        fun readUtf8String(maxChars: Int): String? {
            val (start, sliceEnd) = readLengthDelimitedSlice() ?: return null
            val raw = String(bytes, start, sliceEnd - start, StandardCharsets.UTF_8)
            return if (raw.length <= maxChars) raw else raw.take(maxChars)
        }

        fun skipField(wireType: Int): Boolean {
            return when (wireType) {
                WIRE_VARINT -> readVarint() != null
                WIRE_64BIT -> {
                    if (pos + 8 > end) return false
                    pos += 8
                    true
                }
                WIRE_LENGTH_DELIMITED -> readLengthDelimitedSlice() != null
                WIRE_32BIT -> {
                    if (pos + 4 > end) return false
                    pos += 4
                    true
                }
                else -> false
            }
        }
    }

    private const val OTP_TYPE_UNSPECIFIED = 0
    private const val OTP_TYPE_HOTP = 1
    private const val OTP_TYPE_TOTP = 2

    private const val ALGO_UNSPECIFIED = 0
    private const val ALGO_SHA1 = 1
    private const val ALGO_SHA256 = 2
    private const val ALGO_SHA512 = 3
    private const val ALGO_MD5 = 4

    private const val DIGITS_UNSPECIFIED = 0
    private const val DIGITS_SIX = 1
    private const val DIGITS_EIGHT = 2
}

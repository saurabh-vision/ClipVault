package com.clipvault.app.features.importer

import java.io.BufferedReader
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.Reader
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.util.Locale

/**
 * Parsed tabular representation returned by [CsvParser].
 */
data class CsvTable(
    val rawHeaders: List<String>,
    val normalizedHeaders: List<String>,
    val rows: List<List<String>>,
    val raggedRowCount: Int,
) {
    override fun toString(): String =
        "CsvTable(columns=${normalizedHeaders.size}, rows=${rows.size}, ragged=$raggedRowCount)"
}

/**
 * Typed outcome produced by [CsvParser].
 */
sealed interface CsvParseOutcome {
    data class Success(val table: CsvTable) : CsvParseOutcome
    data class Failure(val error: ImportError) : CsvParseOutcome
}

internal class ImportStreamLimitException(val error: ImportError) : IOException("Import limit exceeded: $error")

/**
 * InputStream wrapper enforcing strict byte-size ceilings before buffering whole files into RAM.
 */
internal class BoundedCountingInputStream(
    delegate: InputStream,
    private val maxBytes: Long = ImportLimits.MAX_FILE_BYTES,
) : FilterInputStream(delegate) {

    var totalBytesRead: Long = 0L
        private set

    override fun read(): Int {
        val value = super.read()
        if (value != -1) {
            totalBytesRead++
            if (totalBytesRead > maxBytes) {
                throw ImportStreamLimitException(ImportError.TOO_LARGE)
            }
        }
        return value
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        val count = super.read(b, off, len)
        if (count > 0) {
            totalBytesRead += count
            if (totalBytesRead > maxBytes) {
                throw ImportStreamLimitException(ImportError.TOO_LARGE)
            }
        }
        return count
    }
}

/**
 * Streaming RFC 4180 CSV parser enforcing strict UTF-8 decoding, size bounds, and ragged-row tolerance.
 */
object CsvParser {

    private const val READER_BUFFER_CHARS = 8 * 1024
    private const val UTF8_MAX_1_BYTE = 0x7F
    private const val UTF8_MAX_2_BYTE = 0x7FF

    fun openStrictUtf8Reader(
        inputStream: InputStream,
        maxBytes: Long = ImportLimits.MAX_FILE_BYTES,
    ): Reader {
        val counted = BoundedCountingInputStream(inputStream, maxBytes)
        val decoder = StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return BufferedReader(InputStreamReader(counted, decoder), READER_BUFFER_CHARS)
    }

    /**
     * Reads an entire UTF-8 stream strictly with byte-count bounds; returns typed error on malformed UTF-8 or size limit.
     */
    @Suppress("TooGenericExceptionCaught")
    fun readStrictUtf8Text(
        inputStream: InputStream,
        maxBytes: Long = ImportLimits.MAX_FILE_BYTES,
    ): Pair<String?, ImportError?> {
        return try {
            openStrictUtf8Reader(inputStream, maxBytes).use { reader ->
                reader.readText() to null
            }
        } catch (e: ImportStreamLimitException) {
            null to e.error
        } catch (_: CharacterCodingException) {
            null to ImportError.INVALID_ENCODING
        } catch (_: Exception) {
            null to ImportError.UNKNOWN
        }
    }

    @Suppress("TooGenericExceptionCaught")
    fun parseStream(
        inputStream: InputStream,
        maxBytes: Long = ImportLimits.MAX_FILE_BYTES,
        maxRows: Int = ImportLimits.MAX_DATA_ROWS,
        maxFieldBytes: Int = ImportLimits.MAX_FIELD_BYTES,
        maxColumns: Int = ImportLimits.MAX_COLUMNS,
    ): CsvParseOutcome {
        return try {
            openStrictUtf8Reader(inputStream, maxBytes).use { reader ->
                parse(
                    reader = reader,
                    maxRows = maxRows,
                    maxFieldBytes = maxFieldBytes,
                    maxColumns = maxColumns,
                )
            }
        } catch (e: ImportStreamLimitException) {
            CsvParseOutcome.Failure(e.error)
        } catch (_: CharacterCodingException) {
            CsvParseOutcome.Failure(ImportError.INVALID_ENCODING)
        } catch (_: Exception) {
            CsvParseOutcome.Failure(ImportError.UNKNOWN)
        }
    }

    @Suppress("TooGenericExceptionCaught", "CyclomaticComplexMethod", "NestedBlockDepth", "ReturnCount")
    fun parse(
        reader: Reader,
        maxRows: Int = ImportLimits.MAX_DATA_ROWS,
        maxFieldBytes: Int = ImportLimits.MAX_FIELD_BYTES,
        maxColumns: Int = ImportLimits.MAX_COLUMNS,
    ): CsvParseOutcome {
        return try {
            val state = CsvScanState(maxFieldBytes = maxFieldBytes, maxColumns = maxColumns)
            var rawHeaders: List<String>? = null
            val rows = ArrayList<List<String>>()
            var raggedCount = 0

            val error = scanRecords(
                reader = reader,
                state = state,
                onRecord = { record ->
                    if (rawHeaders == null) {
                        if (isBlankSingleCellRecord(record)) {
                            return@scanRecords null
                        }
                        rawHeaders = record
                        null
                    } else {
                        if (isBlankSingleCellRecord(record)) {
                            return@scanRecords null
                        }
                        if (rows.size >= maxRows) {
                            ImportError.TOO_MANY_ENTRIES
                        } else {
                            val headerSize = rawHeaders!!.size
                            val normalizedRow = normalizeRowWidth(record, headerSize)
                            if (record.size != headerSize) {
                                raggedCount++
                            }
                            rows.add(normalizedRow)
                            null
                        }
                    }
                },
            )
            if (error != null) return CsvParseOutcome.Failure(error)

            val headers = rawHeaders ?: return CsvParseOutcome.Failure(ImportError.EMPTY)
            val cleanRawHeaders = headers.mapIndexed { index, value ->
                if (index == 0) value.removePrefix("\uFEFF") else value
            }
            val normalizedHeaders = cleanRawHeaders.map { it.trim().lowercase(Locale.ROOT) }
            if (normalizedHeaders.all { it.isEmpty() } || rows.isEmpty()) {
                return CsvParseOutcome.Failure(ImportError.EMPTY)
            }

            CsvParseOutcome.Success(
                CsvTable(
                    rawHeaders = cleanRawHeaders,
                    normalizedHeaders = normalizedHeaders,
                    rows = rows,
                    raggedRowCount = raggedCount,
                ),
            )
        } catch (e: ImportStreamLimitException) {
            CsvParseOutcome.Failure(e.error)
        } catch (_: CharacterCodingException) {
            CsvParseOutcome.Failure(ImportError.INVALID_ENCODING)
        } catch (_: Exception) {
            CsvParseOutcome.Failure(ImportError.UNKNOWN)
        }
    }

    private class CsvScanState(
        val maxFieldBytes: Int,
        val maxColumns: Int,
    ) {
        val field = StringBuilder()
        var fieldUtf8Bytes = 0
        var mode = ScanMode.START_OF_FIELD
        val currentRow = ArrayList<String>()
        var pendingCr = false
        var started = false

        fun appendChar(ch: Char): ImportError? {
            val delta = when {
                ch.isLowSurrogate() -> 1 // high surrogate already counted 3; 3 + 1 = 4 bytes total
                ch.code <= UTF8_MAX_1_BYTE -> 1
                ch.code <= UTF8_MAX_2_BYTE -> 2
                else -> 3
            }
            fieldUtf8Bytes += delta
            if (fieldUtf8Bytes > maxFieldBytes) {
                return ImportError.TOO_LARGE
            }
            field.append(ch)
            return null
        }

        fun finishField(): ImportError? {
            if (currentRow.size >= maxColumns) {
                return ImportError.MALFORMED
            }
            currentRow.add(field.toString())
            field.setLength(0)
            fieldUtf8Bytes = 0
            mode = ScanMode.START_OF_FIELD
            return null
        }
    }

    private enum class ScanMode {
        START_OF_FIELD,
        IN_UNQUOTED,
        IN_QUOTED,
        AFTER_QUOTE,
    }

    private inline fun finishScanRecordsTail(
        state: CsvScanState,
        onRecord: (List<String>) -> ImportError?,
    ): ImportError? {
        if (state.mode == ScanMode.IN_QUOTED) {
            return ImportError.MALFORMED
        }
        if (state.mode != ScanMode.START_OF_FIELD || state.currentRow.isNotEmpty() || state.field.isNotEmpty()) {
            state.finishField()?.let { return it }
            val emitErr = onRecord(state.currentRow.toList())
            state.currentRow.clear()
            if (emitErr != null) return emitErr
        }
        return null
    }

    @Suppress("CyclomaticComplexMethod", "NestedBlockDepth", "ReturnCount")
    private inline fun scanRecords(
        reader: Reader,
        state: CsvScanState,
        onRecord: (List<String>) -> ImportError?,
    ): ImportError? {
        while (true) {
            val code = reader.read()
            if (code == -1) break
            val ch = code.toChar()
            val shouldSkipBom = !state.started && ch == '\uFEFF'
            state.started = true
            val shouldSkipLf = state.pendingCr && ch == '\n'
            state.pendingCr = false
            if (!shouldSkipBom && !shouldSkipLf) {
                val err = processScanChar(ch, state, onRecord)
                if (err != null) return err
            }
        }
        return finishScanRecordsTail(state, onRecord)
    }

    @Suppress("CyclomaticComplexMethod", "NestedBlockDepth", "ReturnCount")
    private inline fun processScanChar(
        ch: Char,
        state: CsvScanState,
        onRecord: (List<String>) -> ImportError?,
    ): ImportError? {
        when (state.mode) {
                ScanMode.START_OF_FIELD -> {
                    when (ch) {
                        '"' -> state.mode = ScanMode.IN_QUOTED
                        ',' -> state.finishField()?.let { return it }
                        '\r', '\n' -> {
                            state.pendingCr = (ch == '\r')
                            state.finishField()?.let { return it }
                            val emitErr = onRecord(state.currentRow.toList())
                            state.currentRow.clear()
                            if (emitErr != null) return emitErr
                        }
                        else -> {
                            state.mode = ScanMode.IN_UNQUOTED
                            state.appendChar(ch)?.let { return it }
                        }
                    }
                }

                ScanMode.IN_UNQUOTED -> {
                    when (ch) {
                        ',' -> state.finishField()?.let { return it }
                        '\r', '\n' -> {
                            state.pendingCr = (ch == '\r')
                            state.finishField()?.let { return it }
                            val emitErr = onRecord(state.currentRow.toList())
                            state.currentRow.clear()
                            if (emitErr != null) return emitErr
                        }
                        '"' -> return ImportError.MALFORMED
                        else -> state.appendChar(ch)?.let { return it }
                    }
                }

                ScanMode.IN_QUOTED -> {
                    if (ch == '"') {
                        state.mode = ScanMode.AFTER_QUOTE
                    } else {
                        state.appendChar(ch)?.let { return it }
                    }
                }

                ScanMode.AFTER_QUOTE -> {
                    when (ch) {
                        '"' -> {
                            state.mode = ScanMode.IN_QUOTED
                            state.appendChar('"')?.let { return it }
                        }
                        ',' -> state.finishField()?.let { return it }
                        '\r', '\n' -> {
                            state.pendingCr = (ch == '\r')
                            state.finishField()?.let { return it }
                            val emitErr = onRecord(state.currentRow.toList())
                            state.currentRow.clear()
                            if (emitErr != null) return emitErr
                        }
                        else -> return ImportError.MALFORMED
                    }
                }
            }
        return null
    }

    private fun isBlankSingleCellRecord(record: List<String>): Boolean =
        record.size == 1 && record[0].isBlank()

    private fun normalizeRowWidth(record: List<String>, headerSize: Int): List<String> {
        if (record.size == headerSize) return record
        if (record.size < headerSize) {
            val padded = ArrayList<String>(headerSize)
            padded.addAll(record)
            while (padded.size < headerSize) {
                padded.add("")
            }
            return padded
        }
        return record
    }
}

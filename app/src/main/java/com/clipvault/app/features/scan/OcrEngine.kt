package com.clipvault.app.features.scan

import android.content.Context
import android.graphics.Bitmap
import com.clipvault.app.di.IoDispatcher
import com.googlecode.tesseract.android.TessBaseAPI
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Abstraction for offline OCR character recognition.
 */
interface OcrEngine {
    suspend fun recognize(
        bitmap: Bitmap,
        languages: OcrLanguage,
        pageSegMode: PageSegMode,
    ): Result<OcrResult>

    fun release()
}

/**
 * Verifies and atomically provisions bundled Tesseract traineddata language models.
 */
object TrainedDataHelper {
    const val ENG_SHA256 = "cb941dcfce3797614e5ed26b21b620373fd1b2c2bd7ae499e36d952e90ef798a"
    const val HIN_SHA256 = "4c73ffc59d497c186b19d1e90f5d721d678ea6b2e277b719bee4e2af12271825"

    private const val BUFFER_SIZE = 8192

    fun ensureTrainedData(context: Context, languages: OcrLanguage): Boolean {
        val destDir = File(context.filesDir, "tessdata")
        if (!destDir.exists() && !destDir.mkdirs()) {
            return false
        }

        val requiredLangs = when (languages) {
            OcrLanguage.ENGLISH -> listOf("eng" to ENG_SHA256)
            OcrLanguage.HINDI -> listOf("hin" to HIN_SHA256)
            OcrLanguage.ENGLISH_AND_HINDI -> listOf("eng" to ENG_SHA256, "hin" to HIN_SHA256)
        }

        for ((lang, expectedHash) in requiredLangs) {
            val destFile = File(destDir, "$lang.traineddata")
            if (destFile.exists() && verifySha256(destFile, expectedHash)) {
                continue
            }

            val assetPath = "tessdata/$lang.traineddata"
            val success = copyAssetAtomically(context, assetPath, destFile, expectedHash)
            if (!success) {
                return false
            }
        }
        return true
    }

    fun verifySha256(file: File, expectedHash: String): Boolean {
        if (!file.exists() || !file.isFile) return false
        return try {
            FileInputStream(file).use { calculateSha256(it) }.equals(expectedHash, ignoreCase = true)
        } catch (_: Exception) {
            false
        }
    }

    fun calculateSha256(inputStream: InputStream): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(BUFFER_SIZE)
        var read: Int
        while (inputStream.read(buffer).also { read = it } != -1) {
            digest.update(buffer, 0, read)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun copyAssetAtomically(
        context: Context,
        assetPath: String,
        destFile: File,
        expectedHash: String,
    ): Boolean {
        val tempFile = File(destFile.parentFile, "${destFile.name}.tmp")
        try {
            context.assets.open(assetPath).use { input ->
                FileOutputStream(tempFile).use { output ->
                    input.copyTo(output)
                }
            }

            val actualHash = FileInputStream(tempFile).use { calculateSha256(it) }
            if (!actualHash.equals(expectedHash, ignoreCase = true)) {
                tempFile.delete()
                return false
            }

            if (destFile.exists()) {
                destFile.delete()
            }
            return tempFile.renameTo(destFile)
        } catch (_: Exception) {
            if (tempFile.exists()) {
                tempFile.delete()
            }
            return false
        }
    }
}

/**
 * Production implementation of [OcrEngine] using Tesseract4Android native library.
 */
@Singleton
class TesseractOcrEngine @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : OcrEngine {

    private val mutex = Mutex()
    private var activeApi: TessBaseAPI? = null
    private var activeLangCode: String? = null

    override suspend fun recognize(
        bitmap: Bitmap,
        languages: OcrLanguage,
        pageSegMode: PageSegMode,
    ): Result<OcrResult> = withContext(ioDispatcher) {
        val startTime = System.currentTimeMillis()
        mutex.withLock {
            val dataReady = TrainedDataHelper.ensureTrainedData(context, languages)
            if (!dataReady) {
                return@withContext Result.failure(OcrExecutionException(OcrError.TRAINED_DATA_MISSING))
            }

            val api = getOrInitApi(languages)
                ?: return@withContext Result.failure(OcrExecutionException(OcrError.ENGINE_INIT_FAILED))

            api.pageSegMode = pageSegMode.value

            val recognized = withTimeoutOrNull(RECOGNITION_TIMEOUT_MS) {
                try {
                    api.setImage(bitmap)
                    val rawText = api.utF8Text.orEmpty()
                    val confidence = api.meanConfidence()
                    rawText to confidence
                } catch (oom: OutOfMemoryError) {
                    throw OcrExecutionException(OcrError.OUT_OF_MEMORY, oom)
                }
            } ?: run {
                api.stop()
                return@withContext Result.failure(OcrExecutionException(OcrError.TIMEOUT))
            }

            val (rawText, confidence) = recognized
            val cleanedText = cleanOcrText(rawText)
            if (cleanedText.isBlank()) {
                return@withContext Result.failure(OcrExecutionException(OcrError.EMPTY_RESULT))
            }

            val wordCount = cleanedText.trim().split(Regex("\\s+")).count { it.isNotEmpty() }
            val duration = System.currentTimeMillis() - startTime

            Result.success(
                OcrResult(
                    text = cleanedText,
                    meanConfidence = confidence.coerceIn(0, 100),
                    wordCount = wordCount,
                    languages = languages,
                    durationMs = duration,
                ),
            )
        }
    }

    private fun getOrInitApi(languages: OcrLanguage): TessBaseAPI? {
        val langCode = languages.code
        val current = activeApi
        if (current != null && activeLangCode == langCode) {
            return current
        }

        current?.recycle()
        activeApi = null

        val newApi = TessBaseAPI()
        val dataPath = context.filesDir.absolutePath
        val initialized = newApi.init(dataPath, langCode)
        return if (initialized) {
            activeApi = newApi
            activeLangCode = langCode
            newApi
        } else {
            newApi.recycle()
            null
        }
    }

    override fun release() {
        activeApi?.recycle()
        activeApi = null
        activeLangCode = null
    }

    companion object {
        const val RECOGNITION_TIMEOUT_MS = 30_000L
        const val MAX_TEXT_LENGTH = 100_000

        private val MULTIPLE_NEWLINES_REGEX = Regex("\n{3,}")

        /**
         * Cleans OCR raw text: normalizes newlines, trims trailing spaces, collapses blank lines,
         * strips unprintable control chars, and caps length at 100,000 characters.
         */
        fun cleanOcrText(raw: String): String {
            if (raw.isEmpty()) return ""

            val normalized = raw.replace("\r\n", "\n").replace('\r', '\n')
            val trimmedLines = normalized.lineSequence()
                .map { line -> line.trimEnd() }
                .joinToString("\n")

            val collapsed = MULTIPLE_NEWLINES_REGEX.replace(trimmedLines, "\n\n")

            val filtered = buildString(collapsed.length.coerceAtMost(MAX_TEXT_LENGTH)) {
                for (char in collapsed) {
                    if (length >= MAX_TEXT_LENGTH) break
                    if (isAllowedChar(char)) {
                        append(char)
                    }
                }
            }
            return filtered.trim()
        }

        /**
         * Joins broken lines within paragraphs into single lines separated by spaces,
         * preserving blank lines between distinct paragraphs.
         */
        fun joinLinesIntoParagraphs(text: String): String {
            if (text.isEmpty()) return ""
            val paragraphs = text.split(Regex("\n{2,}"))
            return paragraphs.joinToString("\n\n") { paragraph ->
                LINE_BREAK_SPACING_REGEX.replace(paragraph, " ").trim()
            }
        }

        private val LINE_BREAK_SPACING_REGEX = Regex("[ \\t]*\n[ \\t]*")

        private fun isAllowedChar(char: Char): Boolean {
            // Allow tab, newline, and printable characters
            if (char == '\n' || char == '\t') return true
            // Strip zero-width characters (BOM, zero-width space)
            if (char == '\uFEFF' || char == '\u200B') return false
            // Strip ASCII and Unicode ISO control characters
            if (char.isISOControl()) return false
            return true
        }
    }
}

/**
 * Exception wrapper for typed OCR error reporting.
 */
class OcrExecutionException(
    val error: OcrError,
    cause: Throwable? = null,
) : Exception("OCR failed: $error", cause)

/**
 * Fake in-memory implementation of [OcrEngine] for JVM testing.
 */
class FakeOcrEngine(
    var resultText: String = "Test extracted OCR text",
    var meanConfidence: Int = 85,
    var shouldFailWithError: OcrError? = null,
) : OcrEngine {

    var lastRecognizedLanguage: OcrLanguage? = null
    var lastPageSegMode: PageSegMode? = null
    var isReleased: Boolean = false

    override suspend fun recognize(
        bitmap: Bitmap,
        languages: OcrLanguage,
        pageSegMode: PageSegMode,
    ): Result<OcrResult> {
        lastRecognizedLanguage = languages
        lastPageSegMode = pageSegMode

        shouldFailWithError?.let {
            return Result.failure(OcrExecutionException(it))
        }

        val cleaned = TesseractOcrEngine.cleanOcrText(resultText)
        if (cleaned.isBlank()) {
            return Result.failure(OcrExecutionException(OcrError.EMPTY_RESULT))
        }

        val wordCount = cleaned.split(Regex("\\s+")).count { it.isNotEmpty() }
        return Result.success(
            OcrResult(
                text = cleaned,
                meanConfidence = meanConfidence,
                wordCount = wordCount,
                languages = languages,
                durationMs = 15L,
            ),
        )
    }

    override fun release() {
        isReleased = true
    }
}


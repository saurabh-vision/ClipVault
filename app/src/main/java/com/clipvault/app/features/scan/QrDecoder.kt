package com.clipvault.app.features.scan

import android.graphics.Bitmap
import androidx.camera.core.ImageProxy
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.InvertedLuminanceSource
import com.google.zxing.LuminanceSource
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import java.util.EnumMap

/**
 * ZXing-based offline QR code detector.
 *
 * Rules:
 * - Limited strictly to [BarcodeFormat.QR_CODE].
 * - Inverted luminance fallback for dark-theme and inverted QR codes.
 * - Multi-scale retry for high-resolution picked images.
 * - In-memory Y plane extraction with zero disk/cache/log storage.
 */
object QrDecoder {

    private val STILL_IMAGE_HINTS = EnumMap<DecodeHintType, Any>(DecodeHintType::class.java).apply {
        put(DecodeHintType.POSSIBLE_FORMATS, listOf(BarcodeFormat.QR_CODE))
        put(DecodeHintType.TRY_HARDER, java.lang.Boolean.TRUE)
    }

    private val LIVE_FRAME_HINTS = EnumMap<DecodeHintType, Any>(DecodeHintType::class.java).apply {
        put(DecodeHintType.POSSIBLE_FORMATS, listOf(BarcodeFormat.QR_CODE))
    }

    /**
     * Decodes a QR code from a still [Bitmap], trying normal and inverted binarization.
     */
    fun decodeBitmap(bitmap: Bitmap, tryHarder: Boolean = true): String? {
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)

        val source = RGBLuminanceSource(width, height, pixels)
        val hints = if (tryHarder) STILL_IMAGE_HINTS else LIVE_FRAME_HINTS
        val result = tryDecodeSource(source, hints)
        if (result != null) return result

        // Retry at half scale if large
        if (tryHarder && (width > 800 || height > 800)) {
            val halfW = width / 2
            val halfH = height / 2
            val scaled = Bitmap.createScaledBitmap(bitmap, halfW, halfH, true)
            val scaledResult = decodeBitmap(scaled, tryHarder = false)
            if (scaled != bitmap && !scaled.isRecycled) {
                scaled.recycle()
            }
            return scaledResult
        }
        return null
    }

    /**
     * Decodes a QR code from a live CameraX [ImageProxy] Y plane without allocating a Bitmap.
     */
    fun decodeImageProxy(image: ImageProxy): String? {
        val plane = image.planes.firstOrNull() ?: return null
        val buffer = plane.buffer
        val width = image.width
        val height = image.height
        val rowStride = plane.rowStride
        val rotationDegrees = image.imageInfo.rotationDegrees

        val yBytes = ByteArray(width * height)
        if (rowStride == width) {
            buffer.get(yBytes, 0, width * height)
        } else {
            val rowBytes = ByteArray(rowStride)
            for (row in 0 until height) {
                buffer.get(rowBytes, 0, rowStride)
                System.arraycopy(rowBytes, 0, yBytes, row * width, width)
            }
        }

        val (rotatedData, rotW, rotH) = rotateYData(yBytes, width, height, rotationDegrees)
        val source = PlanarYUVLuminanceSource(
            rotatedData,
            rotW,
            rotH,
            0,
            0,
            rotW,
            rotH,
            false,
        )

        return tryDecodeSource(source, LIVE_FRAME_HINTS)
    }

    private fun tryDecodeSource(source: LuminanceSource, hints: Map<DecodeHintType, Any>): String? {
        val reader = MultiFormatReader()
        reader.setHints(hints)

        // Pass 1: Normal hybrid binarization
        try {
            val binaryBitmap = BinaryBitmap(HybridBinarizer(source))
            return reader.decodeWithState(binaryBitmap).text
        } catch (_: Exception) {
            reader.reset()
        }

        // Pass 2: Inverted luminance source fallback
        try {
            val invertedSource = InvertedLuminanceSource(source)
            val binaryBitmap = BinaryBitmap(HybridBinarizer(invertedSource))
            return reader.decodeWithState(binaryBitmap).text
        } catch (_: Exception) {
            reader.reset()
        }

        return null
    }

    private fun rotateYData(
        data: ByteArray,
        width: Int,
        height: Int,
        degrees: Int,
    ): Triple<ByteArray, Int, Int> {
        return when (degrees) {
            90 -> Triple(rotateYuv90(data, width, height), height, width)
            180 -> Triple(rotateYuv180(data), width, height)
            270 -> Triple(rotateYuv270(data, width, height), height, width)
            else -> Triple(data, width, height)
        }
    }

    private fun rotateYuv90(data: ByteArray, width: Int, height: Int): ByteArray {
        val rotated = ByteArray(data.size)
        var i = 0
        for (x in 0 until width) {
            for (y in height - 1 downTo 0) {
                rotated[i++] = data[y * width + x]
            }
        }
        return rotated
    }

    private fun rotateYuv180(data: ByteArray): ByteArray {
        val rotated = ByteArray(data.size)
        for (i in data.indices) {
            rotated[i] = data[data.size - 1 - i]
        }
        return rotated
    }

    private fun rotateYuv270(data: ByteArray, width: Int, height: Int): ByteArray {
        val rotated = ByteArray(data.size)
        var i = 0
        for (x in width - 1 downTo 0) {
            for (y in 0 until height) {
                rotated[i++] = data[y * width + x]
            }
        }
        return rotated
    }
}

/**
 * Throttles live camera QR detection and prevents rapid-fire duplicate processing.
 */
class QrLiveThrottle(
    private val minIntervalMs: Long = 200L,
    private val debounceSameMs: Long = 1200L,
) {
    private var lastScanTime = -1L
    private var lastDecodedText: String? = null
    private var lastSuccessTime = -1L

    fun shouldScan(currentTimeMs: Long): Boolean {
        if (lastScanTime < 0) return true
        return (currentTimeMs - lastScanTime) >= minIntervalMs
    }

    fun markScanned(currentTimeMs: Long) {
        lastScanTime = currentTimeMs
    }

    fun shouldAcceptResult(text: String, currentTimeMs: Long): Boolean {
        if (lastSuccessTime >= 0 && text == lastDecodedText && (currentTimeMs - lastSuccessTime) < debounceSameMs) {
            return false
        }
        lastDecodedText = text
        lastSuccessTime = currentTimeMs
        return true
    }

    fun reset() {
        lastScanTime = -1L
        lastDecodedText = null
        lastSuccessTime = -1L
    }
}


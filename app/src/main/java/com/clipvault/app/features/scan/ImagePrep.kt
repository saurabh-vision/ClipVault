package com.clipvault.app.features.scan

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import androidx.exifinterface.media.ExifInterface
import java.io.InputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * In-memory image processing pipeline for offline OCR and QR decoding.
 *
 * Rules:
 * - Pure Kotlin calculations where possible for deterministic JVM unit testing.
 * - Enforces hard limits (<= 12 MP decode, longer side <= 2400 px).
 * - Recycles intermediate bitmaps immediately; zero images written to disk or logs.
 */
@Suppress("TooManyFunctions")
object ImagePrep {

    const val MAX_PIXELS = 12_000_000 // 12 Megapixels
    const val MAX_LONGER_SIDE = 2400
    private const val LOW_CONTRAST_THRESHOLD = 120
    private const val CRITICAL_LOW_CONTRAST_THRESHOLD = 80

    /**
     * Computes the downsample factor so decoded bitmap fits [maxPixels] and [maxSide].
     */
    fun computeSampleSize(
        width: Int,
        height: Int,
        maxPixels: Int = MAX_PIXELS,
        maxSide: Int = MAX_LONGER_SIDE,
    ): Int {
        if (width <= 0 || height <= 0) return 1
        var sampleSize = 1
        var curW = width
        var curH = height

        while ((curW.toLong() * curH > maxPixels) || max(curW, curH) > maxSide) {
            sampleSize *= 2
            curW = width / sampleSize
            curH = height / sampleSize
            if (sampleSize >= 32) break
        }
        return sampleSize
    }

    /**
     * Maps EXIF orientation flags to counter-clockwise rotation degrees.
     */
    fun exifOrientationToDegrees(orientation: Int): Float {
        return when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
    }

    /**
     * Reads EXIF orientation from an [InputStream] safely.
     */
    fun readExifOrientation(stream: InputStream): Int {
        return try {
            val exif = ExifInterface(stream)
            exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
    }

    /**
     * Rotates [source] by [degrees]. Returns [source] if rotation is 0.
     */
    fun rotateBitmap(source: Bitmap, degrees: Float): Bitmap {
        val normalized = ((degrees % 360) + 360) % 360
        if (normalized == 0f) return source

        val matrix = Matrix().apply { postRotate(normalized) }
        val rotated = Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        if (rotated != source && !source.isRecycled) {
            source.recycle()
        }
        return rotated
    }

    /**
     * Crops [source] to a centered guide rectangle defined by width and height proportions.
     */
    fun cropToGuide(
        source: Bitmap,
        guideWidthRatio: Float = 0.85f,
        guideHeightRatio: Float = 0.5f,
    ): Bitmap {
        val clampedWRatio = guideWidthRatio.coerceIn(0.1f, 1.0f)
        val clampedHRatio = guideHeightRatio.coerceIn(0.1f, 1.0f)
        if (clampedWRatio >= 0.99f && clampedHRatio >= 0.99f) return source

        val targetWidth = (source.width * clampedWRatio).roundToInt().coerceIn(1, source.width)
        val targetHeight = (source.height * clampedHRatio).roundToInt().coerceIn(1, source.height)
        val startX = ((source.width - targetWidth) / 2).coerceIn(0, source.width - targetWidth)
        val startY = ((source.height - targetHeight) / 2).coerceIn(0, source.height - targetHeight)

        val cropped = Bitmap.createBitmap(source, startX, startY, targetWidth, targetHeight)
        if (cropped != source && !source.isRecycled) {
            source.recycle()
        }
        return cropped
    }

    /**
     * Converts [source] to 8-bit grayscale in memory.
     */
    fun toGrayscale(source: Bitmap): Bitmap {
        val width = source.width
        val height = source.height
        val grayBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(grayBitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val colorMatrix = ColorMatrix().apply { setSaturation(0f) }
        paint.colorFilter = ColorMatrixColorFilter(colorMatrix)
        canvas.drawBitmap(source, 0f, 0f, paint)

        if (!source.isRecycled) {
            source.recycle()
        }
        return grayBitmap
    }

    /**
     * Computes a 256-bin luminance histogram from ARGB pixel data.
     */
    fun computeHistogram(pixels: IntArray): IntArray {
        val histogram = IntArray(256)
        for (pixel in pixels) {
            val r = (pixel shr 16) and 0xFF
            val g = (pixel shr 8) and 0xFF
            val b = pixel and 0xFF
            val lum = ((r * 299 + g * 587 + b * 114) / 1000).coerceIn(0, 255)
            histogram[lum]++
        }
        return histogram
    }

    /**
     * Computes 1st and 99th percentile luminance bounds for histogram stretching.
     */
    fun computeContrastRange(histogram: IntArray, totalPixels: Int): Pair<Int, Int> {
        if (totalPixels <= 0) return 0 to 255
        val lowCutoff = (totalPixels * 0.01).roundToInt()
        val highCutoff = (totalPixels * 0.99).roundToInt()

        var minVal = 0
        var accumulated = 0
        for (i in 0..255) {
            accumulated += histogram[i]
            if (accumulated >= lowCutoff) {
                minVal = i
                break
            }
        }

        var maxVal = 255
        accumulated = 0
        for (i in 255 downTo 0) {
            accumulated += histogram[i]
            if (totalPixels - accumulated <= highCutoff) {
                maxVal = i
                break
            }
        }

        if (maxVal <= minVal) {
            return 0 to 255
        }
        return minVal to maxVal
    }

    /**
     * Calculates the optimal Otsu binarization threshold maximizing between-class variance.
     */
    fun computeOtsuThreshold(histogram: IntArray, totalPixels: Int): Int {
        if (totalPixels <= 0) return 128

        var sumAll = 0.0
        for (i in 0..255) {
            sumAll += i * histogram[i]
        }

        var sumBackground = 0.0
        var weightBackground = 0
        var maxVariance = -1.0
        var threshold = 128

        for (t in 0..255) {
            weightBackground += histogram[t]
            val weightForeground = totalPixels - weightBackground
            if (weightBackground > 0 && weightForeground > 0) {
                sumBackground += t * histogram[t]
                val meanBackground = sumBackground / weightBackground
                val meanForeground = (sumAll - sumBackground) / weightForeground

                val betweenClassVariance = weightBackground.toDouble() * weightForeground.toDouble() *
                    (meanBackground - meanForeground) * (meanBackground - meanForeground)

                if (betweenClassVariance > maxVariance) {
                    maxVariance = betweenClassVariance
                    threshold = t
                }
            }
        }
        return threshold
    }

    /**
     * Stretches pixel luminances linearly between [minVal] and [maxVal].
     */
    fun applyContrastStretch(pixels: IntArray, minVal: Int, maxVal: Int): IntArray {
        val range = (maxVal - minVal).coerceAtLeast(1)
        val result = IntArray(pixels.size)
        for (i in pixels.indices) {
            val p = pixels[i]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            val lum = ((r * 299 + g * 587 + b * 114) / 1000).coerceIn(0, 255)

            val stretched = (((lum - minVal).coerceAtLeast(0) * 255) / range).coerceIn(0, 255)
            result[i] = (0xFF shl 24) or (stretched shl 16) or (stretched shl 8) or stretched
        }
        return result
    }

    /**
     * Binarizes pixel array against [threshold].
     */
    fun applyThreshold(pixels: IntArray, threshold: Int): IntArray {
        val result = IntArray(pixels.size)
        for (i in pixels.indices) {
            val p = pixels[i]
            val lum = p and 0xFF
            val binary = if (lum >= threshold) 255 else 0
            result[i] = (0xFF shl 24) or (binary shl 16) or (binary shl 8) or binary
        }
        return result
    }

    /**
     * Downscales [source] if longer side > [MAX_LONGER_SIDE].
     */
    fun downscaleIfNecessary(source: Bitmap, maxSide: Int = MAX_LONGER_SIDE): Bitmap {
        val longer = max(source.width, source.height)
        if (longer <= maxSide) return source

        val factor = maxSide.toFloat() / longer.toFloat()
        val newW = (source.width * factor).roundToInt().coerceAtLeast(1)
        val newH = (source.height * factor).roundToInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(source, newW, newH, true)
        if (scaled != source && !source.isRecycled) {
            source.recycle()
        }
        return scaled
    }

    /**
     * Prepares a raw input bitmap for OCR recognition.
     */
    fun prepareForOcr(source: Bitmap, enhanceContrast: Boolean): Bitmap {
        val downscaled = downscaleIfNecessary(source)
        val grayscale = toGrayscale(downscaled)
        if (!enhanceContrast) return grayscale

        val width = grayscale.width
        val height = grayscale.height
        val totalPixels = width * height
        val pixels = IntArray(totalPixels)
        grayscale.getPixels(pixels, 0, width, 0, 0, width, height)

        val histogram = computeHistogram(pixels)
        val (minVal, maxVal) = computeContrastRange(histogram, totalPixels)
        val contrastRange = maxVal - minVal

        val processedPixels = if (contrastRange < LOW_CONTRAST_THRESHOLD) {
            val stretched = applyContrastStretch(pixels, minVal, maxVal)
            if (contrastRange < CRITICAL_LOW_CONTRAST_THRESHOLD) {
                val otsuThreshold = computeOtsuThreshold(histogram, totalPixels)
                applyThreshold(stretched, otsuThreshold)
            } else {
                stretched
            }
        } else {
            pixels
        }

        val resultBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        resultBitmap.setPixels(processedPixels, 0, width, 0, 0, width, height)
        if (!grayscale.isRecycled) {
            grayscale.recycle()
        }
        return resultBitmap
    }
}


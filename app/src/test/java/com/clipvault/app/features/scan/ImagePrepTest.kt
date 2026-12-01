package com.clipvault.app.features.scan

import androidx.exifinterface.media.ExifInterface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImagePrepTest {

    @Test
    fun computeSampleSize_normalDimensions_returnsOne() {
        val sample = ImagePrep.computeSampleSize(1920, 1080)
        assertEquals(1, sample)
    }

    @Test
    fun computeSampleSize_exceedsMaxLongerSide_computesPowerOfTwo() {
        // 4800 x 2000 -> longer side 4800 exceeds 2400
        val sample = ImagePrep.computeSampleSize(4800, 2000)
        assertEquals(2, sample)
    }

    @Test
    fun computeSampleSize_exceeds12Megapixels_computesProperDownsample() {
        // 5000 x 5000 = 25 MP > 12 MP
        val sample = ImagePrep.computeSampleSize(5000, 5000)
        assertTrue(sample >= 4)
    }

    @Test
    fun computeSampleSize_zeroOrNegative_returnsOne() {
        assertEquals(1, ImagePrep.computeSampleSize(0, 0))
        assertEquals(1, ImagePrep.computeSampleSize(-100, 500))
    }

    @Test
    fun exifOrientationToDegrees_mapsAllOrientationsCorrectly() {
        assertEquals(0f, ImagePrep.exifOrientationToDegrees(ExifInterface.ORIENTATION_NORMAL))
        assertEquals(90f, ImagePrep.exifOrientationToDegrees(ExifInterface.ORIENTATION_ROTATE_90))
        assertEquals(180f, ImagePrep.exifOrientationToDegrees(ExifInterface.ORIENTATION_ROTATE_180))
        assertEquals(270f, ImagePrep.exifOrientationToDegrees(ExifInterface.ORIENTATION_ROTATE_270))
        assertEquals(0f, ImagePrep.exifOrientationToDegrees(ExifInterface.ORIENTATION_UNDEFINED))
    }

    @Test
    fun computeHistogram_createsCorrectLuminanceBins() {
        // 0xFF000000 (black) and 0xFFFFFFFF (white)
        val pixels = intArrayOf(
            0xFF000000.toInt(),
            0xFFFFFFFF.toInt(),
        )
        val histogram = ImagePrep.computeHistogram(pixels)
        assertEquals(256, histogram.size)
        assertEquals(1, histogram[0])
        assertEquals(1, histogram[255])
    }

    @Test
    fun computeOtsuThreshold_bimodalDistribution_findsOptimalThreshold() {
        // Bimodal distribution: 100 pixels around lum 50, 100 pixels around lum 200
        val histogram = IntArray(256)
        histogram[50] = 100
        histogram[200] = 100
        val total = 200

        val threshold = ImagePrep.computeOtsuThreshold(histogram, total)
        assertTrue("Threshold $threshold should lie between 50 and 200", threshold in 50..200)
    }

    @Test
    fun computeContrastRange_extracts1stAnd99thPercentiles() {
        val histogram = IntArray(256)
        // 10 pixels at 10, 80 pixels at 128, 10 pixels at 240
        histogram[10] = 10
        histogram[128] = 80
        histogram[240] = 10
        val total = 100

        val (minVal, maxVal) = ImagePrep.computeContrastRange(histogram, total)
        assertTrue(minVal <= 128)
        assertTrue(maxVal >= 128)
    }

    @Test
    fun applyContrastStretch_mapsValuesLinearly() {
        val pixels = intArrayOf(
            0xFF323232.toInt(), // lum 50
            0xFFC8C8C8.toInt(), // lum 200
        )
        val stretched = ImagePrep.applyContrastStretch(pixels, minVal = 50, maxVal = 200)
        assertEquals(2, stretched.size)
        // Stretched min (50) becomes 0
        assertEquals(0, stretched[0] and 0xFF)
        // Stretched max (200) becomes 255
        assertEquals(255, stretched[1] and 0xFF)
    }
}


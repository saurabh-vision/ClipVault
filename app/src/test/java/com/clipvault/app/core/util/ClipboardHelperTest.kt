package com.clipvault.app.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ClipboardHelperTest {

    private lateinit var clipboardHelper: FakeClipboardHelper

    @Before
    fun setUp() {
        clipboardHelper = FakeClipboardHelper()
    }

    @Test
    fun copy_registersWrittenHash_toPreventFeedbackLoops() {
        val sampleText = "   Sensitive secret token   "
        val expectedHash = ContentHasher.sha256Hex(ContentHasher.normalize(sampleText))

        assertFalse(clipboardHelper.isLastWrittenHash(expectedHash))

        clipboardHelper.copy(sampleText, isSensitive = true)

        assertTrue(clipboardHelper.isLastWrittenHash(expectedHash))
        assertEquals(sampleText, clipboardHelper.lastCopiedText)
        assertTrue(clipboardHelper.lastCopiedSensitive)
    }

    @Test
    fun copy_apiBelow33_requestsSnackbarNotification() {
        clipboardHelper.simulatedApiLevel = 32
        val shouldNotify = clipboardHelper.copy("Test", isSensitive = false)
        assertTrue(shouldNotify)
    }

    @Test
    fun copy_api33AndAbove_suppressesSnackbarNotification() {
        clipboardHelper.simulatedApiLevel = 33
        val shouldNotify = clipboardHelper.copy("Test", isSensitive = false)
        assertFalse(shouldNotify)
    }
}


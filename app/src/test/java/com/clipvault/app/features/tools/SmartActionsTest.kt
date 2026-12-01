package com.clipvault.app.features.tools

import com.clipvault.app.data.local.entity.Clip
import com.clipvault.app.data.local.entity.ClipSource
import com.clipvault.app.data.local.entity.ClipType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartActionsTest {

    private fun clip(
        content: String,
        type: ClipType,
        isSensitive: Boolean = false,
        deletedAt: Long? = null,
    ): Clip = Clip(
        id = 1L,
        content = content,
        type = type,
        source = ClipSource.MANUAL,
        isSensitive = isSensitive,
        createdAt = 1_000L,
        updatedAt = 1_000L,
        deletedAt = deletedAt,
    )

    @Test
    fun actionsFor_returnsEmptyForSensitiveTrashedOtpAndIfsc() {
        assertTrue(SmartActions.actionsFor(clip("https://example.com", ClipType.URL, isSensitive = true)).isEmpty())
        assertTrue(SmartActions.actionsFor(clip("https://example.com", ClipType.URL, deletedAt = 500L)).isEmpty())
        assertTrue(SmartActions.actionsFor(clip("123456", ClipType.OTP)).isEmpty())
        assertTrue(SmartActions.actionsFor(clip("HDFC0001234", ClipType.IFSC)).isEmpty())
    }

    @Test
    fun actionsFor_urlIncludesCleanCopyOnlyWhenTrackingParamsExist() {
        val withTracker = SmartActions.actionsFor(clip("https://example.com/p?utm_source=x&id=1", ClipType.URL))
        assertEquals(2, withTracker.size)
        assertEquals(SmartActionType.OPEN_LINK, withTracker[0].type)
        assertEquals(SmartActionType.COPY_CLEAN_LINK, withTracker[1].type)
        assertEquals("https://example.com/p?id=1", withTracker[1].target)

        val cleanUrl = SmartActions.actionsFor(clip("https://example.com/p?id=1", ClipType.URL))
        assertEquals(1, cleanUrl.size)
        assertEquals(SmartActionType.OPEN_LINK, cleanUrl[0].type)
    }

    @Test
    fun actionsFor_upiParsesSafelyAndNeverPrefillsAmount() {
        val bareUpi = SmartActions.parseUpiPaymentInfo("alice@okaxis")!!
        assertEquals("alice@okaxis", bareUpi.payeeAddress)
        assertNull(bareUpi.amount)
        assertFalse(bareUpi.launchUri.contains("am="))

        val uriWithAmount = SmartActions.parseUpiPaymentInfo("upi://pay?pa=bob@icici&pn=Bob%20Shop&am=150.50&cu=INR")!!
        assertEquals("bob@icici", uriWithAmount.payeeAddress)
        assertEquals("Bob Shop", uriWithAmount.payeeName)
        assertEquals("150.50", uriWithAmount.amount)

        assertNull(SmartActions.parseUpiPaymentInfo("upi://pay?pn=MissingPayee&am=10"))
    }

    @Test
    fun actionsFor_trackingSupportsUpsOnlyAndDropsUnverifiedCarriers() {
        val ups = SmartActions.actionsFor(clip("1z999aa10123456784", ClipType.TRACKING))
        assertEquals(1, ups.size)
        assertEquals(SmartActionType.TRACK_UPS, ups[0].type)
        assertEquals("https://www.ups.com/track?tracknum=1Z999AA10123456784", ups[0].target)
        assertFalse(ups[0].isPrimaryEligible)

        val s10 = SmartActions.actionsFor(clip("EE123456789IN", ClipType.TRACKING))
        assertTrue(s10.isEmpty())

        val keyword = SmartActions.actionsFor(clip("AWB: ABCD12345678", ClipType.TRACKING))
        assertTrue(keyword.isEmpty())
    }

    @Test
    fun actionsFor_mapsSupportsValidCoordsAndShortTextAndRejectsInvalidCoords() {
        val validCoords = SmartActions.actionsFor(clip("37.7749, -122.4194", ClipType.TEXT))
        assertEquals(1, validCoords.size)
        assertEquals(SmartActionType.OPEN_COORDINATES, validCoords[0].type)

        assertNull(SmartActions.parseCoordinates("999, 999"))
        assertNull(SmartActions.parseCoordinates("91.0, 10.0"))
        assertNull(SmartActions.parseCoordinates("10.0, 181.0"))

        val shortText = SmartActions.actionsFor(clip("Central Park, NYC", ClipType.TEXT))
        assertEquals(1, shortText.size)
        assertEquals(SmartActionType.SEARCH_MAPS, shortText[0].type)

        val longText = SmartActions.actionsFor(clip("x".repeat(201), ClipType.TEXT))
        assertTrue(longText.isEmpty())
    }

    @Test
    fun intentValidator_enforcesSafeSchemesAndActions() {
        val dial = SmartIntentValidator.buildDialRequest("tel:+919876543210")
        assertNotNull(dial)
        assertEquals(SmartIntentValidator.ACTION_DIAL, dial!!.action)

        val sms = SmartIntentValidator.buildSmsRequest("smsto:+919876543210")
        assertEquals(SmartIntentValidator.ACTION_SENDTO, sms!!.action)
        assertTrue(sms.useChooser)

        val email = SmartIntentValidator.buildEmailRequest("mailto:hi@example.com")
        assertEquals(SmartIntentValidator.ACTION_SENDTO, email!!.action)
        assertTrue(email.useChooser)

        assertNull(SmartIntentValidator.buildOpenUrlRequest("javascript:alert(1)"))
        assertNull(SmartIntentValidator.buildOpenUrlRequest("intent://scan"))
        assertNull(SmartIntentValidator.buildOpenUrlRequest("file:///etc/hosts"))
        assertNull(SmartIntentValidator.buildOpenUrlRequest("content://settings"))
        assertNull(SmartIntentValidator.buildOpenUrlRequest("data:text/plain,hi"))
    }
}


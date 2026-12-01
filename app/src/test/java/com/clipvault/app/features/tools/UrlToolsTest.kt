package com.clipvault.app.features.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlToolsTest {

    @Test
    fun normalizeForOpen_allowsHttpAndHttpsAndDefaultsWwwAndBareDomains() {
        assertEquals(
            "https://example.com/path?a=1#frag",
            UrlTools.normalizeForOpen("https://example.com/path?a=1#frag"),
        )
        assertEquals("http://example.com", UrlTools.normalizeForOpen("HTTP://example.com"))
        assertEquals("https://www.example.com/test", UrlTools.normalizeForOpen("  www.example.com/test  "))
        assertEquals("https://example.org/docs", UrlTools.normalizeForOpen("example.org/docs"))
        assertEquals("https://example.com:8443/app", UrlTools.normalizeForOpen("example.com:8443/app"))
        assertEquals("http://192.168.1.10:8080/", UrlTools.normalizeForOpen("http://192.168.1.10:8080/"))
        assertEquals("https://[::1]:8080/path", UrlTools.normalizeForOpen("[::1]:8080/path"))
    }

    @Test
    fun normalizeForOpen_rejectsDangerousSchemesAndMalformedUrls() {
        assertNull(UrlTools.normalizeForOpen("javascript:alert(1)"))
        assertNull(UrlTools.normalizeForOpen("intent:#Intent;scheme=http;end"))
        assertNull(UrlTools.normalizeForOpen("file:///etc/passwd"))
        assertNull(UrlTools.normalizeForOpen("content://com.android.contacts/contacts"))
        assertNull(UrlTools.normalizeForOpen("data:text/html,<script>alert(1)</script>"))
        assertNull(UrlTools.normalizeForOpen("tel:+1234567890"))
        assertNull(UrlTools.normalizeForOpen("https://example.com/a\nb"))
        assertNull(UrlTools.normalizeForOpen("just a word"))
        assertNull(UrlTools.normalizeForOpen(""))
    }

    @Test
    fun removeTrackingParams_removesKnownTrackersWhilePreservingOrderDuplicatesEncodingAndFragment() {
        val raw = "https://example.com/search?tag=alpha%20beta" +
            "&utm_source=news&si=abc123&tag=gamma&ref=home&fbclid=xyz#section-2"
        val cleaned = UrlTools.removeTrackingParams(raw)

        assertEquals(
            "https://example.com/search?tag=alpha%20beta&si=abc123&tag=gamma&ref=home#section-2",
            cleaned,
        )
        assertTrue(UrlTools.hasTrackingParams(raw))
        assertFalse(UrlTools.hasTrackingParams(cleaned))
    }

    @Test
    fun removeTrackingParams_removesAllTrackersAndQuestionMarkSafely() {
        val raw = "https://shop.example.com/item?gclid=123&utm_medium=cpc&mc_cid=9#top"
        assertEquals("https://shop.example.com/item#top", UrlTools.removeTrackingParams(raw))

        val extraTrackers = "https://x.com/p?dclid=1&msclkid=2&mc_eid=3&igshid=4" +
            "&yclid=5&_hsenc=6&_hsmi=7&ref_src=8&ref_url=9&keep=ok"
        assertEquals("https://x.com/p?keep=ok", UrlTools.removeTrackingParams(extraTrackers))
    }

    @Test
    fun stripTrackingInText_cleansMultipleUrlsWithoutTouchingSurroundingText() {
        val text = "Read (https://a.com/x?utm_source=t&id=7), or www.b.org/y?fbclid=99."
        val (cleaned, modifiedCount) = UrlTools.stripTrackingInText(text)

        assertEquals(2, modifiedCount)
        assertEquals("Read (https://a.com/x?id=7), or www.b.org/y.", cleaned)
    }

    @Test
    fun assessUrl_detectsLookalikeHeuristicsAndIgnoresCleanSingleScriptDomains() {
        val clean = UrlTools.assessUrl("https://example.com/login")
        assertTrue(clean.risks.isEmpty())

        val singleScriptIdn = UrlTools.assessUrl("https://пример.рф/путь")
        assertTrue(singleScriptIdn.risks.isEmpty())

        val punycodeMixed = UrlTools.assessUrl("https://xn--pypal-4ve.com/login")
        assertTrue(UrlRisk.PUNYCODE_HOST in punycodeMixed.risks)
        assertTrue(UrlRisk.MIXED_SCRIPT_HOST in punycodeMixed.risks)

        val cyrillicLatin = UrlTools.assessUrl("https://\u0430pple.com")
        assertTrue(UrlRisk.MIXED_SCRIPT_HOST in cyrillicLatin.risks)

        val userInfo = UrlTools.assessUrl("https://google.com@evil.example.com/phish")
        assertTrue(UrlRisk.USERINFO_IN_URL in userInfo.risks)

        val ipPort = UrlTools.assessUrl("https://192.168.0.55:8443/admin")
        assertTrue(UrlRisk.IP_HOST in ipPort.risks)
        assertTrue(UrlRisk.NON_STANDARD_PORT in ipPort.risks)

        val standardPort = UrlTools.assessUrl("https://example.com:443/ok")
        assertFalse(UrlRisk.NON_STANDARD_PORT in standardPort.risks)
    }
}

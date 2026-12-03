package com.clipvault.app.features.scan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QrClassifierTest {

    @Test
    fun classify_otpAuthTotp_classifiesCorrectly() {
        val uri = "otpauth://totp/Example:alice@google.com?secret=JBSWY3DPEHPK3PXP&issuer=Example"
        val result = QrClassifier.classify(uri)
        assertTrue(result is QrContent.OtpAuthTotp)
        val totp = result as QrContent.OtpAuthTotp
        assertEquals("Example", totp.parsed.issuer)
        assertEquals("alice@google.com", totp.parsed.accountName)
        assertTrue(result.isSecretBearing)
    }

    @Test
    fun classify_otpAuthHotp_returnsUnsupported() {
        val uri = "otpauth://hotp/Example:user?secret=JBSWY3DPEHPK3PXP&counter=1"
        val result = QrClassifier.classify(uri)
        assertTrue(result is QrContent.Unsupported)
    }

    @Test
    fun classify_otpAuthMigration_classifiesCorrectly() {
        val uri = "otpauth-migration://offline?data=dummydata"
        val result = QrClassifier.classify(uri)
        assertTrue(result is QrContent.OtpAuthMigration)
        assertTrue(result.isSecretBearing)
    }

    @Test
    fun classify_wifi_withEscapedCharacters_parsesCorrectly() {
        val raw = "WIFI:S:My\\;Home\\:Net;T:WPA;P:P\\;ass\\\\word;H:true;;"
        val result = QrClassifier.classify(raw)
        assertTrue(result is QrContent.Wifi)
        val wifi = result as QrContent.Wifi
        assertEquals("My;Home:Net", wifi.ssid)
        assertEquals("P;ass\\word", wifi.password)
        assertEquals(WifiSecurity.WPA_WPA2, wifi.security)
        assertTrue(wifi.hidden)
        assertTrue(result.isSecretBearing)
    }

    @Test
    fun classify_wifi_openNetwork_isNotSecretBearing() {
        val raw = "WIFI:S:OpenCafe;T:nopass;;;"
        val result = QrClassifier.classify(raw)
        assertTrue(result is QrContent.Wifi)
        val wifi = result as QrContent.Wifi
        assertEquals("OpenCafe", wifi.ssid)
        assertEquals(null, wifi.password)
        assertEquals(WifiSecurity.OPEN, wifi.security)
        assertFalse(result.isSecretBearing)
    }

    @Test
    fun classify_upi_parsesPayeeAndAmount() {
        val raw = "upi://pay?pa=merchant@upi&pn=GroceryStore&am=150.50&cu=INR"
        val result = QrClassifier.classify(raw)
        assertTrue(result is QrContent.Upi)
        val upi = result as QrContent.Upi
        assertEquals("merchant@upi", upi.payee)
        assertEquals("GroceryStore", upi.name)
        assertEquals("150.50", upi.amount)
        assertFalse(result.isSecretBearing)
    }

    @Test
    fun classify_url_https_classifiesUrl() {
        val raw = "https://sub.example.com/login?param=1"
        val result = QrClassifier.classify(raw)
        assertTrue(result is QrContent.Url)
        val url = result as QrContent.Url
        assertEquals("sub.example.com", url.host)
        assertFalse(result.isSecretBearing)
    }

    @Test
    fun classify_phone_classifiesTel() {
        val raw = "tel:+18005550199"
        val result = QrClassifier.classify(raw)
        assertTrue(result is QrContent.Phone)
        val phone = result as QrContent.Phone
        assertEquals("+18005550199", phone.number)
    }

    @Test
    fun classify_sms_classifiesSmsWithBody() {
        val raw = "smsto:+18005550199:Hello there"
        val result = QrClassifier.classify(raw)
        assertTrue(result is QrContent.Sms)
        val sms = result as QrContent.Sms
        assertEquals("+18005550199", sms.number)
        assertEquals("Hello there", sms.body)
    }

    @Test
    fun classify_email_classifiesMailtoWithSubject() {
        val raw = "mailto:support@example.com?subject=Need%20Help&body=Details"
        val result = QrClassifier.classify(raw)
        assertTrue(result is QrContent.Email)
        val email = result as QrContent.Email
        assertEquals("support@example.com", email.address)
        assertEquals("Need Help", email.subject)
        assertEquals("Details", email.body)
    }

    @Test
    fun classify_geo_parsesCoordinates() {
        val raw = "geo:37.7749,-122.4194?q=San+Francisco"
        val result = QrClassifier.classify(raw)
        assertTrue(result is QrContent.Geo)
        val geo = result as QrContent.Geo
        assertEquals(37.7749, geo.latitude, 0.0001)
        assertEquals(-122.4194, geo.longitude, 0.0001)
        assertEquals("San Francisco", geo.query)
    }

    @Test
    fun classify_plainText_arbitraryString() {
        val raw = "Just a regular note with multiple words."
        val result = QrClassifier.classify(raw)
        assertTrue(result is QrContent.PlainText)
        assertEquals(raw, (result as QrContent.PlainText).text)
    }

    @Test
    fun classify_oversizedPayload_returnsUnsupported() {
        val raw = "a".repeat(QrClassifier.MAX_PAYLOAD_LENGTH + 1)
        val result = QrClassifier.classify(raw)
        assertTrue(result is QrContent.Unsupported)
    }

    @Test
    fun classify_emptyPayload_returnsPlainText() {
        val result = QrClassifier.classify("")
        assertTrue(result is QrContent.PlainText)
        assertEquals("", (result as QrContent.PlainText).text)
    }

    @Test
    fun classify_vcard_fallsBackToPlainText() {
        val vcard = "BEGIN:VCARD\nVERSION:3.0\nFN:Asha\nEND:VCARD"
        val result = QrClassifier.classify(vcard)
        assertTrue(result is QrContent.PlainText)
        assertEquals(vcard, (result as QrContent.PlainText).text)
    }
}


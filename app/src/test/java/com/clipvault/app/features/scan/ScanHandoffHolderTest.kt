package com.clipvault.app.features.scan

import com.clipvault.app.features.totp.TotpConfig
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ScanHandoffHolderTest {

    @Before
    @After
    fun setUpAndTearDown() {
        ScanHandoffHolder.wipe()
    }

    @Test
    fun storeAndConsume_validToken_returnsPayloadAndWipes() {
        val payload = ScanHandoffPayload.LoginDraft(
            secret = "JBSWY3DPEHPK3PXP",
            issuer = "Acme",
            account = "alice",
            config = TotpConfig(),
            title = "Acme (alice)",
        )

        val token = ScanHandoffHolder.store(payload, now = 1000L)
        assertNotNull(token)
        assertTrue(ScanHandoffHolder.hasPendingEntry(now = 1000L))

        // Peek does not consume
        val peeked = ScanHandoffHolder.peek(token, now = 1050L)
        assertEquals(payload, peeked)
        assertTrue(ScanHandoffHolder.hasPendingEntry(now = 1050L))

        // Consume returns payload and wipes slot
        val consumed = ScanHandoffHolder.consume(token, now = 1100L)
        assertEquals(payload, consumed)
        assertFalse(ScanHandoffHolder.hasPendingEntry(now = 1100L))

        // Subsequent consume returns null
        assertNull(ScanHandoffHolder.consume(token, now = 1100L))
    }

    @Test
    fun store_secondCall_overwritesFirstEntry() {
        val payload1 = ScanHandoffPayload.MigrationDraft(uris = listOf("otpauth-migration://1"))
        val payload2 = ScanHandoffPayload.MigrationDraft(uris = listOf("otpauth-migration://2"))

        val token1 = ScanHandoffHolder.store(payload1, now = 1000L)
        val token2 = ScanHandoffHolder.store(payload2, now = 1100L)

        // token1 is replaced and invalid
        assertNull(ScanHandoffHolder.consume(token1, now = 1200L))
        assertEquals(payload2, ScanHandoffHolder.consume(token2, now = 1200L))
    }

    @Test
    fun consume_expiredToken_returnsNullAndWipes() {
        val payload = ScanHandoffPayload.WifiDraft(
            ssid = "MyWifi",
            password = "SecretPassword",
            security = "WPA_WPA2",
            hidden = false,
        )

        val token = ScanHandoffHolder.store(payload, now = 1000L)
        // 2 minutes TTL = 120,000ms. After 120,001ms it is expired
        val expiredTime = 1000L + ScanHandoffEntry.DEFAULT_TTL_MILLIS + 1L

        assertFalse(ScanHandoffHolder.hasPendingEntry(now = expiredTime))
        assertNull(ScanHandoffHolder.peek(token, now = expiredTime))
        assertNull(ScanHandoffHolder.consume(token, now = expiredTime))
    }

    @Test
    fun wipe_clearsEntryImmediately() {
        val payload = ScanHandoffPayload.MigrationDraft(uris = emptyList())
        val token = ScanHandoffHolder.store(payload, now = 1000L)
        ScanHandoffHolder.wipe()

        assertFalse(ScanHandoffHolder.hasPendingEntry(now = 1000L))
        assertNull(ScanHandoffHolder.consume(token, now = 1000L))
    }
}


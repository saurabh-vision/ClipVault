package com.clipvault.app.features.autofill

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PendingSaveHolderTest {

    @After
    fun tearDown() {
        PendingSaveHolder.clear()
    }

    @Test
    fun `store and retrieveAndWipe single-slot lifecycle`() {
        val identity = RequestIdentity("com.example.app", "example.com", "https")
        val now = 1_000_000L

        val token = PendingSaveHolder.store(identity, "alice", "secret123", now)
        assertNotNull(token)

        val retrieved = PendingSaveHolder.retrieveAndWipe(token, now + 1000)
        assertNotNull(retrieved)
        assertEquals("alice", retrieved?.username)
        assertEquals("secret123", retrieved?.password)
        assertEquals("example.com", retrieved?.identity?.webDomain)

        // Single-use: subsequent retrieve returns null
        val secondRetrieve = PendingSaveHolder.retrieveAndWipe(token, now + 2000)
        assertNull(secondRetrieve)
    }

    @Test
    fun `retrieveAndWipe returns null on token mismatch`() {
        val identity = RequestIdentity("com.example.app")
        val token = PendingSaveHolder.store(identity, "bob", "pwd", 1000L)

        val retrievedWrong = PendingSaveHolder.retrieveAndWipe("wrong-token", 1500L)
        assertNull(retrievedWrong)

        // Valid token remains accessible
        val retrievedValid = PendingSaveHolder.retrieveAndWipe(token, 1600L)
        assertNotNull(retrievedValid)
    }

    @Test
    fun `entries expire after 2 minutes TTL`() {
        val identity = RequestIdentity("com.example.app")
        val start = 1_000_000L
        val token = PendingSaveHolder.store(identity, "charlie", "pwd", start)

        // At 1 minute 59 seconds: not expired
        val peekValid = PendingSaveHolder.peek(token, start + 119_000L)
        assertNotNull(peekValid)

        // At 2 minutes 1 second: expired
        val retrieveExpired = PendingSaveHolder.retrieveAndWipe(token, start + 121_000L)
        assertNull(retrieveExpired)
    }

    @Test
    fun `clear immediately wipes pending entry`() {
        val identity = RequestIdentity("com.example.app")
        val token = PendingSaveHolder.store(identity, "dave", "pwd", 1000L)
        PendingSaveHolder.clear()

        assertNull(PendingSaveHolder.retrieveAndWipe(token, 1000L))
    }
}


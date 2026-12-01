package com.clipvault.app.features.autofill

import com.clipvault.app.features.vault.LoginPayload
import com.clipvault.app.features.vault.VaultEntryType
import com.clipvault.app.features.vault.VaultError
import com.clipvault.app.features.vault.VaultValidation
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkedAppsPayloadTest {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    @Test
    fun `old JSON without linkedApps parses cleanly with empty list`() {
        val oldJson = """
            {
                "username": "user123",
                "password": "secretPassword",
                "urls": ["https://example.com"]
            }
        """.trimIndent()

        val parsed = json.decodeFromString(LoginPayload.serializer(), oldJson)
        assertEquals("user123", parsed.username)
        assertEquals("secretPassword", parsed.password)
        assertEquals(listOf("https://example.com"), parsed.urls)
        assertTrue(parsed.linkedApps.isEmpty())
    }

    @Test
    fun `new JSON with linkedApps serializes and deserializes cleanly`() {
        val payload = LoginPayload(
            username = "alice",
            password = "pwd",
            linkedApps = listOf("com.example.bank", "com.example.auth"),
        )

        val serialized = json.encodeToString(LoginPayload.serializer(), payload)
        val deserialized = json.decodeFromString(LoginPayload.serializer(), serialized)

        assertEquals(payload.username, deserialized.username)
        assertEquals(payload.linkedApps, deserialized.linkedApps)
    }

    @Test
    fun `toString redacts secrets`() {
        val payload = LoginPayload(
            username = "alice",
            password = "superSecretPassword",
            linkedApps = listOf("com.example.bank"),
        )
        val stringRep = payload.toString()

        assertFalse(stringRep.contains("superSecretPassword"))
        assertFalse(stringRep.contains("alice"))
        assertEquals("LoginPayload(<redacted>)", stringRep)
    }

    @Test
    fun `validation enforces valid package names and 10 package limit`() {
        val validPayload = LoginPayload(
            username = "alice",
            password = "pwd",
            linkedApps = listOf("com.valid.app", "org.example_app.test"),
        )
        val dummyBytes = ByteArray(10)

        assertNull(VaultValidation.validate("Title", validPayload, dummyBytes))

        // Invalid package name syntax
        val invalidPkgPayload = LoginPayload(
            username = "alice",
            password = "pwd",
            linkedApps = listOf("123invalid"),
        )
        val invalidErr = VaultValidation.validate("Title", invalidPkgPayload, dummyBytes)
        assertNotNull(invalidErr)
        assertTrue(invalidErr is VaultError.ValidationFailed)

        // Exceeding 10 apps limit
        val tooManyAppsPayload = LoginPayload(
            username = "alice",
            password = "pwd",
            linkedApps = (1..11).map { "com.example.app$it" },
        )
        val limitErr = VaultValidation.validate("Title", tooManyAppsPayload, dummyBytes)
        assertNotNull(limitErr)
    }
}


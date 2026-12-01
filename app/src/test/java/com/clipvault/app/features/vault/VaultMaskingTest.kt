package com.clipvault.app.features.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VaultMaskingTest {

    @Test
    fun maskUsername_nullOrBlank_returnsNull() {
        assertNull(VaultMasking.maskUsername(null))
        assertNull(VaultMasking.maskUsername(""))
        assertNull(VaultMasking.maskUsername("   "))
    }

    @Test
    fun maskUsername_standardUsername_masksAfterFirstChar() {
        assertEquals("a***", VaultMasking.maskUsername("alice"))
        assertEquals("b***", VaultMasking.maskUsername("bob"))
        assertEquals("x***", VaultMasking.maskUsername("x"))
    }

    @Test
    fun maskUsername_emailAddress_masksLocalPartPreservingDomain() {
        assertEquals("a***@example.com", VaultMasking.maskUsername("alice@example.com"))
        assertEquals("j***@sub.corp.org", VaultMasking.maskUsername("john.doe@sub.corp.org"))
        assertEquals("z***@z.com", VaultMasking.maskUsername("z@z.com"))
    }

    @Test
    fun maskUsername_unicodeAndEmoji_handlesSurrogatePairsCorrectly() {
        assertEquals("é***", VaultMasking.maskUsername("étoile"))
        assertEquals("👤***", VaultMasking.maskUsername("👤admin"))
        assertEquals("🚀***", VaultMasking.maskUsername("🚀astronaut"))
    }

    @Test
    fun maskCardNumber_nullOrBlank_returnsNull() {
        assertNull(VaultMasking.maskCardNumber(null))
        assertNull(VaultMasking.maskCardNumber(""))
        assertNull(VaultMasking.maskCardNumber("   "))
    }

    @Test
    fun maskCardNumber_validCard_formatsWithLast4Digits() {
        assertEquals("•••• 1234", VaultMasking.maskCardNumber("4111 2222 3333 1234"))
        assertEquals("•••• 4321", VaultMasking.maskCardNumber("4111222233334321"))
        assertEquals("•••• 9999", VaultMasking.maskCardNumber("3782-822463-19999"))
    }

    @Test
    fun maskCardNumber_veryShortDigits_returnsDotsOnly() {
        assertEquals("••••", VaultMasking.maskCardNumber("1234"))
        assertEquals("••••", VaultMasking.maskCardNumber("12"))
    }

    @Test
    fun maskWifi_returnsTrimmedSsid() {
        assertNull(VaultMasking.maskWifi(null))
        assertNull(VaultMasking.maskWifi(""))
        assertEquals("MyHomeWifi", VaultMasking.maskWifi("MyHomeWifi"))
        assertEquals("SpaceNetwork", VaultMasking.maskWifi("  SpaceNetwork  "))
    }

    @Test
    fun maskIdentity_returnsTrimmedLabel() {
        assertNull(VaultMasking.maskIdentity(null))
        assertNull(VaultMasking.maskIdentity("   "))
        assertEquals("Passport", VaultMasking.maskIdentity("Passport"))
        assertEquals("Driver License", VaultMasking.maskIdentity(" Driver License "))
    }
}


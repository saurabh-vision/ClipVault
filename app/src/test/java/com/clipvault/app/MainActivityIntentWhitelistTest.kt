package com.clipvault.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MainActivityIntentWhitelistTest {

    private val appPackage = "com.clipvault.app"

    @Test
    fun resolveWhitelistedAction_scanAction_allowed() {
        val resolved = MainActivity.resolveWhitelistedAction(
            action = MainActivity.ACTION_SCAN,
            targetPackage = appPackage,
            callingPackage = appPackage,
        )
        assertEquals(MainActivity.ACTION_SCAN, resolved)
    }

    @Test
    fun resolveWhitelistedAction_addClipAction_allowed() {
        val resolved = MainActivity.resolveWhitelistedAction(
            action = MainActivity.ACTION_ADD_CLIP,
            targetPackage = appPackage,
            callingPackage = null, // system launcher / tile / widget
        )
        assertEquals(MainActivity.ACTION_ADD_CLIP, resolved)
    }

    @Test
    fun resolveWhitelistedAction_foreignCallingPackage_rejected() {
        val resolved = MainActivity.resolveWhitelistedAction(
            action = MainActivity.ACTION_SCAN,
            targetPackage = appPackage,
            callingPackage = "com.malicious.app",
        )
        assertNull(resolved)
    }

    @Test
    fun resolveWhitelistedAction_arbitraryAction_rejected() {
        val resolved = MainActivity.resolveWhitelistedAction(
            action = "android.intent.action.VIEW",
            targetPackage = appPackage,
            callingPackage = null,
        )
        assertNull(resolved)
    }

    @Test
    fun resolveWhitelistedAction_nullAction_rejected() {
        val resolved = MainActivity.resolveWhitelistedAction(
            action = null,
            targetPackage = appPackage,
            callingPackage = null,
        )
        assertNull(resolved)
    }
}


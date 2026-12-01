package com.clipvault.app.features.stats

import com.clipvault.app.features.privacy.ComponentType
import com.clipvault.app.features.privacy.DeclaredComponent
import com.clipvault.app.features.privacy.PackageSnapshot
import com.clipvault.app.features.privacy.PrivacyCategory
import com.clipvault.app.features.privacy.PrivacyCheck
import com.clipvault.app.features.privacy.PrivacyCheckStatus
import com.clipvault.app.features.privacy.RequestedPermission
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareCardPlanTest {

    private fun createSampleSnapshot(): PackageSnapshot = PackageSnapshot(
        packageName = "com.clipvault.app",
        versionName = "1.0.0",
        versionCode = 1L,
        requestedPermissions = listOf(RequestedPermission("android.permission.USE_BIOMETRIC", true)),
        declaredComponents = listOf(DeclaredComponent(ComponentType.ACTIVITY, "com.clipvault.app.MainActivity", true)),
        signingCertificateSha256 = "12:34:56:78:90:AB:CD:EF",
        hasMultipleSigners = false,
        isDebuggable = false,
        allowBackup = false,
        buildType = "release",
        flavor = "standard",
        installerPackage = "com.android.vending",
        minSdk = 26,
        targetSdk = 35,
        sourceDir = "/data/app/com.clipvault.app/base.apk",
        installedApkSizeBytes = 10_000_000L,
    )

    private fun createPassingChecks(): List<PrivacyCheck> = listOf(
        PrivacyCheck("NO_INTERNET_PERMISSION", PrivacyCheckStatus.PASS, PrivacyCategory.NETWORK, 0, emptyList(), 0),
        PrivacyCheck("NO_ANALYTICS_COMPONENTS", PrivacyCheckStatus.PASS, PrivacyCategory.COMPONENTS, 0, emptyList(), 0),
        PrivacyCheck("DATABASE_ENCRYPTED", PrivacyCheckStatus.PASS, PrivacyCategory.DATA, 0, emptyList(), 0),
        PrivacyCheck("BACKUP_DISABLED", PrivacyCheckStatus.PASS, PrivacyCategory.BUILD, 0, emptyList(), 0),
    )

    @Test
    fun createPrivacyPlan_containsOnlyAllowlistedData() {
        val plan = ShareCardPlanGenerator.createPrivacyPlan(
            snapshot = createSampleSnapshot(),
            checks = createPassingChecks(),
            repoUrl = "https://github.com/example/clipvault",
            theme = CardTheme.DARK,
        )

        assertEquals(ShareCardType.PRIVACY, plan.type)
        assertEquals("ClipVault", plan.title)
        assertTrue(plan.subtitle?.contains("1.0.0") == true)
        assertTrue(plan.lines.contains("No internet permission in manifest"))
        assertTrue(plan.lines.contains("No ads. No analytics libraries (build-checked)"))
        assertTrue(plan.lines.contains("Local database encrypted with SQLCipher"))
        assertTrue(plan.lines.contains("Source: https://github.com/example/clipvault"))

        // Strictly verify zero user data / zero private fields
        assertFalse(plan.lines.any { it.contains("password", ignoreCase = true) })
        assertFalse(plan.lines.any { it.contains("token", ignoreCase = true) })
        assertFalse(plan.lines.any { it.contains("secret", ignoreCase = true) && !it.contains("GPL") })
    }

    @Test
    fun createStatsPlan_containsOnlyAggregateNumbersAndUnits() {
        val totals = StatsPeriodTotals(
            captured = 150,
            merged = 25,
            expiredDeleted = 10,
            clipboardAutoCleared = 5,
            sensitiveBlocked = 12,
            shared = 8,
        )

        val plan = ShareCardPlanGenerator.createStatsPlan(
            monthLabel = "November 2026",
            totals = totals,
            totalActiveClips = 42,
            storageSize = "1.2 MB",
            theme = CardTheme.AMOLED,
        )

        assertEquals(ShareCardType.STATS, plan.type)
        assertEquals("ClipVault Statistics", plan.title)
        assertEquals("November 2026", plan.subtitle)
        assertEquals(CardPalettes.AMOLED_BG, plan.backgroundColor)

        val tileMap = plan.statTiles.toMap()
        assertEquals("150", tileMap["Clips Saved"])
        assertEquals("25", tileMap["Duplicates Merged"])
        assertEquals("10", tileMap["OTPs Auto-Deleted"])
        assertEquals("5", tileMap["Clipboard Clears"])
        assertEquals("12", tileMap["Sensitive Kept Out"])
        assertEquals("1.2 MB", tileMap["Database Footprint"])

        // Invariant: zero clip text, zero folder names, zero vault counts
        assertTrue(plan.lines.isEmpty())
        assertFalse(plan.footer.contains("vault", ignoreCase = true))
    }

    @Test
    fun themePalettes_applyCorrectColorCodes() {
        val lightPlan = ShareCardPlanGenerator.createPrivacyPlan(
            createSampleSnapshot(),
            emptyList(),
            "",
            CardTheme.LIGHT,
        )
        assertEquals(CardPalettes.LIGHT_BG, lightPlan.backgroundColor)
        assertEquals(CardPalettes.LIGHT_TEXT, lightPlan.textColor)

        val darkPlan = ShareCardPlanGenerator.createPrivacyPlan(
            createSampleSnapshot(),
            emptyList(),
            "",
            CardTheme.DARK,
        )
        assertEquals(CardPalettes.DARK_BG, darkPlan.backgroundColor)
        assertEquals(CardPalettes.DARK_TEXT, darkPlan.textColor)

        val amoledPlan = ShareCardPlanGenerator.createPrivacyPlan(
            createSampleSnapshot(),
            emptyList(),
            "",
            CardTheme.AMOLED,
        )
        assertEquals(CardPalettes.AMOLED_BG, amoledPlan.backgroundColor)
        assertEquals(CardPalettes.AMOLED_TEXT, amoledPlan.textColor)
    }
}


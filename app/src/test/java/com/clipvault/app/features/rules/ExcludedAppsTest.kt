package com.clipvault.app.features.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExcludedAppsTest {

    @Test
    fun suggestedApps_areValidAndExcludePlayServicesAndKeepassXc() {
        assertEquals(17, ExcludedApps.SUGGESTED_EXCLUDED_APPS.size)
        val packages = ExcludedApps.SUGGESTED_EXCLUDED_APPS.map { it.packageName }.toSet()
        assertFalse("com.google.android.gms" in packages)
        assertFalse(packages.any { it.contains("keepassxc", ignoreCase = true) })
        assertTrue("com.google.android.apps.credentialmanager" in packages)
        assertTrue(ExcludedApps.SUGGESTED_EXCLUDED_APPS.all { ExcludedApps.isValidPackageName(it.packageName) })
    }

    @Test
    fun validatePackageInput_rejectsBlankInvalidSelfDuplicateAndOverLimit() {
        assertEquals(
            PackageValidationError.BLANK,
            ExcludedApps.validatePackageInput("   ", emptySet()),
        )
        assertEquals(
            PackageValidationError.INVALID_SYNTAX,
            ExcludedApps.validatePackageInput("singleword", emptySet()),
        )
        assertEquals(
            PackageValidationError.INVALID_SYNTAX,
            ExcludedApps.validatePackageInput("com.123bad.app", emptySet()),
        )
        assertEquals(
            PackageValidationError.SELF_EXCLUDED,
            ExcludedApps.validatePackageInput("com.clipvault.app", emptySet()),
        )
        assertEquals(
            PackageValidationError.SELF_EXCLUDED,
            ExcludedApps.validatePackageInput("com.clipvault.app.debug", emptySet(), "com.clipvault.app.debug"),
        )
        assertEquals(
            PackageValidationError.ALREADY_EXCLUDED,
            ExcludedApps.validatePackageInput("com.x8bit.bitwarden", setOf("com.x8bit.bitwarden")),
        )

        val fullSet = (1..ExcludedApps.MAX_EXCLUDED_PACKAGES).map { "com.example.app$it" }.toSet()
        assertEquals(
            PackageValidationError.LIMIT_REACHED,
            ExcludedApps.validatePackageInput("com.example.extra", fullSet),
        )
        assertNull(ExcludedApps.validatePackageInput("com.example.valid", emptySet()))
    }

    @Test
    fun sanitizeStoredPackages_andFilterInstalledSuggested_workAccurately() {
        val sanitized = ExcludedApps.sanitizeStoredPackages(
            setOf(" com.x8bit.bitwarden ", "invalid", "com.clipvault.app", "net.one97.paytm"),
        )
        assertEquals(setOf("com.x8bit.bitwarden", "net.one97.paytm"), sanitized)

        val installed = listOf(
            InstalledAppInfo("com.x8bit.bitwarden", "Bitwarden"),
            InstalledAppInfo("com.phonepe.app", ""),
            InstalledAppInfo("com.clipvault.app", "ClipVault"),
            InstalledAppInfo("com.example.other", "Other"),
        )
        val filtered = ExcludedApps.filterInstalledSuggested(
            installedApps = installed,
            alreadyExcluded = setOf("com.x8bit.bitwarden"),
            selfPackageName = "com.clipvault.app",
        )
        assertEquals(1, filtered.size)
        assertEquals("com.phonepe.app", filtered.first().packageName)
        assertEquals("PhonePe", filtered.first().label)
    }

    @Test
    fun isAppExcluded_matchesExactPackageOnly() {
        assertTrue(ExcludedApps.isAppExcluded("com.phonepe.app", setOf("com.phonepe.app")))
        assertFalse(ExcludedApps.isAppExcluded("com.phonepe.app.beta", setOf("com.phonepe.app")))
        assertFalse(ExcludedApps.isAppExcluded(null, setOf("com.phonepe.app")))
    }
}


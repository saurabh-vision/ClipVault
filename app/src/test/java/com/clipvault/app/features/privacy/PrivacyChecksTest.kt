package com.clipvault.app.features.privacy

import com.clipvault.app.data.local.migration.DatabaseHeaderType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivacyChecksTest {

    private fun createCleanSnapshot(): PackageSnapshot = PackageSnapshot(
        packageName = "com.clipvault.app",
        versionName = "1.0.0",
        versionCode = 1L,
        requestedPermissions = listOf(
            RequestedPermission("android.permission.USE_BIOMETRIC", true),
        ),
        declaredComponents = listOf(
            DeclaredComponent(ComponentType.ACTIVITY, "com.clipvault.app.MainActivity", true),
            DeclaredComponent(ComponentType.ACTIVITY, "com.clipvault.app.ui.share.ShareReceiverActivity", true),
            DeclaredComponent(ComponentType.SERVICE, "com.clipvault.app.service.ClipKeyboardService", true),
            DeclaredComponent(ComponentType.SERVICE, "com.clipvault.app.service.ClipAutofillService", true),
            DeclaredComponent(
                ComponentType.ACTIVITY,
                "com.clipvault.app.features.autofill.AutofillAuthActivity",
                false,
            ),
        ),
        signingCertificateSha256 =
            "12:34:56:78:90:AB:CD:EF:12:34:56:78:90:AB:CD:EF:12:34:56:78:90:AB:CD:EF:12:34:56:78:90:AB:CD:EF",
        hasMultipleSigners = false,
        isDebuggable = false,
        allowBackup = false,
        buildType = "release",
        flavor = "standard",
        installerPackage = "com.android.vending",
        minSdk = 26,
        targetSdk = 35,
        sourceDir = "/data/app/com.clipvault.app/base.apk",
        installedApkSizeBytes = 15_000_000L,
    )

    @Test
    fun cleanSnapshot_evaluatesAllPass() {
        val snapshot = createCleanSnapshot()
        val checks = PrivacyCheckEvaluator.evaluate(
            snapshot = snapshot,
            isDatabaseReady = true,
            dbHeaderType = DatabaseHeaderType.ENCRYPTED_OR_OTHER,
            hasDependencyReport = true,
            isDependencyReportClean = true,
            dependencyCount = 116,
        )

        assertEquals(10, checks.size)
        val nonPass = checks.filter { it.status != PrivacyCheckStatus.PASS && it.status != PrivacyCheckStatus.INFO }
        assertTrue("Expected all checks to pass, but found: $nonPass", nonPass.isEmpty())

        val summary = PrivacyCheckEvaluator.computeSummary(checks)
        assertEquals(PrivacyCheckStatus.PASS, summary.status)
        assertTrue(summary.canSharePrivacyCard)
    }

    @Test
    fun internetPermission_causesFail() {
        val snapshot = createCleanSnapshot().copy(
            requestedPermissions = listOf(
                RequestedPermission("android.permission.INTERNET", true),
            ),
        )
        val checks = PrivacyCheckEvaluator.evaluate(snapshot)
        val internetCheck = checks.first { it.id == "NO_INTERNET_PERMISSION" }

        assertEquals(PrivacyCheckStatus.FAIL, internetCheck.status)

        val summary = PrivacyCheckEvaluator.computeSummary(checks)
        assertEquals(PrivacyCheckStatus.FAIL, summary.status)
        assertFalse(summary.canSharePrivacyCard)
    }

    @Test
    fun trackerComponent_causesFail() {
        val snapshot = createCleanSnapshot().copy(
            declaredComponents = createCleanSnapshot().declaredComponents + DeclaredComponent(
                type = ComponentType.SERVICE,
                name = "com.google.android.gms.measurement.AppMeasurementService",
                exported = false,
            ),
        )
        val checks = PrivacyCheckEvaluator.evaluate(snapshot)
        val trackerCheck = checks.first { it.id == "NO_ANALYTICS_COMPONENTS" }

        assertEquals(PrivacyCheckStatus.FAIL, trackerCheck.status)

        val summary = PrivacyCheckEvaluator.computeSummary(checks)
        assertEquals(PrivacyCheckStatus.FAIL, summary.status)
    }

    @Test
    fun unexpectedExportedComponent_causesWarning() {
        val snapshot = createCleanSnapshot().copy(
            declaredComponents = createCleanSnapshot().declaredComponents + DeclaredComponent(
                type = ComponentType.RECEIVER,
                name = "com.clipvault.app.RogueExportedReceiver",
                exported = true,
            ),
        )
        val checks = PrivacyCheckEvaluator.evaluate(snapshot)
        val exportedCheck = checks.first { it.id == "EXPORTED_SURFACE" }

        assertEquals(PrivacyCheckStatus.WARN, exportedCheck.status)
    }

    @Test
    fun debuggableFlag_causesWarning() {
        val snapshot = createCleanSnapshot().copy(isDebuggable = true)
        val checks = PrivacyCheckEvaluator.evaluate(snapshot)
        val debuggableCheck = checks.first { it.id == "NOT_DEBUGGABLE" }

        assertEquals(PrivacyCheckStatus.WARN, debuggableCheck.status)
    }

    @Test
    fun allowBackupTrue_causesWarning() {
        val snapshot = createCleanSnapshot().copy(allowBackup = true)
        val checks = PrivacyCheckEvaluator.evaluate(snapshot)
        val backupCheck = checks.first { it.id == "BACKUP_DISABLED" }

        assertEquals(PrivacyCheckStatus.WARN, backupCheck.status)
    }

    @Test
    fun plainDatabaseHeader_causesFail() {
        val snapshot = createCleanSnapshot()
        val checks = PrivacyCheckEvaluator.evaluate(
            snapshot = snapshot,
            isDatabaseReady = true,
            dbHeaderType = DatabaseHeaderType.PLAIN_SQLITE,
        )
        val dbCheck = checks.first { it.id == "DATABASE_ENCRYPTED" }

        assertEquals(PrivacyCheckStatus.FAIL, dbCheck.status)
    }

    @Test
    fun dirtyDependencyReport_causesFail() {
        val snapshot = createCleanSnapshot()
        val checks = PrivacyCheckEvaluator.evaluate(
            snapshot = snapshot,
            hasDependencyReport = true,
            isDependencyReportClean = false,
        )
        val depCheck = checks.first { it.id == "BUILD_DEPENDENCIES" }

        assertEquals(PrivacyCheckStatus.FAIL, depCheck.status)
    }

    @Test
    fun missingDependencyReport_causesWarning() {
        val snapshot = createCleanSnapshot()
        val checks = PrivacyCheckEvaluator.evaluate(
            snapshot = snapshot,
            hasDependencyReport = false,
        )
        val depCheck = checks.first { it.id == "BUILD_DEPENDENCIES" }

        assertEquals(PrivacyCheckStatus.WARN, depCheck.status)
    }
}


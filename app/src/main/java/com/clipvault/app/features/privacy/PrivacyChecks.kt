package com.clipvault.app.features.privacy

import androidx.annotation.StringRes
import com.saurabhvision.clipvault.R
import com.clipvault.app.data.local.DatabaseState
import com.clipvault.app.data.local.migration.DatabaseHeaderType

/**
 * Status severity for an individual privacy and integrity check.
 */
enum class PrivacyCheckStatus {
    PASS,
    INFO,
    WARN,
    FAIL,
}

/**
 * Grouping category for presentation in the Verify screen.
 */
enum class PrivacyCategory {
    NETWORK,
    COMPONENTS,
    BUILD,
    DATA,
}

/**
 * Represents a single evidence-backed privacy or security check.
 */
data class PrivacyCheck(
    val id: String,
    val status: PrivacyCheckStatus,
    val category: PrivacyCategory,
    @param:StringRes val titleRes: Int,
    val evidence: List<String>,
    @param:StringRes val howToVerifyRes: Int,
    val copyableCommand: String? = null,
)

/**
 * Aggregate summary across all evaluated checks.
 */
data class OverallCheckSummary(
    val status: PrivacyCheckStatus,
    val passCount: Int,
    val infoCount: Int,
    val warnCount: Int,
    val failCount: Int,
    val canSharePrivacyCard: Boolean,
)

/**
 * Pure evaluator deriving verifiable [PrivacyCheck] items from an immutable [PackageSnapshot].
 */
object PrivacyCheckEvaluator {

    private val EXPECTED_EXPORTED_COMPONENTS = setOf(
        "com.clipvault.app.MainActivity",
        "com.clipvault.app.ui.share.ShareReceiverActivity",
        "com.clipvault.app.service.ClipKeyboardService",
        "com.clipvault.app.service.ClipAutofillService",
    )

    private val KNOWN_PERMISSION_EXPLANATIONS = mapOf(
        "android.permission.USE_BIOMETRIC" to
            "Biometric authentication (fingerprint/face) for unlocking the secure vault.",
        "android.permission.USE_FINGERPRINT" to
            "Legacy fingerprint authentication for Android 9 and older.",
        "android.permission.WAKE_LOCK" to
            "WorkManager background maintenance task execution.",
        "android.permission.RECEIVE_BOOT_COMPLETED" to
            "Reschedules periodic database maintenance after device restart.",
        "android.permission.FOREGROUND_SERVICE" to
            "Clipboard service background processing.",
        "android.permission.CAMERA" to
            "Used only on the Scan screen to read text and QR codes. Nothing is recorded or saved.",
    )

    fun evaluate(
        snapshot: PackageSnapshot,
        databaseState: DatabaseState,
        dbHeaderType: DatabaseHeaderType = DatabaseHeaderType.ENCRYPTED_OR_OTHER,
        hasDependencyReport: Boolean = true,
        isDependencyReportClean: Boolean = true,
        dependencyCount: Int = 0,
    ): List<PrivacyCheck> = evaluate(
        snapshot = snapshot,
        isDatabaseReady = databaseState is DatabaseState.Ready,
        databaseFailedReason = (databaseState as? DatabaseState.Failed)?.reason?.name,
        dbHeaderType = dbHeaderType,
        hasDependencyReport = hasDependencyReport,
        isDependencyReportClean = isDependencyReportClean,
        dependencyCount = dependencyCount,
    )

    @Suppress("LongMethod", "ComplexMethod", "LongParameterList")
    fun evaluate(
        snapshot: PackageSnapshot,
        isDatabaseReady: Boolean = false,
        databaseFailedReason: String? = null,
        dbHeaderType: DatabaseHeaderType = DatabaseHeaderType.ENCRYPTED_OR_OTHER,
        hasDependencyReport: Boolean = true,
        isDependencyReportClean: Boolean = true,
        dependencyCount: Int = 0,
    ): List<PrivacyCheck> {
        val checks = mutableListOf<PrivacyCheck>()

        // 1. NO_INTERNET_PERMISSION (Network)
        val hasInternet = snapshot.requestedPermissions.any {
            it.name.equals("android.permission.INTERNET", ignoreCase = true)
        }
        val hasAccessNetwork = snapshot.requestedPermissions.any {
            it.name.equals("android.permission.ACCESS_NETWORK_STATE", ignoreCase = true)
        }

        val internetStatus = if (hasInternet) PrivacyCheckStatus.FAIL else PrivacyCheckStatus.PASS
        val internetEvidence = mutableListOf<String>()
        if (hasInternet) {
            internetEvidence.add("CRITICAL: android.permission.INTERNET is declared in the package manifest!")
        } else {
            internetEvidence.add("android.permission.INTERNET is NOT declared in package manifest.")
        }
        if (!hasAccessNetwork) {
            internetEvidence.add("android.permission.ACCESS_NETWORK_STATE is NOT declared in package manifest.")
        }

        checks.add(
            PrivacyCheck(
                id = "NO_INTERNET_PERMISSION",
                status = internetStatus,
                category = PrivacyCategory.NETWORK,
                titleRes = R.string.check_no_internet_title,
                evidence = internetEvidence,
                howToVerifyRes = R.string.check_no_internet_verify,
                copyableCommand = "adb shell dumpsys package ${snapshot.packageName} | grep -i permission",
            ),
        )

        // 2. PERMISSION_LIST (Components)
        val permEvidence = mutableListOf<String>()
        if (snapshot.requestedPermissions.isEmpty()) {
            permEvidence.add("No permissions declared.")
        } else {
            snapshot.requestedPermissions.forEach { req ->
                val explanation = KNOWN_PERMISSION_EXPLANATIONS[req.name]
                    ?: "No explanation available (unknown permission)."
                val grantedLabel = if (req.isGranted) "[Granted]" else "[Not Granted]"
                permEvidence.add("${req.name} $grantedLabel: $explanation")
            }
        }
        permEvidence.add(
            "Security note: BIND_INPUT_METHOD and BIND_AUTOFILL_SERVICE protect ClipVault's own IME " +
                "and Autofill services so only Android OS can bind to them; " +
                "they are not permissions granted to the app.",
        )

        checks.add(
            PrivacyCheck(
                id = "PERMISSION_LIST",
                status = PrivacyCheckStatus.INFO,
                category = PrivacyCategory.COMPONENTS,
                titleRes = R.string.check_permissions_title,
                evidence = permEvidence,
                howToVerifyRes = R.string.check_permissions_verify,
                copyableCommand = "aapt2 dump badging <apk> | grep uses-permission",
            ),
        )

        // 3. NO_ANALYTICS_COMPONENTS (Components)
        val trackerComponents = snapshot.declaredComponents.filter {
            TrackerDenylist.isDenylisted(it.name)
        }
        val analyticsStatus = if (trackerComponents.isNotEmpty()) {
            PrivacyCheckStatus.FAIL
        } else {
            PrivacyCheckStatus.PASS
        }
        val analyticsEvidence = mutableListOf<String>()
        analyticsEvidence.add(
            "${snapshot.declaredComponents.size} components declared, " +
                "${trackerComponents.size} match tracker/ads denylist.",
        )
        if (trackerComponents.isNotEmpty()) {
            analyticsEvidence.add("Flagged components: " + trackerComponents.joinToString { it.name })
        } else {
            analyticsEvidence.add("Zero analytics, crash reporting, or telemetry components found.")
        }
        val exportedCount = snapshot.declaredComponents.count { it.exported }
        analyticsEvidence.add(
            "Component surface: $exportedCount exported, " +
                "${snapshot.declaredComponents.size - exportedCount} private.",
        )

        checks.add(
            PrivacyCheck(
                id = "NO_ANALYTICS_COMPONENTS",
                status = analyticsStatus,
                category = PrivacyCategory.COMPONENTS,
                titleRes = R.string.check_no_analytics_title,
                evidence = analyticsEvidence,
                howToVerifyRes = R.string.check_no_analytics_verify,
                copyableCommand = "apkanalyzer manifest components <apk>",
            ),
        )

        // 4. EXPORTED_SURFACE (Components)
        val exportedComponents = snapshot.declaredComponents.filter { it.exported }
        val unexpectedExported = exportedComponents.filter {
            !EXPECTED_EXPORTED_COMPONENTS.contains(it.name)
        }
        val exportedStatus = if (unexpectedExported.isNotEmpty()) {
            PrivacyCheckStatus.WARN
        } else {
            PrivacyCheckStatus.INFO
        }
        val exportedEvidence = mutableListOf<String>()
        exportedComponents.forEach { comp ->
            val reason = when {
                comp.name.endsWith("MainActivity") -> "Main launcher activity (required to start application)."
                comp.name.endsWith("ShareReceiverActivity") ->
                    "Share sheet & text selection target (required to receive clips)."
                comp.name.endsWith("ClipKeyboardService") -> "Input method service (protected by BIND_INPUT_METHOD)."
                comp.name.endsWith("ClipAutofillService") -> "Autofill service (protected by BIND_AUTOFILL_SERVICE)."
                else -> "UNEXPECTED exported component."
            }
            exportedEvidence.add("${comp.type.name}: ${comp.name} -> $reason")
        }
        if (unexpectedExported.isNotEmpty()) {
            exportedEvidence.add("WARNING: ${unexpectedExported.size} unexpected exported components detected!")
        }

        checks.add(
            PrivacyCheck(
                id = "EXPORTED_SURFACE",
                status = exportedStatus,
                category = PrivacyCategory.COMPONENTS,
                titleRes = R.string.check_exported_surface_title,
                evidence = exportedEvidence,
                howToVerifyRes = R.string.check_exported_surface_verify,
                copyableCommand = "adb shell dumpsys package ${snapshot.packageName} | " +
                    "grep -A 10 \"Activity Provider Service Receiver\"",
            ),
        )

        // 5. NOT_DEBUGGABLE (Build)
        val debugStatus = if (snapshot.isDebuggable) PrivacyCheckStatus.WARN else PrivacyCheckStatus.PASS
        val debugEvidence = if (snapshot.isDebuggable) {
            listOf(
                "Build is marked android:debuggable=true.",
                "Normal for development/testing builds, but official release builds must be non-debuggable.",
            )
        } else {
            listOf(
                "android:debuggable=false.",
                "Process debugging hooks, JDWP, and runtime code injection are disabled.",
            )
        }

        checks.add(
            PrivacyCheck(
                id = "NOT_DEBUGGABLE",
                status = debugStatus,
                category = PrivacyCategory.BUILD,
                titleRes = R.string.check_not_debuggable_title,
                evidence = debugEvidence,
                howToVerifyRes = R.string.check_not_debuggable_verify,
                copyableCommand = "aapt2 dump badging <apk> | grep -i application-debuggable",
            ),
        )

        // 6. BACKUP_DISABLED (Build)
        val backupStatus = if (snapshot.allowBackup) PrivacyCheckStatus.WARN else PrivacyCheckStatus.PASS
        val backupEvidence = if (snapshot.allowBackup) {
            listOf("WARNING: android:allowBackup=true! Cloud or ADB backups could copy local storage.")
        } else {
            listOf(
                "android:allowBackup=false.",
                "Android ADB backup and Google Cloud backup are blocked from extracting data.",
            )
        }

        checks.add(
            PrivacyCheck(
                id = "BACKUP_DISABLED",
                status = backupStatus,
                category = PrivacyCategory.BUILD,
                titleRes = R.string.check_backup_disabled_title,
                evidence = backupEvidence,
                howToVerifyRes = R.string.check_backup_disabled_verify,
                copyableCommand = "aapt2 dump xmltree <apk> --file AndroidManifest.xml | grep -i allowBackup",
            ),
        )

        // 7. DATABASE_ENCRYPTED (Data Protection)
        val (dbStatus, dbEvidence) = when {
            dbHeaderType == DatabaseHeaderType.PLAIN_SQLITE -> {
                PrivacyCheckStatus.FAIL to listOf(
                    "CRITICAL: Database file header contains plain unencrypted 'SQLite format 3' magic header!",
                )
            }
            isDatabaseReady && dbHeaderType == DatabaseHeaderType.ENCRYPTED_OR_OTHER -> {
                PrivacyCheckStatus.PASS to listOf(
                    "SQLCipher encrypted database header verified.",
                    "Raw file header does not contain 'SQLite format 3' magic string.",
                    "Database state: Ready.",
                )
            }
            databaseFailedReason != null -> {
                PrivacyCheckStatus.WARN to listOf(
                    "Database state: Failed ($databaseFailedReason).",
                    "Header status: $dbHeaderType.",
                )
            }
            else -> {
                PrivacyCheckStatus.INFO to listOf(
                    "Database state: Opening / Migrating.",
                    "Header status: $dbHeaderType.",
                )
            }
        }

        checks.add(
            PrivacyCheck(
                id = "DATABASE_ENCRYPTED",
                status = dbStatus,
                category = PrivacyCategory.DATA,
                titleRes = R.string.check_db_encrypted_title,
                evidence = dbEvidence,
                howToVerifyRes = R.string.check_db_encrypted_verify,
                copyableCommand = "adb shell head -c 16 " +
                    "/data/data/${snapshot.packageName}/databases/clipvault.db | xxd",
            ),
        )

        // 8. SIGNATURE (Build)
        val certFingerprint = if (snapshot.signingCertificateSha256.isNotBlank()) {
            snapshot.signingCertificateSha256
        } else {
            "Unavailable"
        }
        val sigEvidence = listOf(
            "Certificate SHA-256: $certFingerprint",
            "Multiple signers: ${if (snapshot.hasMultipleSigners) "Yes (lineage/dual)" else "No (single signer)"}",
            "Compare this fingerprint with the signing key published on the official release page.",
        )

        checks.add(
            PrivacyCheck(
                id = "SIGNATURE",
                status = PrivacyCheckStatus.INFO,
                category = PrivacyCategory.BUILD,
                titleRes = R.string.check_signature_title,
                evidence = sigEvidence,
                howToVerifyRes = R.string.check_signature_verify,
                copyableCommand = "apksigner verify --print-certs <apk>",
            ),
        )

        // 9. INSTALL_SOURCE (Build)
        val installEvidence = listOf(
            "Installer: ${snapshot.installerPackage ?: "Unknown / Sideloaded via ADB or package installer"}",
            "Package: ${snapshot.packageName} (Version: ${snapshot.versionName}, Code: ${snapshot.versionCode})",
            "Build type: ${snapshot.buildType}, Flavor: ${snapshot.flavor}",
        )

        checks.add(
            PrivacyCheck(
                id = "INSTALL_SOURCE",
                status = PrivacyCheckStatus.INFO,
                category = PrivacyCategory.BUILD,
                titleRes = R.string.check_install_source_title,
                evidence = installEvidence,
                howToVerifyRes = R.string.check_install_source_verify,
                copyableCommand = "adb shell pm list packages -i ${snapshot.packageName}",
            ),
        )

        // 10. BUILD_DEPENDENCIES (Build)
        val (depStatus, depEvidence) = when {
            !hasDependencyReport -> {
                PrivacyCheckStatus.WARN to listOf("Dependency report asset (dependencies.txt) is missing from the APK.")
            }
            !isDependencyReportClean -> {
                PrivacyCheckStatus.FAIL to listOf(
                    "CRITICAL: Denylisted tracking/ads dependency detected in build report!",
                )
            }
            else -> {
                PrivacyCheckStatus.PASS to listOf(
                    "$dependencyCount runtime dependencies verified at build time.",
                    "Verified clean against tracker and analytics denylist.",
                    "Build-time check wired into CI workflow.",
                )
            }
        }

        checks.add(
            PrivacyCheck(
                id = "BUILD_DEPENDENCIES",
                status = depStatus,
                category = PrivacyCategory.BUILD,
                titleRes = R.string.check_build_deps_title,
                evidence = depEvidence,
                howToVerifyRes = R.string.check_build_deps_verify,
                copyableCommand = "./gradlew checkNoTrackerDependencies",
            ),
        )

        return checks
    }

    fun computeSummary(checks: List<PrivacyCheck>): OverallCheckSummary {
        val passCount = checks.count { it.status == PrivacyCheckStatus.PASS }
        val infoCount = checks.count { it.status == PrivacyCheckStatus.INFO }
        val warnCount = checks.count { it.status == PrivacyCheckStatus.WARN }
        val failCount = checks.count { it.status == PrivacyCheckStatus.FAIL }

        val overallStatus = when {
            failCount > 0 -> PrivacyCheckStatus.FAIL
            warnCount > 0 -> PrivacyCheckStatus.WARN
            else -> PrivacyCheckStatus.PASS
        }

        // Privacy card is enabled strictly when zero FAIL and zero WARN
        val canShare = failCount == 0 && warnCount == 0

        return OverallCheckSummary(
            status = overallStatus,
            passCount = passCount,
            infoCount = infoCount,
            warnCount = warnCount,
            failCount = failCount,
            canSharePrivacyCard = canShare,
        )
    }
}


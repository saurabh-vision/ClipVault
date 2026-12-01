package com.clipvault.app.features.rules

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build
import com.clipvault.app.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Category for built-in suggested excluded applications.
 */
enum class SuggestedAppCategory {
    PASSWORD_MANAGER,
    BANKING_PAYMENTS,
}

/**
 * Curated entry in ClipVault's verified built-in suggested exclusion list.
 */
data class SuggestedExcludedApp(
    val packageName: String,
    val defaultLabel: String,
    val category: SuggestedAppCategory,
)

/**
 * Metadata for an installed launcher application used by the Excluded Apps picker.
 */
data class InstalledAppInfo(
    val packageName: String,
    val label: String,
    val icon: Drawable? = null,
)

/**
 * Validation error when manually adding an application package name.
 */
enum class PackageValidationError {
    BLANK,
    INVALID_SYNTAX,
    SELF_EXCLUDED,
    ALREADY_EXCLUDED,
    LIMIT_REACHED,
}

/**
 * Domain utilities and verified package lists for app-context exclusions.
 */
object ExcludedApps {
    const val MAX_EXCLUDED_PACKAGES = 100
    private const val MAX_PACKAGE_NAME_LENGTH = 255
    private const val CLIPVAULT_BASE_PACKAGE = "com.clipvault.app"

    private val PACKAGE_NAME_REGEX = Regex(
        "^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$",
    )

    /**
     * Built-in suggested apps verified from official store and developer listings.
     * Note: KeePassXC-Android was omitted as no official Android version exists;
     * Google Play Services (`com.google.android.gms`) is intentionally excluded as autofill infrastructure.
     */
    val SUGGESTED_EXCLUDED_APPS: List<SuggestedExcludedApp> = listOf(
        // Password Managers
        SuggestedExcludedApp("com.x8bit.bitwarden", "Bitwarden", SuggestedAppCategory.PASSWORD_MANAGER),
        SuggestedExcludedApp("com.kunzisoft.keepass.free", "KeePassDX", SuggestedAppCategory.PASSWORD_MANAGER),
        SuggestedExcludedApp("com.kunzisoft.keepass.pro", "KeePassDX Pro", SuggestedAppCategory.PASSWORD_MANAGER),
        SuggestedExcludedApp("com.kunzisoft.keepass.libre", "KeePassDX Libre", SuggestedAppCategory.PASSWORD_MANAGER),
        SuggestedExcludedApp(
            "keepass2android.keepass2android",
            "KeePass2Android",
            SuggestedAppCategory.PASSWORD_MANAGER,
        ),
        SuggestedExcludedApp(
            "keepass2android.keepass2android_nonet",
            "KeePass2Android Offline",
            SuggestedAppCategory.PASSWORD_MANAGER,
        ),
        SuggestedExcludedApp("proton.android.pass", "Proton Pass", SuggestedAppCategory.PASSWORD_MANAGER),
        SuggestedExcludedApp("com.agilebits.onepassword", "1Password", SuggestedAppCategory.PASSWORD_MANAGER),
        SuggestedExcludedApp(
            "com.google.android.apps.credentialmanager",
            "Google Password Manager",
            SuggestedAppCategory.PASSWORD_MANAGER,
        ),
        // Banking & Payments
        SuggestedExcludedApp("com.phonepe.app", "PhonePe", SuggestedAppCategory.BANKING_PAYMENTS),
        SuggestedExcludedApp(
            "com.google.android.apps.nbu.paisa.user",
            "Google Pay",
            SuggestedAppCategory.BANKING_PAYMENTS,
        ),
        SuggestedExcludedApp(
            "com.google.android.apps.walletnfcrel",
            "Google Wallet",
            SuggestedAppCategory.BANKING_PAYMENTS,
        ),
        SuggestedExcludedApp("net.one97.paytm", "Paytm", SuggestedAppCategory.BANKING_PAYMENTS),
        SuggestedExcludedApp("in.org.npci.upiapp", "BHIM", SuggestedAppCategory.BANKING_PAYMENTS),
        SuggestedExcludedApp("com.sbi.lotusintouch", "YONO SBI", SuggestedAppCategory.BANKING_PAYMENTS),
        SuggestedExcludedApp("com.snapwork.hdfc", "HDFC Bank", SuggestedAppCategory.BANKING_PAYMENTS),
        SuggestedExcludedApp("com.csam.icici.bank.imobile", "iMobile Pay", SuggestedAppCategory.BANKING_PAYMENTS),
    )

    fun isSelfPackage(packageName: String, selfPackageName: String? = null): Boolean {
        val trimmed = packageName.trim()
        if (selfPackageName != null && trimmed == selfPackageName) return true
        return trimmed == CLIPVAULT_BASE_PACKAGE || trimmed == "$CLIPVAULT_BASE_PACKAGE.debug"
    }

    fun isValidPackageName(packageName: String, selfPackageName: String? = null): Boolean {
        val trimmed = packageName.trim()
        if (trimmed.isEmpty() || trimmed.length > MAX_PACKAGE_NAME_LENGTH) return false
        if (isSelfPackage(trimmed, selfPackageName)) return false
        return PACKAGE_NAME_REGEX.matches(trimmed)
    }

    fun validatePackageInput(
        rawInput: String,
        existingExcluded: Set<String>,
        selfPackageName: String? = null,
    ): PackageValidationError? {
        val trimmed = rawInput.trim()
        return when {
            trimmed.isEmpty() -> PackageValidationError.BLANK
            isSelfPackage(trimmed, selfPackageName) -> PackageValidationError.SELF_EXCLUDED
            !PACKAGE_NAME_REGEX.matches(trimmed) || trimmed.length > MAX_PACKAGE_NAME_LENGTH -> {
                PackageValidationError.INVALID_SYNTAX
            }
            trimmed in existingExcluded -> PackageValidationError.ALREADY_EXCLUDED
            existingExcluded.size >= MAX_EXCLUDED_PACKAGES -> PackageValidationError.LIMIT_REACHED
            else -> null
        }
    }

    fun sanitizeStoredPackages(rawPackages: Set<String>): Set<String> {
        if (rawPackages.isEmpty()) return emptySet()
        return rawPackages
            .asSequence()
            .map { it.trim() }
            .filter { isValidPackageName(it) }
            .distinct()
            .take(MAX_EXCLUDED_PACKAGES)
            .toSet()
    }

    fun isAppExcluded(sourcePackage: String?, excludedPackages: Set<String>): Boolean {
        if (sourcePackage.isNullOrBlank() || excludedPackages.isEmpty()) return false
        return sourcePackage in excludedPackages
    }

    fun filterInstalledSuggested(
        installedApps: List<InstalledAppInfo>,
        alreadyExcluded: Set<String>,
        selfPackageName: String? = null,
    ): List<InstalledAppInfo> {
        val installedByPkg = installedApps.associateBy { it.packageName }
        return SUGGESTED_EXCLUDED_APPS.mapNotNull { suggested ->
            if (isSelfPackage(suggested.packageName, selfPackageName)) return@mapNotNull null
            if (suggested.packageName in alreadyExcluded) return@mapNotNull null
            installedByPkg[suggested.packageName]?.let { installed ->
                installed.copy(label = installed.label.ifBlank { suggested.defaultLabel })
            }
        }
    }
}

/**
 * Abstraction for querying installed launcher applications on Android without QUERY_ALL_PACKAGES.
 */
interface PackageSource {
    val selfPackageName: String
    suspend fun getInstalledLauncherApps(): List<InstalledAppInfo>
}

/**
 * Queries launcher applications declared via the manifest `<queries>` MAIN/LAUNCHER intent off the main thread.
 */
@Singleton
class DefaultPackageSource @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : PackageSource {

    override val selfPackageName: String
        get() = context.packageName

    @Suppress("TooGenericExceptionCaught")
    override suspend fun getInstalledLauncherApps(): List<InstalledAppInfo> = withContext(ioDispatcher) {
        try {
            val pm = context.packageManager
            val intent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, 0)
            }

            val seen = HashSet<String>()
            resolveInfos
                .mapNotNull { info ->
                    info.activityInfo?.packageName?.let { pkg -> pkg to info }
                }
                .filter { (pkg, _) ->
                    !ExcludedApps.isSelfPackage(pkg, context.packageName) && seen.add(pkg)
                }
                .map { (pkg, info) ->
                    val label = runCatching { info.loadLabel(pm).toString() }.getOrDefault(pkg)
                    val icon = runCatching { info.loadIcon(pm) }.getOrNull()
                    InstalledAppInfo(
                        packageName = pkg,
                        label = label.ifBlank { pkg },
                        icon = icon,
                    )
                }
                .sortedBy { it.label.lowercase() }
        } catch (_: Exception) {
            emptyList()
        }
    }
}


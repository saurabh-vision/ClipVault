package com.clipvault.app.ui.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.ui.graphics.vector.ImageVector
import com.saurabhvision.clipvault.R
import kotlinx.serialization.Serializable

/**
 * Type-safe navigation destination hierarchy for ClipVault.
 */
sealed interface NavDestination {

    // --- Main 4 Bottom-Bar Destinations ---
    @Serializable
    data object Clips : NavDestination

    @Serializable
    data object Vault : NavDestination

    @Serializable
    data object Templates : NavDestination

    @Serializable
    data object Settings : NavDestination

    @Serializable
    data object SettingsKeyboardCapture : NavDestination

    @Serializable
    data object SettingsLookLanguage : NavDestination

    @Serializable
    data object SettingsPrivacySecurity : NavDestination

    @Serializable
    data object SettingsDataStorage : NavDestination

    @Serializable
    data object SettingsBackupRestore : NavDestination

    @Serializable
    data object SettingsHelpAbout : NavDestination

    @Serializable
    data object SettingsAboutSecurity : NavDestination

    @Serializable
    data object SettingsAdvanced : NavDestination

    // --- Secondary Destinations ---
    @Serializable
    data object More : NavDestination

    @Serializable
    data object Generator : NavDestination

    @Serializable
    data object Folders : NavDestination

    @Serializable
    data object Rules : NavDestination

    @Serializable
    data object ExcludedApps : NavDestination

    @Serializable
    data object Stats : NavDestination

    @Serializable
    data object Scan : NavDestination

    @Serializable
    data object TextTools : NavDestination

    @Serializable
    data object Support : NavDestination

    @Serializable
    data object About : NavDestination

    @Serializable
    data object ThemePreview : NavDestination

    @Serializable
    data object Verify : NavDestination

    @Serializable
    data class ShareCard(
        val type: String = "PRIVACY",
        val period: String? = null,
    ) : NavDestination

    // --- Onboarding ---
    @Serializable
    data class Onboarding(val isReplay: Boolean = false) : NavDestination

    // --- Vault Destinations ---
    @Serializable
    data object VaultList : NavDestination

    @Serializable
    data class VaultEntryDetail(val id: Long) : NavDestination

    @Serializable
    data class VaultEntryEdit(
        val id: Long? = null,
        val type: com.clipvault.app.features.vault.VaultEntryType? = null,
        val handoffToken: String? = null,
    ) : NavDestination

    @Serializable
    data object VaultTrash : NavDestination

    @Serializable
    data object VaultHealth : NavDestination

    @Serializable
    data object VaultAuthenticator : NavDestination

    @Serializable
    data object VaultImport : NavDestination

    // --- Backup & Restore ---
    @Serializable
    data object BackupExport : NavDestination

    @Serializable
    data object BackupRestore : NavDestination

    // --- Autofill ---
    @Serializable
    data object AutofillBlocklist : NavDestination
}

/**
 * Specification for bottom navigation bar items.
 */
enum class BottomNavItem(
    val destination: NavDestination,
    @param:StringRes val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    CLIPS(
        destination = NavDestination.Clips,
        labelRes = R.string.nav_clips,
        selectedIcon = Icons.Filled.ContentPaste,
        unselectedIcon = Icons.Outlined.ContentPaste,
    ),
    TEMPLATES(
        destination = NavDestination.Templates,
        labelRes = R.string.nav_templates,
        selectedIcon = Icons.Filled.Description,
        unselectedIcon = Icons.Outlined.Description,
    ),
    VAULT(
        destination = NavDestination.Vault,
        labelRes = R.string.nav_vault,
        selectedIcon = Icons.Filled.Lock,
        unselectedIcon = Icons.Outlined.Lock,
    ),
    SETTINGS(
        destination = NavDestination.Settings,
        labelRes = R.string.nav_settings,
        selectedIcon = Icons.Filled.Settings,
        unselectedIcon = Icons.Outlined.Settings,
    );
}

/**
 * Pure helper function to determine if a route represents one of the 4 top-level destinations.
 */
fun isTopLevelRoute(route: String?): Boolean {
    if (route == null) return false
    val topLevelNames = listOf("Clips", "Vault", "Templates", "Settings", "VaultList")
    return topLevelNames.any { name ->
        route.endsWith(".$name") || route.endsWith("/$name") || route == name
    }
}

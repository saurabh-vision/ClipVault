package com.clipvault.app.ui.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.saurabhvision.clipvault.R
import com.clipvault.app.core.util.DefaultClipboardHelper
import com.clipvault.app.core.util.launchSafely
import com.clipvault.app.features.backup.BackupExportScreen
import com.clipvault.app.features.backup.BackupRestoreScreen
import com.clipvault.app.features.backup.BackupViewModel
import com.clipvault.app.features.clips.ClipboardRoute
import com.clipvault.app.features.folders.FoldersScreen
import com.clipvault.app.features.generator.GeneratorScreen
import com.clipvault.app.features.health.HealthScreen
import com.clipvault.app.features.importer.ImportRoute
import com.clipvault.app.features.onboarding.OnboardingRoute
import com.clipvault.app.features.privacy.VerifyScreen
import com.clipvault.app.features.rules.ExcludedAppsScreen
import com.clipvault.app.features.rules.RulesScreen
import com.clipvault.app.features.scan.ScanScreen
import com.clipvault.app.features.settings.AboutScreen
import com.clipvault.app.features.settings.MoreScreen
import com.clipvault.app.features.settings.SettingsCategory
import com.clipvault.app.features.settings.SettingsHomeScreen
import com.clipvault.app.features.settings.SettingsViewModel
import com.clipvault.app.features.settings.SupportScreen
import com.clipvault.app.features.settings.settingsSubScreensGraph
import com.clipvault.app.features.stats.ShareCardScreen
import com.clipvault.app.features.stats.ShareCardType
import com.clipvault.app.features.stats.StatsScreen
import com.clipvault.app.features.templates.TemplatesScreen
import com.clipvault.app.features.tools.DefaultSmartActionLauncher
import com.clipvault.app.features.tools.ToolsRoute
import com.clipvault.app.features.totp.AuthenticatorRoute
import com.clipvault.app.features.vault.VaultEntryDetailRoute
import com.clipvault.app.features.vault.VaultEntryEditRoute
import com.clipvault.app.features.vault.VaultRoute
import com.clipvault.app.features.vault.VaultTrashRoute
import com.clipvault.app.ui.components.ThemePreviewScreen
import com.clipvault.app.ui.navigation.NavigationTransitions.secondaryEnter
import com.clipvault.app.ui.navigation.NavigationTransitions.secondaryExit
import com.clipvault.app.ui.navigation.NavigationTransitions.secondaryPopEnter
import com.clipvault.app.ui.navigation.NavigationTransitions.secondaryPopExit
import com.clipvault.app.ui.theme.AccentSource
import com.clipvault.app.ui.theme.ThemeMode
import com.clipvault.app.ui.theme.ThemeSettings
import kotlinx.coroutines.launch

/**
 * Standard animation specifications for navigation transitions.
 */
object NavigationTransitions {
    private const val FADE_DURATION_MS = 250
    private const val SLIDE_DURATION_MS = 300

    val TabEnter: EnterTransition = fadeIn(animationSpec = tween(FADE_DURATION_MS))
    val TabExit: ExitTransition = fadeOut(animationSpec = tween(FADE_DURATION_MS))

    fun AnimatedContentTransitionScope<NavBackStackEntry>.secondaryEnter(): EnterTransition {
        return slideIntoContainer(
            towards = AnimatedContentTransitionScope.SlideDirection.Start,
            animationSpec = tween(SLIDE_DURATION_MS),
        ) + fadeIn(animationSpec = tween(SLIDE_DURATION_MS))
    }

    fun AnimatedContentTransitionScope<NavBackStackEntry>.secondaryExit(): ExitTransition {
        return slideOutOfContainer(
            towards = AnimatedContentTransitionScope.SlideDirection.Start,
            animationSpec = tween(SLIDE_DURATION_MS),
        ) + fadeOut(animationSpec = tween(SLIDE_DURATION_MS))
    }

    fun AnimatedContentTransitionScope<NavBackStackEntry>.secondaryPopEnter(): EnterTransition {
        return slideIntoContainer(
            towards = AnimatedContentTransitionScope.SlideDirection.End,
            animationSpec = tween(SLIDE_DURATION_MS),
        ) + fadeIn(animationSpec = tween(SLIDE_DURATION_MS))
    }

    fun AnimatedContentTransitionScope<NavBackStackEntry>.secondaryPopExit(): ExitTransition {
        return slideOutOfContainer(
            towards = AnimatedContentTransitionScope.SlideDirection.End,
            animationSpec = tween(SLIDE_DURATION_MS),
        ) + fadeOut(animationSpec = tween(SLIDE_DURATION_MS))
    }
}

/**
 * Top-level application NavHost orchestrating all destinations and transitions.
 */
@Composable
fun ClipVaultNavHost(
    navController: NavHostController,
    themeSettings: ThemeSettings,
    onModeChange: (ThemeMode) -> Unit,
    onAccentChange: (AccentSource) -> Unit,
    onAmoledChange: (Boolean) -> Unit,
    onHighContrastChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    startDestination: NavDestination = NavDestination.Clips,
) {
    NavHost(
        navController = navController,
        startDestination = startDestination,
        modifier = modifier,
        enterTransition = { NavigationTransitions.TabEnter },
        exitTransition = { NavigationTransitions.TabExit },
    ) {
        // --- 4 Main Destinations ---
        composable<NavDestination.Clips> {
            ClipboardRoute(
                onNavigateToScan = { navController.navigate(NavDestination.Scan) },
                onNavigateToVault = { navController.navigate(NavDestination.Vault) },
            )
        }

        composable<NavDestination.Vault> {
            VaultRoute(
                onNavigateToDetail = { id -> navController.navigate(NavDestination.VaultEntryDetail(id)) },
                onNavigateToCreate = { type -> navController.navigate(NavDestination.VaultEntryEdit(type = type)) },
                onNavigateToTrash = { navController.navigate(NavDestination.VaultTrash) },
                onNavigateToHealth = { navController.navigate(NavDestination.VaultHealth) },
                onNavigateToAuthenticator = { navController.navigate(NavDestination.VaultAuthenticator) },
                onNavigateToImport = { navController.navigate(NavDestination.VaultImport) },
            )
        }

        composable<NavDestination.VaultList> {
            VaultRoute(
                onNavigateToDetail = { id -> navController.navigate(NavDestination.VaultEntryDetail(id)) },
                onNavigateToCreate = { type -> navController.navigate(NavDestination.VaultEntryEdit(type = type)) },
                onNavigateToTrash = { navController.navigate(NavDestination.VaultTrash) },
                onNavigateToHealth = { navController.navigate(NavDestination.VaultHealth) },
                onNavigateToAuthenticator = { navController.navigate(NavDestination.VaultAuthenticator) },
                onNavigateToImport = { navController.navigate(NavDestination.VaultImport) },
            )
        }

        composable<NavDestination.Templates> {
            TemplatesScreen()
        }

        composable<NavDestination.Settings> {
            val settingsViewModel: SettingsViewModel = hiltViewModel()
            val retentionSettings by settingsViewModel.retentionSettings.collectAsStateWithLifecycle()
            val storageInfo by settingsViewModel.storageInfo.collectAsStateWithLifecycle()
            val keyboardStatus by settingsViewModel.keyboardStatus.collectAsStateWithLifecycle()
            val isTileConfirmed by settingsViewModel.isTileConfirmed.collectAsStateWithLifecycle()
            val captureSettings by settingsViewModel.captureSettings.collectAsStateWithLifecycle()
            val lockState by settingsViewModel.lockState.collectAsStateWithLifecycle()
            val lastBackupMetadata by settingsViewModel.lastBackupMetadata.collectAsStateWithLifecycle()

            SettingsHomeScreen(
                keyboardStatus = keyboardStatus,
                isTileConfirmed = isTileConfirmed,
                lastBackupMetadata = lastBackupMetadata,
                lockState = lockState,
                captureSettings = captureSettings,
                themeSettings = themeSettings,
                retentionSettings = retentionSettings,
                storageInfo = storageInfo,
                onRefreshStatus = settingsViewModel::refreshKeyboardStatus,
                onFixKeyboard = { navController.navigate(NavDestination.Onboarding(isReplay = true)) },
                onFixTile = { navController.navigate(NavDestination.Onboarding(isReplay = true)) },
                onFixBackup = { navController.navigate(NavDestination.BackupExport) },
                onFixVault = { navController.navigate(NavDestination.Vault) },
                onFixNotification = { navController.navigate(NavDestination.SettingsKeyboardCapture) },
                onOpenCategory = { category ->
                    val dest = when (category) {
                        SettingsCategory.KEYBOARD_CAPTURE -> NavDestination.SettingsKeyboardCapture
                        SettingsCategory.LOOK_LANGUAGE -> NavDestination.SettingsLookLanguage
                        SettingsCategory.PRIVACY_SECURITY -> NavDestination.SettingsPrivacySecurity
                        SettingsCategory.DATA_STORAGE -> NavDestination.SettingsDataStorage
                        SettingsCategory.BACKUP_RESTORE -> NavDestination.SettingsBackupRestore
                        SettingsCategory.HELP_ABOUT -> NavDestination.SettingsHelpAbout
                    }
                    navController.navigate(dest)
                },
            )
        }

        settingsSubScreensGraph(
            navController = navController,
            themeSettings = themeSettings,
            onModeChange = onModeChange,
            onAccentChange = onAccentChange,
            onAmoledChange = onAmoledChange,
            onHighContrastChange = onHighContrastChange,
        )

        // --- Secondary Destinations with Slide Motion ---
        composable<NavDestination.More>(
            enterTransition = { secondaryEnter() },
            exitTransition = { secondaryExit() },
            popEnterTransition = { secondaryPopEnter() },
            popExitTransition = { secondaryPopExit() },
        ) {
            MoreScreen(
                onBackClick = { navController.popBackStack() },
                onNavigateToStats = { navController.navigate(NavDestination.Stats) },
                onNavigateToScan = { navController.navigate(NavDestination.Scan) },
                onNavigateToFolders = { navController.navigate(NavDestination.Folders) },
                onNavigateToBackupExport = { navController.navigate(NavDestination.BackupExport) },
                onNavigateToBackupRestore = { navController.navigate(NavDestination.BackupRestore) },
                onNavigateToTextTools = { navController.navigate(NavDestination.TextTools) },
                onNavigateToGenerator = { navController.navigate(NavDestination.Generator) },
                onNavigateToOnboarding = {
                    navController.navigate(NavDestination.Onboarding(isReplay = true))
                },
            )
        }

        composable<NavDestination.Generator>(
            enterTransition = { secondaryEnter() },
            exitTransition = { secondaryExit() },
            popEnterTransition = { secondaryPopEnter() },
            popExitTransition = { secondaryPopExit() },
        ) {
            GeneratorScreen(onBackClick = { navController.popBackStack() })
        }

        composable<NavDestination.Folders>(
            enterTransition = { secondaryEnter() },
            exitTransition = { secondaryExit() },
            popEnterTransition = { secondaryPopEnter() },
            popExitTransition = { secondaryPopExit() },
        ) {
            FoldersScreen(onBackClick = { navController.popBackStack() })
        }

        composable<NavDestination.Rules>(
            enterTransition = { secondaryEnter() },
            exitTransition = { secondaryExit() },
            popEnterTransition = { secondaryPopEnter() },
            popExitTransition = { secondaryPopExit() },
        ) {
            RulesScreen(onBack = { navController.popBackStack() })
        }

        composable<NavDestination.ExcludedApps>(
            enterTransition = { secondaryEnter() },
            exitTransition = { secondaryExit() },
            popEnterTransition = { secondaryPopEnter() },
            popExitTransition = { secondaryPopExit() },
        ) {
            ExcludedAppsScreen(onBack = { navController.popBackStack() })
        }

        composable<NavDestination.Stats>(
            enterTransition = { secondaryEnter() },
            exitTransition = { secondaryExit() },
            popEnterTransition = { secondaryPopEnter() },
            popExitTransition = { secondaryPopExit() },
        ) {
            StatsScreen(
                onBackClick = { navController.popBackStack() },
                onNavigateToShareCard = { period ->
                    navController.navigate(
                        NavDestination.ShareCard(
                            type = ShareCardType.STATS.name,
                            period = period.name,
                        ),
                    )
                },
            )
        }

        composable<NavDestination.Scan>(
            enterTransition = { secondaryEnter() },
            exitTransition = { secondaryExit() },
            popEnterTransition = { secondaryPopEnter() },
            popExitTransition = { secondaryPopExit() },
        ) {
            ScanScreen(
                onBackClick = { navController.popBackStack() },
                onNavigateToTextTools = { _ ->
                    navController.navigate(NavDestination.TextTools)
                },
                onNavigateToVaultEdit = { token, type ->
                    navController.navigate(
                        NavDestination.VaultEntryEdit(type = type, handoffToken = token),
                    )
                },
                onNavigateToAuthenticatorImport = { _ ->
                    navController.navigate(NavDestination.VaultImport)
                },
                onRequestUnlock = {
                    navController.navigate(NavDestination.Vault)
                },
            )
        }

        composable<NavDestination.TextTools>(
            enterTransition = { secondaryEnter() },
            exitTransition = { secondaryExit() },
            popEnterTransition = { secondaryPopEnter() },
            popExitTransition = { secondaryPopExit() },
        ) {
            ToolsRoute(onBackClick = { navController.popBackStack() })
        }

        composable<NavDestination.Support>(
            enterTransition = { secondaryEnter() },
            exitTransition = { secondaryExit() },
            popEnterTransition = { secondaryPopEnter() },
            popExitTransition = { secondaryPopExit() },
        ) {
            SupportScreen(onBackClick = { navController.popBackStack() })
        }

        composable<NavDestination.About>(
            enterTransition = { secondaryEnter() },
            exitTransition = { secondaryExit() },
            popEnterTransition = { secondaryPopEnter() },
            popExitTransition = { secondaryPopExit() },
        ) {
            AboutScreen(
                onBackClick = { navController.popBackStack() },
                onNavigateToOnboarding = { navController.navigate(NavDestination.Onboarding(isReplay = true)) },
                onNavigateToVerify = { navController.navigate(NavDestination.Verify) },
            )
        }

        composable<NavDestination.Verify>(
            enterTransition = { secondaryEnter() },
            exitTransition = { secondaryExit() },
            popEnterTransition = { secondaryPopEnter() },
            popExitTransition = { secondaryPopExit() },
        ) {
            val context = LocalContext.current
            val clipboardHelper = remember(context) { DefaultClipboardHelper(context) }
            val smartActionLauncher = remember(context) { DefaultSmartActionLauncher(context) }
            VerifyScreen(
                onBack = { navController.popBackStack() },
                onNavigateToShareCard = {
                    navController.navigate(
                        NavDestination.ShareCard(
                            type = ShareCardType.PRIVACY.name,
                        ),
                    )
                },
                clipboardHelper = clipboardHelper,
                smartActionLauncher = smartActionLauncher,
            )
        }

        composable<NavDestination.ShareCard>(
            enterTransition = { secondaryEnter() },
            exitTransition = { secondaryExit() },
            popEnterTransition = { secondaryPopEnter() },
            popExitTransition = { secondaryPopExit() },
        ) {
            ShareCardScreen(
                onBackClick = { navController.popBackStack() },
            )
        }

        composable<NavDestination.ThemePreview>(
            enterTransition = { secondaryEnter() },
            exitTransition = { secondaryExit() },
            popEnterTransition = { secondaryPopEnter() },
            popExitTransition = { secondaryPopExit() },
        ) {
            ThemePreviewScreen(
                settings = themeSettings,
                onModeChange = onModeChange,
                onAccentChange = onAccentChange,
                onAmoledChange = onAmoledChange,
                onHighContrastChange = onHighContrastChange,
                onBackClick = { navController.popBackStack() },
            )
        }

        // --- Onboarding Flow ---
        composable<NavDestination.Onboarding>(
            enterTransition = { secondaryEnter() },
            exitTransition = { secondaryExit() },
            popEnterTransition = { secondaryPopEnter() },
            popExitTransition = { secondaryPopExit() },
        ) { backStackEntry ->
            val onboardingRoute = backStackEntry.toRoute<NavDestination.Onboarding>()
            OnboardingRoute(
                isReplay = onboardingRoute.isReplay,
                onSetVaultLockClick = {
                    navController.navigate(NavDestination.Vault)
                },
                onFinish = {
                    if (onboardingRoute.isReplay) {
                        navController.popBackStack()
                    } else {
                        navController.navigate(NavDestination.Clips) {
                            popUpTo(NavDestination.Onboarding(isReplay = false)) {
                                inclusive = true
                            }
                        }
                    }
                },
            )
        }
        // --- Vault Secondary Destinations ---
        composable<NavDestination.VaultEntryDetail>(
            enterTransition = { secondaryEnter() },
            exitTransition = { secondaryExit() },
            popEnterTransition = { secondaryPopEnter() },
            popExitTransition = { secondaryPopExit() },
        ) { backStackEntry ->
            val route = backStackEntry.toRoute<NavDestination.VaultEntryDetail>()
            VaultEntryDetailRoute(
                id = route.id,
                onBackClick = { navController.popBackStack() },
                onEditClick = { editId ->
                    navController.navigate(
                        NavDestination.VaultEntryEdit(id = editId),
                    )
                },
                onLocked = {
                    navController.popBackStack(NavDestination.Vault, inclusive = false)
                },
            )
        }

        composable<NavDestination.VaultEntryEdit>(
            enterTransition = { secondaryEnter() },
            exitTransition = { secondaryExit() },
            popEnterTransition = { secondaryPopEnter() },
            popExitTransition = { secondaryPopExit() },
        ) { backStackEntry ->
            val route = backStackEntry.toRoute<NavDestination.VaultEntryEdit>()
            VaultEntryEditRoute(
                id = route.id,
                type = route.type,
                handoffToken = route.handoffToken,
                onBackClick = { navController.popBackStack() },
                onSaveSuccess = {
                    navController.popBackStack()
                },
                onLocked = {
                    navController.popBackStack(NavDestination.Vault, inclusive = false)
                },
            )
        }

        composable<NavDestination.VaultTrash>(
            enterTransition = { secondaryEnter() },
            exitTransition = { secondaryExit() },
            popEnterTransition = { secondaryPopEnter() },
            popExitTransition = { secondaryPopExit() },
        ) {
            VaultTrashRoute(
                onBackClick = { navController.popBackStack() },
                onLocked = {
                    navController.popBackStack(NavDestination.Vault, inclusive = false)
                },
            )
        }

        composable<NavDestination.VaultHealth>(
            enterTransition = { secondaryEnter() },
            exitTransition = { secondaryExit() },
            popEnterTransition = { secondaryPopEnter() },
            popExitTransition = { secondaryPopExit() },
        ) {
            HealthScreen(
                onBackClick = { navController.popBackStack() },
                onNavigateToEdit = { editId ->
                    navController.navigate(NavDestination.VaultEntryEdit(id = editId))
                },
                onLocked = {
                    navController.popBackStack(NavDestination.Vault, inclusive = false)
                },
            )
        }

        composable<NavDestination.VaultAuthenticator>(
            enterTransition = { secondaryEnter() },
            exitTransition = { secondaryExit() },
            popEnterTransition = { secondaryPopEnter() },
            popExitTransition = { secondaryPopExit() },
        ) {
            AuthenticatorRoute(
                onBackClick = { navController.popBackStack() },
                onNavigateToEntryDetail = { id ->
                    navController.navigate(NavDestination.VaultEntryDetail(id))
                },
                onNavigateToVault = {
                    navController.popBackStack(NavDestination.Vault, inclusive = false)
                },
                onLocked = {
                    navController.popBackStack(NavDestination.Vault, inclusive = false)
                },
            )
        }

        composable<NavDestination.VaultImport>(
            enterTransition = { secondaryEnter() },
            exitTransition = { secondaryExit() },
            popEnterTransition = { secondaryPopEnter() },
            popExitTransition = { secondaryPopExit() },
        ) {
            ImportRoute(
                onBackClick = { navController.popBackStack() },
                onLocked = {
                    if (!navController.popBackStack(NavDestination.Vault, inclusive = false)) {
                        navController.navigate(NavDestination.Vault) {
                            popUpTo(NavDestination.VaultImport) { inclusive = true }
                        }
                    }
                },
            )
        }

        composable<NavDestination.BackupExport>(
            enterTransition = { secondaryEnter() },
            exitTransition = { secondaryExit() },
            popEnterTransition = { secondaryPopEnter() },
            popExitTransition = { secondaryPopExit() },
        ) {
            val viewModel: BackupViewModel = hiltViewModel()
            BackupExportScreen(
                viewModel = viewModel,
                onBackClick = { navController.popBackStack() },
                onNavigateToUnlock = {
                    navController.navigate(NavDestination.Vault)
                },
            )
        }

        composable<NavDestination.BackupRestore>(
            enterTransition = { secondaryEnter() },
            exitTransition = { secondaryExit() },
            popEnterTransition = { secondaryPopEnter() },
            popExitTransition = { secondaryPopExit() },
        ) {
            val viewModel: BackupViewModel = hiltViewModel()
            BackupRestoreScreen(
                viewModel = viewModel,
                onBackClick = { navController.popBackStack() },
                onNavigateToUnlock = {
                    navController.navigate(NavDestination.Vault)
                },
                onNavigateToExport = {
                    navController.navigate(NavDestination.BackupExport)
                },
            )
        }

        composable<NavDestination.AutofillBlocklist>(
            enterTransition = { secondaryEnter() },
            exitTransition = { secondaryExit() },
            popEnterTransition = { secondaryPopEnter() },
            popExitTransition = { secondaryPopExit() },
        ) {
            com.clipvault.app.features.autofill.BlocklistScreen(
                onBack = { navController.popBackStack() },
            )
        }
    }
}

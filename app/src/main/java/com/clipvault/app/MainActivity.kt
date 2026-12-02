package com.clipvault.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.clipvault.app.data.local.entity.ClipSource
import com.clipvault.app.features.clips.CaptureClipboardUseCase
import com.clipvault.app.ui.components.ClipVaultAppShell
import com.clipvault.app.ui.components.WindowSecurityEffect
import com.clipvault.app.features.settings.StorageGate
import com.clipvault.app.ui.navigation.NavDestination
import com.clipvault.app.ui.theme.ClipVaultTheme
import com.clipvault.app.ui.theme.ThemeViewModel
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Main Activity hosting the ClipVault app shell with splash screen startup gating
 * and encrypted storage verification.
 *
 * Inherits from [FragmentActivity] to support [androidx.biometric.BiometricPrompt] authentication.
 */
@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    @Inject
    lateinit var captureClipboardUseCase: CaptureClipboardUseCase

    private val themeViewModel: ThemeViewModel by viewModels()
    private val mainViewModel: MainViewModel by viewModels()
    private var pendingAction: String? = null

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingAction = resolveWhitelistedAction(
            action = intent.action,
            targetPackage = packageName,
            callingPackage = intent.component?.packageName ?: intent.`package`,
        )
    }

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)

        pendingAction = resolveWhitelistedAction(
            action = intent?.action,
            targetPackage = packageName,
            callingPackage = intent?.component?.packageName ?: intent?.`package`,
        )

        // Keep the splash screen on screen until start destination is determined
        splashScreen.setKeepOnScreenCondition {
            mainViewModel.startDestination.value == null
        }

        enableEdgeToEdge()
        setContent {
            val startDestination by mainViewModel.startDestination.collectAsStateWithLifecycle()
            val themeSettings by themeViewModel.themeSettings.collectAsStateWithLifecycle()
            val databaseState by mainViewModel.databaseState.collectAsStateWithLifecycle()
            val securitySettings by mainViewModel.securitySettings.collectAsStateWithLifecycle()
            val windowSizeClass = calculateWindowSizeClass(this)

            // Global screen capture protection when enabled by the user
            WindowSecurityEffect(
                isSecure = false,
                blockGlobally = securitySettings.blockScreenshotsGlobally,
            )

            val destination = when (pendingAction) {
                ACTION_SCAN -> NavDestination.Scan
                else -> startDestination
            }
            if (destination != null) {
                ClipVaultTheme(settings = themeSettings) {
                    StorageGate(
                        state = databaseState,
                        onRetry = mainViewModel::retryDatabase,
                        onResetDatabase = mainViewModel::resetDatabase,
                    ) {
                        ClipVaultAppShell(
                            windowWidthSizeClass = windowSizeClass.widthSizeClass,
                            themeSettings = themeSettings,
                            onModeChange = themeViewModel::setThemeMode,
                            onAccentChange = themeViewModel::setAccentSource,
                            onAmoledChange = themeViewModel::setAmoledBlack,
                            onHighContrastChange = themeViewModel::setHighContrast,
                            startDestination = destination,
                        )
                    }
                }
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && ::captureClipboardUseCase.isInitialized) {
            lifecycleScope.launch {
                captureClipboardUseCase.capture(ClipSource.MANUAL)
            }
        }
    }

    companion object {
        const val ACTION_SCAN = "com.clipvault.app.action.SCAN"
        const val ACTION_ADD_CLIP = "com.clipvault.app.action.ADD_CLIP"
        val WHITELISTED_ACTIONS = setOf(ACTION_SCAN, ACTION_ADD_CLIP)

        /**
         * Resolves only explicit whitelisted intents, ignoring unwhitelisted actions and all extras.
         */
        fun resolveWhitelistedAction(
            action: String?,
            targetPackage: String,
            callingPackage: String?,
        ): String? {
            if (action == null || action !in WHITELISTED_ACTIONS) return null
            if (callingPackage != null && callingPackage != targetPackage) return null
            return action
        }
    }
}

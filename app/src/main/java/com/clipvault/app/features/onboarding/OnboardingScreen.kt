package com.clipvault.app.features.onboarding

import android.app.StatusBarManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.saurabhvision.clipvault.R
import com.clipvault.app.service.ClipTileService
import com.clipvault.app.ui.theme.ClipVaultTheme

private const val MAX_CONTENT_WIDTH = 480

/**
 * Stateful navigation route for the multi-step onboarding wizard.
 */
@Composable
fun OnboardingRoute(
    isReplay: Boolean,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
    onSetVaultLockClick: () -> Unit = {},
    viewModel: OnboardingViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    val sampleText = stringResource(R.string.wizard_try_sample_sentence)

    LaunchedEffect(isReplay) {
        viewModel.initReplay(isReplay)
    }

    DisposableEffect(lifecycleOwner, uiState.currentStep) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    viewModel.refreshKeyboardStatus()
                    if (uiState.currentStep == WizardStepId.ENABLE_KEYBOARD ||
                        uiState.currentStep == WizardStepId.SELECT_KEYBOARD
                    ) {
                        viewModel.startPolling()
                    }
                }
                Lifecycle.Event.ON_PAUSE -> viewModel.stopPolling()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.stopPolling()
        }
    }

    if (uiState.currentPage > 0) {
        BackHandler { viewModel.previousPage() }
    } else if (isReplay) {
        BackHandler { onFinish() }
    }

    OnboardingScreen(
        uiState = uiState,
        sampleText = sampleText,
        onNextPage = viewModel::nextPage,
        onPreviousPage = viewModel::previousPage,
        onPageSelected = viewModel::setPage,
        onEnableKeyboardClick = { openInputMethodSettings(context, viewModel.createInputMethodSettingsIntent()) },
        onSelectKeyboardClick = viewModel::showInputMethodPicker,
        onAddTileClick = { requestAddQuickTile(context) { viewModel.confirmTileAdded() } },
        onConfirmTileClick = viewModel::confirmTileAdded,
        onCopySampleClick = {
            copySampleToClipboard(context, sampleText)
            viewModel.onTryItSampleCopied(sampleText)
        },
        onSetVaultLockClick = onSetVaultLockClick,
        onOpenAutostartSettingsClick = { openOemAutostartSettings(context) },
        onOpenBatterySettingsClick = { openBatteryOptimizationSettings(context) },
        onOemDoneClick = viewModel::markOemBatteryDone,
        onOemSkipClick = viewModel::skipOemBatteryGuide,
        onSkipStepClick = viewModel::nextPage,
        onSkipAllClick = { viewModel.skipOnboarding(onFinish) },
        onFinishClick = { viewModel.finishOnboarding(onFinish) },
        modifier = modifier,
    )
}

@Composable
@Suppress("LongMethod", "LongParameterList")
fun OnboardingScreen(
    uiState: OnboardingUiState,
    sampleText: String = "",
    onNextPage: () -> Unit,
    onPreviousPage: () -> Unit,
    onPageSelected: (Int) -> Unit,
    onEnableKeyboardClick: () -> Unit,
    onSelectKeyboardClick: () -> Unit,
    onAddTileClick: () -> Unit = {},
    onConfirmTileClick: () -> Unit = {},
    onCopySampleClick: () -> Unit = {},
    onSetVaultLockClick: () -> Unit = {},
    onOpenAutostartSettingsClick: () -> Unit = {},
    onOpenBatterySettingsClick: () -> Unit = {},
    onOemDoneClick: () -> Unit = {},
    onOemSkipClick: () -> Unit = {},
    onSkipStepClick: () -> Unit = onNextPage,
    onSkipAllClick: () -> Unit = {},
    onFinishClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = ClipVaultTheme.spacing
    val pagerState = rememberPagerState(
        initialPage = uiState.currentPage,
        pageCount = { uiState.totalSteps },
    )

    LaunchedEffect(uiState.currentPage) {
        if (pagerState.currentPage != uiState.currentPage) {
            pagerState.animateScrollToPage(uiState.currentPage)
        }
    }
    LaunchedEffect(pagerState.currentPage) {
        if (pagerState.currentPage != uiState.currentPage) {
            onPageSelected(pagerState.currentPage)
        }
    }

    val currentStep = uiState.steps.getOrElse(pagerState.currentPage) { WizardStepId.WELCOME }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing),
        topBar = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.sm, vertical = spacing.xs),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (pagerState.currentPage > 0) {
                        IconButton(onClick = onPreviousPage) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.cd_navigate_back),
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.width(48.dp))
                    }
                    Text(
                        text = stringResource(
                            R.string.wizard_step_counter,
                            pagerState.currentPage + 1,
                            uiState.totalSteps,
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (!currentStep.isRequired && currentStep != WizardStepId.DONE) {
                        val onSkip = if (currentStep == WizardStepId.WELCOME) onSkipAllClick else onSkipStepClick
                        TextButton(onClick = onSkip) {
                            Text(stringResource(R.string.onboarding_action_skip))
                        }
                    } else {
                        Spacer(modifier = Modifier.width(48.dp))
                    }
                }
                LinearProgressIndicator(
                    progress = { (pagerState.currentPage + 1).toFloat() / uiState.totalSteps.toFloat() },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        bottomBar = {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 2.dp,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = MAX_CONTENT_WIDTH.dp)
                        .padding(horizontal = spacing.lg, vertical = spacing.md),
                ) {
                    if (currentStep == WizardStepId.DONE) {
                        Button(
                            onClick = onFinishClick,
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                        ) {
                            Text(
                                text = if (uiState.isReplay) {
                                    stringResource(R.string.onboarding_action_back_to_settings)
                                } else {
                                    stringResource(R.string.onboarding_action_open_app)
                                },
                            )
                        }
                    } else {
                        Button(
                            onClick = onNextPage,
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                        ) {
                            Text(
                                text = if (currentStep == WizardStepId.WELCOME) {
                                    stringResource(R.string.onboarding_action_get_started)
                                } else {
                                    stringResource(R.string.onboarding_action_continue)
                                },
                            )
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = false,
            modifier = Modifier.fillMaxSize().padding(innerPadding),
        ) { page ->
            val step = uiState.steps.getOrElse(page) { WizardStepId.WELCOME }
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = MAX_CONTENT_WIDTH.dp)
                        .padding(horizontal = spacing.lg, vertical = spacing.md)
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    when (step) {
                        WizardStepId.WELCOME -> WelcomeWizardStep()
                        WizardStepId.ENABLE_KEYBOARD -> EnableKeyboardWizardStep(
                            isKeyboardEnabled = uiState.isKeyboardEnabled,
                            onEnableClick = onEnableKeyboardClick,
                        )
                        WizardStepId.SELECT_KEYBOARD -> SelectKeyboardWizardStep(
                            isKeyboardEnabled = uiState.isKeyboardEnabled,
                            isKeyboardSelected = uiState.isKeyboardSelected,
                            onSelectClick = onSelectKeyboardClick,
                        )
                        WizardStepId.ADD_TILE -> AddTileWizardStep(
                            isTileConfirmed = uiState.isTileConfirmed,
                            onAddTileClick = onAddTileClick,
                            onConfirmTileClick = onConfirmTileClick,
                        )
                        WizardStepId.TRY_IT_NOW -> TryItNowWizardStep(
                            sampleText = sampleText,
                            isTryItSaved = uiState.isTryItSaved,
                            onCopySampleClick = onCopySampleClick,
                            onTryLaterClick = onNextPage,
                        )
                        WizardStepId.OEM_BACKGROUND -> OemBatteryGuideCard(
                            oemName = uiState.oemName.ifBlank { "Android" },
                            isDone = uiState.isOemBatteryDone,
                            onOpenAutostartClick = onOpenAutostartSettingsClick,
                            onOpenBatteryClick = onOpenBatterySettingsClick,
                            onDoneClick = onOemDoneClick,
                            onSkipClick = onOemSkipClick,
                        )
                        WizardStepId.VAULT_SETUP -> VaultSetupWizardStep(
                            isVaultSetUp = uiState.isVaultSetUp,
                            onSetVaultLockClick = onSetVaultLockClick,
                        )
                        WizardStepId.DONE -> DoneSummaryWizardStep(uiState = uiState)
                    }
                }
            }
        }
    }
}

private fun openInputMethodSettings(context: Context, intent: Intent) {
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        try {
            context.startActivity(Intent(Settings.ACTION_SETTINGS))
            Toast.makeText(
                context,
                context.getString(R.string.onboarding_oem_settings_fallback),
                Toast.LENGTH_SHORT,
            ).show()
        } catch (_: Exception) {
            // Fail closed silently
        }
    }
}

private fun requestAddQuickTile(context: Context, onAdded: () -> Unit) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        try {
            val statusBarManager = context.getSystemService(StatusBarManager::class.java)
            statusBarManager?.requestAddTileService(
                ComponentName(context, ClipTileService::class.java),
                context.getString(R.string.tile_clip_label),
                Icon.createWithResource(context, R.drawable.ic_qs_clip),
                context.mainExecutor,
            ) { result ->
                if (result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ||
                    result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED
                ) {
                    onAdded()
                }
            }
            return
        } catch (_: Exception) {
            // Fallback to how-to toast below
        }
    }
    Toast.makeText(context, context.getString(R.string.wizard_tile_howto), Toast.LENGTH_LONG).show()
}

private fun copySampleToClipboard(context: Context, sampleText: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText("ClipVault sample", sampleText))
}

private fun openOemAutostartSettings(context: Context) {
    val oemIntents = listOf(
        Intent().setComponent(ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")),
        Intent().setComponent(ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity")),
        Intent().setComponent(ComponentName("com.oplus.safecenter", "com.oplus.safecenter.permission.startup.StartupAppListActivity")),
        Intent().setComponent(ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity")),
        Intent().setComponent(ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity")),
        Intent().setComponent(ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity")),
        Intent().setComponent(ComponentName("com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity")),
    )
    for (intent in oemIntents) {
        try {
            context.startActivity(intent)
            return
        } catch (_: Exception) {
            // Try next OEM component
        }
    }
    openAppDetailsFallback(context)
}

private fun openBatteryOptimizationSettings(context: Context) {
    try {
        context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        return
    } catch (_: Exception) {
        // Fallback to app details
    }
    openAppDetailsFallback(context)
}

private fun openAppDetailsFallback(context: Context) {
    val appDetailsIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", context.packageName, null)
    }
    try {
        context.startActivity(appDetailsIntent)
    } catch (_: Exception) {
        runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS)) }
    }
}

package com.clipvault.app.features.onboarding

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clipvault.app.R
import com.clipvault.app.ui.theme.ClipVaultTheme

private const val MAX_CONTENT_WIDTH = 480

/**
 * Stateful navigation route for the onboarding flow.
 *
 * Owns lifecycle-aware keyboard polling, system intent execution with OEM fallbacks,
 * back-press interception, and ViewModel binding.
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

    LaunchedEffect(isReplay) {
        viewModel.initReplay(isReplay)
    }

    // Lifecycle-aware observation and polling
    DisposableEffect(lifecycleOwner, uiState.currentPage) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    viewModel.refreshKeyboardStatus()
                    if (uiState.currentPage == OnboardingUiState.PAGE_ENABLE_KEYBOARD) {
                        viewModel.startPolling()
                    }
                }
                Lifecycle.Event.ON_PAUSE -> {
                    viewModel.stopPolling()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.stopPolling()
        }
    }

    // Back button behavior:
    // Page 2 or 1: Navigate to previous onboarding page.
    // Page 0 during replay: Pop back to Settings.
    // Page 0 first run: Do nothing (default system back exits the app).
    if (uiState.currentPage > 0) {
        BackHandler {
            viewModel.previousPage()
        }
    } else if (isReplay) {
        BackHandler {
            onFinish()
        }
    }

    OnboardingScreen(
        uiState = uiState,
        onNextPage = viewModel::nextPage,
        onPreviousPage = viewModel::previousPage,
        onPageSelected = viewModel::setPage,
        onEnableKeyboardClick = {
            try {
                context.startActivity(viewModel.createInputMethodSettingsIntent())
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
        },
        onSelectKeyboardClick = {
            viewModel.showInputMethodPicker()
        },
        onSetVaultLockClick = onSetVaultLockClick,
        onOpenAutostartSettingsClick = {
            openOemAutostartSettings(context)
        },
        onOpenBatterySettingsClick = {
            openBatteryOptimizationSettings(context)
        },
        onOemDoneClick = viewModel::markOemBatteryDone,
        onOemSkipClick = viewModel::skipOemBatteryGuide,
        onSkipClick = {
            viewModel.skipOnboarding(onFinish)
        },
        onFinishClick = {
            viewModel.finishOnboarding(onFinish)
        },
        modifier = modifier,
    )
}

/**
 * Stateless onboarding screen rendering the 3-step first-run flow via [HorizontalPager].
 */
@Composable
@Suppress("LongMethod", "LongParameterList")
fun OnboardingScreen(
    uiState: OnboardingUiState,
    onNextPage: () -> Unit,
    onPreviousPage: () -> Unit,
    onPageSelected: (Int) -> Unit,
    onEnableKeyboardClick: () -> Unit,
    onSelectKeyboardClick: () -> Unit,
    onSetVaultLockClick: () -> Unit = {},
    onOpenAutostartSettingsClick: () -> Unit = {},
    onOpenBatterySettingsClick: () -> Unit = {},
    onOemDoneClick: () -> Unit = {},
    onOemSkipClick: () -> Unit = {},
    onSkipClick: () -> Unit,
    onFinishClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = ClipVaultTheme.spacing
    val pagerState = rememberPagerState(
        initialPage = uiState.currentPage,
        pageCount = { OnboardingUiState.TOTAL_PAGES },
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

                    if (pagerState.currentPage < OnboardingUiState.PAGE_ALL_SET) {
                        TextButton(onClick = onSkipClick) {
                            Text(stringResource(R.string.onboarding_action_skip))
                        }
                    }
                }
                LinearProgressIndicator(
                    progress = {
                        (pagerState.currentPage + 1).toFloat() / OnboardingUiState.TOTAL_PAGES.toFloat()
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        bottomBar = {
            OnboardingBottomBar(
                currentPage = pagerState.currentPage,
                isBothDone = uiState.isBothDone,
                isReplay = uiState.isReplay,
                onNextPage = onNextPage,
                onSkipClick = onSkipClick,
                onFinishClick = onFinishClick,
            )
        },
    ) { innerPadding ->
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = false,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) { page ->
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = MAX_CONTENT_WIDTH.dp)
                        .padding(horizontal = spacing.lg, vertical = spacing.md)
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    when (page) {
                        OnboardingUiState.PAGE_WELCOME -> WelcomePageContent()
                        OnboardingUiState.PAGE_ENABLE_KEYBOARD -> EnableKeyboardPageContent(
                            isKeyboardEnabled = uiState.isKeyboardEnabled,
                            isKeyboardSelected = uiState.isKeyboardSelected,
                            isVaultSetUp = uiState.isVaultSetUp,
                            isOemBatteryPromptNeeded = uiState.isOemBatteryPromptNeeded,
                            isOemBatteryDone = uiState.isOemBatteryDone,
                            isOemBatterySkipped = uiState.isOemBatterySkipped,
                            oemName = uiState.oemName,
                            onEnableClick = onEnableKeyboardClick,
                            onSelectClick = onSelectKeyboardClick,
                            onSetVaultLockClick = onSetVaultLockClick,
                            onOpenAutostartSettingsClick = onOpenAutostartSettingsClick,
                            onOpenBatterySettingsClick = onOpenBatterySettingsClick,
                            onOemDoneClick = onOemDoneClick,
                            onOemSkipClick = onOemSkipClick,
                        )
                        OnboardingUiState.PAGE_ALL_SET -> AllSetPageContent(
                            isKeyboardSelected = uiState.isKeyboardSelected,
                            isVaultSetUp = uiState.isVaultSetUp,
                            onSetVaultLockClick = onSetVaultLockClick,
                        )
                    }
                }
            }
        }
    }
}

@Composable
@Suppress("LongParameterList")
private fun OnboardingBottomBar(
    currentPage: Int,
    isBothDone: Boolean,
    isReplay: Boolean,
    onNextPage: () -> Unit,
    onSkipClick: () -> Unit,
    onFinishClick: () -> Unit,
) {
    val spacing = ClipVaultTheme.spacing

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
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Page Indicator
            Row(
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.semantics {
                    contentDescription = "Page ${currentPage + 1} of ${OnboardingUiState.TOTAL_PAGES}"
                },
            ) {
                repeat(OnboardingUiState.TOTAL_PAGES) { index ->
                    val isSelected = currentPage == index
                    val width by animateDpAsState(
                        targetValue = if (isSelected) 24.dp else 8.dp,
                        label = "dot_width",
                    )
                    val color by animateColorAsState(
                        targetValue = if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        },
                        label = "dot_color",
                    )

                    Box(
                        modifier = Modifier
                            .height(8.dp)
                            .width(width)
                            .background(color = color, shape = CircleShape),
                    )
                }
            }

            Spacer(modifier = Modifier.height(spacing.md))

            // Navigation Buttons Row
            when (currentPage) {
                OnboardingUiState.PAGE_WELCOME -> {
                    Button(
                        onClick = onNextPage,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                    ) {
                        Text(stringResource(R.string.onboarding_action_get_started))
                    }

                    Spacer(modifier = Modifier.height(spacing.xs))

                    TextButton(
                        onClick = onSkipClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                    ) {
                        Text(stringResource(R.string.onboarding_action_skip_setup))
                    }
                }
                OnboardingUiState.PAGE_ENABLE_KEYBOARD -> {
                    if (isBothDone) {
                        Button(
                            onClick = onNextPage,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                        ) {
                            Text(stringResource(R.string.onboarding_action_continue))
                        }
                    } else {
                        TextButton(
                            onClick = onNextPage,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                        ) {
                            Text(stringResource(R.string.onboarding_action_not_now))
                        }
                    }
                }
                OnboardingUiState.PAGE_ALL_SET -> {
                    Button(
                        onClick = onFinishClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                    ) {
                        Text(
                            text = if (isReplay) {
                                stringResource(R.string.onboarding_action_back_to_settings)
                            } else {
                                stringResource(R.string.onboarding_action_open_app)
                            },
                        )
                    }
                }
            }
        }
    }
}

private fun openOemAutostartSettings(context: Context) {
    val oemIntents = listOf(
        Intent().setComponent(
            ComponentName(
                "com.miui.securitycenter",
                "com.miui.permcenter.autostart.AutoStartManagementActivity",
            ),
        ),
        Intent().setComponent(
            ComponentName(
                "com.coloros.safecenter",
                "com.coloros.safecenter.permission.startup.StartupAppListActivity",
            ),
        ),
        Intent().setComponent(
            ComponentName(
                "com.oplus.safecenter",
                "com.oplus.safecenter.permission.startup.StartupAppListActivity",
            ),
        ),
        Intent().setComponent(
            ComponentName(
                "com.iqoo.secure",
                "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity",
            ),
        ),
        Intent().setComponent(
            ComponentName(
                "com.vivo.permissionmanager",
                "com.vivo.permissionmanager.activity.BgStartUpManagerActivity",
            ),
        ),
        Intent().setComponent(
            ComponentName(
                "com.huawei.systemmanager",
                "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
            ),
        ),
        Intent().setComponent(
            ComponentName(
                "com.samsung.android.lool",
                "com.samsung.android.sm.battery.ui.BatteryActivity",
            ),
        ),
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
        // Fallback to app details settings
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
        try {
            context.startActivity(Intent(Settings.ACTION_SETTINGS))
        } catch (_: Exception) {
            // Fail closed silently
        }
    }
}


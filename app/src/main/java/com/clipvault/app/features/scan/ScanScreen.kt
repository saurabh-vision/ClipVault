package com.clipvault.app.features.scan

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import com.clipvault.app.core.util.launchSafely
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.saurabhvision.clipvault.R
import com.clipvault.app.features.vault.VaultEntrySummary
import com.clipvault.app.features.vault.VaultEntryType
import com.clipvault.app.ui.components.WindowSecurityEffect
import kotlinx.coroutines.launch

/**
 * Screen providing 100% offline text recognition (OCR) and hardened QR code decoding.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScanScreen(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ScanViewModel = hiltViewModel(),
    onNavigateToTextTools: (String) -> Unit = {},
    onNavigateToVaultEdit: (token: String, type: VaultEntryType) -> Unit = { _, _ -> },
    onNavigateToAuthenticatorImport: (List<String>) -> Unit = {},
    onRequestUnlock: () -> Unit = {},
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var showLoginPicker by remember { mutableStateOf(false) }
    var eligibleLogins by remember { mutableStateOf<List<VaultEntrySummary>>(emptyList()) }
    var captureTrigger by remember { mutableIntStateOf(0) }

    WindowSecurityEffect(isSecure = true)

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { isGranted ->
        viewModel.onPermissionResult(isGranted)
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        viewModel.onPickImageResult(uri)
    }

    LaunchedEffect(Unit) {
        viewModel.uiEvents.collect { event ->
            when (event) {
                is ScanUiEvent.ShowToast -> {
                    scope.launch { snackbarHostState.showSnackbar(event.message) }
                }
                is ScanUiEvent.NavigateToTextTools -> onNavigateToTextTools(event.text)
                is ScanUiEvent.NavigateToVaultEdit -> onNavigateToVaultEdit(event.token, event.entryType)
                is ScanUiEvent.NavigateToAuthenticatorImport -> onNavigateToAuthenticatorImport(event.uris)
                is ScanUiEvent.RequestUnlock -> onRequestUnlock()
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.padding(end = 16.dp)) {
                        SegmentedButton(
                            selected = uiState.scanMode == ScanMode.TEXT,
                            onClick = { viewModel.setScanMode(ScanMode.TEXT) },
                            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                        ) {
                            Text(stringResource(R.string.scan_mode_text))
                        }
                        SegmentedButton(
                            selected = uiState.scanMode == ScanMode.QR,
                            onClick = { viewModel.setScanMode(ScanMode.QR) },
                            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                        ) {
                            Text(stringResource(R.string.scan_mode_qr))
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_navigate_back),
                        )
                    }
                },
                actions = {
                    if (uiState.permissionState == CameraPermissionState.GRANTED && uiState.hasTorch) {
                        IconButton(onClick = viewModel::toggleTorch) {
                            Icon(
                                imageVector = if (uiState.isTorchOn) Icons.Default.FlashOn else Icons.Default.FlashOff,
                                contentDescription = if (uiState.isTorchOn) {
                                    stringResource(R.string.scan_torch_off)
                                } else {
                                    stringResource(R.string.scan_torch_on)
                                },
                            )
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            when {
                uiState.scanMode == ScanMode.TEXT &&
                    (uiState.hasCapturedFrame || uiState.ocrResult != null || uiState.ocrError != null) -> {
                    OcrResultView(
                        uiState = uiState,
                        onLanguageSelected = viewModel::setLanguage,
                        onPsmToggled = {
                            val next = if (uiState.pageSegMode == PageSegMode.AUTO) {
                                PageSegMode.SINGLE_BLOCK
                            } else {
                                PageSegMode.AUTO
                            }
                            viewModel.setPageSegMode(next)
                        },
                        onJoinLinesToggled = viewModel::toggleJoinLines,
                        onTextEdited = viewModel::updateEditableText,
                        onCopyClick = { viewModel.copyToClipboard(uiState.editableOcrText) },
                        onSaveClipClick = viewModel::saveOcrAsClip,
                        onShareClick = {
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                putExtra(Intent.EXTRA_TEXT, uiState.editableOcrText)
                                type = "text/plain"
                            }
                            context.launchSafely(Intent.createChooser(sendIntent, null))
                        },
                        onTextToolsClick = { viewModel.triggerTextTools(uiState.editableOcrText) },
                        onScanAgainClick = viewModel::scanAgain,
                        onRetryClick = viewModel::retryOcr,
                    )
                }

                uiState.permissionState == CameraPermissionState.GRANTED -> {
                    CameraPreview(
                        scanMode = uiState.scanMode,
                        isTorchOn = uiState.isTorchOn,
                        onHasTorch = viewModel::setHasTorch,
                        onQrDetected = viewModel::onQrDetected,
                        onFrameCaptured = viewModel::onFrameCaptured,
                        onError = { error ->
                            scope.launch { snackbarHostState.showSnackbar(error) }
                        },
                        isScanningActive = uiState.qrResult == null,
                        captureTrigger = captureTrigger,
                    )

                    // Bottom Action Controls
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                )
                            },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) {
                            Icon(Icons.Default.Image, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.scan_choose_image))
                        }

                        if (uiState.scanMode == ScanMode.TEXT) {
                            Button(
                                onClick = { captureTrigger++ },
                                modifier = Modifier.size(64.dp),
                                shape = CircleShape,
                            ) {
                                Icon(
                                    Icons.Default.CameraAlt,
                                    contentDescription = stringResource(R.string.scan_capture_shutter),
                                )
                            }
                        }
                    }
                }

                else -> {
                    PermissionGatewayView(
                        state = uiState.permissionState,
                        onRequestCamera = {
                            permissionLauncher.launch(android.Manifest.permission.CAMERA)
                        },
                        onPickImage = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        },
                        onOpenSettings = {
                            val intent = Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", context.packageName, null),
                            )
                            context.launchSafely(intent)
                        },
                    )
                }
            }

            // QR Result Card Sheet (works from both live camera and gallery pick)
            uiState.qrResult?.let { qrContent ->
                QrResultSheet(
                    content = qrContent,
                    onDismiss = viewModel::scanAgain,
                    onCopyClick = { text, sensitive -> viewModel.copyToClipboard(text, sensitive) },
                    onSaveClipClick = { text -> viewModel.saveQrPlainTextAsClip(text) },
                    onCreateLogin = { totp -> viewModel.createTotpLogin(totp) },
                    onAddToLogin = { totp ->
                        scope.launch {
                            eligibleLogins = viewModel.loadEligibleLoginsWithoutTotp()
                            showLoginPicker = true
                        }
                    },
                    onSaveWifi = { wifi -> viewModel.createWifiEntry(wifi) },
                    onScanNextMigration = viewModel::scanAgain,
                    onCompleteMigration = viewModel::completeMigrationImport,
                    migrationCount = uiState.accumulatedMigrationUris.size,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth(),
                )
            }

            if (uiState.isProcessing) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color.Black.copy(alpha = 0.5f),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .semantics {
                                liveRegion = LiveRegionMode.Assertive
                                contentDescription = context.getString(R.string.scan_ocr_running)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = stringResource(R.string.scan_ocr_running),
                                style = MaterialTheme.typography.bodyLarge,
                                color = Color.White,
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            OutlinedButton(onClick = viewModel::cancelOcr) {
                                Text(
                                    text = stringResource(R.string.action_cancel),
                                    color = Color.White,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showLoginPicker) {
        val qrTotp = (uiState.qrResult as? QrContent.OtpAuthTotp)?.parsed
        AlertDialog(
            onDismissRequest = { showLoginPicker = false },
            title = { Text(stringResource(R.string.scan_select_login_title)) },
            text = {
                if (eligibleLogins.isEmpty()) {
                    Text(stringResource(R.string.scan_select_login_empty))
                } else {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        eligibleLogins.forEach { summary ->
                            TextButton(
                                onClick = {
                                    qrTotp?.let { viewModel.addTotpToExistingLogin(summary, it) }
                                    showLoginPicker = false
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(summary.title, modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLoginPicker = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

private fun Modifier.defaultMinSize(minHeight: androidx.compose.ui.unit.Dp): Modifier =
    this.height(minHeight)

package com.clipvault.app.features.scan

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Payment
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.clipvault.app.R
import com.clipvault.app.features.totp.ParsedOtpAuth

/**
 * Fallback view explaining camera permission and providing photo-picker access.
 */
@Composable
fun PermissionGatewayView(
    state: CameraPermissionState,
    onRequestCamera: () -> Unit,
    onPickImage: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Default.CameraAlt,
            contentDescription = null,
            modifier = Modifier.size(64.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Spacer(modifier = Modifier.height(16.dp))

        val titleRes = when (state) {
            CameraPermissionState.NO_CAMERA -> R.string.scan_no_camera
            CameraPermissionState.DENIED -> R.string.scan_permission_denied
            CameraPermissionState.PERMANENTLY_DENIED -> R.string.scan_permission_permanently_denied
            else -> R.string.scan_permission_rationale
        }

        Text(
            text = stringResource(titleRes),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 16.dp),
        )

        Spacer(modifier = Modifier.height(24.dp))

        if (state == CameraPermissionState.PERMANENTLY_DENIED) {
            Button(
                onClick = onOpenSettings,
                modifier = Modifier
                    .fillMaxWidth(0.8f)
                    .height(48.dp),
            ) {
                Icon(Icons.Default.Settings, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.scan_permission_open_settings))
            }
            Spacer(modifier = Modifier.height(12.dp))
        } else if (state != CameraPermissionState.NO_CAMERA) {
            Button(
                onClick = onRequestCamera,
                modifier = Modifier
                    .fillMaxWidth(0.8f)
                    .height(48.dp),
            ) {
                Icon(Icons.Default.CameraAlt, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.scan_use_camera))
            }
            Spacer(modifier = Modifier.height(12.dp))
        }

        OutlinedButton(
            onClick = onPickImage,
            modifier = Modifier
                .fillMaxWidth(0.8f)
                .height(48.dp),
        ) {
            Icon(Icons.Default.Image, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(R.string.scan_choose_image))
        }
    }
}

/**
 * Result screen for reviewing, editing, and dispatching recognized OCR text.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OcrResultView(
    uiState: ScanUiState,
    onLanguageSelected: (OcrLanguage) -> Unit,
    onPsmToggled: () -> Unit,
    onJoinLinesToggled: () -> Unit,
    onTextEdited: (String) -> Unit,
    onCopyClick: () -> Unit,
    onSaveClipClick: () -> Unit,
    onShareClick: () -> Unit,
    onTextToolsClick: () -> Unit,
    onScanAgainClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(16.dp),
    ) {
        // Language & PSM Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OcrLanguage.entries.forEach { lang ->
                FilterChip(
                    selected = uiState.selectedLanguage == lang,
                    onClick = { onLanguageSelected(lang) },
                    label = { Text(stringResource(lang.labelRes)) },
                )
            }

            FilterChip(
                selected = uiState.pageSegMode == PageSegMode.SINGLE_BLOCK,
                onClick = onPsmToggled,
                label = { Text(stringResource(R.string.scan_ocr_single_block)) },
            )

            FilterChip(
                selected = uiState.isJoinLinesEnabled,
                onClick = onJoinLinesToggled,
                label = { Text(stringResource(R.string.scan_ocr_join_lines)) },
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Low confidence warning
        if (uiState.ocrResult?.isLowConfidence == true) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Default.Warning, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.scan_ocr_low_confidence_warning),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }

        // Editable Text Field
        OutlinedTextField(
            value = uiState.editableOcrText,
            onValueChange = onTextEdited,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .height(280.dp),
            placeholder = { Text(stringResource(R.string.scan_ocr_running)) },
        )

        Spacer(modifier = Modifier.height(8.dp))

        // Stats strip
        uiState.ocrResult?.let { result ->
            Text(
                text = stringResource(
                    R.string.scan_ocr_stats,
                    result.wordCount,
                    uiState.editableOcrText.length,
                ),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Action Buttons
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = onCopyClick,
                modifier = Modifier.height(48.dp),
            ) {
                Icon(Icons.Default.ContentCopy, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.scan_action_copy))
            }

            Button(
                onClick = onSaveClipClick,
                modifier = Modifier.height(48.dp),
            ) {
                Icon(Icons.Default.Check, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.scan_action_save_clip))
            }

            OutlinedButton(
                onClick = onShareClick,
                modifier = Modifier.height(48.dp),
            ) {
                Icon(Icons.Default.Share, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.scan_action_share))
            }

            OutlinedButton(
                onClick = onTextToolsClick,
                modifier = Modifier.height(48.dp),
            ) {
                Icon(Icons.Default.TextFields, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.scan_action_text_tools))
            }

            TextButton(
                onClick = onScanAgainClick,
                modifier = Modifier.height(48.dp),
            ) {
                Icon(Icons.Default.Refresh, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.scan_action_scan_again))
            }
        }
    }
}

/**
 * Bottom card displaying decoded QR payload and typed safe actions.
 */
@Composable
fun QrResultSheet(
    content: QrContent,
    onDismiss: () -> Unit,
    onCopyClick: (String, Boolean) -> Unit,
    onSaveClipClick: (String) -> Unit,
    onCreateLogin: (ParsedOtpAuth) -> Unit,
    onAddToLogin: (ParsedOtpAuth) -> Unit,
    onSaveWifi: (QrContent.Wifi) -> Unit,
    onScanNextMigration: () -> Unit,
    onCompleteMigration: () -> Unit,
    migrationCount: Int,
    modifier: Modifier = Modifier,
) {
    ElevatedCard(
        modifier = modifier.padding(16.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            if (content.isSecretBearing) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.padding(bottom = 8.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Default.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.scan_qr_secret_badge),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }

            when (content) {
                is QrContent.OtpAuthTotp -> {
                    Text(
                        text = content.parsed.issuer ?: content.parsed.accountName ?: "TOTP Secret",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    content.parsed.accountName?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall)
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onCreateLogin(content.parsed) }) {
                            Text(stringResource(R.string.scan_qr_action_create_login))
                        }
                        OutlinedButton(onClick = { onAddToLogin(content.parsed) }) {
                            Text(stringResource(R.string.scan_qr_action_add_to_login))
                        }
                    }
                }
                is QrContent.OtpAuthMigration -> {
                    Text(
                        text = stringResource(R.string.scan_qr_migration_accumulated, migrationCount),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onScanNextMigration) {
                            Text(stringResource(R.string.scan_qr_scan_next))
                        }
                        OutlinedButton(onClick = onCompleteMigration) {
                            Text(stringResource(R.string.scan_qr_done))
                        }
                    }
                }
                is QrContent.Wifi -> {
                    Text(text = content.ssid, style = MaterialTheme.typography.titleMedium)
                    Text(text = "Security: ${content.security.name}", style = MaterialTheme.typography.bodySmall)
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onSaveWifi(content) }) {
                            Text(stringResource(R.string.scan_qr_action_save_wifi))
                        }
                        content.password?.let { pwd ->
                            OutlinedButton(onClick = { onCopyClick(pwd, true) }) {
                                Text(stringResource(R.string.scan_qr_action_copy_password))
                            }
                        }
                    }
                }
                is QrContent.Url -> {
                    Text(text = content.host, style = MaterialTheme.typography.titleMedium)
                    Text(text = content.normalizedUrl, style = MaterialTheme.typography.bodySmall)
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onCopyClick(content.normalizedUrl, false) }) {
                            Text(stringResource(R.string.scan_action_copy))
                        }
                        OutlinedButton(onClick = { onSaveClipClick(content.normalizedUrl) }) {
                            Text(stringResource(R.string.scan_action_save_clip))
                        }
                    }
                }
                is QrContent.PlainText -> {
                    Text(
                        text = content.text.take(150),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onCopyClick(content.text, false) }) {
                            Text(stringResource(R.string.scan_action_copy))
                        }
                        OutlinedButton(onClick = { onSaveClipClick(content.text) }) {
                            Text(stringResource(R.string.scan_action_save_clip))
                        }
                    }
                }
                else -> {
                    Text(
                        text = (content as? QrContent.Unsupported)?.reason
                            ?: stringResource(R.string.scan_qr_unsupported),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(onClick = onDismiss) {
                        Text(stringResource(R.string.scan_action_scan_again))
                    }
                }
            }
        }
    }
}


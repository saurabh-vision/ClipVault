package com.clipvault.app.features.privacy

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.saurabhvision.clipvault.R
import com.clipvault.app.core.util.ClipboardHelper
import com.clipvault.app.features.tools.SmartActionLauncher
import com.clipvault.app.ui.theme.ClipVaultTheme
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VerifyScreen(
    onBack: () -> Unit,
    onNavigateToShareCard: () -> Unit,
    clipboardHelper: ClipboardHelper,
    smartActionLauncher: SmartActionLauncher,
    modifier: Modifier = Modifier,
    viewModel: VerifyViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val spacing = ClipVaultTheme.spacing

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.title_verify)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_cancel),
                        )
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        if (state.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = spacing.md),
                verticalArrangement = Arrangement.spacedBy(spacing.md),
            ) {
                // 1. Overall Status Header Card
                item {
                    OverallStatusCard(summary = state.summary)
                }

                // 2. Checks Grouped by Category
                val categories = listOf(
                    PrivacyCategory.NETWORK to (R.string.verify_category_network to Icons.Default.Public),
                    PrivacyCategory.COMPONENTS to (R.string.verify_category_components to Icons.Default.Layers),
                    PrivacyCategory.BUILD to (R.string.verify_category_build to Icons.Default.Build),
                    PrivacyCategory.DATA to (R.string.verify_category_data to Icons.Default.Storage),
                )

                categories.forEach { (cat, info) ->
                    val catChecks = state.checks.filter { it.category == cat }
                    if (catChecks.isNotEmpty()) {
                        item {
                            CategoryHeader(titleRes = info.first, icon = info.second)
                        }
                        items(catChecks, key = { it.id }) { check ->
                            PrivacyCheckCard(
                                check = check,
                                isExpanded = state.expandedCheckIds.contains(check.id),
                                onToggle = { viewModel.toggleCheckExpanded(check.id) },
                                onCopy = { text, label ->
                                    clipboardHelper.copy(text, isSensitive = false)
                                    scope.launch { snackbarHostState.showSnackbar("Copied $label") }
                                },
                            )
                        }
                    }
                }

                // 3. Network Self-Test Card
                item {
                    NetworkSelfTestCard(
                        isRunning = state.isRunningSelfTest,
                        result = state.selfTestResult,
                        onRun = { viewModel.runNetworkSelfTest() },
                    )
                }

                // 4. APK Checksum Streaming Card
                item {
                    ApkChecksumCard(
                        checksumState = state.checksumState,
                        snapshot = state.snapshot,
                        onCompute = { viewModel.calculateChecksum() },
                        onCancel = { viewModel.cancelChecksum() },
                        onCopy = { hash ->
                            clipboardHelper.copy(hash, isSensitive = false)
                            scope.launch { snackbarHostState.showSnackbar("Checksum copied") }
                        },
                    )
                }

                // 5. Bundled Dependencies Button
                item {
                    OutlinedButton(
                        onClick = { viewModel.setShowingDependencySheet(true) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Default.Layers, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(spacing.xs))
                        Text(stringResource(R.string.action_view_dependencies, state.dependencies.size))
                    }
                }

                // 6. What this screen cannot prove Disclaimer
                item {
                    DisclaimerCard()
                }

                // 7. Outside Verification Commands
                item {
                    OutsideVerificationCard(
                        packageName = state.snapshot?.packageName ?: "com.clipvault.app",
                        onCopy = { cmd ->
                            clipboardHelper.copy(cmd, isSensitive = false)
                            scope.launch { snackbarHostState.showSnackbar("Command copied") }
                        },
                    )
                }

                // 8. External Links (if REPO_URL is non-blank)
                if (PrivacyConstants.REPO_URL.isNotBlank()) {
                    item {
                        ExternalLinksCard(
                            onOpenUrl = { url -> smartActionLauncher.openUrl(url) },
                        )
                    }
                }

                // 9. Share Privacy Card CTA
                item {
                    SharePrivacyCardSection(
                        canShare = state.summary?.canSharePrivacyCard == true,
                        onShare = onNavigateToShareCard,
                    )
                    Spacer(modifier = Modifier.height(spacing.xl))
                }
            }
        }
    }

    // Modal Bottom Sheet for Bundled Dependencies
    if (state.isShowingDependencySheet) {
        DependencyListSheet(
            dependencies = state.dependencies,
            searchQuery = state.dependencySearchQuery,
            onSearchChange = { viewModel.setDependencySearchQuery(it) },
            onDismiss = {
                viewModel.setDependencySearchQuery("")
                viewModel.setShowingDependencySheet(false)
            },
            onCopy = { dep ->
                clipboardHelper.copy(dep, isSensitive = false)
                scope.launch { snackbarHostState.showSnackbar("Copied coordinate") }
            },
        )
    }
}

private data class StatusVisuals(
    val bgColor: androidx.compose.ui.graphics.Color,
    val iconColor: androidx.compose.ui.graphics.Color,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val title: String,
)

@Composable
private fun OverallStatusCard(summary: OverallCheckSummary?) {
    val spacing = ClipVaultTheme.spacing
    val visuals = when (summary?.status) {
        PrivacyCheckStatus.FAIL -> StatusVisuals(
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
            Icons.Default.Error,
            stringResource(R.string.verify_overall_warning, summary.failCount + summary.warnCount),
        )
        PrivacyCheckStatus.WARN -> StatusVisuals(
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer,
            Icons.Default.Warning,
            stringResource(R.string.verify_overall_warning, summary.warnCount),
        )
        else -> StatusVisuals(
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
            Icons.Default.Shield,
            stringResource(R.string.verify_overall_pass),
        )
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = visuals.bgColor),
        shape = RoundedCornerShape(16.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(visuals.iconColor.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(visuals.icon, contentDescription = null, tint = visuals.iconColor, modifier = Modifier.size(28.dp))
            }
            Spacer(modifier = Modifier.width(spacing.md))
            Column {
                Text(
                    text = visuals.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = visuals.iconColor,
                )
                Text(
                    text = stringResource(R.string.verify_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = visuals.iconColor.copy(alpha = 0.85f),
                )
            }
        }
    }
}

@Composable
private fun CategoryHeader(titleRes: Int, icon: ImageVector) {
    val spacing = ClipVaultTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = spacing.sm, bottom = spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Spacer(modifier = Modifier.width(spacing.xs))
        Text(
            text = stringResource(titleRes),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun PrivacyCheckCard(
    check: PrivacyCheck,
    isExpanded: Boolean,
    onToggle: () -> Unit,
    onCopy: (String, String) -> Unit,
) {
    val spacing = ClipVaultTheme.spacing

    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle),
        shape = RoundedCornerShape(12.dp),
    ) {
        Column(modifier = Modifier.padding(spacing.md)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StatusBadge(status = check.status)
                    Spacer(modifier = Modifier.width(spacing.sm))
                    Text(
                        text = stringResource(check.titleRes),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                    )
                }
                Icon(
                    imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                )
            }

            AnimatedVisibility(visible = isExpanded) {
                Column(modifier = Modifier.padding(top = spacing.sm)) {
                    Text(
                        text = "Evidence:",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    check.evidence.forEach { ev ->
                        Text(
                            text = "• $ev",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(vertical = 2.dp),
                        )
                    }

                    Spacer(modifier = Modifier.height(spacing.xs))
                    Text(
                        text = "How to verify independently:",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = stringResource(check.howToVerifyRes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    if (!check.copyableCommand.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(spacing.xs))
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = spacing.sm, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = check.copyableCommand,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = { onCopy(check.copyableCommand, "Command") },
                                    modifier = Modifier.size(32.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ContentCopy,
                                        contentDescription = "Copy command",
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusBadge(status: PrivacyCheckStatus) {
    val (bgColor, textColor, labelRes) = when (status) {
        PrivacyCheckStatus.PASS -> Triple(
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
            R.string.verify_status_pass,
        )
        PrivacyCheckStatus.INFO -> Triple(
            MaterialTheme.colorScheme.surfaceContainerHigh,
            MaterialTheme.colorScheme.onSurfaceVariant,
            R.string.verify_status_info,
        )
        PrivacyCheckStatus.WARN -> Triple(
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer,
            R.string.verify_status_warn,
        )
        PrivacyCheckStatus.FAIL -> Triple(
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
            R.string.verify_status_fail,
        )
    }

    Surface(
        color = bgColor,
        shape = RoundedCornerShape(4.dp),
    ) {
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = textColor,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun NetworkSelfTestCard(
    isRunning: Boolean,
    result: NetworkSelfTestResult?,
    onRun: () -> Unit,
) {
    val spacing = ClipVaultTheme.spacing

    ElevatedCard(shape = RoundedCornerShape(12.dp)) {
        Column(modifier = Modifier.padding(spacing.md)) {
            Text(
                text = stringResource(R.string.network_test_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(modifier = Modifier.height(spacing.xs))
            Text(
                text = stringResource(R.string.network_test_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(modifier = Modifier.height(spacing.sm))
            if (isRunning) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(spacing.xs))
                    Text(stringResource(R.string.network_test_running), style = MaterialTheme.typography.bodySmall)
                }
            } else if (result != null) {
                val (color, textRes) = when (result) {
                    NetworkSelfTestResult.BLOCKED_BY_OS ->
                        MaterialTheme.colorScheme.primary to R.string.network_test_blocked_by_os
                    NetworkSelfTestResult.CAN_OPEN_SOCKETS ->
                        MaterialTheme.colorScheme.error to R.string.network_test_can_open
                    NetworkSelfTestResult.INCONCLUSIVE ->
                        MaterialTheme.colorScheme.onSurfaceVariant to R.string.network_test_inconclusive
                }
                Text(
                    text = stringResource(textRes),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = color,
                )
            }

            Spacer(modifier = Modifier.height(spacing.xs))
            Text(
                text = stringResource(R.string.network_test_limits),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(modifier = Modifier.height(spacing.sm))
            Button(
                onClick = onRun,
                enabled = !isRunning,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(spacing.xs))
                Text(stringResource(R.string.network_test_action))
            }
        }
    }
}

@Composable
private fun ApkChecksumCard(
    checksumState: ChecksumState,
    snapshot: PackageSnapshot?,
    onCompute: () -> Unit,
    onCancel: () -> Unit,
    onCopy: (String) -> Unit,
) {
    val spacing = ClipVaultTheme.spacing

    ElevatedCard(shape = RoundedCornerShape(12.dp)) {
        Column(modifier = Modifier.padding(spacing.md)) {
            Text(
                text = stringResource(R.string.apk_checksum_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = stringResource(R.string.apk_checksum_compare_notice),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(modifier = Modifier.height(spacing.sm))
            when (checksumState) {
                is ChecksumState.Idle -> {
                    Button(onClick = onCompute, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.apk_checksum_compute))
                    }
                }
                is ChecksumState.Hashing -> {
                    Column {
                        LinearProgressIndicator(
                            progress = { checksumState.progress },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(modifier = Modifier.height(spacing.xs))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val pct = (checksumState.progress * 100).toInt()
                            Text(
                                text = stringResource(R.string.apk_checksum_computing, pct),
                                style = MaterialTheme.typography.bodySmall,
                            )
                            TextButton(onClick = onCancel) {
                                Text(stringResource(R.string.action_cancel))
                            }
                        }
                    }
                }
                is ChecksumState.Complete -> {
                    Column {
                        val grouped = checksumState.sha256.chunked(8).joinToString(" ")
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(spacing.sm),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = grouped,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(onClick = { onCopy(checksumState.sha256) }) {
                                    Icon(Icons.Default.ContentCopy, contentDescription = "Copy hash")
                                }
                            }
                        }
                    }
                }
                is ChecksumState.Failed -> {
                    Text(
                        text = "Checksum calculation failed: ${checksumState.error}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            if (!snapshot?.splitSourceDirs.isNullOrEmpty()) {
                Spacer(modifier = Modifier.height(spacing.xs))
                Text(
                    text = stringResource(R.string.apk_splits_label, snapshot?.splitSourceDirs?.size ?: 0),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun DisclaimerCard() {
    val spacing = ClipVaultTheme.spacing
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(modifier = Modifier.padding(spacing.md)) {
            Text(
                text = stringResource(R.string.verify_disclaimer_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(modifier = Modifier.height(spacing.xs))
            Text(text = stringResource(R.string.verify_disclaimer_p1), style = MaterialTheme.typography.bodySmall)
            Text(text = stringResource(R.string.verify_disclaimer_p2), style = MaterialTheme.typography.bodySmall)
            Text(text = stringResource(R.string.verify_disclaimer_p3), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun OutsideVerificationCard(
    packageName: String,
    onCopy: (String) -> Unit,
) {
    val spacing = ClipVaultTheme.spacing
    val commands = listOf(
        "Dump Permissions" to
            "adb shell dumpsys package $packageName | grep -A 20 \"requested permissions:\"",
        "Verify Signature" to "apksigner verify --print-certs app-release.apk",
        "APK Checksum" to "sha256sum app-release.apk",
        "Exported Components" to
            "adb shell dumpsys package $packageName | grep -A 10 \"Activity Provider Service Receiver\"",
    )

    ElevatedCard(shape = RoundedCornerShape(12.dp)) {
        Column(modifier = Modifier.padding(spacing.md)) {
            Text(
                text = stringResource(R.string.verify_outside_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = stringResource(R.string.verify_outside_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(modifier = Modifier.height(spacing.sm))
            commands.forEach { (label, cmd) ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = cmd,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { onCopy(cmd) }, modifier = Modifier.size(48.dp)) {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = "Copy command",
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ExternalLinksCard(onOpenUrl: (String) -> Unit) {
    val spacing = ClipVaultTheme.spacing
    Card(shape = RoundedCornerShape(12.dp)) {
        Column(modifier = Modifier.padding(spacing.md)) {
            Text(
                text = "External Verification Links",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(modifier = Modifier.height(spacing.xs))
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
                TextButton(onClick = { onOpenUrl(PrivacyConstants.REPO_URL) }) {
                    Text(stringResource(R.string.action_source_code))
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                    )
                }
                TextButton(onClick = { onOpenUrl(PrivacyConstants.RELEASES_URL) }) {
                    Text(stringResource(R.string.action_releases_checksums))
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SharePrivacyCardSection(
    canShare: Boolean,
    onShare: () -> Unit,
) {
    val spacing = ClipVaultTheme.spacing
    Column(modifier = Modifier.fillMaxWidth()) {
        Button(
            onClick = onShare,
            enabled = canShare,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(spacing.xs))
            Text(stringResource(R.string.action_share_privacy_card))
        }
        if (!canShare) {
            Spacer(modifier = Modifier.height(spacing.xs))
            Text(
                text = stringResource(R.string.action_privacy_card_disabled),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DependencyListSheet(
    dependencies: List<String>,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onCopy: (String) -> Unit,
) {
    val spacing = ClipVaultTheme.spacing
    val sheetState = rememberModalBottomSheetState()
    val filtered = remember(dependencies, searchQuery) {
        if (searchQuery.isBlank()) {
            dependencies
        } else {
            dependencies.filter { it.contains(searchQuery, ignoreCase = true) }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.md),
        ) {
            Text(
                text = stringResource(R.string.action_view_dependencies, dependencies.size),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(spacing.sm))
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text(stringResource(R.string.verify_search_dependencies_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(spacing.sm))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(350.dp),
            ) {
                items(filtered) { dep ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onCopy(dep) }
                            .padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = dep,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = "Copy coordinate",
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}



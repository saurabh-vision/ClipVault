package com.clipvault.app.features.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.saurabhvision.clipvault.R
import com.clipvault.app.ui.components.AppCard
import com.clipvault.app.ui.components.ConfirmDialog
import com.clipvault.app.ui.theme.ClipVaultTheme
import kotlinx.coroutines.flow.Flow

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingRowItem(
    icon: ImageVector,
    title: String,
    helperText: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    currentValue: String? = null,
    isRecommended: Boolean = false,
    isDestructive: Boolean = false,
    enabled: Boolean = true,
    trailing: @Composable (() -> Unit)? = null,
) {
    val spacing = ClipVaultTheme.spacing
    val alpha = if (enabled) 1f else 0.38f
    val iconColor = if (isDestructive) {
        MaterialTheme.colorScheme.error.copy(alpha = alpha)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha)
    }
    val titleColor = if (isDestructive) {
        MaterialTheme.colorScheme.error.copy(alpha = alpha)
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = alpha)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = spacing.md, vertical = spacing.smMd),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconColor,
            modifier = Modifier.size(24.dp),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(spacing.xxs),
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                verticalArrangement = Arrangement.spacedBy(spacing.xxs),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = titleColor,
                )
                if (isRecommended) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.settings_recommended_badge),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            Text(
                text = helperText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
            )
        }
        if (trailing != null) {
            trailing()
        } else if (!currentValue.isNullOrBlank()) {
            Text(
                text = currentValue,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary.copy(alpha = alpha),
                textAlign = TextAlign.End,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 116.dp),
            )
        }
    }
}

@Composable
fun SettingsCategoryCard(
    icon: ImageVector,
    title: String,
    summary: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = ClipVaultTheme.spacing
    AppCard(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 64.dp)
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun SettingsHealthCard(
    summary: SettingsHealthSummary,
    keyboardStatusText: String,
    tileStatusText: String,
    backupStatusText: String,
    vaultStatusText: String,
    onFixKeyboard: () -> Unit,
    onFixTile: () -> Unit,
    onFixBackup: () -> Unit,
    onFixVault: () -> Unit,
    onFixNotification: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = ClipVaultTheme.spacing
    AppCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(spacing.md),
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            Text(
                text = stringResource(R.string.settings_health_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { heading() },
            )
            Spacer(modifier = Modifier.height(spacing.xxs))
            HealthStatusRow(
                label = stringResource(R.string.settings_health_keyboard),
                statusText = keyboardStatusText,
                tone = summary.keyboardTone,
                onFix = if (summary.keyboardTone != HealthTone.GOOD) onFixKeyboard else null,
            )
            HealthStatusRow(
                label = stringResource(R.string.settings_health_tile),
                statusText = tileStatusText,
                tone = summary.tileTone,
                onFix = if (summary.tileTone != HealthTone.GOOD) onFixTile else null,
            )
            HealthStatusRow(
                label = stringResource(R.string.settings_health_backup),
                statusText = backupStatusText,
                tone = summary.backupTone,
                onFix = if (summary.backupTone != HealthTone.GOOD) onFixBackup else null,
            )
            HealthStatusRow(
                label = stringResource(R.string.settings_health_vault),
                statusText = vaultStatusText,
                tone = summary.vaultTone,
                onFix = if (summary.vaultTone != HealthTone.GOOD) onFixVault else null,
            )
            summary.notificationTone?.let { notifTone ->
                HealthStatusRow(
                    label = stringResource(R.string.settings_health_notif),
                    statusText = stringResource(
                        if (notifTone == HealthTone.GOOD) {
                            R.string.settings_health_ok
                        } else {
                            R.string.settings_health_notif_missing
                        },
                    ),
                    tone = notifTone,
                    onFix = if (notifTone != HealthTone.GOOD) onFixNotification else null,
                )
            }
        }
    }
}

@Composable
private fun HealthStatusRow(
    label: String,
    statusText: String,
    tone: HealthTone,
    onFix: (() -> Unit)?,
) {
    val spacing = ClipVaultTheme.spacing
    val icon = when (tone) {
        HealthTone.GOOD -> Icons.Default.CheckCircle
        HealthTone.WARNING -> Icons.Default.WarningAmber
        HealthTone.ACTION_NEEDED -> Icons.Default.ErrorOutline
    }
    val tint = when (tone) {
        HealthTone.GOOD -> ClipVaultTheme.colors.success
        HealthTone.WARNING -> MaterialTheme.colorScheme.tertiary
        HealthTone.ACTION_NEEDED -> MaterialTheme.colorScheme.error
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .padding(vertical = spacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = statusText,
                style = MaterialTheme.typography.labelSmall,
                color = tint,
            )
        }
        if (onFix != null) {
            TextButton(
                onClick = onFix,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) {
                Text(stringResource(R.string.settings_health_fix))
            }
        }
    }
}

@Composable
fun ResetToDefaultsButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = ClipVaultTheme.spacing
    OutlinedButton(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.md, vertical = spacing.sm)
            .defaultMinSize(minHeight = 48.dp),
    ) {
        Icon(
            imageVector = Icons.Default.RestartAlt,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(spacing.xs))
        Text(stringResource(R.string.settings_reset_defaults))
    }
}

@Composable
fun ResetDefaultsConfirmDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    ConfirmDialog(
        title = stringResource(R.string.settings_reset_defaults_title),
        message = stringResource(R.string.settings_reset_defaults_message),
        confirmLabel = stringResource(R.string.settings_reset_defaults),
        dismissLabel = stringResource(R.string.action_cancel),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}

@Composable
fun SettingsResetSnackbarEffect(
    targetCategory: SettingsCategory,
    resetEvents: Flow<SettingsCategory>?,
    snackbarHostState: SnackbarHostState,
    onUndo: () -> Unit,
) {
    val context = LocalContext.current
    LaunchedEffect(resetEvents, targetCategory) {
        resetEvents?.collect { category ->
            if (category == targetCategory) {
                val res = snackbarHostState.showSnackbar(
                    message = context.getString(R.string.settings_reset_defaults_done),
                    actionLabel = context.getString(R.string.settings_undo),
                    duration = SnackbarDuration.Long,
                )
                if (res == SnackbarResult.ActionPerformed) {
                    onUndo()
                }
            }
        }
    }
}

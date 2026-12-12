package com.clipvault.app.features.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DashboardCustomize
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.saurabhvision.clipvault.R
import com.clipvault.app.ui.theme.ClipVaultTheme

@Composable
internal fun WelcomeWizardStep() {
    val spacing = ClipVaultTheme.spacing
    Spacer(modifier = Modifier.height(spacing.md))
    TonalHeroIcon(icon = Icons.Default.ContentPaste)
    Spacer(modifier = Modifier.height(spacing.md))
    Text(
        text = stringResource(R.string.wizard_welcome_title),
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
    )
    Spacer(modifier = Modifier.height(spacing.sm))
    Text(
        text = stringResource(R.string.wizard_welcome_body),
        style = MaterialTheme.typography.bodyLarge,
        textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
internal fun EnableKeyboardWizardStep(
    isKeyboardEnabled: Boolean,
    onEnableClick: () -> Unit,
) {
    val spacing = ClipVaultTheme.spacing
    Spacer(modifier = Modifier.height(spacing.md))
    TonalHeroIcon(icon = Icons.Default.Keyboard)
    Spacer(modifier = Modifier.height(spacing.md))
    Text(
        text = stringResource(R.string.onboarding_step_a_title),
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
    )
    Spacer(modifier = Modifier.height(spacing.xs))
    Text(
        text = stringResource(R.string.onboarding_enable_desc),
        style = MaterialTheme.typography.bodyMedium,
        textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(modifier = Modifier.height(spacing.md))
    ReassuranceCard()
    Spacer(modifier = Modifier.height(spacing.md))
    StepChecklistCard(
        title = stringResource(R.string.onboarding_step_a_title),
        description = stringResource(R.string.onboarding_step_a_desc),
        actionText = stringResource(R.string.onboarding_step_a_action),
        doneText = stringResource(R.string.onboarding_step_a_done),
        isDone = isKeyboardEnabled,
        isEnabled = true,
        onClick = onEnableClick,
    )
}

@Composable
internal fun SelectKeyboardWizardStep(
    isKeyboardEnabled: Boolean,
    isKeyboardSelected: Boolean,
    onSelectClick: () -> Unit,
) {
    val spacing = ClipVaultTheme.spacing
    Spacer(modifier = Modifier.height(spacing.md))
    TonalHeroIcon(icon = Icons.Default.Keyboard)
    Spacer(modifier = Modifier.height(spacing.md))
    Text(
        text = stringResource(R.string.onboarding_step_b_title),
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
    )
    Spacer(modifier = Modifier.height(spacing.xs))
    Text(
        text = stringResource(R.string.onboarding_step_b_desc),
        style = MaterialTheme.typography.bodyMedium,
        textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(modifier = Modifier.height(spacing.lg))
    StepChecklistCard(
        title = stringResource(R.string.onboarding_step_b_title),
        description = stringResource(R.string.onboarding_step_b_desc),
        actionText = stringResource(R.string.onboarding_step_b_action),
        doneText = stringResource(R.string.onboarding_step_b_done),
        isDone = isKeyboardSelected,
        isEnabled = isKeyboardEnabled,
        disabledHint = if (!isKeyboardEnabled) {
            stringResource(R.string.onboarding_step_b_disabled_hint)
        } else {
            null
        },
        onClick = onSelectClick,
    )
}

@Composable
internal fun AddTileWizardStep(
    isTileConfirmed: Boolean,
    onAddTileClick: () -> Unit,
    onConfirmTileClick: () -> Unit,
) {
    val spacing = ClipVaultTheme.spacing
    Spacer(modifier = Modifier.height(spacing.md))
    TonalHeroIcon(icon = Icons.Default.DashboardCustomize)
    Spacer(modifier = Modifier.height(spacing.md))
    Text(
        text = stringResource(R.string.wizard_tile_title),
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
    )
    Spacer(modifier = Modifier.height(spacing.xs))
    Text(
        text = stringResource(R.string.wizard_tile_desc),
        style = MaterialTheme.typography.bodyMedium,
        textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(modifier = Modifier.height(spacing.lg))
    StepChecklistCard(
        title = stringResource(R.string.wizard_tile_card_title),
        description = stringResource(R.string.wizard_tile_howto),
        actionText = stringResource(R.string.wizard_tile_action),
        doneText = stringResource(R.string.wizard_tile_done),
        isDone = isTileConfirmed,
        isEnabled = true,
        onClick = onAddTileClick,
    )
    if (!isTileConfirmed) {
        Spacer(modifier = Modifier.height(spacing.xs))
        TextButton(onClick = onConfirmTileClick) {
            Text(stringResource(R.string.wizard_tile_confirm_manual))
        }
    }
}

@Composable
internal fun TryItNowWizardStep(
    sampleText: String,
    isTryItSaved: Boolean,
    onCopySampleClick: () -> Unit,
    onTryLaterClick: () -> Unit,
) {
    val spacing = ClipVaultTheme.spacing
    Spacer(modifier = Modifier.height(spacing.md))
    TonalHeroIcon(
        icon = if (isTryItSaved) Icons.Default.CheckCircle else Icons.Default.ContentCopy,
    )
    Spacer(modifier = Modifier.height(spacing.md))
    Text(
        text = stringResource(R.string.wizard_try_title),
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
    )
    Spacer(modifier = Modifier.height(spacing.xs))
    Text(
        text = stringResource(R.string.wizard_try_desc),
        style = MaterialTheme.typography.bodyMedium,
        textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(modifier = Modifier.height(spacing.md))

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(modifier = Modifier.padding(spacing.md)) {
            Text(
                text = sampleText,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
            )
            Spacer(modifier = Modifier.height(spacing.sm))
            Button(
                onClick = onCopySampleClick,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(spacing.xs))
                Text(stringResource(R.string.wizard_try_copy_action))
            }
        }
    }

    Spacer(modifier = Modifier.height(spacing.md))
    if (isTryItSaved) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = ClipVaultTheme.colors.success.copy(alpha = 0.14f),
            shape = RoundedCornerShape(12.dp),
        ) {
            Row(
                modifier = Modifier.padding(spacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = ClipVaultTheme.colors.success,
                )
                Spacer(modifier = Modifier.width(spacing.sm))
                Text(
                    text = stringResource(R.string.wizard_try_saved_success),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = ClipVaultTheme.colors.success,
                )
            }
        }
    } else {
        OutlinedButton(onClick = onTryLaterClick) {
            Text(stringResource(R.string.wizard_try_later))
        }
    }
}

@Composable
internal fun VaultSetupWizardStep(
    isVaultSetUp: Boolean,
    onSetVaultLockClick: () -> Unit,
) {
    val spacing = ClipVaultTheme.spacing
    Spacer(modifier = Modifier.height(spacing.md))
    TonalHeroIcon(icon = Icons.Default.Lock)
    Spacer(modifier = Modifier.height(spacing.md))
    Text(
        text = stringResource(R.string.onboarding_step_c_title),
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
    )
    Spacer(modifier = Modifier.height(spacing.sm))
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
        shape = RoundedCornerShape(12.dp),
    ) {
        Row(
            modifier = Modifier.padding(spacing.md),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = Icons.Default.WarningAmber,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(spacing.sm))
            Text(
                text = stringResource(R.string.wizard_vault_no_recovery_warning),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
    Spacer(modifier = Modifier.height(spacing.md))
    StepChecklistCard(
        title = stringResource(R.string.onboarding_step_c_title),
        description = stringResource(R.string.onboarding_step_c_desc),
        actionText = stringResource(R.string.onboarding_step_c_action),
        doneText = stringResource(R.string.onboarding_step_c_done),
        isDone = isVaultSetUp,
        isEnabled = true,
        onClick = onSetVaultLockClick,
    )
}

@Composable
internal fun DoneSummaryWizardStep(uiState: OnboardingUiState) {
    val spacing = ClipVaultTheme.spacing
    Spacer(modifier = Modifier.height(spacing.md))
    TonalHeroIcon(
        icon = Icons.Default.CheckCircle,
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        iconTint = MaterialTheme.colorScheme.primary,
    )
    Spacer(modifier = Modifier.height(spacing.md))
    Text(
        text = stringResource(R.string.onboarding_all_set_active_title),
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
    )
    Spacer(modifier = Modifier.height(spacing.md))

    SummaryStatusRow(stringResource(R.string.onboarding_step_a_title), uiState.isKeyboardEnabled)
    SummaryStatusRow(stringResource(R.string.onboarding_step_b_title), uiState.isKeyboardSelected)
    SummaryStatusRow(stringResource(R.string.wizard_tile_card_title), uiState.isTileConfirmed)
    if (uiState.isOemBatteryPromptNeeded) {
        SummaryStatusRow(
            stringResource(R.string.onboarding_oem_title, uiState.oemName.ifBlank { "Android" }),
            uiState.isOemBatteryDone,
        )
    }
    SummaryStatusRow(stringResource(R.string.onboarding_step_c_title), uiState.isVaultSetUp)
}

@Composable
private fun SummaryStatusRow(label: String, isDone: Boolean) {
    val spacing = ClipVaultTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (isDone) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (isDone) ClipVaultTheme.colors.success else MaterialTheme.colorScheme.outline,
            modifier = Modifier.size(22.dp),
        )
        Spacer(modifier = Modifier.width(spacing.sm))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (isDone) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ReassuranceCard() {
    val spacing = ClipVaultTheme.spacing
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        shape = RoundedCornerShape(12.dp),
    ) {
        Row(
            modifier = Modifier.padding(spacing.md),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = Icons.Default.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(spacing.sm))
            Text(
                text = stringResource(R.string.onboarding_android_warning_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

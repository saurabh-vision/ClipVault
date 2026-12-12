package com.clipvault.app.features.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.saurabhvision.clipvault.R
import com.clipvault.app.ui.theme.ClipVaultTheme

@Composable
internal fun WelcomePageContent() {
    val spacing = ClipVaultTheme.spacing

    Spacer(modifier = Modifier.height(spacing.lg))

    TonalHeroIcon(icon = Icons.Default.ContentPaste)

    Spacer(modifier = Modifier.height(spacing.lg))

    Text(
        text = stringResource(R.string.onboarding_welcome_title),
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onBackground,
    )

    Spacer(modifier = Modifier.height(spacing.xs))

    Text(
        text = stringResource(R.string.onboarding_welcome_subtitle),
        style = MaterialTheme.typography.bodyLarge,
        textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Spacer(modifier = Modifier.height(spacing.xl))

    ValuePropositionRow(
        icon = Icons.Default.History,
        title = stringResource(R.string.onboarding_value_history_title),
        description = stringResource(R.string.onboarding_value_history_desc),
    )

    Spacer(modifier = Modifier.height(spacing.md))

    ValuePropositionRow(
        icon = Icons.Default.Shield,
        title = stringResource(R.string.onboarding_value_privacy_title),
        description = stringResource(R.string.onboarding_value_privacy_desc),
    )

    Spacer(modifier = Modifier.height(spacing.md))

    ValuePropositionRow(
        icon = Icons.Default.Search,
        title = stringResource(R.string.onboarding_value_search_title),
        description = stringResource(R.string.onboarding_value_search_desc),
    )

    Spacer(modifier = Modifier.height(spacing.lg))
}

@Composable
internal fun ValuePropositionRow(
    icon: ImageVector,
    title: String,
    description: String,
) {
    val spacing = ClipVaultTheme.spacing

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }

        Spacer(modifier = Modifier.width(spacing.md))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(spacing.xxs))
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
@Suppress("LongMethod", "LongParameterList")
internal fun EnableKeyboardPageContent(
    isKeyboardEnabled: Boolean,
    isKeyboardSelected: Boolean,
    isVaultSetUp: Boolean,
    isOemBatteryPromptNeeded: Boolean,
    isOemBatteryDone: Boolean,
    isOemBatterySkipped: Boolean,
    oemName: String,
    onEnableClick: () -> Unit,
    onSelectClick: () -> Unit,
    onSetVaultLockClick: () -> Unit,
    onOpenAutostartSettingsClick: () -> Unit,
    onOpenBatterySettingsClick: () -> Unit,
    onOemDoneClick: () -> Unit,
    onOemSkipClick: () -> Unit,
) {
    val spacing = ClipVaultTheme.spacing

    Spacer(modifier = Modifier.height(spacing.md))

    TonalHeroIcon(icon = Icons.Default.Keyboard)

    Spacer(modifier = Modifier.height(spacing.md))

    Text(
        text = stringResource(R.string.onboarding_enable_title),
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onBackground,
    )

    Spacer(modifier = Modifier.height(spacing.xs))

    Text(
        text = stringResource(R.string.onboarding_enable_desc),
        style = MaterialTheme.typography.bodyMedium,
        textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Spacer(modifier = Modifier.height(spacing.lg))

    // Reassurance note BEFORE Enable Keyboard button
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

    Spacer(modifier = Modifier.height(spacing.md))

    // Step A: Enable ClipVault Keyboard
    StepChecklistCard(
        title = stringResource(R.string.onboarding_step_a_title),
        description = stringResource(R.string.onboarding_step_a_desc),
        actionText = stringResource(R.string.onboarding_step_a_action),
        doneText = stringResource(R.string.onboarding_step_a_done),
        isDone = isKeyboardEnabled,
        isEnabled = true,
        onClick = onEnableClick,
    )

    Spacer(modifier = Modifier.height(spacing.sm))

    // Step B: Select ClipVault Keyboard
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

    Spacer(modifier = Modifier.height(spacing.sm))

    // Step C: Set Vault Lock (Biometric / PIN)
    StepChecklistCard(
        title = stringResource(R.string.onboarding_step_c_title),
        description = stringResource(R.string.onboarding_step_c_desc),
        actionText = stringResource(R.string.onboarding_step_c_action),
        doneText = stringResource(R.string.onboarding_step_c_done),
        isDone = isVaultSetUp,
        isEnabled = true,
        onClick = onSetVaultLockClick,
    )

    // Optional OEM Autostart & Battery "No restrictions" Guide
    if (isOemBatteryPromptNeeded && !isOemBatterySkipped) {
        Spacer(modifier = Modifier.height(spacing.sm))
        OemBatteryGuideCard(
            oemName = oemName.ifBlank { "Android" },
            isDone = isOemBatteryDone,
            onOpenAutostartClick = onOpenAutostartSettingsClick,
            onOpenBatteryClick = onOpenBatterySettingsClick,
            onDoneClick = onOemDoneClick,
            onSkipClick = onOemSkipClick,
        )
    }

    if (!isKeyboardSelected) {
        Spacer(modifier = Modifier.height(spacing.sm))
        Text(
            text = stringResource(R.string.onboarding_skip_keyboard_disclaimer),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = spacing.xs),
        )
    }

    Spacer(modifier = Modifier.height(spacing.md))
}

@Composable
@Suppress("LongParameterList")
internal fun OemBatteryGuideCard(
    oemName: String,
    isDone: Boolean,
    onOpenAutostartClick: () -> Unit,
    onOpenBatteryClick: () -> Unit,
    onDoneClick: () -> Unit,
    onSkipClick: () -> Unit,
) {
    val spacing = ClipVaultTheme.spacing

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (isDone) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
            } else {
                MaterialTheme.colorScheme.surfaceContainer
            },
        ),
        shape = RoundedCornerShape(12.dp),
    ) {
        Column(modifier = Modifier.padding(spacing.md)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.onboarding_oem_title, oemName),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                if (isDone) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = stringResource(R.string.onboarding_oem_done_label),
                        tint = ClipVaultTheme.colors.success,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.height(spacing.xxs))
            Text(
                text = stringResource(R.string.onboarding_oem_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(spacing.sm))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                OutlinedButton(
                    onClick = onOpenAutostartClick,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = stringResource(R.string.onboarding_oem_autostart_action),
                        maxLines = 1,
                    )
                }
                OutlinedButton(
                    onClick = onOpenBatteryClick,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = stringResource(R.string.onboarding_oem_action),
                        maxLines = 1,
                    )
                }
            }
            if (!isDone) {
                Spacer(modifier = Modifier.height(spacing.xs))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onSkipClick) {
                        Text(stringResource(R.string.onboarding_action_skip))
                    }
                    Spacer(modifier = Modifier.width(spacing.xs))
                    Button(onClick = onDoneClick) {
                        Text(stringResource(R.string.onboarding_oem_done_action))
                    }
                }
            }
        }
    }
}

@Composable
@Suppress("LongParameterList")
internal fun StepChecklistCard(
    title: String,
    description: String,
    actionText: String,
    doneText: String,
    isDone: Boolean,
    isEnabled: Boolean,
    disabledHint: String? = null,
    onClick: () -> Unit,
) {
    val spacing = ClipVaultTheme.spacing
    val pendingLabel = stringResource(R.string.cd_onboarding_step_pending)
    val doneLabel = stringResource(R.string.cd_onboarding_step_done)
    val statusText = if (isDone) doneLabel else pendingLabel

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .semantics {
                liveRegion = LiveRegionMode.Polite
                contentDescription = "$title: $statusText"
            },
        colors = CardDefaults.cardColors(
            containerColor = if (isDone) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
            } else {
                MaterialTheme.colorScheme.surfaceContainer
            },
        ),
        shape = RoundedCornerShape(12.dp),
    ) {
        Column(
            modifier = Modifier.padding(spacing.md),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(spacing.xxs))
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Spacer(modifier = Modifier.width(spacing.sm))

                if (isDone) {
                    FilledTonalButton(
                        onClick = {},
                        enabled = false,
                        modifier = Modifier.height(40.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            tint = ClipVaultTheme.colors.success,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(spacing.xxs))
                        Text(
                            text = doneText,
                            color = ClipVaultTheme.colors.success,
                        )
                    }
                } else {
                    Button(
                        onClick = onClick,
                        enabled = isEnabled,
                        modifier = Modifier.height(40.dp),
                    ) {
                        Text(actionText)
                    }
                }
            }

            if (disabledHint != null) {
                Spacer(modifier = Modifier.height(spacing.xs))
                Text(
                    text = disabledHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
internal fun AllSetPageContent(
    isKeyboardSelected: Boolean,
    isVaultSetUp: Boolean = false,
    onSetVaultLockClick: () -> Unit = {},
) {
    val spacing = ClipVaultTheme.spacing

    Spacer(modifier = Modifier.height(spacing.md))

    TonalHeroIcon(
        icon = Icons.Default.CheckCircle,
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        iconTint = MaterialTheme.colorScheme.primary,
    )

    Spacer(modifier = Modifier.height(spacing.md))

    if (isKeyboardSelected) {
        ActiveKeyboardContent()
    } else {
        InactiveKeyboardContent()
    }

    Spacer(modifier = Modifier.height(spacing.md))

    // Final optional Vault setup step (skippable, can be done later)
    StepChecklistCard(
        title = stringResource(R.string.onboarding_step_c_title),
        description = stringResource(R.string.onboarding_step_c_desc),
        actionText = stringResource(R.string.onboarding_step_c_action),
        doneText = stringResource(R.string.onboarding_step_c_done),
        isDone = isVaultSetUp,
        isEnabled = true,
        onClick = onSetVaultLockClick,
    )

    Spacer(modifier = Modifier.height(spacing.md))
}

@Composable
private fun ActiveKeyboardContent() {
    val spacing = ClipVaultTheme.spacing
    var tryText by rememberSaveable { mutableStateOf("") }

    Text(
        text = stringResource(R.string.onboarding_all_set_active_title),
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onBackground,
    )

    Spacer(modifier = Modifier.height(spacing.xs))

    Text(
        text = stringResource(R.string.onboarding_all_set_active_subtitle),
        style = MaterialTheme.typography.bodyMedium,
        textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Spacer(modifier = Modifier.height(spacing.lg))

    OutlinedTextField(
        value = tryText,
        onValueChange = { tryText = it },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.onboarding_try_it_title)) },
        placeholder = { Text(stringResource(R.string.onboarding_try_it_placeholder)) },
        singleLine = false,
        maxLines = 3,
    )

    Spacer(modifier = Modifier.height(spacing.md))

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        shape = RoundedCornerShape(12.dp),
    ) {
        Row(
            modifier = Modifier.padding(spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Default.Lightbulb,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(spacing.sm))
            Text(
                text = stringResource(R.string.onboarding_tip_copy_paste),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun InactiveKeyboardContent() {
    val spacing = ClipVaultTheme.spacing

    Text(
        text = stringResource(R.string.onboarding_all_set_inactive_title),
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onBackground,
    )

    Spacer(modifier = Modifier.height(spacing.xs))

    Text(
        text = stringResource(R.string.onboarding_all_set_inactive_subtitle),
        style = MaterialTheme.typography.bodyMedium,
        textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Spacer(modifier = Modifier.height(spacing.lg))

    AlternativeCaptureItem(
        icon = Icons.Default.Share,
        title = stringResource(R.string.onboarding_alt_share_title),
        description = stringResource(R.string.onboarding_alt_share_desc),
    )

    Spacer(modifier = Modifier.height(spacing.sm))

    AlternativeCaptureItem(
        icon = Icons.Default.TextFields,
        title = stringResource(R.string.onboarding_alt_process_text_title),
        description = stringResource(R.string.onboarding_alt_process_text_desc),
    )

    Spacer(modifier = Modifier.height(spacing.sm))

    AlternativeCaptureItem(
        icon = Icons.Default.AddCircleOutline,
        title = stringResource(R.string.onboarding_alt_manual_title),
        description = stringResource(R.string.onboarding_alt_manual_desc),
    )

    Spacer(modifier = Modifier.height(spacing.md))

    Text(
        text = stringResource(R.string.onboarding_alt_keyboard_later_note),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.primary,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun AlternativeCaptureItem(
    icon: ImageVector,
    title: String,
    description: String,
) {
    val spacing = ClipVaultTheme.spacing

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        shape = RoundedCornerShape(12.dp),
    ) {
        Row(
            modifier = Modifier.padding(spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
            )
            Spacer(modifier = Modifier.width(spacing.md))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(spacing.xxs))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
internal fun TonalHeroIcon(
    icon: ImageVector,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    iconTint: Color = MaterialTheme.colorScheme.onPrimaryContainer,
) {
    Box(
        modifier = Modifier
            .size(80.dp)
            .background(
                color = containerColor,
                shape = CircleShape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(40.dp),
            tint = iconTint,
        )
    }
}


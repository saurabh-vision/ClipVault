package com.clipvault.app.features.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockClock
import androidx.compose.material.icons.filled.Password
import androidx.compose.material.icons.filled.PhonelinkLock
import androidx.compose.material.icons.filled.ScreenLockPortrait
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.fragment.app.FragmentActivity
import com.saurabhvision.clipvault.R
import com.clipvault.app.data.local.AutoLockTimeout
import com.clipvault.app.data.local.ClearDelay
import com.clipvault.app.data.local.SecuritySettings
import com.clipvault.app.security.CryptoResult
import com.clipvault.app.security.LockState
import com.clipvault.app.ui.components.ScreenScaffold
import com.clipvault.app.ui.components.SectionHeader
import com.clipvault.app.ui.components.findActivity
import com.clipvault.app.ui.theme.ClipVaultTheme
import kotlinx.coroutines.flow.Flow

@Composable
@Suppress("LongMethod", "LongParameterList")
fun SettingsPrivacySecurityScreen(
    securitySettings: SecuritySettings,
    lockState: LockState,
    isBiometricAvailable: Boolean,
    isBiometricEnabled: Boolean,
    resetEvents: Flow<SettingsCategory>?,
    onBackClick: () -> Unit,
    onAutoLockTimeoutChange: (AutoLockTimeout) -> Unit,
    onLockOnScreenOffChange: (Boolean) -> Unit,
    onToggleBiometricUnlock: (FragmentActivity, Boolean) -> Unit,
    onChangePassphrase: (CharArray, CharArray, (CryptoResult<Unit>) -> Unit) -> Unit,
    onLockNowClick: () -> Unit,
    onClearDelayChange: (ClearDelay) -> Unit,
    onClearOnLockChange: (Boolean) -> Unit,
    onApplyToSensitiveClipsChange: (Boolean) -> Unit,
    onBlockScreenshotsGloballyChange: (Boolean) -> Unit,
    onNavigateToAboutSecurity: () -> Unit,
    onResetDefaults: () -> Unit,
    onUndoReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = ClipVaultTheme.spacing
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var showAutoLockDialog by remember { mutableStateOf(false) }
    var showClearDelayDialog by remember { mutableStateOf(false) }
    var showChangePassphraseDialog by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }

    val isVaultSetUp = lockState !is LockState.SetupRequired

    SettingsResetSnackbarEffect(
        targetCategory = SettingsCategory.PRIVACY_SECURITY,
        resetEvents = resetEvents,
        snackbarHostState = snackbarHostState,
        onUndo = onUndoReset,
    )

    ScreenScaffold(
        title = stringResource(R.string.settings_cat_privacy_title),
        onBackClick = onBackClick,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        modifier = modifier,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(bottom = spacing.xl),
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            SectionHeader(title = stringResource(R.string.settings_section_vault_security))
            val autoLockLabel = when (securitySettings.autoLockTimeout) {
                AutoLockTimeout.IMMEDIATE -> stringResource(R.string.settings_vault_autolock_immediate)
                AutoLockTimeout.SEC_30 -> stringResource(R.string.settings_vault_autolock_30s)
                AutoLockTimeout.MIN_1 -> stringResource(R.string.settings_vault_autolock_1m)
                AutoLockTimeout.MIN_5 -> stringResource(R.string.settings_vault_autolock_5m)
                AutoLockTimeout.MIN_15 -> stringResource(R.string.settings_vault_autolock_15m)
            }
            SettingRowItem(
                icon = Icons.Default.Timer,
                title = stringResource(R.string.settings_vault_autolock_title),
                helperText = stringResource(R.string.settings_vault_autolock_helper),
                isRecommended = securitySettings.autoLockTimeout == AutoLockTimeout.MIN_1,
                currentValue = autoLockLabel,
                onClick = { showAutoLockDialog = true },
            )
            SettingRowItem(
                icon = Icons.Default.ScreenLockPortrait,
                title = stringResource(R.string.settings_vault_screen_off_title),
                helperText = stringResource(R.string.settings_vault_screen_off_desc),
                isRecommended = true,
                trailing = { Switch(checked = securitySettings.lockOnScreenOff, onCheckedChange = onLockOnScreenOffChange) },
                onClick = { onLockOnScreenOffChange(!securitySettings.lockOnScreenOff) },
            )
            SettingRowItem(
                icon = Icons.Default.Fingerprint,
                title = stringResource(R.string.settings_vault_biometric_title),
                helperText = stringResource(
                    if (isBiometricAvailable) R.string.settings_vault_biometric_desc else R.string.settings_vault_biometric_unavailable,
                ),
                enabled = isBiometricAvailable && isVaultSetUp,
                trailing = {
                    Switch(
                        checked = isBiometricEnabled,
                        enabled = isBiometricAvailable && isVaultSetUp,
                        onCheckedChange = { enabled ->
                            val activity = context.findActivity() as? FragmentActivity
                            if (activity != null) onToggleBiometricUnlock(activity, enabled)
                        },
                    )
                },
                onClick = {
                    if (isBiometricAvailable && isVaultSetUp) {
                        val activity = context.findActivity() as? FragmentActivity
                        if (activity != null) onToggleBiometricUnlock(activity, !isBiometricEnabled)
                    }
                },
            )
            SettingRowItem(
                icon = Icons.Default.Password,
                title = stringResource(R.string.settings_vault_change_passphrase_title),
                helperText = stringResource(R.string.settings_vault_change_passphrase_desc),
                enabled = isVaultSetUp,
                onClick = { showChangePassphraseDialog = true },
            )
            SettingRowItem(
                icon = Icons.Default.Lock,
                title = stringResource(R.string.settings_vault_lock_now_title),
                helperText = stringResource(R.string.settings_vault_lock_now_desc),
                enabled = lockState is LockState.Unlocked,
                onClick = onLockNowClick,
            )

            SectionHeader(title = stringResource(R.string.settings_section_clipboard_safety))
            val clearDelayLabel = when (securitySettings.clearDelay) {
                ClearDelay.OFF -> stringResource(R.string.settings_autoclear_off)
                ClearDelay.SEC_15 -> stringResource(R.string.settings_autoclear_15s)
                ClearDelay.SEC_30 -> stringResource(R.string.settings_autoclear_30s)
                ClearDelay.SEC_60 -> stringResource(R.string.settings_autoclear_60s)
                ClearDelay.MIN_2 -> stringResource(R.string.settings_autoclear_2m)
            }
            SettingRowItem(
                icon = Icons.Default.CleaningServices,
                title = stringResource(R.string.settings_autoclear_title),
                helperText = stringResource(R.string.settings_autoclear_helper),
                isRecommended = securitySettings.clearDelay == ClearDelay.SEC_30,
                currentValue = clearDelayLabel,
                onClick = { showClearDelayDialog = true },
            )
            SettingRowItem(
                icon = Icons.Default.LockClock,
                title = stringResource(R.string.settings_autoclear_on_lock_title),
                helperText = stringResource(R.string.settings_autoclear_on_lock_desc),
                trailing = { Switch(checked = securitySettings.clearOnLock, onCheckedChange = onClearOnLockChange) },
                onClick = { onClearOnLockChange(!securitySettings.clearOnLock) },
            )
            SettingRowItem(
                icon = Icons.Default.Security,
                title = stringResource(R.string.settings_autoclear_sensitive_clips_title),
                helperText = stringResource(R.string.settings_autoclear_sensitive_clips_desc),
                isRecommended = true,
                trailing = { Switch(checked = securitySettings.applyToSensitiveClips, onCheckedChange = onApplyToSensitiveClipsChange) },
                onClick = { onApplyToSensitiveClipsChange(!securitySettings.applyToSensitiveClips) },
            )
            SettingRowItem(
                icon = Icons.Default.PhonelinkLock,
                title = stringResource(R.string.settings_vault_block_screenshots_title),
                helperText = stringResource(R.string.settings_vault_block_screenshots_desc),
                trailing = { Switch(checked = securitySettings.blockScreenshotsGlobally, onCheckedChange = onBlockScreenshotsGloballyChange) },
                onClick = { onBlockScreenshotsGloballyChange(!securitySettings.blockScreenshotsGlobally) },
            )

            SettingRowItem(
                icon = Icons.Default.Shield,
                title = stringResource(R.string.settings_about_security_title),
                helperText = stringResource(R.string.settings_about_security_desc),
                onClick = onNavigateToAboutSecurity,
            )

            ResetToDefaultsButton(onClick = { showResetConfirm = true })
        }
    }

    if (showAutoLockDialog) {
        RadioOptionDialog(
            title = stringResource(R.string.settings_vault_autolock_title),
            options = listOf(
                RadioDialogOption(AutoLockTimeout.IMMEDIATE, stringResource(R.string.settings_vault_autolock_immediate)),
                RadioDialogOption(AutoLockTimeout.SEC_30, stringResource(R.string.settings_vault_autolock_30s)),
                RadioDialogOption(AutoLockTimeout.MIN_1, stringResource(R.string.settings_vault_autolock_1m)),
                RadioDialogOption(AutoLockTimeout.MIN_5, stringResource(R.string.settings_vault_autolock_5m)),
                RadioDialogOption(AutoLockTimeout.MIN_15, stringResource(R.string.settings_vault_autolock_15m)),
            ),
            selected = securitySettings.autoLockTimeout,
            onSelect = { onAutoLockTimeoutChange(it); showAutoLockDialog = false },
            onDismiss = { showAutoLockDialog = false },
        )
    }
    if (showClearDelayDialog) {
        RadioOptionDialog(
            title = stringResource(R.string.settings_autoclear_dialog_title),
            options = listOf(
                RadioDialogOption(ClearDelay.OFF, stringResource(R.string.settings_autoclear_off)),
                RadioDialogOption(ClearDelay.SEC_15, stringResource(R.string.settings_autoclear_15s)),
                RadioDialogOption(ClearDelay.SEC_30, stringResource(R.string.settings_autoclear_30s)),
                RadioDialogOption(ClearDelay.SEC_60, stringResource(R.string.settings_autoclear_60s)),
                RadioDialogOption(ClearDelay.MIN_2, stringResource(R.string.settings_autoclear_2m)),
            ),
            selected = securitySettings.clearDelay,
            onSelect = { onClearDelayChange(it); showClearDelayDialog = false },
            onDismiss = { showClearDelayDialog = false },
        )
    }
    if (showChangePassphraseDialog) {
        ChangePassphraseDialog(
            onDismiss = { showChangePassphraseDialog = false },
            onConfirmChange = onChangePassphrase,
        )
    }
    if (showResetConfirm) {
        ResetDefaultsConfirmDialog(
            onConfirm = { showResetConfirm = false; onResetDefaults() },
            onDismiss = { showResetConfirm = false },
        )
    }
}

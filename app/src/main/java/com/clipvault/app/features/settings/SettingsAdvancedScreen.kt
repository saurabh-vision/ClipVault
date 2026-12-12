package com.clipvault.app.features.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Rule
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.saurabhvision.clipvault.BuildConfig
import com.saurabhvision.clipvault.R
import com.clipvault.app.data.local.AutofillSettings
import com.clipvault.app.data.local.CaptureSettings
import com.clipvault.app.data.local.MatchingMode
import com.clipvault.app.data.local.ScanSettings
import com.clipvault.app.data.local.SecuritySettings
import com.clipvault.app.data.local.ToolsSettings
import com.clipvault.app.features.health.HealthSettings
import com.clipvault.app.features.health.OldPasswordThreshold
import com.clipvault.app.features.rules.OtpExpiry
import com.clipvault.app.ui.components.ScreenScaffold
import com.clipvault.app.ui.components.SectionHeader
import com.clipvault.app.ui.theme.ClipVaultTheme

@Composable
@Suppress("LongMethod", "LongParameterList")
fun SettingsAdvancedScreen(
    captureSettings: CaptureSettings,
    toolsSettings: ToolsSettings,
    securitySettings: SecuritySettings,
    healthSettings: HealthSettings,
    scanSettings: ScanSettings,
    autofillSettings: AutofillSettings,
    rulesCount: Int,
    onBackClick: () -> Unit,
    onNavigateToRules: () -> Unit,
    onOtpExpiryChange: (OtpExpiry) -> Unit,
    onShowActionButtonChange: (Boolean) -> Unit,
    onStripTrackingOnOpenChange: (Boolean) -> Unit,
    onWarnLookalikeLinksChange: (Boolean) -> Unit,
    onShowShareConfirmationChange: (Boolean) -> Unit,
    onHideCodesUntilTappedChange: (Boolean) -> Unit,
    onGroupCodeDigitsChange: (Boolean) -> Unit,
    onShowTimeWarningChange: (Boolean) -> Unit,
    onOldPasswordThresholdChange: (OldPasswordThreshold) -> Unit,
    onSuggestTotpChange: (Boolean) -> Unit,
    onWidgetClipCountChange: (Int) -> Unit,
    onWidgetIncludeFavoritesChange: (Boolean) -> Unit,
    onWidgetShowTextChange: (Boolean) -> Unit,
    onAutofillMatchingModeChange: (MatchingMode) -> Unit,
    onAutofillAllowNonHttpsChange: (Boolean) -> Unit,
    onAutofillOfferSaveChange: (Boolean) -> Unit,
    onAutofillShowUnlockChange: (Boolean) -> Unit,
    onNavigateToAutofillBlocklist: () -> Unit,
    onNavigateToThemePreview: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = ClipVaultTheme.spacing
    var showOtpDialog by remember { mutableStateOf(false) }
    var showOldPasswordDialog by remember { mutableStateOf(false) }
    var showWidgetCountDialog by remember { mutableStateOf(false) }
    var showMatchingDialog by remember { mutableStateOf(false) }

    ScreenScaffold(
        title = stringResource(R.string.settings_advanced_title),
        onBackClick = onBackClick,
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
            SectionHeader(title = stringResource(R.string.settings_section_clipboard))
            SettingRowItem(
                icon = Icons.AutoMirrored.Filled.Rule,
                title = stringResource(R.string.settings_clip_rules_title),
                helperText = stringResource(R.string.settings_clip_rules_desc),
                currentValue = pluralStringResource(R.plurals.settings_rules_count, rulesCount, rulesCount),
                onClick = onNavigateToRules,
            )
            SettingRowItem(
                icon = Icons.Default.Timer,
                title = stringResource(R.string.settings_otp_expiry_title),
                helperText = stringResource(R.string.settings_otp_expiry_helper),
                currentValue = when (captureSettings.otpExpiry) {
                    OtpExpiry.MIN_5 -> stringResource(R.string.otp_expiry_5m)
                    OtpExpiry.MIN_10 -> stringResource(R.string.otp_expiry_10m)
                    OtpExpiry.MIN_30 -> stringResource(R.string.otp_expiry_30m)
                    OtpExpiry.MIN_60 -> stringResource(R.string.otp_expiry_1h)
                    OtpExpiry.NEVER -> stringResource(R.string.otp_expiry_never)
                },
                onClick = { showOtpDialog = true },
            )
            SettingRowItem(
                icon = Icons.Default.AutoFixHigh,
                title = stringResource(R.string.settings_show_action_button_title),
                helperText = stringResource(R.string.settings_show_action_button_desc),
                trailing = { Switch(checked = toolsSettings.showActionButton, onCheckedChange = onShowActionButtonChange) },
                onClick = { onShowActionButtonChange(!toolsSettings.showActionButton) },
            )
            SettingRowItem(
                icon = Icons.Default.LinkOff,
                title = stringResource(R.string.settings_strip_tracking_title),
                helperText = stringResource(R.string.settings_strip_tracking_desc),
                trailing = { Switch(checked = toolsSettings.stripTrackingOnOpen, onCheckedChange = onStripTrackingOnOpenChange) },
                onClick = { onStripTrackingOnOpenChange(!toolsSettings.stripTrackingOnOpen) },
            )
            SettingRowItem(
                icon = Icons.Default.Security,
                title = stringResource(R.string.settings_warn_lookalike_title),
                helperText = stringResource(R.string.settings_warn_lookalike_desc),
                trailing = { Switch(checked = toolsSettings.warnLookalikeLinks, onCheckedChange = onWarnLookalikeLinksChange) },
                onClick = { onWarnLookalikeLinksChange(!toolsSettings.warnLookalikeLinks) },
            )
            SettingRowItem(
                icon = Icons.Default.Share,
                title = stringResource(R.string.settings_show_share_confirmation_title),
                helperText = stringResource(R.string.settings_show_share_confirmation_desc),
                trailing = { Switch(checked = captureSettings.showShareConfirmation, onCheckedChange = onShowShareConfirmationChange) },
                onClick = { onShowShareConfirmationChange(!captureSettings.showShareConfirmation) },
            )

            SectionHeader(title = stringResource(R.string.settings_section_vault_security))
            SettingRowItem(
                icon = Icons.Default.Lock,
                title = stringResource(R.string.settings_totp_hide_codes_title),
                helperText = stringResource(R.string.settings_totp_hide_codes_desc),
                trailing = { Switch(checked = securitySettings.hideCodesUntilTapped, onCheckedChange = onHideCodesUntilTappedChange) },
                onClick = { onHideCodesUntilTappedChange(!securitySettings.hideCodesUntilTapped) },
            )
            SettingRowItem(
                icon = Icons.Default.Lock,
                title = stringResource(R.string.settings_totp_group_digits_title),
                helperText = stringResource(R.string.settings_totp_group_digits_desc),
                trailing = { Switch(checked = securitySettings.groupCodeDigits, onCheckedChange = onGroupCodeDigitsChange) },
                onClick = { onGroupCodeDigitsChange(!securitySettings.groupCodeDigits) },
            )
            SettingRowItem(
                icon = Icons.Default.Timer,
                title = stringResource(R.string.settings_totp_time_warning_title),
                helperText = stringResource(R.string.settings_totp_time_warning_desc),
                trailing = { Switch(checked = securitySettings.showTimeWarning, onCheckedChange = onShowTimeWarningChange) },
                onClick = { onShowTimeWarningChange(!securitySettings.showTimeWarning) },
            )
            SettingRowItem(
                icon = Icons.Default.HealthAndSafety,
                title = stringResource(R.string.settings_health_old_password_title),
                helperText = stringResource(R.string.settings_health_old_password_helper),
                currentValue = when (healthSettings.oldPasswordThreshold) {
                    OldPasswordThreshold.DAY_90 -> stringResource(R.string.settings_health_old_90)
                    OldPasswordThreshold.DAY_180 -> stringResource(R.string.settings_health_old_180)
                    OldPasswordThreshold.YEAR_1 -> stringResource(R.string.settings_health_old_1y)
                    OldPasswordThreshold.YEAR_2 -> stringResource(R.string.settings_health_old_2y)
                    OldPasswordThreshold.NEVER -> stringResource(R.string.settings_health_old_never)
                },
                onClick = { showOldPasswordDialog = true },
            )
            SettingRowItem(
                icon = Icons.Default.HealthAndSafety,
                title = stringResource(R.string.settings_health_suggest_totp_title),
                helperText = stringResource(R.string.settings_health_suggest_totp_desc),
                trailing = { Switch(checked = healthSettings.suggestTotp, onCheckedChange = onSuggestTotpChange) },
                onClick = { onSuggestTotpChange(!healthSettings.suggestTotp) },
            )

            SectionHeader(title = stringResource(R.string.settings_quick_access_title))
            SettingRowItem(
                icon = Icons.Default.Widgets,
                title = stringResource(R.string.settings_widget_count_title),
                helperText = stringResource(R.string.settings_widget_count_desc, scanSettings.widgetClipCount),
                currentValue = scanSettings.widgetClipCount.toString(),
                onClick = { showWidgetCountDialog = true },
            )
            SettingRowItem(
                icon = Icons.Default.Widgets,
                title = stringResource(R.string.settings_widget_include_favorites_title),
                helperText = stringResource(R.string.settings_widget_include_favorites_desc),
                trailing = { Switch(checked = scanSettings.widgetIncludeFavorites, onCheckedChange = onWidgetIncludeFavoritesChange) },
                onClick = { onWidgetIncludeFavoritesChange(!scanSettings.widgetIncludeFavorites) },
            )
            SettingRowItem(
                icon = Icons.Default.Widgets,
                title = stringResource(R.string.settings_widget_show_text_title),
                helperText = stringResource(R.string.settings_widget_show_text_desc),
                trailing = { Switch(checked = scanSettings.widgetShowText, onCheckedChange = onWidgetShowTextChange) },
                onClick = { onWidgetShowTextChange(!scanSettings.widgetShowText) },
            )

            SectionHeader(title = stringResource(R.string.autofill_settings_title))
            SettingRowItem(
                icon = Icons.Default.Security,
                title = stringResource(R.string.autofill_matching_mode_title),
                helperText = stringResource(R.string.autofill_settings_helper),
                currentValue = stringResource(
                    if (autofillSettings.matchingMode == MatchingMode.BASE_DOMAIN) {
                        R.string.autofill_matching_mode_base
                    } else {
                        R.string.autofill_matching_mode_exact
                    },
                ),
                onClick = { showMatchingDialog = true },
            )
            SettingRowItem(
                icon = Icons.Default.Security,
                title = stringResource(R.string.autofill_allow_non_https_title),
                helperText = stringResource(R.string.autofill_allow_non_https_desc),
                trailing = { Switch(checked = autofillSettings.allowOnNonHttps, onCheckedChange = onAutofillAllowNonHttpsChange) },
                onClick = { onAutofillAllowNonHttpsChange(!autofillSettings.allowOnNonHttps) },
            )
            SettingRowItem(
                icon = Icons.Default.Security,
                title = stringResource(R.string.autofill_offer_save_title),
                helperText = stringResource(R.string.autofill_offer_save_desc),
                trailing = { Switch(checked = autofillSettings.offerToSaveLogins, onCheckedChange = onAutofillOfferSaveChange) },
                onClick = { onAutofillOfferSaveChange(!autofillSettings.offerToSaveLogins) },
            )
            SettingRowItem(
                icon = Icons.Default.Security,
                title = stringResource(R.string.autofill_show_unlock_title),
                helperText = stringResource(R.string.autofill_show_unlock_desc),
                trailing = { Switch(checked = autofillSettings.showUnlockPrompt, onCheckedChange = onAutofillShowUnlockChange) },
                onClick = { onAutofillShowUnlockChange(!autofillSettings.showUnlockPrompt) },
            )
            SettingRowItem(
                icon = Icons.Default.Block,
                title = stringResource(R.string.autofill_blocklist_title),
                helperText = stringResource(R.string.autofill_blocklist_subtitle, autofillSettings.blocklist.size),
                onClick = onNavigateToAutofillBlocklist,
            )

            if (BuildConfig.DEBUG) {
                SectionHeader(title = stringResource(R.string.settings_section_developer))
                SettingRowItem(
                    icon = Icons.Default.Palette,
                    title = stringResource(R.string.settings_theme_preview_title),
                    helperText = stringResource(R.string.settings_theme_preview_subtitle),
                    onClick = onNavigateToThemePreview,
                )
            }
        }
    }

    if (showOtpDialog) {
        RadioOptionDialog(
            title = stringResource(R.string.settings_otp_expiry_title),
            options = listOf(
                RadioDialogOption(OtpExpiry.MIN_5, stringResource(R.string.otp_expiry_5m)),
                RadioDialogOption(OtpExpiry.MIN_10, stringResource(R.string.otp_expiry_10m)),
                RadioDialogOption(OtpExpiry.MIN_30, stringResource(R.string.otp_expiry_30m)),
                RadioDialogOption(OtpExpiry.MIN_60, stringResource(R.string.otp_expiry_1h)),
                RadioDialogOption(OtpExpiry.NEVER, stringResource(R.string.otp_expiry_never)),
            ),
            selected = captureSettings.otpExpiry,
            onSelect = { onOtpExpiryChange(it); showOtpDialog = false },
            onDismiss = { showOtpDialog = false },
        )
    }
    if (showOldPasswordDialog) {
        RadioOptionDialog(
            title = stringResource(R.string.settings_health_old_password_title),
            options = listOf(
                RadioDialogOption(OldPasswordThreshold.DAY_90, stringResource(R.string.settings_health_old_90)),
                RadioDialogOption(OldPasswordThreshold.DAY_180, stringResource(R.string.settings_health_old_180)),
                RadioDialogOption(OldPasswordThreshold.YEAR_1, stringResource(R.string.settings_health_old_1y)),
                RadioDialogOption(OldPasswordThreshold.YEAR_2, stringResource(R.string.settings_health_old_2y)),
                RadioDialogOption(OldPasswordThreshold.NEVER, stringResource(R.string.settings_health_old_never)),
            ),
            selected = healthSettings.oldPasswordThreshold,
            onSelect = { onOldPasswordThresholdChange(it); showOldPasswordDialog = false },
            onDismiss = { showOldPasswordDialog = false },
        )
    }
    if (showWidgetCountDialog) {
        RadioOptionDialog(
            title = stringResource(R.string.settings_widget_count_title),
            options = listOf(3, 5, 8).map { RadioDialogOption(it, stringResource(R.string.settings_widget_count_desc, it)) },
            selected = scanSettings.widgetClipCount,
            onSelect = { onWidgetClipCountChange(it); showWidgetCountDialog = false },
            onDismiss = { showWidgetCountDialog = false },
        )
    }
    if (showMatchingDialog) {
        RadioOptionDialog(
            title = stringResource(R.string.autofill_matching_mode_title),
            options = listOf(
                RadioDialogOption(MatchingMode.BASE_DOMAIN, stringResource(R.string.autofill_matching_mode_base)),
                RadioDialogOption(MatchingMode.EXACT_HOST, stringResource(R.string.autofill_matching_mode_exact)),
            ),
            selected = autofillSettings.matchingMode,
            onSelect = { onAutofillMatchingModeChange(it); showMatchingDialog = false },
            onDismiss = { showMatchingDialog = false },
        )
    }
}

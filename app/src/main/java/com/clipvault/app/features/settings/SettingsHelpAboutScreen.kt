package com.clipvault.app.features.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.saurabhvision.clipvault.BuildConfig
import com.saurabhvision.clipvault.R
import com.clipvault.app.ui.components.AppCard
import com.clipvault.app.ui.components.BannerTone
import com.clipvault.app.ui.components.InfoBanner
import com.clipvault.app.ui.components.ScreenScaffold
import com.clipvault.app.ui.theme.ClipVaultTheme

@Composable
fun SettingsHelpAboutScreen(
    onBackClick: () -> Unit,
    onRunSetupAgain: () -> Unit,
    onOpenVerifyAndLicenses: () -> Unit,
    onOpenAboutApp: () -> Unit,
    onOpenMoreTools: () -> Unit,
    onOpenSupport: () -> Unit,
    onOpenAdvanced: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = ClipVaultTheme.spacing

    ScreenScaffold(
        title = stringResource(R.string.settings_cat_help_title),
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
            SettingRowItem(
                icon = Icons.AutoMirrored.Filled.HelpOutline,
                title = stringResource(R.string.settings_replay_onboarding_title),
                helperText = stringResource(R.string.settings_replay_onboarding_desc),
                onClick = onRunSetupAgain,
            )

            SettingRowItem(
                icon = Icons.Default.VerifiedUser,
                title = stringResource(R.string.title_verify),
                helperText = stringResource(R.string.desc_verify_short),
                onClick = onOpenVerifyAndLicenses,
            )

            SettingRowItem(
                icon = Icons.Default.Build,
                title = stringResource(R.string.settings_more_tools_title),
                helperText = stringResource(R.string.settings_more_tools_desc),
                onClick = onOpenMoreTools,
            )

            SettingRowItem(
                icon = Icons.Default.Info,
                title = stringResource(R.string.title_about),
                helperText = stringResource(R.string.about_license) + " • " + stringResource(R.string.about_offline_promise),
                currentValue = BuildConfig.VERSION_NAME,
                onClick = onOpenAboutApp,
            )

            SettingRowItem(
                icon = Icons.Default.Favorite,
                title = stringResource(R.string.title_support),
                helperText = stringResource(R.string.desc_support),
                onClick = onOpenSupport,
            )

            HorizontalDivider(modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.xs))

            AppCard(
                modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.xs),
            ) {
                SettingRowItem(
                    icon = Icons.Default.Tune,
                    title = stringResource(R.string.settings_advanced_title),
                    helperText = stringResource(R.string.settings_advanced_desc),
                    onClick = onOpenAdvanced,
                )
            }
        }
    }
}

@Composable
fun SettingsAboutSecurityScreen(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = ClipVaultTheme.spacing
    ScreenScaffold(
        title = stringResource(R.string.settings_about_security_title),
        onBackClick = onBackClick,
        modifier = modifier,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(spacing.md),
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            InfoBanner(
                message = stringResource(R.string.about_offline_promise),
                tone = BannerTone.SUCCESS,
            )
            AppCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.settings_about_security_body),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(spacing.md),
                )
            }
        }
    }
}

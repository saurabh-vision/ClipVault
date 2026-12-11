package com.clipvault.app.features.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.clipvault.app.R
import com.clipvault.app.ui.components.AppCard
import com.clipvault.app.ui.components.BannerTone
import com.clipvault.app.ui.components.InfoBanner
import com.clipvault.app.ui.components.ScreenScaffold
import com.clipvault.app.ui.theme.ClipVaultTheme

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

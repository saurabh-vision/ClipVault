package com.clipvault.app.features.settings

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.clipvault.app.R
import com.clipvault.app.core.util.launchSafely
import com.clipvault.app.ui.components.ScreenScaffold
import com.clipvault.app.ui.components.ThemeSettingsSection
import com.clipvault.app.ui.theme.AccentSource
import com.clipvault.app.ui.theme.ClipVaultTheme
import com.clipvault.app.ui.theme.ThemeMode
import com.clipvault.app.ui.theme.ThemeSettings
import kotlinx.coroutines.flow.Flow
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsLookLanguageScreen(
    themeSettings: ThemeSettings,
    resetEvents: Flow<SettingsCategory>?,
    onBackClick: () -> Unit,
    onModeChange: (ThemeMode) -> Unit,
    onAccentChange: (AccentSource) -> Unit,
    onAmoledChange: (Boolean) -> Unit,
    onHighContrastChange: (Boolean) -> Unit,
    onResetDefaults: () -> Unit,
    onUndoReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = ClipVaultTheme.spacing
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var showThemeSheet by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }

    SettingsResetSnackbarEffect(
        targetCategory = SettingsCategory.LOOK_LANGUAGE,
        resetEvents = resetEvents,
        snackbarHostState = snackbarHostState,
        onUndo = onUndoReset,
    )

    ScreenScaffold(
        title = stringResource(R.string.settings_cat_look_title),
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
            val modeLabel = when (themeSettings.mode) {
                ThemeMode.SYSTEM -> stringResource(R.string.theme_mode_system)
                ThemeMode.LIGHT -> stringResource(R.string.theme_mode_light)
                ThemeMode.DARK -> stringResource(R.string.theme_mode_dark)
            }
            SettingRowItem(
                icon = Icons.Default.Palette,
                title = stringResource(R.string.settings_theme_title),
                helperText = stringResource(R.string.settings_theme_subtitle),
                currentValue = "$modeLabel • ${themeSettings.accent.displayName}",
                isRecommended = themeSettings.mode == ThemeMode.SYSTEM,
                onClick = { showThemeSheet = true },
            )

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                SettingRowItem(
                    icon = Icons.Default.Language,
                    title = stringResource(R.string.pref_language),
                    helperText = stringResource(R.string.pref_language_subtitle),
                    currentValue = Locale.getDefault().displayLanguage,
                    onClick = {
                        val intent = Intent(Settings.ACTION_APP_LOCALE_SETTINGS).apply {
                            data = Uri.parse("package:${context.packageName}")
                        }
                        context.launchSafely(intent)
                    },
                )
            }

            ResetToDefaultsButton(onClick = { showResetConfirm = true })
        }
    }

    if (showThemeSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showThemeSheet = false },
            sheetState = sheetState,
        ) {
            ThemeSettingsSection(
                settings = themeSettings,
                onModeChange = onModeChange,
                onAccentChange = onAccentChange,
                onAmoledChange = onAmoledChange,
                onHighContrastChange = onHighContrastChange,
                modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.md),
            )
        }
    }

    if (showResetConfirm) {
        ResetDefaultsConfirmDialog(
            onConfirm = { showResetConfirm = false; onResetDefaults() },
            onDismiss = { showResetConfirm = false },
        )
    }
}

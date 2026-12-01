package com.clipvault.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.clipvault.app.ui.theme.AccentSource
import com.clipvault.app.ui.theme.ClipVaultTheme
import com.clipvault.app.ui.theme.ThemeMode
import com.clipvault.app.ui.theme.ThemeSettings

/**
 * Visual verification and development preview screen displaying
 * design system tokens, Material 3 color roles, semantic colors, and controls.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemePreviewScreen(
    settings: ThemeSettings,
    onModeChange: (ThemeMode) -> Unit,
    onAccentChange: (AccentSource) -> Unit,
    onAmoledChange: (Boolean) -> Unit,
    onHighContrastChange: (Boolean) -> Unit,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = ClipVaultTheme.spacing

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("Design System & Theme") },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Navigate back",
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                ),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(spacing.md),
            verticalArrangement = Arrangement.spacedBy(spacing.lg),
        ) {
            ThemeSettingsSection(
                settings = settings,
                onModeChange = onModeChange,
                onAccentChange = onAccentChange,
                onAmoledChange = onAmoledChange,
                onHighContrastChange = onHighContrastChange,
            )

            ColorRolesSection()

            SemanticColorsSection()

            TypographySection()

            SampleComponentsSection()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorRolesSection() {
    val spacing = ClipVaultTheme.spacing

    Text(
        text = "Material 3 Color Roles",
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
    )

    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        ColorSwatch(
            label = "Primary",
            backgroundColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
        )
        ColorSwatch(
            label = "Pri Container",
            backgroundColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        )
        ColorSwatch(
            label = "Secondary",
            backgroundColor = MaterialTheme.colorScheme.secondary,
            contentColor = MaterialTheme.colorScheme.onSecondary,
        )
        ColorSwatch(
            label = "Tertiary",
            backgroundColor = MaterialTheme.colorScheme.tertiary,
            contentColor = MaterialTheme.colorScheme.onTertiary,
        )
        ColorSwatch(
            label = "Surface",
            backgroundColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
        )
        ColorSwatch(
            label = "Container Low",
            backgroundColor = MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = MaterialTheme.colorScheme.onSurface,
        )
        ColorSwatch(
            label = "Container",
            backgroundColor = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
        )
        ColorSwatch(
            label = "Container High",
            backgroundColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
        )
        ColorSwatch(
            label = "Outline",
            backgroundColor = MaterialTheme.colorScheme.outline,
            contentColor = MaterialTheme.colorScheme.surface,
        )
        ColorSwatch(
            label = "Error",
            backgroundColor = MaterialTheme.colorScheme.error,
            contentColor = MaterialTheme.colorScheme.onError,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SemanticColorsSection() {
    val spacing = ClipVaultTheme.spacing

    Text(
        text = "Semantic Clip & Status Colors",
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
    )

    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        ColorSwatch("OTP", ClipVaultTheme.colors.otp, ClipVaultTheme.colors.onOtp)
        ColorSwatch("URL", ClipVaultTheme.colors.url, ClipVaultTheme.colors.onUrl)
        ColorSwatch("Phone", ClipVaultTheme.colors.phone, ClipVaultTheme.colors.onPhone)
        ColorSwatch("Email", ClipVaultTheme.colors.email, ClipVaultTheme.colors.onEmail)
        ColorSwatch("UPI", ClipVaultTheme.colors.upi, ClipVaultTheme.colors.onUpi)
        ColorSwatch("Sensitive", ClipVaultTheme.colors.sensitive, ClipVaultTheme.colors.onSensitive)
        ColorSwatch("Success", ClipVaultTheme.colors.success, ClipVaultTheme.colors.onSuccess)
        ColorSwatch("Warning", ClipVaultTheme.colors.warning, ClipVaultTheme.colors.onWarning)
    }
}

@Composable
private fun TypographySection() {
    val spacing = ClipVaultTheme.spacing

    Text(
        text = "Typography Scale",
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
    )

    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(spacing.md),
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            Text("Headline Large", style = MaterialTheme.typography.headlineLarge)
            Text("Headline Medium", style = MaterialTheme.typography.headlineMedium)
            Text("Title Large", style = MaterialTheme.typography.titleLarge)
            Text("Title Medium", style = MaterialTheme.typography.titleMedium)
            Text("Body Large: Offline-first clipboard manager.", style = MaterialTheme.typography.bodyLarge)
            Text("Body Medium: Securing items locally on-device.", style = MaterialTheme.typography.bodyMedium)
            Text("Label Large / Button", style = MaterialTheme.typography.labelLarge)

            HorizontalDivider(modifier = Modifier.padding(vertical = spacing.xs))

            Text(
                text = "Monospace Code (OTP / Password):",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "749 201",
                    style = ClipVaultTheme.codeTextStyle,
                    color = ClipVaultTheme.colors.otp,
                    modifier = Modifier.padding(spacing.sm),
                )
            }
        }
    }
}

@Composable
private fun SampleComponentsSection() {
    val spacing = ClipVaultTheme.spacing

    Text(
        text = "Sample Components",
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        Button(onClick = {}) {
            Text("Filled")
        }
        FilledTonalButton(onClick = {}) {
            Text("Tonal")
        }
        OutlinedButton(onClick = {}) {
            Text("Outlined")
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
    ) {
        Column(modifier = Modifier.padding(spacing.md)) {
            Text("Card in SurfaceContainer", style = MaterialTheme.typography.titleSmall)
            Text(
                text = "Cards maintain subtle contrast in both light and pure AMOLED dark themes.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ColorSwatch(
    label: String,
    backgroundColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(width = 100.dp, height = 56.dp)
            .clip(MaterialTheme.shapes.small)
            .background(backgroundColor)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.small)
            .padding(6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
        )
    }
}

@Preview(name = "Light Mode - Classic Blue", showBackground = true)
@Composable
fun ThemePreviewLight() {
    ClipVaultTheme(
        settings = ThemeSettings(
            mode = ThemeMode.LIGHT,
            accent = AccentSource.CLASSIC_BLUE,
        ),
    ) {
        ThemePreviewScreen(
            settings = ThemeSettings(mode = ThemeMode.LIGHT, accent = AccentSource.CLASSIC_BLUE),
            onModeChange = {},
            onAccentChange = {},
            onAmoledChange = {},
            onHighContrastChange = {},
            onBackClick = {},
        )
    }
}

@Preview(name = "Dark Mode - Teal", showBackground = true)
@Composable
fun ThemePreviewDark() {
    ClipVaultTheme(
        settings = ThemeSettings(
            mode = ThemeMode.DARK,
            accent = AccentSource.TEAL,
        ),
    ) {
        ThemePreviewScreen(
            settings = ThemeSettings(mode = ThemeMode.DARK, accent = AccentSource.TEAL),
            onModeChange = {},
            onAccentChange = {},
            onAmoledChange = {},
            onHighContrastChange = {},
            onBackClick = {},
        )
    }
}

@Preview(name = "AMOLED Black - Purple", showBackground = true)
@Composable
fun ThemePreviewAmoled() {
    ClipVaultTheme(
        settings = ThemeSettings(
            mode = ThemeMode.DARK,
            accent = AccentSource.PURPLE,
            amoledBlack = true,
        ),
    ) {
        ThemePreviewScreen(
            settings = ThemeSettings(
                mode = ThemeMode.DARK,
                accent = AccentSource.PURPLE,
                amoledBlack = true,
            ),
            onModeChange = {},
            onAccentChange = {},
            onAmoledChange = {},
            onHighContrastChange = {},
            onBackClick = {},
        )
    }
}

@Preview(name = "High Contrast - Rose", showBackground = true)
@Composable
fun ThemePreviewHighContrast() {
    ClipVaultTheme(
        settings = ThemeSettings(
            mode = ThemeMode.LIGHT,
            accent = AccentSource.ROSE,
            highContrast = true,
        ),
    ) {
        ThemePreviewScreen(
            settings = ThemeSettings(
                mode = ThemeMode.LIGHT,
                accent = AccentSource.ROSE,
                highContrast = true,
            ),
            onModeChange = {},
            onAccentChange = {},
            onAmoledChange = {},
            onHighContrastChange = {},
            onBackClick = {},
        )
    }
}

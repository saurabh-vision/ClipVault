package com.clipvault.app.features.stats

import android.content.Intent
import com.clipvault.app.core.util.launchSafely
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.saurabhvision.clipvault.R
import com.clipvault.app.ui.theme.ClipVaultTheme
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareCardScreen(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ShareCardViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val spacing = ClipVaultTheme.spacing

    val saveDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("image/png"),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = viewModel.saveCardToUri(uri)
                val msg = if (ok) {
                    context.getString(R.string.share_card_saved_success)
                } else {
                    context.getString(R.string.share_card_save_failed)
                }
                snackbarHostState.showSnackbar(msg)
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (state.cardType == ShareCardType.PRIVACY) {
                            stringResource(R.string.share_card_title_privacy)
                        } else {
                            stringResource(R.string.share_card_title_stats)
                        },
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_navigate_back),
                        )
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = spacing.md),
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            // 1. Preview Card Container
            item {
                CardPreviewBox(
                    bitmap = state.bitmap,
                    isRendering = state.isRendering,
                )
            }

            // 2. Theme Selection Row
            item {
                Text(
                    text = stringResource(R.string.card_theme_label),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(modifier = Modifier.height(spacing.xs))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                ) {
                    FilterChip(
                        selected = state.selectedTheme == CardTheme.LIGHT,
                        onClick = { viewModel.setTheme(CardTheme.LIGHT) },
                        label = { Text(stringResource(R.string.share_card_theme_light)) },
                    )
                    FilterChip(
                        selected = state.selectedTheme == CardTheme.DARK,
                        onClick = { viewModel.setTheme(CardTheme.DARK) },
                        label = { Text(stringResource(R.string.share_card_theme_dark)) },
                    )
                    FilterChip(
                        selected = state.selectedTheme == CardTheme.AMOLED,
                        onClick = { viewModel.setTheme(CardTheme.AMOLED) },
                        label = { Text(stringResource(R.string.share_card_theme_amoled)) },
                    )
                }
            }

            // 3. Stats Period Selection Row (Only for Stats Card)
            if (state.cardType == ShareCardType.STATS) {
                item {
                    Text(
                        text = stringResource(R.string.stats_period_label),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(modifier = Modifier.height(spacing.xs))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    ) {
                        FilterChip(
                            selected = state.selectedPeriod == StatsPeriod.ALL_TIME,
                            onClick = { viewModel.setPeriod(StatsPeriod.ALL_TIME) },
                            label = { Text(stringResource(R.string.stats_period_all_time)) },
                        )
                        FilterChip(
                            selected = state.selectedPeriod == StatsPeriod.LAST_MONTH,
                            onClick = { viewModel.setPeriod(StatsPeriod.LAST_MONTH) },
                            label = { Text(stringResource(R.string.stats_period_last_month)) },
                        )
                        FilterChip(
                            selected = state.selectedPeriod == StatsPeriod.THIS_MONTH,
                            onClick = { viewModel.setPeriod(StatsPeriod.THIS_MONTH) },
                            label = { Text(stringResource(R.string.stats_period_this_month)) },
                        )
                    }
                }
            }

            // 4. Action Buttons (Share & Save)
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                ) {
                    Button(
                        onClick = {
                            scope.launch {
                                val uri = viewModel.prepareShareUri()
                                if (uri != null) {
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "image/png"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.launchSafely(
                                        Intent.createChooser(
                                            shareIntent,
                                            context.getString(R.string.share_card_action_share),
                                        ),
                                    )
                                } else {
                                    snackbarHostState.showSnackbar(
                                        context.getString(R.string.share_card_save_failed),
                                    )
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                        enabled = !state.isRendering && state.bitmap != null,
                    ) {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(spacing.sm))
                        Text(stringResource(R.string.share_card_action_share))
                    }

                    OutlinedButton(
                        onClick = {
                            val defaultName = if (state.cardType == ShareCardType.PRIVACY) {
                                "clipvault-privacy-card.png"
                            } else {
                                "clipvault-stats-card.png"
                            }
                            saveDocumentLauncher.launch(defaultName)
                        },
                        modifier = Modifier.weight(1f),
                        enabled = !state.isRendering && state.bitmap != null,
                    ) {
                        Icon(
                            imageVector = Icons.Default.Download,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(spacing.sm))
                        Text(stringResource(R.string.share_card_action_save))
                    }
                }
            }

            // 5. "What is in this image?" Disclosure Box
            item {
                DisclosureCard(plan = state.plan)
            }

            item {
                Spacer(modifier = Modifier.height(spacing.lg))
            }
        }
    }
}

@Composable
private fun CardPreviewBox(
    bitmap: android.graphics.Bitmap?,
    isRendering: Boolean,
) {
    val shape = RoundedCornerShape(16.dp)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1080f / 1350f)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = stringResource(R.string.cd_card_preview),
                modifier = Modifier.fillMaxSize(),
            )
        }

        if (isRendering) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f)),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        }
    }
}

@Composable
private fun DisclosureCard(plan: CardDrawPlan?) {
    val spacing = ClipVaultTheme.spacing

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(
            modifier = Modifier.padding(spacing.md),
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = stringResource(R.string.share_card_what_is_inside_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }

            Text(
                text = stringResource(R.string.share_card_what_is_inside_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (plan != null) {
                Spacer(modifier = Modifier.height(spacing.xs))
                Text(
                    text = stringResource(R.string.share_card_included_items_header),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )

                if (plan.lines.isNotEmpty()) {
                    plan.lines.forEach { line ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = line,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }

                if (plan.statTiles.isNotEmpty()) {
                    plan.statTiles.forEach { (label, value) ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = value,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
    }
}


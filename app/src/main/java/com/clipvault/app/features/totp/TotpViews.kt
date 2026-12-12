package com.clipvault.app.features.totp

import android.content.Intent
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.saurabhvision.clipvault.R
import com.clipvault.app.core.util.TimeProvider
import com.clipvault.app.ui.theme.ClipVaultTheme
import kotlinx.coroutines.delay

/**
 * Lifecycle-aware ticker synchronized to wall-clock second boundaries using [timeProvider].
 * Automatically pauses when the host drops below [Lifecycle.State.STARTED].
 */
@Composable
fun rememberTotpClockMillis(
    timeProvider: TimeProvider,
    enabled: Boolean = true,
): State<Long> {
    val lifecycleOwner = LocalLifecycleOwner.current
    val clockState = remember(timeProvider) { mutableLongStateOf(timeProvider.nowMillis()) }

    LaunchedEffect(lifecycleOwner, timeProvider, enabled) {
        if (!enabled) return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val now = timeProvider.nowMillis()
                clockState.longValue = now
                delay(totpNextSecondDelayMillis(now))
            }
        }
    }

    return clockState
}

/**
 * Non-blocking banner alerting the user when automatic network time is turned off.
 */
@Composable
fun TimeSyncWarningBanner(
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = ClipVaultTheme.colors.warning.copy(alpha = 0.14f),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Default.Schedule,
                contentDescription = null,
                tint = ClipVaultTheme.colors.warning,
                modifier = Modifier.size(20.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.totp_time_warning_title),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.totp_time_warning_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(
                onClick = {
                    runCatching {
                        val intent = Intent(Settings.ACTION_DATE_SETTINGS).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(intent)
                    }
                },
                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
            ) {
                Text(text = stringResource(R.string.totp_time_warning_action))
            }
        }
    }
}

/**
 * Reusable live TOTP display card with countdown ring, next-code preview in the final 5 seconds,
 * optional mask-until-tapped privacy, and TalkBack-friendly custom accessibility actions.
 */
@OptIn(ExperimentalFoundationApi::class)
@Suppress("LongParameterList")
@Composable
fun TotpCodeCard(
    snapshot: TotpCodeSnapshot,
    periodSeconds: Int,
    groupDigits: Boolean,
    hideUntilTapped: Boolean,
    isRevealed: Boolean,
    onRevealClick: () -> Unit,
    onCopyCode: (String) -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    issuer: String? = null,
    subtitle: String? = null,
    isFavorite: Boolean = false,
    onLongClick: (() -> Unit)? = null,
) {
    val isCodeVisible = !hideUntilTapped || isRevealed
    val formattedCode = if (isCodeVisible) {
        formatTotpCode(snapshot.code, groupDigits)
    } else {
        maskedTotpCode(snapshot.code.length, groupDigits)
    }
    val formattedNext = formatTotpCode(snapshot.nextCode, groupDigits)
    val accentColor = if (snapshot.isExpiringSoon) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.primary
    }

    val view = LocalView.current
    val context = LocalContext.current
    val readCodeLabel = stringResource(R.string.totp_a11y_read_code)
    val hiddenPrompt = stringResource(R.string.totp_hidden_placeholder)
    val tapToCopyHint = stringResource(R.string.totp_cd_tap_to_copy)
    val semanticBucket = ((snapshot.secondsRemaining + 4) / 5) * 5
    val countdownDescription = stringResource(R.string.totp_cd_countdown, semanticBucket)

    val handleCardTap = {
        if (hideUntilTapped && !isRevealed) {
            onRevealClick()
        } else {
            onCopyCode(snapshot.code)
        }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .semantics {
                customActions = listOf(
                    CustomAccessibilityAction(readCodeLabel) {
                        val announcement = if (isCodeVisible) {
                            snapshot.code.toCharArray().joinToString(" ")
                        } else {
                            hiddenPrompt
                        }
                        val am = context.getSystemService(AccessibilityManager::class.java)
                        if (am?.isEnabled == true) {
                            @Suppress("DEPRECATION")
                            view.announceForAccessibility(announcement)
                        }
                        true
                    },
                )
            }
            .combinedClickable(
                onClickLabel = if (isCodeVisible) tapToCopyHint else hiddenPrompt,
                onClick = handleCardTap,
                onLongClick = onLongClick,
            ),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TotpCountdownBadge(
                progressFraction = snapshot.progressFraction,
                secondsRemaining = snapshot.secondsRemaining,
                periodSeconds = periodSeconds,
                semanticBucketSeconds = semanticBucket,
                countdownDescription = countdownDescription,
                accentColor = accentColor,
            )

            Column(modifier = Modifier.weight(1f)) {
                TotpHeaderText(
                    title = title,
                    issuer = issuer,
                    subtitle = subtitle,
                    isFavorite = isFavorite,
                )
                Text(
                    text = formattedCode,
                    style = ClipVaultTheme.codeTextStyle,
                    fontWeight = FontWeight.Bold,
                    color = if (snapshot.isExpiringSoon && isCodeVisible) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (hideUntilTapped && !isRevealed) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = hiddenPrompt,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                AnimatedVisibility(visible = snapshot.isExpiringSoon && isCodeVisible) {
                    Text(
                        text = stringResource(R.string.totp_next_code_preview, formattedNext),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }

            TotpActionButtons(
                hideUntilTapped = hideUntilTapped,
                isRevealed = isRevealed,
                onRevealClick = onRevealClick,
                onCopyClick = { onCopyCode(snapshot.code) },
            )
        }
    }
}

@Composable
private fun TotpHeaderText(
    title: String?,
    issuer: String?,
    subtitle: String?,
    isFavorite: Boolean,
) {
    if (!title.isNullOrBlank()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (isFavorite) {
                Icon(
                    imageVector = Icons.Default.Star,
                    contentDescription = stringResource(R.string.vault_type_favorites),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
    val secondaryLine = listOfNotNull(
        issuer?.takeIf { it.isNotBlank() && !it.equals(title, ignoreCase = true) },
        subtitle?.takeIf { it.isNotBlank() },
    ).joinToString(" · ")
    if (secondaryLine.isNotBlank()) {
        Text(
            text = secondaryLine,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun TotpActionButtons(
    hideUntilTapped: Boolean,
    isRevealed: Boolean,
    onRevealClick: () -> Unit,
    onCopyClick: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (hideUntilTapped) {
            val cd = stringResource(
                if (isRevealed) R.string.vault_action_hide else R.string.vault_action_reveal,
                stringResource(R.string.totp_section_title),
            )
            IconButton(
                onClick = onRevealClick,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = if (isRevealed) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                    contentDescription = cd,
                )
            }
        }
        IconButton(
            onClick = onCopyClick,
            modifier = Modifier.size(48.dp),
        ) {
            Icon(
                imageVector = Icons.Default.ContentCopy,
                contentDescription = stringResource(
                    R.string.vault_action_copy,
                    stringResource(R.string.totp_section_title),
                ),
            )
        }
    }
}

@Composable
private fun TotpCountdownBadge(
    progressFraction: Float,
    secondsRemaining: Int,
    periodSeconds: Int,
    semanticBucketSeconds: Int,
    countdownDescription: String,
    accentColor: androidx.compose.ui.graphics.Color,
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .semantics {
                contentDescription = countdownDescription
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = semanticBucketSeconds.toFloat(),
                    range = 0f..periodSeconds.toFloat(),
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(
            progress = { progressFraction },
            modifier = Modifier.size(42.dp),
            color = accentColor,
            trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
            strokeWidth = 3.dp,
        )
        Text(
            text = stringResource(R.string.totp_seconds_remaining_short, secondsRemaining),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = accentColor,
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

private fun maskedTotpCode(digits: Int, groupDigits: Boolean): String {
    val raw = "•".repeat(digits.coerceIn(TotpConstants.MIN_DIGITS, TotpConstants.MAX_DIGITS))
    return formatTotpCode(raw, groupDigits)
}


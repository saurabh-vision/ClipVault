package com.clipvault.app.features.keyboard

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Password
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.saurabhvision.clipvault.R
import com.clipvault.app.data.local.entity.Clip
import com.clipvault.app.data.local.entity.ClipType
import com.clipvault.app.ui.theme.ClipVaultTheme
import com.clipvault.app.ui.theme.accentFor

/**
 * Pure Kotlin smart ranking engine for clipboard suggestions in the keyboard panel.
 */
object SmartOrdering {

    const val OTP_RECENCY_WINDOW_MILLIS: Long = 10 * 60 * 1000L // 10 minutes

    fun rankClipsForContext(
        clips: List<Clip>,
        context: KeyboardInputContext,
        now: Long = System.currentTimeMillis(),
    ): List<Clip> {
        val validClips = clips.filter { clip ->
            !clip.isTrashed && (clip.expiresAt == null || clip.expiresAt > now)
        }

        if (validClips.isEmpty()) return emptyList()

        return validClips.sortedWith { a, b ->
            val priorityA = calculateContextPriority(a, context, now)
            val priorityB = calculateContextPriority(b, context, now)

            when {
                priorityA != priorityB -> priorityA.compareTo(priorityB)
                a.isPinned != b.isPinned -> if (a.isPinned) -1 else 1
                a.updatedAt != b.updatedAt -> b.updatedAt.compareTo(a.updatedAt)
                else -> b.id.compareTo(a.id)
            }
        }
    }

    private fun calculateContextPriority(
        clip: Clip,
        context: KeyboardInputContext,
        now: Long,
    ): Int {
        val isContextualMatch = when {
            (context.looksLikeOtpField || context.isNumberField) && clip.type == ClipType.OTP -> {
                val clipAge = now - maxOf(clip.updatedAt, clip.createdAt)
                clipAge in 0..OTP_RECENCY_WINDOW_MILLIS
            }
            context.isEmailField && clip.type == ClipType.EMAIL -> true
            context.isUriField && clip.type == ClipType.URL -> true
            context.isPhoneField && clip.type == ClipType.PHONE -> true
            else -> false
        }

        return if (isContextualMatch) 0 else 1
    }
}

/**
 * Compact clipboard suggestion strip displayed above the QWERTY typing keys in FULL mode.
 */
@Composable
fun CompactClipsStrip(
    clips: List<Clip>,
    sensitiveConfirmClipId: Long?,
    onClipTapped: (Clip) -> Unit,
    onConfirmSensitivePaste: (Clip) -> Unit,
    onDismissSensitiveConfirm: () -> Unit,
    onToggleExpandPanel: () -> Unit,
    isPanelExpanded: Boolean,
    modifier: Modifier = Modifier,
    captureFeedback: CaptureFeedback? = null,
    isCapturePaused: Boolean = false,
    showEmojiButton: Boolean = true,
    onEmojiToggle: () -> Unit = {},
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 1.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onToggleExpandPanel,
                modifier = Modifier
                    .size(36.dp)
                    .semantics {
                        contentDescription = if (isPanelExpanded) "Show keys" else "Expand clipboard"
                    },
            ) {
                Icon(
                    imageVector = if (isPanelExpanded) Icons.Default.ExpandLess else Icons.Default.ContentPaste,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }

            if (showEmojiButton) {
                IconButton(
                    onClick = onEmojiToggle,
                    modifier = Modifier
                        .size(36.dp)
                        .semantics {
                            contentDescription = "Emoji panel"
                        },
                ) {
                    Icon(
                        imageVector = Icons.Default.EmojiEmotions,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(modifier = Modifier.width(4.dp))

            if (isCapturePaused) {
                val pausedCd = stringResource(R.string.cd_capture_paused)
                Box(
                    modifier = Modifier
                        .padding(end = 4.dp)
                        .size(8.dp)
                        .background(
                            color = MaterialTheme.colorScheme.error.copy(alpha = 0.8f),
                            shape = CircleShape,
                        )
                        .semantics {
                            contentDescription = pausedCd
                        },
                )
            }

            if (captureFeedback != null) {
                val feedbackCd = if (captureFeedback == CaptureFeedback.SAVED) {
                    stringResource(R.string.cd_capture_saved)
                } else {
                    stringResource(R.string.cd_capture_updated)
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .height(26.dp)
                        .padding(end = 4.dp)
                        .semantics(mergeDescendants = true) {
                            contentDescription = feedbackCd
                        },
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            modifier = Modifier.size(12.dp),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = if (captureFeedback == CaptureFeedback.SAVED) {
                                stringResource(R.string.capture_indicator_saved)
                            } else {
                                stringResource(R.string.capture_indicator_updated)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (clips.isEmpty()) {
                    Text(
                        text = stringResource(R.string.keyboard_empty_clips_title),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.padding(start = 4.dp),
                    )
                } else {
                    clips.take(10).forEach { clip ->
                        val isConfirming = sensitiveConfirmClipId == clip.id

                        if (clip.isSensitive && isConfirming) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.errorContainer,
                                modifier = Modifier.height(30.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 6.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.action_paste_anyway),
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                    )
                                    IconButton(
                                        onClick = onDismissSensitiveConfirm,
                                        modifier = Modifier.size(24.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = stringResource(R.string.cd_close),
                                            modifier = Modifier.size(14.dp),
                                            tint = MaterialTheme.colorScheme.onErrorContainer,
                                        )
                                    }
                                    FilledTonalButton(
                                        onClick = { onConfirmSensitivePaste(clip) },
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = MaterialTheme.colorScheme.error,
                                            contentColor = MaterialTheme.colorScheme.onError,
                                        ),
                                        contentPadding = ButtonDefaults.TextButtonContentPadding,
                                        modifier = Modifier.height(26.dp),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.action_save),
                                            style = MaterialTheme.typography.labelSmall,
                                        )
                                    }
                                }
                            }
                        } else {
                            val typeIcon = when (clip.type) {
                                ClipType.TEXT -> Icons.AutoMirrored.Filled.Notes
                                ClipType.OTP -> Icons.Default.Password
                                ClipType.URL -> Icons.Default.Link
                                ClipType.PHONE -> Icons.Default.Phone
                                ClipType.EMAIL -> Icons.Default.Email
                                ClipType.UPI, ClipType.IFSC -> Icons.Default.AccountBalanceWallet
                                else -> Icons.AutoMirrored.Filled.Notes
                            }

                            val previewText = if (clip.isSensitive) {
                                stringResource(R.string.keyboard_sensitive_masked)
                            } else {
                                clip.preview(25)
                            }

                            Surface(
                                shape = MaterialTheme.shapes.large,
                                color = if (clip.isPinned) {
                                    MaterialTheme.colorScheme.secondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                                modifier = Modifier
                                    .height(30.dp)
                                    .semantics {
                                        role = Role.Button
                                        contentDescription = if (clip.isSensitive) {
                                            "Sensitive clip masked"
                                        } else {
                                            "${clip.type}: $previewText"
                                        }
                                    },
                                onClick = { onClipTapped(clip) },
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 8.dp),
                                ) {
                                    Icon(
                                        imageVector = if (clip.isSensitive) Icons.Default.Lock else typeIcon,
                                        contentDescription = null,
                                        modifier = Modifier.size(12.dp),
                                        tint = if (clip.isSensitive) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.primary
                                        },
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = previewText,
                                        style = if (clip.type == ClipType.OTP && !clip.isSensitive) {
                                            MaterialTheme.typography.labelSmall.copy(
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        } else {
                                            MaterialTheme.typography.labelSmall
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}


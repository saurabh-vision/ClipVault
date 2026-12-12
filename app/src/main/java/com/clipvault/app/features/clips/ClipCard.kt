package com.clipvault.app.features.clips

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Password
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TimerOff
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.saurabhvision.clipvault.R
import com.clipvault.app.core.util.HighlightHelper
import com.clipvault.app.data.local.TrashRetention
import com.clipvault.app.data.local.entity.Clip
import com.clipvault.app.data.local.entity.ClipType
import com.clipvault.app.features.folders.Folder
import com.clipvault.app.features.folders.FolderIcons
import com.clipvault.app.features.folders.resolveFolderStyle
import com.clipvault.app.features.rules.RuleFormatter
import com.clipvault.app.features.tools.SmartAction
import com.clipvault.app.features.tools.SmartActions
import com.clipvault.app.features.tools.smartActionIcon
import com.clipvault.app.features.tools.smartActionLabel

/**
 * Visual card representing a single clipboard history item.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
@Suppress("LongParameterList")
fun ClipCard(
    clip: Clip,
    isSelected: Boolean,
    isSelectionMode: Boolean,
    isTrashView: Boolean,
    nowMillis: Long,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onTogglePin: () -> Unit,
    onToggleFavorite: () -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onTrash: () -> Unit,
    onRestore: () -> Unit,
    onDeletePermanently: () -> Unit,
    modifier: Modifier = Modifier,
    matchedTerms: List<String> = emptyList(),
    trashRetention: TrashRetention = TrashRetention.DEFAULT,
    folder: Folder? = null,
    onMoveToFolder: (() -> Unit)? = null,
    onSetExpiry: (() -> Unit)? = null,
    onRemoveExpiry: (() -> Unit)? = null,
    showActionButton: Boolean = true,
    onPrimaryAction: ((SmartAction) -> Unit)? = null,
    onMoreActions: (() -> Unit)? = null,
    onOpenTools: (() -> Unit)? = null,
    onOpenDetail: (() -> Unit)? = null,
) {
    var isRevealed by rememberSaveable(clip.id) { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }

    val isMasked = clip.isSensitive && !isRevealed
    val relativeTime = remember(clip.updatedAt, clip.deletedAt, nowMillis) {
        val targetTime = if (isTrashView) (clip.deletedAt ?: clip.updatedAt) else clip.updatedAt
        formatRelativeTime(targetTime, nowMillis)
    }

    val trashExpiryText = if (isTrashView && clip.deletedAt != null) {
        when (val status = TrashRetentionFormatter.computeStatus(clip.deletedAt, trashRetention, nowMillis)) {
            is TrashExpiryStatus.Never -> stringResource(R.string.trash_deletes_never)
            is TrashExpiryStatus.Today -> stringResource(R.string.trash_deletes_today)
            is TrashExpiryStatus.Overdue -> stringResource(R.string.trash_deletes_overdue)
            is TrashExpiryStatus.DaysLeft -> pluralStringResource(
                R.plurals.trash_deletes_in_days,
                status.days,
                status.days,
            )
        }
    } else {
        null
    }

    val typeIcon = getTypeIcon(clip.type)
    val (typeContainerColor, typeIconColor) = getTypeColors(clip.type, clip.isSensitive)

    val cardColor = when {
        isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    }

    val cardAlpha = if (isTrashView) 0.7f else 1.0f

    val semanticDescription = buildString {
        append(clip.type.name.lowercase().replaceFirstChar { it.titlecase() })
        append(", ")
        if (isMasked) {
            append("Sensitive content masked, ")
        } else {
            append(clip.preview(maxChars = 60))
            append(", ")
        }
        if (isTrashView) {
            append(trashExpiryText ?: "Deleted $relativeTime")
        } else {
            append(relativeTime)
        }
    }

    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = cardColor),
        modifier = modifier
            .fillMaxWidth()
            .alpha(cardAlpha)
            .animateContentSize()
            .semantics(mergeDescendants = true) {
                contentDescription = semanticDescription
                if (isSelectionMode) {
                    selected = isSelected
                }
            }
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
                role = Role.Button,
            ),
    ) {
        Row(
            verticalAlignment = Alignment.Top,
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
        ) {
            if (isSelectionMode) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onClick() },
                    modifier = Modifier.padding(end = 8.dp),
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                // Header row: Type icon, metadata, badges, and overflow menu
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = typeContainerColor,
                        modifier = Modifier.size(28.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = typeIcon,
                                contentDescription = null,
                                tint = typeIconColor,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Text(
                        text = if (isTrashView) {
                            trashExpiryText ?: stringResource(R.string.time_deleted_prefix, relativeTime)
                        } else {
                            relativeTime
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    if (!isTrashView && clip.copyCount > 1) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.defaultMinSize(minWidth = 20.dp, minHeight = 16.dp),
                        ) {
                            Text(
                                text = "×${clip.copyCount}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                            )
                        }
                    }

                    if (!isTrashView && folder != null) {
                        val folderStyle = resolveFolderStyle(folder.colorHex)
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            shape = MaterialTheme.shapes.extraSmall,
                            color = folderStyle.containerColor,
                            modifier = Modifier.height(20.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = FolderIcons.resolveIcon(folder.iconKey),
                                    contentDescription = null,
                                    tint = folderStyle.accentColor,
                                    modifier = Modifier.size(12.dp),
                                )
                                Text(
                                    text = folder.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = folderStyle.onContainerColor,
                                    maxLines = 1,
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    if (!isTrashView) {
                        if (clip.isPinned) {
                            Icon(
                                imageVector = Icons.Default.PushPin,
                                contentDescription = stringResource(R.string.action_pin),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .size(16.dp)
                                    .padding(end = 4.dp),
                            )
                        }
                        if (clip.isFavorite) {
                            Icon(
                                imageVector = Icons.Default.Favorite,
                                contentDescription = stringResource(R.string.action_favorite),
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier
                                    .size(16.dp)
                                    .padding(end = 4.dp),
                            )
                        }
                    }

                    if (!isSelectionMode) {
                        val primaryAction = if (showActionButton && !isTrashView) {
                            SmartActions.primaryActionFor(clip)
                        } else {
                            null
                        }
                        if (primaryAction != null && onPrimaryAction != null) {
                            IconButton(
                                onClick = { onPrimaryAction(primaryAction) },
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(
                                    imageVector = smartActionIcon(primaryAction.type),
                                    contentDescription = smartActionLabel(primaryAction.type),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }

                        Box {
                            IconButton(
                                onClick = { showMenu = true },
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.MoreVert,
                                    contentDescription = stringResource(R.string.cd_more_actions),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }

                            CardOverflowMenu(
                                expanded = showMenu,
                                isTrashView = isTrashView,
                                isSensitive = clip.isSensitive,
                                isPinned = clip.isPinned,
                                isFavorite = clip.isFavorite,
                                onDismiss = { showMenu = false },
                                onOpenDetail = if (onOpenDetail != null) {
                                    {
                                        showMenu = false
                                        onOpenDetail()
                                    }
                                } else {
                                    null
                                },
                                onMoreActions = if (onMoreActions != null && !clip.isSensitive) {
                                    {
                                        showMenu = false
                                        onMoreActions()
                                    }
                                } else {
                                    null
                                },
                                onOpenTools = if (onOpenTools != null && !clip.isSensitive) {
                                    {
                                        showMenu = false
                                        onOpenTools()
                                    }
                                } else {
                                    null
                                },
                                onTogglePin = {
                                    showMenu = false
                                    onTogglePin()
                                },
                                onToggleFavorite = {
                                    showMenu = false
                                    onToggleFavorite()
                                },
                                onCopy = {
                                    showMenu = false
                                    onCopy()
                                },
                                onShare = {
                                    showMenu = false
                                    onShare()
                                },
                                onTrash = {
                                    showMenu = false
                                    onTrash()
                                },
                                onRestore = {
                                    showMenu = false
                                    onRestore()
                                },
                                onDeletePermanently = {
                                    showMenu = false
                                    onDeletePermanently()
                                },
                                onMoveToFolder = if (onMoveToFolder != null) {
                                    {
                                        showMenu = false
                                        onMoveToFolder()
                                    }
                                } else {
                                    null
                                },
                                hasExpiry = clip.expiresAt != null,
                                onSetExpiry = if (onSetExpiry != null) {
                                    {
                                        showMenu = false
                                        onSetExpiry()
                                    }
                                } else {
                                    null
                                },
                                onRemoveExpiry = if (onRemoveExpiry != null) {
                                    {
                                        showMenu = false
                                        onRemoveExpiry()
                                    }
                                } else {
                                    null
                                },
                            )
                        }
                    }
                }

                // Body content: OTP vs Masked vs Normal Text
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                ) {
                    when {
                        isMasked -> {
                            Text(
                                text = "••••••••••••••••",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = { isRevealed = true },
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Visibility,
                                    contentDescription = stringResource(R.string.cd_reveal_sensitive),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                        clip.type == ClipType.OTP -> {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = clip.content.trim(),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 2.sp,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            if (clip.isSensitive) {
                                IconButton(
                                    onClick = { isRevealed = false },
                                    modifier = Modifier.size(36.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.VisibilityOff,
                                        contentDescription = stringResource(R.string.cd_hide_sensitive),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        else -> {
                            val highlightContainer = MaterialTheme.colorScheme.primaryContainer
                            val highlightText = MaterialTheme.colorScheme.onPrimaryContainer
                            val highlightedContent = remember(
                                clip.content,
                                clip.isSensitive,
                                matchedTerms,
                                highlightContainer,
                                highlightText,
                            ) {
                                if (clip.isSensitive || matchedTerms.isEmpty()) {
                                    AnnotatedString(clip.content)
                                } else {
                                    HighlightHelper.highlight(
                                        text = clip.content,
                                        terms = matchedTerms,
                                        highlightColor = highlightContainer,
                                        textColor = highlightText,
                                    )
                                }
                            }

                            Text(
                                text = highlightedContent,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            if (clip.isSensitive) {
                                IconButton(
                                    onClick = { isRevealed = false },
                                    modifier = Modifier.size(36.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.VisibilityOff,
                                        contentDescription = stringResource(R.string.cd_hide_sensitive),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }

                // Sensitive & expiry badge row
                val expiryText = if (!isTrashView && clip.expiresAt != null) {
                    RuleFormatter.formatRemainingExpiry(clip.expiresAt, nowMillis)
                } else {
                    null
                }
                if (clip.isSensitive || expiryText != null) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(top = 6.dp),
                    ) {
                        if (clip.isSensitive) {
                            Surface(
                                shape = MaterialTheme.shapes.extraSmall,
                                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Lock,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(12.dp),
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = stringResource(R.string.badge_sensitive),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                    )
                                }
                            }
                        }
                        if (expiryText != null) {
                            Surface(
                                shape = MaterialTheme.shapes.extraSmall,
                                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.75f),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Schedule,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.size(12.dp),
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = expiryText,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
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

@Composable
@Suppress("LongParameterList")
private fun CardOverflowMenu(
    expanded: Boolean,
    isTrashView: Boolean,
    isSensitive: Boolean,
    isPinned: Boolean,
    isFavorite: Boolean,
    onDismiss: () -> Unit,
    onOpenDetail: (() -> Unit)? = null,
    onMoreActions: (() -> Unit)? = null,
    onOpenTools: (() -> Unit)? = null,
    onTogglePin: () -> Unit,
    onToggleFavorite: () -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onTrash: () -> Unit,
    onRestore: () -> Unit,
    onDeletePermanently: () -> Unit,
    onMoveToFolder: (() -> Unit)? = null,
    hasExpiry: Boolean = false,
    onSetExpiry: (() -> Unit)? = null,
    onRemoveExpiry: (() -> Unit)? = null,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
    ) {
        if (!isTrashView) {
            if (onOpenDetail != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.action_view_edit)) },
                    onClick = onOpenDetail,
                    leadingIcon = {
                        Icon(imageVector = Icons.Default.Edit, contentDescription = null)
                    },
                )
            }
            if (!isSensitive && onMoreActions != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.smart_action_more_title)) },
                    onClick = onMoreActions,
                    leadingIcon = {
                        Icon(imageVector = Icons.Default.Tune, contentDescription = null)
                    },
                )
            }
            if (!isSensitive && onOpenTools != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.smart_action_text_tools)) },
                    onClick = onOpenTools,
                    leadingIcon = {
                        Icon(imageVector = Icons.Default.Build, contentDescription = null)
                    },
                )
            }
            if (onMoveToFolder != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.folders_move_to_folder)) },
                    onClick = onMoveToFolder,
                    leadingIcon = {
                        Icon(imageVector = FolderIcons.resolveIcon(null), contentDescription = null)
                    },
                )
            }
            if (onSetExpiry != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.action_expire_in)) },
                    onClick = onSetExpiry,
                    leadingIcon = {
                        Icon(imageVector = Icons.Default.Schedule, contentDescription = null)
                    },
                )
            }
            if (hasExpiry && onRemoveExpiry != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.action_remove_expiry)) },
                    onClick = onRemoveExpiry,
                    leadingIcon = {
                        Icon(imageVector = Icons.Default.TimerOff, contentDescription = null)
                    },
                )
            }
            DropdownMenuItem(
                text = {
                    Text(
                        stringResource(if (isPinned) R.string.action_unpin else R.string.action_pin),
                    )
                },
                onClick = onTogglePin,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.PushPin,
                        contentDescription = null,
                    )
                },
            )
            DropdownMenuItem(
                text = {
                    Text(
                        stringResource(
                            if (isFavorite) R.string.action_unfavorite else R.string.action_favorite,
                        ),
                    )
                },
                onClick = onToggleFavorite,
                leadingIcon = {
                    Icon(
                        imageVector = if (isFavorite) {
                            Icons.Default.FavoriteBorder
                        } else {
                            Icons.Default.Favorite
                        },
                        contentDescription = null,
                    )
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_copy)) },
                onClick = onCopy,
                leadingIcon = {
                    Icon(imageVector = Icons.Default.ContentCopy, contentDescription = null)
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_share)) },
                onClick = onShare,
                leadingIcon = {
                    Icon(imageVector = Icons.Default.Share, contentDescription = null)
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_trash)) },
                onClick = onTrash,
                leadingIcon = {
                    Icon(imageVector = Icons.Default.Delete, contentDescription = null)
                },
            )
        } else {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_restore)) },
                onClick = onRestore,
                leadingIcon = {
                    Icon(imageVector = Icons.Default.Restore, contentDescription = null)
                },
            )
            DropdownMenuItem(
                text = {
                    Text(
                        stringResource(R.string.action_delete_forever),
                        color = MaterialTheme.colorScheme.error,
                    )
                },
                onClick = onDeletePermanently,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.DeleteForever,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                    )
                },
            )
        }
    }
}

private fun getTypeIcon(type: ClipType): ImageVector = when (type) {
    ClipType.OTP -> Icons.Default.Password
    ClipType.URL -> Icons.Default.Link
    ClipType.PHONE -> Icons.Default.Phone
    ClipType.EMAIL -> Icons.Default.Email
    ClipType.UPI -> Icons.Default.AccountBalanceWallet
    ClipType.TEXT, ClipType.IFSC, ClipType.TRACKING, ClipType.OTHER -> Icons.AutoMirrored.Filled.Notes
}

@Composable
private fun getTypeColors(type: ClipType, isSensitive: Boolean): Pair<Color, Color> = when {
    isSensitive -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.error
    type == ClipType.OTP -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.tertiary
    type == ClipType.URL -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.primary
    type == ClipType.PHONE || type == ClipType.EMAIL -> {
        MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.secondary
    }
    type == ClipType.UPI -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.primary
    else -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
}


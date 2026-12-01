package com.clipvault.app.features.keyboard

import android.view.inputmethod.EditorInfo
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.KeyboardReturn
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties

/**
 * Visual key cap rendering for an individual keyboard key.
 */
@Composable
fun KeyboardKeyView(
    spec: KeySpec,
    shiftState: ShiftState,
    isPressed: Boolean,
    imeAction: Int,
    modifier: Modifier = Modifier,
) {
    val isShifted = shiftState != ShiftState.OFF

    val displayLabel = if (spec.type == KeyType.CHARACTER && isShifted && spec.label.length == 1) {
        spec.label.uppercase()
    } else {
        spec.label
    }

    val (containerColor, contentColor) = when (spec.type) {
        KeyType.ENTER -> Pair(
            if (isPressed) MaterialTheme.colorScheme.primary.copy(alpha = 0.8f) else MaterialTheme.colorScheme.primary,
            MaterialTheme.colorScheme.onPrimary,
        )
        KeyType.SHIFT -> when (shiftState) {
            ShiftState.CAPS_LOCK -> Pair(
                MaterialTheme.colorScheme.primaryContainer,
                MaterialTheme.colorScheme.onPrimaryContainer,
            )
            ShiftState.ONCE -> Pair(
                MaterialTheme.colorScheme.secondaryContainer,
                MaterialTheme.colorScheme.onSecondaryContainer,
            )
            ShiftState.OFF -> Pair(
                if (isPressed) {
                    MaterialTheme.colorScheme.surfaceContainerHighest
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                MaterialTheme.colorScheme.onSurface,
            )
        }
        KeyType.BACKSPACE, KeyType.LAYER_SWITCH, KeyType.LANGUAGE_SWITCH -> Pair(
            if (isPressed) {
                MaterialTheme.colorScheme.surfaceContainerHighest
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
            MaterialTheme.colorScheme.onSurface,
        )
        KeyType.SPACE -> Pair(
            if (isPressed) {
                MaterialTheme.colorScheme.surfaceContainerHighest
            } else {
                MaterialTheme.colorScheme.surfaceContainer
            },
            MaterialTheme.colorScheme.onSurfaceVariant,
        )
        KeyType.CHARACTER, KeyType.ACTION -> Pair(
            if (isPressed) {
                MaterialTheme.colorScheme.surfaceContainerHighest
            } else {
                MaterialTheme.colorScheme.surfaceContainer
            },
            MaterialTheme.colorScheme.onSurface,
        )
    }

    val cd = when (spec.type) {
        KeyType.SHIFT -> when (shiftState) {
            ShiftState.CAPS_LOCK -> "Caps lock on"
            ShiftState.ONCE -> "Shift on"
            ShiftState.OFF -> "Shift off"
        }
        KeyType.BACKSPACE -> "Backspace"
        KeyType.SPACE -> "Space"
        KeyType.LANGUAGE_SWITCH -> "Switch keyboard"
        KeyType.ENTER -> when (imeAction) {
            EditorInfo.IME_ACTION_SEARCH -> "Search"
            EditorInfo.IME_ACTION_SEND -> "Send"
            EditorInfo.IME_ACTION_DONE, EditorInfo.IME_ACTION_GO -> "Done"
            EditorInfo.IME_ACTION_NEXT -> "Next"
            else -> "Enter"
        }
        KeyType.CHARACTER -> displayLabel
        KeyType.LAYER_SWITCH -> spec.contentDescription ?: spec.label
        KeyType.ACTION -> spec.contentDescription ?: spec.label
    }

    Surface(
        modifier = modifier
            .padding(horizontal = 2.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(6.dp))
            .semantics {
                role = Role.Button
                contentDescription = cd
            },
        color = containerColor,
        shape = RoundedCornerShape(6.dp),
        shadowElevation = if (isPressed) 0.dp else 1.dp,
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            when (spec.type) {
                KeyType.SHIFT -> {
                    Icon(
                        imageVector = Icons.Default.ArrowUpward,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = contentColor,
                    )
                }
                KeyType.BACKSPACE -> {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Backspace,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = contentColor,
                    )
                }
                KeyType.LANGUAGE_SWITCH -> {
                    Icon(
                        imageVector = Icons.Default.Language,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = contentColor,
                    )
                }
                KeyType.ENTER -> {
                    val enterIcon = when (imeAction) {
                        EditorInfo.IME_ACTION_SEARCH -> Icons.Default.Search
                        EditorInfo.IME_ACTION_SEND -> Icons.AutoMirrored.Filled.Send
                        EditorInfo.IME_ACTION_DONE, EditorInfo.IME_ACTION_GO -> Icons.Default.Check
                        EditorInfo.IME_ACTION_NEXT -> Icons.AutoMirrored.Filled.ArrowForward
                        else -> Icons.AutoMirrored.Filled.KeyboardReturn
                    }
                    Icon(
                        imageVector = enterIcon,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = contentColor,
                    )
                }
                else -> {
                    Text(
                        text = displayLabel,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontSize = if (displayLabel.length > 2) 13.sp else 18.sp,
                            fontWeight = if (spec.type == KeyType.CHARACTER) FontWeight.Normal else FontWeight.Medium,
                        ),
                        color = contentColor,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            // Small indicator dot for keys with long-press alternates
            if (spec.longPressAlternates.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = 2.dp, end = 3.dp),
                    contentAlignment = Alignment.TopEnd,
                ) {
                    Box(
                        modifier = Modifier
                            .size(3.dp)
                            .background(
                                color = contentColor.copy(alpha = 0.4f),
                                shape = RoundedCornerShape(1.dp),
                            ),
                    )
                }
            }
        }
    }
}

/**
 * Floating character preview bubble rendered directly above the active key cap on ACTION_DOWN.
 */
@Composable
fun KeyPreviewPopup(
    char: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .shadow(6.dp, RoundedCornerShape(8.dp))
            .clip(RoundedCornerShape(8.dp)),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        shape = RoundedCornerShape(8.dp),
        tonalElevation = 6.dp,
    ) {
        Box(
            modifier = Modifier
                .size(width = 48.dp, height = 54.dp)
                .padding(4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = char,
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 24.sp,
                ),
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

/**
 * Horizontal strip of diacritic / alternate characters revealed on key long-press.
 */
@Composable
fun LongPressAlternatesPopup(
    alternates: List<String>,
    onSelectAlternate: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Popup(
        alignment = Alignment.TopCenter,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true),
    ) {
        Surface(
            modifier = modifier
                .shadow(8.dp, RoundedCornerShape(8.dp))
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant,
                    shape = RoundedCornerShape(8.dp),
                ),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(8.dp),
            tonalElevation = 8.dp,
        ) {
            Row(
                modifier = Modifier.padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                alternates.forEach { alt ->
                    Box(
                        modifier = Modifier
                            .size(width = 36.dp, height = 44.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .clickable {
                                onSelectAlternate(alt)
                                onDismiss()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = alt,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}


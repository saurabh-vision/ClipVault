package com.clipvault.app.features.keyboard

import android.content.Context
import android.media.AudioManager
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.clipvault.app.data.local.KeyHeight
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Main QWERTY typing surface rendering rows of keys with multi-touch support,
 * immediate ACTION_DOWN key dispatch, key preview popups, and long-press alternates.
 */
@Composable
fun KeyboardKeys(
    layout: KeyboardLayout,
    layerState: LayerState,
    shiftState: ShiftState,
    imeAction: Int,
    keyHeight: KeyHeight,
    numberRowEnabled: Boolean,
    keyPreviewsEnabled: Boolean,
    isPasswordField: Boolean,
    hapticsEnabled: Boolean,
    onCharacter: (String) -> Unit,
    onShiftTap: () -> Unit,
    onBackspacePressStart: () -> Unit,
    onBackspacePressStop: () -> Unit,
    onEnter: () -> Unit,
    onSpace: () -> Unit,
    onSpaceLongPress: () -> Unit,
    onLayerSwitch: (String) -> Unit,
    onLanguageSwitch: () -> Unit,
    modifier: Modifier = Modifier,
    soundEnabled: Boolean = false,
    isLandscape: Boolean = false,
) {
    val hapticFeedback = LocalHapticFeedback.current
    val context = LocalContext.current
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    val rowHeight = if (isLandscape) {
        36.dp
    } else {
        when (keyHeight) {
            KeyHeight.SMALL -> 44.dp
            KeyHeight.MEDIUM -> 48.dp
            KeyHeight.LARGE -> 52.dp
        }
    }

    val currentLayer: KeyLayer = when (layerState) {
        LayerState.LETTERS -> layout.lettersLayer
        LayerState.SYMBOLS_1 -> layout.symbolsLayer1
        LayerState.SYMBOLS_2 -> layout.symbolsLayer2
        LayerState.NUMERIC -> layout.phoneLayer ?: layout.symbolsLayer1
    }

    val rowsToRender = mutableListOf<KeyRow>()
    if (numberRowEnabled && layerState == LayerState.LETTERS && layout.numberRow != null) {
        rowsToRender.add(layout.numberRow)
    }
    rowsToRender.addAll(currentLayer.rows)

    var activeAlternates by remember { mutableStateOf<List<String>?>(null) }

    fun performHaptic() {
        if (hapticsEnabled) {
            hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        if (soundEnabled) {
            audioManager?.playSoundEffect(AudioManager.FX_KEY_CLICK)
        }
    }

    Box(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp, vertical = 2.dp),
        ) {
            rowsToRender.forEach { row ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(rowHeight),
                ) {
                    row.keys.forEach { keySpec ->
                        KeyCell(
                            spec = keySpec,
                            shiftState = shiftState,
                            imeAction = imeAction,
                            keyPreviewsEnabled = keyPreviewsEnabled && !isPasswordField,
                            onHaptic = ::performHaptic,
                            onActionDown = {
                                when (keySpec.type) {
                                    KeyType.CHARACTER -> {
                                        val output = if (shiftState != ShiftState.OFF && keySpec.output.length == 1) {
                                            keySpec.output.uppercase()
                                        } else {
                                            keySpec.output
                                        }
                                        onCharacter(output)
                                    }
                                    KeyType.SHIFT -> onShiftTap()
                                    KeyType.BACKSPACE -> onBackspacePressStart()
                                    KeyType.ENTER -> onEnter()
                                    KeyType.SPACE -> onSpace()
                                    KeyType.LAYER_SWITCH -> onLayerSwitch(keySpec.label)
                                    KeyType.LANGUAGE_SWITCH -> onLanguageSwitch()
                                    KeyType.ACTION -> onCharacter(keySpec.output)
                                }
                            },
                            onActionUp = {
                                if (keySpec.type == KeyType.BACKSPACE) {
                                    onBackspacePressStop()
                                }
                            },
                            onLongPress = {
                                if (keySpec.type == KeyType.SPACE) {
                                    onSpaceLongPress()
                                } else if (keySpec.longPressAlternates.isNotEmpty()) {
                                    activeAlternates = keySpec.longPressAlternates
                                }
                            },
                            modifier = Modifier.weight(keySpec.weight),
                        )
                    }
                }
            }
        }

        activeAlternates?.let { alternates ->
            LongPressAlternatesPopup(
                alternates = alternates,
                onSelectAlternate = { alt ->
                    performHaptic()
                    onCharacter(alt)
                    activeAlternates = null
                },
                onDismiss = { activeAlternates = null },
            )
        }
    }
}

@Composable
private fun KeyCell(
    spec: KeySpec,
    shiftState: ShiftState,
    imeAction: Int,
    keyPreviewsEnabled: Boolean,
    onHaptic: () -> Unit,
    onActionDown: () -> Unit,
    onActionUp: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var isPressed by remember { mutableStateOf(false) }
    var showPreview by remember { mutableStateOf(false) }

    val displayLabel = if (spec.type == KeyType.CHARACTER && shiftState != ShiftState.OFF && spec.label.length == 1) {
        spec.label.uppercase()
    } else {
        spec.label
    }

    Box(
        modifier = modifier
            .pointerInput(spec) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    isPressed = true
                    if (keyPreviewsEnabled && spec.type == KeyType.CHARACTER) {
                        showPreview = true
                    }
                    onHaptic()
                    onActionDown()
                    down.consume()

                    val upOrCancel = withTimeoutOrNull(350L) {
                        waitForUpOrCancellation()
                    }

                    if (upOrCancel == null) {
                        onLongPress()
                        waitForUpOrCancellation()
                    }

                    isPressed = false
                    showPreview = false
                    onActionUp()
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        KeyboardKeyView(
            spec = spec,
            shiftState = shiftState,
            isPressed = isPressed,
            imeAction = imeAction,
            modifier = Modifier.fillMaxWidth(),
        )

        if (showPreview && keyPreviewsEnabled) {
            Box(
                modifier = Modifier
                    .offset { IntOffset(x = 0, y = -120) }
                    .align(Alignment.TopCenter),
            ) {
                KeyPreviewPopup(char = displayLabel)
            }
        }
    }
}


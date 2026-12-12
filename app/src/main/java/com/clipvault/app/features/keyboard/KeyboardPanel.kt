package com.clipvault.app.features.keyboard

import android.content.Context
import android.content.res.Configuration
import android.media.AudioManager
import android.view.inputmethod.EditorInfo
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.KeyboardReturn
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.saurabhvision.clipvault.R
import com.clipvault.app.core.util.SystemTimeProvider
import com.clipvault.app.core.util.TimeProvider
import com.clipvault.app.security.LockState
import com.clipvault.app.data.local.KeyHeight
import com.clipvault.app.data.local.KeyboardMode
import com.clipvault.app.data.local.entity.Clip
import com.clipvault.app.features.tools.TextTool

val KEYBOARD_HEIGHT_PORTRAIT = 260.dp
val KEYBOARD_HEIGHT_LANDSCAPE = 190.dp

/**
 * Main Keyboard UI panel hosting tabs, clips grid, password suppression, and action controls.
 */
@Composable
@Suppress("LongParameterList")
fun KeyboardPanel(
    uiState: KeyboardUiState,
    onTabSelected: (KeyboardTab) -> Unit,
    onFilterSelected: (KeyboardFilter) -> Unit,
    onClipTapped: (Clip) -> Unit,
    onConfirmSensitivePaste: (Clip) -> Unit,
    onDismissSensitiveConfirm: () -> Unit,
    onCopyOnly: (Clip) -> Unit,
    onTogglePin: (Clip) -> Unit,
    onToggleFavorite: (Clip) -> Unit,
    onBackspace: () -> Unit,
    onEnter: () -> Unit,
    onSpace: () -> Unit,
    onSwitchKeyboard: () -> Unit,
    onOpenApp: () -> Unit,
    onClipFolderSelected: (Long?) -> Unit = {},
    onVaultFilterSelected: (KeyboardVaultFilter) -> Unit = {},
    onVaultEntryTapped: (Long) -> Unit = {},
    onVaultActionClicked: (String, Long) -> Unit = { _, _ -> },
    onVaultTotpClicked: (Long) -> Unit = {},
    vaultTimeProvider: TimeProvider = SystemTimeProvider(),
    onTemplateClick: (com.clipvault.app.features.templates.Template) -> Unit = {},
    onChoiceOptionSelected: (String, String) -> Unit = { _, _ -> },
    onPasteChoiceTemplate: () -> Unit = {},
    onCancelChoiceTemplate: () -> Unit = {},
    onTemplateFormPrev: () -> Unit = {},
    onTemplateFormChoiceSelected: (String) -> Unit = {},
    onTemplateFormNextOrInsert: () -> Unit = {},
    onTemplateFormCancel: () -> Unit = {},
    onCharacter: (String) -> Unit = {},
    onShiftTap: () -> Unit = {},
    onLayerSwitch: (String) -> Unit = {},
    onToggleExpandPanel: () -> Unit = {},
    onSpaceLongPress: () -> Unit = {},
    onToolsClipSelected: (Long) -> Unit = {},
    onQuickToolSelected: (TextTool) -> Unit = {},
    onPasteToolsResult: () -> Unit = {},
    onBackspaceWord: () -> Unit = onBackspace,
    modifier: Modifier = Modifier,
) {
    val configuration = LocalConfiguration.current
    val context = LocalContext.current
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val isTypingMode = uiState.keyboardSettings.mode == KeyboardMode.FULL && !uiState.isPanelExpanded
    var showEmojiPanel by remember { mutableStateOf(false) }
    var recentEmojis by remember { mutableStateOf<List<String>>(emptyList()) }
    if (uiState.inputContext.isPasswordField && showEmojiPanel) {
        showEmojiPanel = false
    }

    val panelHeight = if (isLandscape) {
        KEYBOARD_HEIGHT_LANDSCAPE
    } else {
        if (isTypingMode) {
            val rowHeight = when (uiState.keyboardSettings.keyHeight) {
                KeyHeight.SMALL -> 44.dp
                KeyHeight.MEDIUM -> 48.dp
                KeyHeight.LARGE -> 52.dp
            }
            val rowCount = if (uiState.keyboardSettings.numberRowEnabled &&
                uiState.layerState == LayerState.LETTERS
            ) {
                5
            } else {
                4
            }
            40.dp + (rowHeight * rowCount) + 6.dp
        } else {
            KEYBOARD_HEIGHT_PORTRAIT
        }
    }

    val hapticFeedback = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val backspaceHelper = remember { BackspaceRepeatHelper(scope) }

    DisposableEffect(Unit) {
        onDispose {
            backspaceHelper.stop()
        }
    }

    fun performHaptic() {
        if (uiState.hapticsEnabled) {
            hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        if (uiState.keyboardSettings.soundEnabled) {
            audioManager?.playSoundEffect(AudioManager.FX_KEY_CLICK)
        }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(panelHeight),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp,
    ) {
        if (isTypingMode) {
            Column(
                modifier = Modifier.fillMaxSize(),
            ) {
                if (uiState.templateForm != null) {
                    InlineTemplateFormStrip(
                        formState = uiState.templateForm,
                        onPrev = {
                            performHaptic()
                            onTemplateFormPrev()
                        },
                        onChoiceSelected = { opt ->
                            performHaptic()
                            onTemplateFormChoiceSelected(opt)
                        },
                        onNextOrInsert = {
                            performHaptic()
                            onTemplateFormNextOrInsert()
                        },
                        onCancel = {
                            performHaptic()
                            onTemplateFormCancel()
                        },
                    )
                } else {
                    CompactClipsStrip(
                        clips = uiState.clips,
                        sensitiveConfirmClipId = uiState.sensitiveConfirmClipId,
                        onClipTapped = { clip ->
                            performHaptic()
                            onClipTapped(clip)
                        },
                        onConfirmSensitivePaste = { clip ->
                            performHaptic()
                            onConfirmSensitivePaste(clip)
                        },
                        onDismissSensitiveConfirm = onDismissSensitiveConfirm,
                        onToggleExpandPanel = {
                            performHaptic()
                            onToggleExpandPanel()
                        },
                        isPanelExpanded = false,
                        captureFeedback = uiState.captureFeedback,
                        isCapturePaused = uiState.isCapturePaused,
                        showEmojiButton = !uiState.inputContext.isPasswordField,
                        onEmojiToggle = {
                            performHaptic()
                            showEmojiPanel = !showEmojiPanel
                        },
                    )
                }

                if (showEmojiPanel && !uiState.inputContext.isPasswordField) {
                    KeyboardEmojiPanel(
                        recentEmojis = recentEmojis,
                        onEmojiSelected = { emoji ->
                            performHaptic()
                            onCharacter(emoji)
                            recentEmojis = (listOf(emoji) + recentEmojis.filterNot { it == emoji }).take(16)
                        },
                        onBackspace = {
                            performHaptic()
                            onBackspace()
                        },
                        onBackToLetters = {
                            performHaptic()
                            showEmojiPanel = false
                        },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    )
                } else {
                    val layout = remember(uiState.inputContext) {
                        EnglishQwertyLayout.createLayout(uiState.inputContext)
                    }

                    KeyboardKeys(
                        layout = layout,
                        layerState = uiState.layerState,
                        shiftState = uiState.shiftState,
                        imeAction = uiState.inputContext.imeAction,
                        keyHeight = uiState.keyboardSettings.keyHeight,
                        numberRowEnabled = uiState.keyboardSettings.numberRowEnabled,
                        keyPreviewsEnabled = uiState.keyboardSettings.keyPreviewsEnabled,
                        isPasswordField = uiState.inputContext.isPasswordField,
                        hapticsEnabled = uiState.hapticsEnabled,
                        soundEnabled = uiState.keyboardSettings.soundEnabled,
                        isLandscape = isLandscape,
                        onCharacter = { char ->
                            onCharacter(char)
                        },
                        onShiftTap = {
                            onShiftTap()
                        },
                        onBackspacePressStart = {
                            if (uiState.hapticsEnabled) {
                                hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                            backspaceHelper.start(onBackspace, onBackspaceWord)
                        },
                        onBackspacePressStop = {
                            backspaceHelper.stop()
                        },
                        onEnter = {
                            performHaptic()
                            onEnter()
                        },
                        onSpace = {
                            performHaptic()
                            onSpace()
                        },
                        onSpaceLongPress = {
                            performHaptic()
                            onSpaceLongPress()
                        },
                        onLayerSwitch = { layerLabel ->
                            performHaptic()
                            onLayerSwitch(layerLabel)
                        },
                        onLanguageSwitch = {
                            performHaptic()
                            onSwitchKeyboard()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize(),
            ) {
                KeyboardTabBar(
                    selectedTab = uiState.selectedTab,
                    onTabSelected = { tab ->
                        performHaptic()
                        onTabSelected(tab)
                    },
                    showCollapseButton = uiState.keyboardSettings.mode == KeyboardMode.FULL &&
                        uiState.isPanelExpanded,
                    onCollapse = {
                        performHaptic()
                        onToggleExpandPanel()
                    },
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    when (uiState.selectedTab) {
                        KeyboardTab.CLIPS -> {
                            if (uiState.inputContext.isPasswordField) {
                                PasswordFieldHiddenState(
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                ClipsTabContent(
                                    uiState = uiState,
                                    isLandscape = isLandscape,
                                    onFilterSelected = { filter ->
                                        performHaptic()
                                        onFilterSelected(filter)
                                    },
                                    onClipTapped = { clip ->
                                        performHaptic()
                                        onClipTapped(clip)
                                    },
                                    onConfirmSensitivePaste = { clip ->
                                        performHaptic()
                                        onConfirmSensitivePaste(clip)
                                    },
                                    onDismissSensitiveConfirm = onDismissSensitiveConfirm,
                                    onCopyOnly = { clip ->
                                        performHaptic()
                                        onCopyOnly(clip)
                                    },
                                    onTogglePin = { clip ->
                                        performHaptic()
                                        onTogglePin(clip)
                                    },
                                    onToggleFavorite = { clip ->
                                        performHaptic()
                                        onToggleFavorite(clip)
                                    },
                                    onOpenApp = onOpenApp,
                                    onFolderSelected = { folderId ->
                                        performHaptic()
                                        onClipFolderSelected(folderId)
                                    },
                                )
                            }
                        }
                        KeyboardTab.TEMPLATES -> TemplatesTabContent(
                            uiState = uiState,
                            onTemplateClick = { template ->
                                performHaptic()
                                onTemplateClick(template)
                            },
                            onChoiceOptionSelected = onChoiceOptionSelected,
                            onPasteChoiceTemplate = {
                                performHaptic()
                                onPasteChoiceTemplate()
                            },
                            onCancelChoiceTemplate = onCancelChoiceTemplate,
                            onOpenApp = onOpenApp,
                            onTemplateFormPrev = onTemplateFormPrev,
                            onTemplateFormChoiceSelected = onTemplateFormChoiceSelected,
                            onTemplateFormNextOrInsert = onTemplateFormNextOrInsert,
                            onTemplateFormCancel = onTemplateFormCancel,
                        )
                        KeyboardTab.VAULT -> {
                            VaultTabContent(
                                uiState = uiState,
                                onFilterSelected = { filter ->
                                    performHaptic()
                                    onVaultFilterSelected(filter)
                                },
                                onEntryTapped = { entryId ->
                                    performHaptic()
                                    onVaultEntryTapped(entryId)
                                },
                                onActionClicked = { text, entryId ->
                                    performHaptic()
                                    onVaultActionClicked(text, entryId)
                                },
                                onTotpClicked = { entryId ->
                                    performHaptic()
                                    onVaultTotpClicked(entryId)
                                },
                                timeProvider = vaultTimeProvider,
                                onOpenApp = onOpenApp,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        KeyboardTab.TOOLS -> KeyboardToolsContent(
                            uiState = uiState,
                            onToolsClipSelected = { clipId ->
                                performHaptic()
                                onToolsClipSelected(clipId)
                            },
                            onQuickToolSelected = { tool ->
                                performHaptic()
                                onQuickToolSelected(tool)
                            },
                            onPasteToolsResult = {
                                performHaptic()
                                onPasteToolsResult()
                            },
                        )
                    }
                }

                KeyboardBottomBar(
                    imeAction = uiState.inputContext.imeAction,
                    onSwitchKeyboard = {
                        performHaptic()
                        onSwitchKeyboard()
                    },
                    onSpace = {
                        performHaptic()
                        onSpace()
                    },
                    onEnter = {
                        performHaptic()
                        onEnter()
                    },
                    onOpenApp = onOpenApp,
                    onBackspacePressStart = {
                        if (uiState.hapticsEnabled) {
                            hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                        backspaceHelper.start(onBackspace)
                    },
                    onBackspacePressStop = {
                        backspaceHelper.stop()
                    },
                )
            }
        }
    }
}

@Composable
private fun KeyboardTabBar(
    selectedTab: KeyboardTab,
    onTabSelected: (KeyboardTab) -> Unit,
    showCollapseButton: Boolean = false,
    onCollapse: () -> Unit = {},
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(38.dp)
            .background(MaterialTheme.colorScheme.surfaceContainer),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showCollapseButton) {
            IconButton(
                onClick = onCollapse,
                modifier = Modifier
                    .size(38.dp)
                    .semantics { contentDescription = "Collapse to keyboard" },
            ) {
                Icon(
                    imageVector = Icons.Default.Keyboard,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        TabRow(
            selectedTabIndex = selectedTab.ordinal,
            modifier = Modifier
                .weight(1f)
                .height(38.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.primary,
        ) {
            val tabs = listOf(
                Triple(
                    KeyboardTab.CLIPS,
                    stringResource(R.string.keyboard_tab_clips),
                    stringResource(R.string.cd_tab_clips),
                ),
                Triple(
                    KeyboardTab.TEMPLATES,
                    stringResource(R.string.keyboard_tab_templates),
                    stringResource(R.string.cd_tab_templates),
                ),
                Triple(
                    KeyboardTab.VAULT,
                    stringResource(R.string.keyboard_tab_vault),
                    stringResource(R.string.cd_tab_vault),
                ),
                Triple(
                    KeyboardTab.TOOLS,
                    stringResource(R.string.keyboard_tab_tools),
                    stringResource(R.string.cd_tab_tools),
                ),
            )

            tabs.forEach { (tab, label, cd) ->
                Tab(
                    selected = selectedTab == tab,
                    onClick = { onTabSelected(tab) },
                    modifier = Modifier
                        .semantics { contentDescription = cd }
                        .defaultMinSize(minHeight = 38.dp),
                    text = {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selectedTab == tab) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun KeyboardBottomBar(
    imeAction: Int,
    onSwitchKeyboard: () -> Unit,
    onSpace: () -> Unit,
    onEnter: () -> Unit,
    onOpenApp: () -> Unit,
    onBackspacePressStart: () -> Unit,
    onBackspacePressStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onSwitchKeyboard,
                modifier = Modifier
                    .size(40.dp)
                    .semantics { contentDescription = "Switch keyboard" },
            ) {
                Icon(
                    imageVector = Icons.Default.Language,
                    contentDescription = stringResource(R.string.cd_switch_keyboard),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }

            IconButton(
                onClick = onOpenApp,
                modifier = Modifier
                    .size(40.dp)
                    .semantics { contentDescription = "Open ClipVault" },
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                    contentDescription = stringResource(R.string.cd_open_app),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }

            Surface(
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp)
                    .padding(horizontal = 4.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { onSpace() })
                    }
                    .semantics {
                        contentDescription = "Space"
                        role = Role.Button
                    },
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                shape = RoundedCornerShape(6.dp),
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.cd_space),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Surface(
                modifier = Modifier
                    .size(width = 46.dp, height = 38.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onPress = {
                                onBackspacePressStart()
                                try {
                                    awaitRelease()
                                } finally {
                                    onBackspacePressStop()
                                }
                            },
                        )
                    }
                    .semantics {
                        contentDescription = "Backspace"
                        role = Role.Button
                    },
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                shape = RoundedCornerShape(6.dp),
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Backspace,
                        contentDescription = stringResource(R.string.cd_backspace),
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            Spacer(modifier = Modifier.width(4.dp))

            val enterIcon = when (imeAction) {
                EditorInfo.IME_ACTION_SEARCH -> Icons.Default.Search
                EditorInfo.IME_ACTION_SEND -> Icons.AutoMirrored.Filled.Send
                EditorInfo.IME_ACTION_DONE, EditorInfo.IME_ACTION_GO -> Icons.Default.Check
                EditorInfo.IME_ACTION_NEXT -> Icons.AutoMirrored.Filled.ArrowForward
                else -> Icons.AutoMirrored.Filled.KeyboardReturn
            }

            Surface(
                modifier = Modifier
                    .size(width = 48.dp, height = 38.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { onEnter() })
                    }
                    .semantics {
                        contentDescription = "Enter"
                        role = Role.Button
                    },
                color = MaterialTheme.colorScheme.primary,
                shape = RoundedCornerShape(6.dp),
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = enterIcon,
                        contentDescription = stringResource(R.string.cd_enter),
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            }
        }
    }
}


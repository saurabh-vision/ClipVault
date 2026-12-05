package com.clipvault.app.service

import android.content.Context
import android.content.Intent
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.ViewModelProvider
import com.clipvault.app.MainActivity
import com.clipvault.app.core.util.ClipboardHelper
import com.clipvault.app.core.util.launchSafely
import com.clipvault.app.security.LockManager
import com.clipvault.app.core.util.TimeProvider
import com.clipvault.app.data.local.CapturePreferences
import com.clipvault.app.data.local.KeyboardPreferences
import com.clipvault.app.data.local.ThemePreferencesDataStore
import com.clipvault.app.data.local.entity.Clip
import com.clipvault.app.features.clips.ClipRepository
import com.clipvault.app.features.keyboard.CaptureCoordinator
import com.clipvault.app.features.keyboard.DefaultInputActions
import com.clipvault.app.features.keyboard.ImeLifecycleOwner
import com.clipvault.app.features.keyboard.InputActions
import com.clipvault.app.features.keyboard.InputTypeAnalyzer
import com.clipvault.app.features.keyboard.KeyboardInputContext
import com.clipvault.app.features.keyboard.KeyboardPanel
import com.clipvault.app.features.keyboard.KeyboardStateHolder
import com.clipvault.app.features.keyboard.KeyboardViewModel
import com.clipvault.app.features.keyboard.KeyboardViewModelFactory
import com.clipvault.app.features.vault.VaultRepository
import com.clipvault.app.ui.theme.ClipVaultTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * 100% offline, privacy-first InputMethodService hosting the ClipVault Compose clipboard keyboard.
 *
 * Privacy Guarantees:
 * 1. Zero network access: No INTERNET permission declared or used.
 * 2. Zero keystroke logging: Does not inspect, record, or buffer user-typed text.
 * 3. Output-only InputActions: Only commits clips, deletes single characters, and sends IME actions.
 * 4. Password safety: Clipboard UI and clip collections are strictly suppressed in password fields.
 * 5. Memory release: Clears clip references when input view finishes or keyboard hides.
 */
@AndroidEntryPoint
@Suppress("TooManyFunctions")
class ClipKeyboardService : InputMethodService() {

    @Inject lateinit var clipRepository: ClipRepository
    @Inject lateinit var keyboardPreferences: KeyboardPreferences
    @Inject lateinit var keyboardStateHolder: KeyboardStateHolder
    @Inject lateinit var timeProvider: TimeProvider
    @Inject lateinit var themePreferencesDataStore: ThemePreferencesDataStore
    @Inject lateinit var clipboardHelper: ClipboardHelper
    @Inject lateinit var captureCoordinator: CaptureCoordinator
    @Inject lateinit var capturePreferences: CapturePreferences
    @Inject lateinit var lockManager: LockManager
    @Inject lateinit var vaultRepository: VaultRepository
    @Inject lateinit var templateRepository: com.clipvault.app.features.templates.TemplateRepository
    @Inject lateinit var folderRepository: com.clipvault.app.features.folders.FolderRepository
    @Inject lateinit var templatePreferences: com.clipvault.app.data.local.TemplatePreferences

    private val imeLifecycleOwner = ImeLifecycleOwner()
    private lateinit var keyboardViewModel: KeyboardViewModel
    private lateinit var inputActions: InputActions

    override fun onCreate() {
        super.onCreate()
        imeLifecycleOwner.onCreate()
        inputActions = DefaultInputActions(
            inputConnectionProvider = { currentInputConnection },
        )
        captureCoordinator.startListening()
    }

    @Suppress("LongMethod")
    override fun onCreateInputView(): View {
        val decorView = window?.window?.decorView
        if (decorView != null) {
            imeLifecycleOwner.attachToDecor(decorView)
        }

        val factory = KeyboardViewModelFactory(
            clipRepository = clipRepository,
            keyboardPreferences = keyboardPreferences,
            keyboardStateHolder = keyboardStateHolder,
            timeProvider = timeProvider,
            captureCoordinator = captureCoordinator,
            capturePreferences = capturePreferences,
            lockManager = lockManager,
            vaultRepository = vaultRepository,
            templateRepository = templateRepository,
            folderRepository = folderRepository,
            templatePreferences = templatePreferences,
        )
        keyboardViewModel = ViewModelProvider(imeLifecycleOwner, factory)[KeyboardViewModel::class.java]

        return ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                val themeSettings by themePreferencesDataStore.themeSettingsFlow
                    .collectAsState(initial = com.clipvault.app.ui.theme.ThemeSettings())
                val uiState by keyboardViewModel.uiState.collectAsState()

                ClipVaultTheme(
                    settings = themeSettings,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding(),
                    ) {
                        KeyboardPanel(
                            uiState = uiState,
                            onTabSelected = keyboardViewModel::onTabSelected,
                            onFilterSelected = keyboardViewModel::onFilterSelected,
                            onClipFolderSelected = keyboardViewModel::onClipFolderSelected,
                            onClipTapped = { clip ->
                                keyboardViewModel.onClipTapped(clip) { content ->
                                    inputActions.commitText(content)
                                }
                            },
                            onConfirmSensitivePaste = { clip ->
                                keyboardViewModel.onConfirmSensitivePaste(clip) { content ->
                                    inputActions.commitText(content)
                                }
                            },
                            onDismissSensitiveConfirm = keyboardViewModel::onDismissSensitiveConfirm,
                            onCopyOnly = { clip ->
                                clipboardHelper.copy(clip.content, clip.isSensitive)
                            },
                            onTogglePin = keyboardViewModel::onPinToggled,
                            onToggleFavorite = keyboardViewModel::onFavoriteToggled,
                            onBackspace = {
                                keyboardViewModel.onBackspace {
                                    inputActions.deleteBackward()
                                }
                                keyboardViewModel.updateAutoCaps { reqModes ->
                                    currentInputConnection?.getCursorCapsMode(reqModes) ?: 0
                                }
                            },
                            onBackspaceWord = {
                                keyboardViewModel.onBackspace {
                                    inputActions.deleteWordBackward()
                                }
                            },
                            onEnter = {
                                keyboardViewModel.onEnter(
                                    sendEnterAction = {
                                        inputActions.sendEnter(
                                            imeAction = uiState.inputContext.imeAction,
                                            isMultiline = uiState.inputContext.isMultiline,
                                        )
                                    },
                                    commitText = { text, cursor ->
                                        currentInputConnection?.commitText(text, cursor)
                                    },
                                )
                            },
                            onSpace = {
                                keyboardViewModel.onSpace(
                                    doubleSpacePeriodEnabled = uiState.keyboardSettings.doubleSpacePeriodEnabled,
                                    commitAction = {
                                        inputActions.sendSpace()
                                    },
                                    replaceWithPeriodAction = {
                                        inputActions.deleteBackward()
                                        inputActions.commitText(". ")
                                    },
                                )
                                keyboardViewModel.updateAutoCaps { reqModes ->
                                    currentInputConnection?.getCursorCapsMode(reqModes) ?: 0
                                }
                            },
                            onSwitchKeyboard = {
                                switchToPreviousKeyboard()
                            },
                            onOpenApp = {
                                openMainApp()
                            },
                            onVaultFilterSelected = keyboardViewModel::onVaultFilterSelected,
                            onVaultEntryTapped = keyboardViewModel::onVaultEntryTapped,
                            onVaultActionClicked = { text, entryId ->
                                keyboardViewModel.onVaultActionClicked(text, entryId) { content ->
                                    inputActions.commitText(content)
                                }
                            },
                            onVaultTotpClicked = { entryId ->
                                keyboardViewModel.onVaultTotpClicked(entryId) { code ->
                                    inputActions.commitText(code)
                                }
                            },
                            vaultTimeProvider = keyboardViewModel.keyboardTimeProvider,
                            onTemplateClick = { template ->
                                keyboardViewModel.onTemplateClicked(
                                    template = template,
                                    context = this@ClipKeyboardService,
                                ) { text, cursor ->
                                    currentInputConnection?.commitText(text, cursor)
                                }
                            },
                            onChoiceOptionSelected = keyboardViewModel::onChoiceOptionSelected,
                            onPasteChoiceTemplate = {
                                keyboardViewModel.onCommitChoiceTemplate { text, cursor ->
                                    currentInputConnection?.commitText(text, cursor)
                                }
                            },
                            onCancelChoiceTemplate = keyboardViewModel::onCancelChoiceTemplate,
                            onTemplateFormPrev = keyboardViewModel::onTemplateFormPrev,
                            onTemplateFormChoiceSelected = keyboardViewModel::onTemplateFormChoiceSelected,
                            onTemplateFormNextOrInsert = {
                                keyboardViewModel.onTemplateFormNextOrInsert { text, cursor ->
                                    currentInputConnection?.commitText(text, cursor)
                                }
                            },
                            onTemplateFormCancel = keyboardViewModel::onTemplateFormCancel,
                            onCharacter = { char ->
                                keyboardViewModel.onCharacterTyped(char) { text ->
                                    inputActions.commitText(text)
                                }
                                keyboardViewModel.updateAutoCaps { reqModes ->
                                    currentInputConnection?.getCursorCapsMode(reqModes) ?: 0
                                }
                            },
                            onShiftTap = keyboardViewModel::onShiftTap,
                            onLayerSwitch = keyboardViewModel::onLayerSwitch,
                            onToggleExpandPanel = keyboardViewModel::togglePanelExpanded,
                            onSpaceLongPress = {
                                showPickerFallback()
                            },
                            onToolsClipSelected = keyboardViewModel::onToolsClipSelected,
                            onQuickToolSelected = keyboardViewModel::onQuickToolSelected,
                            onPasteToolsResult = {
                                keyboardViewModel.onPasteToolsResult { transformed ->
                                    inputActions.commitText(transformed)
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        updateInputContext(attribute)
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        imeLifecycleOwner.onStart()
        imeLifecycleOwner.onResume()
        updateInputContext(info)
        captureCoordinator.performCatchUpRead()
        if (::keyboardViewModel.isInitialized) {
            keyboardViewModel.onKeyboardVisibilityChanged(true)
            keyboardViewModel.updateAutoCaps { reqModes ->
                currentInputConnection?.getCursorCapsMode(reqModes) ?: 0
            }
        }
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        if (::keyboardViewModel.isInitialized) {
            keyboardViewModel.onKeyboardVisibilityChanged(false)
        }
        imeLifecycleOwner.onPause()
        imeLifecycleOwner.onStop()
    }

    override fun onFinishInput() {
        super.onFinishInput()
        keyboardStateHolder.reset()
        if (::keyboardViewModel.isInitialized) {
            keyboardViewModel.resetSession()
        }
    }

    override fun onDestroy() {
        captureCoordinator.stopListening()
        imeLifecycleOwner.onDestroy()
        super.onDestroy()
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    private fun updateInputContext(info: EditorInfo?) {
        val context = if (info != null) {
            InputTypeAnalyzer.analyze(
                inputType = info.inputType,
                imeOptions = info.imeOptions,
                packageName = info.packageName,
                actionLabel = info.actionLabel?.toString(),
                hintText = info.hintText?.toString(),
            )
        } else {
            KeyboardInputContext()
        }
        keyboardStateHolder.updateContext(context)
        if (::keyboardViewModel.isInitialized) {
            keyboardViewModel.updateInputContext(context) { reqModes ->
                currentInputConnection?.getCursorCapsMode(reqModes) ?: 0
            }
        }
    }

    /**
     * Switches to the previous input method.
     * API 28+ uses [switchToPreviousInputMethod].
     * API 26-27 uses [InputMethodManager.switchToLastInputMethod] with fallback to picker.
     */
    fun switchToPreviousKeyboard() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val switched = switchToPreviousInputMethod()
            if (!switched) {
                showPickerFallback()
            }
        } else {
            switchToPreviousLegacy()
        }
    }

    @Suppress("DEPRECATION")
    private fun switchToPreviousLegacy() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        val token = window?.window?.attributes?.token
        val switched = if (token != null && imm != null) {
            imm.switchToLastInputMethod(token)
        } else {
            false
        }
        if (!switched) {
            showPickerFallback()
        }
    }

    private fun showPickerFallback() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.showInputMethodPicker()
    }

    private fun openMainApp() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }
        launchSafely(intent)
    }
}


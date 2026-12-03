package com.clipvault.app.features.keyboard

import com.clipvault.app.security.LockState
import com.clipvault.app.data.local.KeyboardSettings
import com.clipvault.app.data.local.entity.Clip
import com.clipvault.app.features.tools.TextTool
import com.clipvault.app.features.tools.ToolResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Editor context extracted from the active InputConnection and EditorInfo.
 *
 * Privacy rule:
 * This model contains only structural field metadata (type, flags, package).
 * It NEVER contains or inspects user-typed text.
 */
data class KeyboardInputContext(
    val isPasswordField: Boolean = false,
    val isIncognito: Boolean = false,
    val isMultiline: Boolean = false,
    val imeAction: Int = 0,
    val imeActionLabel: String? = null,
    val sourcePackage: String? = null,
    val isEmailField: Boolean = false,
    val isUriField: Boolean = false,
    val isPhoneField: Boolean = false,
    val isNumberField: Boolean = false,
    val looksLikeOtpField: Boolean = false,
    val hintText: String? = null,
)

/**
 * Singleton state holder maintaining the current active [KeyboardInputContext].
 *
 * Privacy Note:
 * Contains only structural editor flags (input type, actions, package).
 * Never observes, captures, or contains text typed by the user.
 */
@Singleton
class KeyboardStateHolder @Inject constructor() {
    private val _contextState = MutableStateFlow(KeyboardInputContext())
    val contextState: StateFlow<KeyboardInputContext> = _contextState.asStateFlow()

    fun updateContext(context: KeyboardInputContext) {
        _contextState.value = context
    }

    fun reset() {
        _contextState.value = KeyboardInputContext()
    }
}

enum class KeyboardTab {
    CLIPS,
    TEMPLATES,
    VAULT,
    TOOLS,
}

enum class KeyboardFilter {
    RECENT,
    PINNED,
    FAVORITES,
    OTP,
    LINKS,
}

enum class CaptureFeedback {
    SAVED,
    UPDATED,
}

enum class ShiftState {
    OFF,
    ONCE,
    CAPS_LOCK,
}

enum class LayerState {
    LETTERS,
    SYMBOLS_1,
    SYMBOLS_2,
    NUMERIC,
}

data class InlineTemplateFormState(
    val template: com.clipvault.app.features.templates.Template,
    val variables: List<com.clipvault.app.features.templates.TemplateVariable>,
    val currentIndex: Int = 0,
    val values: Map<String, String> = emptyMap(),
) {
    val currentVariable: com.clipvault.app.features.templates.TemplateVariable?
        get() = variables.getOrNull(currentIndex)
    val isLastField: Boolean
        get() = currentIndex >= variables.lastIndex
}

/**
 * UI State for the keyboard panel and typing surface.
 */
@Suppress("LongParameterList")
data class KeyboardUiState(
    val selectedTab: KeyboardTab = KeyboardTab.CLIPS,
    val filter: KeyboardFilter = KeyboardFilter.RECENT,
    val clips: List<Clip> = emptyList(),
    val inputContext: KeyboardInputContext = KeyboardInputContext(),
    val sensitiveConfirmClipId: Long? = null,
    val keyboardSettings: KeyboardSettings = KeyboardSettings(),
    val isKeyboardVisible: Boolean = false,
    val shiftState: ShiftState = ShiftState.OFF,
    val layerState: LayerState = LayerState.LETTERS,
    val isPanelExpanded: Boolean = false,
    val captureFeedback: CaptureFeedback? = null,
    val isCapturePaused: Boolean = false,
    val isStorageUnavailable: Boolean = false,
    val isExcludedAppHidden: Boolean = false,
    val vaultLockState: LockState = LockState.Locked,
    val vaultFilter: KeyboardVaultFilter = KeyboardVaultFilter.ALL,
    val vaultSummaries: List<com.clipvault.app.features.vault.VaultEntrySummary> = emptyList(),
    val expandedEntryId: Long? = null,
    val decryptedActionEntry: com.clipvault.app.features.vault.VaultEntry? = null,
    val isDecryptingEntry: Boolean = false,
    val hasExpandedTotp: Boolean = false,
    val expandedTotpPeriodSeconds: Int = com.clipvault.app.features.totp.TotpConstants.DEFAULT_PERIOD_SECONDS,
    val templates: List<com.clipvault.app.features.templates.Template> = emptyList(),
    val selectedTemplateForChoice: com.clipvault.app.features.templates.Template? = null,
    val selectedChoiceValues: Map<String, String> = emptyMap(),
    val templateForm: InlineTemplateFormState? = null,
    val clipFolders: List<com.clipvault.app.features.folders.Folder> = emptyList(),
    val selectedClipFolderId: Long? = null,
    val toolsClips: List<Clip> = emptyList(),
    val selectedToolsClipId: Long? = null,
    val selectedQuickTool: TextTool = TextTool.UPPERCASE,
    val toolsResult: ToolResult? = null,
    val toolsPreviewTooLong: Boolean = false,
) {
    val hapticsEnabled: Boolean get() = keyboardSettings.hapticsEnabled
}

/**
 * Functional classification of an individual keyboard key.
 */
enum class KeyType {
    CHARACTER,
    SHIFT,
    BACKSPACE,
    ENTER,
    SPACE,
    LAYER_SWITCH,
    ACTION,
    LANGUAGE_SWITCH,
}

/**
 * Specification describing a single key's rendering and behavior.
 */
data class KeySpec(
    val label: String,
    val output: String = label,
    val type: KeyType = KeyType.CHARACTER,
    val weight: Float = 1f,
    val longPressAlternates: List<String> = emptyList(),
    val contentDescription: String? = null,
)

/**
 * A horizontal row of keys.
 */
data class KeyRow(
    val keys: List<KeySpec>,
)

/**
 * A complete 2D layer of keys (e.g. Letters, Symbols 1, Symbols 2, Phone Keypad).
 */
data class KeyLayer(
    val rows: List<KeyRow>,
)

/**
 * Complete multi-layer keyboard layout specification.
 */
data class KeyboardLayout(
    val languageName: String = "English (US)",
    val languageCode: String = "en_US",
    val lettersLayer: KeyLayer,
    val symbolsLayer1: KeyLayer,
    val symbolsLayer2: KeyLayer,
    val numberRow: KeyRow? = null,
    val phoneLayer: KeyLayer? = null,
)


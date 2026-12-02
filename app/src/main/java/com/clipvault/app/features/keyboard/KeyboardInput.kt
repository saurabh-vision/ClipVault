package com.clipvault.app.features.keyboard

import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Abstraction for dispatching input events to the target editor.
 *
 * HARD PRIVACY GUARANTEE:
 * 1. This interface and its implementations NEVER call getTextBeforeCursor, getTextAfterCursor,
 *    getSelectedText, or any InputConnection API that reads the user's text or editor content.
 * 2. It NEVER stores, buffers, transmits, or logs keystrokes or committed text.
 * 3. It is strictly an output-only channel for committing clips, spaces, newlines, and deletes.
 */
interface InputActions {
    fun commitText(text: CharSequence)
    fun deleteBackward()
    fun deleteWordBackward() {}
    fun sendEnter(imeAction: Int = EditorInfo.IME_ACTION_NONE, isMultiline: Boolean = false)
    fun sendSpace()
}

/**
 * Production implementation of [InputActions] that communicates through an [InputConnection] provider.
 */
class DefaultInputActions(
    private val inputConnectionProvider: () -> InputConnection?,
    private val keyEventSender: ((action: Int, keyCode: Int) -> Unit)? = null,
) : InputActions {

    override fun commitText(text: CharSequence) {
        inputConnectionProvider()?.commitText(text, 1)
    }

    override fun deleteBackward() {
        val ic = inputConnectionProvider() ?: return
        val success = ic.deleteSurroundingText(1, 0)
        if (!success) {
            if (keyEventSender != null) {
                keyEventSender.invoke(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL)
                keyEventSender.invoke(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL)
            } else {
                ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL))
                ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL))
            }
        }
    }

    override fun deleteWordBackward() {
        val ic = inputConnectionProvider() ?: return
        // Ctrl+Backspace deletes the preceding word without calling getTextBeforeCursor().
        val now = android.os.SystemClock.uptimeMillis()
        ic.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL, 0, KeyEvent.META_CTRL_ON))
        ic.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL, 0, KeyEvent.META_CTRL_ON))
    }

    override fun sendEnter(imeAction: Int, isMultiline: Boolean) {
        val ic = inputConnectionProvider() ?: return
        val hasValidAction = imeAction != EditorInfo.IME_ACTION_NONE &&
            imeAction != EditorInfo.IME_ACTION_UNSPECIFIED

        if (hasValidAction && !isMultiline) {
            ic.performEditorAction(imeAction)
        } else {
            if (keyEventSender != null) {
                keyEventSender.invoke(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER)
                keyEventSender.invoke(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER)
            } else {
                ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
                ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
            }
        }
    }

    override fun sendSpace() {
        commitText(" ")
    }
}

/**
 * Pure Kotlin analyzer for Android InputType and EditorInfo options.
 */
object InputTypeAnalyzer {
    const val TYPE_MASK_CLASS: Int = 0x0000000f
    const val TYPE_MASK_VARIATION: Int = 0x00000ff0
    const val TYPE_MASK_FLAGS: Int = 0x00fff000

    const val TYPE_CLASS_TEXT: Int = 0x00000001
    const val TYPE_CLASS_NUMBER: Int = 0x00000002
    const val TYPE_CLASS_PHONE: Int = 0x00000003

    const val TYPE_TEXT_VARIATION_PASSWORD: Int = 0x00000080
    const val TYPE_TEXT_VARIATION_VISIBLE_PASSWORD: Int = 0x00000090
    const val TYPE_TEXT_VARIATION_WEB_PASSWORD: Int = 0x000000e0
    const val TYPE_TEXT_VARIATION_EMAIL_ADDRESS: Int = 0x00000020
    const val TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS: Int = 0x000000d0
    const val TYPE_TEXT_VARIATION_URI: Int = 0x00000010
    const val TYPE_TEXT_FLAG_MULTI_LINE: Int = 0x00020000

    const val TYPE_NUMBER_VARIATION_PASSWORD: Int = 0x00000010

    const val IME_FLAG_NO_PERSONALIZED_LEARNING: Int = 0x1000000
    const val IME_MASK_ACTION: Int = 0x000000ff

    private val OTP_KEYWORDS = setOf("otp", "code", "pin", "verification", "2fa", "token")

    fun analyze(
        inputType: Int,
        imeOptions: Int,
        packageName: String?,
        actionLabel: String? = null,
        hintText: String? = null,
    ): KeyboardInputContext {
        val inputClass = inputType and TYPE_MASK_CLASS
        val variation = inputType and TYPE_MASK_VARIATION
        val isText = inputClass == TYPE_CLASS_TEXT
        val isNumber = inputClass == TYPE_CLASS_NUMBER
        val isPhone = inputClass == TYPE_CLASS_PHONE

        val isPassword = when {
            isText && (
                variation == TYPE_TEXT_VARIATION_PASSWORD ||
                    variation == TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                    variation == TYPE_TEXT_VARIATION_WEB_PASSWORD
                ) -> true
            isNumber && (variation == TYPE_NUMBER_VARIATION_PASSWORD) -> true
            else -> false
        }

        val isIncognito = (imeOptions and IME_FLAG_NO_PERSONALIZED_LEARNING) != 0
        val isMultiline = (inputType and TYPE_TEXT_FLAG_MULTI_LINE) != 0
        val imeAction = imeOptions and IME_MASK_ACTION

        val isEmail = isText && (
            variation == TYPE_TEXT_VARIATION_EMAIL_ADDRESS ||
                variation == TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS
            )
        val isUri = isText && (variation == TYPE_TEXT_VARIATION_URI)

        val hintLower = hintText?.lowercase(Locale.ROOT)
        val containsOtpKeyword = hintLower != null && OTP_KEYWORDS.any { hintLower.contains(it) }
        val looksLikeOtp = isNumber || containsOtpKeyword

        return KeyboardInputContext(
            isPasswordField = isPassword,
            isIncognito = isIncognito,
            isMultiline = isMultiline,
            imeAction = imeAction,
            imeActionLabel = actionLabel,
            sourcePackage = packageName,
            isEmailField = isEmail,
            isUriField = isUri,
            isPhoneField = isPhone,
            isNumberField = isNumber,
            looksLikeOtpField = looksLikeOtp,
            hintText = hintText,
        )
    }
}

/**
 * Handles backspace press-and-hold repeat scheduling.
 */
class BackspaceRepeatHelper(
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Main,
    private val initialDelayMillis: Long = INITIAL_DELAY_MILLIS,
    private val repeatIntervalMillis: Long = REPEAT_INTERVAL_MILLIS,
    private val fastIntervalMillis: Long = FAST_INTERVAL_MILLIS,
    private val wordIntervalMillis: Long = WORD_INTERVAL_MILLIS,
) {
    companion object {
        const val INITIAL_DELAY_MILLIS: Long = 400L
        const val REPEAT_INTERVAL_MILLIS: Long = 60L
        const val FAST_INTERVAL_MILLIS: Long = 30L
        const val WORD_INTERVAL_MILLIS: Long = 140L
        const val ACCELERATE_AFTER_TICKS = 8
        const val WORD_DELETE_AFTER_TICKS = 18
    }

    private var repeatJob: Job? = null

    val isRunning: Boolean
        get() = repeatJob?.isActive == true

    fun start(onDelete: () -> Unit) {
        start(onDelete = onDelete, onDeleteWord = null)
    }

    fun start(
        onDelete: () -> Unit,
        onDeleteWord: (() -> Unit)? = null,
    ) {
        stop()
        onDelete()
        repeatJob = scope.launch(dispatcher) {
            delay(initialDelayMillis)
            var ticks = 0
            while (isActive) {
                ticks++
                if (onDeleteWord != null && ticks >= WORD_DELETE_AFTER_TICKS) {
                    onDeleteWord()
                    delay(wordIntervalMillis)
                } else {
                    onDelete()
                    val nextDelay = if (ticks >= ACCELERATE_AFTER_TICKS) {
                        fastIntervalMillis
                    } else {
                        repeatIntervalMillis
                    }
                    delay(nextDelay)
                }
            }
        }
    }

    fun stop() {
        repeatJob?.cancel()
        repeatJob = null
    }
}

/**
 * Abstraction for querying cursor capitalization flags from the active editor.
 */
fun interface CursorCapsProvider {
    fun getCursorCapsMode(reqModes: Int): Int
}

/**
 * State machine managing shift transitions, layer switching, double-space-to-period,
 * and auto-capitalization without buffering or storing typed text.
 */
class KeyboardTypingStateMachine(
    private val timeProvider: () -> Long = System::currentTimeMillis,
) {
    companion object {
        const val DOUBLE_TAP_WINDOW_MILLIS = 350L
        const val DOUBLE_SPACE_WINDOW_MILLIS = 1000L

        const val CAP_MODE_CHARACTERS = 0x00001000
        const val CAP_MODE_WORDS = 0x00002000
        const val CAP_MODE_SENTENCES = 0x00004000
        const val DEFAULT_CAP_MODES = CAP_MODE_CHARACTERS or CAP_MODE_WORDS or CAP_MODE_SENTENCES
    }

    var shiftState: ShiftState = ShiftState.OFF
        private set

    var layerState: LayerState = LayerState.LETTERS
        private set

    private var lastShiftTapTime: Long = 0L
    var lastCommitWasSpace: Boolean = false
        private set
    private var lastSpaceTime: Long = 0L

    fun onShiftTapped() {
        val now = timeProvider()
        shiftState = when (shiftState) {
            ShiftState.CAPS_LOCK -> ShiftState.OFF
            ShiftState.ONCE -> {
                if (now - lastShiftTapTime <= DOUBLE_TAP_WINDOW_MILLIS) {
                    ShiftState.CAPS_LOCK
                } else {
                    ShiftState.OFF
                }
            }
            ShiftState.OFF -> ShiftState.ONCE
        }
        lastShiftTapTime = now
        lastCommitWasSpace = false
    }

    fun onCharacterCommitted() {
        if (shiftState == ShiftState.ONCE) {
            shiftState = ShiftState.OFF
        }
        lastCommitWasSpace = false
    }

    fun onLayerSwitchTapped(keyLabel: String) {
        layerState = when (keyLabel) {
            "?123" -> LayerState.SYMBOLS_1
            "=\\<" -> LayerState.SYMBOLS_2
            "ABC" -> LayerState.LETTERS
            else -> LayerState.LETTERS
        }
        lastCommitWasSpace = false
    }

    fun setNumericLayer(isNumeric: Boolean) {
        layerState = if (isNumeric) LayerState.NUMERIC else LayerState.LETTERS
        lastCommitWasSpace = false
    }

    fun onSpace(
        doubleSpaceEnabled: Boolean,
        onCommitPeriodSpace: () -> Unit,
        onCommitSpace: () -> Unit,
    ) {
        val now = timeProvider()
        if (doubleSpaceEnabled && lastCommitWasSpace && (now - lastSpaceTime <= DOUBLE_SPACE_WINDOW_MILLIS)) {
            lastCommitWasSpace = false
            onCommitPeriodSpace()
        } else {
            lastCommitWasSpace = true
            lastSpaceTime = now
            onCommitSpace()
        }
    }

    fun onOtherAction() {
        lastCommitWasSpace = false
    }

    private fun shouldSkipAutoCaps(context: KeyboardInputContext): Boolean {
        if (context.isPasswordField || context.isEmailField || context.isUriField) {
            return true
        }
        return context.isNumberField || context.isPhoneField
    }

    fun evaluateAutoCaps(
        capsProvider: CursorCapsProvider?,
        inputContext: KeyboardInputContext,
        autoCapEnabled: Boolean,
    ) {
        if (!autoCapEnabled || shiftState == ShiftState.CAPS_LOCK) return
        if (shouldSkipAutoCaps(inputContext)) return

        val capsMode = capsProvider?.getCursorCapsMode(DEFAULT_CAP_MODES) ?: 0
        if (capsMode != 0) {
            shiftState = ShiftState.ONCE
        }
    }

    fun resetSession() {
        shiftState = ShiftState.OFF
        layerState = LayerState.LETTERS
        lastShiftTapTime = 0L
        lastCommitWasSpace = false
        lastSpaceTime = 0L
    }
}


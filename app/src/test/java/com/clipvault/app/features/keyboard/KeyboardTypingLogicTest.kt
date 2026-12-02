package com.clipvault.app.features.keyboard

import android.view.inputmethod.EditorInfo
import com.clipvault.app.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class KeyboardTypingLogicTest {

    private val testDispatcher = StandardTestDispatcher()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(testDispatcher)

    @Test
    fun shiftStateMachine_singleDoubleThirdTap_transitionsCorrectly() {
        var now = 1000L
        val sm = KeyboardTypingStateMachine(timeProvider = { now })
        assertEquals(ShiftState.OFF, sm.shiftState)

        sm.onShiftTapped()
        assertEquals(ShiftState.ONCE, sm.shiftState)

        now += 150L
        sm.onShiftTapped()
        assertEquals(ShiftState.CAPS_LOCK, sm.shiftState)

        now += 150L
        sm.onShiftTapped()
        assertEquals(ShiftState.OFF, sm.shiftState)

        // Single tap resets after character commit
        sm.onShiftTapped()
        assertEquals(ShiftState.ONCE, sm.shiftState)
        sm.onCharacterCommitted()
        assertEquals(ShiftState.OFF, sm.shiftState)
    }

    @Test
    fun autoCaps_respectsCursorCapsModeAndSkipsPasswordEmailUri() {
        val sm = KeyboardTypingStateMachine()
        val normalCtx = KeyboardInputContext()

        sm.evaluateAutoCaps(
            capsProvider = CursorCapsProvider { KeyboardTypingStateMachine.CAP_MODE_SENTENCES },
            inputContext = normalCtx,
            autoCapEnabled = true,
        )
        assertEquals(ShiftState.ONCE, sm.shiftState)

        sm.resetSession()
        val passwordCtx = KeyboardInputContext(isPasswordField = true)
        sm.evaluateAutoCaps(
            capsProvider = CursorCapsProvider { KeyboardTypingStateMachine.CAP_MODE_SENTENCES },
            inputContext = passwordCtx,
            autoCapEnabled = true,
        )
        assertEquals(ShiftState.OFF, sm.shiftState)

        val emailCtx = KeyboardInputContext(isEmailField = true)
        sm.evaluateAutoCaps(
            capsProvider = CursorCapsProvider { KeyboardTypingStateMachine.CAP_MODE_SENTENCES },
            inputContext = emailCtx,
            autoCapEnabled = true,
        )
        assertEquals(ShiftState.OFF, sm.shiftState)
    }

    @Test
    fun inputTypeAnalyzer_mapsImeOptionsAndPasswordFlags() {
        val searchCtx = InputTypeAnalyzer.analyze(
            inputType = InputTypeAnalyzer.TYPE_CLASS_TEXT,
            imeOptions = EditorInfo.IME_ACTION_SEARCH,
            packageName = "com.android.chrome",
        )
        assertEquals(EditorInfo.IME_ACTION_SEARCH, searchCtx.imeAction)
        assertFalse(searchCtx.isPasswordField)
        assertFalse(searchCtx.isMultiline)

        val multilinePwCtx = InputTypeAnalyzer.analyze(
            inputType = InputTypeAnalyzer.TYPE_CLASS_TEXT or
                InputTypeAnalyzer.TYPE_TEXT_VARIATION_PASSWORD or
                InputTypeAnalyzer.TYPE_TEXT_FLAG_MULTI_LINE,
            imeOptions = EditorInfo.IME_ACTION_SEND,
            packageName = "com.whatsapp",
        )
        assertTrue(multilinePwCtx.isPasswordField)
        assertTrue(multilinePwCtx.isMultiline)
        assertEquals(EditorInfo.IME_ACTION_SEND, multilinePwCtx.imeAction)
    }

    @Test
    fun qwertyLayout_containsLettersSymbols1Symbols2AndBackToAbc() {
        val layout = EnglishQwertyLayout.createLayout(KeyboardInputContext())
        assertTrue(layout.lettersLayer.rows.isNotEmpty())
        assertTrue(layout.symbolsLayer1.rows.isNotEmpty())
        assertTrue(layout.symbolsLayer2.rows.isNotEmpty())

        val sm = KeyboardTypingStateMachine()
        assertEquals(LayerState.LETTERS, sm.layerState)
        sm.onLayerSwitchTapped("?123")
        assertEquals(LayerState.SYMBOLS_1, sm.layerState)
        sm.onLayerSwitchTapped("=\\<")
        assertEquals(LayerState.SYMBOLS_2, sm.layerState)
        sm.onLayerSwitchTapped("ABC")
        assertEquals(LayerState.LETTERS, sm.layerState)
    }

    @Test
    fun backspaceRepeatHelper_acceleratesAndTriggersWordDelete() {
        runTest(testDispatcher) {
            var charDeletes = 0
            var wordDeletes = 0
            val helper = BackspaceRepeatHelper(
                scope = this,
                dispatcher = testDispatcher,
            )
            helper.start(
                onDelete = { charDeletes++ },
                onDeleteWord = { wordDeletes++ },
            )
            assertEquals(1, charDeletes)
            assertEquals(0, wordDeletes)

            advanceTimeBy(2000L)
            helper.stop()
            assertTrue("Expected repeated char deletes", charDeletes > 10)
            assertTrue("Expected word deletes on prolonged hold", wordDeletes >= 1)
        }
    }
}

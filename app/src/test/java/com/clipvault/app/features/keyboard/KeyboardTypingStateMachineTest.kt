package com.clipvault.app.features.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class KeyboardTypingStateMachineTest {

    private var virtualTime = 1000L
    private lateinit var stateMachine: KeyboardTypingStateMachine

    @Before
    fun setUp() {
        virtualTime = 1000L
        stateMachine = KeyboardTypingStateMachine(timeProvider = { virtualTime })
    }

    @Test
    fun `initial state is OFF and LETTERS`() {
        assertEquals(ShiftState.OFF, stateMachine.shiftState)
        assertEquals(LayerState.LETTERS, stateMachine.layerState)
        assertFalse(stateMachine.lastCommitWasSpace)
    }

    @Test
    fun `single tap shift transitions from OFF to ONCE`() {
        stateMachine.onShiftTapped()
        assertEquals(ShiftState.ONCE, stateMachine.shiftState)
    }

    @Test
    fun `character commit reverts ONCE to OFF`() {
        stateMachine.onShiftTapped()
        assertEquals(ShiftState.ONCE, stateMachine.shiftState)

        stateMachine.onCharacterCommitted()
        assertEquals(ShiftState.OFF, stateMachine.shiftState)
    }

    @Test
    fun `double tap shift within 350ms activates CAPS_LOCK`() {
        stateMachine.onShiftTapped()
        assertEquals(ShiftState.ONCE, stateMachine.shiftState)

        virtualTime += 200L
        stateMachine.onShiftTapped()
        assertEquals(ShiftState.CAPS_LOCK, stateMachine.shiftState)

        stateMachine.onCharacterCommitted()
        assertEquals(ShiftState.CAPS_LOCK, stateMachine.shiftState)

        virtualTime += 500L
        stateMachine.onShiftTapped()
        assertEquals(ShiftState.OFF, stateMachine.shiftState)
    }

    @Test
    fun `double tap shift outside 350ms reverts to OFF instead of CAPS_LOCK`() {
        stateMachine.onShiftTapped()
        assertEquals(ShiftState.ONCE, stateMachine.shiftState)

        virtualTime += 400L
        stateMachine.onShiftTapped()
        assertEquals(ShiftState.OFF, stateMachine.shiftState)
    }

    @Test
    fun `layer switching cycles through symbols and letters`() {
        stateMachine.onLayerSwitchTapped("?123")
        assertEquals(LayerState.SYMBOLS_1, stateMachine.layerState)

        stateMachine.onLayerSwitchTapped("=\\<")
        assertEquals(LayerState.SYMBOLS_2, stateMachine.layerState)

        stateMachine.onLayerSwitchTapped("ABC")
        assertEquals(LayerState.LETTERS, stateMachine.layerState)
    }

    @Test
    fun `numeric layer can be set and toggled`() {
        stateMachine.setNumericLayer(true)
        assertEquals(LayerState.NUMERIC, stateMachine.layerState)

        stateMachine.setNumericLayer(false)
        assertEquals(LayerState.LETTERS, stateMachine.layerState)
    }

    @Test
    fun `double space within 1000ms triggers period replacement when enabled`() {
        var spaceCommitted = 0
        var periodSpaceCommitted = 0

        stateMachine.onSpace(
            doubleSpaceEnabled = true,
            onCommitPeriodSpace = { periodSpaceCommitted++ },
            onCommitSpace = { spaceCommitted++ },
        )
        assertEquals(1, spaceCommitted)
        assertEquals(0, periodSpaceCommitted)
        assertTrue(stateMachine.lastCommitWasSpace)

        virtualTime += 300L
        stateMachine.onSpace(
            doubleSpaceEnabled = true,
            onCommitPeriodSpace = { periodSpaceCommitted++ },
            onCommitSpace = { spaceCommitted++ },
        )
        assertEquals(1, spaceCommitted)
        assertEquals(1, periodSpaceCommitted)
        assertFalse(stateMachine.lastCommitWasSpace)
    }

    @Test
    fun `double space when disabled commits two spaces`() {
        var spaceCommitted = 0
        var periodSpaceCommitted = 0

        stateMachine.onSpace(
            doubleSpaceEnabled = false,
            onCommitPeriodSpace = { periodSpaceCommitted++ },
            onCommitSpace = { spaceCommitted++ },
        )
        virtualTime += 300L
        stateMachine.onSpace(
            doubleSpaceEnabled = false,
            onCommitPeriodSpace = { periodSpaceCommitted++ },
            onCommitSpace = { spaceCommitted++ },
        )
        assertEquals(2, spaceCommitted)
        assertEquals(0, periodSpaceCommitted)
    }

    @Test
    fun `other action or character clears lastCommitWasSpace flag`() {
        var spaceCommitted = 0
        var periodSpaceCommitted = 0

        stateMachine.onSpace(
            doubleSpaceEnabled = true,
            onCommitPeriodSpace = { periodSpaceCommitted++ },
            onCommitSpace = { spaceCommitted++ },
        )
        assertTrue(stateMachine.lastCommitWasSpace)

        stateMachine.onOtherAction()
        assertFalse(stateMachine.lastCommitWasSpace)

        virtualTime += 200L
        stateMachine.onSpace(
            doubleSpaceEnabled = true,
            onCommitPeriodSpace = { periodSpaceCommitted++ },
            onCommitSpace = { spaceCommitted++ },
        )
        assertEquals(2, spaceCommitted)
        assertEquals(0, periodSpaceCommitted)
    }

    @Test
    fun `evaluateAutoCaps enables ONCE when caps provider returns non-zero`() {
        val capsProvider = CursorCapsProvider { KeyboardTypingStateMachine.CAP_MODE_SENTENCES }
        val context = KeyboardInputContext()

        stateMachine.evaluateAutoCaps(
            capsProvider = capsProvider,
            inputContext = context,
            autoCapEnabled = true,
        )
        assertEquals(ShiftState.ONCE, stateMachine.shiftState)
    }

    @Test
    fun `evaluateAutoCaps skips in password, email, and uri fields`() {
        val capsProvider = CursorCapsProvider { KeyboardTypingStateMachine.CAP_MODE_SENTENCES }

        stateMachine.evaluateAutoCaps(
            capsProvider = capsProvider,
            inputContext = KeyboardInputContext(isPasswordField = true),
            autoCapEnabled = true,
        )
        assertEquals(ShiftState.OFF, stateMachine.shiftState)

        stateMachine.evaluateAutoCaps(
            capsProvider = capsProvider,
            inputContext = KeyboardInputContext(isEmailField = true),
            autoCapEnabled = true,
        )
        assertEquals(ShiftState.OFF, stateMachine.shiftState)

        stateMachine.evaluateAutoCaps(
            capsProvider = capsProvider,
            inputContext = KeyboardInputContext(isUriField = true),
            autoCapEnabled = true,
        )
        assertEquals(ShiftState.OFF, stateMachine.shiftState)
    }

    @Test
    fun `evaluateAutoCaps preserves CAPS_LOCK`() {
        stateMachine.onShiftTapped()
        virtualTime += 100L
        stateMachine.onShiftTapped()
        assertEquals(ShiftState.CAPS_LOCK, stateMachine.shiftState)

        val capsProvider = CursorCapsProvider { 0 }
        stateMachine.evaluateAutoCaps(
            capsProvider = capsProvider,
            inputContext = KeyboardInputContext(),
            autoCapEnabled = true,
        )
        assertEquals(ShiftState.CAPS_LOCK, stateMachine.shiftState)
    }

    @Test
    fun `resetSession resets all flags to default`() {
        stateMachine.onShiftTapped()
        stateMachine.onLayerSwitchTapped("?123")
        stateMachine.onSpace(
            doubleSpaceEnabled = true,
            onCommitPeriodSpace = {},
            onCommitSpace = {},
        )

        stateMachine.resetSession()
        assertEquals(ShiftState.OFF, stateMachine.shiftState)
        assertEquals(LayerState.LETTERS, stateMachine.layerState)
        assertFalse(stateMachine.lastCommitWasSpace)
    }
}


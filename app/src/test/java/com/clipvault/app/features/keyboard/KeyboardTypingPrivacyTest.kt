package com.clipvault.app.features.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Modifier

/**
 * Strict Privacy Verification for the QWERTY Typing Layer.
 */
class KeyboardTypingPrivacyTest {

    @Test
    fun `typing state machine contains zero text buffering fields`() {
        val fields = KeyboardTypingStateMachine::class.java.declaredFields
        for (field in fields) {
            if (Modifier.isStatic(field.modifiers)) continue
            val type = field.type
            assertFalse(
                "KeyboardTypingStateMachine must never buffer text! Found field ${field.name} of type $type",
                type == String::class.java ||
                    type == StringBuilder::class.java ||
                    type == StringBuffer::class.java ||
                    type == CharArray::class.java ||
                    Collection::class.java.isAssignableFrom(type),
            )
        }
    }

    @Test
    fun `auto capitalization uses bitmask flags only and skips in password fields`() {
        var capsModeCallCount = 0
        val trackingProvider = CursorCapsProvider { _ ->
            capsModeCallCount++
            KeyboardTypingStateMachine.CAP_MODE_SENTENCES
        }

        val stateMachine = KeyboardTypingStateMachine()

        stateMachine.evaluateAutoCaps(
            capsProvider = trackingProvider,
            inputContext = KeyboardInputContext(isPasswordField = false),
            autoCapEnabled = true,
        )
        assertEquals(1, capsModeCallCount)
        assertEquals(ShiftState.ONCE, stateMachine.shiftState)

        capsModeCallCount = 0
        stateMachine.resetSession()
        stateMachine.evaluateAutoCaps(
            capsProvider = trackingProvider,
            inputContext = KeyboardInputContext(isPasswordField = true),
            autoCapEnabled = true,
        )
        assertEquals(0, capsModeCallCount)
        assertEquals(ShiftState.OFF, stateMachine.shiftState)
    }

    @Test
    fun `auto capitalization is completely bypassed when autoCapEnabled is false`() {
        var capsModeCallCount = 0
        val trackingProvider = CursorCapsProvider { _ ->
            capsModeCallCount++
            KeyboardTypingStateMachine.CAP_MODE_SENTENCES
        }

        val stateMachine = KeyboardTypingStateMachine()
        stateMachine.evaluateAutoCaps(
            capsProvider = trackingProvider,
            inputContext = KeyboardInputContext(),
            autoCapEnabled = false,
        )
        assertEquals(0, capsModeCallCount)
        assertEquals(ShiftState.OFF, stateMachine.shiftState)
    }

    @Test
    fun `double space tracking stores zero character content`() {
        val stateMachine = KeyboardTypingStateMachine()
        var periodSpaceTriggered = false
        var normalSpaceTriggered = false

        stateMachine.onSpace(
            doubleSpaceEnabled = true,
            onCommitPeriodSpace = { periodSpaceTriggered = true },
            onCommitSpace = { normalSpaceTriggered = true },
        )
        assertTrue(normalSpaceTriggered)
        assertFalse(periodSpaceTriggered)
        assertTrue(stateMachine.lastCommitWasSpace)

        stateMachine.onOtherAction()
        assertFalse(stateMachine.lastCommitWasSpace)
    }
}


package com.clipvault.app.features.keyboard

import android.os.Bundle
import android.os.Handler
import android.view.KeyEvent
import android.view.inputmethod.CompletionInfo
import android.view.inputmethod.CorrectionInfo
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedText
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputContentInfo
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class InputActionsTest {

    private lateinit var fakeConnection: FakeTestInputConnection
    private val dispatchedKeyEvents = mutableListOf<Pair<Int, Int>>()
    private lateinit var inputActions: DefaultInputActions

    @Before
    fun setUp() {
        dispatchedKeyEvents.clear()
        fakeConnection = FakeTestInputConnection()
        inputActions = DefaultInputActions(
            inputConnectionProvider = { fakeConnection },
            keyEventSender = { action, code -> dispatchedKeyEvents.add(Pair(action, code)) },
        )
    }

    @Test
    fun commitText_commitsToInputConnection() {
        inputActions.commitText("Hello ClipVault")
        assertEquals(listOf("Hello ClipVault"), fakeConnection.committedTexts)
    }

    @Test
    fun deleteBackward_callsDeleteSurroundingText() {
        fakeConnection.deleteSurroundingTextResult = true
        inputActions.deleteBackward()
        assertEquals(1, fakeConnection.deleteSurroundingCount)
        assertEquals(0, dispatchedKeyEvents.size)
    }

    @Test
    fun deleteBackward_fallsBackToKeyEventWhenDeleteSurroundingFails() {
        fakeConnection.deleteSurroundingTextResult = false
        inputActions.deleteBackward()
        assertEquals(2, dispatchedKeyEvents.size)
        assertEquals(Pair(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL), dispatchedKeyEvents[0])
        assertEquals(Pair(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL), dispatchedKeyEvents[1])
    }

    @Test
    fun sendEnter_withImeAction_performsEditorAction() {
        inputActions.sendEnter(EditorInfo.IME_ACTION_SEARCH)
        assertEquals(EditorInfo.IME_ACTION_SEARCH, fakeConnection.performedEditorAction)
        assertEquals(0, dispatchedKeyEvents.size)
    }

    @Test
    fun sendEnter_withoutValidImeAction_sendsEnterKeyEvents() {
        inputActions.sendEnter(EditorInfo.IME_ACTION_NONE)
        assertEquals(2, dispatchedKeyEvents.size)
        assertEquals(Pair(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER), dispatchedKeyEvents[0])
        assertEquals(Pair(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER), dispatchedKeyEvents[1])
    }

    @Test
    fun sendSpace_commitsSpaceCharacter() {
        inputActions.sendSpace()
        assertEquals(listOf(" "), fakeConnection.committedTexts)
    }
}

class FakeTestInputConnection : InputConnection {
    val committedTexts = mutableListOf<String>()
    var deleteSurroundingCount = 0
    var deleteSurroundingTextResult = true
    val keyEvents = mutableListOf<KeyEvent>()
    var performedEditorAction: Int? = null

    override fun getTextBeforeCursor(n: Int, flags: Int): CharSequence? = null
    override fun getTextAfterCursor(n: Int, flags: Int): CharSequence? = null
    override fun getSelectedText(flags: Int): CharSequence? = null
    override fun getCursorCapsMode(reqModes: Int): Int = 0
    override fun getExtractedText(request: ExtractedTextRequest?, flags: Int): ExtractedText? = null
    override fun deleteSurroundingTextInCodePoints(beforeLength: Int, afterLength: Int): Boolean = true
    override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean = true
    override fun setComposingRegion(start: Int, end: Int): Boolean = true
    override fun finishComposingText(): Boolean = true
    override fun setSelection(start: Int, end: Int): Boolean = true
    override fun performContextMenuAction(id: Int): Boolean = true
    override fun beginBatchEdit(): Boolean = true
    override fun endBatchEdit(): Boolean = true
    override fun clearMetaKeyStates(states: Int): Boolean = true
    override fun reportFullscreenMode(enabled: Boolean): Boolean = true
    override fun performPrivateCommand(action: String?, data: Bundle?): Boolean = true
    override fun requestCursorUpdates(cursorUpdateMode: Int): Boolean = true
    override fun getHandler(): Handler? = null
    override fun closeConnection() {
        // no-op for tests
    }
    override fun commitContent(inputContentInfo: InputContentInfo, flags: Int, opts: Bundle?): Boolean = true

    override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
        if (text != null) committedTexts.add(text.toString())
        return true
    }

    override fun commitCompletion(text: CompletionInfo?): Boolean = true
    override fun commitCorrection(correctionInfo: CorrectionInfo?): Boolean = true

    override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
        deleteSurroundingCount++
        return deleteSurroundingTextResult
    }

    override fun sendKeyEvent(event: KeyEvent?): Boolean {
        if (event != null) keyEvents.add(event)
        return true
    }

    override fun performEditorAction(editorAction: Int): Boolean {
        performedEditorAction = editorAction
        return true
    }
}


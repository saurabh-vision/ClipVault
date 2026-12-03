package com.clipvault.app.features.keyboard

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import app.cash.turbine.test
import com.clipvault.app.MainDispatcherRule
import com.clipvault.app.core.util.FakeTimeProvider
import com.clipvault.app.data.local.FakeClipDao
import com.clipvault.app.data.local.FakeKeyboardPreferences
import com.clipvault.app.data.local.FakeRetentionPreferences
import com.clipvault.app.data.local.dao.FakeTemplateDao
import com.clipvault.app.features.clips.DefaultClipClassifier
import com.clipvault.app.features.clips.DefaultClipRepository
import com.clipvault.app.features.templates.DefaultTemplateRepository
import com.clipvault.app.features.templates.Template
import com.clipvault.app.features.templates.UseTemplateActivity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class KeyboardTemplatesTest {

    private val testDispatcher = StandardTestDispatcher()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(testDispatcher)

    private lateinit var clipRepository: DefaultClipRepository
    private lateinit var keyboardPreferences: FakeKeyboardPreferences
    private lateinit var retentionPreferences: FakeRetentionPreferences
    private lateinit var stateHolder: KeyboardStateHolder
    private lateinit var templateDao: FakeTemplateDao
    private lateinit var templateRepository: DefaultTemplateRepository
    private lateinit var timeProvider: FakeTimeProvider
    private lateinit var viewModel: KeyboardViewModel

    private class TestContext : ContextWrapper(null) {
        var startedIntent: Intent? = null

        override fun startActivity(intent: Intent?) {
            startedIntent = intent
        }

        override fun getPackageName(): String = "com.clipvault.app"
    }

    @Before
    fun setUp() {
        timeProvider = FakeTimeProvider()
        val clipDao = FakeClipDao()
        retentionPreferences = FakeRetentionPreferences()
        clipRepository = DefaultClipRepository(
            clipDao = clipDao,
            classifier = DefaultClipClassifier(),
            timeProvider = timeProvider,
            retentionPreferences = retentionPreferences,
            ioDispatcher = testDispatcher,
        )
        keyboardPreferences = FakeKeyboardPreferences()
        stateHolder = KeyboardStateHolder()
        templateDao = FakeTemplateDao()
        templateRepository = DefaultTemplateRepository(templateDao, timeProvider)

        viewModel = KeyboardViewModel(
            clipRepository = clipRepository,
            keyboardPreferences = keyboardPreferences,
            keyboardStateHolder = stateHolder,
            timeProvider = timeProvider,
            templateRepository = templateRepository,
        )
    }

    @Test
    fun onTemplateClicked_simpleTemplateWithCursor_commitsBeforeAndAfter() {
        runTest(testDispatcher) {
        val template = Template(
            id = 1L,
            title = "Simple Greeting",
            body = "Hello {Cursor}there",
            createdAt = 1000L,
            updatedAt = 1000L,
        )
        val context = TestContext()

        val committed = mutableListOf<Pair<String, Int>>()
        viewModel.onTemplateClicked(template, context) { text, cursor ->
            committed.add(text to cursor)
        }

        assertEquals(2, committed.size)
        assertEquals("Hello " to 1, committed[0])
        assertEquals("there" to 0, committed[1])
    }
    }

    @Test
    fun onTemplateClicked_choiceOnlyTemplate_setsChoiceState() {
        runTest(testDispatcher) {
        val template = Template(
            id = 2L,
            title = "Status Update",
            body = "Status: {Status:Available|Busy|Away}",
            createdAt = 1000L,
            updatedAt = 1000L,
        )
        val context = TestContext()

        viewModel.uiState.test {
            awaitItem() // initial

            viewModel.onTemplateClicked(template, context) { _, _ -> }
            val item1 = awaitItem()
            assertEquals(template, item1.selectedTemplateForChoice)
            assertEquals("Available", item1.selectedChoiceValues["Status"])

            viewModel.onChoiceOptionSelected("Status", "Busy")
            val item2 = awaitItem()
            assertEquals("Busy", item2.selectedChoiceValues["Status"])

            val committed = mutableListOf<Pair<String, Int>>()
            viewModel.onCommitChoiceTemplate { text, cursor ->
                committed.add(text to cursor)
            }

            assertEquals(1, committed.size)
            assertEquals("Status: Busy" to 1, committed[0])
            val item3 = awaitItem()
            assertNull(item3.selectedTemplateForChoice)
        }
    }
    }

    @Test
    fun onTemplateClicked_withTextVariables_opensInlineTemplateFormAndCommits() {
        runTest(testDispatcher) {
        val template = Template(
            id = 42L,
            title = "Template with Text",
            body = "Hello {Name}",
            createdAt = 1000L,
            updatedAt = 1000L,
        )
        val context = TestContext()

        viewModel.uiState.test {
            awaitItem()
            viewModel.onTemplateClicked(template, context) { _, _ -> }
            testDispatcher.scheduler.advanceUntilIdle()

            val formState = expectMostRecentItem()
            assertNotNull(formState.templateForm)
            assertEquals("Name", formState.templateForm?.currentVariable?.name)

            viewModel.onCharacterTyped("A") {}
            viewModel.onCharacterTyped("s") {}
            viewModel.onCharacterTyped("h") {}
            viewModel.onCharacterTyped("a") {}

            val committed = mutableListOf<Pair<String, Int>>()
            viewModel.onTemplateFormNextOrInsert { text, cursor ->
                committed.add(text to cursor)
            }
            testDispatcher.scheduler.advanceUntilIdle()

            assertEquals(listOf("Hello Asha" to 1), committed)
            assertNull(expectMostRecentItem().templateForm)
            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun onTemplateClicked_passwordField_ignoredForSecurity() {
        runTest(testDispatcher) {
        stateHolder.updateContext(KeyboardInputContext(isPasswordField = true))

        val template = Template(
            id = 3L,
            title = "Any template",
            body = "Any body",
            createdAt = 1000L,
            updatedAt = 1000L,
        )
        val context = TestContext()

        var committed = false
        viewModel.onTemplateClicked(template, context) { _, _ ->
            committed = true
        }

        assertEquals(false, committed)
        assertNull(viewModel.uiState.value.selectedTemplateForChoice)
    }
    }
}

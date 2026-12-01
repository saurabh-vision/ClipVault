package com.clipvault.app.features.rules

import app.cash.turbine.test
import com.clipvault.app.MainDispatcherRule
import com.clipvault.app.data.local.FakeCapturePreferences
import com.clipvault.app.data.local.entity.ClipSource
import com.clipvault.app.data.local.entity.ClipType
import com.clipvault.app.features.clips.DefaultClipClassifier
import com.clipvault.app.features.folders.FakeFolderRepository
import com.clipvault.app.features.folders.FolderScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RulesViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(testDispatcher)

    private lateinit var capturePreferences: FakeCapturePreferences
    private lateinit var folderRepository: FakeFolderRepository
    private lateinit var fakePackageSource: FakePackageSource
    private lateinit var viewModel: RulesViewModel

    @Before
    fun setUp() {
        capturePreferences = FakeCapturePreferences()
        folderRepository = FakeFolderRepository()
        fakePackageSource = FakePackageSource()
        viewModel = RulesViewModel(
            capturePreferences = capturePreferences,
            folderRepository = folderRepository,
            classifier = DefaultClipClassifier(),
            packageSource = fakePackageSource,
        )
    }

    @Test
    fun init_doesNotEagerlyQueryPackageSource_loadsLazilyOnDemand() {
        runTest(testDispatcher) {
        advanceUntilIdle()
        assertEquals(0, fakePackageSource.queryCount)

        viewModel.loadInstalledAppsIfNeeded()
        advanceUntilIdle()
        assertEquals(1, fakePackageSource.queryCount)

        viewModel.loadInstalledAppsIfNeeded()
        advanceUntilIdle()
        assertEquals(1, fakePackageSource.queryCount)
    }
    }

    @Test
    fun crudReorderDeleteUndo_andEdit20thRuleAtLimit() {
        runTest(testDispatcher) {
        viewModel.uiState.test {
            awaitItem()
            val maxRules = (1..RuleValidation.MAX_RULES).map { idx ->
                ClipRule(
                    id = "id-$idx",
                    name = "Rule $idx",
                    conditions = listOf(RuleCondition.TypeIs(setOf(ClipType.TEXT))),
                    actions = listOf(RuleAction.MarkSensitive),
                )
            }
            capturePreferences.setRules(maxRules)
            advanceUntilIdle()
            val atLimit = expectMostRecentItem()
            assertTrue(atLimit.isLimitReached)

            // Cannot open new rule creation at limit
            viewModel.openCreateRule()
            advanceUntilIdle()
            assertFalse(viewModel.uiState.value.isEditorOpen)

            // Editing an existing 20th rule IS allowed
            val twentieth = maxRules.last()
            viewModel.openEditRule(twentieth)
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.isEditorOpen)
            viewModel.saveRule(twentieth.copy(name = "Renamed 20"))
            advanceUntilIdle()
            val afterRename = expectMostRecentItem()
            assertFalse(afterRename.isEditorOpen)
            assertEquals("Renamed 20", afterRename.rules.last().name)

            // Reorder moves rule up and down
            viewModel.moveRuleUp("id-20")
            advanceUntilIdle()
            val movedUp = expectMostRecentItem()
            assertEquals("id-20", movedUp.rules[18].id)

            viewModel.moveRuleDown("id-20")
            advanceUntilIdle()
            val movedDown = expectMostRecentItem()
            assertEquals("id-20", movedDown.rules[19].id)

            // Delete & undo
            viewModel.deleteRule("id-1")
            advanceUntilIdle()
            val afterDelete = expectMostRecentItem()
            assertEquals(19, afterDelete.rules.size)

            viewModel.undoDeleteRule()
            advanceUntilIdle()
            val afterUndo = expectMostRecentItem()
            assertEquals(20, afterUndo.rules.size)
            assertEquals("id-1", afterUndo.rules.first().id)

            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun missingFolderRuleId_flagged_andCorruptedJsonPreservedUntilReset() {
        runTest(testDispatcher) {
        val folder = folderRepository.createFolder(FolderScope.CLIPS, "Temp", "folder", "#1E88E5").getOrThrow()
        val rule = ClipRule(
            id = "folder-rule",
            name = "Move to Temp",
            conditions = listOf(RuleCondition.TypeIs(setOf(ClipType.TEXT))),
            actions = listOf(RuleAction.MoveToFolder(folder.id)),
        )
        capturePreferences.setRules(listOf(rule))
        advanceUntilIdle()
        folderRepository.deleteFolder(folder.id)

        viewModel.uiState.test {
            awaitItem()
            advanceUntilIdle()
            val state = expectMostRecentItem()
            assertTrue("folder-rule" in state.missingFolderRuleIds)

            capturePreferences.writeRawRulesJsonForTest("{corrupted")
            advanceUntilIdle()
            val corrupted = expectMostRecentItem()
            assertTrue(corrupted.rulesParseError)
            assertEquals("{corrupted", capturePreferences.readRawRulesJson())

            viewModel.resetCorruptedRules()
            advanceUntilIdle()
            val resetState = expectMostRecentItem()
            assertFalse(resetState.rulesParseError)
            assertTrue(resetState.rules.isEmpty())

            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun applyFinancePreset_createsFolderOnlyWhenTappedAndReusesExisting() {
        runTest(testDispatcher) {
        assertTrue(folderRepository.observeFolders(FolderScope.CLIPS).first().isEmpty())

        viewModel.applyPreset(RulePreset.FINANCE_UPI_IFSC)
        advanceUntilIdle()

        val foldersAfterFirst = folderRepository.observeFolders(FolderScope.CLIPS).first()
        assertEquals(1, foldersAfterFirst.size)
        assertEquals("Finance", foldersAfterFirst.first().name)

        viewModel.applyPreset(RulePreset.FINANCE_UPI_IFSC)
        advanceUntilIdle()
        val foldersAfterSecond = folderRepository.observeFolders(FolderScope.CLIPS).first()
        assertEquals(1, foldersAfterSecond.size)
    }
    }

    @Test
    fun ephemeralTestSample_evaluatesLiveAndClearsCleanly() {
        runTest(testDispatcher) {
        viewModel.applyPreset(RulePreset.SKIP_RESET_LINKS)
        advanceUntilIdle()

        viewModel.uiState.test {
            awaitItem()
            viewModel.onTestSampleTextChanged("https://example.com/reset-password")
            viewModel.onTestSourceChanged(ClipSource.KEYBOARD)
            advanceUntilIdle()
            val keyboardResult = expectMostRecentItem().testResult
            assertNotNull(keyboardResult)
            assertTrue(keyboardResult?.outcome?.dontSave == true)

            viewModel.onTestSourceChanged(ClipSource.SHARE)
            advanceUntilIdle()
            val shareResult = expectMostRecentItem().testResult
            assertTrue(shareResult?.outcome?.dontSaveOverridden == true)
            assertFalse(shareResult?.outcome?.dontSave == true)

            viewModel.clearTestSample()
            advanceUntilIdle()
            val cleared = expectMostRecentItem()
            assertEquals("", cleared.testSampleText)
            assertNull(cleared.testResult)

            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    private class FakePackageSource : PackageSource {
        var queryCount = 0
        override val selfPackageName: String = "com.clipvault.app"
        override suspend fun getInstalledLauncherApps(): List<InstalledAppInfo> {
            queryCount++
            return listOf(
                InstalledAppInfo("com.x8bit.bitwarden", "Bitwarden"),
                InstalledAppInfo("com.phonepe.app", "PhonePe"),
            )
        }
    }
}


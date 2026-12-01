package com.clipvault.app.features.settings

import android.content.ContextWrapper
import app.cash.turbine.test
import com.clipvault.app.MainDispatcherRule
import com.clipvault.app.features.clips.DefaultClipClassifier
import com.clipvault.app.core.util.FakeTimeProvider
import com.clipvault.app.data.local.FakeCapturePreferences
import com.clipvault.app.data.local.FakeHealthPreferences
import com.clipvault.app.features.health.OldPasswordThreshold
import com.clipvault.app.features.keyboard.FakeKeyboardStatusChecker
import com.clipvault.app.data.local.FakeClipDao
import com.clipvault.app.data.local.FakeKeyboardPreferences
import com.clipvault.app.data.local.FakeRetentionPreferences
import com.clipvault.app.data.local.HistoryRetention
import com.clipvault.app.data.local.KeyboardMode
import com.clipvault.app.data.local.SensitiveHandling
import com.clipvault.app.data.local.TrashRetention
import com.clipvault.app.data.local.entity.ClipEntity
import com.clipvault.app.data.local.entity.ClipSource
import com.clipvault.app.data.local.entity.ClipType
import com.clipvault.app.security.FakeBiometricAuthenticator
import com.clipvault.app.security.DefaultKeyDerivation
import com.clipvault.app.security.FakeKeystoreProvider
import com.clipvault.app.security.JcaAesGcmCipher
import com.clipvault.app.security.KeyDerivation
import com.clipvault.app.security.PassphraseAttemptLimiter
import com.clipvault.app.security.VaultKeyManager
import com.clipvault.app.security.LockManager
import com.clipvault.app.data.local.AutoLockTimeout
import com.clipvault.app.data.local.FakeSecurityPreferences
import com.clipvault.app.data.local.FakeToolsPreferences
import com.clipvault.app.data.local.FakeBackupPreferences
import com.clipvault.app.data.local.dao.FakeVaultDao
import com.clipvault.app.features.clips.DefaultClipRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.security.SecureRandom

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(testDispatcher)

    private lateinit var fakeDao: FakeClipDao
    private lateinit var fakePreferences: FakeRetentionPreferences
    private lateinit var fakeKeyboardPreferences: FakeKeyboardPreferences
    private lateinit var fakeCapturePreferences: FakeCapturePreferences
    private lateinit var fakeKeyboardStatusChecker: FakeKeyboardStatusChecker
    private lateinit var timeProvider: FakeTimeProvider
    private lateinit var repository: DefaultClipRepository
    private lateinit var viewModel: SettingsViewModel
    private lateinit var tempDir: File

    private val dayMillis = 86_400_000L
    private val baseNow = 1_000_000_000L

    @Before
    fun setUp() {
        fakeDao = FakeClipDao()
        fakePreferences = FakeRetentionPreferences()
        fakeKeyboardPreferences = FakeKeyboardPreferences()
        fakeCapturePreferences = FakeCapturePreferences()
        fakeKeyboardStatusChecker = FakeKeyboardStatusChecker(enabled = false, selected = false)
        timeProvider = FakeTimeProvider(baseNow)
        repository = DefaultClipRepository(
            clipDao = fakeDao,
            classifier = DefaultClipClassifier(),
            timeProvider = timeProvider,
            retentionPreferences = fakePreferences,
            ioDispatcher = testDispatcher,
        )

        tempDir = Files.createTempDirectory("settings_test_db").toFile()
        val dummyContext = object : ContextWrapper(null) {
            override fun getDatabasePath(name: String?): File {
                return File(tempDir, name ?: "test.db")
            }
        }

        val fakeSecurityPreferences = FakeSecurityPreferences()
        val fakeHealthPreferences = FakeHealthPreferences()
        val fakeBackupPreferences = FakeBackupPreferences()
        val fakeVaultDao = FakeVaultDao()
        val fakeKeystore = FakeKeystoreProvider()
        val fakeBiometric = FakeBiometricAuthenticator()
        val vaultKeyManager = VaultKeyManager(
            storageDir = tempDir,
            keystoreProvider = fakeKeystore,
            aesGcmCipher = JcaAesGcmCipher(),
            keyDerivation = DefaultKeyDerivation(),
            attemptLimiter = PassphraseAttemptLimiter(tempDir, timeProvider),
            secureRandom = SecureRandom(),
        )
        val lockManager = LockManager(
            vaultKeyManager = vaultKeyManager,
            securityPreferences = fakeSecurityPreferences,
            timeProvider = timeProvider,
            scope = TestScope(testDispatcher),
            ioDispatcher = testDispatcher,
        )

        viewModel = SettingsViewModel(
            retentionPreferences = fakePreferences,
            keyboardPreferences = fakeKeyboardPreferences,
            keyboardStatusChecker = fakeKeyboardStatusChecker,
            clipRepository = repository,
            timeProvider = timeProvider,
            capturePreferences = fakeCapturePreferences,
            securityPreferences = fakeSecurityPreferences,
            lockManager = lockManager,
            vaultKeyManager = vaultKeyManager,
            biometricAuthenticator = fakeBiometric,
            healthPreferences = fakeHealthPreferences,
            backupPreferences = fakeBackupPreferences,
            vaultDao = fakeVaultDao,
            toolsPreferences = FakeToolsPreferences(),
            context = dummyContext,
            ioDispatcher = testDispatcher,
        )
    }

    @Test
    fun retentionSettings_emitsDefaultsAndUpdates() {
        runTest(testDispatcher) {
        viewModel.retentionSettings.test {
            val initial = awaitItem()
            assertEquals(TrashRetention.DAYS_30, initial.trashRetention)
            assertEquals(HistoryRetention.FOREVER, initial.historyRetention)

            viewModel.setTrashRetention(TrashRetention.DAYS_90)
            val updated = awaitItem()
            assertEquals(TrashRetention.DAYS_90, updated.trashRetention)

            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun requestHistoryRetentionChange_triggersPreview_whenOldActiveClipsExist() {
        runTest(testDispatcher) {
        // Create an old active clip
        fakeDao.insert(
            ClipEntity(
                id = 0,
                content = "Old Clip",
                contentHash = "hash1",
                type = ClipType.TEXT,
                source = ClipSource.MANUAL,
                createdAt = baseNow - (40 * dayMillis),
                updatedAt = baseNow - (40 * dayMillis),
            ),
        )

        viewModel.historyPreview.test {
            assertNull(awaitItem())

            // Request 30-day retention -> triggers preview because 1 clip is > 30 days old
            viewModel.requestHistoryRetentionChange(HistoryRetention.DAYS_30)
            testScheduler.advanceUntilIdle()
            val preview = awaitItem()
            assertNotNull(preview)
            assertEquals(HistoryRetention.DAYS_30, preview?.retention)
            assertEquals(1, preview?.affectedCount)

            // Confirming applies the retention and dismisses preview
            viewModel.confirmHistoryRetentionChange(HistoryRetention.DAYS_30)
            testScheduler.advanceUntilIdle()
            assertNull(awaitItem())

            cancelAndIgnoreRemainingEvents()
        }

        testScheduler.advanceUntilIdle()
        assertEquals(HistoryRetention.DAYS_30, fakePreferences.retentionSettingsFlow.first().historyRetention)
    }
    }

    @Test
    fun runCleanupNow_runsMaintenanceAndEmitsResult() {
        runTest(testDispatcher) {
        // Insert expired OTP
        fakeDao.insert(
            ClipEntity(
                id = 0,
                content = "111222",
                contentHash = "otp1",
                type = ClipType.OTP,
                source = ClipSource.MANUAL,
                createdAt = baseNow,
                updatedAt = baseNow,
                expiresAt = baseNow - 1000L,
            ),
        )

        viewModel.cleanupResult.test {
            viewModel.runCleanupNow()
            testScheduler.advanceUntilIdle()
            val result = awaitItem()
            assertEquals(1, result.expiredDeleted)
            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun storageInfo_calculatesFileSizesAndCounts() {
        runTest(testDispatcher) {
        // Create simulated DB file
        val dbFile = File(tempDir, "clipvault.db")
        dbFile.writeBytes(ByteArray(2048)) // 2 KB

        fakeDao.insert(
            ClipEntity(
                id = 0,
                content = "Sample",
                contentHash = "sample",
                type = ClipType.TEXT,
                source = ClipSource.MANUAL,
                createdAt = baseNow,
                updatedAt = baseNow,
            ),
        )

        viewModel.storageInfo.test {
            testScheduler.advanceUntilIdle()
            val info = expectMostRecentItem()
            assertEquals(1, info.totalClips)
            assertEquals(1, info.activeClips)
            assertEquals(0, info.trashClips)
            assertEquals(2048L, info.dbSizeBytes)
            assertEquals("2.0 KB", info.formattedSize)

            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun keyboardStatus_reflectsCheckerState() {
        runTest(testDispatcher) {
        // Initial: not enabled
        assertEquals(KeyboardStatus.NOT_ENABLED, viewModel.keyboardStatus.value)

        // Enabled but not selected
        fakeKeyboardStatusChecker.enabled = true
        fakeKeyboardStatusChecker.selected = false
        viewModel.refreshKeyboardStatus()
        assertEquals(KeyboardStatus.ENABLED_NOT_SELECTED, viewModel.keyboardStatus.value)

        // Active
        fakeKeyboardStatusChecker.selected = true
        viewModel.refreshKeyboardStatus()
        assertEquals(KeyboardStatus.ACTIVE, viewModel.keyboardStatus.value)
    }
    }

    @Test
    fun keyboardSettings_updatesModeAndHaptics() {
        runTest(testDispatcher) {
        viewModel.keyboardSettings.test {
            val initial = awaitItem()
            assertEquals(KeyboardMode.FULL, initial.mode)
            assertEquals(true, initial.hapticsEnabled)

            viewModel.setKeyboardMode(KeyboardMode.CLIPS_ONLY)
            val updatedMode = awaitItem()
            assertEquals(KeyboardMode.CLIPS_ONLY, updatedMode.mode)

            viewModel.setKeyboardHaptics(false)
            val updatedHaptics = awaitItem()
            assertEquals(false, updatedHaptics.hapticsEnabled)

            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun keyboardActions_triggerCheckerMethods() {
        val intent = viewModel.createKeyboardSettingsIntent()
        assertNotNull(intent)
        assertEquals(true, fakeKeyboardStatusChecker.settingsIntentCreated)

        viewModel.showKeyboardPicker()
        assertEquals(true, fakeKeyboardStatusChecker.pickerShown)
    }

    @Test
    fun captureSettings_emitsDefaultsAndUpdates() {
        runTest(testDispatcher) {
        viewModel.captureSettings.test {
            val initial = awaitItem()
            assertTrue(initial.autoCaptureEnabled)
            assertNull(initial.pauseCaptureUntil)
            assertFalse(initial.saveSystemSensitive)
            assertTrue(initial.skipIncognitoFields)
            assertEquals(SensitiveHandling.SAVE_MASKED, initial.sensitiveHandling)
            assertTrue(initial.showSavedIndicator)

            viewModel.setAutoCaptureEnabled(false)
            val updatedAuto = awaitItem()
            assertFalse(updatedAuto.autoCaptureEnabled)

            viewModel.pauseCaptureFor(15 * 60 * 1000L)
            val updatedPause = awaitItem()
            assertEquals(baseNow + 15 * 60 * 1000L, updatedPause.pauseCaptureUntil)

            viewModel.resumeCapture()
            val resumed = awaitItem()
            assertNull(resumed.pauseCaptureUntil)

            viewModel.setSaveSystemSensitive(true)
            val updatedSysSens = awaitItem()
            assertTrue(updatedSysSens.saveSystemSensitive)

            viewModel.setSkipIncognitoFields(false)
            val updatedIncognito = awaitItem()
            assertFalse(updatedIncognito.skipIncognitoFields)

            viewModel.setSensitiveHandling(SensitiveHandling.DONT_SAVE)
            val updatedHandling = awaitItem()
            assertEquals(SensitiveHandling.DONT_SAVE, updatedHandling.sensitiveHandling)

            viewModel.setShowSavedIndicator(false)
            val updatedIndicator = awaitItem()
            assertFalse(updatedIndicator.showSavedIndicator)

            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun captureSettings_pauseIndefinitely() {
        runTest(testDispatcher) {
        viewModel.captureSettings.test {
            awaitItem() // initial

            viewModel.pauseCaptureIndefinitely()
            val paused = awaitItem()
            assertEquals(Long.MAX_VALUE, paused.pauseCaptureUntil)

            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun vaultSecurity_updatesAutoLockTimeout() {
        runTest(testDispatcher) {
        viewModel.securitySettings.test {
            awaitItem() // initial

            viewModel.setAutoLockTimeout(AutoLockTimeout.MIN_15)
            val updated = awaitItem()
            assertEquals(AutoLockTimeout.MIN_15, updated.autoLockTimeout)

            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun vaultSecurity_updatesLockOnScreenOff() {
        runTest(testDispatcher) {
        viewModel.securitySettings.test {
            awaitItem() // initial

            viewModel.setLockOnScreenOff(false)
            val updated = awaitItem()
            assertFalse(updated.lockOnScreenOff)

            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun vaultSecurity_updatesBlockScreenshotsGlobally() {
        runTest(testDispatcher) {
        viewModel.securitySettings.test {
            awaitItem() // initial

            viewModel.setBlockScreenshotsGlobally(true)
            val updated = awaitItem()
            assertTrue(updated.blockScreenshotsGlobally)

            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun clipboardTools_updatesActionAndLinkSafetyToggles() {
        runTest(testDispatcher) {
        viewModel.toolsSettings.test {
            val initial = awaitItem()
            assertTrue(initial.showActionButton)
            assertFalse(initial.stripTrackingOnOpen)
            assertTrue(initial.warnLookalikeLinks)

            viewModel.setShowActionButton(false)
            val updatedShow = awaitItem()
            assertFalse(updatedShow.showActionButton)

            viewModel.setStripTrackingOnOpen(true)
            val updatedStrip = awaitItem()
            assertTrue(updatedStrip.stripTrackingOnOpen)

            viewModel.setWarnLookalikeLinks(false)
            val updatedWarn = awaitItem()
            assertFalse(updatedWarn.warnLookalikeLinks)

            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun vaultSecurity_updatesTotpDisplaySettings() {
        runTest(testDispatcher) {
        viewModel.securitySettings.test {
            val initial = awaitItem()
            assertFalse(initial.hideCodesUntilTapped)
            assertTrue(initial.groupCodeDigits)
            assertTrue(initial.showTimeWarning)

            viewModel.setHideCodesUntilTapped(true)
            assertTrue(awaitItem().hideCodesUntilTapped)

            viewModel.setGroupCodeDigits(false)
            assertFalse(awaitItem().groupCodeDigits)

            viewModel.setShowTimeWarning(false)
            assertFalse(awaitItem().showTimeWarning)

            cancelAndIgnoreRemainingEvents()
        }
    }
    }
}


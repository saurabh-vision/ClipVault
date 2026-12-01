package com.clipvault.app.features.rules

import com.clipvault.app.data.local.FakeCapturePreferences
import com.clipvault.app.data.local.entity.ClipSource
import com.clipvault.app.data.local.entity.ClipType
import com.clipvault.app.features.clips.ClassificationResult
import com.clipvault.app.features.clips.SensitivityHint
import com.clipvault.app.features.folders.FakeFolderRepository
import com.clipvault.app.features.folders.FolderScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RuleApplierTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var capturePreferences: FakeCapturePreferences
    private lateinit var folderRepository: FakeFolderRepository

    @Before
    fun setUp() {
        capturePreferences = FakeCapturePreferences()
        folderRepository = FakeFolderRepository()
    }

    @Test
    fun evaluate_respectsOtpExpiryPresetsAndNever() {
        runTest(testDispatcher) {
        val applierScope = CoroutineScope(SupervisorJob() + testDispatcher)
        try {
            val applier = RuleApplier(
                capturePreferences = capturePreferences,
                folderRepository = folderRepository,
                appScope = applierScope,
                ioDispatcher = testDispatcher,
            )
            val otpClass = ClassificationResult(
                type = ClipType.OTP,
                expiresInMillis = 10 * 60_000L,
            )

            capturePreferences.setOtpExpiry(OtpExpiry.MIN_5)
            advanceUntilIdle()
            val fiveMin = applier.evaluate(otpClass, "OTP 123456", ClipSource.KEYBOARD)
            assertEquals(5 * 60_000L, fiveMin.effectiveExpireDurationMillis)

            capturePreferences.setOtpExpiry(OtpExpiry.MIN_30)
            advanceUntilIdle()
            val thirtyMin = applier.evaluate(otpClass, "OTP 123456", ClipSource.KEYBOARD)
            assertEquals(30 * 60_000L, thirtyMin.effectiveExpireDurationMillis)

            capturePreferences.setOtpExpiry(OtpExpiry.MIN_60)
            advanceUntilIdle()
            val sixtyMin = applier.evaluate(otpClass, "OTP 123456", ClipSource.KEYBOARD)
            assertEquals(60 * 60_000L, sixtyMin.effectiveExpireDurationMillis)

            capturePreferences.setOtpExpiry(OtpExpiry.NEVER)
            advanceUntilIdle()
            assertNull(applier.evaluate(otpClass, "OTP 123456", ClipSource.KEYBOARD).effectiveExpireDurationMillis)
        } finally {
            applierScope.cancel()
        }
    }
    }

    @Test
    fun evaluate_ruleExpireAfterOverridesOtpPreference_andReactivelyRefreshes() {
        runTest(testDispatcher) {
        val applierScope = CoroutineScope(SupervisorJob() + testDispatcher)
        try {
            val folder = folderRepository.createFolder(FolderScope.CLIPS, "Finance", "wallet", "#43A047").getOrThrow()
            val applier = RuleApplier(
                capturePreferences = capturePreferences,
                folderRepository = folderRepository,
                appScope = applierScope,
                ioDispatcher = testDispatcher,
            )
            advanceUntilIdle()

            capturePreferences.setOtpExpiry(OtpExpiry.MIN_5)
            val rule = ClipRule(
                id = "otp-rule",
                name = "Extend bank OTP",
                conditions = listOf(RuleCondition.TypeIs(setOf(ClipType.OTP))),
                actions = listOf(
                    RuleAction.ExpireAfter(15 * 60_000L),
                    RuleAction.MarkSensitive,
                    RuleAction.MoveToFolder(folder.id),
                ),
            )
            capturePreferences.setRules(listOf(rule))
            advanceUntilIdle()

            val result = applier.evaluate(
                classification = ClassificationResult(type = ClipType.OTP, sensitivity = SensitivityHint.NONE),
                content = "OTP is 123456",
                source = ClipSource.KEYBOARD,
                isSensitiveOverride = null,
            )
            assertEquals(15 * 60_000L, result.effectiveExpireDurationMillis)
            assertTrue(result.effectiveSensitive)
            assertEquals(folder.id, result.outcome.folderId)

            // Delete folder reactively removes it from valid folder IDs without removing rule
            folderRepository.deleteFolder(folder.id)
            advanceUntilIdle()
            val afterDelete = applier.evaluate(
                classification = ClassificationResult(type = ClipType.OTP),
                content = "OTP is 123456",
                source = ClipSource.KEYBOARD,
            )
            assertNull(afterDelete.outcome.folderId)
            assertFalse(afterDelete.outcome.dontSave)
        } finally {
            applierScope.cancel()
        }
    }
    }
}

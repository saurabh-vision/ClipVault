package com.clipvault.app.features.settings

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClearAllDataUseCaseTest {

    @Test
    fun validator_acceptsExactAndCaseInsensitiveDeleteWithWhitespace() {
        assertTrue(ClearAllConfirmationValidator.isConfirmed("DELETE"))
        assertTrue(ClearAllConfirmationValidator.isConfirmed("  delete  "))
        assertTrue(ClearAllConfirmationValidator.isConfirmed("Delete"))
    }

    @Test
    fun validator_rejectsEmptyOrPartialOrExtraText() {
        assertFalse(ClearAllConfirmationValidator.isConfirmed(""))
        assertFalse(ClearAllConfirmationValidator.isConfirmed("   "))
        assertFalse(ClearAllConfirmationValidator.isConfirmed("DEL"))
        assertFalse(ClearAllConfirmationValidator.isConfirmed("DELETEX"))
    }

    @Test
    fun execute_callsAllWipeStepsInExactOrder() = runTest {
        val calls = mutableListOf<String>()
        val gateway = RecordingGateway(calls = calls)
        val useCase = ClearAllDataUseCase(gateway)

        val result = useCase.execute()

        assertTrue(result is ClearAllDataResult.Success)
        assertEquals(
            listOf(
                "database_and_keystore",
                "vault_lock_and_keys",
                "clipboard_clear_and_notifications",
                "workmanager_cancel",
                "preferences",
                "pre_restore_and_cache",
            ),
            calls,
        )
    }

    @Test
    fun execute_continuesRemainingStepsWhenOneStepFailsAndReportsFailure() = runTest {
        val calls = mutableListOf<String>()
        val boom = IllegalStateException("Keystore wipe failed")
        val gateway = RecordingGateway(
            calls = calls,
            throwOn = mapOf("vault_lock_and_keys" to boom),
        )
        val useCase = ClearAllDataUseCase(gateway)

        val result = useCase.execute()

        assertTrue(result is ClearAllDataResult.PartialFailure)
        val failure = result as ClearAllDataResult.PartialFailure
        assertEquals(boom, failure.error)
        assertEquals(listOf("vault_lock_and_keys"), failure.failedSteps)
        assertEquals(
            listOf(
                "database_and_keystore",
                "vault_lock_and_keys",
                "clipboard_clear_and_notifications",
                "workmanager_cancel",
                "preferences",
                "pre_restore_and_cache",
            ),
            calls,
        )
    }

    @Test
    fun execute_continuesRemainingStepsWhenWorkManagerCancelFails() = runTest {
        val calls = mutableListOf<String>()
        val boom = IllegalStateException("WorkManager cancel failed")
        val gateway = RecordingGateway(
            calls = calls,
            throwOn = mapOf("workmanager_cancel" to boom),
        )
        val useCase = ClearAllDataUseCase(gateway)

        val result = useCase.execute()

        assertTrue(result is ClearAllDataResult.PartialFailure)
        val failure = result as ClearAllDataResult.PartialFailure
        assertEquals(listOf("workmanager_cancel"), failure.failedSteps)
        assertEquals(6, calls.size)
        assertEquals("pre_restore_and_cache", calls.last())
    }

    @Test
    fun execute_reportsFailureWhenDatabaseResetReturnsFalseWithoutSkippingRemainingSteps() = runTest {
        val calls = mutableListOf<String>()
        val gateway = RecordingGateway(
            calls = calls,
            dbResetResult = false,
        )
        val useCase = ClearAllDataUseCase(gateway)

        val result = useCase.execute()

        assertTrue(result is ClearAllDataResult.PartialFailure)
        val failure = result as ClearAllDataResult.PartialFailure
        assertEquals(listOf("database_and_keystore"), failure.failedSteps)
        assertEquals(6, calls.size)
    }

    @Test(expected = CancellationException::class)
    fun execute_rethrowsCancellationException() = runTest {
        val gateway = RecordingGateway(
            calls = mutableListOf(),
            throwOn = mapOf("preferences" to CancellationException("cancelled")),
        )
        val useCase = ClearAllDataUseCase(gateway)
        useCase.execute()
    }

    private class RecordingGateway(
        private val calls: MutableList<String>,
        private val dbResetResult: Boolean = true,
        private val throwOn: Map<String, Throwable> = emptyMap(),
    ) : ClearAllWipeGateway {
        override suspend fun resetDatabaseAndKeystore(): Boolean {
            calls.add("database_and_keystore")
            throwOn["database_and_keystore"]?.let { throw it }
            return dbResetResult
        }

        override suspend fun lockVaultAndWipeKeys() {
            calls.add("vault_lock_and_keys")
            throwOn["vault_lock_and_keys"]?.let { throw it }
        }

        override suspend fun cancelScheduledClearAndNotifications() {
            calls.add("clipboard_clear_and_notifications")
            throwOn["clipboard_clear_and_notifications"]?.let { throw it }
        }

        override suspend fun cancelScheduledBackgroundWork() {
            calls.add("workmanager_cancel")
            throwOn["workmanager_cancel"]?.let { throw it }
        }

        override suspend fun clearPreferences() {
            calls.add("preferences")
            throwOn["preferences"]?.let { throw it }
        }

        override suspend fun deletePreRestoreAndCache() {
            calls.add("pre_restore_and_cache")
            throwOn["pre_restore_and_cache"]?.let { throw it }
        }
    }
}

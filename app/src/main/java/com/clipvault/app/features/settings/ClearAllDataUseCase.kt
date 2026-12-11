package com.clipvault.app.features.settings

import android.content.Context
import androidx.work.WorkManager
import com.clipvault.app.data.local.DatabaseProvider
import com.clipvault.app.data.local.OnboardingPreferences
import com.clipvault.app.data.local.SecurityPreferences
import com.clipvault.app.data.local.TemplatePreferences
import com.clipvault.app.di.IoDispatcher
import com.clipvault.app.features.backup.DefaultBackupService
import com.clipvault.app.features.clips.SecureClipboardClearer
import com.clipvault.app.features.quickaccess.CaptureNotificationHelper
import com.clipvault.app.security.LockManager
import com.clipvault.app.security.VaultKeyManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

/**
 * Pure validation helper for the destructive "Clear all data" confirmation prompt.
 */
object ClearAllConfirmationValidator {
    const val REQUIRED_WORD = "DELETE"

    /**
     * Returns true when [input] matches [expectedWord] after trimming surrounding whitespace.
     */
    fun isConfirmed(input: String, expectedWord: String = REQUIRED_WORD): Boolean =
        input.trim().equals(expectedWord.trim(), ignoreCase = true)
}

/**
 * Outcome of executing [ClearAllDataUseCase].
 */
sealed interface ClearAllDataResult {
    data object Success : ClearAllDataResult
    data class PartialFailure(
        val error: Throwable,
        val failedSteps: List<String>,
    ) : ClearAllDataResult
}

/**
 * Platform gateway decoupling [ClearAllDataUseCase] from Android framework and storage singletons.
 */
interface ClearAllWipeGateway {
    suspend fun resetDatabaseAndKeystore(): Boolean
    suspend fun lockVaultAndWipeKeys()
    suspend fun cancelScheduledClearAndNotifications()
    suspend fun cancelScheduledBackgroundWork()
    suspend fun clearPreferences()
    suspend fun deletePreRestoreAndCache()
}

/**
 * Executes a full local data wipe in deterministic order without skipping steps on partial failure.
 */
class ClearAllDataUseCase @Inject constructor(
    private val gateway: ClearAllWipeGateway,
) {
    /**
     * Runs every wipe step in order and reports any failure without aborting remaining steps.
     */
    suspend fun execute(): ClearAllDataResult {
        val failedSteps = mutableListOf<String>()
        var firstError: Throwable? = null

        suspend fun runStep(name: String, block: suspend () -> Unit) {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                failedSteps.add(name)
                if (firstError == null) firstError = t
            }
        }

        runStep("database_and_keystore") {
            val resetOk = gateway.resetDatabaseAndKeystore()
            if (!resetOk) {
                throw IllegalStateException("Database reset returned false")
            }
        }
        runStep("vault_lock_and_keys") {
            gateway.lockVaultAndWipeKeys()
        }
        runStep("clipboard_clear_and_notifications") {
            gateway.cancelScheduledClearAndNotifications()
        }
        runStep("workmanager_cancel") {
            gateway.cancelScheduledBackgroundWork()
        }
        runStep("preferences") {
            gateway.clearPreferences()
        }
        runStep("pre_restore_and_cache") {
            gateway.deletePreRestoreAndCache()
        }

        val err = firstError
        return if (err == null) {
            ClearAllDataResult.Success
        } else {
            ClearAllDataResult.PartialFailure(error = err, failedSteps = failedSteps.toList())
        }
    }
}

/**
 * Production [ClearAllWipeGateway] backed by ClipVault's storage, security, and DataStore services.
 */
@Singleton
class DefaultClearAllWipeGateway @Inject constructor(
    private val databaseProvider: DatabaseProvider,
    private val lockManager: LockManager,
    private val vaultKeyManager: VaultKeyManager,
    private val secureClipboardClearer: SecureClipboardClearer,
    private val captureNotificationHelper: CaptureNotificationHelper,
    private val onboardingPreferences: OnboardingPreferences,
    private val templatePreferences: TemplatePreferences,
    private val securityPreferences: SecurityPreferences,
    @param:ApplicationContext private val context: Context,
    @param:Named("preRestoreDir") private val preRestoreDir: File,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : ClearAllWipeGateway {

    override suspend fun resetDatabaseAndKeystore(): Boolean =
        databaseProvider.resetDatabase()

    override suspend fun lockVaultAndWipeKeys() {
        lockManager.lock()
        vaultKeyManager.wipeAllKeyMaterial()
        lockManager.refreshState()
    }

    override suspend fun cancelScheduledClearAndNotifications() {
        secureClipboardClearer.cancel()
        captureNotificationHelper.cancelOngoingNotification()
    }

    override suspend fun cancelScheduledBackgroundWork() {
        WorkManager.getInstance(context).cancelAllWork()
    }

    override suspend fun clearPreferences() {
        withContext(ioDispatcher) {
            val datastoreDir = File(context.filesDir, "datastore")
            datastoreDir.listFiles()?.forEach { file ->
                if (file.name.endsWith(".preferences_pb")) {
                    file.delete()
                }
            }
        }
        onboardingPreferences.setOnboardingCompleted(false)
        onboardingPreferences.setTileConfirmed(false)
        onboardingPreferences.setOemTipDismissed(false)
        templatePreferences.clearAllSavedValues()
        securityPreferences.clearPendingClear()
    }

    override suspend fun deletePreRestoreAndCache() {
        withContext(ioDispatcher) {
            val snapshot = File(preRestoreDir, DefaultBackupService.PRE_RESTORE_SNAPSHOT_FILE_NAME)
            if (snapshot.exists()) snapshot.delete()
            if (preRestoreDir.exists()) preRestoreDir.deleteRecursively()
            context.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
        }
    }
}

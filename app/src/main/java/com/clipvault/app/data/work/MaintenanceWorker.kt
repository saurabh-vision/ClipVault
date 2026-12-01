package com.clipvault.app.data.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.clipvault.app.data.local.DatabaseProvider
import com.clipvault.app.data.local.DatabaseState
import com.clipvault.app.data.local.RetentionPreferences
import com.clipvault.app.features.clips.ClipRepository
import com.clipvault.app.features.folders.FolderRepository
import com.clipvault.app.features.stats.StatsCounterType
import com.clipvault.app.features.stats.StatsCounters
import com.clipvault.app.features.vault.VaultRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/**
 * Background worker executing automated database cleanup and retention policies.
 *
 * Privacy rule:
 * This worker operates 100% offline. It never transmits data or logs clip or vault content;
 * only aggregate counts of deleted/moved records are processed internally.
 */
@HiltWorker
@Suppress("LongParameterList")
class MaintenanceWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val clipRepository: ClipRepository,
    private val databaseProvider: DatabaseProvider? = null,
    private val vaultRepository: VaultRepository? = null,
    private val retentionPreferences: RetentionPreferences? = null,
    private val folderRepository: FolderRepository? = null,
    private val statsCounters: StatsCounters? = null,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        if (databaseProvider != null) {
            val state = databaseProvider.state.value
            if (state !is DatabaseState.Ready) {
                if (state is DatabaseState.Failed) {
                    return Result.success()
                }
                return if (runAttemptCount < MAX_RETRIES) {
                    Result.retry()
                } else {
                    Result.success()
                }
            }
        }

        return try {
            val result = clipRepository.runMaintenance()
            if (result.expiredDeleted > 0) {
                statsCounters?.increment(StatsCounterType.EXPIRED_DELETED, result.expiredDeleted)
            }
            folderRepository?.repairFolderIntegrity()
            if (vaultRepository != null && retentionPreferences != null) {
                val settings = retentionPreferences.retentionSettingsFlow.first()
                val days = settings.trashRetention.days
                if (days != null && days > 0) {
                    vaultRepository.runMaintenance(days)
                }
            }
            Result.success()
        } catch (_: Exception) {
            if (runAttemptCount < MAX_RETRIES) {
                Result.retry()
            } else {
                Result.failure()
            }
        }
    }

    companion object {
        const val WORK_NAME = "clipvault_periodic_maintenance"
        const val MAX_RETRIES = 3
    }
}

/**
 * Handles WorkManager scheduling for automated maintenance operations.
 */
object MaintenanceScheduler {
    const val REPEAT_INTERVAL_HOURS: Long = 12L
    const val FLEX_INTERVAL_HOURS: Long = 2L

    /**
     * Enqueues an idempotent unique periodic maintenance job executed every 12 hours
     * when battery is not low.
     */
    fun schedulePeriodicMaintenance(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiresBatteryNotLow(true)
            .build()

        val request = PeriodicWorkRequestBuilder<MaintenanceWorker>(
            repeatInterval = REPEAT_INTERVAL_HOURS,
            repeatIntervalTimeUnit = TimeUnit.HOURS,
            flexTimeInterval = FLEX_INTERVAL_HOURS,
            flexTimeIntervalUnit = TimeUnit.HOURS,
        )
            .setConstraints(constraints)
            .build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            MaintenanceWorker.WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }
}

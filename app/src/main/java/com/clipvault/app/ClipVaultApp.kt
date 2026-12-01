package com.clipvault.app

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.clipvault.app.security.LockManager
import com.clipvault.app.features.clips.ClipRepository
import com.clipvault.app.data.work.MaintenanceScheduler
import com.clipvault.app.di.ApplicationScope
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Main Application class for ClipVault.
 * Marked with [HiltAndroidApp] to trigger Hilt code generation and dependency injection graph.
 * Implements [Configuration.Provider] for on-demand Hilt WorkManager worker instantiation.
 */
@HiltAndroidApp
class ClipVaultApp : Application(), Configuration.Provider {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var clipRepository: ClipRepository

    @Inject
    lateinit var lockManager: LockManager

    @Inject
    @ApplicationScope
    lateinit var applicationScope: CoroutineScope

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()

        // 1. Instant on-launch maintenance cleanup (cheap & ensures immediate fresh state)
        applicationScope.launch {
            runCatching {
                clipRepository.runMaintenance()
            }
        }

        // 2. Schedule unique periodic maintenance via WorkManager
        MaintenanceScheduler.schedulePeriodicMaintenance(this)

        // 3. Register auto-lock lifecycle and screen-off observers
        lockManager.registerLifecycleObservers(this)
    }
}

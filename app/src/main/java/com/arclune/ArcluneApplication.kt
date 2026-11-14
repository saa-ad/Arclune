package com.arclune

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import androidx.work.WorkManager
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class ArcluneApplication : Application(), Configuration.Provider {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var foregroundAppUsageTracker: com.arclune.core.util.ForegroundAppUsageTracker

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        if (com.arclune.security.ReleaseCertificateVerifier.verify(this) is com.arclune.security.ReleaseCertificateVerifier.VerificationResult.Failure) {
            return
        }
        // The manifest removes androidx.startup's InitializationProvider so that Hilt
        // has fully injected workerFactory before WorkManager starts. Because nothing
        // else initializes WorkManager eagerly, the default (non-Hilt) WorkerFactory
        // would otherwise be used and Hilt workers (e.g. DownloadWorker) could not be
        // constructed. Initialize here with the injected HiltWorkerFactory.
        WorkManager.initialize(
            this,
            Configuration.Builder()
                .setWorkerFactory(workerFactory)
                .build()
        )
        registerActivityLifecycleCallbacks(foregroundAppUsageTracker)
    }

}

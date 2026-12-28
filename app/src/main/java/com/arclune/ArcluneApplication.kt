package com.arclune

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import androidx.work.WorkManager
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.arclune.security.ReleaseCertificateVerifier
import dagger.hilt.android.HiltAndroidApp
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import java.io.File
import javax.inject.Inject

@HiltAndroidApp
class ArcluneApplication : Application(), Configuration.Provider, ImageLoaderFactory {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var foregroundAppUsageTracker: com.arclune.core.util.ForegroundAppUsageTracker

    @Inject
    lateinit var okHttpClient: OkHttpClient

    lateinit var verificationResult: ReleaseCertificateVerifier.VerificationResult
        private set

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        verificationResult = ReleaseCertificateVerifier.verify(this)
        if (verificationResult is ReleaseCertificateVerifier.VerificationResult.Failure) {
            return
        }
        // The manifest removes androidx.startup's InitializationProvider so that Hilt
        // has fully injected workerFactory before WorkManager starts. Because nothing
        // else initializes WorkManager eagerly, the default (non-Hilt) WorkerFactory
        // would otherwise be used and Hilt workers (e.g. DownloadWorker) could not be
        // constructed. Initialize here with the injected HiltWorkerFactory.
        WorkManager.initialize(this, workManagerConfiguration)
        registerActivityLifecycleCallbacks(foregroundAppUsageTracker)
    }

    override fun newImageLoader(): ImageLoader {
        // Reuse the shared OkHttp connection pool while stripping HTTP logging for image traffic.
        val imageClient = okHttpClient.newBuilder().apply {
            interceptors().removeAll { it is HttpLoggingInterceptor }
        }.build()
        return ImageLoader.Builder(this)
            .okHttpClient(imageClient)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.15)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(cacheDir, "image_cache"))
                    .maxSizeBytes(50L * 1024L * 1024L)
                    .build()
            }
            .respectCacheHeaders(false)
            .build()
    }
}

package com.arclune.data.download

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.arclune.data.db.DownloadDao
import com.arclune.domain.model.DownloadStatus
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.isActive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

@HiltWorker
class DownloadWorker @AssistedInject constructor(
    @Assisted private val context: Context,
    @Assisted private val params: WorkerParameters,
    private val downloadDao: DownloadDao,
    private val okHttpClient: OkHttpClient
) : CoroutineWorker(context, params) {

    companion object {
        const val KEY_DOWNLOAD_ID = "download_id"
        const val PROGRESS = "progress"
        const val PROGRESS_BYTES = "bytes_downloaded"
        const val PROGRESS_TOTAL = "total_bytes"
    }

    override suspend fun doWork(): Result {
        val downloadId = inputData.getLong(KEY_DOWNLOAD_ID, -1L)
        if (downloadId == -1L) return Result.failure()

        val entity = downloadDao.getById(downloadId) ?: return Result.failure()
        if (entity.sourceUrl.isNullOrBlank()) {
            downloadDao.updateFailed(downloadId, DownloadStatus.FAILED.name, "Missing source URL", System.currentTimeMillis())
            return Result.failure()
        }

        // Mark as downloading
        downloadDao.updateStatus(downloadId, DownloadStatus.DOWNLOADING.name, System.currentTimeMillis())

        val destinationPath = entity.destinationPath ?: run {
            downloadDao.updateFailed(downloadId, DownloadStatus.FAILED.name, "Missing destination", System.currentTimeMillis())
            return Result.failure()
        }
        val tempFile = File("$destinationPath.tmp")
        val finalFile = File(destinationPath)

        var downloadedBytes = 0L
        var totalBytes: Long? = entity.totalBytes

        try {
            val request = Request.Builder()
                .url(entity.sourceUrl)
                .apply {
                    // ccMixter's content server blocks hotlinks without a Referer.
                    if (java.net.URI(entity.sourceUrl).host?.equals("ccmixter.org", ignoreCase = true) == true) {
                        header("Referer", "https://ccmixter.org/")
                    }
                }
                .build()
            val response = okHttpClient.newCall(request).execute()
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code}: ${response.message}")
            }

            val body = response.body ?: throw IOException("Empty body")
            totalBytes = body.contentLength().takeIf { it > 0 } ?: totalBytes

            // Ensure parent dir exists
            tempFile.parentFile?.mkdirs()

            // Stream with progress
            body.byteStream().use { input ->
                tempFile.outputStream().use { output ->
                    val buffer = ByteArray(8192)
                    var bytes = input.read(buffer)
                    var lastProgress = 0
                    var lastDbUpdateBytes = 0L
                    while (bytes != -1) {
                        if (isStopped) {
                            throw CancellationException("WorkManager stopped")
                        }
                        // Check coroutine cancellation
                        if (!coroutineContext.isActive) throw CancellationException("Cancelled")

                        output.write(buffer, 0, bytes)
                        downloadedBytes += bytes

                        // Update progress throttled: every 1% or 256KB
                        val progress = if (totalBytes != null && totalBytes > 0) {
                            ((downloadedBytes * 100) / totalBytes).toInt().coerceIn(0, 100)
                        } else {
                            -1 // indeterminate
                        }

                        val shouldUpdateDb = progress != lastProgress && (progress - lastProgress >= 1 || downloadedBytes - lastDbUpdateBytes >= 256 * 1024)
                        if (shouldUpdateDb) {
                            lastProgress = progress
                            lastDbUpdateBytes = downloadedBytes
                            downloadDao.updateProgress(
                                downloadId,
                                DownloadStatus.DOWNLOADING.name,
                                progress,
                                downloadedBytes,
                                totalBytes,
                                System.currentTimeMillis()
                            )
                            setProgress(
                                workDataOf(
                                    PROGRESS to progress,
                                    PROGRESS_BYTES to downloadedBytes,
                                    PROGRESS_TOTAL to (totalBytes ?: -1L)
                                )
                            )
                        }

                        bytes = input.read(buffer)
                    }
                }
            }

            // Success: move temp to final
            if (downloadDao.getById(downloadId)?.status == DownloadStatus.PAUSED.name) {
                throw CancellationException("Download paused")
            }
            if (!tempFile.exists()) {
                throw IOException("Downloaded file was not written")
            }
            if (finalFile.exists() && !finalFile.delete()) {
                throw IOException("Existing destination could not be replaced")
            }
            if (!tempFile.renameTo(finalFile) || !finalFile.isFile) {
                throw IOException("Downloaded file could not be finalized")
            }

            downloadDao.updateCompleted(
                downloadId,
                DownloadStatus.COMPLETED.name,
                finalFile.absolutePath,
                totalBytes,
                System.currentTimeMillis()
            )
            return Result.success()

        } catch (e: CancellationException) {
            // Cleanup partial file; a pause request owns the PAUSED state.
            tempFile.delete()
            try {
                if (downloadDao.getById(downloadId)?.status != DownloadStatus.PAUSED.name) {
                    downloadDao.updateStatus(downloadId, DownloadStatus.CANCELLED.name, System.currentTimeMillis())
                }
            } catch (_: Exception) {}
            return Result.failure()
        } catch (e: IOException) {
            tempFile.delete()
            downloadDao.updateFailed(downloadId, DownloadStatus.FAILED.name, e.message ?: "I/O error", System.currentTimeMillis())
            return Result.failure()
        } catch (e: Exception) {
            tempFile.delete()
            downloadDao.updateFailed(downloadId, DownloadStatus.FAILED.name, e.message ?: "Error", System.currentTimeMillis())
            return Result.failure()
        }
    }
}

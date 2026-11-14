package com.arclune.data.download

import android.content.Context
import android.util.Log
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
        private const val TAG = "DownloadWorker"
        const val KEY_DOWNLOAD_ID = "download_id"
        const val PROGRESS = "progress"
        const val PROGRESS_BYTES = "bytes_downloaded"
        const val PROGRESS_TOTAL = "total_bytes"
        const val KEY_LRC_URL = "lyrics_lrc_url"
        const val KEY_JSON_URL = "lyrics_json_url"
        const val KEY_LRC_CONTENT = "lyrics_lrc_content"
        const val KEY_JSON_CONTENT = "lyrics_json_content"
        const val KEY_LRC_SOURCE_PATH = "lyrics_lrc_source_path"
        const val KEY_JSON_SOURCE_PATH = "lyrics_json_source_path"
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
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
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
            val contentType = response.header("Content-Type")?.lowercase().orEmpty()
            if (contentType.contains("text/html") || contentType.contains("application/xhtml+xml")) {
                throw IOException("Server returned an HTML document instead of audio: $contentType")
            }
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

            // 2B: Strict Audio File Verification before setting persistent download state
            val canonicalFinal = finalFile.canonicalPath
            val isArcluneOwned = canonicalFinal.startsWith(context.filesDir.canonicalPath) ||
                (context.getExternalFilesDir(null)?.let { canonicalFinal.startsWith(it.canonicalPath) } == true)
            if (!isArcluneOwned) {
                throw IOException("Destination path does not belong to an Arclune download location: ${finalFile.absolutePath}")
            }
            if (!finalFile.exists() || !finalFile.isFile || finalFile.length() <= 0L) {
                throw IOException("Audio file validation failed: exists=${finalFile.exists()}, isFile=${finalFile.isFile}, size=${finalFile.length()}")
            }

            Log.i(TAG, "Audio file verified: path=${finalFile.absolutePath}, size=${finalFile.length()} bytes")

            // Artwork download (handled independently; artwork failure must NOT roll back audio persistence)
            val artworkUrl = entity.artworkUrl?.takeIf { it.isNotBlank() }
            var localArtworkUri: String? = null
            var coverFile: File? = null

            if (!artworkUrl.isNullOrBlank()) {
                try {
                    val coversDir = File(context.filesDir, "covers")
                    coversDir.mkdirs()
                    val targetCover = File(coversDir, "${entity.providerItemId}.jpg")
                    val tempCover = File(coversDir, "${entity.providerItemId}.jpg.tmp")
                    coverFile = targetCover

                    val imgRequest = Request.Builder()
                        .url(artworkUrl)
                        .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
                        .build()
                    val imgResponse = okHttpClient.newCall(imgRequest).execute()
                    imgResponse.use { resp ->
                        if (resp.isSuccessful) {
                            val imgBody = resp.body ?: throw IOException("Empty cover body")
                            imgBody.byteStream().use { input ->
                                tempCover.outputStream().use { output ->
                                    input.copyTo(output)
                                }
                            }
                            if (tempCover.exists() && tempCover.length() > 0) {
                                if (targetCover.exists()) targetCover.delete()
                                if (tempCover.renameTo(targetCover) && targetCover.isFile && targetCover.length() > 0) {
                                    localArtworkUri = "file://${targetCover.absolutePath}"
                                    Log.i(TAG, "Cover artwork verified: $localArtworkUri (${targetCover.length()} bytes)")
                                } else {
                                    tempCover.delete()
                                }
                            }
                        } else {
                            Log.w(TAG, "Cover download returned HTTP ${resp.code} for ${entity.providerItemId}")
                        }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to download album artwork for ${entity.providerItemId}: ${e.message}")
                }
            }

            // Lyrics sidecar resolution and persistence (optional; failure must NOT roll back audio persistence)
            try {
                val pkg = DownloadPackage.fromAudioFile(finalFile)
                if (pkg.packageDir.exists() && pkg.packageDir.isDirectory) {
                    val lrcContent = inputData.getString(KEY_LRC_CONTENT)?.takeIf { it.isNotBlank() }
                    val lrcPath = inputData.getString(KEY_LRC_SOURCE_PATH)?.takeIf { it.isNotBlank() }
                    val lrcUrl = inputData.getString(KEY_LRC_URL)?.takeIf { it.isNotBlank() }

                    if (lrcContent != null) {
                        writeStringToFileSafely(pkg.lrcFile, lrcContent)
                    } else if (lrcPath != null) {
                        val srcFile = File(lrcPath)
                        copyFileSafely(srcFile, pkg.lrcFile)
                        if (srcFile.canonicalPath.startsWith(context.cacheDir.canonicalPath)) {
                            srcFile.delete()
                        }
                    } else if (lrcUrl != null) {
                        downloadTextFileSafely(lrcUrl, pkg.lrcFile)
                    }

                    val jsonContent = inputData.getString(KEY_JSON_CONTENT)?.takeIf { it.isNotBlank() }
                    val jsonPath = inputData.getString(KEY_JSON_SOURCE_PATH)?.takeIf { it.isNotBlank() }
                    val jsonUrl = inputData.getString(KEY_JSON_URL)?.takeIf { it.isNotBlank() }

                    if (jsonContent != null) {
                        writeStringToFileSafely(pkg.jsonFile, jsonContent)
                    } else if (jsonPath != null) {
                        val srcFile = File(jsonPath)
                        copyFileSafely(srcFile, pkg.jsonFile)
                        if (srcFile.canonicalPath.startsWith(context.cacheDir.canonicalPath)) {
                            srcFile.delete()
                        }
                    } else if (jsonUrl != null) {
                        downloadTextFileSafely(jsonUrl, pkg.jsonFile)
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Optional lyrics persistence encountered an error (ignoring): ${e.message}")
            }

            val finalTotalBytes = totalBytes ?: finalFile.length()
            val localAudioUri = "file://${finalFile.absolutePath}"

            // Diagnostic logging before Room upsert
            Log.i(TAG, "DownloadWorker: trackId=${entity.providerItemId}, title=${entity.title}")
            Log.i(TAG, "DownloadWorker: final audio path=${finalFile.absolutePath}, URI=$localAudioUri, exists=${finalFile.exists()}, size=${finalFile.length()}")
            Log.i(TAG, "DownloadWorker: artwork path/URI=$localArtworkUri, artwork exists=${coverFile?.exists() == true}")
            Log.i(TAG, "DownloadWorker: Room upsert begins for ID=${entity.id}")

            // 2C: Room upsert — re-check ownership first. The row may have been
            // deleted after the download finished (user tapped delete during
            // artwork/sidecar persistence): upserting then would resurrect a
            // COMPLETED record for a download the user just removed.
            if (downloadDao.getById(downloadId) == null) {
                // Phase 1.3: remove the now-orphaned files this run produced so
                // no untracked audio/cover/sidecar litter survives in storage.
                finalFile.delete()
                File("${finalFile.absolutePath}.tmp").delete()
                coverFile?.takeIf { it.exists() }?.delete()
                try {
                    val orphanPkg = DownloadPackage.fromAudioFile(finalFile)
                    orphanPkg.lrcFile.delete()
                    orphanPkg.jsonFile.delete()
                } catch (_: Exception) {}
                Log.i(TAG, "Download $downloadId was deleted mid-flight; orphan files cleaned, nothing recorded")
                return Result.success()
            }
            val completedEntity = entity.copy(
                status = DownloadStatus.COMPLETED.name,
                destinationPath = finalFile.absolutePath,
                localAudioUri = localAudioUri,
                localArtworkUri = localArtworkUri,
                isDownloaded = true,
                progress = 100,
                downloadedBytes = finalFile.length(),
                totalBytes = finalTotalBytes,
                updatedAt = System.currentTimeMillis(),
                errorMessage = null
            )
            val upsertRowId = downloadDao.upsert(completedEntity)

            Log.i(
                TAG,
                "DownloadWorker: Room upsert succeeded: rowId=$upsertRowId, id=${completedEntity.id}, " +
                    "isDownloaded=${completedEntity.isDownloaded}, localAudioUri=$localAudioUri, localArtworkUri=$localArtworkUri"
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

    private fun writeStringToFileSafely(target: File, content: String) {
        val trimmed = content.trim()
        if (trimmed.isEmpty()) return
        val temp = File("${target.absolutePath}.tmp")
        temp.writeText(trimmed, Charsets.UTF_8)
        if (temp.exists() && temp.length() > 0) {
            if (target.exists()) target.delete()
            temp.renameTo(target)
        } else {
            temp.delete()
        }
    }

    private fun copyFileSafely(source: File, target: File) {
        if (!source.exists() || !source.isFile || source.length() == 0L) return
        val temp = File("${target.absolutePath}.tmp")
        source.copyTo(temp, overwrite = true)
        if (temp.exists() && temp.length() > 0) {
            if (target.exists()) target.delete()
            temp.renameTo(target)
        } else {
            temp.delete()
        }
    }

    private fun downloadTextFileSafely(url: String, target: File) {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
            .build()
        val response = okHttpClient.newCall(request).execute()
        response.use { resp ->
            if (resp.isSuccessful) {
                val text = resp.body?.string()?.trim()
                if (!text.isNullOrBlank()) {
                    writeStringToFileSafely(target, text)
                }
            }
        }
    }
}

package com.arclune.data.download

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.arclune.data.db.DownloadDao
import com.arclune.data.discovery.ytm.YouTubeMusicClient
import com.arclune.data.discovery.ytm.YouTubeMusicStreamResolver
import com.arclune.domain.model.DownloadStatus
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.isActive
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

@HiltWorker
class DownloadWorker private constructor(
    private val context: Context,
    private val params: WorkerParameters,
    private val downloadDao: DownloadDao,
    private val okHttpClient: OkHttpClient,
    private val ytmStreamResolver: YouTubeMusicStreamResolver?,
    @Suppress("UNUSED_PARAMETER") marker: Unit
) : CoroutineWorker(context, params) {

    @AssistedInject
    constructor(
        @Assisted context: Context,
        @Assisted params: WorkerParameters,
        downloadDao: DownloadDao,
        okHttpClient: OkHttpClient,
        ytmStreamResolver: YouTubeMusicStreamResolver
    ) : this(context, params, downloadDao, okHttpClient, ytmStreamResolver as YouTubeMusicStreamResolver?, Unit)

    constructor(
        context: Context,
        params: WorkerParameters,
        downloadDao: DownloadDao,
        okHttpClient: OkHttpClient
    ) : this(context, params, downloadDao, okHttpClient, ytmStreamResolver = null, Unit)

    companion object {
        private const val TAG = "DownloadWorker"
        private const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
        const val KEY_DOWNLOAD_ID = "download_id"
        private const val MAX_DOWNLOAD_ATTEMPTS = 3
        const val PROGRESS = "progress"
        const val PROGRESS_BYTES = "bytes_downloaded"
        const val PROGRESS_TOTAL = "total_bytes"
        const val KEY_LRC_URL = "lyrics_lrc_url"
        const val KEY_JSON_URL = "lyrics_json_url"
        const val KEY_LRC_CONTENT = "lyrics_lrc_content"
        const val KEY_JSON_CONTENT = "lyrics_json_content"
        const val KEY_LRC_SOURCE_PATH = "lyrics_lrc_source_path"
        const val KEY_JSON_SOURCE_PATH = "lyrics_json_source_path"
        const val KEY_REQUEST_HEADERS_JSON = "request_headers_json"
        const val MAX_WORKER_RETRIES = 3
        private const val MAX_YTM_REFRESHES = 2
    }

    internal enum class DownloadFailureCategory(val retryable: Boolean) {
        RETRYABLE_NETWORK(true),
        RETRYABLE_RATE_LIMIT(true),
        RETRYABLE_SERVER(true),
        EXPIRED_URL(false),
        PROVIDER_UNAVAILABLE(false),
        UNSUPPORTED_FORMAT(false),
        INVALID_RESPONSE(false),
        CORRUPT_FILE(false),
        PERMANENT_HTTP(false),
        USER_CANCELLED(false)
    }

    private class CategorizedDownloadException(
        val category: DownloadFailureCategory,
        val userMessage: String,
        cause: Throwable? = null
    ) : IOException(userMessage, cause)

    private class HttpStatusException(
        val code: Int,
        val category: DownloadFailureCategory,
        userMessage: String
    ) : IOException(userMessage)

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
        var finalFile = File(destinationPath)

        var downloadedBytes = 0L
        var totalBytes: Long? = entity.totalBytes

        try {
            val isYtmSource = entity.sourceUrl.startsWith("${YouTubeMusicStreamResolver.YTM_SCHEME}:", ignoreCase = true)
            val ytmVideoId = if (isYtmSource) {
                entity.sourceUrl.substringAfter(':').trim()
            } else {
                null
            }

            if (isYtmSource && ytmVideoId.isNullOrBlank()) {
                throw IOException("Invalid YouTube Music track reference")
            }

            val optionalHeaders = parseOptionalHeaders(inputData.getString(KEY_REQUEST_HEADERS_JSON))

            data class ResolvedTarget(val url: String, val userAgent: String, val mimeType: String?)

            suspend fun resolveYtmTarget(forceRefresh: Boolean): ResolvedTarget {
                val resolver = ytmStreamResolver
                    ?: throw CategorizedDownloadException(
                        DownloadFailureCategory.PROVIDER_UNAVAILABLE,
                        "YouTube Music stream resolver unavailable"
                    )
                return when (val outcome = resolver.resolveStreamOutcome(ytmVideoId!!, forceRefresh = forceRefresh)) {
                    is YouTubeMusicClient.YtmStreamOutcome.Resolved -> {
                        if (outcome.stream.url.isBlank()) {
                            throw CategorizedDownloadException(
                                DownloadFailureCategory.PROVIDER_UNAVAILABLE,
                                "YouTube Music track unavailable for offline download"
                            )
                        }
                        ResolvedTarget(outcome.stream.url, outcome.stream.userAgent, outcome.stream.mimeType)
                    }
                    YouTubeMusicClient.YtmStreamOutcome.Unavailable -> {
                        throw CategorizedDownloadException(
                            DownloadFailureCategory.PROVIDER_UNAVAILABLE,
                            "YouTube Music track unavailable for offline download (restricted or encrypted stream)"
                        )
                    }
                    is YouTubeMusicClient.YtmStreamOutcome.RetryableError -> {
                        val cat = if (outcome.httpCode == 429) {
                            DownloadFailureCategory.RETRYABLE_RATE_LIMIT
                        } else {
                            DownloadFailureCategory.RETRYABLE_SERVER
                        }
                        throw CategorizedDownloadException(
                            cat,
                            "Temporary provider error resolving YouTube Music stream. Will retry."
                        )
                    }
                }
            }

            fun executeAudioRequest(targetUrl: String, userAgent: String, rangeStart: Long): Response {
                val reqBuilder = Request.Builder()
                    .url(targetUrl)
                    .header("User-Agent", userAgent)
                if (!isYtmSource) {
                    for ((headerName, headerValue) in optionalHeaders) {
                        reqBuilder.header(headerName, headerValue)
                    }
                }
                if (rangeStart > 0L) {
                    reqBuilder.header("Range", "bytes=$rangeStart-")
                }
                return okHttpClient.newCall(reqBuilder.build()).execute()
            }

            var target = if (isYtmSource) {
                resolveYtmTarget(forceRefresh = false)
            } else {
                ResolvedTarget(entity.sourceUrl, DEFAULT_USER_AGENT, null)
            }

            // Reconcile final container extension with the actual resolved YTM stream MIME type.
            if (isYtmSource && !target.mimeType.isNullOrBlank()) {
                val expectedExt = if (target.mimeType!!.contains("webm", ignoreCase = true)) "webm" else "m4a"
                val currentExt = finalFile.extension.lowercase()
                if (currentExt.isNotEmpty() && currentExt != expectedExt && currentExt in setOf("m4a", "webm", "mp4")) {
                    finalFile = File(finalFile.parentFile, "${finalFile.nameWithoutExtension}.$expectedExt")
                }
            }

            var currentOffset = if (tempFile.exists() && tempFile.length() > 0L) tempFile.length() else 0L
            var ytmRefreshes = 0
            var attempts = 0
            var completedStream = false
            var lastStreamError: IOException? = null

            while (!completedStream && attempts < MAX_DOWNLOAD_ATTEMPTS) {
                attempts++
                var response: Response? = null
                try {
                    response = executeAudioRequest(target.url, target.userAgent, currentOffset)

                    // Bounded refresh on expired/forbidden YTM stream URL (403/410)
                    if (isYtmSource && (response.code == 403 || response.code == 410) && ytmRefreshes < MAX_YTM_REFRESHES) {
                        response.close()
                        ytmRefreshes++
                        ytmStreamResolver?.invalidate(ytmVideoId)
                        target = resolveYtmTarget(forceRefresh = true)
                        response = executeAudioRequest(target.url, target.userAgent, currentOffset)
                    }

                    // If a stale partial file exceeds remote size, restart cleanly from byte 0
                    if (response.code == 416 && currentOffset > 0L) {
                        response.close()
                        tempFile.delete()
                        currentOffset = 0L
                        response = executeAudioRequest(target.url, target.userAgent, 0L)
                    }

                    response.use { resp ->
                        if (!resp.isSuccessful) {
                            throw classifyHttpError(resp.code, resp.message)
                        }

                        val body = resp.body ?: throw CategorizedDownloadException(
                            DownloadFailureCategory.INVALID_RESPONSE,
                            "Server returned an empty audio response"
                        )
                        val contentType = resp.header("Content-Type")?.lowercase().orEmpty()
                        if (isInvalidAudioContentType(contentType)) {
                            throw CategorizedDownloadException(
                                DownloadFailureCategory.INVALID_RESPONSE,
                                "Server returned non-audio content instead of audio"
                            )
                        }

                        val isResumed = resp.code == 206 && currentOffset > 0L
                        if (currentOffset > 0L && resp.code == 200) {
                            // Server ignored Range header: never append a full 200 response onto a partial file.
                            currentOffset = 0L
                        }
                        downloadedBytes = if (isResumed) currentOffset else 0L
                        totalBytes = if (resp.code == 206) {
                            parseTotalBytesFromContentRange(resp.header("Content-Range"))
                                ?: body.contentLength().takeIf { it > 0 }?.let { downloadedBytes + it }
                                ?: totalBytes
                        } else {
                            body.contentLength().takeIf { it > 0 } ?: totalBytes
                        }

                        // Ensure parent dir exists
                        tempFile.parentFile?.mkdirs()

                        // Stream with progress (appending only when resuming HTTP 206)
                        body.byteStream().use { input ->
                            FileOutputStream(tempFile, isResumed).use { output ->
                                val buffer = ByteArray(8192)
                                var bytes = input.read(buffer)
                                var lastProgress = -1
                                var lastDbUpdateBytes = downloadedBytes
                                while (bytes != -1) {
                                    if (isStopped) {
                                        throw CancellationException("WorkManager stopped")
                                    }
                                    if (!kotlin.coroutines.coroutineContext.isActive) {
                                        throw CancellationException("Cancelled")
                                    }

                                    output.write(buffer, 0, bytes)
                                    downloadedBytes += bytes

                                    // Update progress throttled: every 1% or 256KB
                                    val expectedTotal = totalBytes
                                    val progress = if (expectedTotal != null && expectedTotal > 0) {
                                        ((downloadedBytes * 100) / expectedTotal).toInt().coerceIn(0, 100)
                                    } else {
                                        -1 // indeterminate
                                    }

                                    val shouldUpdateDb = if (progress >= 0) {
                                        progress != lastProgress &&
                                            (progress - lastProgress >= 1 || downloadedBytes - lastDbUpdateBytes >= 256 * 1024)
                                    } else {
                                        lastProgress != -1 || downloadedBytes - lastDbUpdateBytes >= 256 * 1024
                                    }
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

                        val expectedTotal = totalBytes
                        if (expectedTotal != null && expectedTotal > 0L && downloadedBytes < expectedTotal) {
                            currentOffset = downloadedBytes
                            lastStreamError = CategorizedDownloadException(
                                DownloadFailureCategory.RETRYABLE_NETWORK,
                                "Incomplete audio download: $downloadedBytes of $expectedTotal bytes"
                            )
                            if (attempts >= MAX_DOWNLOAD_ATTEMPTS) {
                                throw lastStreamError!!
                            }
                        } else {
                            completedStream = true
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: HttpStatusException) {
                    response?.close()
                    if (isYtmSource && (e.code == 403 || e.code == 410) && ytmRefreshes < MAX_YTM_REFRESHES && attempts < MAX_DOWNLOAD_ATTEMPTS) {
                        ytmRefreshes++
                        ytmStreamResolver?.invalidate(ytmVideoId)
                        target = resolveYtmTarget(forceRefresh = true)
                        currentOffset = tempFile.takeIf { it.exists() && it.length() > 0L }?.length() ?: 0L
                        lastStreamError = e
                        continue
                    }
                    throw e
                } catch (e: CategorizedDownloadException) {
                    response?.close()
                    lastStreamError = e
                    val canResumeMidStream = e.category == DownloadFailureCategory.RETRYABLE_NETWORK &&
                        tempFile.exists() && tempFile.length() > 0L && attempts < MAX_DOWNLOAD_ATTEMPTS
                    if (canResumeMidStream) {
                        currentOffset = tempFile.length()
                        continue
                    }
                    throw e
                } catch (e: IOException) {
                    response?.close()
                    lastStreamError = CategorizedDownloadException(
                        DownloadFailureCategory.RETRYABLE_NETWORK,
                        "Network interrupted during download",
                        e
                    )
                    val canResumeMidStream = tempFile.exists() && tempFile.length() > 0L && attempts < MAX_DOWNLOAD_ATTEMPTS
                    if (canResumeMidStream) {
                        currentOffset = tempFile.length()
                        continue
                    }
                    throw lastStreamError!!
                }
            }

            if (!completedStream) {
                throw lastStreamError ?: CategorizedDownloadException(
                    DownloadFailureCategory.RETRYABLE_NETWORK,
                    "Audio download did not complete"
                )
            }

            // Success: verify container integrity before promoting temp file to final destination
            if (downloadDao.getById(downloadId)?.status == DownloadStatus.PAUSED.name) {
                throw CancellationException("Download paused")
            }
            if (!tempFile.exists()) {
                throw CategorizedDownloadException(
                    DownloadFailureCategory.CORRUPT_FILE,
                    "Downloaded file was not written"
                )
            }
            when (val validation = DownloadIntegrity.validateAudioContainer(tempFile, finalFile.extension)) {
                is AudioValidationResult.Valid -> Unit
                is AudioValidationResult.Invalid -> {
                    throw CategorizedDownloadException(
                        DownloadFailureCategory.CORRUPT_FILE,
                        validation.reason
                    )
                }
            }
            if (finalFile.exists() && !finalFile.delete()) {
                throw CategorizedDownloadException(
                    DownloadFailureCategory.CORRUPT_FILE,
                    "Existing destination could not be replaced"
                )
            }
            if (!tempFile.renameTo(finalFile) || !finalFile.isFile) {
                throw CategorizedDownloadException(
                    DownloadFailureCategory.CORRUPT_FILE,
                    "Downloaded file could not be finalized"
                )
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
                    val namespacedName = DownloadIntegrity.namespacedCoverFileName(entity.provider, entity.providerItemId)
                    val targetCover = File(coversDir, namespacedName)
                    val tempCover = File(coversDir, "$namespacedName.tmp")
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
                    orphanPkg.sourceMetaFile.delete()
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
            val isPaused = try {
                downloadDao.getById(downloadId)?.status == DownloadStatus.PAUSED.name
            } catch (_: Exception) {
                false
            }
            if (!isPaused) {
                // Cleanup partial file on explicit cancellation; preserve .tmp when paused for resume.
                tempFile.delete()
                try {
                    downloadDao.updateStatus(downloadId, DownloadStatus.CANCELLED.name, System.currentTimeMillis())
                } catch (_: Exception) {}
            }
            return Result.failure()
        } catch (e: HttpStatusException) {
            val shouldRetry = e.category.retryable && runAttemptCount < MAX_WORKER_RETRIES
            if (shouldRetry) {
                downloadDao.updateFailed(downloadId, DownloadStatus.QUEUED.name, e.message, System.currentTimeMillis())
                return Result.retry()
            }
            tempFile.delete()
            downloadDao.updateFailed(downloadId, DownloadStatus.FAILED.name, e.message, System.currentTimeMillis())
            return Result.failure()
        } catch (e: CategorizedDownloadException) {
            val shouldRetry = e.category.retryable && runAttemptCount < MAX_WORKER_RETRIES
            if (shouldRetry) {
                downloadDao.updateFailed(downloadId, DownloadStatus.QUEUED.name, e.userMessage, System.currentTimeMillis())
                return Result.retry()
            }
            tempFile.delete()
            downloadDao.updateFailed(downloadId, DownloadStatus.FAILED.name, e.userMessage, System.currentTimeMillis())
            return Result.failure()
        } catch (e: IOException) {
            if (runAttemptCount < MAX_WORKER_RETRIES) {
                downloadDao.updateFailed(downloadId, DownloadStatus.QUEUED.name, "Network interrupted. Retrying…", System.currentTimeMillis())
                return Result.retry()
            }
            tempFile.delete()
            downloadDao.updateFailed(downloadId, DownloadStatus.FAILED.name, "Network error while downloading", System.currentTimeMillis())
            return Result.failure()
        } catch (e: Exception) {
            tempFile.delete()
            downloadDao.updateFailed(downloadId, DownloadStatus.FAILED.name, "Download failed", System.currentTimeMillis())
            return Result.failure()
        }
    }

    private fun classifyHttpError(code: Int, message: String): HttpStatusException {
        val (category, userMsg) = when (code) {
            429 -> DownloadFailureCategory.RETRYABLE_RATE_LIMIT to "Server rate limit reached (HTTP 429). Retrying later."
            in 500..599 -> DownloadFailureCategory.RETRYABLE_SERVER to "Server temporarily unavailable (HTTP $code)."
            403, 410 -> DownloadFailureCategory.EXPIRED_URL to "Download link expired or access denied (HTTP $code)."
            404 -> DownloadFailureCategory.PERMANENT_HTTP to "Audio track not found (HTTP 404)."
            else -> DownloadFailureCategory.PERMANENT_HTTP to "Download rejected by server (HTTP $code)."
        }
        return HttpStatusException(code, category, userMsg)
    }

    private fun parseOptionalHeaders(rawJson: String?): Map<String, String> {
        if (rawJson.isNullOrBlank()) return emptyMap()
        return try {
            val type = object : com.google.gson.reflect.TypeToken<Map<String, String>>() {}.type
            val parsed: Map<String, String> = com.google.gson.Gson().fromJson(rawJson, type) ?: return emptyMap()
            DownloadIntegrity.sanitizeRequestHeaders(parsed)
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun isInvalidAudioContentType(contentType: String): Boolean {
        val ct = contentType.trim().lowercase()
        return ct.startsWith("text/") ||
            ct.contains("application/json") ||
            ct.contains("application/xml") ||
            ct.contains("application/xhtml+xml")
    }

    private fun parseTotalBytesFromContentRange(header: String?): Long? {
        if (header.isNullOrBlank()) return null
        val totalPart = header.substringAfter('/', "").trim()
        return if (totalPart == "*" || totalPart.isEmpty()) null else totalPart.toLongOrNull()?.takeIf { it > 0L }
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

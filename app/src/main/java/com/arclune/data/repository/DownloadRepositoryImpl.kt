package com.arclune.data.repository

import android.content.Context
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.data.db.DownloadDao
import com.arclune.data.db.DownloadEntity
import com.arclune.data.download.AuthorizedDownloadSource
import com.arclune.data.download.DownloadPackage
import com.arclune.data.download.DownloadWorker
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.Download
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.DownloadStatus
import com.arclune.domain.repository.DownloadRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DownloadRepositoryImpl @Inject constructor(
    private val downloadDao: DownloadDao,
    private val authorizedDownloadSource: AuthorizedDownloadSource,
    @ApplicationContext private val context: Context,
    private val workManager: WorkManager,
    @Dispatcher(ArcluneDispatchers.IO) private val ioDispatcher: CoroutineDispatcher
) : DownloadRepository {

    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)

    init {
        // Recovery: DOWNLOADING → QUEUED on restart, with WorkManager re-enqueue.
        // Phase 1.5: resetting the status alone left the row QUEUED forever with
        // no worker (stuck download, retry only via manual user action). The
        // worker died with the process, so each reset row must get fresh work.
        scope.launch {
            try {
                val stuck = downloadDao.getByStatuses(listOf(DownloadStatus.DOWNLOADING.name))
                for (entity in stuck) {
                    try {
                        downloadDao.updateStatus(entity.id, DownloadStatus.QUEUED.name, System.currentTimeMillis())
                        enqueueWork(entity.id)
                    } catch (_: Exception) {}
                }
            } catch (_: Exception) {}
        }
    }

    // Phase 1.1: toDomain() probes File.exists/isFile/length per row. The DAO
    // re-emits on every progress tick, so without flowOn this stats the
    // filesystem on the Main collector at I/O rate during active downloads.
    override fun observeDownloads(): Flow<List<Download>> =
        downloadDao.observeAll().map { list -> list.map { it.toDomain() } }.flowOn(ioDispatcher)

    override fun observeDownload(id: Long): Flow<Download?> =
        downloadDao.observeById(id).map { it?.toDomain() }.flowOn(ioDispatcher)

    override suspend fun getDownloadCapability(item: DiscoveryItem): DownloadCapability =
        withContext(ioDispatcher) {
            authorizedDownloadSource.getCapability(item)
        }

    override suspend fun enqueue(item: DiscoveryItem): Long = withContext(ioDispatcher) {
        val capability = authorizedDownloadSource.getCapability(item)
        if (capability !is DownloadCapability.Downloadable) {
            throw IllegalArgumentException("Item not downloadable: ${item.title}")
        }

        // Duplicate prevention: one record per provider+item
        val existing = downloadDao.findByProviderItem(item.provider, item.providerItemId)
        if (existing != null) {
            // If already completed/queued/downloading, return existing id
            // If failed/cancelled, retry it
            when (existing.status) {
                DownloadStatus.FAILED.name, DownloadStatus.CANCELLED.name -> {
                    // Reset to queued and re-enqueue
                    downloadDao.updateStatus(existing.id, DownloadStatus.QUEUED.name, System.currentTimeMillis())
                    enqueueWork(existing.id)
                    return@withContext existing.id
                }
                else -> return@withContext existing.id
            }
        }

        val sanitized = sanitizeFileName(capability.fileName)
        val baseName = sanitized.substringBeforeLast(".")
        val ext = sanitized.substringAfterLast(".", "mp3")

        val downloadsDir = File(context.filesDir, "downloads")
        downloadsDir.mkdirs()

        val packageDirName = sanitizeDirectoryName(baseName)
        var pkg = DownloadPackage.create(downloadsDir, packageDirName, "$baseName.$ext")

        // Avoid overwriting: if file exists and belongs to a different track, disambiguate
        if (pkg.audioFile.exists()) {
            val isSameTrack = downloadDao.findByProviderItem(item.provider, item.providerItemId) != null
            if (!isSameTrack) {
                val disambiguatedDirName = "${packageDirName}_${item.providerItemId}"
                pkg = DownloadPackage.create(
                    downloadsDir,
                    disambiguatedDirName,
                    "${baseName}_${item.providerItemId}.$ext"
                )
            }
        }
        pkg.packageDir.mkdirs()
        val destFile = pkg.audioFile

        val entity = DownloadEntity(
            provider = item.provider,
            providerItemId = item.providerItemId,
            title = item.title,
            artist = item.artist,
            album = item.album,
            durationMs = item.durationMs,
            sourceUrl = capability.sourceUrl,
            destinationPath = destFile.absolutePath,
            localAudioUri = "file://${destFile.absolutePath}",
            isDownloaded = false,
            artworkUrl = item.artworkUrl,
            localArtworkUri = null,
            status = DownloadStatus.QUEUED.name,
            progress = 0,
            totalBytes = capability.totalBytes,
            downloadedBytes = 0L,
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis()
        )
        // Phase 1.3: the pre-check above races a concurrent enqueue for the
        // same provider item (double-tap): both see no row, then the unique
        // index rejects the second insert. Converge deterministically on the
        // winner's id instead of surfacing a constraint crash.
        val id = try {
            downloadDao.insert(entity)
        } catch (e: android.database.sqlite.SQLiteConstraintException) {
            downloadDao.findByProviderItem(item.provider, item.providerItemId)?.id
                ?: throw e
        }

        var lrcUrl = capability.lyricsLrcUrl ?: item.extra["lyricsLrcUrl"] ?: item.extra["lyricsUrl"]
        var jsonUrl = capability.lyricsJsonUrl ?: item.extra["lyricsJsonUrl"]
        var lrcContent = capability.lyricsLrcContent ?: item.extra["lyricsLrcContent"] ?: item.extra["lyricsLrc"] ?: item.extra["lrcContent"]
        var jsonContent = capability.lyricsJsonContent ?: item.extra["lyricsJsonContent"] ?: item.extra["lyricsJson"] ?: item.extra["jsonContent"]
        var lrcPath = capability.lyricsLrcPath ?: item.extra["lyricsLrcPath"] ?: item.extra["lyricsPath"]
        var jsonPath = capability.lyricsJsonPath ?: item.extra["lyricsJsonPath"]

        // Guard against WorkManager's 10KB Data limit by writing large content to cache files
        if (lrcContent != null && lrcContent.length > 4000) {
            val cacheLyrics = File(context.cacheDir, "lyrics_${id}.lrc")
            cacheLyrics.writeText(lrcContent, Charsets.UTF_8)
            lrcPath = cacheLyrics.absolutePath
            lrcContent = null
        }
        if (jsonContent != null && jsonContent.length > 4000) {
            val cacheJson = File(context.cacheDir, "lyrics_${id}.json")
            cacheJson.writeText(jsonContent, Charsets.UTF_8)
            jsonPath = cacheJson.absolutePath
            jsonContent = null
        }

        enqueueWork(
            id = id,
            lrcUrl = lrcUrl,
            jsonUrl = jsonUrl,
            lrcContent = lrcContent,
            jsonContent = jsonContent,
            lrcPath = lrcPath,
            jsonPath = jsonPath
        )
        id
    }

    override suspend fun cancel(id: Long) = withContext(ioDispatcher) {
        workManager.cancelUniqueWork(workName(id))
        val entity = downloadDao.getById(id) ?: return@withContext
        // Delete partial file
        val file = com.arclune.core.util.FileUtils.resolveToFile(entity.destinationPath)
            ?: com.arclune.core.util.FileUtils.resolveToFile(entity.localAudioUri)
        file?.let {
            File("${it.absolutePath}.tmp").delete()
        }
        downloadDao.updateStatus(id, DownloadStatus.CANCELLED.name, System.currentTimeMillis())
    }

    override suspend fun pause(id: Long) = withContext(ioDispatcher) {
        val entity = downloadDao.getById(id) ?: return@withContext
        if (entity.status != DownloadStatus.DOWNLOADING.name &&
            entity.status != DownloadStatus.QUEUED.name
        ) return@withContext

        downloadDao.updateStatus(id, DownloadStatus.PAUSED.name, System.currentTimeMillis())
        workManager.cancelUniqueWork(workName(id))
        val file = com.arclune.core.util.FileUtils.resolveToFile(entity.destinationPath)
            ?: com.arclune.core.util.FileUtils.resolveToFile(entity.localAudioUri)
        file?.let { File("${it.absolutePath}.tmp").delete() }
        Unit
    }

    override suspend fun retry(id: Long) = withContext(ioDispatcher) {
        val entity = downloadDao.getById(id) ?: return@withContext
        if (entity.status != DownloadStatus.FAILED.name && entity.status != DownloadStatus.CANCELLED.name && entity.status != DownloadStatus.PAUSED.name) {
            return@withContext
        }
        downloadDao.updateStatus(id, DownloadStatus.QUEUED.name, System.currentTimeMillis())
        // Clear error
        downloadDao.updateFailed(id, DownloadStatus.QUEUED.name, null, System.currentTimeMillis())
        // Phase 1.3: restart counters too — the worker re-downloads from byte
        // zero (no range resume), so stale progress/bytes from the failed
        // attempt must not linger on the fresh attempt.
        downloadDao.updateProgress(
            id,
            DownloadStatus.QUEUED.name,
            0,
            0L,
            entity.totalBytes,
            System.currentTimeMillis()
        )
        enqueueWork(id)
    }

    override suspend fun remove(id: Long) = withContext(ioDispatcher) {
        workManager.cancelUniqueWork(workName(id))
        val entity = downloadDao.getById(id) ?: return@withContext
        // Delete owned files only
        val file = com.arclune.core.util.FileUtils.resolveToFile(entity.destinationPath)
            ?: com.arclune.core.util.FileUtils.resolveToFile(entity.localAudioUri)
        file?.let {
            val pkg = DownloadPackage.fromAudioFile(it)
            pkg.audioFile.delete()
            File("${pkg.audioFile.absolutePath}.tmp").delete()
            pkg.lrcFile.delete()
            pkg.jsonFile.delete()
            if (pkg.packageDir.name != "downloads" && pkg.packageDir.parentFile?.name == "downloads") {
                val remaining = pkg.packageDir.listFiles()
                if (remaining.isNullOrEmpty()) {
                    pkg.packageDir.delete()
                }
            }
        }
        val coverFile = File(context.filesDir, "covers/${entity.providerItemId}.jpg")
        if (coverFile.exists()) coverFile.delete()
        downloadDao.delete(id)
    }

    override suspend fun clearCompleted() = withContext(ioDispatcher) {
        val all = downloadDao.getByStatuses(listOf(DownloadStatus.COMPLETED.name))
        for (entity in all) {
            val file = com.arclune.core.util.FileUtils.resolveToFile(entity.destinationPath)
                ?: com.arclune.core.util.FileUtils.resolveToFile(entity.localAudioUri)
            file?.let {
                val pkg = DownloadPackage.fromAudioFile(it)
                pkg.audioFile.delete()
                File("${pkg.audioFile.absolutePath}.tmp").delete()
                pkg.lrcFile.delete()
                pkg.jsonFile.delete()
                if (pkg.packageDir.name != "downloads" && pkg.packageDir.parentFile?.name == "downloads") {
                    val remaining = pkg.packageDir.listFiles()
                    if (remaining.isNullOrEmpty()) {
                        pkg.packageDir.delete()
                    }
                }
            }
            val coverFile = File(context.filesDir, "covers/${entity.providerItemId}.jpg")
            if (coverFile.exists()) coverFile.delete()
            downloadDao.delete(entity.id)
        }
    }

    private fun enqueueWork(
        id: Long,
        lrcUrl: String? = null,
        jsonUrl: String? = null,
        lrcContent: String? = null,
        jsonContent: String? = null,
        lrcPath: String? = null,
        jsonPath: String? = null
    ) {
        val dataBuilder = Data.Builder().putLong(DownloadWorker.KEY_DOWNLOAD_ID, id)
        lrcUrl?.let { dataBuilder.putString(DownloadWorker.KEY_LRC_URL, it) }
        jsonUrl?.let { dataBuilder.putString(DownloadWorker.KEY_JSON_URL, it) }
        lrcContent?.let { dataBuilder.putString(DownloadWorker.KEY_LRC_CONTENT, it) }
        jsonContent?.let { dataBuilder.putString(DownloadWorker.KEY_JSON_CONTENT, it) }
        lrcPath?.let { dataBuilder.putString(DownloadWorker.KEY_LRC_SOURCE_PATH, it) }
        jsonPath?.let { dataBuilder.putString(DownloadWorker.KEY_JSON_SOURCE_PATH, it) }

        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(dataBuilder.build())
            .addTag("download_$id")
            .build()
        workManager.enqueueUniqueWork(workName(id), ExistingWorkPolicy.REPLACE, request)
    }

    private fun workName(id: Long) = "download_$id"

    private fun sanitizeFileName(name: String): String {
        var sanitized = name.replace(Regex("[/\\\\:*?\"<>|]"), "_")
        sanitized = sanitized.replace(Regex("\\.\\."), "_")
        sanitized = sanitized.trim()
        if (sanitized.isBlank()) sanitized = "download_${System.currentTimeMillis()}.mp3"
        if (sanitized.length > 100) sanitized = sanitized.take(100)
        if (!sanitized.contains(".")) sanitized += ".mp3"
        return sanitized
    }

    private fun sanitizeDirectoryName(name: String): String {
        var sanitized = name.replace(Regex("[/\\\\:*?\"<>|]"), "_")
        sanitized = sanitized.replace(Regex("\\.\\."), "_")
        sanitized = sanitized.trim()
        if (sanitized.isBlank()) sanitized = "download_${System.currentTimeMillis()}"
        if (sanitized.length > 100) sanitized = sanitized.take(100)
        return sanitized
    }

    private fun DownloadEntity.toDomain(): Download {
        val status = try { DownloadStatus.valueOf(status) } catch (_: Exception) { DownloadStatus.QUEUED }
        // Safely resolve the local file path/URI without assuming raw filesystem vs file:/// prefix
        val file = com.arclune.core.util.FileUtils.resolveToFile(destinationPath)
            ?: com.arclune.core.util.FileUtils.resolveToFile(localAudioUri)
        // Phase 1.3: zero-byte files are as unusable as missing ones (a 0-byte
        // audio file can never play); surface the same recoverable state.
        val fileUsable = file != null && file.exists() && file.isFile && file.length() > 0L
        val fileExists = if (status == DownloadStatus.COMPLETED) {
            fileUsable
        } else true
        val effectiveStatus = if (status == DownloadStatus.COMPLETED && !fileExists) DownloadStatus.FAILED else status
        val effectiveError = if (effectiveStatus == DownloadStatus.FAILED && !fileExists) "File missing" else errorMessage

        val artUri = localArtworkUri
            ?: run {
                val cover = File(context.filesDir, "covers/${providerItemId}.jpg")
                if (cover.exists() && cover.isFile && cover.length() > 0) "file://${cover.absolutePath}" else null
            }
            ?: artworkUrl

        val canonicalAudioUri = localAudioUri ?: file?.let { "file://${it.absolutePath}" } ?: destinationPath?.let { "file://$it" }

        return Download(
            id = id,
            provider = provider,
            providerItemId = providerItemId,
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            sourceUrl = sourceUrl,
            destinationPath = destinationPath ?: file?.absolutePath,
            localAudioUri = canonicalAudioUri,
            isDownloaded = (effectiveStatus == DownloadStatus.COMPLETED && fileExists),
            artworkUrl = artworkUrl,
            localArtworkUri = artUri,
            status = effectiveStatus,
            progress = progress,
            totalBytes = totalBytes,
            downloadedBytes = downloadedBytes,
            createdAt = createdAt,
            updatedAt = updatedAt,
            errorMessage = effectiveError
        )
    }
}

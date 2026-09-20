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
        // Recovery: DOWNLOADING → QUEUED on restart
        scope.launch {
            try {
                val stuck = downloadDao.getByStatuses(listOf(DownloadStatus.DOWNLOADING.name))
                for (entity in stuck) {
                    downloadDao.updateStatus(entity.id, DownloadStatus.QUEUED.name, System.currentTimeMillis())
                }
            } catch (_: Exception) {}
        }
    }

    override fun observeDownloads(): Flow<List<Download>> =
        downloadDao.observeAll().map { list -> list.map { it.toDomain() } }

    override fun observeDownload(id: Long): Flow<Download?> =
        downloadDao.observeById(id).map { it?.toDomain() }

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
        val destDir = File(context.filesDir, "downloads")
        destDir.mkdirs()
        // Avoid overwriting: if file exists, append id
        var destFile = File(destDir, sanitized)
        if (destFile.exists()) {
            val base = sanitized.substringBeforeLast(".")
            val ext = sanitized.substringAfterLast(".", "")
            destFile = File(destDir, "${base}_${System.currentTimeMillis()}.$ext")
        }

        val entity = DownloadEntity(
            provider = item.provider,
            providerItemId = item.providerItemId,
            title = item.title,
            artist = item.artist,
            album = item.album,
            sourceUrl = capability.sourceUrl,
            destinationPath = destFile.absolutePath,
            status = DownloadStatus.QUEUED.name,
            progress = 0,
            totalBytes = capability.totalBytes,
            downloadedBytes = 0L,
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis()
        )
        val id = downloadDao.insert(entity)
        enqueueWork(id)
        id
    }

    override suspend fun cancel(id: Long) = withContext(ioDispatcher) {
        workManager.cancelUniqueWork(workName(id))
        val entity = downloadDao.getById(id) ?: return@withContext
        // Delete partial file
        entity.destinationPath?.let { path ->
            File("$path.tmp").delete()
            // Do not delete completed file on cancel of queued? Only temp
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
        entity.destinationPath?.let { File("$it.tmp").delete() }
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
        enqueueWork(id)
    }

    override suspend fun remove(id: Long) = withContext(ioDispatcher) {
        workManager.cancelUniqueWork(workName(id))
        val entity = downloadDao.getById(id) ?: return@withContext
        // Delete owned files only
        entity.destinationPath?.let { path ->
            File(path).delete()
            File("$path.tmp").delete()
        }
        downloadDao.delete(id)
    }

    override suspend fun clearCompleted() = withContext(ioDispatcher) {
        val all = downloadDao.observeAll().let { flow ->
            // Collect once
            var result: List<DownloadEntity> = emptyList()
            // Use getByStatuses for completed
            result = downloadDao.getByStatuses(listOf(DownloadStatus.COMPLETED.name))
            result
        }
        for (entity in all) {
            entity.destinationPath?.let { File(it).delete() }
            downloadDao.delete(entity.id)
        }
    }

    private fun enqueueWork(id: Long) {
        val data = Data.Builder().putLong(DownloadWorker.KEY_DOWNLOAD_ID, id).build()
        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(data)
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

    private fun DownloadEntity.toDomain(): Download {
        val status = try { DownloadStatus.valueOf(status) } catch (_: Exception) { DownloadStatus.QUEUED }
        // Detect missing file for completed: if file disappeared, treat as FAILED state for UI
        val fileExists = if (status == DownloadStatus.COMPLETED) {
            destinationPath?.let { File(it).isFile } ?: false
        } else true
        val effectiveStatus = if (status == DownloadStatus.COMPLETED && !fileExists) DownloadStatus.FAILED else status
        val effectiveError = if (effectiveStatus == DownloadStatus.FAILED && fileExists == false) "File missing" else errorMessage
        return Download(
            id = id,
            provider = provider,
            providerItemId = providerItemId,
            title = title,
            artist = artist,
            album = album,
            sourceUrl = sourceUrl,
            destinationPath = destinationPath,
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

package com.arclune.data.repository

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit
import com.arclune.data.download.DownloadIntegrity
import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.data.db.DownloadDao
import com.arclune.data.db.DownloadEntity
import com.arclune.data.db.findByCanonicalProviderItem
import com.arclune.data.download.AuthorizedDownloadSource
import com.arclune.data.download.DetailedAuthorizedDownloadSource
import com.arclune.data.download.DownloadCapabilityResolution
import com.arclune.data.download.DownloadPackage
import com.arclune.data.download.DownloadSourceMetadata
import com.arclune.data.download.DownloadWorker
import com.arclune.domain.catalog.extractCatalogMetadata
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.Download
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.DownloadStatus
import com.arclune.domain.model.DownloadUnavailableException
import com.arclune.domain.provider.ProviderFormatter
import com.arclune.domain.repository.DownloadRepository
import com.google.gson.Gson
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
        val resolution = if (authorizedDownloadSource is DetailedAuthorizedDownloadSource) {
            authorizedDownloadSource.resolveCapabilityWithDetails(item)
        } else {
            DownloadCapabilityResolution(capability = authorizedDownloadSource.getCapability(item))
        }
        val capability = resolution.capability
        if (capability !is DownloadCapability.Downloadable) {
            val message = resolution.userMessage
                ?: "Item not downloadable: ${item.title}"
            throw DownloadUnavailableException(message)
        }

        val canonicalProvider = ProviderFormatter.canonicalProviderId(item.provider)
            .ifBlank { item.provider.trim().lowercase() }
        val metadata = item.extractCatalogMetadata()
        val encodedGenres = if (metadata.genres.isNotEmpty()) sharedGson.toJson(metadata.genres) else ""

        // Duplicate prevention: one record per canonical provider+item (including legacy aliases)
        val existing = downloadDao.findByCanonicalProviderItem(canonicalProvider, item.providerItemId)
        if (existing != null) {
            val isRestarting = existing.status == DownloadStatus.FAILED.name ||
                existing.status == DownloadStatus.CANCELLED.name
            val backfilled = mergeMissingDownloadMetadata(
                existing = existing,
                item = item,
                metadata = metadata,
                encodedGenres = encodedGenres,
                resolvedSourceUrl = capability.sourceUrl,
                replaceSourceUrl = isRestarting && capability.isFallback
            )
            if (backfilled != null) {
                downloadDao.upsert(backfilled)
            }
            if (isRestarting && capability.isFallback) {
                val existingAudioFile = com.arclune.core.util.FileUtils.resolveToFile(existing.destinationPath)
                    ?: com.arclune.core.util.FileUtils.resolveToFile(existing.localAudioUri)
                if (existingAudioFile != null) {
                    val pkg = DownloadPackage.fromAudioFile(existingAudioFile)
                    writeFallbackSourceMetaIfNeeded(pkg, canonicalProvider, item.providerItemId, capability, resolution)
                }
            }
            // If already completed/queued/downloading, return existing id
            // If failed/cancelled, retry it
            when (existing.status) {
                DownloadStatus.FAILED.name, DownloadStatus.CANCELLED.name -> {
                    // Reset to queued and re-enqueue
                    downloadDao.updateStatus(existing.id, DownloadStatus.QUEUED.name, System.currentTimeMillis())
                    enqueueWork(
                        id = existing.id,
                        requestHeaders = capability.requestHeaders
                    )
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
            val isSameTrack = downloadDao.findByCanonicalProviderItem(canonicalProvider, item.providerItemId) != null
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

        // Persist fallback provenance sidecar without changing Room schema or canonical song identity.
        writeFallbackSourceMetaIfNeeded(pkg, canonicalProvider, item.providerItemId, capability, resolution)

        val entity = DownloadEntity(
            provider = canonicalProvider,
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
            updatedAt = System.currentTimeMillis(),
            providerAlbumId = metadata.providerAlbumId,
            providerArtistId = metadata.providerArtistId,
            trackNumber = metadata.trackNumber,
            discNumber = metadata.discNumber,
            year = metadata.year,
            genres = encodedGenres,
            language = metadata.language
        )
        // Phase 1.3: the pre-check above races a concurrent enqueue for the
        // same provider item (double-tap): both see no row, then the unique
        // index rejects the second insert. Converge deterministically on the
        // winner's id instead of surfacing a constraint crash.
        val id = try {
            downloadDao.insert(entity)
        } catch (e: android.database.sqlite.SQLiteConstraintException) {
            downloadDao.findByCanonicalProviderItem(canonicalProvider, item.providerItemId)?.id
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
            jsonPath = jsonPath,
            requestHeaders = capability.requestHeaders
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

        // Mark PAUSED before cancelling work so DownloadWorker preserves the partial .tmp file.
        downloadDao.updateStatus(id, DownloadStatus.PAUSED.name, System.currentTimeMillis())
        workManager.cancelUniqueWork(workName(id))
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
        val existingTemp = (com.arclune.core.util.FileUtils.resolveToFile(entity.destinationPath)
            ?: com.arclune.core.util.FileUtils.resolveToFile(entity.localAudioUri))
            ?.let { File("${it.absolutePath}.tmp") }
        val preservedBytes = existingTemp?.takeIf { it.exists() && it.isFile && it.length() > 0L }?.length() ?: 0L
        val preservedProgress = if (preservedBytes > 0L && entity.totalBytes != null && entity.totalBytes > 0L) {
            ((preservedBytes * 100) / entity.totalBytes).toInt().coerceIn(0, 99)
        } else {
            0
        }
        // Keep partial progress synchronized with any preserved .tmp file so resume continues smoothly.
        downloadDao.updateProgress(
            id,
            DownloadStatus.QUEUED.name,
            preservedProgress,
            preservedBytes,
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
            pkg.sourceMetaFile.delete()
            if (pkg.packageDir.name != "downloads" && pkg.packageDir.parentFile?.name == "downloads") {
                val remaining = pkg.packageDir.listFiles()
                if (remaining.isNullOrEmpty()) {
                    pkg.packageDir.delete()
                }
            }
        }
        val coversDir = File(context.filesDir, "covers")
        val namespacedCover = File(coversDir, DownloadIntegrity.namespacedCoverFileName(entity.provider, entity.providerItemId))
        if (namespacedCover.exists()) namespacedCover.delete()
        val legacyCover = File(coversDir, "${entity.providerItemId}.jpg")
        if (legacyCover.exists() && entity.localArtworkUri?.endsWith("/${legacyCover.name}") == true) {
            legacyCover.delete()
        }
        downloadDao.delete(id)
    }

    override suspend fun clearCompleted() = withContext(ioDispatcher) {
        val all = downloadDao.getByStatuses(listOf(DownloadStatus.COMPLETED.name))
        val coversDir = File(context.filesDir, "covers")
        for (entity in all) {
            workManager.cancelUniqueWork(workName(entity.id))
            val file = com.arclune.core.util.FileUtils.resolveToFile(entity.destinationPath)
                ?: com.arclune.core.util.FileUtils.resolveToFile(entity.localAudioUri)
            file?.let {
                val pkg = DownloadPackage.fromAudioFile(it)
                pkg.audioFile.delete()
                File("${pkg.audioFile.absolutePath}.tmp").delete()
                pkg.lrcFile.delete()
                pkg.jsonFile.delete()
                pkg.sourceMetaFile.delete()
                if (pkg.packageDir.name != "downloads" && pkg.packageDir.parentFile?.name == "downloads") {
                    val remaining = pkg.packageDir.listFiles()
                    if (remaining.isNullOrEmpty()) {
                        pkg.packageDir.delete()
                    }
                }
            }
            val namespacedCover = File(coversDir, DownloadIntegrity.namespacedCoverFileName(entity.provider, entity.providerItemId))
            if (namespacedCover.exists()) namespacedCover.delete()
            val legacyCover = File(coversDir, "${entity.providerItemId}.jpg")
            if (legacyCover.exists() && entity.localArtworkUri?.endsWith("/${legacyCover.name}") == true) {
                legacyCover.delete()
            }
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
        jsonPath: String? = null,
        requestHeaders: Map<String, String> = emptyMap()
    ) {
        val dataBuilder = Data.Builder().putLong(DownloadWorker.KEY_DOWNLOAD_ID, id)
        lrcUrl?.let { dataBuilder.putString(DownloadWorker.KEY_LRC_URL, it) }
        jsonUrl?.let { dataBuilder.putString(DownloadWorker.KEY_JSON_URL, it) }
        lrcContent?.let { dataBuilder.putString(DownloadWorker.KEY_LRC_CONTENT, it) }
        jsonContent?.let { dataBuilder.putString(DownloadWorker.KEY_JSON_CONTENT, it) }
        lrcPath?.let { dataBuilder.putString(DownloadWorker.KEY_LRC_SOURCE_PATH, it) }
        jsonPath?.let { dataBuilder.putString(DownloadWorker.KEY_JSON_SOURCE_PATH, it) }
        val sanitizedHeaders = DownloadIntegrity.sanitizeRequestHeaders(requestHeaders)
        if (sanitizedHeaders.isNotEmpty()) {
            dataBuilder.putString(DownloadWorker.KEY_REQUEST_HEADERS_JSON, sharedGson.toJson(sanitizedHeaders))
        }

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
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
                val coversDir = File(context.filesDir, "covers")
                DownloadIntegrity.resolveExistingCoverFile(coversDir, provider, providerItemId)
                    ?.let { "file://${it.absolutePath}" }
            }
            ?: artworkUrl

        val canonicalAudioUri = localAudioUri ?: file?.let { "file://${it.absolutePath}" } ?: destinationPath?.let { "file://$it" }
        val canonicalProvider = ProviderFormatter.canonicalProviderId(provider)
            .ifBlank { provider }
        val sourceMeta = file?.let { DownloadPackage.readSourceMetadata(DownloadPackage.fromAudioFile(it).sourceMetaFile) }

        return Download(
            id = id,
            provider = canonicalProvider,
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
            errorMessage = effectiveError,
            providerAlbumId = providerAlbumId?.takeIf { it.isNotBlank() },
            providerArtistId = providerArtistId?.takeIf { it.isNotBlank() },
            trackNumber = trackNumber,
            discNumber = discNumber,
            year = year,
            genres = parseGenres(genres),
            language = language?.takeIf { it.isNotBlank() },
            sourceProvider = sourceMeta?.sourceProvider?.let { ProviderFormatter.canonicalProviderId(it).ifBlank { it } },
            sourceTrackId = sourceMeta?.sourceTrackId
        )
    }

    private fun writeFallbackSourceMetaIfNeeded(
        pkg: DownloadPackage,
        requestedProvider: String,
        requestedItemId: String,
        capability: DownloadCapability.Downloadable,
        resolution: com.arclune.data.download.DownloadCapabilityResolution
    ) {
        val actualSourceProvider = capability.sourceProvider ?: resolution.fallbackSourceProvider
        val actualSourceTrackId = capability.sourceTrackId ?: resolution.fallbackSourceTrackId
        if (!capability.isFallback || actualSourceProvider.isNullOrBlank() || actualSourceTrackId.isNullOrBlank()) {
            return
        }
        DownloadPackage.writeSourceMetadata(
            pkg.sourceMetaFile,
            DownloadSourceMetadata(
                requestedProvider = requestedProvider,
                requestedItemId = requestedItemId,
                sourceProvider = actualSourceProvider,
                sourceTrackId = actualSourceTrackId,
                confidence = capability.matchConfidence ?: resolution.matchConfidence,
                isrcMatched = resolution.isrcMatched,
                fallbackUsed = true
            )
        )
    }

    private fun mergeMissingDownloadMetadata(
        existing: DownloadEntity,
        item: DiscoveryItem,
        metadata: com.arclune.domain.catalog.ExtractedCatalogMetadata,
        encodedGenres: String,
        resolvedSourceUrl: String? = null,
        replaceSourceUrl: Boolean = false
    ): DownloadEntity? {
        val nextSourceUrl = if (replaceSourceUrl && !resolvedSourceUrl.isNullOrBlank()) {
            resolvedSourceUrl
        } else {
            existing.sourceUrl?.takeIf { it.isNotBlank() } ?: resolvedSourceUrl?.takeIf { it.isNotBlank() }
        }
        val nextAlbum = existing.album?.takeIf { it.isNotBlank() } ?: item.album?.takeIf { it.isNotBlank() }
        val nextArtwork = existing.artworkUrl?.takeIf { it.isNotBlank() } ?: item.artworkUrl?.takeIf { it.isNotBlank() }
        val nextDuration = if (existing.durationMs > 0L) existing.durationMs else item.durationMs.coerceAtLeast(0L)
        val nextAlbumId = existing.providerAlbumId?.takeIf { it.isNotBlank() } ?: metadata.providerAlbumId
        val nextArtistId = existing.providerArtistId?.takeIf { it.isNotBlank() } ?: metadata.providerArtistId
        val nextTrackNum = if (existing.trackNumber > 0) existing.trackNumber else metadata.trackNumber
        val nextDiscNum = if (existing.discNumber > 0) existing.discNumber else metadata.discNumber
        val nextYear = if (existing.year > 0) existing.year else metadata.year
        val nextGenres = if (existing.genres.isNotBlank() && existing.genres != "[]") existing.genres else encodedGenres
        val nextLanguage = existing.language?.takeIf { it.isNotBlank() } ?: metadata.language

        val updated = existing.copy(
            sourceUrl = nextSourceUrl,
            album = nextAlbum,
            artworkUrl = nextArtwork,
            durationMs = nextDuration,
            providerAlbumId = nextAlbumId,
            providerArtistId = nextArtistId,
            trackNumber = nextTrackNum,
            discNumber = nextDiscNum,
            year = nextYear,
            genres = nextGenres,
            language = nextLanguage
        )
        return if (updated != existing) updated else null
    }

    private companion object {
        val sharedGson = Gson()

        fun parseGenres(raw: String): List<String> {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return emptyList()
            if (trimmed.startsWith("[")) {
                try {
                    val parsed = sharedGson.fromJson(trimmed, Array<String>::class.java)
                    if (parsed != null) {
                        return parsed.mapNotNull { it.trim().takeIf { g -> g.isNotBlank() } }
                            .distinctBy { it.lowercase() }
                    }
                } catch (_: Exception) {
                }
            }
            return trimmed.split(",", ";", "/", "|")
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .distinctBy { it.lowercase() }
        }
    }
}

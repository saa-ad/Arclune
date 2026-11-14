package com.arclune.data.download

import android.net.Uri
import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.core.model.MediaId
import com.arclune.data.db.DownloadDao
import com.arclune.data.db.DownloadEntity
import com.arclune.domain.model.DownloadStatus
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Resolves completed, valid ARCLUNE-owned downloads into first-class [Song] objects
 * with [SongSource.ARCLUNE_DOWNLOAD].
 *
 * Identity mapping (stable across restarts):
 *   [Song.id] = MediaId("download_${DownloadEntity.id}")
 *
 * Only [DownloadStatus.COMPLETED] entities whose destination file exists on disk are
 * emitted. All other statuses (QUEUED, DOWNLOADING, PAUSED, FAILED, CANCELLED) and
 * completed entries whose file has been deleted are excluded.
 *
 * No filesystem scan is performed; only the ARCLUNE-known download directory
 * (recorded in [DownloadEntity.destinationPath]) is checked.
 *
 * Network access is never required.
 */
@Singleton
class DownloadedMediaDataSource @Inject constructor(
    private val downloadDao: DownloadDao,
    @Dispatcher(ArcluneDispatchers.IO) private val ioDispatcher: CoroutineDispatcher
) {

    /**
     * Reactive stream of currently valid downloaded songs.
     * Emits a new list whenever the downloads table changes.
     */
    // Phase 1.1: toSong() performs File.exists/length probes plus a parent-chain
    // cover-dir walk per entity. Confined to IO so progress/status emissions
    // (which re-emit per download tick) never stat the filesystem on Main.
    fun observeDownloadedSongs(): Flow<List<Song>> =
        downloadDao.observeAll().map { entities ->
            entities.mapNotNull { it.toSong() }.deduplicateSongs()
        }.flowOn(ioDispatcher)

    /**
     * One-shot snapshot of currently valid downloaded songs.
     * Used for synchronous repository operations (search, album/artist derivation).
     */
    suspend fun getDownloadedSongs(): List<Song> = withContext(ioDispatcher) {
        val completed = downloadDao.getByStatuses(listOf(DownloadStatus.COMPLETED.name))
        completed.mapNotNull { it.toSong() }.deduplicateSongs()
    }

    suspend fun getDownloadDestinationFile(songId: MediaId): File? = withContext(ioDispatcher) {
        val downloadId = downloadIdFromSongId(songId) ?: return@withContext null
        val entity = downloadDao.getById(downloadId) ?: return@withContext null
        (com.arclune.core.util.FileUtils.resolveToFile(entity.destinationPath)
            ?: com.arclune.core.util.FileUtils.resolveToFile(entity.localAudioUri))?.takeIf { it.exists() }
    }

    /**
     * Returns the raw [DownloadEntity] for a download id, even when the local
     * file is missing or the status is not COMPLETED. Used by playlist/favorites
     * hydration to keep the item visible (with streaming fallback) instead of
     * silently dropping it. Membership and download state are independent.
     */
    suspend fun getDownloadEntity(downloadId: Long): DownloadEntity? = withContext(ioDispatcher) {
        downloadDao.getById(downloadId)
    }

    suspend fun getDownloadEntityByProvider(provider: String, providerItemId: String): DownloadEntity? = withContext(ioDispatcher) {
        downloadDao.findByProviderItem(provider, providerItemId)
    }

    suspend fun removeDownload(songId: MediaId, destinationPath: String? = null) = withContext(ioDispatcher) {
        val downloadId = downloadIdFromSongId(songId)
        if (downloadId != null) {
            downloadDao.delete(downloadId)
        } else if (destinationPath != null) {
            val all = downloadDao.getByStatuses(
                listOf("COMPLETED", "FAILED", "QUEUED", "DOWNLOADING", "PAUSED", "CANCELLED")
            )
            all.firstOrNull { it.destinationPath == destinationPath }?.let {
                downloadDao.delete(it.id)
            }
        }
    }

    /**
     * Presentation deduplication only: groups downloaded songs by aggressive normalized title and artist,
     * rendering only one representative Song object without modifying underlying physical files.
     */
    private fun List<Song>.deduplicateSongs(): List<Song> = deduplicateLibrarySongs(this)

    /**
     * Resolves a single [DownloadEntity] to a [Song], or null if:
     * - status is not COMPLETED
     * - destinationPath and localAudioUri are unresolvable
     * - the file does not exist on disk
     */
    private fun DownloadEntity.toSong(): Song? {
        // Only COMPLETED downloads enter the playable library
        if (status != DownloadStatus.COMPLETED.name) return null
        val file = com.arclune.core.util.FileUtils.resolveToFile(destinationPath)
            ?: com.arclune.core.util.FileUtils.resolveToFile(localAudioUri)
            ?: return null
        // Phase 1.3: a zero-byte file satisfies exists()/isFile but is never
        // playable — same bar the worker enforces before recording COMPLETED.
        if (!file.exists() || !file.isFile || file.length() <= 0L) return null

        // Stable identity: "download_${entity.id}" is deterministic across restarts
        val songId = MediaId("download_$id")
        val fileUri = localAudioUri?.let { Uri.parse(it) } ?: Uri.fromFile(file)
        val artUri = localArtworkUri?.let { Uri.parse(it) }
            ?: run {
                val coversDir = generateSequence(file.parentFile) { it.parentFile }
                    .map { File(it, "covers") }
                    .firstOrNull { it.exists() && it.isDirectory }
                val coverFile = coversDir?.let { File(it, "${providerItemId}.jpg") }
                if (coverFile != null && coverFile.exists() && coverFile.isFile && coverFile.length() > 0) {
                    Uri.fromFile(coverFile)
                } else null
            }
            ?: artworkUrl?.let { Uri.parse(it) }

        return Song(
            id = songId,
            title = title.ifBlank { file.nameWithoutExtension },
            artist = artist.ifBlank { "Unknown Artist" },
            album = album?.takeIf { it.isNotBlank() } ?: "Unknown Album",
            durationMs = if (durationMs > 0) durationMs else (totalBytes?.let { estimateDurationMs(it) } ?: 0L),
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = fileUri,
            artworkUri = artUri,
            lyricsUri = null,  // Phase 5 sidecar resolution would apply if a sidecar exists
            trackNumber = 0,
            year = 0,
            dateAdded = createdAt,
            sizeBytes = file.length(),
            displayName = file.name,
            relativePath = file.parent,
            // Retain provider identity so the track stays the same logical song across
            // Discover/Save/Favorites/Playlists. The uri is a local file (not Uri.EMPTY),
            // so SongResolver never re-resolves a network stream for a downloaded track.
            providerId = provider.takeIf { it.isNotBlank() },
            providerTrackId = providerItemId.takeIf { it.isNotBlank() }
        )
    }

    companion object {
        /**
         * Aggressive normalization: converts to lowercase and strips ALL non-alphanumeric characters.
         * Example: "Barsaat (Official)" becomes "barsaatofficial".
         */
        fun aggressiveNormalize(input: String): String {
            return input.lowercase().filter { it.isLetterOrDigit() }
        }

        /**
         * Aggressive presentation deduplication:
         * Groups songs by aggressive normalized title and artist (.contains() matching),
         * merging duplicate local files into one UI item without modifying underlying physical files.
         */
        fun deduplicateLibrarySongs(songs: List<Song>): List<Song> {
            val result = mutableListOf<Song>()
            for (song in songs) {
                val normTitle = aggressiveNormalize(song.title)
                val normArtist = aggressiveNormalize(song.artist)

                val matchIndex = result.indexOfFirst { existing ->
                    val exTitle = aggressiveNormalize(existing.title)
                    val exArtist = aggressiveNormalize(existing.artist)

                    val titleMatches = exTitle == normTitle ||
                        (exTitle.isNotEmpty() && normTitle.isNotEmpty() && (exTitle.contains(normTitle) || normTitle.contains(exTitle)))

                    val artistMatches = when {
                        exArtist.isEmpty() || normArtist.isEmpty() -> true
                        exArtist.contains(normArtist) || normArtist.contains(exArtist) -> true
                        else -> false
                    }

                    titleMatches && artistMatches
                }

                if (matchIndex == -1) {
                    result.add(song)
                } else {
                    val existing = result[matchIndex]
                    val preferNew = when {
                        song.source == SongSource.ARCLUNE_DOWNLOAD && existing.source != SongSource.ARCLUNE_DOWNLOAD -> true
                        song.artworkUri != null && existing.artworkUri == null -> true
                        song.durationMs > 0 && existing.durationMs == 0L -> true
                        else -> false
                    }
                    if (preferNew) {
                        result[matchIndex] = song
                    }
                }
            }
            return result
        }

        /**
         * Derives the stable [MediaId] for a downloaded song from its download DB id.
         * Use this wherever the identity relationship between DownloadEntity and Song is needed.
         */
        fun songIdForDownload(downloadId: Long): MediaId = MediaId("download_$downloadId")

        /**
         * Checks whether a [Song.id] belongs to a downloaded song.
         */
        fun isDownloadedSongId(id: MediaId): Boolean = id.value.startsWith("download_")

        /**
         * Extracts the download DB id from a downloaded song's [MediaId], or null if
         * the id does not follow the download convention.
         */
        fun downloadIdFromSongId(id: MediaId): Long? =
            if (id.value.startsWith("download_")) id.value.removePrefix("download_").toLongOrNull()
            else null

        /**
         * Very rough heuristic for duration when the download record has no duration metadata.
         * A null or negative result returns 0 (unknown duration).
         * This is only used when embedded metadata is unavailable.
         */
        private fun estimateDurationMs(fileSizeBytes: Long): Long {
            // 128 kbps mp3 ≈ 16000 bytes/sec — rough fallback only
            val bitsPerSecond = 128_000L
            val bytesPerSecond = bitsPerSecond / 8
            return if (fileSizeBytes > 0) (fileSizeBytes * 1000L) / bytesPerSecond else 0L
        }
    }
}

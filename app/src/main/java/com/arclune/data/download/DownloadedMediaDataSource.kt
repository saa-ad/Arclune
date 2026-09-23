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
    fun observeDownloadedSongs(): Flow<List<Song>> =
        downloadDao.observeAll().map { entities ->
            entities.mapNotNull { it.toSong() }
        }

    /**
     * One-shot snapshot of currently valid downloaded songs.
     * Used for synchronous repository operations (search, album/artist derivation).
     */
    suspend fun getDownloadedSongs(): List<Song> = withContext(ioDispatcher) {
        val completed = downloadDao.getByStatuses(listOf(DownloadStatus.COMPLETED.name))
        completed.mapNotNull { it.toSong() }
    }

    /**
     * Resolves a single [DownloadEntity] to a [Song], or null if:
     * - status is not COMPLETED
     * - destinationPath is null/blank
     * - the file does not exist on disk
     */
    private fun DownloadEntity.toSong(): Song? {
        // Only COMPLETED downloads enter the playable library
        if (status != DownloadStatus.COMPLETED.name) return null
        val path = destinationPath?.takeIf { it.isNotBlank() } ?: return null
        val file = File(path)
        if (!file.exists() || !file.isFile) return null

        // Stable identity: "download_${entity.id}" is deterministic across restarts
        val songId = MediaId("download_$id")
        val fileUri = Uri.fromFile(file)

        return Song(
            id = songId,
            title = title.ifBlank { file.nameWithoutExtension },
            artist = artist.ifBlank { "Unknown Artist" },
            album = album?.takeIf { it.isNotBlank() } ?: "Unknown Album",
            durationMs = totalBytes?.let { estimateDurationMs(it) } ?: 0L,
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = fileUri,
            artworkUri = null, // No embedded artwork extraction in Phase 10; falls back to existing placeholder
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

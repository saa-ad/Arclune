package com.arclune.data.repository

import com.arclune.core.model.MediaId
import com.arclune.data.db.FavoriteDao
import com.arclune.data.db.FavoriteEntity
import com.arclune.data.db.HistoryDao
import com.arclune.data.db.HistoryEntity
import com.arclune.data.db.PlaylistDao
import com.arclune.data.db.PlaylistEntity
import com.arclune.data.db.PlaylistSongDao
import com.arclune.data.download.DownloadedMediaDataSource
import com.arclune.data.sources.LocalMusicSource
import com.arclune.data.sources.SavedProviderTrackDataSource
import com.arclune.domain.model.Album
import com.arclune.domain.model.Artist
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.repository.MusicRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Unified music repository.
 *
 * The local unified library is:
 *   [LocalMusicSource] (MediaStore device songs, SongSource.DEVICE)
 *     UNION
 *   [DownloadedMediaDataSource] (completed ARCLUNE downloads, SongSource.ARCLUNE_DOWNLOAD)
 *     UNION
 *   [SavedProviderTrackDataSource] (saved provider tracks, SongSource.ARCLUNE_DOWNLOAD)
 *
 * MediaStore remains source of truth for device-owned music.
 * ARCLUNE download records remain source of truth for ARCLUNE-owned downloads.
 * Saved provider tracks remain source of truth for saved catalog entries.
 * Songs are never duplicated between sources: each source owns its identity space.
 */
@Singleton
class MusicRepositoryImpl @Inject constructor(
    private val localMusicSource: LocalMusicSource,
    private val downloadedMediaDataSource: DownloadedMediaDataSource,
    private val savedProviderTrackDataSource: SavedProviderTrackDataSource,
    private val favoriteDao: FavoriteDao,
    private val playlistDao: PlaylistDao,
    private val playlistSongDao: PlaylistSongDao,
    private val historyDao: HistoryDao
) : MusicRepository {

    // ── Unified song list (device + downloaded + saved provider tracks) ────────────

    /**
     * Reactive flow that emits the merged union of device songs, completed
     * ARCLUNE downloads, and saved provider tracks. Re-emits whenever any source changes.
     * Aggressively deduplicates local duplicates so they merge into a single UI item.
     */
    // Phase 1.1: the aggressive O(n²) dedupe runs per union emission. All
    // collectors are Main (stateIn(viewModelScope)), so without flowOn every
    // MediaStore/download/save change would sort the whole library on the UI
    // thread. Upstream sources already confine their own I/O to IO; the union
    // transform itself is CPU-bound and belongs on Default.
    override fun getSongs(): Flow<List<Song>> =
        combine(
            localMusicSource.observeSongs(),
            downloadedMediaDataSource.observeDownloadedSongs(),
            savedProviderTrackDataSource.observeSavedTracks()
        ) { deviceSongs, downloadedSongs, savedTracks ->
            DownloadedMediaDataSource.deduplicateLibrarySongs(deviceSongs + downloadedSongs + savedTracks)
        }.flowOn(Dispatchers.Default)

    override fun getAlbums(): Flow<List<Album>> =
        getSongs().map { songs ->
            LocalMusicSource.deriveAlbums(songs)
        }.flowOn(Dispatchers.Default)

    override fun getArtists(): Flow<List<Artist>> =
        getSongs().map { songs ->
            LocalMusicSource.deriveArtists(songs)
        }.flowOn(Dispatchers.Default)

    override fun searchSongs(query: String): Flow<List<Song>> =
        getSongs().map { songs ->
            LocalMusicSource.searchSongs(songs, query)
        }.flowOn(Dispatchers.Default)

    override fun getPlaylists(): Flow<List<Playlist>> =
        playlistDao.observePlaylistsWithCounts().map { list ->
            list.map { e ->
                Playlist(
                    id = e.id,
                    name = e.name,
                    songCount = e.songCount,
                    createdAt = e.createdAt,
                    coverPath = e.coverPath
                )
            }
        }

    override fun getPlaylistsWithCounts(): Flow<List<Playlist>> = getPlaylists()

    override fun getFavoriteSongIds(): Flow<Set<MediaId>> =
        favoriteDao.observeFavoriteIds().map { list -> list.map { MediaId(it) }.toSet() }

    /**
     * Recently played songs, resolved against the unified library so that
     * ARCLUNE downloads and saved provider tracks appear correctly in history surfaces.
     */
    // Phase 1.1: this map performs snapshot I/O (device/download/saved) plus a
    // full-library dedupe per history emission (i.e. on every played track).
    // Confined to IO so Main collectors never orchestrate that fan-in.
    override fun getRecentlyPlayedSongs(): Flow<List<Song>> =
        historyDao.observeRecentSongIds(50).map { ids ->
            if (ids.isEmpty()) emptyList()
            else {
                val device = try { localMusicSource.getSongs() } catch (_: Exception) { emptyList() }
                val downloaded = try { downloadedMediaDataSource.getDownloadedSongs() } catch (_: Exception) { emptyList() }
                val saved = try { savedProviderTrackDataSource.getSavedTracks() } catch (_: Exception) { emptyList() }
                val allSongs = DownloadedMediaDataSource.deduplicateLibrarySongs(device + downloaded + saved)
                val map = allSongs.associateBy { it.id.value }
                ids.mapNotNull { map[it] }
            }
        }.flowOn(Dispatchers.IO)

    override suspend fun toggleFavorite(songId: MediaId): Boolean {
        val id = songId.value
        return if (favoriteDao.isFavorite(id)) {
            favoriteDao.delete(id)
            false
        } else {
            favoriteDao.insert(FavoriteEntity(songId = id))
            true
        }
    }

    override suspend fun createPlaylist(name: String): Long {
        val trimmed = name.trim()
        require(trimmed.isNotBlank()) { "Playlist name cannot be blank" }
        return playlistDao.insert(PlaylistEntity(name = trimmed))
    }

    override suspend fun renamePlaylist(playlistId: Long, newName: String) {
        val trimmed = newName.trim()
        require(trimmed.isNotBlank()) { "Playlist name cannot be blank" }
        playlistDao.rename(playlistId, trimmed, System.currentTimeMillis())
    }

    override suspend fun deletePlaylist(playlistId: Long) {
        playlistDao.delete(playlistId)
    }

    override suspend fun updatePlaylistCover(playlistId: Long, coverPath: String?) {
        playlistDao.updateCoverPath(playlistId, coverPath, System.currentTimeMillis())
    }

    /**
     * Playlist songs resolved against the unified library (device + downloaded + saved provider tracks).
     * A stale reference (song deleted from device or download removed) is silently
     * dropped (mapNotNull), consistent with the existing Phase 7 behavior.
     */
    // Phase 1.1: map-building plus suspend stale-ref hydration per emission.
    // The inner DAO calls already hop to IO internally; flowOn keeps the
    // orchestration itself off the Main collector.
    override fun getPlaylistSongs(playlistId: Long): Flow<List<Song>> =
        combine(
            playlistSongDao.observeSongs(playlistId),
            getSongs()
        ) { playlistEntities, allSongs ->
            if (playlistEntities.isEmpty()) emptyList()
            else {
                val map = allSongs.associateBy { it.id.value }
                val providerTrackMap = allSongs.filter { it.providerTrackId != null }.associateBy { it.providerTrackId!! }
                val providerCompositeMap = allSongs.filter { it.providerId != null && it.providerTrackId != null }
                    .associateBy { "${it.providerId}:${it.providerTrackId}" }
                playlistEntities.mapNotNull { entity ->
                    map[entity.songId] ?: providerTrackMap[entity.songId] ?: providerCompositeMap[entity.songId]
                }
            }
        }.flowOn(Dispatchers.IO)

    suspend fun getPlaylistSongIds(playlistId: Long): List<String> =
        playlistSongDao.getSongs(playlistId).map { it.songId }

    override suspend fun addSongToPlaylist(playlistId: Long, songId: MediaId) {
        playlistSongDao.insertWithPosition(playlistId, songId.value)
    }

    override suspend fun removeSongFromPlaylist(playlistId: Long, songId: MediaId) {
        playlistSongDao.delete(playlistId, songId.value)
    }

    override suspend fun recordRecentlyPlayed(songId: MediaId) {
        historyDao.insert(HistoryEntity(songId = songId.value, playedAt = System.currentTimeMillis()))
    }

    override suspend fun clearHistory() {
        historyDao.clear()
    }

    override suspend fun isFavorite(songId: MediaId): Boolean = favoriteDao.isFavorite(songId.value)

    override fun observeIsFavorite(songId: MediaId): Flow<Boolean> = favoriteDao.observeIsFavorite(songId.value)

    override suspend fun deleteLocalSong(song: Song): Boolean = withContext(Dispatchers.IO) {
        try {
            // 1. Resolve local file path
            var targetFile: File? = null

            // Try uri if file:// scheme
            if (song.uri.scheme == "file") {
                song.uri.path?.let { p ->
                    val f = File(p)
                    if (f.exists()) targetFile = f
                }
            }

            // Try relativePath + displayName
            val dName = song.displayName
            if (targetFile == null && !dName.isNullOrBlank()) {
                val rel = song.relativePath
                if (!rel.isNullOrBlank()) {
                    val f = File(rel, dName)
                    if (f.exists()) targetFile = f
                }
            }

            // Try downloadedMediaDataSource destination
            if (targetFile == null) {
                targetFile = downloadedMediaDataSource.getDownloadDestinationFile(song.id)
            }

            val lyricsPath = if (song.lyricsUri?.scheme == "file") song.lyricsUri?.path else null

            // Extract IDs for downloads and saved provider tracks
            val downloadId = DownloadedMediaDataSource.downloadIdFromSongId(song.id)
            val savedTrackId = if (song.id.value.startsWith("saved_")) {
                song.id.value.removePrefix("saved_").toLongOrNull()
            } else {
                null
            }

            // 2. Room transaction covers: Song database row, Playlist-to-song relationships, Favorite relationships, History, and local File deletion
            playlistSongDao.deleteSongTransaction(
                songId = song.id.value,
                downloadId = downloadId,
                savedTrackId = savedTrackId,
                filePath = targetFile?.absolutePath,
                lyricsPath = lyricsPath
            )

            // Clear local music source cache so reactive Flow immediately reflects the deletion
            localMusicSource.clearCache()
            true
        } catch (e: Exception) {
            android.util.Log.e("MusicRepositoryImpl", "Failed to delete song ${song.id.value}", e)
            false
        }
    }
}

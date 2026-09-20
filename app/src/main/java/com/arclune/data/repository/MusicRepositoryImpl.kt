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
import com.arclune.domain.model.Album
import com.arclune.domain.model.Artist
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.repository.MusicRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Unified music repository.
 *
 * The local unified library is:
 *   [LocalMusicSource] (MediaStore device songs, SongSource.DEVICE)
 *     UNION
 *   [DownloadedMediaDataSource] (completed ARCLUNE downloads, SongSource.ARCLUNE_DOWNLOAD)
 *
 * MediaStore remains source of truth for device-owned music.
 * ARCLUNE download records remain source of truth for ARCLUNE-owned downloads.
 * Songs are never duplicated between sources: each source owns its identity space.
 */
@Singleton
class MusicRepositoryImpl @Inject constructor(
    private val localMusicSource: LocalMusicSource,
    private val downloadedMediaDataSource: DownloadedMediaDataSource,
    private val favoriteDao: FavoriteDao,
    private val playlistDao: PlaylistDao,
    private val playlistSongDao: PlaylistSongDao,
    private val historyDao: HistoryDao
) : MusicRepository {

    // ── Unified song list (device + downloaded) ───────────────────────────────

    /**
     * Reactive flow that emits the merged union of device songs and completed
     * ARCLUNE downloads. Re-emits whenever either source changes.
     *
     * Note: the current MediaStore source is a one-shot snapshot. The
     * DownloadedMediaDataSource is reactive (Room-backed). The combine
     * ensures a new emission on every download state change.
     */
    override fun getSongs(): Flow<List<Song>> =
        combine(
            flow { emit(localMusicSource.getSongs()) },
            downloadedMediaDataSource.observeDownloadedSongs()
        ) { deviceSongs, downloadedSongs ->
            deviceSongs + downloadedSongs
        }

    override fun getAlbums(): Flow<List<Album>> =
        getSongs().map { songs ->
            LocalMusicSource.deriveAlbums(songs)
        }

    override fun getArtists(): Flow<List<Artist>> =
        getSongs().map { songs ->
            LocalMusicSource.deriveArtists(songs)
        }

    override fun searchSongs(query: String): Flow<List<Song>> =
        getSongs().map { songs ->
            LocalMusicSource.searchSongs(songs, query)
        }

    override fun getPlaylists(): Flow<List<Playlist>> =
        playlistDao.observePlaylists().map { entities ->
            entities.map { e ->
                Playlist(id = e.id, name = e.name, songCount = 0, createdAt = e.createdAt)
            }
        }

    override fun getPlaylistsWithCounts(): Flow<List<Playlist>> = flow {
        playlistDao.observePlaylists().collect { entities ->
            val mapped = entities.map { e ->
                val count = try { playlistSongDao.count(e.id) } catch (_: Exception) { 0 }
                Playlist(id = e.id, name = e.name, songCount = count, createdAt = e.createdAt)
            }
            emit(mapped)
        }
    }

    override fun getFavoriteSongIds(): Flow<Set<MediaId>> =
        favoriteDao.observeFavoriteIds().map { list -> list.map { MediaId(it) }.toSet() }

    /**
     * Recently played songs, resolved against the unified library so that
     * ARCLUNE downloads appear correctly in history surfaces.
     */
    override fun getRecentlyPlayedSongs(): Flow<List<Song>> =
        historyDao.observeRecentSongIds(50).map { ids ->
            if (ids.isEmpty()) emptyList()
            else {
                val device = try { localMusicSource.getSongs() } catch (_: Exception) { emptyList() }
                val downloaded = try { downloadedMediaDataSource.getDownloadedSongs() } catch (_: Exception) { emptyList() }
                val allSongs = device + downloaded
                val map = allSongs.associateBy { it.id.value }
                ids.mapNotNull { map[it] }
            }
        }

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

    /**
     * Playlist songs resolved against the unified library (device + downloaded).
     * A stale reference (song deleted from device or download removed) is silently
     * dropped (mapNotNull), consistent with the existing Phase 7 behavior.
     */
    override fun getPlaylistSongs(playlistId: Long): Flow<List<Song>> =
        combine(
            playlistSongDao.observeSongs(playlistId),
            downloadedMediaDataSource.observeDownloadedSongs()
        ) { playlistEntities, downloadedSongs ->
            if (playlistEntities.isEmpty()) emptyList()
            else {
                val device = try { localMusicSource.getSongs() } catch (_: Exception) { emptyList() }
                val allSongs = device + downloadedSongs
                val map = allSongs.associateBy { it.id.value }
                playlistEntities.mapNotNull { map[it.songId] }
            }
        }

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
}

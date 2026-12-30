package com.arclune.domain.repository

import com.arclune.core.model.MediaId
import com.arclune.domain.model.Album
import com.arclune.domain.model.Artist
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import kotlinx.coroutines.flow.Flow

interface MusicRepository {
    fun getSongs(): Flow<List<Song>>
    fun getAlbums(): Flow<List<Album>>
    fun getArtists(): Flow<List<Artist>>
    fun getPlaylists(): Flow<List<Playlist>>
    fun getPlaylistsWithCounts(): Flow<List<Playlist>>
    fun getFavoriteSongIds(): Flow<Set<MediaId>>
    fun getRecentlyPlayedSongs(): Flow<List<Song>>
    fun searchSongs(query: String): Flow<List<Song>>
    fun getPlaylistSongs(playlistId: Long): Flow<List<Song>>

    suspend fun isFavorite(songId: MediaId): Boolean
    fun observeIsFavorite(songId: MediaId): Flow<Boolean>
    suspend fun toggleFavorite(songId: MediaId): Boolean
    suspend fun createPlaylist(name: String): Long
    suspend fun renamePlaylist(playlistId: Long, newName: String)
    suspend fun deletePlaylist(playlistId: Long)
    suspend fun addSongToPlaylist(playlistId: Long, songId: MediaId)
    suspend fun addSongsToPlaylist(playlistId: Long, songIds: List<MediaId>) {
        for (id in songIds) {
            addSongToPlaylist(playlistId, id)
        }
    }
    suspend fun removeSongFromPlaylist(playlistId: Long, songId: MediaId)
    suspend fun reorderPlaylistSongs(playlistId: Long, orderedSongIds: List<MediaId>) {}
    suspend fun recordRecentlyPlayed(songId: MediaId)
    suspend fun clearHistory()
    suspend fun updatePlaylistCover(playlistId: Long, coverPath: String?) {}
    suspend fun deleteLocalSong(song: Song): Boolean = false
    suspend fun getEquivalentSongIds(songId: MediaId): Set<String> = setOf(songId.value)
}

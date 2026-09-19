package com.arclune.data.repository

import com.arclune.core.model.MediaId
import com.arclune.data.sources.LocalMusicSource
import com.arclune.domain.model.Album
import com.arclune.domain.model.Artist
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.repository.MusicRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MusicRepositoryImpl @Inject constructor(
    private val localMusicSource: LocalMusicSource
) : MusicRepository {

    override fun getSongs(): Flow<List<Song>> = flow {
        emit(localMusicSource.getSongs())
    }

    override fun getAlbums(): Flow<List<Album>> = flow {
        emit(localMusicSource.getAlbums())
    }

    override fun getArtists(): Flow<List<Artist>> = flow {
        emit(localMusicSource.getArtists())
    }

    override fun searchSongs(query: String): Flow<List<Song>> = flow {
        emit(localMusicSource.search(query))
    }

    override fun getPlaylists(): Flow<List<Playlist>> = flowOf(emptyList())

    override fun getFavoriteSongIds(): Flow<Set<MediaId>> = flowOf(emptySet())

    override fun getRecentlyPlayedSongs(): Flow<List<Song>> = flowOf(emptyList())

    override suspend fun toggleFavorite(songId: MediaId): Boolean = false

    override suspend fun createPlaylist(name: String): Long = -1L

    override suspend fun addSongToPlaylist(playlistId: Long, songId: MediaId) {}

    override suspend fun removeSongFromPlaylist(playlistId: Long, songId: MediaId) {}

    override suspend fun recordRecentlyPlayed(songId: MediaId) {}
}

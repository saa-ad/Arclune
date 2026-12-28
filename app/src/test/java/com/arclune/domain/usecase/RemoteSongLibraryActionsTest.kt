package com.arclune.domain.usecase

import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.arclune.core.model.MediaId
import com.arclune.data.db.ArcluneDatabase
import com.arclune.data.sources.SavedProviderTrackDataSource
import com.arclune.domain.model.Album
import com.arclune.domain.model.Artist
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.repository.MusicRepository
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RemoteSongLibraryActionsTest {

    private lateinit var db: ArcluneDatabase
    private lateinit var savedDataSource: SavedProviderTrackDataSource
    private lateinit var fakeMusicRepo: RecordingMusicRepository

    private class RecordingMusicRepository : MusicRepository {
        val favorites = linkedSetOf<String>()
        val playlistAdditions = mutableListOf<Pair<Long, String>>()
        var nextPlaylistId = 10L

        override fun getSongs(): Flow<List<Song>> = emptyFlow()
        override fun getAlbums(): Flow<List<Album>> = emptyFlow()
        override fun getArtists(): Flow<List<Artist>> = emptyFlow()
        override fun getPlaylists(): Flow<List<Playlist>> = emptyFlow()
        override fun getPlaylistsWithCounts(): Flow<List<Playlist>> = emptyFlow()
        override fun getFavoriteSongIds(): Flow<Set<MediaId>> = MutableStateFlow(favorites.map(::MediaId).toSet())
        override fun getRecentlyPlayedSongs(): Flow<List<Song>> = emptyFlow()
        override fun searchSongs(query: String): Flow<List<Song>> = emptyFlow()
        override fun getPlaylistSongs(playlistId: Long): Flow<List<Song>> = emptyFlow()
        override suspend fun isFavorite(songId: MediaId): Boolean = songId.value in favorites
        override fun observeIsFavorite(songId: MediaId): Flow<Boolean> = MutableStateFlow(songId.value in favorites)

        override suspend fun toggleFavorite(songId: MediaId): Boolean {
            return if (favorites.remove(songId.value)) false else {
                favorites.add(songId.value)
                true
            }
        }

        override suspend fun createPlaylist(name: String): Long = nextPlaylistId++
        override suspend fun renamePlaylist(playlistId: Long, newName: String) {}
        override suspend fun deletePlaylist(playlistId: Long) {}
        override suspend fun addSongToPlaylist(playlistId: Long, songId: MediaId) {
            playlistAdditions += playlistId to songId.value
        }
        override suspend fun removeSongFromPlaylist(playlistId: Long, songId: MediaId) {}
        override suspend fun recordRecentlyPlayed(songId: MediaId) {}
        override suspend fun clearHistory() {}
    }

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            ArcluneDatabase::class.java
        ).allowMainThreadQueries().build()
        savedDataSource = SavedProviderTrackDataSource(
            db.savedProviderTrackDao(),
            emptyList(),
            Dispatchers.Unconfined
        )
        fakeMusicRepo = RecordingMusicRepository()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun remoteStreamableTrack_persistsThroughSavedProviderTracksBeforeFavoriteAndPlaylist() = runTest {
        val remoteSong = Song(
            id = MediaId("online:audius:trk-42"),
            title = "Midnight",
            artist = "Echo",
            album = "Afterhours",
            durationMs = 210_000L,
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.EMPTY,
            providerId = "audius",
            providerTrackId = "trk-42"
        )
        val favoriteProviderUseCase = FavoriteProviderTrackUseCase(savedDataSource, fakeMusicRepo)
        val addProviderUseCase = AddProviderTrackToPlaylistUseCase(savedDataSource, fakeMusicRepo)

        val favResult = RemoteSongLibraryActions.toggleFavorite(
            song = remoteSong,
            musicRepository = fakeMusicRepo,
            toggleFavoriteUseCase = ToggleFavoriteUseCase(fakeMusicRepo),
            favoriteProviderTrackUseCase = favoriteProviderUseCase
        )

        assertThat(favResult).isTrue()
        val savedTracks = savedDataSource.getSavedTracks()
        assertThat(savedTracks).hasSize(1)
        val savedId = savedTracks.single().id.value
        assertThat(savedId).startsWith("saved_")
        assertThat(fakeMusicRepo.favorites).containsExactly(savedId)

        RemoteSongLibraryActions.addSongToPlaylist(
            playlistId = 5L,
            song = remoteSong,
            addSongToPlaylistUseCase = AddSongToPlaylistUseCase(fakeMusicRepo),
            addProviderTrackToPlaylistUseCase = addProviderUseCase
        )
        assertThat(savedDataSource.getSavedTracks()).hasSize(1) // deduped, never duplicated
        assertThat(fakeMusicRepo.playlistAdditions).containsExactly(5L to savedId)
    }

    @Test
    fun previewOnlyTrack_isNeverPromotedToSavedTracksFavoritesOrPlaylists() = runTest {
        val previewSong = Song(
            id = MediaId("preview:itunes:9001"),
            title = "30s Preview",
            artist = "Sample Artist",
            album = "Sample Album",
            durationMs = 30_000L,
            source = SongSource.PREVIEW,
            uri = Uri.parse("https://example.com/preview.m4a"),
            providerId = "itunes",
            providerTrackId = "9001"
        )
        val fav = RemoteSongLibraryActions.toggleFavorite(
            song = previewSong,
            musicRepository = fakeMusicRepo,
            toggleFavoriteUseCase = ToggleFavoriteUseCase(fakeMusicRepo),
            favoriteProviderTrackUseCase = FavoriteProviderTrackUseCase(savedDataSource, fakeMusicRepo)
        )
        RemoteSongLibraryActions.addSongToPlaylist(
            playlistId = 3L,
            song = previewSong,
            addSongToPlaylistUseCase = AddSongToPlaylistUseCase(fakeMusicRepo),
            addProviderTrackToPlaylistUseCase = AddProviderTrackToPlaylistUseCase(savedDataSource, fakeMusicRepo)
        )

        assertThat(fav).isFalse()
        assertThat(savedDataSource.getSavedTracks()).isEmpty()
        assertThat(fakeMusicRepo.favorites).isEmpty()
        assertThat(fakeMusicRepo.playlistAdditions).isEmpty()
    }

    @Test
    fun localSong_preservesExistingFavoriteAndPlaylistPaths() = runTest {
        val localSong = Song(
            id = MediaId("media_77"),
            title = "Device Track",
            artist = "Local Artist",
            album = "Local Album",
            durationMs = 180_000L,
            source = SongSource.DEVICE,
            uri = Uri.parse("content://media/external/audio/media/77")
        )
        val fav = RemoteSongLibraryActions.toggleFavorite(
            song = localSong,
            musicRepository = fakeMusicRepo,
            toggleFavoriteUseCase = ToggleFavoriteUseCase(fakeMusicRepo),
            favoriteProviderTrackUseCase = FavoriteProviderTrackUseCase(savedDataSource, fakeMusicRepo)
        )
        RemoteSongLibraryActions.createPlaylistAndAddSong(
            name = "Local Mix",
            song = localSong,
            createPlaylistUseCase = CreatePlaylistUseCase(fakeMusicRepo),
            addSongToPlaylistUseCase = AddSongToPlaylistUseCase(fakeMusicRepo),
            addProviderTrackToPlaylistUseCase = AddProviderTrackToPlaylistUseCase(savedDataSource, fakeMusicRepo)
        )

        assertThat(fav).isTrue()
        assertThat(savedDataSource.getSavedTracks()).isEmpty()
        assertThat(fakeMusicRepo.favorites).containsExactly("media_77")
        assertThat(fakeMusicRepo.playlistAdditions).containsExactly(10L to "media_77")
    }
}

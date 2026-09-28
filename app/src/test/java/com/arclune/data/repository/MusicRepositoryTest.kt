package com.arclune.data.repository

import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.data.db.FavoriteDao
import com.arclune.data.db.HistoryDao
import com.arclune.data.db.PlaylistDao
import com.arclune.data.db.PlaylistSongDao
import com.arclune.data.download.DownloadedMediaDataSource
import com.arclune.data.sources.LocalMusicSource
import com.arclune.data.sources.SavedProviderTrackDataSource
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito
import org.mockito.kotlin.whenever

class MusicRepositoryTest {

    private val dummyUri: Uri = Mockito.mock(Uri::class.java)
    private lateinit var localMusicSource: LocalMusicSource
    private lateinit var downloadedMediaDataSource: DownloadedMediaDataSource
    private lateinit var savedProviderTrackDataSource: SavedProviderTrackDataSource
    private lateinit var repository: MusicRepositoryImpl
    private lateinit var favoriteDao: FavoriteDao
    private lateinit var playlistDao: PlaylistDao
    private lateinit var playlistSongDao: PlaylistSongDao
    private lateinit var historyDao: HistoryDao

    private lateinit var testSongs: List<Song>

    @Before
    fun setUp() {
        testSongs = listOf(
            Song(
                id = MediaId("1"),
                title = "Aura",
                artist = "Bicep",
                album = "Bicep",
                durationMs = 210000L,
                source = SongSource.DEVICE,
                uri = dummyUri,
                year = 2017
            ),
            Song(
                id = MediaId("2"),
                title = "Glue",
                artist = "Bicep",
                album = "Bicep",
                durationMs = 240000L,
                source = SongSource.DEVICE,
                uri = dummyUri,
                year = 2017
            ),
            Song(
                id = MediaId("3"),
                title = "Midnight City",
                artist = "M83",
                album = "Hurry Up",
                durationMs = 244000L,
                source = SongSource.DEVICE,
                uri = dummyUri,
                year = 2011
            )
        )
        localMusicSource = LocalMusicSource(testSongs)
        downloadedMediaDataSource = Mockito.mock(DownloadedMediaDataSource::class.java)
        savedProviderTrackDataSource = Mockito.mock(SavedProviderTrackDataSource::class.java)
        favoriteDao = Mockito.mock(FavoriteDao::class.java)
        playlistDao = Mockito.mock(PlaylistDao::class.java)
        playlistSongDao = Mockito.mock(PlaylistSongDao::class.java)
        historyDao = Mockito.mock(HistoryDao::class.java)

        // Default stubs for empty state
        whenever(favoriteDao.observeFavoriteIds()).thenReturn(flowOf(emptyList()))
        whenever(historyDao.observeRecentSongIds(50)).thenReturn(flowOf(emptyList()))
        whenever(playlistDao.observePlaylists()).thenReturn(flowOf(emptyList()))
        whenever(playlistDao.observePlaylistsWithCounts()).thenReturn(flowOf(emptyList()))
        // Phase 10: default stub — no downloaded songs, so existing tests see only device songs
        whenever(downloadedMediaDataSource.observeDownloadedSongs()).thenReturn(flowOf(emptyList()))
        // Default stub — no saved provider tracks
        whenever(savedProviderTrackDataSource.observeSavedTracks()).thenReturn(flowOf(emptyList()))
        runTest { whenever(savedProviderTrackDataSource.getSavedTracks()).thenReturn(emptyList()) }

        repository = MusicRepositoryImpl(localMusicSource, downloadedMediaDataSource, savedProviderTrackDataSource, favoriteDao, playlistDao, playlistSongDao, historyDao)
    }

    @Test
    fun getSongs_emitsAllSongsFromSource() = runTest {
        val songs = repository.getSongs().first()
        assertThat(songs).hasSize(3)
        assertThat(songs.map { it.title }).containsExactly("Aura", "Glue", "Midnight City")
    }

    @Test
    fun getAlbums_emitsDerivedAlbums() = runTest {
        val albums = repository.getAlbums().first()
        assertThat(albums).hasSize(2)
        assertThat(albums.map { it.title }).containsExactly("Bicep", "Hurry Up")
    }

    @Test
    fun getArtists_emitsDerivedArtists() = runTest {
        val artists = repository.getArtists().first()
        assertThat(artists).hasSize(2)
        assertThat(artists.map { it.name }).containsExactly("Bicep", "M83")
    }

    @Test
    fun searchSongs_returnsMatchingSongsOnly() = runTest {
        val results = repository.searchSongs("Glue").first()
        assertThat(results).hasSize(1)
        assertThat(results.first().title).isEqualTo("Glue")

        val artistResults = repository.searchSongs("Bicep").first()
        assertThat(artistResults).hasSize(2)
    }

    @Test
    fun getFavoritesAndHistory_emitEmptyDefaultsInPhase2() = runTest {
        assertThat(repository.getFavoriteSongIds().first()).isEmpty()
        assertThat(repository.getRecentlyPlayedSongs().first()).isEmpty()
        // toggleFavorite with mocked DAO isFavorite=false will insert and return true
        whenever(favoriteDao.isFavorite("1")).thenReturn(false)
        assertThat(repository.toggleFavorite(MediaId("1"))).isTrue()
    }
}

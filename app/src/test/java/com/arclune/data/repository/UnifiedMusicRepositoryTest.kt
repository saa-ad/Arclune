package com.arclune.data.repository

import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.data.db.FavoriteDao
import com.arclune.data.db.HistoryDao
import com.arclune.data.db.PlaylistDao
import com.arclune.data.db.PlaylistSongDao
import com.arclune.data.db.PlaylistSongEntity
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

/**
 * Phase 10 tests for the unified [MusicRepositoryImpl].
 *
 * Verifies:
 * - Device + downloaded song union in getSongs / getAlbums / getArtists
 * - Search includes downloaded songs (offline capable)
 * - Source identity is preserved (DEVICE vs ARCLUNE_DOWNLOAD)
 * - No duplicates between sources
 * - Recently played songs include downloaded songs
 * - Playlist songs include downloaded songs
 * - Stale/missing download references are silently dropped
 * - No network access required (DownloadedMediaDataSource is fully mocked)
 */
class UnifiedMusicRepositoryTest {

    private val dummyUri: Uri = Mockito.mock(Uri::class.java)
    private lateinit var localMusicSource: LocalMusicSource
    private lateinit var downloadedMediaDataSource: DownloadedMediaDataSource
    private lateinit var savedProviderTrackDataSource: SavedProviderTrackDataSource
    private lateinit var repository: MusicRepositoryImpl
    private lateinit var favoriteDao: FavoriteDao
    private lateinit var playlistDao: PlaylistDao
    private lateinit var playlistSongDao: PlaylistSongDao
    private lateinit var historyDao: HistoryDao

    private val deviceSong1 = Song(
        id = MediaId("1"),
        title = "Aura",
        artist = "Bicep",
        album = "Bicep",
        durationMs = 210000L,
        source = SongSource.DEVICE,
        uri = dummyUri
    )

    private val deviceSong2 = Song(
        id = MediaId("2"),
        title = "Glue",
        artist = "Bicep",
        album = "Bicep",
        durationMs = 240000L,
        source = SongSource.DEVICE,
        uri = dummyUri
    )

    private val downloadedSong = Song(
        id = MediaId("download_10"),
        title = "Offline Track",
        artist = "Offline Artist",
        album = "Offline Album",
        durationMs = 180000L,
        source = SongSource.ARCLUNE_DOWNLOAD,
        uri = dummyUri
    )

    @Before
    fun setUp() {
        localMusicSource = LocalMusicSource(listOf(deviceSong1, deviceSong2))
        downloadedMediaDataSource = Mockito.mock(DownloadedMediaDataSource::class.java)
        savedProviderTrackDataSource = Mockito.mock(SavedProviderTrackDataSource::class.java)
        favoriteDao = Mockito.mock(FavoriteDao::class.java)
        playlistDao = Mockito.mock(PlaylistDao::class.java)
        playlistSongDao = Mockito.mock(PlaylistSongDao::class.java)
        historyDao = Mockito.mock(HistoryDao::class.java)

        whenever(favoriteDao.observeFavoriteIds()).thenReturn(flowOf(emptyList()))
        whenever(historyDao.observeRecentSongIds(50)).thenReturn(flowOf(emptyList()))
        whenever(playlistDao.observePlaylists()).thenReturn(flowOf(emptyList()))
        whenever(playlistDao.observePlaylistsWithCounts()).thenReturn(flowOf(emptyList()))
        whenever(downloadedMediaDataSource.observeDownloadedSongs())
            .thenReturn(flowOf(listOf(downloadedSong)))
        whenever(savedProviderTrackDataSource.observeSavedTracks()).thenReturn(flowOf(emptyList()))
        runTest { whenever(savedProviderTrackDataSource.getSavedTracks()).thenReturn(emptyList()) }

        repository = MusicRepositoryImpl(
            localMusicSource,
            downloadedMediaDataSource,
            savedProviderTrackDataSource,
            favoriteDao,
            playlistDao,
            playlistSongDao,
            historyDao
        )
    }

    // ── getSongs() — unified union ─────────────────────────────────────────────

    @Test
    fun getSongs_includesDeviceAndDownloadedSongs() = runTest {
        val songs = repository.getSongs().first()

        assertThat(songs).hasSize(3)
        val ids = songs.map { it.id.value }
        assertThat(ids).contains("1")
        assertThat(ids).contains("2")
        assertThat(ids).contains("download_10")
    }

    @Test
    fun getSongs_preservesSourceIdentity() = runTest {
        val songs = repository.getSongs().first()

        val device = songs.filter { it.source == SongSource.DEVICE }
        val downloaded = songs.filter { it.source == SongSource.ARCLUNE_DOWNLOAD }

        assertThat(device).hasSize(2)
        assertThat(downloaded).hasSize(1)
    }

    @Test
    fun getSongs_noDownloads_returnsDeviceSongsOnly() = runTest {
        whenever(downloadedMediaDataSource.observeDownloadedSongs())
            .thenReturn(flowOf(emptyList()))

        val repo = MusicRepositoryImpl(
            localMusicSource,
            downloadedMediaDataSource,
            savedProviderTrackDataSource,
            favoriteDao,
            playlistDao,
            playlistSongDao,
            historyDao
        )
        val songs = repo.getSongs().first()

        assertThat(songs).hasSize(2)
        assertThat(songs.all { it.source == SongSource.DEVICE }).isTrue()
    }

    // ── getAlbums() — includes download albums ────────────────────────────────

    @Test
    fun getAlbums_includesAlbumFromDownloadedSong() = runTest {
        val albums = repository.getAlbums().first()
        val albumNames = albums.map { it.title }

        // "Bicep" from device, "Offline Album" from downloaded
        assertThat(albumNames).contains("Offline Album")
    }

    // ── getArtists() — includes download artists ──────────────────────────────

    @Test
    fun getArtists_includesArtistFromDownloadedSong() = runTest {
        val artists = repository.getArtists().first()
        val artistNames = artists.map { it.name }

        assertThat(artistNames).contains("Offline Artist")
    }

    // ── searchSongs() — offline search across both sources ───────────────────

    @Test
    fun searchSongs_findsDownloadedSong_noNetworkNeeded() = runTest {
        val results = repository.searchSongs("Offline").first()

        assertThat(results).hasSize(1)
        assertThat(results[0].id).isEqualTo(MediaId("download_10"))
        assertThat(results[0].source).isEqualTo(SongSource.ARCLUNE_DOWNLOAD)
    }

    @Test
    fun searchSongs_findsDeviceSong() = runTest {
        val results = repository.searchSongs("Aura").first()

        assertThat(results).hasSize(1)
        assertThat(results[0].source).isEqualTo(SongSource.DEVICE)
    }

    @Test
    fun searchSongs_crossSource_findsAll() = runTest {
        // "Bicep" matches device songs; "Offline" matches downloaded
        val bicepResults = repository.searchSongs("Bicep").first()
        assertThat(bicepResults).hasSize(2)
        assertThat(bicepResults.all { it.source == SongSource.DEVICE }).isTrue()

        val offlineResults = repository.searchSongs("Offline").first()
        assertThat(offlineResults).hasSize(1)
        assertThat(offlineResults[0].source).isEqualTo(SongSource.ARCLUNE_DOWNLOAD)
    }

    // ── getRecentlyPlayedSongs() — downloaded songs appear in history ─────────

    @Test
    fun getRecentlyPlayedSongs_resolvesDdownloadedSongFromHistory() = runTest {
        whenever(historyDao.observeRecentSongIds(50))
            .thenReturn(flowOf(listOf("download_10")))
        whenever(downloadedMediaDataSource.getDownloadedSongs())
            .thenReturn(listOf(downloadedSong))

        val recent = repository.getRecentlyPlayedSongs().first()

        assertThat(recent).hasSize(1)
        assertThat(recent[0].source).isEqualTo(SongSource.ARCLUNE_DOWNLOAD)
        assertThat(recent[0].title).isEqualTo("Offline Track")
    }

    @Test
    fun getRecentlyPlayedSongs_resolvesDeviceSongFromHistory() = runTest {
        whenever(historyDao.observeRecentSongIds(50))
            .thenReturn(flowOf(listOf("1")))
        whenever(downloadedMediaDataSource.getDownloadedSongs())
            .thenReturn(emptyList())

        val recent = repository.getRecentlyPlayedSongs().first()

        assertThat(recent).hasSize(1)
        assertThat(recent[0].title).isEqualTo("Aura")
        assertThat(recent[0].source).isEqualTo(SongSource.DEVICE)
    }

    @Test
    fun getRecentlyPlayedSongs_staleHistoryId_dropsGracefully() = runTest {
        whenever(historyDao.observeRecentSongIds(50))
            .thenReturn(flowOf(listOf("stale_nonexistent_id")))
        whenever(downloadedMediaDataSource.getDownloadedSongs())
            .thenReturn(emptyList())

        val recent = repository.getRecentlyPlayedSongs().first()

        // Stale id not found in any source → silently dropped
        assertThat(recent).isEmpty()
    }

    // ── getPlaylistSongs() — mixed device + downloaded playlists ─────────────

    @Test
    fun getPlaylistSongs_resolvesMixedPlaylist() = runTest {
        val entries = listOf(
            PlaylistSongEntity(playlistId = 1L, songId = "1", position = 0),
            PlaylistSongEntity(playlistId = 1L, songId = "download_10", position = 1)
        )
        whenever(playlistSongDao.observeSongs(1L)).thenReturn(flowOf(entries))
        whenever(downloadedMediaDataSource.observeDownloadedSongs())
            .thenReturn(flowOf(listOf(downloadedSong)))

        val repo = MusicRepositoryImpl(
            localMusicSource,
            downloadedMediaDataSource,
            savedProviderTrackDataSource,
            favoriteDao,
            playlistDao,
            playlistSongDao,
            historyDao
        )

        val songs = repo.getPlaylistSongs(1L).first()

        assertThat(songs).hasSize(2)
        val sources = songs.map { it.source }
        assertThat(sources).contains(SongSource.DEVICE)
        assertThat(sources).contains(SongSource.ARCLUNE_DOWNLOAD)
    }

    @Test
    fun getPlaylistSongs_staleDownloadReference_dropsGracefully() = runTest {
        val entries = listOf(
            PlaylistSongEntity(playlistId = 2L, songId = "download_999", position = 0)
        )
        whenever(playlistSongDao.observeSongs(2L)).thenReturn(flowOf(entries))
        whenever(downloadedMediaDataSource.observeDownloadedSongs())
            .thenReturn(flowOf(emptyList())) // download_999 no longer valid

        val repo = MusicRepositoryImpl(
            localMusicSource,
            downloadedMediaDataSource,
            savedProviderTrackDataSource,
            favoriteDao,
            playlistDao,
            playlistSongDao,
            historyDao
        )

        val songs = repo.getPlaylistSongs(2L).first()

        // Stale reference silently dropped — no crash, no phantom songs
        assertThat(songs).isEmpty()
    }

    // ── No duplicates between sources ─────────────────────────────────────────

    @Test
    fun getSongs_noDuplicatesBetweenSources() = runTest {
        val songs = repository.getSongs().first()
        val ids = songs.map { it.id.value }

        assertThat(ids).containsNoDuplicates()
    }

    // ── Streamed-song parity: saved tracks join library + history ───────────

    private fun savedStreamSong() = Song(
        id = MediaId("saved_7"),
        title = "Jam Track",
        artist = "Artist",
        album = "Album",
        durationMs = 180000L,
        source = SongSource.ARCLUNE_DOWNLOAD,
        uri = dummyUri,
        providerId = "jamendo",
        providerTrackId = "j1"
    )

    private fun downloadedSameSong() = Song(
        id = MediaId("download_11"),
        title = "Jam Track",
        artist = "Artist",
        album = "Album",
        durationMs = 180000L,
        source = SongSource.ARCLUNE_DOWNLOAD,
        uri = dummyUri,
        providerId = "jamendo",
        providerTrackId = "j1"
    )

    @Test
    fun getSongs_savedStreamJoinsLibraryArtistAndAlbum() = runTest {
        whenever(savedProviderTrackDataSource.observeSavedTracks())
            .thenReturn(flowOf(listOf(savedStreamSong())))

        val songs = repository.getSongs().first()
        assertThat(songs.map { it.id.value }).contains("saved_7")

        val artists = repository.getArtists().first()
        assertThat(artists.map { it.name }).contains("Artist")

        val albums = repository.getAlbums().first()
        assertThat(albums.map { it.title }).contains("Album")
    }

    @Test
    fun getRecentlyPlayedSongs_savedStreamIdResolvesDirectly() = runTest {
        whenever(historyDao.observeRecentSongIds(50))
            .thenReturn(flowOf(listOf("saved_7")))
        whenever(downloadedMediaDataSource.getDownloadedSongs())
            .thenReturn(emptyList())
        whenever(savedProviderTrackDataSource.getSavedTracks())
            .thenReturn(listOf(savedStreamSong()))

        val recent = repository.getRecentlyPlayedSongs().first()

        assertThat(recent).hasSize(1)
        assertThat(recent[0].id.value).isEqualTo("saved_7")
    }

    @Test
    fun getRecentlyPlayedSongs_savedIdSurvivesLaterDownload() = runTest {
        // Stream recorded as saved_7; the same song is downloaded afterwards.
        // Library dedupe prefers the download representative — history must
        // follow it instead of dropping the row (same logical song).
        whenever(historyDao.observeRecentSongIds(50))
            .thenReturn(flowOf(listOf("saved_7")))
        whenever(downloadedMediaDataSource.getDownloadedSongs())
            .thenReturn(listOf(downloadedSameSong()))
        whenever(savedProviderTrackDataSource.getSavedTracks())
            .thenReturn(listOf(savedStreamSong()))
        whenever(savedProviderTrackDataSource.getSavedTrackById(7L))
            .thenReturn(savedStreamSong())

        val recent = repository.getRecentlyPlayedSongs().first()

        assertThat(recent).hasSize(1)
        assertThat(recent[0].id.value).isEqualTo("download_11")
        assertThat(recent[0].title).isEqualTo("Jam Track")
    }

    @Test
    fun getRecentlyPlayedSongs_transientStreamIdResolvesByProviderIdentity() = runTest {
        whenever(historyDao.observeRecentSongIds(50))
            .thenReturn(flowOf(listOf("full:jamendo:j1")))
        whenever(downloadedMediaDataSource.getDownloadedSongs())
            .thenReturn(emptyList())
        whenever(savedProviderTrackDataSource.getSavedTracks())
            .thenReturn(listOf(savedStreamSong()))

        val recent = repository.getRecentlyPlayedSongs().first()

        assertThat(recent).hasSize(1)
        assertThat(recent[0].id.value).isEqualTo("saved_7")
    }

    @Test
    fun getRecentlyPlayedSongs_duplicateHistoryEntriesForSameDownloadedSong_deduplicatedToSingleEntry() = runTest {
        // Reproduces release crash: song was played both as a download ("download_11")
        // and earlier as a saved stream ("saved_7"). Both resolve to "download_11".
        // Must emit only ONE instance of "download_11" so LazyColumn keys never collide.
        whenever(historyDao.observeRecentSongIds(50))
            .thenReturn(flowOf(listOf("download_11", "saved_7")))
        whenever(downloadedMediaDataSource.getDownloadedSongs())
            .thenReturn(listOf(downloadedSameSong()))
        whenever(savedProviderTrackDataSource.getSavedTracks())
            .thenReturn(listOf(savedStreamSong()))
        whenever(savedProviderTrackDataSource.getSavedTrackById(7L))
            .thenReturn(savedStreamSong())

        val recent = repository.getRecentlyPlayedSongs().first()

        assertThat(recent).hasSize(1)
        assertThat(recent[0].id.value).isEqualTo("download_11")
    }

    @Test
    fun getRecentlyPlayedSongs_duplicateHistoryEntriesDifferentOrder_preservesLatestPlayOrder() = runTest {
        whenever(historyDao.observeRecentSongIds(50))
            .thenReturn(flowOf(listOf("saved_7", "download_11")))
        whenever(downloadedMediaDataSource.getDownloadedSongs())
            .thenReturn(listOf(downloadedSameSong()))
        whenever(savedProviderTrackDataSource.getSavedTracks())
            .thenReturn(listOf(savedStreamSong()))
        whenever(savedProviderTrackDataSource.getSavedTrackById(7L))
            .thenReturn(savedStreamSong())

        val recent = repository.getRecentlyPlayedSongs().first()

        assertThat(recent).hasSize(1)
        assertThat(recent[0].id.value).isEqualTo("download_11")
    }
}

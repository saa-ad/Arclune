package com.arclune.ui.library

import android.Manifest
import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.arclune.core.model.MediaId
import com.arclune.core.platform.PermissionManager
import com.arclune.data.sources.LocalMusicSource
import com.arclune.domain.catalog.CatalogAlbum
import com.arclune.domain.catalog.CatalogArtist
import com.arclune.domain.catalog.CatalogResult
import com.arclune.domain.catalog.CatalogTrack
import com.arclune.domain.catalog.TrackAvailability
import com.arclune.domain.model.Album
import com.arclune.domain.model.Artist
import com.arclune.domain.model.PlaybackState
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.repository.CatalogArtistResolution
import com.arclune.domain.repository.CatalogBatchResult
import com.arclune.domain.repository.CatalogRepository
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.usecase.GetSongsUseCase
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.playback.PlaybackController
import com.arclune.ui.navigation.Screen
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AlbumDetailViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val dummyUri: Uri = Mockito.mock(Uri::class.java)

    private lateinit var context: Context
    private lateinit var fakeMusicRepo: FakeMusicRepository
    private lateinit var fakePlayback: RecordingPlaybackController
    private lateinit var permissionManager: PermissionManager

    private class RecordingPlaybackController : PlaybackController {
        private val _state = MutableStateFlow(PlaybackState())
        override val playbackState: StateFlow<PlaybackState> = _state.asStateFlow()

        var lastPlayedQueue: List<Song> = emptyList()
        var lastStartIndex: Int = -1
        val shuffleEnabledCalls = mutableListOf<Boolean>()

        override suspend fun play(song: Song) {
            lastPlayedQueue = listOf(song)
            lastStartIndex = 0
        }

        override suspend fun playQueue(songs: List<Song>, startIndex: Int) {
            lastPlayedQueue = songs
            lastStartIndex = startIndex
        }

        override fun pause() {}
        override fun resume() {}
        override fun seekTo(positionMs: Long) {}
        override fun skipNext() {}
        override fun skipPrevious() {}
        override fun toggleShuffle() {}
        override fun setShuffleModeEnabled(enabled: Boolean) {
            shuffleEnabledCalls.add(enabled)
        }
        override fun cycleRepeatMode() {}
    }

    private class FakeMusicRepository : MusicRepository {
        val songsFlow = MutableStateFlow<List<Song>>(emptyList())
        var throwSecurityException = false

        override fun getSongs(): Flow<List<Song>> =
            if (throwSecurityException) flow { throw SecurityException("Denied") } else songsFlow

        override fun getAlbums(): Flow<List<Album>> = songsFlow.map { LocalMusicSource.deriveAlbums(it) }
        override fun getArtists(): Flow<List<Artist>> = songsFlow.map { LocalMusicSource.deriveArtists(it) }
        override fun getPlaylists(): Flow<List<Playlist>> = emptyFlow()
        override fun getPlaylistsWithCounts(): Flow<List<Playlist>> = emptyFlow()
        override fun getFavoriteSongIds(): Flow<Set<MediaId>> = emptyFlow()
        override fun getRecentlyPlayedSongs(): Flow<List<Song>> = emptyFlow()
        override fun searchSongs(query: String): Flow<List<Song>> = emptyFlow()
        override fun getPlaylistSongs(playlistId: Long): Flow<List<Song>> = emptyFlow()
        override suspend fun isFavorite(songId: MediaId): Boolean = false
        override fun observeIsFavorite(songId: MediaId): Flow<Boolean> = emptyFlow()
        override suspend fun toggleFavorite(songId: MediaId): Boolean = true
        override suspend fun createPlaylist(name: String): Long = 1L
        override suspend fun renamePlaylist(playlistId: Long, newName: String) {}
        override suspend fun deletePlaylist(playlistId: Long) {}
        override suspend fun addSongToPlaylist(playlistId: Long, songId: MediaId) {}
        override suspend fun removeSongFromPlaylist(playlistId: Long, songId: MediaId) {}
        override suspend fun recordRecentlyPlayed(songId: MediaId) {}
        override suspend fun clearHistory() {}
    }

    private fun makeSong(
        id: String,
        title: String,
        artist: String = "Artist",
        album: String = "Album",
        albumArtist: String? = null,
        durationMs: Long = 180_000L,
        trackNumber: Int = 1,
        year: Int = 0,
        artworkUri: Uri? = null,
        source: SongSource = SongSource.DEVICE
    ): Song = Song(
        id = MediaId(id),
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
        source = source,
        uri = dummyUri,
        artworkUri = artworkUri,
        trackNumber = trackNumber,
        year = year,
        albumArtist = albumArtist
    )

    private fun grantAudioPermission(granted: Boolean) {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val shadowApp = shadowOf(app)
        val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        if (granted) shadowApp.grantPermissions(perm) else shadowApp.denyPermissions(perm)
    }

    private fun createViewModel(
        albumId: String,
        catalogRepository: CatalogRepository? = null
    ): AlbumDetailViewModel = if (catalogRepository != null) {
        AlbumDetailViewModel(
            savedStateHandle = SavedStateHandle(mapOf(Screen.AlbumDetail.ARG_ALBUM_ID to albumId)),
            getSongsUseCase = GetSongsUseCase(fakeMusicRepo),
            permissionManager = permissionManager,
            playSongUseCase = PlaySongUseCase(fakePlayback),
            defaultDispatcher = testDispatcher,
            actionDependencies = CollectionDetailSongActionDependencies.Empty,
            catalogRepository = catalogRepository
        )
    } else {
        AlbumDetailViewModel(
            savedStateHandle = SavedStateHandle(mapOf(Screen.AlbumDetail.ARG_ALBUM_ID to albumId)),
            getSongsUseCase = GetSongsUseCase(fakeMusicRepo),
            permissionManager = permissionManager,
            playSongUseCase = PlaySongUseCase(fakePlayback),
            defaultDispatcher = testDispatcher
        )
    }

    private class FakeCatalogRepository(
        var albumHandler: suspend (providerId: String, albumId: String) -> CatalogResult<CatalogAlbum> = { p, id ->
            CatalogResult.NotFound(p, id)
        },
        var albumTracksPageHandler: (suspend (providerId: String, albumId: String, limit: Int, cursor: com.arclune.domain.catalog.CatalogCursor?) -> CatalogResult<com.arclune.domain.catalog.CatalogPage<CatalogTrack>>)? = null,
        var supportedAlbums: Set<String> = setOf("audius", "itunes", "jamendo", "internet_archive", "musopen"),
        var supportedArtists: Set<String> = setOf("audius", "itunes", "jamendo")
    ) : CatalogRepository {
        override suspend fun searchTracks(query: String, limit: Int, offset: Int, providerFilter: String?): CatalogBatchResult<CatalogTrack> =
            CatalogBatchResult(emptyList())
        override suspend fun searchAlbums(query: String, limitPerProvider: Int, offset: Int, providerFilter: String?): CatalogBatchResult<CatalogAlbum> =
            CatalogBatchResult(emptyList())
        override suspend fun searchArtists(query: String, limitPerProvider: Int, offset: Int, providerFilter: String?): CatalogBatchResult<CatalogArtist> =
            CatalogBatchResult(emptyList())
        override suspend fun getAlbum(providerId: String, providerAlbumId: String): CatalogResult<CatalogAlbum> =
            albumHandler(providerId, providerAlbumId)
        override suspend fun getAlbumTracksPage(
            providerId: String,
            providerAlbumId: String,
            limit: Int,
            cursor: com.arclune.domain.catalog.CatalogCursor?
        ): CatalogResult<com.arclune.domain.catalog.CatalogPage<CatalogTrack>> =
            albumTracksPageHandler?.invoke(providerId, providerAlbumId, limit, cursor)
                ?: super.getAlbumTracksPage(providerId, providerAlbumId, limit, cursor)
        override suspend fun getArtist(providerId: String, providerArtistId: String): CatalogResult<CatalogArtistResolution> =
            CatalogResult.Unsupported(providerId, "getArtist")
        override suspend fun getArtistAlbums(providerId: String, providerArtistId: String, limit: Int, offset: Int): CatalogResult<List<CatalogAlbum>> =
            CatalogResult.Unsupported(providerId, "getArtistAlbums")
        override suspend fun getArtistTracks(providerId: String, providerArtistId: String, limit: Int, offset: Int): CatalogResult<List<CatalogTrack>> =
            CatalogResult.Unsupported(providerId, "getArtistTracks")
        override suspend fun getRelatedTracks(providerId: String, providerTrackId: String, limit: Int, offset: Int): CatalogResult<List<CatalogTrack>> =
            CatalogResult.Unsupported(providerId, "getRelatedTracks")
        override fun supportsAlbumDetail(providerId: String): Boolean = providerId.lowercase() in supportedAlbums
        override fun supportsArtistDetail(providerId: String): Boolean = providerId.lowercase() in supportedArtists
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        fakeMusicRepo = FakeMusicRepository()
        fakePlayback = RecordingPlaybackController()
        permissionManager = PermissionManager(context)
        grantAudioPermission(true)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun canonicalAlbumIsolation_ordersTracksDeterministically_andDerivesMetadataAndDuration() = runTest(testDispatcher) {
        val art = Uri.parse("content://media/external/audio/albumart/501")
        val qTrack2 = makeSong("q2", "Second", "Queen", "Greatest Hits", trackNumber = 2, durationMs = 200_000L, year = 1981, artworkUri = art)
        val qTrack1 = makeSong("q1", "First", "Queen", "Greatest Hits", trackNumber = 1, durationMs = 120_000L, year = 0)
        val qTrackUnnumbered = makeSong("q0", "Bonus", "Queen", "Greatest Hits", trackNumber = 0, durationMs = 0L, year = 1979)
        val journeyHits = makeSong("j1", "Faithfully", "Journey", "Greatest Hits", trackNumber = 1, durationMs = 240_000L, year = 1988)
        fakeMusicRepo.songsFlow.value = listOf(qTrack2, qTrackUnnumbered, journeyHits, qTrack1)

        val queenAlbumId = LocalMusicSource.canonicalAlbumId(qTrack1).value
        val vm = createViewModel(queenAlbumId)
        advanceUntilIdle()

        val loaded = vm.uiState.value.contentState as AlbumDetailContentState.Loaded
        assertThat(loaded.album.id.value).isEqualTo(queenAlbumId)
        assertThat(loaded.album.title).isEqualTo("Greatest Hits")
        assertThat(loaded.album.artist).isEqualTo("Queen")
        assertThat(loaded.album.year).isEqualTo(1981)
        assertThat(loaded.album.songCount).isEqualTo(3)
        assertThat(loaded.album.artworkUri).isEqualTo(art)
        assertThat(loaded.totalDurationMs).isEqualTo(320_000L)
        assertThat(loaded.songs.map { it.id.value })
            .containsExactly("q1", "q2", "q0")
            .inOrder()
    }

    @Test
    fun artistTargetResolution_resolvesGenuineArtist_andRejectsMissingOrCompilationOwners() = runTest(testDispatcher) {
        val soloSong = makeSong("s1", "Bohemian", "Queen", "A Night at the Opera", albumArtist = "Queen")
        val duetSong = makeSong("s2", "Pressure", "Queen feat. Bowie", "Hot Space", albumArtist = "Queen")
        val compilationTrack1 = makeSong("c1", "Cut One", "Artist One", "Summer Mix", albumArtist = "Various Artists")
        val compilationTrack2 = makeSong("c2", "Cut Two", "Artist Two", "Summer Mix", albumArtist = "Various Artists")
        val unknownArtistSong = makeSong("u1", "Mystery", "Unknown Artist", "Untitled")

        fakeMusicRepo.songsFlow.value = listOf(soloSong, duetSong, compilationTrack1, compilationTrack2, unknownArtistSong)

        val hotSpaceVm = createViewModel(LocalMusicSource.canonicalAlbumId(duetSong).value)
        val compVm = createViewModel(LocalMusicSource.canonicalAlbumId(compilationTrack1).value)
        val unknownVm = createViewModel(LocalMusicSource.canonicalAlbumId(unknownArtistSong).value)
        advanceUntilIdle()

        assertThat(hotSpaceVm.uiState.value.artistId)
            .isEqualTo(LocalMusicSource.canonicalArtistId("Queen").value)
        assertThat(compVm.uiState.value.artistId).isNull()
        assertThat(unknownVm.uiState.value.artistId).isNull()
    }

    @Test
    fun playAllShuffleAndPlaySong_scopeExactAlbumQueueAndStartIndex() = runTest(testDispatcher) {
        val t1 = makeSong("a1", "Intro", "Daft Punk", "Discovery", trackNumber = 1)
        val t2 = makeSong("a2", "Digital Love", "Daft Punk", "Discovery", trackNumber = 2)
        val t3 = makeSong("a3", "Harder Better", "Daft Punk", "Discovery", trackNumber = 3)
        val other = makeSong("o1", "Around the World", "Daft Punk", "Homework", trackNumber = 1)
        fakeMusicRepo.songsFlow.value = listOf(t3, other, t1, t2)

        val vm = createViewModel(LocalMusicSource.canonicalAlbumId(t1).value)
        advanceUntilIdle()

        vm.playAll()
        advanceUntilIdle()
        assertThat(fakePlayback.lastPlayedQueue.map { it.id.value })
            .containsExactly("a1", "a2", "a3")
            .inOrder()
        assertThat(fakePlayback.lastStartIndex).isEqualTo(0)

        vm.playSong(t2)
        advanceUntilIdle()
        assertThat(fakePlayback.lastPlayedQueue.map { it.id.value })
            .containsExactly("a1", "a2", "a3")
            .inOrder()
        assertThat(fakePlayback.lastStartIndex).isEqualTo(1)

        fakePlayback.shuffleEnabledCalls.clear()
        vm.shuffleAll()
        advanceUntilIdle()
        assertThat(fakePlayback.lastPlayedQueue.map { it.id.value })
            .containsExactly("a1", "a2", "a3")
            .inOrder()
        assertThat(fakePlayback.lastStartIndex).isIn(0..2)
        assertThat(fakePlayback.shuffleEnabledCalls).containsExactly(true)
    }

    @Test
    fun emptyDeletionAndPermissionLoss_transitionSafelyWithoutCrash() = runTest(testDispatcher) {
        val t1 = makeSong("a1", "Track One", "Artist", "Single Album")
        fakeMusicRepo.songsFlow.value = listOf(t1)
        val vm = createViewModel(LocalMusicSource.canonicalAlbumId(t1).value)
        advanceUntilIdle()
        assertThat(vm.uiState.value.contentState).isInstanceOf(AlbumDetailContentState.Loaded::class.java)

        // Collection disappears after tracks removed
        fakeMusicRepo.songsFlow.value = emptyList()
        advanceUntilIdle()
        assertThat(vm.uiState.value.contentState).isEqualTo(AlbumDetailContentState.Empty)

        // Missing permission state cleanly surfaced
        grantAudioPermission(false)
        fakeMusicRepo.throwSecurityException = true
        vm.refresh()
        advanceUntilIdle()
        assertThat(vm.uiState.value.contentState).isEqualTo(AlbumDetailContentState.PermissionRequired)

        // Blank route arg transitions immediately to Empty
        val invalidVm = createViewModel("")
        assertThat(invalidVm.uiState.value.contentState).isEqualTo(AlbumDetailContentState.Empty)
    }

    @Test
    fun remoteAlbum_loadsWithoutAudioPermission_preservesProviderOrderAndIncompleteNote() = runTest(testDispatcher) {
        grantAudioPermission(false)

        val remoteCatalog = FakeCatalogRepository(
            albumHandler = { _, albumId ->
                CatalogResult.Success(
                    CatalogAlbum(
                        providerId = "audius",
                        providerAlbumId = albumId,
                        title = "Remote LP",
                        artist = "Nova",
                        providerArtistId = "art-77",
                        artworkUrl = "https://cdn.example.com/lp.jpg",
                        year = 2023,
                        trackCount = 5,
                        tracks = listOf(
                            CatalogTrack(
                                providerId = "audius",
                                providerTrackId = "tr-2",
                                title = "Second Returned First",
                                artist = "Nova",
                                album = "Remote LP",
                                durationMs = 200_000L,
                                trackNumber = 2,
                                availability = TrackAvailability.Streamable(true)
                            ),
                            CatalogTrack(
                                providerId = "audius",
                                providerTrackId = "tr-locked",
                                title = "Metadata Only Cut",
                                artist = "Nova",
                                album = "Remote LP",
                                durationMs = 150_000L,
                                trackNumber = 3,
                                availability = TrackAvailability.MetadataOnly
                            ),
                            CatalogTrack(
                                providerId = "audius",
                                providerTrackId = "tr-1",
                                title = "First Returned Last",
                                artist = "Nova",
                                album = "Remote LP",
                                durationMs = 180_000L,
                                trackNumber = 1,
                                availability = TrackAvailability.Downloaded("file:///dl/tr-1.mp3"),
                                matchedLocalSongId = MediaId("download_audius:tr-1")
                            )
                        )
                    )
                )
            }
        )

        val routeId = CatalogCollectionRoute.albumRouteIdOrNull("audius", "lp-99")!!
        val vm = createViewModel(routeId, remoteCatalog)
        advanceUntilIdle()

        val loaded = vm.uiState.value.contentState as AlbumDetailContentState.Loaded
        assertThat(loaded.isRemoteCatalog).isTrue()
        assertThat(loaded.album.title).isEqualTo("Remote LP")
        assertThat(loaded.reportedTrackCount).isEqualTo(5)
        assertThat(loaded.incompleteTracklistNote).contains("Showing 3 of 5 tracks")
        // Preserves exact provider track order across all 3 rows
        assertThat(loaded.tracks.map { it.title })
            .containsExactly("Second Returned First", "Metadata Only Cut", "First Returned Last")
            .inOrder()
        assertThat(loaded.tracks[1].isPlayable).isFalse()
        assertThat(loaded.tracks[1].availabilityLabel).isEqualTo("Metadata only")
        // Play All & Shuffle exclude unplayable track and keep provider order
        vm.playAll()
        advanceUntilIdle()
        assertThat(fakePlayback.lastPlayedQueue.map { it.title })
            .containsExactly("Second Returned First", "First Returned Last")
            .inOrder()

        vm.shuffleAll()
        advanceUntilIdle()
        assertThat(fakePlayback.lastPlayedQueue.map { it.title })
            .containsExactly("Second Returned First", "First Returned Last")
            .inOrder()
        assertThat(fakePlayback.shuffleEnabledCalls).containsExactly(true)

        // Safe remote artist route produced because Audius supports ArtistDetail
        assertThat(loaded.artistId).isEqualTo(
            CatalogCollectionRoute.artistRouteIdOrNull("audius", "art-77")
        )
    }

    @Test
    fun remoteAlbum_unsupportedArtistProviderHidesArtistLink_andErrorsDoNotBecomeEmpty() = runTest(testDispatcher) {
        var shouldFail = true
        val remoteCatalog = FakeCatalogRepository(
            albumHandler = { providerId, albumId ->
                when {
                    shouldFail -> CatalogResult.Error(providerId, "Network failure")
                    albumId == "unplayable-only" -> CatalogResult.Success(
                        CatalogAlbum(
                            providerId = providerId,
                            providerAlbumId = albumId,
                            title = "Catalog Only",
                            artist = "Archive Artist",
                            providerArtistId = "ia-art",
                            tracks = listOf(
                                CatalogTrack(
                                    providerId = providerId,
                                    providerTrackId = "u1",
                                    title = "Unavailable Cut",
                                    artist = "Archive Artist",
                                    availability = TrackAvailability.Unavailable
                                )
                            )
                        )
                    )
                    else -> CatalogResult.Unsupported(providerId, "getAlbum")
                }
            }
        )

        val musopenRoute = CatalogCollectionRoute.albumRouteIdOrNull("musopen", "unplayable-only")!!
        val vm = createViewModel(musopenRoute, remoteCatalog)
        advanceUntilIdle()
        val err = vm.uiState.value.contentState as AlbumDetailContentState.Error
        assertThat(err.message).contains("Network failure")

        // Retry recovers cleanly
        shouldFail = false
        vm.refresh()
        advanceUntilIdle()
        val loaded = vm.uiState.value.contentState as AlbumDetailContentState.Loaded
        // Internet Archive lacks ArtistDetail capability -> artist link suppressed
        assertThat(loaded.artistId).isNull()
        assertThat(loaded.songs).isEmpty()
        vm.playAll()
        advanceUntilIdle()
        assertThat(fakePlayback.lastPlayedQueue).isEmpty()

        // Malformed remote route never falls back to local library
        val malformedVm = createViewModel("arclune_cat:album:bad", remoteCatalog)
        assertThat(malformedVm.uiState.value.contentState).isInstanceOf(AlbumDetailContentState.Error::class.java)
    }

    @Test
    fun remoteAlbum_loadMoreTracks_appendsDedupedTracksAndRecoversFromError() = runTest(testDispatcher) {
        var failPage2 = true
        val remoteCatalog = FakeCatalogRepository(
            albumHandler = { providerId, albumId ->
                CatalogResult.Success(
                    CatalogAlbum(
                        providerId = providerId,
                        providerAlbumId = albumId,
                        title = "Extended LP",
                        artist = "Solar Waves",
                        trackCount = 2,
                        tracks = listOf(
                            CatalogTrack(providerId, "t1", "Opening", "Solar Waves", trackNumber = 1, discNumber = 1, durationMs = 100_000L, availability = TrackAvailability.Streamable(true))
                        )
                    )
                )
            },
            albumTracksPageHandler = { providerId, _, _, _ ->
                if (failPage2) {
                    CatalogResult.Error(providerId, "Page fetch error")
                } else {
                    CatalogResult.Success(
                        com.arclune.domain.catalog.CatalogPage(
                            items = listOf(
                                CatalogTrack(providerId, "t1", "Opening", "Solar Waves", trackNumber = 1, discNumber = 1, durationMs = 100_000L, availability = TrackAvailability.Streamable(true)),
                                CatalogTrack(providerId, "t2", "Closing", "Solar Waves", trackNumber = 2, discNumber = 2, durationMs = 150_000L, availability = TrackAvailability.Streamable(true))
                            ),
                            nextCursor = null,
                            hasMore = false
                        )
                    )
                }
            }
        )

        val routeId = CatalogCollectionRoute.albumRouteIdOrNull("audius", "ext-lp")!!
        val vm = createViewModel(routeId, remoteCatalog)
        advanceUntilIdle()

        val initial = vm.uiState.value.contentState as AlbumDetailContentState.Loaded
        assertThat(initial.hasMoreTracks).isTrue()
        assertThat(initial.tracks).hasSize(1)

        vm.loadMoreTracks()
        advanceUntilIdle()
        val failed = vm.uiState.value.contentState as AlbumDetailContentState.Loaded
        assertThat(failed.tracksLoadMoreError).isEqualTo("Page fetch error")
        assertThat(failed.tracks).hasSize(1)
        assertThat(failed.hasMoreTracks).isTrue()

        failPage2 = false
        vm.loadMoreTracks()
        advanceUntilIdle()
        val recovered = vm.uiState.value.contentState as AlbumDetailContentState.Loaded
        assertThat(recovered.tracksLoadMoreError).isNull()
        assertThat(recovered.tracks.map { it.title }).containsExactly("Opening", "Closing").inOrder()
        assertThat(recovered.totalDurationMs).isEqualTo(250_000L)
        assertThat(recovered.incompleteTracklistNote).isNull()
        assertThat(recovered.hasMoreTracks).isFalse()
    }
}

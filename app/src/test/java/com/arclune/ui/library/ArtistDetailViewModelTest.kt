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
import com.arclune.domain.repository.CatalogEnrichmentStatus
import com.arclune.domain.repository.CatalogProviderFailure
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
class ArtistDetailViewModelTest {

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

        override fun getSongs(): Flow<List<Song>> = songsFlow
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
        artist: String,
        album: String,
        trackNumber: Int = 1,
        year: Int = 0,
        durationMs: Long = 180_000L,
        artworkUri: Uri? = null,
        source: SongSource = SongSource.DEVICE,
        uri: Uri = dummyUri,
        providerId: String? = null,
        providerTrackId: String? = null
    ): Song = Song(
        id = MediaId(id),
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
        source = source,
        uri = uri,
        artworkUri = artworkUri,
        trackNumber = trackNumber,
        year = year,
        providerId = providerId,
        providerTrackId = providerTrackId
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
        artistId: String,
        catalogRepository: CatalogRepository? = null
    ): ArtistDetailViewModel = if (catalogRepository != null) {
        ArtistDetailViewModel(
            savedStateHandle = SavedStateHandle(mapOf(Screen.ArtistDetail.ARG_ARTIST_ID to artistId)),
            getSongsUseCase = GetSongsUseCase(fakeMusicRepo),
            permissionManager = permissionManager,
            playSongUseCase = PlaySongUseCase(fakePlayback),
            defaultDispatcher = testDispatcher,
            actionDependencies = CollectionDetailSongActionDependencies.Empty,
            catalogRepository = catalogRepository
        )
    } else {
        ArtistDetailViewModel(
            savedStateHandle = SavedStateHandle(mapOf(Screen.ArtistDetail.ARG_ARTIST_ID to artistId)),
            getSongsUseCase = GetSongsUseCase(fakeMusicRepo),
            permissionManager = permissionManager,
            playSongUseCase = PlaySongUseCase(fakePlayback),
            defaultDispatcher = testDispatcher
        )
    }

    private class FakeArtistCatalogRepository(
        var artistHandler: suspend (providerId: String, artistId: String) -> CatalogResult<CatalogArtistResolution> = { p, id ->
            CatalogResult.NotFound(p, id)
        },
        var albumsHandler: suspend (providerId: String, artistId: String) -> CatalogResult<List<CatalogAlbum>> = { p, _ ->
            CatalogResult.Unsupported(p, "getArtistAlbums")
        },
        var albumsPageHandler: (suspend (providerId: String, artistId: String, limit: Int, cursor: com.arclune.domain.catalog.CatalogCursor?) -> CatalogResult<com.arclune.domain.catalog.CatalogPage<CatalogAlbum>>)? = null,
        var tracksHandler: suspend (providerId: String, artistId: String) -> CatalogResult<List<CatalogTrack>> = { p, _ ->
            CatalogResult.Unsupported(p, "getArtistTracks")
        },
        var tracksPageHandler: (suspend (providerId: String, artistId: String, limit: Int, cursor: com.arclune.domain.catalog.CatalogCursor?) -> CatalogResult<com.arclune.domain.catalog.CatalogPage<CatalogTrack>>)? = null,
        var supportedAlbums: Set<String> = setOf("audius", "itunes", "jamendo", "internet_archive", "musopen"),
        var supportedArtists: Set<String> = setOf("audius", "itunes", "jamendo")
    ) : CatalogRepository {
        var getArtistCalls = 0
        override suspend fun searchTracks(query: String, limit: Int, offset: Int, providerFilter: String?): CatalogBatchResult<CatalogTrack> =
            CatalogBatchResult(emptyList())
        override suspend fun searchAlbums(query: String, limitPerProvider: Int, offset: Int, providerFilter: String?): CatalogBatchResult<CatalogAlbum> =
            CatalogBatchResult(emptyList())
        override suspend fun searchArtists(query: String, limitPerProvider: Int, offset: Int, providerFilter: String?): CatalogBatchResult<CatalogArtist> =
            CatalogBatchResult(emptyList())
        override suspend fun getAlbum(providerId: String, providerAlbumId: String): CatalogResult<CatalogAlbum> =
            CatalogResult.Unsupported(providerId, "getAlbum")
        override suspend fun getArtist(providerId: String, providerArtistId: String): CatalogResult<CatalogArtistResolution> {
            getArtistCalls++
            return artistHandler(providerId, providerArtistId)
        }
        override suspend fun getArtistAlbums(providerId: String, providerArtistId: String, limit: Int, offset: Int): CatalogResult<List<CatalogAlbum>> =
            albumsHandler(providerId, providerArtistId)
        override suspend fun getArtistAlbumsPage(
            providerId: String,
            providerArtistId: String,
            limit: Int,
            cursor: com.arclune.domain.catalog.CatalogCursor?
        ): CatalogResult<com.arclune.domain.catalog.CatalogPage<CatalogAlbum>> =
            albumsPageHandler?.invoke(providerId, providerArtistId, limit, cursor)
                ?: super.getArtistAlbumsPage(providerId, providerArtistId, limit, cursor)
        override suspend fun getArtistTracks(providerId: String, providerArtistId: String, limit: Int, offset: Int): CatalogResult<List<CatalogTrack>> =
            tracksHandler(providerId, providerArtistId)
        override suspend fun getArtistTracksPage(
            providerId: String,
            providerArtistId: String,
            limit: Int,
            cursor: com.arclune.domain.catalog.CatalogCursor?
        ): CatalogResult<com.arclune.domain.catalog.CatalogPage<CatalogTrack>> =
            tracksPageHandler?.invoke(providerId, providerArtistId, limit, cursor)
                ?: super.getArtistTracksPage(providerId, providerArtistId, limit, cursor)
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
    fun canonicalArtistIsolation_derivesSortedAlbumsArtworkCountsAndMixedSources() = runTest(testDispatcher) {
        val albumArtOld = Uri.parse("content://media/external/audio/albumart/10")
        val albumArtSaved = Uri.parse("https://cdn.example/saved.jpg")

        val local2019 = makeSong(
            id = "d1",
            title = "Older Track",
            artist = "Nils Frahm",
            album = "All Melody",
            trackNumber = 2,
            year = 2019,
            durationMs = 240_000L,
            artworkUri = albumArtOld
        )
        val downloaded2024 = makeSong(
            id = "download_2",
            title = "Latest Track",
            artist = "  nils   frahm ",
            album = "Day",
            trackNumber = 1,
            year = 2024,
            durationMs = 150_000L,
            source = SongSource.ARCLUNE_DOWNLOAD
        )
        val savedCatalogNoYear = makeSong(
            id = "saved_9",
            title = "Zeta Session",
            artist = "Nils Frahm",
            album = "Apple Sessions",
            trackNumber = 0,
            year = 0,
            durationMs = 0L,
            artworkUri = albumArtSaved,
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.EMPTY,
            providerId = "jamendo",
            providerTrackId = "991"
        )
        val unrelatedArtistSong = makeSong(
            id = "x1",
            title = "Other Song",
            artist = "Olafur Arnalds",
            album = "re:member",
            year = 2020
        )

        fakeMusicRepo.songsFlow.value = listOf(local2019, downloaded2024, savedCatalogNoYear, unrelatedArtistSong)

        val artistId = LocalMusicSource.canonicalArtistId("Nils Frahm").value
        val vm = createViewModel(artistId)
        advanceUntilIdle()

        val loaded = vm.uiState.value.contentState as ArtistDetailContentState.Loaded
        assertThat(loaded.artist.id.value).isEqualTo(artistId)
        assertThat(loaded.artist.name).isEqualTo("Nils Frahm")
        assertThat(loaded.artist.songCount).isEqualTo(3)
        assertThat(loaded.artist.albumCount).isEqualTo(3)
        assertThat(loaded.totalDurationMs).isEqualTo(390_000L)

        // Tracks sorted by album title asc, then trackNumber, then title ("All Melody", "Apple Sessions", "Day")
        assertThat(loaded.songs.map { it.id.value })
            .containsExactly("d1", "saved_9", "download_2")
            .inOrder()
        // Representative artwork picked cleanly from sorted tracks
        assertThat(loaded.artworkUri).isEqualTo(albumArtOld)

        // Albums sorted by non-zero year descending (2024 -> 2019), then year==0 alphabetically ("Apple Sessions")
        assertThat(loaded.albums.map { it.title })
            .containsExactly("Day", "All Melody", "Apple Sessions")
            .inOrder()
    }

    @Test
    fun playAllShuffleAndPlaySong_scopeExactArtistQueueAndStartPosition() = runTest(testDispatcher) {
        val a1 = makeSong("a1", "Alpha", "Kiasmos", "Blurred", trackNumber = 1)
        val a2 = makeSong("a2", "Looped", "Kiasmos", "Kiasmos", trackNumber = 1)
        val other = makeSong("o1", "Else", "Rival Consoles", "Persona", trackNumber = 1)
        fakeMusicRepo.songsFlow.value = listOf(a2, other, a1)

        val artistId = LocalMusicSource.canonicalArtistId("Kiasmos").value
        val vm = createViewModel(artistId)
        advanceUntilIdle()

        vm.playAll()
        advanceUntilIdle()
        assertThat(fakePlayback.lastPlayedQueue.map { it.id.value })
            .containsExactly("a1", "a2")
            .inOrder()
        assertThat(fakePlayback.lastStartIndex).isEqualTo(0)

        vm.playSong(a2)
        advanceUntilIdle()
        assertThat(fakePlayback.lastPlayedQueue.map { it.id.value })
            .containsExactly("a1", "a2")
            .inOrder()
        assertThat(fakePlayback.lastStartIndex).isEqualTo(1)

        fakePlayback.shuffleEnabledCalls.clear()
        vm.shuffleAll()
        advanceUntilIdle()
        assertThat(fakePlayback.lastPlayedQueue.map { it.id.value })
            .containsExactly("a1", "a2")
            .inOrder()
        assertThat(fakePlayback.lastStartIndex).isIn(0..1)
        assertThat(fakePlayback.shuffleEnabledCalls).containsExactly(true)
    }

    @Test
    fun emptyDeletionAndPermissionLoss_handleGracefully() = runTest(testDispatcher) {
        val s1 = makeSong("s1", "Dawn", "Kiasmos", "Swept")
        fakeMusicRepo.songsFlow.value = listOf(s1)
        val vm = createViewModel(LocalMusicSource.canonicalArtistId("Kiasmos").value)
        advanceUntilIdle()
        assertThat(vm.uiState.value.contentState).isInstanceOf(ArtistDetailContentState.Loaded::class.java)

        fakeMusicRepo.songsFlow.value = emptyList()
        advanceUntilIdle()
        assertThat(vm.uiState.value.contentState).isEqualTo(ArtistDetailContentState.Empty)

        grantAudioPermission(false)
        vm.refresh()
        advanceUntilIdle()
        assertThat(vm.uiState.value.contentState).isEqualTo(ArtistDetailContentState.PermissionRequired)

        val blankVm = createViewModel("")
        assertThat(blankVm.uiState.value.contentState).isEqualTo(ArtistDetailContentState.Empty)
    }

    @Test
    fun remoteArtist_loadsWithoutPermission_preservesProfileAcrossIndependentFailuresAndRetriesCleanly() = runTest(testDispatcher) {
        grantAudioPermission(false)

        val remoteCatalog = FakeArtistCatalogRepository(
            artistHandler = { providerId, artistId ->
                CatalogResult.Success(
                    CatalogArtistResolution(
                        artist = CatalogArtist(
                            providerId = providerId,
                            providerArtistId = artistId,
                            name = "Kaavish",
                            artworkUrl = "https://cdn.example.com/kaavish.jpg",
                            albums = emptyList(),
                            topTracks = listOf(
                                CatalogTrack(
                                    providerId = providerId,
                                    providerTrackId = "tr-1",
                                    title = "Tere Pyar Main",
                                    artist = "Kaavish",
                                    durationMs = 230_000L,
                                    availability = TrackAvailability.Streamable(true)
                                ),
                                CatalogTrack(
                                    providerId = providerId,
                                    providerTrackId = "tr-meta",
                                    title = "Archived Note",
                                    artist = "Kaavish",
                                    availability = TrackAvailability.MetadataOnly
                                )
                            )
                        ),
                        albumsStatus = CatalogEnrichmentStatus.Failed(
                            CatalogProviderFailure(providerId, "Albums endpoint timeout")
                        ),
                        tracksStatus = CatalogEnrichmentStatus.Loaded(isEmpty = false)
                    )
                )
            },
            albumsHandler = { providerId, _ ->
                CatalogResult.Success(
                    listOf(
                        CatalogAlbum(
                            providerId = providerId,
                            providerAlbumId = "alb-2011",
                            title = "Gunkali",
                            artist = "Kaavish",
                            year = 2011,
                            trackCount = 9
                        )
                    )
                )
            }
        )

        val routeId = CatalogCollectionRoute.artistRouteIdOrNull("audius", "kaavish-1")!!
        val vm = createViewModel(routeId, remoteCatalog)
        advanceUntilIdle()

        // Single upstream artist load without extra eager calls
        assertThat(remoteCatalog.getArtistCalls).isEqualTo(1)

        val initial = vm.uiState.value.contentState as ArtistDetailContentState.Loaded
        assertThat(initial.isRemoteCatalog).isTrue()
        assertThat(initial.artist.name).isEqualTo("Kaavish")
        // Profile and tracks preserved despite albums enrichment failure
        assertThat(initial.songs.map { it.title }).containsExactly("Tere Pyar Main")
        assertThat(initial.tracks).hasSize(2)
        assertThat(initial.albumsSectionState).isEqualTo(ArtistSectionState.Failed("Albums endpoint timeout"))
        assertThat(initial.tracksSectionState).isEqualTo(ArtistSectionState.Loaded)

        // Retry albums independently without wiping hero or tracks
        vm.retryAlbumsSection()
        advanceUntilIdle()
        val recovered = vm.uiState.value.contentState as ArtistDetailContentState.Loaded
        assertThat(recovered.albumsSectionState).isEqualTo(ArtistSectionState.Loaded)
        assertThat(recovered.albums.map { it.title }).containsExactly("Gunkali")
        assertThat(recovered.navigableAlbumIds)
            .containsExactly(CatalogCollectionRoute.albumRouteIdOrNull("audius", "alb-2011"))
        assertThat(recovered.songs.map { it.title }).containsExactly("Tere Pyar Main")
    }

    @Test
    fun remoteArtist_distinguishesUnsupportedFromEmpty_andSupportsTracksRetry() = runTest(testDispatcher) {
        val remoteCatalog = FakeArtistCatalogRepository(
            artistHandler = { providerId, artistId ->
                CatalogResult.Success(
                    CatalogArtistResolution(
                        artist = CatalogArtist(
                            providerId = providerId,
                            providerArtistId = artistId,
                            name = "Indie Solo",
                            albums = emptyList(),
                            topTracks = emptyList()
                        ),
                        albumsStatus = CatalogEnrichmentStatus.Unsupported,
                        tracksStatus = CatalogEnrichmentStatus.Failed(
                            CatalogProviderFailure(providerId, "Tracks rate limited")
                        )
                    )
                )
            },
            tracksHandler = { providerId, _ ->
                CatalogResult.Success(
                    listOf(
                        CatalogTrack(
                            providerId = providerId,
                            providerTrackId = "it-1",
                            title = "Preview Song",
                            artist = "Indie Solo",
                            availability = TrackAvailability.PreviewAvailable("https://example.com/p.m4a")
                        )
                    )
                )
            }
        )

        val routeId = CatalogCollectionRoute.artistRouteIdOrNull("itunes", "555")!!
        val vm = createViewModel(routeId, remoteCatalog)
        advanceUntilIdle()

        val state1 = vm.uiState.value.contentState as ArtistDetailContentState.Loaded
        assertThat(state1.albumsSectionState).isEqualTo(ArtistSectionState.Unsupported)
        assertThat(state1.tracksSectionState).isEqualTo(ArtistSectionState.Failed("Tracks rate limited"))

        vm.retryTracksSection()
        advanceUntilIdle()
        val state2 = vm.uiState.value.contentState as ArtistDetailContentState.Loaded
        assertThat(state2.tracksSectionState).isEqualTo(ArtistSectionState.Loaded)
        assertThat(state2.songs).hasSize(1)
        assertThat(state2.songs.single().isPreviewOnly).isTrue()

        // Unsupported provider token crafted externally stays Error, never Local/Empty
        val unsupportedToken = CatalogCollectionRoute.artistRouteIdOrNull("internet_archive", "ia-art") { true }!!
        val unsupportedVm = createViewModel(unsupportedToken, remoteCatalog)
        assertThat(unsupportedVm.uiState.value.contentState).isInstanceOf(ArtistDetailContentState.Error::class.java)
    }

    @Test
    fun remoteArtist_independentPagination_deduplicatesStopsOnZeroProgressAndRecoversError() = runTest(testDispatcher) {
        var failNextTrackPage = true
        val remoteCatalog = FakeArtistCatalogRepository(
            artistHandler = { providerId, artistId ->
                val initAlbums = listOf(CatalogAlbum(providerId, "alb-1", "First Album", "Luna", year = 2023))
                val initTracks = listOf(
                    CatalogTrack(providerId, "tr-1", "First Song", "Luna", durationMs = 120_000L, availability = TrackAvailability.Streamable(true))
                )
                CatalogResult.Success(
                    CatalogArtistResolution(
                        artist = CatalogArtist(providerId, artistId, "Luna", albums = initAlbums, topTracks = initTracks),
                        albumsStatus = CatalogEnrichmentStatus.Loaded(isEmpty = false),
                        tracksStatus = CatalogEnrichmentStatus.Loaded(isEmpty = false),
                        albumsPage = com.arclune.domain.catalog.CatalogPage(
                            items = initAlbums,
                            nextCursor = com.arclune.domain.catalog.CatalogCursor.Offset(20),
                            hasMore = true
                        ),
                        tracksPage = com.arclune.domain.catalog.CatalogPage(
                            items = initTracks,
                            nextCursor = com.arclune.domain.catalog.CatalogCursor.Offset(30),
                            hasMore = true
                        )
                    )
                )
            },
            albumsPageHandler = { providerId, _, _, cursor ->
                val offset = (cursor as? com.arclune.domain.catalog.CatalogCursor.Offset)?.offset ?: 0
                when (offset) {
                    20 -> CatalogResult.Success(
                        com.arclune.domain.catalog.CatalogPage(
                            items = listOf(
                                CatalogAlbum(providerId, "alb-1", "First Album", "Luna", year = 2023),
                                CatalogAlbum(providerId, "alb-2", "Second Album", "Luna", year = 2024)
                            ),
                            nextCursor = com.arclune.domain.catalog.CatalogCursor.Offset(40),
                            hasMore = true
                        )
                    )
                    // Repeated page with zero unseen items simulates /lookup offset immunity -> must stop
                    else -> CatalogResult.Success(
                        com.arclune.domain.catalog.CatalogPage(
                            items = listOf(CatalogAlbum(providerId, "alb-2", "Second Album", "Luna", year = 2024)),
                            nextCursor = com.arclune.domain.catalog.CatalogCursor.Offset(60),
                            hasMore = true
                        )
                    )
                }
            },
            tracksPageHandler = { providerId, _, _, _ ->
                if (failNextTrackPage) {
                    CatalogResult.Error(providerId, "Rate limit hit")
                } else {
                    CatalogResult.Success(
                        com.arclune.domain.catalog.CatalogPage(
                            items = listOf(
                                CatalogTrack(providerId, "tr-1", "First Song", "Luna", durationMs = 120_000L, availability = TrackAvailability.Streamable(true)),
                                CatalogTrack(providerId, "tr-2", "Second Song", "Luna", durationMs = 180_000L, availability = TrackAvailability.Streamable(true))
                            ),
                            nextCursor = null,
                            hasMore = false
                        )
                    )
                }
            }
        )

        val routeId = CatalogCollectionRoute.artistRouteIdOrNull("itunes", "555")!!
        val vm = createViewModel(routeId, remoteCatalog)
        advanceUntilIdle()

        val initial = vm.uiState.value.contentState as ArtistDetailContentState.Loaded
        assertThat(initial.albumsHasMore).isTrue()
        assertThat(initial.tracksHasMore).isTrue()

        // Page 2 albums appends only new album while preserving tracks
        vm.loadMoreAlbums()
        advanceUntilIdle()
        val afterAlbums2 = vm.uiState.value.contentState as ArtistDetailContentState.Loaded
        assertThat(afterAlbums2.albums.map { it.title }).containsExactly("Second Album", "First Album").inOrder()
        assertThat(afterAlbums2.albumsHasMore).isTrue()
        assertThat(afterAlbums2.songs.map { it.title }).containsExactly("First Song")

        // Page 3 albums returns only already-seen items -> zero forward progress terminates pagination cleanly
        vm.loadMoreAlbums()
        advanceUntilIdle()
        val afterAlbums3 = vm.uiState.value.contentState as ArtistDetailContentState.Loaded
        assertThat(afterAlbums3.albums).hasSize(2)
        assertThat(afterAlbums3.albumsHasMore).isFalse()

        // Track load-more failure preserves initial tracks and surfaces inline error
        vm.loadMoreTracks()
        advanceUntilIdle()
        val afterTrackErr = vm.uiState.value.contentState as ArtistDetailContentState.Loaded
        assertThat(afterTrackErr.songs.map { it.title }).containsExactly("First Song")
        assertThat(afterTrackErr.tracksLoadMoreError).isEqualTo("Rate limit hit")
        assertThat(afterTrackErr.tracksHasMore).isTrue()

        // Retry recovers and appends unique second track
        failNextTrackPage = false
        vm.loadMoreTracks()
        advanceUntilIdle()
        val recovered = vm.uiState.value.contentState as ArtistDetailContentState.Loaded
        assertThat(recovered.songs.map { it.title }).containsExactly("First Song", "Second Song").inOrder()
        assertThat(recovered.totalDurationMs).isEqualTo(300_000L)
        assertThat(recovered.tracksLoadMoreError).isNull()
        assertThat(recovered.tracksHasMore).isFalse()
    }

    @Test
    fun concurrentTracksRetry_doesNotCancelOrStallInFlightLoadMoreAlbums() = runTest(testDispatcher) {
        val albumsGate = kotlinx.coroutines.CompletableDeferred<CatalogResult<com.arclune.domain.catalog.CatalogPage<CatalogAlbum>>>()
        val remoteCatalog = FakeArtistCatalogRepository(
            artistHandler = { providerId, artistId ->
                val initAlbums = listOf(CatalogAlbum(providerId, "alb-1", "Album One", "Luna", year = 2023))
                CatalogResult.Success(
                    CatalogArtistResolution(
                        artist = CatalogArtist(providerId, artistId, "Luna", albums = initAlbums, topTracks = emptyList()),
                        albumsStatus = CatalogEnrichmentStatus.Loaded(isEmpty = false),
                        tracksStatus = CatalogEnrichmentStatus.Failed(CatalogProviderFailure(providerId, "Initial track fail")),
                        albumsPage = com.arclune.domain.catalog.CatalogPage(
                            items = initAlbums,
                            nextCursor = com.arclune.domain.catalog.CatalogCursor.Offset(20),
                            hasMore = true
                        )
                    )
                )
            },
            albumsPageHandler = { _, _, _, _ -> albumsGate.await() },
            tracksHandler = { providerId, _ ->
                CatalogResult.Success(
                    listOf(CatalogTrack(providerId, "tr-1", "Recovered Track", "Luna", availability = TrackAvailability.Streamable(true)))
                )
            }
        )

        val routeId = CatalogCollectionRoute.artistRouteIdOrNull("audius", "luna-concurrent")!!
        val vm = createViewModel(routeId, remoteCatalog)
        advanceUntilIdle()

        vm.loadMoreAlbums()
        val whileLoading = vm.uiState.value.contentState as ArtistDetailContentState.Loaded
        assertThat(whileLoading.isLoadingMoreAlbums).isTrue()

        // Retrying failed tracks section while album page is in flight must not stall albums
        vm.retryTracksSection()
        advanceUntilIdle()

        albumsGate.complete(
            CatalogResult.Success(
                com.arclune.domain.catalog.CatalogPage(
                    items = listOf(CatalogAlbum("audius", "alb-2", "Album Two", "Luna", year = 2024)),
                    nextCursor = null,
                    hasMore = false
                )
            )
        )
        advanceUntilIdle()

        val finalLoaded = vm.uiState.value.contentState as ArtistDetailContentState.Loaded
        assertThat(finalLoaded.isLoadingMoreAlbums).isFalse()
        assertThat(finalLoaded.albums.map { it.title }).containsExactly("Album Two", "Album One").inOrder()
        assertThat(finalLoaded.songs.map { it.title }).containsExactly("Recovered Track")
    }
}

package com.arclune.ui.home

import android.net.Uri
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.arclune.core.model.MediaId
import com.arclune.core.platform.PermissionManager
import com.arclune.data.db.ArcluneDatabase
import com.arclune.data.sources.SavedProviderTrackDataSource
import com.arclune.domain.catalog.CatalogAlbum
import com.arclune.domain.catalog.CatalogArtist
import com.arclune.domain.catalog.CatalogResult
import com.arclune.domain.catalog.CatalogTrack
import com.arclune.domain.catalog.TrackAvailability
import com.arclune.domain.model.InteractedPlaylist
import com.arclune.domain.model.PlaybackState
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.recommendation.PlaylistRecommendationEngine
import com.arclune.domain.repository.CatalogArtistResolution
import com.arclune.domain.repository.CatalogBatchResult
import com.arclune.domain.repository.CatalogProviderFailure
import com.arclune.domain.repository.CatalogRepository
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.usecase.AddProviderTrackToPlaylistUseCase
import com.arclune.domain.usecase.AddSongToPlaylistUseCase
import com.arclune.domain.usecase.CreatePlaylistUseCase
import com.arclune.domain.usecase.EnqueueDownloadUseCase
import com.arclune.domain.usecase.FavoriteProviderTrackUseCase
import com.arclune.domain.usecase.GetHomeCatalogDiscoveryUseCase
import com.arclune.domain.usecase.GetMostInteractedPlaylistsUseCase
import com.arclune.domain.usecase.GetPlaylistSongsUseCase
import com.arclune.domain.usecase.GetPlaylistsUseCase
import com.arclune.domain.usecase.GetRecentlyPlayedUseCase
import com.arclune.domain.usecase.GetSongsUseCase
import com.arclune.domain.usecase.ObserveDownloadsUseCase
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.domain.usecase.ToggleFavoriteUseCase
import com.arclune.playback.PlaybackController
import com.arclune.testing.RobolectricComposeHarness
import com.arclune.ui.downloads.SongDownloadHelper
import com.arclune.ui.library.CatalogCollectionRoute
import com.arclune.ui.theme.ArcluneTheme
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.kotlin.any
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class HomeCatalogueIntegrationTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class FakeHomeCatalogRepository : CatalogRepository {
        val searchQueries = mutableListOf<String>()
        val searchCallCount = AtomicInteger(0)

        var albumSearchHandler: suspend (String) -> CatalogBatchResult<CatalogAlbum> = {
            CatalogBatchResult(emptyList(), succeededProviders = setOf("audius"))
        }
        var artistSearchHandler: suspend (String) -> CatalogBatchResult<CatalogArtist> = {
            CatalogBatchResult(emptyList(), succeededProviders = setOf("audius"))
        }
        var trackSearchHandler: suspend (String) -> CatalogBatchResult<CatalogTrack> = {
            CatalogBatchResult(emptyList(), succeededProviders = setOf("audius"))
        }
        var albumDetailHandler: suspend (String, String) -> CatalogResult<CatalogAlbum> = { p, id ->
            CatalogResult.NotFound(p, id)
        }
        var supportedAlbums = setOf("audius", "itunes", "jamendo", "internet_archive", "musopen")
        var supportedArtists = setOf("audius", "itunes", "jamendo")

        override suspend fun searchTracks(query: String, limit: Int, offset: Int, providerFilter: String?): CatalogBatchResult<CatalogTrack> {
            searchCallCount.incrementAndGet()
            return trackSearchHandler(query)
        }

        override suspend fun searchAlbums(query: String, limitPerProvider: Int, offset: Int, providerFilter: String?): CatalogBatchResult<CatalogAlbum> {
            searchQueries.add(query)
            searchCallCount.incrementAndGet()
            return albumSearchHandler(query)
        }

        override suspend fun searchArtists(query: String, limitPerProvider: Int, offset: Int, providerFilter: String?): CatalogBatchResult<CatalogArtist> {
            searchCallCount.incrementAndGet()
            return artistSearchHandler(query)
        }

        override suspend fun getAlbum(providerId: String, providerAlbumId: String): CatalogResult<CatalogAlbum> =
            albumDetailHandler(providerId, providerAlbumId)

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

    private fun song(
        id: String,
        title: String = "Title $id",
        artist: String = "Artist $id",
        album: String = "Album $id",
        genre: String? = null
    ) = Song(
        id = MediaId(id),
        title = title,
        artist = artist,
        album = album,
        durationMs = 180_000L,
        source = SongSource.DEVICE,
        uri = Uri.parse("file:///music/$id.mp3"),
        genre = genre
    )

    private fun buildViewModel(
        songsFlow: MutableStateFlow<List<Song>> = MutableStateFlow(emptyList()),
        recentFlow: MutableStateFlow<List<Song>> = MutableStateFlow(emptyList()),
        favoritesFlow: MutableStateFlow<Set<MediaId>> = MutableStateFlow(emptySet()),
        playlistsFlow: MutableStateFlow<List<Playlist>> = MutableStateFlow(emptyList()),
        interactedFlow: MutableStateFlow<List<InteractedPlaylist>> = MutableStateFlow(emptyList()),
        playlistSongsById: Map<Long, List<Song>> = emptyMap(),
        hasPermission: Boolean = true,
        catalogRepository: CatalogRepository
    ): Pair<HomeViewModel, PlaybackController> {
        val repository = mock(MusicRepository::class.java)
        whenever(repository.getSongs()).thenReturn(songsFlow)
        whenever(repository.getRecentlyPlayedSongs()).thenReturn(recentFlow)
        whenever(repository.getFavoriteSongIds()).thenReturn(favoritesFlow)
        whenever(repository.observeIsFavorite(any())).thenReturn(flowOf(false))
        whenever(repository.getPlaylists()).thenReturn(playlistsFlow)
        playlistSongsById.forEach { (id, tracks) ->
            whenever(repository.getPlaylistSongs(id)).thenReturn(flowOf(tracks))
        }

        val permissionManager = mock(PermissionManager::class.java)
        whenever(permissionManager.hasAudioPermission()).thenReturn(hasPermission)

        val playbackController = mock(PlaybackController::class.java)
        whenever(playbackController.playbackState).thenReturn(MutableStateFlow(PlaybackState()))

        val interactionUseCase = mock(GetMostInteractedPlaylistsUseCase::class.java)
        whenever(interactionUseCase()).thenReturn(interactedFlow)

        val playlistSongsUseCase = mock(GetPlaylistSongsUseCase::class.java)
        whenever(playlistSongsUseCase(any())).thenAnswer { invocation ->
            flowOf(playlistSongsById[invocation.getArgument<Long>(0)].orEmpty())
        }

        val songDownloadHelper = SongDownloadHelper(
            mock(ObserveDownloadsUseCase::class.java),
            mock(EnqueueDownloadUseCase::class.java)
        )

        val vm = HomeViewModel(
            getSongsUseCase = GetSongsUseCase(repository),
            getRecentlyPlayedUseCase = GetRecentlyPlayedUseCase(repository),
            permissionManager = permissionManager,
            playSongUseCase = PlaySongUseCase(playbackController),
            toggleFavoriteUseCase = ToggleFavoriteUseCase(repository),
            addSongToPlaylistUseCase = AddSongToPlaylistUseCase(repository),
            createPlaylistUseCase = CreatePlaylistUseCase(repository),
            getPlaylistsUseCase = GetPlaylistsUseCase(repository),
            getMostInteractedPlaylistsUseCase = interactionUseCase,
            getPlaylistSongsUseCase = playlistSongsUseCase,
            songDownloadHelper = songDownloadHelper,
            musicRepository = repository,
            playbackController = playbackController,
            defaultDispatcher = testDispatcher,
            catalogRepository = catalogRepository,
            recommendationEngine = PlaylistRecommendationEngine()
        )
        return vm to playbackController
    }

    @Test
    fun homeWithNoLocalTracks_displaysRemoteDiscoveryAndFallbackSpotlightAndRespectsCapabilities(): Unit = runBlocking {
        val remoteAlbum = CatalogAlbum(
            providerId = "audius",
            providerAlbumId = "alb-rem-1",
            title = "Astral Drift",
            artist = "Synthia",
            artworkUrl = null,
            trackCount = 4
        )
        val unsupportedAlbum = CatalogAlbum(
            providerId = "jiosaavn",
            providerAlbumId = "jio-1",
            title = "Unsupported Browse Album",
            artist = "Various"
        )
        val spotlightTrack = CatalogTrack(
            providerId = "audius",
            providerTrackId = "tr-spot-1",
            title = "Drift Intro",
            artist = "Synthia",
            availability = TrackAvailability.Streamable(true)
        )
        val previewTrack = CatalogTrack(
            providerId = "itunes",
            providerTrackId = "it-p1",
            title = "Preview Sample",
            artist = "Apple Artist",
            availability = TrackAvailability.PreviewAvailable("https://example.com/preview.m4a")
        )
        val metadataOnlyTrack = CatalogTrack(
            providerId = "itunes",
            providerTrackId = "it-meta",
            title = "Unplayable Meta",
            artist = "Hidden",
            availability = TrackAvailability.MetadataOnly
        )

        val fakeCatalog = FakeHomeCatalogRepository().apply {
            albumSearchHandler = {
                CatalogBatchResult(
                    items = listOf(remoteAlbum, unsupportedAlbum),
                    succeededProviders = setOf("audius")
                )
            }
            artistSearchHandler = {
                CatalogBatchResult(
                    items = listOf(CatalogArtist("audius", "art-1", "Synthia")),
                    succeededProviders = setOf("audius")
                )
            }
            trackSearchHandler = {
                CatalogBatchResult(
                    items = listOf(previewTrack, metadataOnlyTrack),
                    succeededProviders = setOf("itunes")
                )
            }
            albumDetailHandler = { _, _ ->
                CatalogResult.Success(remoteAlbum.copy(tracks = listOf(spotlightTrack)))
            }
        }

        val (vm, controller) = buildViewModel(catalogRepository = fakeCatalog)
        withTimeout(5_000L) {
            while (vm.uiState.value.isLoading || vm.uiState.value.remoteAlbums.isEmpty()) delay(20L)
        }

        val state = vm.uiState.value
        assertThat(state.totalSongs).isEqualTo(0)
        assertThat(state.remoteCatalogState).isEqualTo(RemoteHomeCatalogState.Loaded)
        assertThat(state.remoteAlbums).hasSize(2)
        // MetadataOnly track excluded cleanly from playable Fresh Tracks
        assertThat(state.remoteTracks.map { it.song.title }).containsExactly("Preview Sample")
        assertThat(state.remoteTracks.single().isPreviewOnly).isTrue()

        // Featured Spotlight falls back safely to remote album only when local & playlists absent
        val spotlight = state.featuredSpotlight as FeaturedSpotlight.AlbumSpotlight
        assertThat(spotlight.kicker).isEqualTo("DISCOVER ALBUM")
        assertThat(spotlight.remoteRouteId).isEqualTo(CatalogCollectionRoute.albumRouteIdOrNull(remoteAlbum))

        vm.playFeaturedSpotlight()
        verify(controller).playQueue(listOf(spotlightTrack.toPlayableSongOrNull()!!), 0)

        // Render HomeScreen Compose UI and verify accessible remote cards & inline local notice
        val clickedAlbums = mutableListOf<String>()
        var readyCount = 0
        val activityController = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = activityController.get()
        try {
            RobolectricComposeHarness.withComposeSuspend(
                activity = activity,
                content = {
                    ArcluneTheme {
                        HomeScreen(
                            viewModel = vm,
                            currentPlayingSongId = null,
                            isPlaying = false,
                            onAlbumClick = { clickedAlbums.add(it) },
                            onHomeReady = { readyCount++ }
                        )
                    }
                }
            ) { pump ->
                assertThat(readyCount).isEqualTo(1)
                val nodes = activity.allNodes()
                assertThat(nodes.any { it.hasText("Discover Albums") }).isTrue()
                assertThat(nodes.any { it.hasText("Discover Artists") }).isTrue()
                assertThat(nodes.any { it.hasText("Fresh Tracks") }).isTrue()
                assertThat(nodes.any { it.hasText("No local music found") }).isTrue()
                assertThat(nodes.any { it.hasText("Preview") }).isTrue()

                // Supported remote album navigates cleanly; unsupported album is non-clickable
                val unsupportedNode = nodes.firstOrNull { node ->
                    node.config.getOrNull(SemanticsActions.OnClick) != null &&
                        node.findAllNodes().any { it.hasText("Unsupported Browse Album") }
                }
                assertThat(unsupportedNode).isNull()

                activity.clickNodeWithText("Astral Drift")
                pump()
                assertThat(clickedAlbums).containsExactly(CatalogCollectionRoute.albumRouteIdOrNull(remoteAlbum))
            }
        } finally {
            activityController.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun homeWithPermissionDenied_stillSurfacesRemoteCatalogueAndPlaylistsWithInlinePrompt(): Unit = runBlocking {
        val curatedPlaylist = Playlist(id = -101L, name = "Curated Starter", isCurated = true, songCount = 1)
        val fakeCatalog = FakeHomeCatalogRepository().apply {
            albumSearchHandler = {
                CatalogBatchResult(
                    items = listOf(CatalogAlbum("jamendo", "jam-1", "Open Seas", "Mariner")),
                    succeededProviders = setOf("jamendo")
                )
            }
        }

        val (vm, _) = buildViewModel(
            playlistsFlow = MutableStateFlow(listOf(curatedPlaylist)),
            playlistSongsById = mapOf(-101L to listOf(song("c1", artist = "Anuv Jain", genre = "Indie Folk"))),
            hasPermission = false,
            catalogRepository = fakeCatalog
        )

        withTimeout(5_000L) {
            while (vm.uiState.value.isLoading || vm.uiState.value.remoteAlbums.isEmpty()) delay(20L)
        }

        val state = vm.uiState.value
        assertThat(state.hasPermission).isFalse()
        assertThat(state.displayedPlaylists.map { it.name }).containsExactly("Curated Starter")
        assertThat(state.remoteAlbums.map { it.album.title }).containsExactly("Open Seas")
        // Featured Spotlight priority preserved: curated playlist ahead of remote album fallback
        assertThat(state.featuredSpotlight).isInstanceOf(FeaturedSpotlight.PlaylistSpotlight::class.java)
    }

    @Test
    fun partialAndTotalFailures_preserveLocalContent_andRetryRecovers(): Unit = runBlocking {
        var mode = "all_failed"
        val localTrack = song("l1", artist = "Local Star", album = "Home Grown")
        val fakeCatalog = FakeHomeCatalogRepository().apply {
            albumSearchHandler = {
                when (mode) {
                    "all_failed" -> CatalogBatchResult(
                        items = emptyList(),
                        failedProviders = mapOf("audius" to CatalogProviderFailure("audius", "Offline"))
                    )
                    "partial" -> CatalogBatchResult(
                        items = listOf(CatalogAlbum("jamendo", "j-1", "Partial Album", "Band")),
                        succeededProviders = setOf("jamendo"),
                        failedProviders = mapOf("audius" to CatalogProviderFailure("audius", "503"))
                    )
                    else -> CatalogBatchResult(
                        items = listOf(CatalogAlbum("audius", "a-1", "Recovered Album", "Band")),
                        succeededProviders = setOf("audius")
                    )
                }
            }
            artistSearchHandler = {
                when (mode) {
                    "all_failed" -> CatalogBatchResult(
                        items = emptyList(),
                        failedProviders = mapOf("audius" to CatalogProviderFailure("audius", "Offline"))
                    )
                    else -> CatalogBatchResult(emptyList(), succeededProviders = setOf("audius"))
                }
            }
            trackSearchHandler = {
                when (mode) {
                    "all_failed" -> CatalogBatchResult(
                        items = emptyList(),
                        failedProviders = mapOf("discovery" to CatalogProviderFailure("discovery", "Offline"))
                    )
                    else -> CatalogBatchResult(emptyList(), succeededProviders = setOf("audius"))
                }
            }
        }

        val (vm, _) = buildViewModel(
            songsFlow = MutableStateFlow(listOf(localTrack)),
            recentFlow = MutableStateFlow(listOf(localTrack)),
            catalogRepository = fakeCatalog
        )

        withTimeout(5_000L) {
            while (vm.uiState.value.remoteCatalogState !is RemoteHomeCatalogState.AllFailed) delay(20L)
        }
        assertThat(vm.uiState.value.recentlyPlayed.map { it.id.value }).containsExactly("l1")
        assertThat(vm.uiState.value.albums.map { it.title }).containsExactly("Home Grown")

        mode = "partial"
        vm.retryRemoteCatalog()
        withTimeout(5_000L) {
            while (vm.uiState.value.remoteCatalogState !is RemoteHomeCatalogState.PartialFailure) delay(20L)
        }
        assertThat(vm.uiState.value.remoteAlbums.map { it.album.title }).containsExactly("Partial Album")
        assertThat(vm.uiState.value.recentlyPlayed.map { it.id.value }).containsExactly("l1")

        mode = "ok"
        vm.retryRemoteCatalog()
        withTimeout(5_000L) {
            while (vm.uiState.value.remoteCatalogState !is RemoteHomeCatalogState.Loaded) delay(20L)
        }
        assertThat(vm.uiState.value.remoteAlbums.map { it.album.title }).containsExactly("Recovered Album")
    }

    @Test
    fun deterministicSeedSelection_andNoDuplicateCallsOnUnrelatedEmissions_andPickedForYouUnchanged(): Unit = runBlocking {
        val fakeCatalog = FakeHomeCatalogRepository()
        val discoveryUseCase = GetHomeCatalogDiscoveryUseCase(fakeCatalog)

        // Priority 1: interleaves ranked artist and genres (up to 4 seeds), deduplicating case-insensitively and stripping placeholders
        val personalSeeds = discoveryUseCase.deriveSeeds(
            favoriteSongs = listOf(song("f1", artist = "Unknown Artist", genre = "Unknown")),
            recentlyPlayed = listOf(
                song("h1", artist = "Nusrat feat. Rahat", genre = "Qawwali, Classical"),
                song("h2", artist = "Nusrat", genre = "qawwali")
            ),
            curatedPlaylistSongs = listOf(song("c1", artist = "Other", genre = "Jazz"))
        )
        assertThat(personalSeeds).containsExactly("Nusrat", "Qawwali", "Classical", "Jazz").inOrder()

        // Priority 2: curated playlist metadata used when personal history absent
        val curatedSeeds = discoveryUseCase.deriveSeeds(
            favoriteSongs = emptyList(),
            recentlyPlayed = emptyList(),
            curatedPlaylistSongs = listOf(song("c1", artist = "Kaavish", genre = "Ghazal"))
        )
        assertThat(curatedSeeds).containsExactly("Kaavish", "Ghazal").inOrder()

        // Priority 3: explicit fallback queries when both empty
        val fallbackSeeds = discoveryUseCase.deriveSeeds(emptyList(), emptyList(), emptyList())
        assertThat(fallbackSeeds).isEqualTo(GetHomeCatalogDiscoveryUseCase.FALLBACK_SEEDS)

        // Unrelated DB emissions (playlist list updates, extra non-seed songs) do NOT trigger repeat network calls
        val favSong = song("f1", artist = "Seed Artist", album = "Album 1", genre = "Lo-Fi")
        val candidateLocal = song("l2", artist = "Seed Artist", album = "Album 2", genre = "Lo-Fi")
        val songsFlow = MutableStateFlow(listOf(favSong, candidateLocal))
        val playlistsFlow = MutableStateFlow(listOf(Playlist(1L, "My List")))
        fakeCatalog.trackSearchHandler = {
            CatalogBatchResult(
                items = listOf(CatalogTrack("audius", "rem-t1", "Remote Song", "Seed Artist", availability = TrackAvailability.Streamable(true))),
                succeededProviders = setOf("audius")
            )
        }

        val (vm, _) = buildViewModel(
            songsFlow = songsFlow,
            favoritesFlow = MutableStateFlow(setOf(favSong.id)),
            playlistsFlow = playlistsFlow,
            catalogRepository = fakeCatalog
        )
        withTimeout(5_000L) {
            while (vm.uiState.value.remoteCatalogState !is RemoteHomeCatalogState.Loaded) delay(20L)
        }
        val initialCallCount = fakeCatalog.searchCallCount.get()
        assertThat(fakeCatalog.searchQueries).containsExactly("Seed Artist", "Lo-Fi").inOrder()
        // Picked for You remains purely local candidate pool
        assertThat(vm.uiState.value.recommendations.map { it.id.value }).containsExactly("l2")

        // Unrelated playlist emission with identical seeds must not call CatalogRepository again
        playlistsFlow.value = listOf(Playlist(1L, "My List"), Playlist(2L, "Second List"))
        delay(80L)
        assertThat(fakeCatalog.searchCallCount.get()).isEqualTo(initialCallCount)
    }

    @Test
    @Config(sdk = [34])
    fun freshTracksContextMenu_reflectsObservedSavedFavoriteStateAcrossAddAndRemove(): Unit = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            ArcluneDatabase::class.java
        ).allowMainThreadQueries().build()
        val savedDataSource = SavedProviderTrackDataSource(
            db.savedProviderTrackDao(),
            emptyList(),
            testDispatcher
        )

        val favoritesState = MutableStateFlow<Set<MediaId>>(emptySet())
        val repoWithSavedIds = object : MusicRepository {
            private suspend fun equivalentIds(rawId: String): Set<String> {
                val out = linkedSetOf(rawId)
                if (rawId.startsWith("online:")) {
                    val rest = rawId.removePrefix("online:")
                    val pid = rest.substringBefore(":")
                    val tid = rest.substringAfter(":", "")
                    if (pid.isNotBlank() && tid.isNotBlank()) {
                        savedDataSource.getSavedEntity(pid, tid)?.let { out.add("saved_${it.id}") }
                    }
                }
                return out
            }

            override fun getSongs(): Flow<List<Song>> = flowOf(emptyList())
            override fun getAlbums(): Flow<List<com.arclune.domain.model.Album>> = emptyFlow()
            override fun getArtists(): Flow<List<com.arclune.domain.model.Artist>> = emptyFlow()
            override fun getPlaylists(): Flow<List<Playlist>> = flowOf(emptyList())
            override fun getPlaylistsWithCounts(): Flow<List<Playlist>> = flowOf(emptyList())
            override fun getFavoriteSongIds(): Flow<Set<MediaId>> = favoritesState
            override fun getRecentlyPlayedSongs(): Flow<List<Song>> = flowOf(emptyList())
            override fun searchSongs(query: String): Flow<List<Song>> = emptyFlow()
            override fun getPlaylistSongs(playlistId: Long): Flow<List<Song>> = flowOf(emptyList())
            override suspend fun isFavorite(songId: MediaId): Boolean {
                val ids = equivalentIds(songId.value)
                return favoritesState.value.any { it.value in ids }
            }
            override fun observeIsFavorite(songId: MediaId): Flow<Boolean> =
                favoritesState.map { favs ->
                    val ids = equivalentIds(songId.value)
                    favs.any { it.value in ids }
                }
            override suspend fun toggleFavorite(songId: MediaId): Boolean {
                val ids = equivalentIds(songId.value)
                val current = favoritesState.value.toMutableSet()
                val removed = current.removeAll { it.value in ids }
                return if (removed) {
                    favoritesState.value = current
                    false
                } else {
                    current.add(songId)
                    favoritesState.value = current
                    true
                }
            }
            override suspend fun createPlaylist(name: String): Long = 1L
            override suspend fun renamePlaylist(playlistId: Long, newName: String) {}
            override suspend fun deletePlaylist(playlistId: Long) {}
            override suspend fun addSongToPlaylist(playlistId: Long, songId: MediaId) {}
            override suspend fun removeSongFromPlaylist(playlistId: Long, songId: MediaId) {}
            override suspend fun recordRecentlyPlayed(songId: MediaId) {}
            override suspend fun clearHistory() {}
        }

        val freshTrack = CatalogTrack(
            providerId = "audius",
            providerTrackId = "fresh-1",
            title = "Fresh Star",
            artist = "Nebula",
            album = "Void",
            durationMs = 205_000L,
            artworkUrl = null,
            availability = TrackAvailability.Streamable(true)
        )
        val freshSong = freshTrack.toPlayableSongOrNull()!!
        assertThat(freshSong.id.value).isEqualTo("online:audius:fresh-1")

        val fakeCatalog = FakeHomeCatalogRepository().apply {
            trackSearchHandler = {
                CatalogBatchResult(items = listOf(freshTrack), succeededProviders = setOf("audius"))
            }
        }
        val permissionManager = mock(PermissionManager::class.java).apply {
            whenever(hasAudioPermission()).thenReturn(true)
        }
        val playbackController = mock(PlaybackController::class.java).apply {
            whenever(playbackState).thenReturn(MutableStateFlow(PlaybackState()))
        }
        val interactionUseCase = mock(GetMostInteractedPlaylistsUseCase::class.java).apply {
            whenever(invoke()).thenReturn(flowOf(emptyList()))
        }
        val playlistSongsUseCase = mock(GetPlaylistSongsUseCase::class.java).apply {
            whenever(invoke(any())).thenReturn(flowOf(emptyList()))
        }
        val songDownloadHelper = SongDownloadHelper(
            mock(ObserveDownloadsUseCase::class.java).apply { whenever(invoke()).thenReturn(flowOf(emptyList())) },
            mock(EnqueueDownloadUseCase::class.java)
        )

        val vm = HomeViewModel(
            getSongsUseCase = GetSongsUseCase(repoWithSavedIds),
            getRecentlyPlayedUseCase = GetRecentlyPlayedUseCase(repoWithSavedIds),
            permissionManager = permissionManager,
            playSongUseCase = PlaySongUseCase(playbackController),
            toggleFavoriteUseCase = ToggleFavoriteUseCase(repoWithSavedIds),
            addSongToPlaylistUseCase = AddSongToPlaylistUseCase(repoWithSavedIds),
            createPlaylistUseCase = CreatePlaylistUseCase(repoWithSavedIds),
            getPlaylistsUseCase = GetPlaylistsUseCase(repoWithSavedIds),
            getMostInteractedPlaylistsUseCase = interactionUseCase,
            getPlaylistSongsUseCase = playlistSongsUseCase,
            songDownloadHelper = songDownloadHelper,
            musicRepository = repoWithSavedIds,
            playbackController = playbackController,
            defaultDispatcher = testDispatcher,
            catalogRepository = fakeCatalog,
            favoriteProviderTrackUseCase = FavoriteProviderTrackUseCase(savedDataSource, repoWithSavedIds),
            addProviderTrackToPlaylistUseCase = AddProviderTrackToPlaylistUseCase(savedDataSource, repoWithSavedIds),
            recommendationEngine = PlaylistRecommendationEngine()
        )

        withTimeout(5_000L) {
            while (vm.uiState.value.remoteTracks.isEmpty()) delay(20L)
        }

        val activityController = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = activityController.get()
        try {
            RobolectricComposeHarness.withComposeSuspend(
                activity = activity,
                content = {
                    ArcluneTheme {
                        HomeScreen(
                            viewModel = vm,
                            currentPlayingSongId = null,
                            isPlaying = false
                        )
                    }
                }
            ) { pump ->
                // 1. Initially not bookmarked -> context menu displays Bookmark
                assertThat(vm.observeIsFavorite(freshSong.id).first()).isFalse()
                delay(50L)
                pump()
                activity.longClickNodeWithText("Fresh Star")
                pump()
                assertThat(RobolectricComposeHarness.collectAllWindowSemanticsNodes(activity).any { it.hasExactText("Bookmark") }).isTrue()
                assertThat(RobolectricComposeHarness.collectAllWindowSemanticsNodes(activity).any { it.hasExactText("Remove Bookmark") }).isFalse()

                // 2. Click Bookmark -> persists as saved_<id>, observed favorite flips true
                clickWindowNodeWithText(activity, "Bookmark")
                withTimeout(5_000L) {
                    while (!vm.observeIsFavorite(freshSong.id).first()) delay(10L)
                }
                val savedTracks = savedDataSource.getSavedTracks()
                assertThat(savedTracks).hasSize(1)
                val savedId = savedTracks.single().id
                assertThat(savedId.value).startsWith("saved_")
                // favoritesState intentionally holds ONLY saved_<id>, NOT online:audius:fresh-1
                assertThat(favoritesState.value).containsExactly(savedId)

                // Wait past CrimsonDialogShell's 120ms exit delay on composeDispatcher so the dismissed dialog unmounts cleanly
                shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(200))
                repeat(3) { pump() }

                // 3. Reopen context menu on Fresh Star -> displays Remove Bookmark
                activity.longClickNodeWithText("Fresh Star")
                pump()
                assertThat(RobolectricComposeHarness.collectAllWindowSemanticsNodes(activity).any { it.hasExactText("Remove Bookmark") }).isTrue()
                assertThat(RobolectricComposeHarness.collectAllWindowSemanticsNodes(activity).any { it.hasExactText("Bookmark") }).isFalse()

                // 4. Click Remove Bookmark -> unfavorites cleanly and menu reverts to Bookmark
                clickWindowNodeWithText(activity, "Remove Bookmark")
                withTimeout(5_000L) {
                    while (vm.observeIsFavorite(freshSong.id).first()) delay(10L)
                }
                assertThat(favoritesState.value).isEmpty()

                shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(200))
                repeat(3) { pump() }
                activity.longClickNodeWithText("Fresh Star")
                pump()
                assertThat(RobolectricComposeHarness.collectAllWindowSemanticsNodes(activity).any { it.hasExactText("Bookmark") }).isTrue()
                assertThat(RobolectricComposeHarness.collectAllWindowSemanticsNodes(activity).any { it.hasExactText("Remove Bookmark") }).isFalse()
            }
        } finally {
            activityController.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
            db.close()
        }
    }

    private fun ComponentActivity.allNodes(width: Int = 1080, height: Int = 2400): List<SemanticsNode> {
        val content = findViewById<ViewGroup>(android.R.id.content)
        fun findRoot(v: View): RootForTest? {
            if (v is RootForTest) return v
            if (v is ViewGroup) {
                for (i in 0 until v.childCount) {
                    findRoot(v.getChildAt(i))?.let { return it }
                }
            }
            return null
        }
        val root = checkNotNull(findRoot(content)) as View
        root.requestLayout()
        root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, width, height)
        return (root as RootForTest).semanticsOwner.rootSemanticsNode.findAllNodes()
    }

    private fun SemanticsNode.findAllNodes(): List<SemanticsNode> {
        val list = mutableListOf<SemanticsNode>()
        fun collect(node: SemanticsNode) {
            list.add(node)
            for (c in node.children) collect(c)
        }
        collect(this)
        return list
    }

    private fun SemanticsNode.hasText(expected: String): Boolean {
        val texts = config.getOrNull(SemanticsProperties.Text) ?: return false
        return texts.any { it.text.contains(expected) }
    }

    private fun SemanticsNode.hasExactText(expected: String): Boolean {
        val texts = config.getOrNull(SemanticsProperties.Text) ?: return false
        return texts.any { it.text == expected }
    }

    private fun ComponentActivity.clickNodeWithText(text: String) {
        val target = checkNotNull(
            allNodes().lastOrNull { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.findAllNodes().any { it.hasText(text) }
            }
        ) { "No clickable semantics node containing text '$text'" }
        target.config[SemanticsActions.OnClick].action?.invoke()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun ComponentActivity.longClickNodeWithText(text: String) {
        val target = checkNotNull(
            allNodes().lastOrNull { node ->
                node.config.getOrNull(SemanticsActions.OnLongClick) != null &&
                    node.findAllNodes().any { it.hasText(text) }
            }
        ) { "No long-clickable semantics node containing text '$text'" }
        target.config[SemanticsActions.OnLongClick].action?.invoke()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun allWindowSemanticsNodes(): List<SemanticsNode> {
        fun findRoots(v: View, out: MutableList<RootForTest>) {
            if (v is RootForTest) out.add(v)
            if (v is ViewGroup) {
                for (i in 0 until v.childCount) {
                    findRoots(v.getChildAt(i), out)
                }
            }
        }
        val roots = mutableListOf<RootForTest>()
        WindowInspector.getGlobalWindowViews().forEach { windowView ->
            findRoots(windowView, roots)
        }
        return roots.flatMap { it.semanticsOwner.rootSemanticsNode.findAllNodes() }
    }

    private fun clickWindowNodeWithText(activity: ComponentActivity, text: String) {
        val target = checkNotNull(
            RobolectricComposeHarness.collectAllWindowSemanticsNodes(activity).lastOrNull { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.findAllNodes().any { it.hasText(text) }
            }
        ) { "No clickable dialog semantics node containing text '$text'" }
        target.config[SemanticsActions.OnClick].action?.invoke()
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun homeCatalogDiscovery_excludesInternetArchiveFromAllShelvesAndFailures_whilePreservingOtherProviders(): Unit = runBlocking {
        val archiveAlbum = CatalogAlbum("internet_archive", "ia-alb", "Archive Speech", "Speaker")
        val musicAlbum = CatalogAlbum("audius", "au-alb", "Crimson Sky", "Nora")
        val archiveArtist = CatalogArtist("internet_archive", "ia-art", "Archive Narrator")
        val musicArtist = CatalogArtist("audius", "au-art", "Nora")
        val archiveTrack = CatalogTrack(
            providerId = "internet_archive",
            providerTrackId = "ia-tr",
            title = "Old Broadcast",
            artist = "Announcer",
            availability = TrackAvailability.Streamable(true)
        )
        val musicTrack = CatalogTrack(
            providerId = "audius",
            providerTrackId = "au-tr",
            title = "Midnight Riff",
            artist = "Nora",
            availability = TrackAvailability.Streamable(true)
        )

        val fakeCatalog = FakeHomeCatalogRepository().apply {
            albumSearchHandler = {
                CatalogBatchResult(
                    items = listOf(archiveAlbum, musicAlbum),
                    succeededProviders = setOf("internet_archive", "audius"),
                    failedProviders = mapOf(
                        "internet_archive" to CatalogProviderFailure("internet_archive", "Archive timeout")
                    )
                )
            }
            artistSearchHandler = {
                CatalogBatchResult(
                    items = listOf(archiveArtist, musicArtist),
                    succeededProviders = setOf("internet_archive", "audius")
                )
            }
            trackSearchHandler = {
                CatalogBatchResult(
                    items = listOf(archiveTrack, musicTrack),
                    succeededProviders = setOf("internet_archive", "audius")
                )
            }
        }

        val (vm, _) = buildViewModel(catalogRepository = fakeCatalog)
        withTimeout(5_000L) {
            while (vm.uiState.value.remoteAlbums.isEmpty()) delay(20L)
        }

        val state = vm.uiState.value
        assertThat(state.remoteCatalogState).isEqualTo(RemoteHomeCatalogState.Loaded)
        assertThat(state.remoteAlbums.map { it.album.providerId }).containsExactly("audius")
        assertThat(state.remoteArtists.map { it.artist.providerId }).containsExactly("audius")
        assertThat(state.remoteTracks.map { it.track.providerId }).containsExactly("audius")
    }

    @Test
    @Config(sdk = [34])
    fun homeCatalogDiscovery_unconfiguredProviderHidesWarning_genuineFailureShowsBannerAndRetryClears(): Unit = runBlocking {
        val unconfiguredProvider = object : com.arclune.domain.catalog.AlbumSearchCapable,
            com.arclune.domain.catalog.AlbumDetailCapable,
            com.arclune.domain.catalog.ArtistSearchCapable,
            com.arclune.domain.catalog.ArtistDetailCapable,
            com.arclune.domain.catalog.ArtistAlbumsCapable,
            com.arclune.domain.catalog.ArtistTracksCapable,
            com.arclune.domain.catalog.RelatedTracksCapable,
            com.arclune.domain.catalog.ConfigurableCatalogProvider {
            override val providerId = "openverse"
            override fun isProviderConfigured() = false
            override suspend fun searchAlbums(query: String, limit: Int, offset: Int) = CatalogResult.Unsupported(providerId, "searchAlbums")
            override suspend fun getAlbum(providerAlbumId: String) = CatalogResult.Unsupported(providerId, "getAlbum")
            override suspend fun searchArtists(query: String, limit: Int, offset: Int) = CatalogResult.Unsupported(providerId, "searchArtists")
            override suspend fun getArtist(providerArtistId: String) = CatalogResult.Unsupported(providerId, "getArtist")
            override suspend fun getArtistAlbums(providerArtistId: String, limit: Int, offset: Int) = CatalogResult.Unsupported(providerId, "getArtistAlbums")
            override suspend fun getArtistTracks(providerArtistId: String, limit: Int, offset: Int) = CatalogResult.Unsupported(providerId, "getArtistTracks")
            override suspend fun getRelatedTracks(providerTrackId: String, limit: Int, offset: Int) = CatalogResult.Unsupported(providerId, "getRelatedTracks")
        }
        var failAudius = false
        val audiusAlbums = object : com.arclune.domain.catalog.AlbumSearchCapable {
            override val providerId = "audius"
            override suspend fun searchAlbums(query: String, limit: Int, offset: Int) =
                if (failAudius) CatalogResult.Error("audius", "503 Service Unavailable")
                else CatalogResult.Success(
                    listOf(CatalogAlbum("audius", "au-1", "Healthy Waves", "Luna"))
                )
        }
        val audiusArtists = object : com.arclune.domain.catalog.ArtistSearchCapable {
            override val providerId = "audius"
            override suspend fun searchArtists(query: String, limit: Int, offset: Int) =
                CatalogResult.Success(listOf(CatalogArtist("audius", "ar-1", "Luna")))
        }
        val healthyItunesAlbums = object : com.arclune.domain.catalog.AlbumSearchCapable {
            override val providerId = "itunes"
            override suspend fun searchAlbums(query: String, limit: Int, offset: Int) =
                CatalogResult.Success(listOf(CatalogAlbum("itunes", "it-1", "iTunes Echo", "Luna")))
        }

        val discoveryRepo = object : com.arclune.domain.repository.DiscoveryRepository {
            override suspend fun search(query: String) = com.arclune.core.common.Result.Success(
                listOf(
                    com.arclune.domain.model.DiscoveryItem(
                        provider = "audius",
                        providerItemId = "tr-1",
                        title = "Healthy Stream",
                        artist = "Luna",
                        album = "Healthy Waves",
                        artworkUrl = null,
                        durationMs = 180_000L,
                        extra = mapOf("streamUri" to "https://example.com/stream.mp3")
                    )
                )
            )
        }

        var nowMs = 10_000L
        val realCatalogRepo = com.arclune.data.repository.CatalogRepositoryImpl(
            discoveryRepository = discoveryRepo,
            musicRepository = org.mockito.Mockito.mock(MusicRepository::class.java).apply {
                whenever(getSongs()).thenReturn(flowOf(emptyList()))
            },
            albumSearchProviders = setOf(unconfiguredProvider, audiusAlbums, healthyItunesAlbums),
            albumDetailProviders = setOf(unconfiguredProvider),
            artistSearchProviders = setOf(unconfiguredProvider, audiusArtists),
            artistDetailProviders = setOf(unconfiguredProvider),
            artistAlbumsProviders = setOf(unconfiguredProvider),
            artistTracksProviders = setOf(unconfiguredProvider),
            relatedTracksProviders = setOf(unconfiguredProvider),
            ioDispatcher = testDispatcher,
            defaultDispatcher = testDispatcher,
            clockMs = { nowMs }
        )

        val (vm, _) = buildViewModel(catalogRepository = realCatalogRepo)
        withTimeout(5_000L) {
            while (vm.uiState.value.isLoading || vm.uiState.value.remoteAlbums.isEmpty()) delay(20L)
        }

        // Unconfigured Jamendo must NOT produce PartialFailure or persistent warning
        assertThat(vm.uiState.value.remoteCatalogState).isEqualTo(RemoteHomeCatalogState.Loaded)
        assertThat(vm.uiState.value.remoteAlbums.map { it.album.title }).containsExactly("iTunes Echo", "Healthy Waves")

        val activityController = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = activityController.get()
        try {
            RobolectricComposeHarness.withComposeSuspend(
                activity = activity,
                content = {
                    ArcluneTheme {
                        HomeScreen(
                            viewModel = vm,
                            currentPlayingSongId = null,
                            isPlaying = false
                        )
                    }
                }
            ) { pump ->
                assertThat(activity.allNodes().any { it.hasText("Some music providers could not be reached.") }).isFalse()

                // After search cache TTL expires, genuine Audius failure surfaces PartialFailure warning
                // while keeping healthy iTunes shelf visible
                nowMs += 6 * 60_000L
                failAudius = true
                vm.retryRemoteCatalog()
                withTimeout(5_000L) {
                    while (vm.uiState.value.remoteCatalogState !is RemoteHomeCatalogState.PartialFailure) delay(20L)
                }
                pump()
                assertThat(vm.uiState.value.remoteAlbums.map { it.album.title }).containsExactly("iTunes Echo")
                assertThat(activity.allNodes().any { it.hasText("Some music providers could not be reached.") }).isTrue()

                // Partial failure is NOT cached, so immediate recovery clears stale banner and restores Healthy Waves
                failAudius = false
                vm.retryRemoteCatalog()
                withTimeout(5_000L) {
                    while (vm.uiState.value.remoteCatalogState !is RemoteHomeCatalogState.Loaded) delay(20L)
                }
                pump()
                assertThat(vm.uiState.value.remoteAlbums.map { it.album.title }).containsExactly("iTunes Echo", "Healthy Waves")
                assertThat(activity.allNodes().any { it.hasText("Some music providers could not be reached.") }).isFalse()
            }
        } finally {
            activityController.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }
}

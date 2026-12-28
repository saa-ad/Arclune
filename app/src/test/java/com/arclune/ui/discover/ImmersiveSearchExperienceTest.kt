package com.arclune.ui.discover

import android.content.Context
import android.content.ContextWrapper
import android.content.res.Resources
import android.net.Uri
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.lifecycle.SavedStateHandle
import com.arclune.core.common.Result
import com.arclune.core.model.MediaId
import com.arclune.data.db.SearchHistoryDao
import com.arclune.data.db.SearchHistoryEntity
import com.arclune.data.sources.SavedProviderTrackDataSource
import com.arclune.domain.model.Album
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.model.PlaybackState
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.provider.DownloadInfo
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderTrack
import com.arclune.domain.repository.DiscoveryRepository
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.search.SearchDeduplicator
import com.arclune.domain.search.SearchQueryNormalizer
import com.arclune.domain.search.SearchRanker
import com.arclune.domain.search.SearchRelevanceScorer
import com.arclune.domain.search.SearchResultNormalizer
import com.arclune.domain.usecase.AddProviderTrackToPlaylistUseCase
import com.arclune.domain.usecase.AddSongToPlaylistUseCase
import com.arclune.domain.usecase.CreatePlaylistUseCase
import com.arclune.domain.usecase.EnqueueDownloadUseCase
import com.arclune.domain.usecase.FavoriteProviderTrackUseCase
import com.arclune.domain.usecase.GetDiscoverFeedUseCase
import com.arclune.domain.usecase.GetDownloadCapabilityUseCase
import com.arclune.domain.usecase.GetPlaybackCapabilityUseCase
import com.arclune.domain.usecase.GetPlaylistsUseCase
import com.arclune.domain.usecase.GetSearchHistoryUseCase
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.domain.usecase.RemoveSongFromPlaylistUseCase
import com.arclune.domain.usecase.SaveSearchQueryUseCase
import com.arclune.domain.usecase.SearchDiscoveryUseCase
import com.arclune.playback.PlaybackController
import com.arclune.ui.components.crimsonBottomNavItems
import com.arclune.ui.navigation.Screen
import com.arclune.ui.theme.ArcluneTheme
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ImmersiveSearchExperienceTest {

    private lateinit var testScheduler: TestCoroutineScheduler
    private lateinit var dispatcher: kotlinx.coroutines.test.TestDispatcher

    @Before
    fun setUp() {
        testScheduler = TestCoroutineScheduler()
        dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class FakeHistoryDao(initial: List<String> = emptyList()) : SearchHistoryDao {
        private val flow = MutableStateFlow(initial)
        override fun observeSearchHistory(): Flow<List<String>> = flow
        override suspend fun insert(entity: SearchHistoryEntity) {
            flow.value = listOf(entity.query) + flow.value.filterNot { it.equals(entity.query, ignoreCase = true) }
        }
        override suspend fun delete(query: String) {
            flow.value = flow.value.filterNot { it == query }
        }
        override suspend fun clearAll() {
            flow.value = emptyList()
        }
    }

    private class SafeResourcesContext(base: Context) : ContextWrapper(base) {
        private val safeResources = object : Resources(
            base.resources.assets,
            base.resources.displayMetrics,
            base.resources.configuration
        ) {
            override fun getText(id: Int): CharSequence =
                try { super.getText(id) } catch (_: NotFoundException) { "" }
            override fun getString(id: Int): String =
                try { super.getString(id) } catch (_: NotFoundException) { "" }
        }
        override fun getResources(): Resources = safeResources
    }

    private fun song(
        id: String,
        title: String,
        artist: String = "Artist",
        album: String = "Album",
        providerId: String? = null,
        genre: String? = null,
        artworkUri: Uri? = null
    ) = Song(
        id = MediaId(id),
        title = title,
        artist = artist,
        album = album,
        durationMs = 180_000L,
        source = SongSource.DEVICE,
        uri = Uri.parse("file:///$id.mp3"),
        artworkUri = artworkUri,
        providerId = providerId,
        providerTrackId = providerId?.let { "pt_$id" },
        genre = genre
    )

    private fun createViewModel(
        discoveryRepo: DiscoveryRepository,
        musicRepo: MusicRepository,
        historyDao: SearchHistoryDao = FakeHistoryDao(),
        providers: List<MusicProvider> = emptyList()
    ): DiscoverViewModel {
        val norm = SearchQueryNormalizer()
        val ranker = SearchRanker(norm, SearchResultNormalizer(norm), SearchDeduplicator(), SearchRelevanceScorer())
        val playbackController: PlaybackController = mock()
        whenever(playbackController.playbackState).thenReturn(MutableStateFlow(PlaybackState()))
        val savedTrackDataSource: SavedProviderTrackDataSource = mock()
        val feedUseCase = GetDiscoverFeedUseCase(
            providers = providers,
            discoveryRepository = discoveryRepo,
            musicRepository = musicRepo,
            ioDispatcher = dispatcher
        )
        return DiscoverViewModel(
            searchDiscoveryUseCase = SearchDiscoveryUseCase(discoveryRepo, ranker, defaultDispatcher = dispatcher),
            getDownloadCapabilityUseCase = GetDownloadCapabilityUseCase(mock()),
            getPlaybackCapabilityUseCase = GetPlaybackCapabilityUseCase(mock()),
            enqueueDownloadUseCase = mock(),
            playbackController = playbackController,
            savedTrackDataSource = savedTrackDataSource,
            providers = providers,
            addSongToPlaylistUseCase = AddSongToPlaylistUseCase(musicRepo),
            removeSongFromPlaylistUseCase = RemoveSongFromPlaylistUseCase(musicRepo),
            getPlaylistsUseCase = GetPlaylistsUseCase(musicRepo),
            createPlaylistUseCase = CreatePlaylistUseCase(musicRepo),
            addProviderTrackToPlaylistUseCase = AddProviderTrackToPlaylistUseCase(savedTrackDataSource, musicRepo),
            favoriteProviderTrackUseCase = FavoriteProviderTrackUseCase(savedTrackDataSource, musicRepo),
            musicRepository = musicRepo,
            playSongUseCase = PlaySongUseCase(playbackController),
            resolutionCoordinator = null,
            catalogRepository = null,
            discoveryRepository = discoveryRepo,
            savedStateHandle = SavedStateHandle(),
            getDiscoverFeedUseCase = feedUseCase,
            saveSearchQueryUseCase = SaveSearchQueryUseCase(historyDao),
            getSearchHistoryUseCase = GetSearchHistoryUseCase(historyDao),
            marker = Unit
        )
    }

    private fun mockMusicRepo(
        songs: List<Song> = emptyList(),
        albums: List<Album> = emptyList(),
        recent: List<Song> = emptyList(),
        favoriteIds: Set<MediaId> = emptySet(),
        playlists: List<Playlist> = emptyList(),
        playlistSongs: Map<Long, List<Song>> = emptyMap()
    ): MusicRepository {
        val repo: MusicRepository = mock()
        whenever(repo.getSongs()).thenReturn(flowOf(songs))
        whenever(repo.getAlbums()).thenReturn(flowOf(albums))
        whenever(repo.getArtists()).thenReturn(flowOf(emptyList()))
        whenever(repo.getRecentlyPlayedSongs()).thenReturn(flowOf(recent))
        whenever(repo.getFavoriteSongIds()).thenReturn(flowOf(favoriteIds))
        whenever(repo.getPlaylists()).thenReturn(flowOf(playlists))
        whenever(repo.getPlaylistsWithCounts()).thenReturn(flowOf(playlists))
        playlists.forEach { pl ->
            whenever(repo.getPlaylistSongs(pl.id)).thenReturn(flowOf(playlistSongs[pl.id].orEmpty()))
        }
        return repo
    }

    private fun collectSemanticsNodes(activity: ComponentActivity): List<SemanticsNode> {
        val roots = mutableListOf<RootForTest>()
        fun findRoots(view: View) {
            if (view is RootForTest) roots.add(view)
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) findRoots(view.getChildAt(i))
            }
        }
        findRoots(activity.window.decorView)
        val out = mutableListOf<SemanticsNode>()
        fun visit(node: SemanticsNode) {
            out.add(node)
            node.children.forEach(::visit)
        }
        roots.forEach { visit(it.semanticsOwner.unmergedRootSemanticsNode) }
        return out
    }

    private fun pump(activity: ComponentActivity? = null) {
        repeat(4) {
            Snapshot.sendApplyNotifications()
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(32))
            shadowOf(Looper.getMainLooper()).runToEndOfTasks()
            shadowOf(Looper.getMainLooper()).idle()
            if (activity != null) {
                val root = activity.window.decorView
                root.measure(
                    View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY)
                )
                root.layout(0, 0, 1080, 2400)
            }
        }
    }

    @Test
    fun bottomNavigation_labelsSearchTabAndKeepsFourLockedRoutes() {
        assertThat(crimsonBottomNavItems).hasSize(4)
        assertThat(crimsonBottomNavItems.map { it.route }).containsExactly(
            Screen.Home.route,
            Screen.Discover.route,
            Screen.Library.route,
            Screen.Activity.route
        ).inOrder()
        assertThat(crimsonBottomNavItems[1].label).isEqualTo("Search")
        assertThat(crimsonBottomNavItems[1].icon).isEqualTo(Icons.Outlined.Search)
    }

    @Test
    fun landing_populatesRealLibrarySections_excludesArchiveAndMusopen_andSurvivesClearSearch() = runTest(dispatcher) {
        val artUri = Uri.parse("content://media/art/1")
        val recent = song("r1", "Night Drive", "Kora", genre = "Ambient", artworkUri = artUri)
        val fav = song("f1", "Starlight", "Mira", genre = "Electronic")
        val suggested = song("s1", "Horizon", "Kora", genre = "Ambient")
        val musopen = song("m1", "Nocturne", "Chopin", providerId = "musopen")
        val archive = song("a1", "Old Tape", "Archive", providerId = "archiveorg")
        val pl = Playlist(id = 7L, name = "Midnight Mix", songCount = 2, isCurated = true)

        val discoveryRepo = object : DiscoveryRepository {
            override suspend fun search(query: String) = Result.Success(
                listOf(DiscoveryItem("ytm", "yt_1", "Result Track", "Artist", extra = mapOf("capabilities" to "STREAM")))
            )
        }
        val musicRepo = mockMusicRepo(
            songs = listOf(recent, fav, suggested, musopen, archive),
            recent = listOf(recent, musopen),
            favoriteIds = setOf(fav.id, archive.id),
            playlists = listOf(pl),
            playlistSongs = mapOf(7L to listOf(recent, fav))
        )
        val historyDao = FakeHistoryDao(listOf("Night Drive", "Lo-Fi"))

        val vm = createViewModel(discoveryRepo, musicRepo, historyDao)
        advanceUntilIdle()

        val state = vm.uiState.value
        assertThat(state.landingRecentlyPlayed.map { it.id.value }).containsExactly("r1")
        assertThat(state.landingFavorites.map { it.id.value }).containsExactly("f1")
        assertThat(state.landingSuggestedTracks.map { it.id.value }).containsExactly("s1")
        assertThat(state.libraryArtworkByQuery["night drive"]).isEqualTo(artUri)
        assertThat(state.curatedCollectionCovers[7L]).containsExactly(artUri)

        // Submit and clear search -> landing sections & covers must remain preserved
        vm.search("Ambient")
        advanceUntilIdle()
        assertThat(vm.uiState.value.submittedQuery).isEqualTo("Ambient")
        assertThat(vm.uiState.value.hasSearched).isTrue()

        vm.clearSearch()
        advanceUntilIdle()
        assertThat(vm.uiState.value.hasSearched).isFalse()
        assertThat(vm.uiState.value.submittedQuery).isEmpty()
        assertThat(vm.uiState.value.landingRecentlyPlayed.map { it.id.value }).containsExactly("r1")
        assertThat(vm.uiState.value.landingFavorites.map { it.id.value }).containsExactly("f1")
        assertThat(vm.uiState.value.curatedCollectionCovers[7L]).containsExactly(artUri)
    }

    @Test
    fun editingSubmittedQueryWithoutSubmitting_setsPendingQueryEditWithoutNewSearch() = runTest(dispatcher) {
        val searchCalls = AtomicInteger(0)
        val discoveryRepo = object : DiscoveryRepository {
            override suspend fun search(query: String): Result<List<DiscoveryItem>> {
                searchCalls.incrementAndGet()
                return Result.Success(listOf(DiscoveryItem("ytm", "yt_1", "Echoes", "Artist")))
            }
        }
        val vm = createViewModel(discoveryRepo, mockMusicRepo())

        vm.updateQuery("Echoes")
        advanceUntilIdle()
        assertThat(searchCalls.get()).isEqualTo(0)

        vm.search()
        advanceUntilIdle()
        assertThat(searchCalls.get()).isEqualTo(1)
        assertThat(vm.uiState.value.submittedQuery).isEqualTo("Echoes")
        assertThat(vm.uiState.value.hasPendingQueryEdit).isFalse()

        vm.updateQuery("Echoes Live")
        advanceUntilIdle()
        assertThat(searchCalls.get()).isEqualTo(1)
        assertThat(vm.uiState.value.hasPendingQueryEdit).isTrue()

        vm.search()
        advanceUntilIdle()
        assertThat(searchCalls.get()).isEqualTo(2)
        assertThat(vm.uiState.value.submittedQuery).isEqualTo("Echoes Live")
        assertThat(vm.uiState.value.hasPendingQueryEdit).isFalse()
    }

    @Test
    fun refreshLanding_reloadsFeedAndClearsRefreshingFlag() = runTest(dispatcher) {
        val trendingCalls = AtomicInteger(0)
        val provider = object : MusicProvider {
            override val providerId = "audius"
            override val providerName = "Audius"
            override suspend fun search(query: String, limit: Int) = Result.Success(emptyList<ProviderTrack>())
            override suspend fun getTrending(limit: Int): Result<List<ProviderTrack>> {
                trendingCalls.incrementAndGet()
                return Result.Success(listOf(ProviderTrack("audius", "t1", "Live Track", "Artist")))
            }
            override suspend fun getTrack(providerTrackId: String) = Result.Success<ProviderTrack?>(null)
            override suspend fun getPlaybackCapability(track: ProviderTrack) = PlaybackCapability.NotPlayable
            override suspend fun getDownloadCapability(track: ProviderTrack) = DownloadCapability.NotDownloadable
            override suspend fun getStreamUrl(track: ProviderTrack) = Result.Success<String?>(null)
            override suspend fun getDownloadInfo(track: ProviderTrack) = Result.Success<DownloadInfo?>(null)
        }
        val vm = createViewModel(
            discoveryRepo = object : DiscoveryRepository {
                override suspend fun search(query: String) = Result.Success(emptyList<DiscoveryItem>())
            },
            musicRepo = mockMusicRepo(),
            providers = listOf(provider)
        )
        advanceUntilIdle()
        val initialCalls = trendingCalls.get()
        assertThat(initialCalls).isGreaterThan(0)

        vm.refreshLanding()
        advanceUntilIdle()
        assertThat(trendingCalls.get()).isGreaterThan(initialCalls)
        assertThat(vm.uiState.value.isRefreshing).isFalse()
    }

    @Test
    fun resultsUi_distinguishesFullPlayFromItunesPreviewAndSupportsCategoryTileSubmit() {
        val itunesPreview = DiscoveryItem(
            provider = "itunes",
            providerItemId = "it_1",
            title = "Preview Song",
            artist = "Apple Artist",
            durationMs = 30_000L,
            previewUrl = "https://audio-ssl.itunes.apple.com/preview.m4a"
        )
        val ytmFull = DiscoveryItem(
            provider = "ytm",
            providerItemId = "yt_1",
            title = "Full Song",
            artist = "YTM Artist",
            durationMs = 210_000L,
            extra = mapOf("capabilities" to "STREAM,DOWNLOAD")
        )
        val discoveryRepo = object : DiscoveryRepository {
            override suspend fun search(query: String) = Result.Success(listOf(ytmFull, itunesPreview))
        }
        val vm = createViewModel(discoveryRepo, mockMusicRepo(), FakeHistoryDao(listOf("Ambient")))
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        val composeDispatcher = kotlinx.coroutines.test.StandardTestDispatcher()
        val frameClock = androidx.compose.runtime.BroadcastFrameClock()
        val composeScope = kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + composeDispatcher + frameClock
        )
        val recomposer = androidx.compose.runtime.Recomposer(composeScope.coroutineContext)
        var frameTimeNanos = 0L

        fun pumpCompose(frames: Int = 6) {
            val content = activity.findViewById<ViewGroup>(android.R.id.content)
            fun findRoot(v: View): RootForTest? {
                if (v is RootForTest) return v
                if (v is ViewGroup) {
                    for (i in 0 until v.childCount) findRoot(v.getChildAt(i))?.let { return it }
                }
                return null
            }
            repeat(frames) {
                Snapshot.sendApplyNotifications()
                composeDispatcher.scheduler.runCurrent()
                frameTimeNanos += 16_000_000L
                frameClock.sendFrame(frameTimeNanos)
                composeDispatcher.scheduler.advanceTimeBy(16L)
                composeDispatcher.scheduler.runCurrent()
                shadowOf(Looper.getMainLooper()).runToEndOfTasks()
                shadowOf(Looper.getMainLooper()).idle()
                (findRoot(content) as? View)?.let { root ->
                    root.requestLayout()
                    root.measure(
                        View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY)
                    )
                    root.layout(0, 0, 1080, 2400)
                }
            }
        }

        try {
            val composeView = androidx.compose.ui.platform.ComposeView(activity)
            composeView.setParentCompositionContext(recomposer)
            composeView.setContent {
                CompositionLocalProvider(LocalContext provides SafeResourcesContext(activity)) {
                    ArcluneTheme {
                        DiscoverScreen(viewModel = vm)
                    }
                }
            }
            activity.setContentView(composeView)
            composeScope.launch { recomposer.runRecomposeAndApplyChanges() }
            testScheduler.advanceUntilIdle()
            pumpCompose()

            // Landing shows Search identity, recent history, and curated genre/mood categories.
            val landingTexts = collectSemanticsNodes(activity)
                .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }
                .map { it.text }
            assertThat(landingTexts).contains("Search")
            assertThat(landingTexts).contains("Recent Searches")
            assertThat(landingTexts).contains("Explore Music")
            assertThat(landingTexts).contains("Moods & Focus")

            // Tapping a category tile triggers search and renders Top Result + FULL PLAY vs PREVIEW badges.
            val lofiNode = collectSemanticsNodes(activity).first { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it.contains("Lo-Fi") } == true
            }
            lofiNode.config[SemanticsActions.OnClick].action?.invoke()
            testScheduler.advanceUntilIdle()
            pumpCompose()

            assertThat(vm.uiState.value.hasSearched).isTrue()
            assertThat(vm.uiState.value.submittedQuery).isEqualTo("Lo-Fi")

            val resultNodes = collectSemanticsNodes(activity)
            val resultTexts = resultNodes
                .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }
                .map { it.text }
            val debugInfo = "uiState(isLoading=${vm.uiState.value.isLoading}, isSuccess=${vm.uiState.value.isSuccess}, isEmpty=${vm.uiState.value.isEmpty}, items=${vm.uiState.value.items.size}, visible=${vm.uiState.value.visibleItems.size}, err=${vm.uiState.value.errorMessage}) nodes=${resultNodes.size} texts=$resultTexts"
            com.google.common.truth.Truth.assertWithMessage(debugInfo).that(resultTexts).contains("Top Result")
            assertThat(resultTexts).contains("FULL PLAY")
            assertThat(resultTexts).contains("PREVIEW")

            // Clearing query restores landing screen with Explore Music.
            vm.clearSearch()
            testScheduler.advanceUntilIdle()
            pumpCompose()
            val restoredTexts = collectSemanticsNodes(activity)
                .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }
                .map { it.text }
            assertThat(restoredTexts).contains("Explore Music")
        } finally {
            recomposer.cancel()
            composeScope.cancel()
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun metadataFilterState_detectsActiveFiltersAndResetsCleanly() {
        val item = DiscoveryItem(
            provider = "itunes",
            providerItemId = "it_1",
            title = "Preview Song",
            artist = "Artist",
            durationMs = 30_000L,
            previewUrl = "https://preview.test/p.m4a"
        )
        val state = DiscoverUiState(
            query = "song",
            submittedQuery = "song",
            hasSearched = true,
            items = listOf(item),
            selectedAvailabilityFilter = DiscoverAvailabilityFilter.FULL_PLAYBACK
        )
        assertThat(state.hasActiveMetadataFilters).isTrue()
        assertThat(state.hasAnyRawSearchResults).isTrue()
        assertThat(state.isEmpty).isTrue()

        val cleared = state.copy(selectedAvailabilityFilter = DiscoverAvailabilityFilter.ALL)
        assertThat(cleared.hasActiveMetadataFilters).isFalse()
        assertThat(cleared.isSuccess).isTrue()
    }
}

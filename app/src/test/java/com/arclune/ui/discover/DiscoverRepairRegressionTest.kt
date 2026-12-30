package com.arclune.ui.discover

import android.content.Context
import android.content.ContextWrapper
import android.content.res.Resources
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.lifecycle.SavedStateHandle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.arclune.core.common.Result
import com.arclune.data.sources.SavedProviderTrackDataSource
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.model.PlaybackState
import com.arclune.domain.model.Playlist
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
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.domain.usecase.RemoveSongFromPlaylistUseCase
import com.arclune.domain.usecase.SearchDiscoveryUseCase
import com.arclune.playback.PlaybackController
import com.arclune.ui.components.CrimsonBottomBar
import com.arclune.ui.components.CrimsonFloatingNavBar
import com.arclune.ui.navigation.Screen
import com.arclune.ui.theme.ArcluneTheme
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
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

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DiscoverRepairRegressionTest {

    private lateinit var testScheduler: TestCoroutineScheduler
    private lateinit var unconfinedDispatcher: kotlinx.coroutines.test.TestDispatcher

    @Before
    fun setUp() {
        testScheduler = TestCoroutineScheduler()
        unconfinedDispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(unconfinedDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun createViewModel(
        discoveryRepository: DiscoveryRepository = FakeDiscoveryRepository(),
        providers: List<MusicProvider> = emptyList(),
        musicRepository: MusicRepository = mockMusicRepository()
    ): DiscoverViewModel {
        val norm = SearchQueryNormalizer()
        val ranker = SearchRanker(norm, SearchResultNormalizer(norm), SearchDeduplicator(), SearchRelevanceScorer())
        val searchUseCase = SearchDiscoveryUseCase(discoveryRepository, ranker)
        val downloadCap = GetDownloadCapabilityUseCase(mock())
        val playbackCap = GetPlaybackCapabilityUseCase(mock())
        val enqueueDownload: EnqueueDownloadUseCase = mock()
        val playbackController: PlaybackController = mock()
        whenever(playbackController.playbackState).thenReturn(MutableStateFlow(PlaybackState()))
        val savedTrackDataSource: SavedProviderTrackDataSource = mock()
        val feedUseCase = GetDiscoverFeedUseCase(
            providers = providers,
            discoveryRepository = discoveryRepository,
            musicRepository = musicRepository,
            ioDispatcher = unconfinedDispatcher
        )

        return DiscoverViewModel(
            searchDiscoveryUseCase = searchUseCase,
            getDownloadCapabilityUseCase = downloadCap,
            getPlaybackCapabilityUseCase = playbackCap,
            enqueueDownloadUseCase = enqueueDownload,
            playbackController = playbackController,
            savedTrackDataSource = savedTrackDataSource,
            providers = providers,
            addSongToPlaylistUseCase = AddSongToPlaylistUseCase(musicRepository),
            removeSongFromPlaylistUseCase = RemoveSongFromPlaylistUseCase(musicRepository),
            getPlaylistsUseCase = GetPlaylistsUseCase(musicRepository),
            createPlaylistUseCase = CreatePlaylistUseCase(musicRepository),
            addProviderTrackToPlaylistUseCase = AddProviderTrackToPlaylistUseCase(savedTrackDataSource, musicRepository),
            favoriteProviderTrackUseCase = FavoriteProviderTrackUseCase(savedTrackDataSource, musicRepository),
            musicRepository = musicRepository,
            playSongUseCase = PlaySongUseCase(playbackController),
            resolutionCoordinator = null,
            catalogRepository = null,
            discoveryRepository = discoveryRepository,
            savedStateHandle = SavedStateHandle(),
            getDiscoverFeedUseCase = feedUseCase,
            marker = Unit
        )
    }

    private fun mockMusicRepository(): MusicRepository {
        val repo: MusicRepository = mock()
        whenever(repo.getPlaylists()).thenReturn(flowOf(emptyList()))
        whenever(repo.getPlaylistsWithCounts()).thenReturn(flowOf(emptyList()))
        whenever(repo.getSongs()).thenReturn(flowOf(emptyList()))
        whenever(repo.getAlbums()).thenReturn(flowOf(emptyList()))
        whenever(repo.getArtists()).thenReturn(flowOf(emptyList()))
        whenever(repo.getRecentlyPlayedSongs()).thenReturn(flowOf(emptyList()))
        return repo
    }

    private class FakeDiscoveryRepository(
        private val onSearch: (String) -> List<DiscoveryItem> = { query ->
            listOf(DiscoveryItem("audius", "au_1", "Result for $query", "Artist"))
        }
    ) : DiscoveryRepository {
        val searchedQueries = mutableListOf<String>()
        override suspend fun search(query: String): Result<List<DiscoveryItem>> {
            searchedQueries.add(query)
            return Result.Success(onSearch(query))
        }
    }

    private fun collectSemanticsNodes(activity: ComponentActivity): List<SemanticsNode> {
        val roots = mutableListOf<RootForTest>()
        fun findRoots(view: View) {
            if (view is RootForTest) roots.add(view)
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) {
                    findRoots(view.getChildAt(i))
                }
            }
        }
        findRoots(activity.window.decorView)
        val nodes = mutableListOf<SemanticsNode>()
        fun visit(node: SemanticsNode) {
            nodes.add(node)
            node.children.forEach(::visit)
        }
        roots.forEach { visit(it.semanticsOwner.unmergedRootSemanticsNode) }
        return nodes
    }

    private class SafeResourcesContext(base: Context) : ContextWrapper(base) {
        private val safeResources = object : Resources(
            base.resources.assets,
            base.resources.displayMetrics,
            base.resources.configuration
        ) {
            override fun getText(id: Int): CharSequence =
                try {
                    super.getText(id)
                } catch (_: NotFoundException) {
                    ""
                }

            override fun getString(id: Int): String =
                try {
                    super.getString(id)
                } catch (_: NotFoundException) {
                    ""
                }
        }

        override fun getResources(): Resources = safeResources
    }

    private fun pumpMainLooper() {
        Snapshot.sendApplyNotifications()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun pumpCompose(activity: ComponentActivity) {
        val content = activity.findViewById<ViewGroup>(android.R.id.content)
        fun findRoot(v: View): RootForTest? {
            if (v is RootForTest) return v
            if (v is ViewGroup) {
                for (i in 0 until v.childCount) findRoot(v.getChildAt(i))?.let { return it }
            }
            return null
        }
        repeat(4) {
            Snapshot.sendApplyNotifications()
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(32))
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

    private fun withCompose(
        activity: ComponentActivity,
        content: @androidx.compose.runtime.Composable () -> Unit,
        block: (pump: () -> Unit) -> Unit
    ) {
        val composeDispatcher = StandardTestDispatcher()
        val frameClock = androidx.compose.runtime.BroadcastFrameClock()
        val composeScope = kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + composeDispatcher + frameClock
        )
        val recomposer = androidx.compose.runtime.Recomposer(composeScope.coroutineContext)
        var frameTimeNanos = 0L

        fun pump() {
            val contentRoot = activity.findViewById<ViewGroup>(android.R.id.content)
            fun findRoot(v: View): RootForTest? {
                if (v is RootForTest) return v
                if (v is ViewGroup) {
                    for (i in 0 until v.childCount) findRoot(v.getChildAt(i))?.let { return it }
                }
                return null
            }
            repeat(6) {
                Snapshot.sendApplyNotifications()
                composeDispatcher.scheduler.runCurrent()
                frameTimeNanos += 16_000_000L
                frameClock.sendFrame(frameTimeNanos)
                composeDispatcher.scheduler.advanceTimeBy(16L)
                composeDispatcher.scheduler.runCurrent()
                shadowOf(Looper.getMainLooper()).runToEndOfTasks()
                shadowOf(Looper.getMainLooper()).idle()
                (findRoot(contentRoot) as? View)?.let { root ->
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
            composeView.setContent(content)
            activity.setContentView(composeView)
            composeScope.launch { recomposer.runRecomposeAndApplyChanges() }
            composeDispatcher.scheduler.runCurrent()
            pump()
            block(::pump)
        } finally {
            recomposer.cancel()
            composeScope.cancel()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun discoverTextField_acceptsTypedText_andSurvivesRecomposition() {
        val viewModel = createViewModel()
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        var recompositionTrigger by mutableStateOf(false)

        try {
            withCompose(
                activity = activity,
                content = {
                    CompositionLocalProvider(LocalContext provides SafeResourcesContext(activity)) {
                        ArcluneTheme {
                            DiscoverScreen(
                                viewModel = viewModel,
                                isPlaying = recompositionTrigger
                            )
                        }
                    }
                }
            ) { pump ->
                // Tap the compact revealable search trigger first (new Search header UX).
                collectSemanticsNodes(activity)
                    .first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Open search") == true }
                    .config[SemanticsActions.OnClick].action?.invoke()
                pump()

                fun findSearchField(): SemanticsNode =
                    collectSemanticsNodes(activity).first {
                        it.config.getOrNull(SemanticsActions.SetText) != null
                    }

                // Simulate incremental character-by-character typing BEFORE debounce expires.
                for (partial in listOf("d", "da", "daf", "daft")) {
                    val field = findSearchField()
                    field.config[SemanticsActions.SetText].action?.invoke(AnnotatedString(partial))
                    pump()
                    assertThat(viewModel.uiState.value.query).isEqualTo(partial)
                    assertThat(findSearchField().config.getOrNull(SemanticsProperties.EditableText)?.text)
                        .isEqualTo(partial)
                }

                // Force recomposition and verify typed query is preserved.
                recompositionTrigger = true
                pump()
                assertThat(findSearchField().config.getOrNull(SemanticsProperties.EditableText)?.text)
                    .isEqualTo("daft")
            }
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun discoverTextField_clearingQueryRestoresBrowseMode() {
        val viewModel = createViewModel()
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        activity.setContent {
            CompositionLocalProvider(LocalContext provides SafeResourcesContext(activity)) {
                ArcluneTheme {
                    DiscoverScreen(viewModel = viewModel)
                }
            }
        }
        pumpMainLooper()

        // Tap the compact revealable search trigger first (new Search header UX).
        collectSemanticsNodes(activity)
            .first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Open search") == true }
            .config[SemanticsActions.OnClick].action?.invoke()
        pumpMainLooper()

        fun findSearchField(): SemanticsNode =
            collectSemanticsNodes(activity).first {
                it.config.getOrNull(SemanticsActions.SetText) != null
            }

        findSearchField().config[SemanticsActions.SetText].action?.invoke(AnnotatedString("daft"))
        pumpMainLooper()
        // Phase 1 explicit submission: submit explicitly after typing.
        viewModel.search()
        testScheduler.advanceUntilIdle()
        pumpMainLooper()

        assertThat(viewModel.uiState.value.hasSearched).isTrue()

        // Clear query via TextField change.
        findSearchField().config[SemanticsActions.SetText].action?.invoke(AnnotatedString(""))
        pumpCompose(activity)

        assertThat(viewModel.uiState.value.query).isEmpty()
        assertThat(viewModel.uiState.value.hasSearched).isFalse()
        assertThat(viewModel.uiState.value.isInitial).isTrue()

        val allTexts = collectSemanticsNodes(activity)
            .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }
            .map { it.text }
        assertThat(allTexts).contains("Explore Music")
    }

    @Test
    fun discoverViewModel_updateQueryTriggersSearchAfterDebounce() = runTest {
        val standardDispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(standardDispatcher)
        val repo = FakeDiscoveryRepository()
        val norm = SearchQueryNormalizer()
        val ranker = SearchRanker(norm, SearchResultNormalizer(norm), SearchDeduplicator(), SearchRelevanceScorer())
        val searchUseCase = SearchDiscoveryUseCase(repo, ranker)
        val playbackController: PlaybackController = mock()
        whenever(playbackController.playbackState).thenReturn(MutableStateFlow(PlaybackState()))
        val musicRepo = mockMusicRepository()
        val savedTrackDataSource: SavedProviderTrackDataSource = mock()
        val vm = DiscoverViewModel(
            searchDiscoveryUseCase = searchUseCase,
            getDownloadCapabilityUseCase = GetDownloadCapabilityUseCase(mock()),
            getPlaybackCapabilityUseCase = GetPlaybackCapabilityUseCase(mock()),
            enqueueDownloadUseCase = mock(),
            playbackController = playbackController,
            savedTrackDataSource = savedTrackDataSource,
            providers = emptyList(),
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
            discoveryRepository = repo,
            savedStateHandle = SavedStateHandle(),
            getDiscoverFeedUseCase = null,
            marker = Unit
        )

        vm.updateQuery("daft punk")
        assertThat(vm.uiState.value.query).isEqualTo("daft punk")

        // Explicit submission only (Phase 1): typing alone must never fire a provider search.
        testScheduler.advanceTimeBy(500L)
        testScheduler.advanceUntilIdle()
        assertThat(repo.searchedQueries).isEmpty()

        vm.search()
        testScheduler.advanceUntilIdle()
        assertThat(repo.searchedQueries).containsExactly("daft punk")
        assertThat(vm.uiState.value.items).isNotEmpty()
    }

    @Test
    fun bottomNavigation_discoverRouteWithQueryArgs_selectsDiscover() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        var currentRoute by mutableStateOf(Screen.Discover.ROUTE_PATTERN)

        activity.setContent {
            ArcluneTheme {
                CrimsonFloatingNavBar(
                    currentRoute = currentRoute,
                    onNavigate = {}
                )
            }
        }
        pumpMainLooper()

        fun discoverTabs() = collectSemanticsNodes(activity).filter {
            it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Search") == true &&
                it.config.getOrNull(SemanticsProperties.Selected) != null
        }

        // Route pattern "discover?query={query}" must select Search tab.
        assertThat(discoverTabs()).isNotEmpty()
        discoverTabs().forEach { tab ->
            assertThat(tab.config.getOrNull(SemanticsProperties.Selected)).isTrue()
        }

        // Concrete route with query argument must also select Search tab.
        currentRoute = Screen.Discover.routeFor("daft punk")
        pumpMainLooper()
        discoverTabs().forEach { tab ->
            assertThat(tab.config.getOrNull(SemanticsProperties.Selected)).isTrue()
        }
    }

    @Test
    fun navigation_discoverToArtistToBack_retainsDiscoverSelectionAndQuery() {
        val viewModel = createViewModel()
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        lateinit var navController: NavHostController

        try {
            withCompose(
                activity = activity,
                content = {
                    CompositionLocalProvider(LocalContext provides SafeResourcesContext(activity)) {
                        ArcluneTheme {
                            navController = rememberNavController()
                            val backStackEntry by navController.currentBackStackEntryAsState()
                            val currentRoute = backStackEntry?.destination?.route

                            Column {
                                NavHost(
                                    navController = navController,
                                    startDestination = Screen.Discover.ROUTE_PATTERN
                                ) {
                                    composable(
                                        route = Screen.Discover.ROUTE_PATTERN,
                                        arguments = listOf(
                                            navArgument(Screen.Discover.ARG_QUERY) {
                                                type = androidx.navigation.NavType.StringType
                                                nullable = true
                                                defaultValue = null
                                            }
                                        )
                                    ) {
                                        DiscoverScreen(
                                            viewModel = viewModel,
                                            onArtistClick = { artistId ->
                                                navController.navigate(Screen.ArtistDetail.routeFor(artistId))
                                            }
                                        )
                                    }
                                    composable(Screen.ArtistDetail.route) {
                                        // Artist destination placeholder
                                    }
                                }
                                CrimsonFloatingNavBar(
                                    currentRoute = currentRoute,
                                    onNavigate = {}
                                )
                            }
                        }
                    }
                }
            ) { pump ->
                viewModel.updateQuery("daft")
                pump()

                navController.navigate(Screen.ArtistDetail.routeFor("artist_1"))
                pump()
                assertThat(navController.currentDestination?.route).isEqualTo(Screen.ArtistDetail.route)

                navController.popBackStack()
                pump()

                assertThat(navController.currentDestination?.route).isEqualTo(Screen.Discover.ROUTE_PATTERN)
                assertThat(viewModel.uiState.value.query).isEqualTo("daft")

                val discoverTab = collectSemanticsNodes(activity).first {
                    it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Search") == true &&
                        it.config.getOrNull(SemanticsProperties.Selected) != null
                }
                assertThat(discoverTab.config.getOrNull(SemanticsProperties.Selected)).isTrue()
            }
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun discoverBrowse_doesNotRenderRemovedRecommendationSections() {
        val trendingProvider = object : MusicProvider {
            override val providerId = "audius"
            override val providerName = "Audius"
            override suspend fun search(query: String, limit: Int) = Result.Success(emptyList<ProviderTrack>())
            override suspend fun getTrending(limit: Int) = Result.Success(
                listOf(ProviderTrack("audius", "au_t1", "Live Chart Track", "Artist"))
            )
            override suspend fun getTrack(providerTrackId: String) = Result.Success(null)
            override suspend fun getPlaybackCapability(track: ProviderTrack) = PlaybackCapability.NotPlayable
            override suspend fun getDownloadCapability(track: ProviderTrack) = DownloadCapability.NotDownloadable
            override suspend fun getStreamUrl(track: ProviderTrack) = Result.Success<String?>(null)
            override suspend fun getDownloadInfo(track: ProviderTrack) = Result.Success<DownloadInfo?>(null)
        }
        val musicRepo = mockMusicRepository()
        whenever(musicRepo.getPlaylists()).thenReturn(
            flowOf(listOf(Playlist(id = 1L, name = "User Mix", songCount = 5, isCurated = true)))
        )

        val viewModel = createViewModel(
            providers = listOf(trendingProvider),
            musicRepository = musicRepo
        )
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        activity.setContent {
            CompositionLocalProvider(LocalContext provides SafeResourcesContext(activity)) {
                ArcluneTheme {
                    DiscoverScreen(viewModel = viewModel)
                }
            }
        }
        testScheduler.advanceUntilIdle()
        pumpMainLooper()

        val allTexts = collectSemanticsNodes(activity)
            .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }
            .map { it.text }

        assertThat(allTexts).contains("TRENDING & CHARTS")
        assertThat(allTexts).doesNotContain("INDIAN & PAKISTANI INDIE")
        assertThat(allTexts).doesNotContain("REGIONAL & SOUTH ASIAN SPOTLIGHTS")
        assertThat(allTexts).doesNotContain("GLOBAL INDIE")
        assertThat(allTexts).doesNotContain("RECOMMENDED FOR YOU")
        assertThat(allTexts).doesNotContain("FRESH PICKS")
    }
}

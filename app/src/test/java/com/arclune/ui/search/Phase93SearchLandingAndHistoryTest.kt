package com.arclune.ui.search

import android.net.Uri
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import com.arclune.core.common.Result
import com.arclune.core.model.MediaId
import com.arclune.data.db.SearchHistoryDao
import com.arclune.data.db.SearchHistoryEntity
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.provider.DownloadInfo
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderTrack
import com.arclune.domain.repository.DiscoveryRepository
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.search.SearchLandingPersonalizer
import com.arclune.domain.usecase.AddSongToPlaylistUseCase
import com.arclune.domain.usecase.CreatePlaylistUseCase
import com.arclune.domain.usecase.GetDiscoverFeedUseCase
import com.arclune.domain.usecase.GetFavoriteSongsUseCase
import com.arclune.domain.usecase.GetPlaylistSongsUseCase
import com.arclune.domain.usecase.GetPlaylistsUseCase
import com.arclune.domain.usecase.GetRecentlyPlayedUseCase
import com.arclune.domain.usecase.GetSearchHistoryUseCase
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.domain.usecase.SaveSearchQueryUseCase
import com.arclune.domain.usecase.SearchDiscoveryUseCase
import com.arclune.domain.usecase.SearchSongsUseCase
import com.arclune.domain.usecase.ToggleFavoriteUseCase
import com.arclune.playback.PlaybackController
import com.arclune.ui.downloads.SongDownloadHelper
import com.arclune.ui.theme.ArcluneTheme
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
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
class Phase93SearchLandingAndHistoryTest {

    private val testDispatcher = StandardTestDispatcher()

    private class FakeSearchHistoryDao(initial: List<String> = emptyList()) : SearchHistoryDao {
        private val entries = MutableStateFlow(initial)
        override fun observeSearchHistory(): Flow<List<String>> = entries
        override suspend fun insert(entity: SearchHistoryEntity) {
            entries.value = listOf(entity.query) + entries.value.filterNot { it.equals(entity.query, ignoreCase = true) }
        }
        override suspend fun delete(query: String) {
            entries.value = entries.value.filterNot { it == query }
        }
        override suspend fun clearAll() {
            entries.value = emptyList()
        }
    }

    private fun song(
        id: String,
        title: String,
        artist: String = "Artist",
        providerId: String? = null,
        genre: String? = null
    ) = Song(
        id = MediaId(id),
        title = title,
        artist = artist,
        album = "Album",
        durationMs = 180_000L,
        source = SongSource.DEVICE,
        uri = Uri.EMPTY,
        providerId = providerId,
        providerTrackId = providerId?.let { "pt_$id" },
        genre = genre
    )

    private fun fakeTrendingProvider(id: String, counter: AtomicInteger) = object : MusicProvider {
        override val providerId = id
        override val providerName = id
        override suspend fun search(query: String, limit: Int) = Result.Success(emptyList<ProviderTrack>())
        override suspend fun getTrending(limit: Int): Result<List<ProviderTrack>> {
            counter.incrementAndGet()
            return Result.Success(listOf(ProviderTrack(id, "${id}_t1", "$id Track", "Artist")))
        }
        override suspend fun getTrack(providerTrackId: String) = Result.Success<ProviderTrack?>(null)
        override suspend fun getPlaybackCapability(track: ProviderTrack) = PlaybackCapability.NotPlayable
        override suspend fun getDownloadCapability(track: ProviderTrack) = DownloadCapability.NotDownloadable
        override suspend fun getStreamUrl(track: ProviderTrack) = Result.Success<String?>(null)
        override suspend fun getDownloadInfo(track: ProviderTrack) = Result.Success<DownloadInfo?>(null)
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun getDiscoverFeed_excludesMusopenAndInternetArchiveFromLanding() = runTest(testDispatcher) {
        val musopenCalls = AtomicInteger(0)
        val archiveCalls = AtomicInteger(0)
        val audiusCalls = AtomicInteger(0)

        val discoveryRepo: DiscoveryRepository = mock()
        val musicRepo: MusicRepository = mock()
        whenever(musicRepo.getPlaylists()).thenReturn(flowOf(emptyList()))

        val useCase = GetDiscoverFeedUseCase(
            providers = listOf(
                fakeTrendingProvider("musopen", musopenCalls),
                fakeTrendingProvider("internet_archive", archiveCalls),
                fakeTrendingProvider("audius", audiusCalls)
            ),
            discoveryRepository = discoveryRepo,
            musicRepository = musicRepo,
            ioDispatcher = testDispatcher
        )

        val feed = useCase()
        assertThat(musopenCalls.get()).isEqualTo(0)
        assertThat(archiveCalls.get()).isEqualTo(0)
        assertThat(audiusCalls.get()).isEqualTo(1)
        val providers = feed.sections.flatMap { it.items }.map { it.provider }
        assertThat(providers).containsExactly("audius")
    }

    @Test
    fun searchViewModel_excludesMusopenAndInternetArchiveFromPersonalLanding_andHasContentIgnoresHistoryOnly() =
        runTest(testDispatcher) {
            val musicRepo = Mockito.mock(MusicRepository::class.java)
            val playbackController = Mockito.mock(PlaybackController::class.java)
            val songDownloadHelper = Mockito.mock(SongDownloadHelper::class.java)
            val searchDiscoveryUseCase = Mockito.mock(SearchDiscoveryUseCase::class.java)
            val historyDao = FakeSearchHistoryDao(listOf("Kora", "Ambient"))

            val musopenSong = song("m1", "Classical Piece", "Mozart", providerId = "musopen")
            val archiveSong = song("a1", "Old Broadcast", "Archive", providerId = "archiveorg")
            val personalSong = song("p1", "Night Drive", "Kora", providerId = "ytm", genre = "Ambient")

            whenever(songDownloadHelper.observeDownloads()).thenReturn(emptyFlow())
            whenever(musicRepositoryOrDefault(musicRepo).getFavoriteSongIds()).thenReturn(flowOf(setOf(musopenSong.id)))
            whenever(musicRepo.getRecentlyPlayedSongs()).thenReturn(flowOf(listOf(musopenSong, archiveSong, personalSong)))
            whenever(musicRepo.getSongs()).thenReturn(flowOf(listOf(musopenSong, archiveSong, personalSong)))
            whenever(musicRepo.getPlaylists()).thenReturn(flowOf(listOf(Playlist(id = 1L, name = "Mix", songCount = 2))))
            whenever(musicRepo.getPlaylistSongs(1L)).thenReturn(flowOf(listOf(archiveSong, musopenSong)))

            val vm = SearchViewModel(
                searchSongsUseCase = SearchSongsUseCase(musicRepo),
                searchDiscoveryUseCase = searchDiscoveryUseCase,
                playSongUseCase = PlaySongUseCase(playbackController),
                toggleFavoriteUseCase = ToggleFavoriteUseCase(musicRepo),
                addSongToPlaylistUseCase = AddSongToPlaylistUseCase(musicRepo),
                createPlaylistUseCase = CreatePlaylistUseCase(musicRepo),
                getPlaylistsUseCase = GetPlaylistsUseCase(musicRepo),
                songDownloadHelper = songDownloadHelper,
                musicRepository = musicRepo,
                catalogRepository = null,
                getSearchHistoryUseCase = GetSearchHistoryUseCase(historyDao),
                saveSearchQueryUseCase = SaveSearchQueryUseCase(historyDao),
                getRecentlyPlayedUseCase = GetRecentlyPlayedUseCase(musicRepo),
                getFavoriteSongsUseCase = GetFavoriteSongsUseCase(musicRepo),
                getPlaylistSongsUseCase = GetPlaylistSongsUseCase(musicRepo)
            )
            advanceUntilIdle()

            val landing = vm.uiState.value.landingState
            assertThat(landing.recentlyPlayed.map { it.id.value }).containsExactly("p1")
            assertThat(landing.favorites).isEmpty()
            assertThat(landing.playlistTracks).isEmpty()
            assertThat(landing.sections.map { it.id }).containsExactly(SearchLandingState.SECTION_RECENTLY_PLAYED)

            // History alone must not make SearchLandingState report landing content.
            val historyOnlyState = SearchLandingState(recentSearches = listOf("Jazz"), hasLoaded = true)
            assertThat(historyOnlyState.hasContent).isFalse()
        }

    private fun musicRepositoryOrDefault(repo: MusicRepository): MusicRepository = repo

    @Test
    fun prefixSuggestions_rankPrefixBeforeSubstring_andDeduplicateCaseInsensitively() {
        val history = listOf(
            "My Ambient Mix",
            "ambient",
            "AMBIENT",
            "Amber Waves",
            "Deep Ambient",
            "Rock"
        )
        val suggestions = SearchLandingPersonalizer.buildPrefixSuggestions("am", history)
        assertThat(suggestions).containsExactly("ambient", "Amber Waves", "My Ambient Mix", "Deep Ambient").inOrder()
    }

    @Test
    fun searchLandingContent_hidesRecentSearchesWhenIdle_andOverlaySupportsSelectAndClear() {
        val recentSong = song("r1", "Jump Back Track", "Mira", providerId = "ytm")
        var renderedState by mutableStateOf(
            SearchUiState(
                query = "",
                searchHistory = listOf("Kora", "Ambient", "kora"),
                landingState = SearchLandingState(
                    isLoading = false,
                    hasLoaded = true,
                    recentSearches = listOf("Kora", "Ambient"),
                    recentlyPlayed = listOf(recentSong)
                )
            )
        )
        var overlayOpen by mutableStateOf(false)
        val selectedQueries = mutableListOf<String>()
        var cleared = 0

        withCompose(
            content = {
                androidx.compose.foundation.layout.Box {
                    SearchScreenResultsPane(
                        uiState = renderedState,
                        matchingPlaylists = emptyList(),
                        quickQueries = listOf("Rock"),
                        currentPlayingSongId = null,
                        isPlaying = false,
                        horizontalPadding = 0.dp,
                        onSelectCategory = {},
                        onSelectQuickQuery = {},
                        onRetry = {},
                        onPlaySong = {},
                        onLongClickSong = {},
                        onPlayDiscoveryItem = {},
                        onDownloadDiscoveryItem = {},
                        onPlaylistClick = {},
                        onAlbumClick = {},
                        onArtistClick = {},
                        onClearSearchHistory = { cleared++ }
                    )
                    if (overlayOpen) {
                        val items = if (renderedState.query.isBlank()) {
                            renderedState.searchHistory
                        } else {
                            renderedState.prefixSuggestions
                        }
                        SearchHistoryOverlayPanel(
                            items = items,
                            isSuggestionMode = renderedState.query.isNotBlank(),
                            onSelectQuery = {
                                selectedQueries.add(it)
                                overlayOpen = false
                            },
                            onDeleteQuery = {},
                            onClearAll = {
                                cleared++
                                renderedState = renderedState.copy(searchHistory = emptyList())
                            }
                        )
                    }
                }
            }
        ) { ctx ->
            // Idle landing: personalized track visible, Recent Searches NOT persistently rendered
            val idleTexts = ctx.allTexts()
            assertThat(idleTexts).contains("Jump Back In")
            assertThat(idleTexts).contains("Jump Back Track")
            assertThat(idleTexts).doesNotContain("Recent Searches")
            assertThat(idleTexts).doesNotContain("Clear History")

            // Empty sections remain hidden
            assertThat(idleTexts).doesNotContain("Favorites")
            assertThat(idleTexts).doesNotContain("Suggested For You")
            assertThat(idleTexts).doesNotContain("From Your Playlists")

            // Focus opens overlay with deduplicated Room history and Clear History action
            overlayOpen = true
            ctx.pump()
            val focusedTexts = ctx.allTexts()
            assertThat(focusedTexts).contains("Recent Searches")
            assertThat(focusedTexts).contains("Clear History")
            assertThat(focusedTexts.count { it.equals("Kora", ignoreCase = true) }).isEqualTo(1)

            // Typing switches to deduplicated prefix suggestions
            renderedState = renderedState.copy(
                query = "am",
                prefixSuggestions = SearchLandingPersonalizer.buildPrefixSuggestions("am", listOf("My Ambient", "Ambient", "ambient"))
            )
            ctx.pump()
            val typingTexts = ctx.allTexts()
            assertThat(typingTexts).contains("Suggestions")
            assertThat(typingTexts).doesNotContain("Recent Searches")
            assertThat(typingTexts).contains("Ambient")
            assertThat(typingTexts.indexOf("Ambient")).isLessThan(typingTexts.indexOf("My Ambient"))

            // Selecting suggestion runs query and dismisses overlay
            ctx.clickText("Ambient")
            assertThat(selectedQueries).containsExactly("Ambient")
            assertThat(overlayOpen).isFalse()

            // Reopen on empty focus and clear history
            renderedState = renderedState.copy(query = "", prefixSuggestions = emptyList())
            overlayOpen = true
            ctx.pump()
            ctx.clickText("Clear History")
            assertThat(cleared).isEqualTo(1)
            assertThat(ctx.allTexts()).contains("No recent searches yet")
        }
    }

    private class ComposeHarness(
        val activity: ComponentActivity,
        val pump: () -> Unit
    ) {
        fun allNodes(width: Int = 1080, height: Int = 2400): List<SemanticsNode> {
            val content = activity.findViewById<ViewGroup>(android.R.id.content)
            fun findRoot(v: View): RootForTest? {
                if (v is RootForTest) return v
                if (v is ViewGroup) {
                    for (i in 0 until v.childCount) findRoot(v.getChildAt(i))?.let { return it }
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
            val list = mutableListOf<SemanticsNode>()
            fun walk(n: SemanticsNode) {
                list.add(n)
                n.children.forEach(::walk)
            }
            walk((root as RootForTest).semanticsOwner.rootSemanticsNode)
            return list
        }

        fun allTexts(): List<String> =
            allNodes().flatMap { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()
            }

        fun clickText(text: String) {
            val target = checkNotNull(
                allNodes().lastOrNull { node ->
                    node.config.getOrNull(SemanticsActions.OnClick) != null &&
                        node.childrenAndSelfTexts().any { it == text }
                }
            ) { "Clickable node with text '$text' not found" }
            target.config[SemanticsActions.OnClick].action?.invoke()
            pump()
        }

        private fun SemanticsNode.childrenAndSelfTexts(): List<String> {
            val out = mutableListOf<String>()
            fun walk(n: SemanticsNode) {
                n.config.getOrNull(SemanticsProperties.Text)?.forEach { out.add(it.text) }
                n.children.forEach(::walk)
            }
            walk(this)
            return out
        }
    }

    private fun withCompose(
        content: @androidx.compose.runtime.Composable () -> Unit,
        block: (ComposeHarness) -> Unit
    ) {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        val composeDispatcher = StandardTestDispatcher()
        val frameClock = BroadcastFrameClock()
        val scope = CoroutineScope(SupervisorJob() + composeDispatcher + frameClock)
        val recomposer = Recomposer(scope.coroutineContext)
        var frameTime = 0L

        fun pump() {
            repeat(4) {
                Snapshot.sendApplyNotifications()
                composeDispatcher.scheduler.runCurrent()
                frameTime += 16_000_000L
                frameClock.sendFrame(frameTime)
                composeDispatcher.scheduler.advanceTimeBy(16L)
                composeDispatcher.scheduler.runCurrent()
                shadowOf(Looper.getMainLooper()).runToEndOfTasks()
                shadowOf(Looper.getMainLooper()).idle()
            }
        }

        try {
            val view = ComposeView(activity)
            view.setParentCompositionContext(recomposer)
            view.setContent {
                ArcluneTheme {
                    content()
                }
            }
            activity.setContentView(view)
            scope.launch { recomposer.runRecomposeAndApplyChanges() }
            composeDispatcher.scheduler.runCurrent()
            pump()
            block(ComposeHarness(activity, ::pump))
        } finally {
            recomposer.cancel()
            scope.cancel()
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }
}

package com.arclune.ui.discover

import android.net.Uri
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.node.RootForTest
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
import com.arclune.domain.model.Artist
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.model.PlaybackState
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.repository.CatalogRepository
import com.arclune.domain.repository.DiscoveryRepository
import com.arclune.domain.repository.DownloadRepository
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.repository.PlaybackCapabilityRepository
import com.arclune.domain.usecase.AddProviderTrackToPlaylistUseCase
import com.arclune.domain.usecase.AddSongToPlaylistUseCase
import com.arclune.domain.usecase.CreatePlaylistUseCase
import com.arclune.domain.usecase.EnqueueDownloadUseCase
import com.arclune.domain.usecase.FavoriteProviderTrackUseCase
import com.arclune.domain.usecase.GetDownloadCapabilityUseCase
import com.arclune.domain.usecase.GetPlaybackCapabilityUseCase
import com.arclune.domain.usecase.GetPlaylistsUseCase
import com.arclune.domain.usecase.GetSearchHistoryUseCase
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.domain.usecase.RemoveSongFromPlaylistUseCase
import com.arclune.domain.usecase.SaveSearchQueryUseCase
import com.arclune.domain.usecase.SearchDiscoveryUseCase
import com.arclune.playback.PlaybackController
import com.arclune.testing.RobolectricComposeHarness
import com.arclune.ui.theme.ArcluneTheme
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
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
import org.mockito.kotlin.any
import org.mockito.kotlin.whenever
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class DiscoverSearchHistoryTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var historyDao: InMemorySearchHistoryDao
    private lateinit var discoveryRepository: DiscoveryRepository
    private lateinit var playbackController: PlaybackController
    private lateinit var viewModel: DiscoverViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        historyDao = InMemorySearchHistoryDao()
        discoveryRepository = Mockito.mock(DiscoveryRepository::class.java)
        playbackController = Mockito.mock(PlaybackController::class.java)
        whenever(playbackController.playbackState).thenReturn(MutableStateFlow(PlaybackState()))

        viewModel = createViewModel()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun createViewModel(): DiscoverViewModel {
        val downloadRepo = Mockito.mock(DownloadRepository::class.java)
        val capRepo = object : PlaybackCapabilityRepository {
            override suspend fun getPlaybackCapability(item: DiscoveryItem) = PlaybackCapability.NotPlayable
        }
        val savedTrackDataSource = Mockito.mock(SavedProviderTrackDataSource::class.java)
        val catalogRepo = Mockito.mock(CatalogRepository::class.java)
        val musicRepo = object : MusicRepository {
            override fun getSongs() = flowOf(emptyList<Song>())
            override fun getAlbums() = flowOf(emptyList<Album>())
            override fun getArtists() = flowOf(emptyList<Artist>())
            override fun getPlaylists() = flowOf(emptyList<Playlist>())
            override fun getPlaylistsWithCounts() = flowOf(emptyList<Playlist>())
            override fun getFavoriteSongIds() = flowOf(emptySet<MediaId>())
            override fun getRecentlyPlayedSongs() = flowOf(emptyList<Song>())
            override fun searchSongs(query: String) = flowOf(emptyList<Song>())
            override fun getPlaylistSongs(playlistId: Long) = flowOf(emptyList<Song>())
            override suspend fun isFavorite(songId: MediaId) = false
            override fun observeIsFavorite(songId: MediaId) = flowOf(false)
            override suspend fun toggleFavorite(songId: MediaId) = false
            override suspend fun createPlaylist(name: String) = 0L
            override suspend fun renamePlaylist(playlistId: Long, newName: String) {}
            override suspend fun deletePlaylist(playlistId: Long) {}
            override suspend fun addSongToPlaylist(playlistId: Long, songId: MediaId) {}
            override suspend fun removeSongFromPlaylist(playlistId: Long, songId: MediaId) {}
            override suspend fun recordRecentlyPlayed(songId: MediaId) {}
            override suspend fun clearHistory() {}
        }

        return DiscoverViewModel(
            searchDiscoveryUseCase = SearchDiscoveryUseCase(discoveryRepository, defaultDispatcher = testDispatcher),
            getDownloadCapabilityUseCase = GetDownloadCapabilityUseCase(downloadRepo),
            getPlaybackCapabilityUseCase = GetPlaybackCapabilityUseCase(capRepo),
            enqueueDownloadUseCase = EnqueueDownloadUseCase(downloadRepo),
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
            catalogRepository = catalogRepo,
            discoveryRepository = discoveryRepository,
            savedStateHandle = SavedStateHandle(),
            getDiscoverFeedUseCase = null,
            saveSearchQueryUseCase = SaveSearchQueryUseCase(historyDao),
            getSearchHistoryUseCase = GetSearchHistoryUseCase(historyDao),
            marker = Unit
        ).also {
            it.uriParser = { Mockito.mock(Uri::class.java) }
        }
    }

    @Test
    fun emptyHistory_andBlankQueries_areHandledWithoutPersisting() = runTest(testDispatcher) {
        assertThat(viewModel.uiState.value.searchHistory).isEmpty()

        viewModel.onQueryChange("   ")
        viewModel.search()
        advanceUntilIdle()

        assertThat(historyDao.insertCount).isEqualTo(0)
        assertThat(viewModel.uiState.value.searchHistory).isEmpty()
    }

    @Test
    fun explicitSearch_persistsQuery_andSkipsConsecutiveDuplicate() = runTest(testDispatcher) {
        whenever(discoveryRepository.search(any(), any())).thenReturn(Result.Success(emptyList()))

        viewModel.onQueryChange("  Kaavish  ")
        viewModel.search()
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.searchHistory).containsExactly("Kaavish")
        assertThat(historyDao.insertCount).isEqualTo(1)

        // Consecutive duplicate submission does not re-insert
        viewModel.search("Kaavish")
        advanceUntilIdle()
        assertThat(historyDao.insertCount).isEqualTo(1)

        // Different query persists and moves to top
        viewModel.search("Arijit Singh")
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.searchHistory)
            .containsExactly("Arijit Singh", "Kaavish")
            .inOrder()
    }

    @Test
    fun selectDeleteAndClearSearchHistory_updatesStateAndExecutesSearch() = runTest(testDispatcher) {
        whenever(discoveryRepository.search(any(), any())).thenReturn(Result.Success(emptyList()))

        viewModel.search("Faasle")
        viewModel.search("Tere Pyar Mein")
        advanceUntilIdle()

        // Select historical query
        viewModel.selectSearchHistory("Faasle")
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.query).isEqualTo("Faasle")
        assertThat(viewModel.uiState.value.hasSearched).isTrue()

        // Individual delete
        viewModel.deleteSearchHistory("Tere Pyar Mein")
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.searchHistory).containsExactly("Faasle")

        // Clear all
        viewModel.clearSearchHistory()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.searchHistory).isEmpty()
    }

    @Test
    fun discoverScreen_displaysRecentSearches_supportsSelectDeleteAndClear() = runTest(testDispatcher) {
        val faasleItem = DiscoveryItem(
            provider = "jiosaavn",
            providerItemId = "js_1",
            title = "Faasle",
            artist = "Kaavish",
            durationMs = 220_000L
        )
        whenever(discoveryRepository.search(any(), any())).thenReturn(Result.Success(listOf(faasleItem)))
        whenever(
            discoveryRepository.searchTracksPage(
                any(),
                any(),
                any(),
                org.mockito.kotlin.anyOrNull(),
                any()
            )
        ).thenReturn(
            Result.Success(
                com.arclune.domain.repository.CatalogBatchResult(
                    items = listOf(faasleItem),
                    paginationSupported = false
                )
            )
        )

        historyDao.insert(SearchHistoryEntity(query = "Kaavish", searchedAt = 100L))
        historyDao.insert(SearchHistoryEntity(query = "Atif Aslam", searchedAt = 200L))
        advanceUntilIdle()

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        try {
            RobolectricComposeHarness.withCompose(
                activity = activity,
                content = {
                    ArcluneTheme {
                        val state by viewModel.uiState.collectAsState()
                        if (state.isInitial) {
                            RecentSearchesSection(
                                history = state.searchHistory,
                                isSearchFocused = true,
                                onSelectQuery = viewModel::selectSearchHistory,
                                onDeleteQuery = viewModel::deleteSearchHistory,
                                onClearAll = viewModel::clearSearchHistory
                            )
                        }
                    }
                }
            ) { pump ->
                assertThat(activity.allSemanticsNodes().any { it.hasText("Recent Searches") }).isTrue()
                assertThat(activity.allSemanticsNodes().any { it.hasText("Atif Aslam") }).isTrue()
                assertThat(activity.allSemanticsNodes().any { it.hasText("Kaavish") }).isTrue()

                // Delete one entry
                activity.clickNodeWithContentDescription("Remove Atif Aslam from search history")
                advanceUntilIdle()
                pump()
                assertThat(viewModel.uiState.value.searchHistory).containsExactly("Kaavish")

                // Selecting remaining entry executes search and hides recent searches
                activity.clickNodeWithText("Kaavish")
                advanceUntilIdle()
                pump()
                assertThat(viewModel.uiState.value.query).isEqualTo("Kaavish")
                assertThat(viewModel.uiState.value.hasSearched).isTrue()
                assertThat(activity.allSemanticsNodes().any { it.hasText("Recent Searches") }).isFalse()

                // Clear search back to initial, then clear all history
                viewModel.clearSearch()
                advanceUntilIdle()
                pump()
                activity.clickNodeWithText("Clear")
                advanceUntilIdle()
                pump()
                assertThat(viewModel.uiState.value.searchHistory).isEmpty()
            }
        } finally {
            controller.pause().stop().destroy()
        }
    }

    private fun ComponentActivity.allSemanticsNodes(): List<SemanticsNode> {
        val decor = window?.decorView ?: return emptyList()
        val roots = mutableListOf<RootForTest>()
        fun collectRoots(view: View) {
            if (view is RootForTest) roots += view
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) collectRoots(view.getChildAt(i))
            }
        }
        collectRoots(decor)
        val out = mutableListOf<SemanticsNode>()
        fun walk(node: SemanticsNode) {
            out += node
            node.children.forEach { walk(it) }
        }
        roots.forEach { walk(it.semanticsOwner.rootSemanticsNode) }
        return out
    }

    private fun SemanticsNode.hasText(target: String): Boolean {
        val texts = config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
        return texts.any { it == target }
    }

    private fun SemanticsNode.hasContentDescription(target: String): Boolean {
        val descs = config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        return descs.any { it == target }
    }

    private fun ComponentActivity.clickNodeWithText(target: String) {
        val node = allSemanticsNodes().firstOrNull {
            it.hasText(target) && it.config.getOrNull(SemanticsActions.OnClick) != null
        } ?: error("Clickable node with text '$target' not found")
        node.config[SemanticsActions.OnClick].action?.invoke()
    }

    private fun ComponentActivity.clickNodeWithContentDescription(target: String) {
        val node = allSemanticsNodes().firstOrNull {
            it.hasContentDescription(target) && it.config.getOrNull(SemanticsActions.OnClick) != null
        } ?: error("Clickable node with contentDescription '$target' not found")
        node.config[SemanticsActions.OnClick].action?.invoke()
    }

    private class InMemorySearchHistoryDao : SearchHistoryDao {
        private var seq = 1L
        var insertCount = 0
            private set
        private val entries = MutableStateFlow<List<SearchHistoryEntity>>(emptyList())

        override fun observeSearchHistory(): Flow<List<String>> =
            entries.map { list -> list.sortedByDescending { it.searchedAt }.map { it.query } }

        override suspend fun insert(entity: SearchHistoryEntity) {
            insertCount++
            val timestamp = if (entity.searchedAt > 0) entity.searchedAt else seq++
            val normalized = entity.copy(searchedAt = timestamp.coerceAtLeast(seq++))
            entries.value = entries.value.filterNot { it.query == entity.query } + normalized
        }

        override suspend fun delete(query: String) {
            entries.value = entries.value.filterNot { it.query == query }
        }

        override suspend fun clearAll() {
            entries.value = emptyList()
        }
    }
}

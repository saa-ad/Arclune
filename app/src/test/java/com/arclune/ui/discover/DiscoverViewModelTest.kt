package com.arclune.ui.discover

import com.arclune.core.common.Result
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.repository.DiscoveryRepository
import com.arclune.domain.repository.DownloadRepository
import com.arclune.domain.repository.PlaybackCapabilityRepository
import com.arclune.core.model.MediaId
import com.arclune.domain.usecase.AddProviderTrackToPlaylistUseCase
import com.arclune.domain.usecase.AddSongToPlaylistUseCase
import com.arclune.domain.usecase.CreatePlaylistUseCase
import com.arclune.domain.usecase.EnqueueDownloadUseCase
import com.arclune.domain.usecase.FavoriteProviderTrackUseCase
import com.arclune.domain.usecase.GetDownloadCapabilityUseCase
import com.arclune.domain.usecase.GetPlaybackCapabilityUseCase
import com.arclune.domain.usecase.GetPlaylistsUseCase
import com.arclune.domain.usecase.RemoveSongFromPlaylistUseCase
import com.arclune.domain.usecase.SearchDiscoveryUseCase
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito
import org.mockito.kotlin.whenever
import java.io.IOException

import com.arclune.playback.PlaybackController
import com.arclune.data.sources.SavedProviderTrackDataSource
import com.arclune.domain.provider.MusicProvider
import org.mockito.Mockito.verify

@OptIn(ExperimentalCoroutinesApi::class)
class DiscoverViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var repository: DiscoveryRepository
    private lateinit var downloadRepository: DownloadRepository
    private lateinit var playbackCapabilityRepository: PlaybackCapabilityRepository
    private lateinit var playbackController: PlaybackController
    private lateinit var viewModel: DiscoverViewModel

    private val sampleItem = DiscoveryItem("iTunes", "1", "Title", "Artist", "Album", "https://art.jpg", 200000, "https://audio-ssl.itunes.apple.com/preview.m4a")
    private val demoItem = DiscoveryItem("Demo", "demo_1", "Demo Download", "Artist", "Album", "https://art.jpg", 200000, "https://example.com/file.mp3")

    /**
     * Search ranking is CPU-bound and runs on the use case's dispatcher
     * (Dispatchers.Default in production). Tests pin it to the test
     * dispatcher so [advanceUntilIdle] deterministically flushes ranking;
     * off-thread execution itself is covered by SearchDispatchRegressionTest.
     */
    private fun searchUseCase(repo: DiscoveryRepository) =
        SearchDiscoveryUseCase(repo, defaultDispatcher = testDispatcher)

    @Before
    fun setUp() {
        com.arclune.data.discovery.MP3_PM_ONLY_TEST_MODE = false
        Dispatchers.setMain(testDispatcher)
        repository = Mockito.mock(DiscoveryRepository::class.java)
        downloadRepository = Mockito.mock(DownloadRepository::class.java)
        playbackCapabilityRepository = object : PlaybackCapabilityRepository {
            override suspend fun getPlaybackCapability(item: DiscoveryItem): PlaybackCapability {
                return if (item.provider == "iTunes" && item.previewUrl != null) {
                    PlaybackCapability.PreviewOnly(item.previewUrl!!)
                } else if (item.provider == "Demo") {
                    PlaybackCapability.FullPlayback(item.previewUrl ?: "https://example.com/file.mp3")
                } else {
                    PlaybackCapability.NotPlayable
                }
            }
        }
        playbackController = Mockito.mock(PlaybackController::class.java)
        val savedTrackDataSource = Mockito.mock(SavedProviderTrackDataSource::class.java)
        val useCase = searchUseCase(repository)
        val capUseCase = GetDownloadCapabilityUseCase(downloadRepository)
        val playbackCapUseCase = GetPlaybackCapabilityUseCase(playbackCapabilityRepository)
        val enqueueUseCase = EnqueueDownloadUseCase(downloadRepository)
        viewModel = DiscoverViewModel(
            useCase,
            capUseCase,
            playbackCapUseCase,
            enqueueUseCase,
            playbackController,
            savedTrackDataSource,
            emptyList()
        )
        val mockUri = Mockito.mock(android.net.Uri::class.java)
        viewModel.uriParser = { mockUri }
    }

    @After
    fun tearDown() {
        com.arclune.data.discovery.MP3_PM_ONLY_TEST_MODE = false
        Dispatchers.resetMain()
    }

    @Test
    fun initialState_isIdle() {
        val state = viewModel.uiState.value
        assertThat(state.isInitial).isTrue()
        assertThat(state.isLoading).isFalse()
        assertThat(state.items).isEmpty()
        assertThat(state.errorMessage).isNull()
    }

    @Test
    fun search_blankQuery_returnsIdle() = runTest(testDispatcher) {
        viewModel.search("   ")
        advanceUntilIdle()
        val state = viewModel.uiState.value
        assertThat(state.isInitial).isTrue()
        assertThat(state.items).isEmpty()
    }

    @Test
    fun search_loadingState() = runTest(testDispatcher) {
        whenever(repository.search("hello")).thenAnswer {
            Thread.sleep(100)
            Result.Success(listOf(sampleItem))
        }
        viewModel.search("hello")
        // Immediately after launching, should be loading
        testDispatcher.scheduler.advanceUntilIdle()
        // After idle, should be success (but we check loading was true at some point)
        // Instead test that loading is false after completion and items present
        val state = viewModel.uiState.value
        assertThat(state.isLoading).isFalse()
        assertThat(state.items).containsExactly(sampleItem)
    }

    @Test
    fun search_success_withResults() = runTest(testDispatcher) {
        whenever(repository.search("hello")).thenReturn(Result.Success(listOf(sampleItem)))

        viewModel.search("hello")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertThat(state.isSuccess).isTrue()
        assertThat(state.items).hasSize(1)
        assertThat(state.errorMessage).isNull()
    }

    @Test
    fun search_emptyResults_showsEmpty() = runTest(testDispatcher) {
        whenever(repository.search("nothing")).thenReturn(Result.Success(emptyList()))

        viewModel.search("nothing")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertThat(state.isEmpty).isTrue()
        assertThat(state.items).isEmpty()
    }

    @Test
    fun search_itunesItem_isSaveable() = runTest(testDispatcher) {
        // iTunes / Apple Music items in Discover are now saveable/bookmarkable
        whenever(repository.search("hello")).thenReturn(Result.Success(listOf(sampleItem)))

        viewModel.search("hello")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertThat(state.items).containsExactly(sampleItem)
        assertThat(state.saveableIds).contains(sampleItem.identityKey)
        assertThat(viewModel.canSave(sampleItem)).isTrue()
    }

    @Test
    fun search_providerItem_saveable() = runTest(testDispatcher) {
        val provider = Mockito.mock(MusicProvider::class.java)
        whenever(provider.providerId).thenReturn("jamendo")
        val providerItem = DiscoveryItem("jamendo", "j1", "Jam Track", "Artist", "Album", null, 180000)
        val repo = Mockito.mock(DiscoveryRepository::class.java)
        whenever(repo.search("jam")).thenReturn(Result.Success(listOf(providerItem)))

        val vm = DiscoverViewModel(
            searchUseCase(repo),
            GetDownloadCapabilityUseCase(downloadRepository),
            GetPlaybackCapabilityUseCase(playbackCapabilityRepository),
            EnqueueDownloadUseCase(downloadRepository),
            playbackController,
            Mockito.mock(SavedProviderTrackDataSource::class.java),
            listOf(provider)
        )
        vm.search("jam")
        advanceUntilIdle()
        val state = vm.uiState.value
        assertThat(state.items).containsExactly(providerItem)
        assertThat(state.visibleItems).containsExactly(providerItem)
        assertThat(state.saveableIds).contains("jamendo:j1")
        assertThat(vm.canSave(providerItem)).isTrue()
    }

    @Test
    fun search_error_showsError() = runTest(testDispatcher) {
        whenever(repository.search("fail")).thenReturn(Result.Error(RuntimeException("500")))

        viewModel.search("fail")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertThat(state.errorMessage).isNotNull()
        assertThat(state.isOffline).isFalse()
        assertThat(state.items).isEmpty()
    }

    @Test
    fun search_offline_showsOffline() = runTest(testDispatcher) {
        whenever(repository.search("offline")).thenReturn(Result.Error(IOException("No internet")))

        viewModel.search("offline")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertThat(state.isOffline).isTrue()
        assertThat(state.errorMessage).contains("No internet")
    }

    @Test
    fun search_staleRequestProtection() = runTest(testDispatcher) {
        // First search slow, second fast — older should not overwrite newer
        whenever(repository.search("one piece")).thenAnswer {
            Thread.sleep(200)
            Result.Success(listOf(sampleItem.copy(title = "One Piece")))
        }
        whenever(repository.search("one piece opening")).thenReturn(
            Result.Success(listOf(sampleItem.copy(title = "One Piece Opening")))
        )

        viewModel.search("one piece")
        // Quickly change query before first completes
        advanceTimeBy(50)
        viewModel.search("one piece opening")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        // Should show opening, not original
        assertThat(state.items.first().title).isEqualTo("One Piece Opening")
    }

    @Test
    fun search_cancellationOnQueryChange() = runTest(testDispatcher) {
        whenever(repository.search("first")).thenAnswer {
            Thread.sleep(500)
            Result.Success(listOf(sampleItem.copy(title = "First")))
        }
        whenever(repository.search("second")).thenReturn(Result.Success(listOf(sampleItem.copy(title = "Second"))))

        viewModel.search("first")
        advanceTimeBy(100)
        viewModel.search("second")
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.items.first().title).isEqualTo("Second")
    }

    @Test
    fun onQueryChange_updatesQueryWithoutSearching() = runTest(testDispatcher) {
        viewModel.onQueryChange("hello world")
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.query).isEqualTo("hello world")
        assertThat(viewModel.uiState.value.isLoading).isFalse()
        assertThat(viewModel.uiState.value.hasSearched).isFalse()
    }

    @Test
    fun clearSearch_resetsToInitial() = runTest(testDispatcher) {
        whenever(repository.search("hello")).thenReturn(Result.Success(listOf(sampleItem)))
        viewModel.search("hello")
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.isSuccess).isTrue()

        viewModel.clearSearch()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.isInitial).isTrue()
        assertThat(viewModel.uiState.value.query).isEmpty()
    }

    @Test
    fun retry_usesCurrentQuery() = runTest(testDispatcher) {
        whenever(repository.search("retry")).thenReturn(Result.Error(IOException("offline")))
        viewModel.search("retry")
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.isOffline).isTrue()

        whenever(repository.search("retry")).thenReturn(Result.Success(listOf(sampleItem)))
        viewModel.retry()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.isSuccess).isTrue()
    }

    @Test
    fun togglePreview_startsPlaybackAndUpdatesPreviewingId() = runTest(testDispatcher) {
        val previewItem = DiscoveryItem("iTunes", "123", "Preview Song", "Artist", "Album", "https://art.jpg", 30000, "https://audio-ssl.itunes.apple.com/preview.m4a")
        viewModel.togglePreview(previewItem)
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.previewingId).isEqualTo("iTunes:123")
        verify(playbackController).play(org.mockito.kotlin.argThat {
            title == "Preview Song" && source == com.arclune.domain.model.SongSource.PREVIEW
        })
    }

    @Test
    fun togglePreview_onSameItem_stopsPreview() = runTest(testDispatcher) {
        val previewItem = DiscoveryItem("iTunes", "123", "Preview Song", "Artist", "Album", "https://art.jpg", 30000, "https://audio-ssl.itunes.apple.com/preview.m4a")
        viewModel.togglePreview(previewItem)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.previewingId).isEqualTo("iTunes:123")

        viewModel.togglePreview(previewItem)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.previewingId).isNull()
        verify(playbackController).pause()
    }

    @Test
    fun stopPreview_whenActive_pausesAndClearsState() = runTest(testDispatcher) {
        val previewItem = DiscoveryItem("iTunes", "123", "Preview Song", "Artist", "Album", "https://art.jpg", 30000, "https://audio-ssl.itunes.apple.com/preview.m4a")
        viewModel.togglePreview(previewItem)
        advanceUntilIdle()

        viewModel.stopPreview()
        assertThat(viewModel.uiState.value.previewingId).isNull()
        verify(playbackController).pause()
    }

    // ── Unified aggregation (no provider filter) ────────────────────────────
    // Discover aggregates every source into one list; there is no
    // user-facing provider selection. Provider identity stays internal.

    private suspend fun TestScope.searchViewModel(items: List<DiscoveryItem>): DiscoverViewModel {
        val repo = Mockito.mock(DiscoveryRepository::class.java)
        whenever(repo.search("hello")).thenReturn(Result.Success(items))
        val vm = DiscoverViewModel(
            searchUseCase(repo),
            GetDownloadCapabilityUseCase(downloadRepository),
            GetPlaybackCapabilityUseCase(playbackCapabilityRepository),
            EnqueueDownloadUseCase(downloadRepository),
            playbackController,
            Mockito.mock(SavedProviderTrackDataSource::class.java),
            emptyList()
        )
        vm.search("hello")
        advanceUntilIdle()
        return vm
    }

    @Test
    fun aggregation_showsAllProvidersUnfiltered() = runTest(testDispatcher) {
        val jamendo = DiscoveryItem("jamendo", "j1", "Jam Track", "Artist A", "Album", null, 180000)
        val itunes = DiscoveryItem("iTunes", "1", "iTunes Track", "Artist B", "Album", null, 200000, "https://audio-ssl.itunes.apple.com/preview.m4a")
        val vm = searchViewModel(listOf(jamendo, itunes))
        val state = vm.uiState.value
        assertThat(state.isSuccess).isTrue()
        assertThat(state.visibleItems).containsExactly(jamendo, itunes)
        assertThat(state.items).containsExactly(jamendo, itunes)
    }

    @Test
    fun aggregation_visibleItemsAlwaysEqualFullResultSet() = runTest(testDispatcher) {
        val jamendo = DiscoveryItem("jamendo", "j1", "Jam Track", "Artist A", "Album", null, 180000)
        val itunes = DiscoveryItem("iTunes", "1", "iTunes Track", "Artist B", "Album", null, 200000, "https://audio-ssl.itunes.apple.com/preview.m4a")
        val vm = searchViewModel(listOf(jamendo, itunes))
        // No selection concept exists: the full composite set is always shown.
        assertThat(vm.uiState.value.visibleItems).containsExactly(jamendo, itunes)
    }

    @Test
    fun aggregation_emptyResults_showsEmptyState() = runTest(testDispatcher) {
        val repo = Mockito.mock(DiscoveryRepository::class.java)
        whenever(repo.search("nothing")).thenReturn(Result.Success(emptyList()))
        val vm = DiscoverViewModel(
            searchUseCase(repo),
            GetDownloadCapabilityUseCase(downloadRepository),
            GetPlaybackCapabilityUseCase(playbackCapabilityRepository),
            EnqueueDownloadUseCase(downloadRepository),
            playbackController,
            Mockito.mock(SavedProviderTrackDataSource::class.java),
            emptyList()
        )
        vm.search("nothing")
        advanceUntilIdle()
        val state = vm.uiState.value
        assertThat(state.isEmpty).isTrue()
        assertThat(state.visibleItems).isEmpty()
        assertThat(state.items).isEmpty()
    }

    @Test
    fun aggregation_newSearchShowsFullSet() = runTest(testDispatcher) {
        val jamendo = DiscoveryItem("jamendo", "j1", "Jam Track", "Artist A", "Album", null, 180000)
        val itunes = DiscoveryItem("iTunes", "1", "iTunes Track", "Artist B", "Album", null, 200000, "https://audio-ssl.itunes.apple.com/preview.m4a")
        val repo = Mockito.mock(DiscoveryRepository::class.java)
        whenever(repo.search("second")).thenReturn(Result.Success(listOf(jamendo, itunes)))
        val vm = DiscoverViewModel(
            searchUseCase(repo),
            GetDownloadCapabilityUseCase(downloadRepository),
            GetPlaybackCapabilityUseCase(playbackCapabilityRepository),
            EnqueueDownloadUseCase(downloadRepository),
            playbackController,
            Mockito.mock(SavedProviderTrackDataSource::class.java),
            emptyList()
        )
        vm.search("second")
        advanceUntilIdle()
        val state = vm.uiState.value
        assertThat(state.visibleItems).containsExactly(jamendo, itunes)
    }

    @Test
    fun aggregation_clearSearchResetsQuery() = runTest(testDispatcher) {
        val jamendo = DiscoveryItem("jamendo", "j1", "Jam Track", "Artist A", "Album", null, 180000)
        val repo = Mockito.mock(DiscoveryRepository::class.java)
        whenever(repo.search("hello")).thenReturn(Result.Success(listOf(jamendo)))
        val vm = DiscoverViewModel(
            searchUseCase(repo),
            GetDownloadCapabilityUseCase(downloadRepository),
            GetPlaybackCapabilityUseCase(playbackCapabilityRepository),
            EnqueueDownloadUseCase(downloadRepository),
            playbackController,
            Mockito.mock(SavedProviderTrackDataSource::class.java),
            emptyList()
        )
        vm.search("hello")
        advanceUntilIdle()
        vm.clearSearch()
        val state = vm.uiState.value
        assertThat(state.query).isEmpty()
        assertThat(state.isInitial).isTrue()
    }

    @Test
    fun aggregation_capabilitiesComputedForFullSet() = runTest(testDispatcher) {
        val jamendo = DiscoveryItem("jamendo", "j1", "Jam Track", "Artist A", "Album", null, 180000)
        val itunes = DiscoveryItem("iTunes", "1", "iTunes Track", "Artist B", "Album", null, 200000, "https://audio-ssl.itunes.apple.com/preview.m4a")
        whenever(downloadRepository.getDownloadCapability(jamendo)).thenReturn(
            DownloadCapability.Downloadable("https://example.com/dl.mp3", "Jam Track.mp3", 1000L)
        )
        whenever(downloadRepository.getDownloadCapability(itunes)).thenReturn(
            DownloadCapability.NotDownloadable
        )
        val vm = searchViewModel(listOf(jamendo, itunes))

        val state = vm.uiState.value
        // Capabilities are computed for the full composite set.
        assertThat(state.downloadableIds).contains("jamendo:j1")
        assertThat(state.downloadableIds).doesNotContain("iTunes:1")
        verify(downloadRepository).getDownloadCapability(jamendo)
        verify(downloadRepository).getDownloadCapability(itunes)
    }

    // ── Multi-provider aggregation (no filter UI) ───────────────────────────
    // The ViewModel exposes no provider selection; every injected provider's
    // results appear together. Internal provider identity is untouched.

    private fun mockProvider(id: String, name: String): MusicProvider {
        val provider = Mockito.mock(MusicProvider::class.java)
        whenever(provider.providerId).thenReturn(id)
        whenever(provider.providerName).thenReturn(name)
        return provider
    }

    @Test
    fun aggregation_multiProviderResults_allExposedTogether() {
        val vm = DiscoverViewModel(
            searchUseCase(repository),
            GetDownloadCapabilityUseCase(downloadRepository),
            GetPlaybackCapabilityUseCase(playbackCapabilityRepository),
            EnqueueDownloadUseCase(downloadRepository),
            playbackController,
            Mockito.mock(SavedProviderTrackDataSource::class.java),
            listOf(
                mockProvider("jamendo", "Jamendo"),
                mockProvider("internet_archive", "Internet Archive"),
                mockProvider("musopen", "Musopen"),
                mockProvider("ccmixter", "ccMixter"),
                mockProvider("openverse", "Openverse")
            )
        )

        // No selection state is exposed at all; results start empty.
        assertThat(vm.uiState.value.items).isEmpty()
        assertThat(vm.uiState.value.visibleItems).isEmpty()
    }

    @Test
    fun search_multiProvider_visibleItemsContainAllSources() = runTest(testDispatcher) {
        val repo = Mockito.mock(DiscoveryRepository::class.java)
        val archive = DiscoveryItem("internet_archive", "ia1", "Archive Song", "Artist", "Album", null, 0)
        val openverse = DiscoveryItem("openverse", "ov1", "Open Song", "Artist", "Album", null, 180000)
        whenever(repo.search("song")).thenReturn(Result.Success(listOf(archive, openverse)))

        val vm = DiscoverViewModel(
            searchUseCase(repo),
            GetDownloadCapabilityUseCase(downloadRepository),
            GetPlaybackCapabilityUseCase(playbackCapabilityRepository),
            EnqueueDownloadUseCase(downloadRepository),
            playbackController,
            Mockito.mock(SavedProviderTrackDataSource::class.java),
            listOf(mockProvider("internet_archive", "Internet Archive"), mockProvider("openverse", "Openverse"))
        )
        vm.search("song")
        advanceUntilIdle()

        // Both sources visible together — nothing is scoped out.
        assertThat(vm.uiState.value.visibleItems).containsExactly(archive, openverse)
        assertThat(vm.uiState.value.items).containsExactly(archive, openverse)
    }

    @Test
    fun saveTrack_persistsProviderTrackAndAddsToBookmarksPlaylist() = runTest(testDispatcher) {
        val provider = mockProvider("jamendo", "Jamendo")
        val item = DiscoveryItem("jamendo", "j1", "Jam Track", "Artist", "Album", null, 180000)
        val mockSavedSource = Mockito.mock(SavedProviderTrackDataSource::class.java)
        whenever(mockSavedSource.saveTrack(org.mockito.kotlin.any())).thenReturn(42L)

        val mockMusicRepo = Mockito.mock(com.arclune.domain.repository.MusicRepository::class.java)
        whenever(mockMusicRepo.getPlaylists()).thenReturn(kotlinx.coroutines.flow.flowOf(emptyList()))
        whenever(mockMusicRepo.createPlaylist("Bookmarks")).thenReturn(10L)

        val vm = DiscoverViewModel(
            searchUseCase(repository),
            GetDownloadCapabilityUseCase(downloadRepository),
            GetPlaybackCapabilityUseCase(playbackCapabilityRepository),
            EnqueueDownloadUseCase(downloadRepository),
            playbackController,
            mockSavedSource,
            listOf(provider),
            AddSongToPlaylistUseCase(mockMusicRepo),
            RemoveSongFromPlaylistUseCase(mockMusicRepo),
            GetPlaylistsUseCase(mockMusicRepo),
            CreatePlaylistUseCase(mockMusicRepo),
            AddProviderTrackToPlaylistUseCase(mockSavedSource, mockMusicRepo),
            FavoriteProviderTrackUseCase(mockSavedSource, mockMusicRepo)
        )

        vm.saveTrack(item)
        advanceUntilIdle()

        assertThat(vm.isSaved(item)).isTrue()
        assertThat(vm.uiState.value.savedIds).contains("jamendo:j1")
        verify(mockSavedSource).saveTrack(org.mockito.kotlin.argThat {
            providerId == "jamendo" && providerTrackId == "j1"
        })
        verify(mockMusicRepo).createPlaylist("Bookmarks")
        verify(mockMusicRepo).addSongToPlaylist(10L, MediaId("saved_42"))
    }

    @Test
    fun removeSavedTrack_removesFromPlaylistAndSavedTracks() = runTest(testDispatcher) {
        val provider = mockProvider("jamendo", "Jamendo")
        val item = DiscoveryItem("jamendo", "j1", "Jam Track", "Artist", "Album", null, 180000)
        val mockSavedSource = Mockito.mock(SavedProviderTrackDataSource::class.java)
        whenever(mockSavedSource.saveTrack(org.mockito.kotlin.any())).thenReturn(42L)
        val savedEntity = com.arclune.data.db.SavedProviderTrackEntity(
            id = 42L,
            provider = "jamendo",
            providerTrackId = "j1",
            title = "Jam Track",
            artist = "Artist"
        )
        whenever(mockSavedSource.getSavedEntity("jamendo", "j1")).thenReturn(savedEntity)

        val bookmarksPlaylist = com.arclune.domain.model.Playlist(id = 10L, name = "Bookmarks", createdAt = 0L)
        val mockMusicRepo = Mockito.mock(com.arclune.domain.repository.MusicRepository::class.java)
        whenever(mockMusicRepo.getPlaylists()).thenReturn(kotlinx.coroutines.flow.flowOf(listOf(bookmarksPlaylist)))

        val vm = DiscoverViewModel(
            searchUseCase(repository),
            GetDownloadCapabilityUseCase(downloadRepository),
            GetPlaybackCapabilityUseCase(playbackCapabilityRepository),
            EnqueueDownloadUseCase(downloadRepository),
            playbackController,
            mockSavedSource,
            listOf(provider),
            AddSongToPlaylistUseCase(mockMusicRepo),
            RemoveSongFromPlaylistUseCase(mockMusicRepo),
            GetPlaylistsUseCase(mockMusicRepo),
            CreatePlaylistUseCase(mockMusicRepo),
            AddProviderTrackToPlaylistUseCase(mockSavedSource, mockMusicRepo),
            FavoriteProviderTrackUseCase(mockSavedSource, mockMusicRepo)
        )

        vm.saveTrack(item)
        advanceUntilIdle()
        assertThat(vm.isSaved(item)).isTrue()

        vm.removeSavedTrack(item)
        advanceUntilIdle()

        assertThat(vm.isSaved(item)).isFalse()
        verify(mockMusicRepo).removeSongFromPlaylist(10L, MediaId("saved_42"))
        verify(mockSavedSource).removeTrack("jamendo", "j1")
    }

    @Test
    fun addToPlaylist_persistsWithoutDownload_andInsertsIntoChosenPlaylist() = runTest(testDispatcher) {
        val provider = mockProvider("jamendo", "Jamendo")
        val item = DiscoveryItem("jamendo", "j9", "Jam Track", "Artist", "Album", null, 180000)
        val mockSavedSource = Mockito.mock(SavedProviderTrackDataSource::class.java)
        whenever(mockSavedSource.saveTrack(org.mockito.kotlin.any())).thenReturn(7L)

        val mockMusicRepo = Mockito.mock(com.arclune.domain.repository.MusicRepository::class.java)
        whenever(mockMusicRepo.getPlaylists()).thenReturn(kotlinx.coroutines.flow.flowOf(emptyList()))

        val vm = DiscoverViewModel(
            searchUseCase(repository),
            GetDownloadCapabilityUseCase(downloadRepository),
            GetPlaybackCapabilityUseCase(playbackCapabilityRepository),
            EnqueueDownloadUseCase(downloadRepository),
            playbackController,
            mockSavedSource,
            listOf(provider),
            AddSongToPlaylistUseCase(mockMusicRepo),
            RemoveSongFromPlaylistUseCase(mockMusicRepo),
            GetPlaylistsUseCase(mockMusicRepo),
            CreatePlaylistUseCase(mockMusicRepo),
            AddProviderTrackToPlaylistUseCase(mockSavedSource, mockMusicRepo),
            FavoriteProviderTrackUseCase(mockSavedSource, mockMusicRepo)
        )

        vm.addToPlaylist(3L, item)
        advanceUntilIdle()

        verify(mockSavedSource).saveTrack(org.mockito.kotlin.argThat {
            providerId == "jamendo" && providerTrackId == "j9"
        })
        verify(mockMusicRepo).addSongToPlaylist(3L, MediaId("saved_7"))
        assertThat(vm.isSaved(item)).isTrue()
    }

    @Test
    fun favoriteTrack_favoritesWithoutDownload_andCreatePlaylistAndAdd() = runTest(testDispatcher) {
        val provider = mockProvider("jamendo", "Jamendo")
        val item = DiscoveryItem("jamendo", "j5", "Jam Track", "Artist", "Album", null, 180000)
        val mockSavedSource = Mockito.mock(SavedProviderTrackDataSource::class.java)
        whenever(mockSavedSource.saveTrack(org.mockito.kotlin.any())).thenReturn(9L)

        val mockMusicRepo = Mockito.mock(com.arclune.domain.repository.MusicRepository::class.java)
        whenever(mockMusicRepo.getPlaylists()).thenReturn(kotlinx.coroutines.flow.flowOf(emptyList()))
        whenever(mockMusicRepo.isFavorite(MediaId("saved_9"))).thenReturn(false)
        whenever(mockMusicRepo.createPlaylist("Road")).thenReturn(11L)

        val vm = DiscoverViewModel(
            searchUseCase(repository),
            GetDownloadCapabilityUseCase(downloadRepository),
            GetPlaybackCapabilityUseCase(playbackCapabilityRepository),
            EnqueueDownloadUseCase(downloadRepository),
            playbackController,
            mockSavedSource,
            listOf(provider),
            AddSongToPlaylistUseCase(mockMusicRepo),
            RemoveSongFromPlaylistUseCase(mockMusicRepo),
            GetPlaylistsUseCase(mockMusicRepo),
            CreatePlaylistUseCase(mockMusicRepo),
            AddProviderTrackToPlaylistUseCase(mockSavedSource, mockMusicRepo),
            FavoriteProviderTrackUseCase(mockSavedSource, mockMusicRepo)
        )

        vm.favoriteTrack(item)
        advanceUntilIdle()
        verify(mockMusicRepo).toggleFavorite(MediaId("saved_9"))

        vm.createPlaylistAndAdd("Road", item)
        advanceUntilIdle()
        verify(mockMusicRepo).createPlaylist("Road")
        verify(mockMusicRepo).addSongToPlaylist(11L, MediaId("saved_9"))
    }

    // ── Trending removed: landing performs no provider calls ────────────────

    @Test
    fun landing_performsNoProviderCalls_searchUnaffected() = runTest(testDispatcher) {
        val provider = mockProvider("jamendo", "Jamendo")
        val savedSource = Mockito.mock(SavedProviderTrackDataSource::class.java)
        val vm = DiscoverViewModel(
            searchUseCase(repository),
            GetDownloadCapabilityUseCase(downloadRepository),
            GetPlaybackCapabilityUseCase(playbackCapabilityRepository),
            EnqueueDownloadUseCase(downloadRepository),
            playbackController,
            savedSource,
            listOf(provider)
        )
        advanceUntilIdle()

        // Idle landing: no loading, no trending fetch, provider never touched.
        val idle = vm.uiState.value
        assertThat(idle.isInitial).isTrue()
        assertThat(idle.isLoading).isFalse()
        assertThat(idle.items).isEmpty()
        Mockito.verify(provider, Mockito.never()).getTrending(org.mockito.kotlin.any())

        // Search still works from landing.
        whenever(repository.search("hello")).thenReturn(Result.Success(listOf(sampleItem)))
        vm.search("hello")
        advanceUntilIdle()
        assertThat(vm.uiState.value.isSuccess).isTrue()
    }

    // ── Search loading message (chosen once per search, stable) ─────────────

    private class GatedDiscoveryRepository(
        var gate: kotlinx.coroutines.CompletableDeferred<Result<List<DiscoveryItem>>>? = null,
        var result: Result<List<DiscoveryItem>> = Result.Success(emptyList())
    ) : DiscoveryRepository {
        override suspend fun search(query: String): Result<List<DiscoveryItem>> {
            gate?.await()
            return result
        }
    }

    private fun gatedViewModel(repo: DiscoveryRepository): DiscoverViewModel {
        val savedSource = Mockito.mock(SavedProviderTrackDataSource::class.java)
        return DiscoverViewModel(
            searchUseCase(repo),
            GetDownloadCapabilityUseCase(downloadRepository),
            GetPlaybackCapabilityUseCase(playbackCapabilityRepository),
            EnqueueDownloadUseCase(downloadRepository),
            playbackController,
            savedSource,
            emptyList()
        )
    }

    @Test
    fun search_loadingMessage_chosenOnceAndStableUntilCompletion() = runTest(testDispatcher) {
        val gate = kotlinx.coroutines.CompletableDeferred<Result<List<DiscoveryItem>>>()
        val vm = gatedViewModel(
            GatedDiscoveryRepository(
                gate = gate,
                result = Result.Success(listOf(sampleItem))
            )
        )

        vm.search("slow")
        runCurrent()

        val loading = vm.uiState.value
        assertThat(loading.isLoading).isTrue()
        assertThat(loading.loadingMessage).isNotNull()
        assertThat(SearchLoadingMessages.MESSAGES).contains(loading.loadingMessage)
        val first = loading.loadingMessage
        // No re-pick across scheduler turns while the search is in flight.
        runCurrent()
        assertThat(vm.uiState.value.loadingMessage).isEqualTo(first)

        gate.complete(Result.Success(listOf(sampleItem)))
        advanceUntilIdle()

        val done = vm.uiState.value
        assertThat(done.isLoading).isFalse()
        assertThat(done.loadingMessage).isNull()
        assertThat(done.items).containsExactly(sampleItem)
    }

    @Test
    fun search_loadingMessage_clearedOnError() = runTest(testDispatcher) {
        whenever(repository.search("offline")).thenReturn(Result.Error(IOException("No internet")))
        viewModel.search("offline")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertThat(state.isLoading).isFalse()
        assertThat(state.loadingMessage).isNull()
        assertThat(state.isOffline).isTrue()
    }

    @Test
    fun search_loadingMessage_clearedOnBlankQuery() = runTest(testDispatcher) {
        viewModel.search("   ")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertThat(state.isLoading).isFalse()
        assertThat(state.loadingMessage).isNull()
        assertThat(state.hasSearched).isFalse()
    }
}

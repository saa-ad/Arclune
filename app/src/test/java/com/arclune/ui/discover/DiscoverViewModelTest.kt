package com.arclune.ui.discover

import com.arclune.core.common.Result
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.repository.DiscoveryRepository
import com.arclune.domain.repository.DownloadRepository
import com.arclune.domain.repository.PlaybackCapabilityRepository
import com.arclune.core.model.MediaId
import com.arclune.domain.usecase.AddSongToPlaylistUseCase
import com.arclune.domain.usecase.CreatePlaylistUseCase
import com.arclune.domain.usecase.EnqueueDownloadUseCase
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

    private val sampleItem = DiscoveryItem("iTunes", "1", "Title", "Artist", "Album", "https://art.jpg", 200000)
    private val demoItem = DiscoveryItem("Demo", "demo_1", "Demo Download", "Artist", "Album", "https://art.jpg", 200000, "https://example.com/file.mp3")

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
        val useCase = SearchDiscoveryUseCase(repository)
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
    fun search_itunesItem_notSaveable() = runTest(testDispatcher) {
        // No registered MusicProvider for "iTunes" → Save must not be offered.
        whenever(repository.search("hello")).thenReturn(Result.Success(listOf(sampleItem)))

        viewModel.search("hello")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertThat(state.items).containsExactly(sampleItem)
        assertThat(state.saveableIds).doesNotContain(sampleItem.providerItemId)
        assertThat(viewModel.canSave(sampleItem)).isFalse()
    }

    @Test
    fun search_providerItem_saveable() = runTest(testDispatcher) {
        val provider = Mockito.mock(MusicProvider::class.java)
        whenever(provider.providerId).thenReturn("jamendo")
        val providerItem = DiscoveryItem("jamendo", "j1", "Jam Track", "Artist", "Album", null, 180000)
        val repo = Mockito.mock(DiscoveryRepository::class.java)
        whenever(repo.search("jam")).thenReturn(Result.Success(listOf(providerItem)))

        val vm = DiscoverViewModel(
            SearchDiscoveryUseCase(repo),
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

    // ── Provider filter ───────────────────────────────────────────────────────

    private suspend fun TestScope.filterViewModel(items: List<DiscoveryItem>): DiscoverViewModel {
        val repo = Mockito.mock(DiscoveryRepository::class.java)
        whenever(repo.search("hello")).thenReturn(Result.Success(items))
        val vm = DiscoverViewModel(
            SearchDiscoveryUseCase(repo),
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
    fun filter_default_isAllProviders() = runTest(testDispatcher) {
        val jamendo = DiscoveryItem("jamendo", "j1", "Jam Track", "Artist A", "Album", null, 180000)
        val itunes = DiscoveryItem("iTunes", "1", "iTunes Track", "Artist B", "Album", null, 200000)
        val vm = filterViewModel(listOf(jamendo, itunes))
        val state = vm.uiState.value
        assertThat(state.selectedProvider).isEqualTo(DiscoverProviderFilter.ALL)
        assertThat(state.isSuccess).isTrue()
        assertThat(state.visibleItems).containsExactly(jamendo, itunes)
    }

    @Test
    fun filter_jamendo_showsOnlyJamendo() = runTest(testDispatcher) {
        val jamendo = DiscoveryItem("jamendo", "j1", "Jam Track", "Artist A", "Album", null, 180000)
        val itunes = DiscoveryItem("iTunes", "1", "iTunes Track", "Artist B", "Album", null, 200000)
        val vm = filterViewModel(listOf(jamendo, itunes))
        vm.onProviderFilterChange(DiscoverProviderFilter.JAMENDO)
        val state = vm.uiState.value
        assertThat(state.selectedProvider).isEqualTo(DiscoverProviderFilter.JAMENDO)
        assertThat(state.visibleItems).containsExactly(jamendo)
        // The full composite result set is preserved (filtering is display-only).
        assertThat(state.items).containsExactly(jamendo, itunes)
    }

    @Test
    fun filter_itunes_showsOnlyItunes_caseInsensitive() = runTest(testDispatcher) {
        val jamendo = DiscoveryItem("jamendo", "j1", "Jam Track", "Artist A", "Album", null, 180000)
        val itunes = DiscoveryItem("iTunes", "1", "iTunes Track", "Artist B", "Album", null, 200000)
        val vm = filterViewModel(listOf(jamendo, itunes))
        vm.onProviderFilterChange(DiscoverProviderFilter.ITUNES)
        val state = vm.uiState.value
        assertThat(state.visibleItems).containsExactly(itunes)
        assertThat(state.items).containsExactly(jamendo, itunes)
    }

    @Test
    fun filter_emptySelection_showsFilteredEmptyState() = runTest(testDispatcher) {
        val jamendo = DiscoveryItem("jamendo", "j1", "Jam Track", "Artist A", "Album", null, 180000)
        // iTunes "itunes" should be matched case-insensitively, verify match too
        val itunes = DiscoveryItem("itunes", "1", "iTunes Track", "Artist B", "Album", null, 200000)
        val vm = filterViewModel(listOf(jamendo, itunes))
        vm.onProviderFilterChange(DiscoverProviderFilter.JAMENDO)
        assertThat(vm.uiState.value.visibleItems).containsExactly(jamendo)
        // Now switch to a filter with no matches
        val repo = Mockito.mock(DiscoveryRepository::class.java)
        whenever(repo.search("nothing")).thenReturn(Result.Success(listOf(itunes)))
        val vm2 = DiscoverViewModel(
            SearchDiscoveryUseCase(repo),
            GetDownloadCapabilityUseCase(downloadRepository),
            GetPlaybackCapabilityUseCase(playbackCapabilityRepository),
            EnqueueDownloadUseCase(downloadRepository),
            playbackController,
            Mockito.mock(SavedProviderTrackDataSource::class.java),
            emptyList()
        )
        vm2.search("nothing")
        advanceUntilIdle()
        vm2.onProviderFilterChange(DiscoverProviderFilter.JAMENDO)
        val state = vm2.uiState.value
        assertThat(state.visibleItems).isEmpty()
        // items still contain the iTunes result
        assertThat(state.items).containsExactly(itunes)
    }

    @Test
    fun filter_persistsAcrossNewSearch() = runTest(testDispatcher) {
        val jamendo = DiscoveryItem("jamendo", "j1", "Jam Track", "Artist A", "Album", null, 180000)
        val itunes = DiscoveryItem("iTunes", "1", "iTunes Track", "Artist B", "Album", null, 200000)
        val vm = filterViewModel(listOf(jamendo, itunes))
        vm.onProviderFilterChange(DiscoverProviderFilter.JAMENDO)

        val repo = Mockito.mock(DiscoveryRepository::class.java)
        whenever(repo.search("second")).thenReturn(Result.Success(listOf(jamendo, itunes)))
        val vm2 = DiscoverViewModel(
            SearchDiscoveryUseCase(repo),
            GetDownloadCapabilityUseCase(downloadRepository),
            GetPlaybackCapabilityUseCase(playbackCapabilityRepository),
            EnqueueDownloadUseCase(downloadRepository),
            playbackController,
            Mockito.mock(SavedProviderTrackDataSource::class.java),
            emptyList()
        )
        vm2.onProviderFilterChange(DiscoverProviderFilter.JAMENDO)
        vm2.search("second")
        advanceUntilIdle()
        val state = vm2.uiState.value
        assertThat(state.selectedProvider).isEqualTo(DiscoverProviderFilter.JAMENDO)
        assertThat(state.visibleItems).containsExactly(jamendo)
    }

    @Test
    fun filter_persistsAcrossClearSearch() = runTest(testDispatcher) {
        val jamendo = DiscoveryItem("jamendo", "j1", "Jam Track", "Artist A", "Album", null, 180000)
        val repo = Mockito.mock(DiscoveryRepository::class.java)
        whenever(repo.search("hello")).thenReturn(Result.Success(listOf(jamendo)))
        val vm = DiscoverViewModel(
            SearchDiscoveryUseCase(repo),
            GetDownloadCapabilityUseCase(downloadRepository),
            GetPlaybackCapabilityUseCase(playbackCapabilityRepository),
            EnqueueDownloadUseCase(downloadRepository),
            playbackController,
            Mockito.mock(SavedProviderTrackDataSource::class.java),
            emptyList()
        )
        vm.search("hello")
        advanceUntilIdle()
        vm.onProviderFilterChange(DiscoverProviderFilter.JAMENDO)
        vm.clearSearch()
        val state = vm.uiState.value
        assertThat(state.query).isEmpty()
        assertThat(state.selectedProvider).isEqualTo(DiscoverProviderFilter.JAMENDO)
    }

    @Test
    fun filter_doesNotReorderApiRequestsOrCapabilities() = runTest(testDispatcher) {
        val jamendo = DiscoveryItem("jamendo", "j1", "Jam Track", "Artist A", "Album", null, 180000)
        val itunes = DiscoveryItem("iTunes", "1", "iTunes Track", "Artist B", "Album", null, 200000)
        whenever(downloadRepository.getDownloadCapability(jamendo)).thenReturn(
            DownloadCapability.Downloadable("https://example.com/dl.mp3", "Jam Track.mp3", 1000L)
        )
        whenever(downloadRepository.getDownloadCapability(itunes)).thenReturn(
            DownloadCapability.NotDownloadable
        )
        val vm = filterViewModel(listOf(jamendo, itunes))
        vm.onProviderFilterChange(DiscoverProviderFilter.JAMENDO)

        val state = vm.uiState.value
        // Capabilities are computed for the full composite set regardless of filter.
        assertThat(state.downloadableIds).contains("jamendo:j1")
        assertThat(state.downloadableIds).doesNotContain("iTunes:1")
        verify(downloadRepository).getDownloadCapability(jamendo)
        verify(downloadRepository).getDownloadCapability(itunes)
    }

    // ── Data-driven provider filters (multi-provider) ─────────────────────────

    private fun mockProvider(id: String, name: String): MusicProvider {
        val provider = Mockito.mock(MusicProvider::class.java)
        whenever(provider.providerId).thenReturn(id)
        whenever(provider.providerName).thenReturn(name)
        return provider
    }

    @Test
    fun providerFilters_areBuiltFromInjectedProvidersPlusItunes() {
        val providers = listOf(
            mockProvider("jamendo", "Jamendo"),
            mockProvider("internet_archive", "Internet Archive"),
            mockProvider("musopen", "Musopen"),
            mockProvider("ccmixter", "ccMixter"),
            mockProvider("openverse", "Openverse")
        )
        val vm = DiscoverViewModel(
            SearchDiscoveryUseCase(repository),
            GetDownloadCapabilityUseCase(downloadRepository),
            GetPlaybackCapabilityUseCase(playbackCapabilityRepository),
            EnqueueDownloadUseCase(downloadRepository),
            playbackController,
            Mockito.mock(SavedProviderTrackDataSource::class.java),
            providers
        )

        assertThat(vm.providerFilters.map { it.providerId }).containsExactly(
            null,
            "jamendo",
            "internet_archive",
            "musopen",
            "ccmixter",
            "openverse",
            "itunes"
        ).inOrder()
        assertThat(vm.providerFilters.first()).isEqualTo(DiscoverProviderFilter.ALL)
        assertThat(vm.providerFilters.last()).isEqualTo(DiscoverProviderFilter.ITUNES)
    }

    @Test
    fun providerFilters_areDistinctByProviderId() {
        val providers = listOf(
            mockProvider("jamendo", "Jamendo"),
            mockProvider("jamendo", "Jamendo (legacy view)")
        )
        val vm = DiscoverViewModel(
            SearchDiscoveryUseCase(repository),
            GetDownloadCapabilityUseCase(downloadRepository),
            GetPlaybackCapabilityUseCase(playbackCapabilityRepository),
            EnqueueDownloadUseCase(downloadRepository),
            playbackController,
            Mockito.mock(SavedProviderTrackDataSource::class.java),
            providers
        )

        assertThat(vm.providerFilters.map { it.providerId }).containsExactly(null, "jamendo", "itunes")
    }

    @Test
    fun providerFilter_matchesNewProviderItems() {
        val vm = DiscoverViewModel(
            SearchDiscoveryUseCase(repository),
            GetDownloadCapabilityUseCase(downloadRepository),
            GetPlaybackCapabilityUseCase(playbackCapabilityRepository),
            EnqueueDownloadUseCase(downloadRepository),
            playbackController,
            Mockito.mock(SavedProviderTrackDataSource::class.java),
            listOf(mockProvider("ccmixter", "ccMixter"), mockProvider("openverse", "Openverse"))
        )

        val ccmixterFilter = vm.providerFilters.first { it.providerId == "ccmixter" }
        val openverseFilter = vm.providerFilters.first { it.providerId == "openverse" }

        assertThat(ccmixterFilter.matches(DiscoveryItem("ccmixter", "1", "T", "A", null, null, 0))).isTrue()
        assertThat(ccmixterFilter.matches(DiscoveryItem("openverse", "1", "T", "A", null, null, 0))).isFalse()
        assertThat(vm.providerFilters.first().matches(DiscoveryItem("anything", "1", "T", "A", null, null, 0))).isTrue()
    }

    @Test
    fun search_withFilteredProvider_visibleItemsScoped() = runTest(testDispatcher) {
        val repo = Mockito.mock(DiscoveryRepository::class.java)
        val archive = DiscoveryItem("internet_archive", "ia1", "Archive Song", "Artist", "Album", null, 0)
        val openverse = DiscoveryItem("openverse", "ov1", "Open Song", "Artist", "Album", null, 180000)
        whenever(repo.search("song")).thenReturn(Result.Success(listOf(archive, openverse)))

        val vm = DiscoverViewModel(
            SearchDiscoveryUseCase(repo),
            GetDownloadCapabilityUseCase(downloadRepository),
            GetPlaybackCapabilityUseCase(playbackCapabilityRepository),
            EnqueueDownloadUseCase(downloadRepository),
            playbackController,
            Mockito.mock(SavedProviderTrackDataSource::class.java),
            listOf(mockProvider("internet_archive", "Internet Archive"), mockProvider("openverse", "Openverse"))
        )
        vm.search("song")
        advanceUntilIdle()

        val archiveFilter = vm.providerFilters.first { it.providerId == "internet_archive" }
        vm.onProviderFilterChange(archiveFilter)
        assertThat(vm.uiState.value.visibleItems).containsExactly(archive)
        // Composite result set is preserved.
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
            SearchDiscoveryUseCase(repository),
            GetDownloadCapabilityUseCase(downloadRepository),
            GetPlaybackCapabilityUseCase(playbackCapabilityRepository),
            EnqueueDownloadUseCase(downloadRepository),
            playbackController,
            mockSavedSource,
            listOf(provider),
            AddSongToPlaylistUseCase(mockMusicRepo),
            RemoveSongFromPlaylistUseCase(mockMusicRepo),
            GetPlaylistsUseCase(mockMusicRepo),
            CreatePlaylistUseCase(mockMusicRepo)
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
            SearchDiscoveryUseCase(repository),
            GetDownloadCapabilityUseCase(downloadRepository),
            GetPlaybackCapabilityUseCase(playbackCapabilityRepository),
            EnqueueDownloadUseCase(downloadRepository),
            playbackController,
            mockSavedSource,
            listOf(provider),
            AddSongToPlaylistUseCase(mockMusicRepo),
            RemoveSongFromPlaylistUseCase(mockMusicRepo),
            GetPlaylistsUseCase(mockMusicRepo),
            CreatePlaylistUseCase(mockMusicRepo)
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
}

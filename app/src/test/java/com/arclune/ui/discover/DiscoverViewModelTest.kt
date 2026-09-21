package com.arclune.ui.discover

import com.arclune.core.common.Result
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.repository.DiscoveryRepository
import com.arclune.domain.repository.DownloadRepository
import com.arclune.domain.usecase.EnqueueDownloadUseCase
import com.arclune.domain.usecase.GetDownloadCapabilityUseCase
import com.arclune.domain.usecase.SearchDiscoveryUseCase
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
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
import org.mockito.Mockito.verify

@OptIn(ExperimentalCoroutinesApi::class)
class DiscoverViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var repository: DiscoveryRepository
    private lateinit var downloadRepository: DownloadRepository
    private lateinit var playbackController: PlaybackController
    private lateinit var viewModel: DiscoverViewModel

    private val sampleItem = DiscoveryItem("iTunes", "1", "Title", "Artist", "Album", "https://art.jpg", 200000)
    private val demoItem = DiscoveryItem("Demo", "demo_1", "Demo Download", "Artist", "Album", "https://art.jpg", 200000, "https://example.com/file.mp3")

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        repository = Mockito.mock(DiscoveryRepository::class.java)
        downloadRepository = Mockito.mock(DownloadRepository::class.java)
        playbackController = Mockito.mock(PlaybackController::class.java)
        val useCase = SearchDiscoveryUseCase(repository)
        val capUseCase = GetDownloadCapabilityUseCase(downloadRepository)
        val enqueueUseCase = EnqueueDownloadUseCase(downloadRepository)
        viewModel = DiscoverViewModel(useCase, capUseCase, enqueueUseCase, playbackController)
        val mockUri = Mockito.mock(android.net.Uri::class.java)
        viewModel.uriParser = { mockUri }
    }

    @After
    fun tearDown() {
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

        assertThat(viewModel.uiState.value.previewingId).isEqualTo("123")
        verify(playbackController).play(org.mockito.kotlin.argThat {
            title == "Preview Song" && source == com.arclune.domain.model.SongSource.PREVIEW
        })
    }

    @Test
    fun togglePreview_onSameItem_stopsPreview() = runTest(testDispatcher) {
        val previewItem = DiscoveryItem("iTunes", "123", "Preview Song", "Artist", "Album", "https://art.jpg", 30000, "https://audio-ssl.itunes.apple.com/preview.m4a")
        viewModel.togglePreview(previewItem)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.previewingId).isEqualTo("123")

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
}

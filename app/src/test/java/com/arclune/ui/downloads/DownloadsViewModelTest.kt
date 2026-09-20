package com.arclune.ui.downloads

import com.arclune.data.download.DownloadedMediaDataSource
import com.arclune.domain.model.Download
import com.arclune.domain.model.DownloadStatus
import com.arclune.domain.repository.DownloadRepository
import com.arclune.domain.usecase.CancelDownloadUseCase
import com.arclune.domain.usecase.ObserveDownloadsUseCase
import com.arclune.domain.usecase.PauseDownloadUseCase
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.domain.usecase.RemoveDownloadUseCase
import com.arclune.domain.usecase.RetryDownloadUseCase
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
class DownloadsViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var repository: DownloadRepository
    private lateinit var viewModel: DownloadsViewModel
    private lateinit var flow: MutableStateFlow<List<Download>>
    private lateinit var downloadedMediaDataSource: DownloadedMediaDataSource
    private lateinit var playSongUseCase: PlaySongUseCase

    private val sampleDownload = Download(
        id = 1L,
        provider = "Demo",
        providerItemId = "demo_1",
        title = "Demo",
        artist = "Artist",
        status = DownloadStatus.QUEUED,
        progress = 0
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        repository = Mockito.mock(DownloadRepository::class.java)
        downloadedMediaDataSource = Mockito.mock(DownloadedMediaDataSource::class.java)
        playSongUseCase = Mockito.mock(PlaySongUseCase::class.java)
        flow = MutableStateFlow(emptyList())
        whenever(repository.observeDownloads()).thenReturn(flow)

        viewModel = DownloadsViewModel(
            ObserveDownloadsUseCase(repository),
            PauseDownloadUseCase(repository),
            CancelDownloadUseCase(repository),
            RetryDownloadUseCase(repository),
            RemoveDownloadUseCase(repository),
            downloadedMediaDataSource,
            playSongUseCase
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun initialState_loadingThenEmpty() = runTest(testDispatcher) {
        // ViewModel init collects flow, initially loading true, then after first emission (empty) loading false
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.isLoading).isFalse()
        assertThat(viewModel.uiState.value.downloads).isEmpty()
    }

    @Test
    fun observingDownloads_updatesState() = runTest(testDispatcher) {
        advanceUntilIdle()
        flow.value = listOf(sampleDownload)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.downloads).hasSize(1)
        assertThat(viewModel.uiState.value.downloads.first().title).isEqualTo("Demo")
    }

    @Test
    fun cancel_callsRepository() = runTest(testDispatcher) {
        advanceUntilIdle()
        viewModel.cancel(1L)
        advanceUntilIdle()
        Mockito.verify(repository).cancel(1L)
    }

    @Test
    fun retry_callsRepository() = runTest(testDispatcher) {
        advanceUntilIdle()
        viewModel.retry(1L)
        advanceUntilIdle()
        Mockito.verify(repository).retry(1L)
    }

    @Test
    fun remove_callsRepository() = runTest(testDispatcher) {
        advanceUntilIdle()
        viewModel.remove(1L)
        advanceUntilIdle()
        Mockito.verify(repository).remove(1L)
    }

    @Test
    fun progress_updatesAreObserved() = runTest(testDispatcher) {
        advanceUntilIdle()
        val downloading = sampleDownload.copy(status = DownloadStatus.DOWNLOADING, progress = 50)
        flow.value = listOf(downloading)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.downloads.first().progress).isEqualTo(50)
        assertThat(viewModel.uiState.value.downloads.first().status).isEqualTo(DownloadStatus.DOWNLOADING)
    }
}

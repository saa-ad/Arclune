package com.arclune.ui.downloads

import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.data.download.DownloadedMediaDataSource
import com.arclune.domain.model.Download
import com.arclune.domain.model.DownloadStatus
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.usecase.CancelDownloadUseCase
import com.arclune.domain.usecase.ObserveDownloadsUseCase
import com.arclune.domain.usecase.PauseDownloadUseCase
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.domain.usecase.RemoveDownloadUseCase
import com.arclune.domain.usecase.RetryDownloadUseCase
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

/**
 * Phase 10 ViewModel tests for [DownloadsViewModel].
 *
 * Verifies:
 * - playDownload resolves Song via DownloadedMediaDataSource and calls PlaySongUseCase
 * - playDownload is resilient when no songs are resolved (file missing)
 * - Existing cancel/retry/remove behavior is unchanged (regression)
 * - Missing file (empty download list) causes no crash
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DownloadsViewModelPhase10Test {

    private val testDispatcher = StandardTestDispatcher()

    private lateinit var observeDownloadsUseCase: ObserveDownloadsUseCase
    private lateinit var cancelDownloadUseCase: CancelDownloadUseCase
    private lateinit var retryDownloadUseCase: RetryDownloadUseCase
    private lateinit var removeDownloadUseCase: RemoveDownloadUseCase
    private lateinit var downloadedMediaDataSource: DownloadedMediaDataSource
    private lateinit var playSongUseCase: PlaySongUseCase
    private lateinit var viewModel: DownloadsViewModel

    private val dummyUri: Uri = Mockito.mock(Uri::class.java)

    private val completedDownload = Download(
        id = 10L,
        provider = "Demo",
        providerItemId = "demo_10",
        title = "Offline Track",
        artist = "Offline Artist",
        album = "Offline Album",
        destinationPath = "/data/app/downloads/offline.mp3",
        status = DownloadStatus.COMPLETED,
        progress = 100
    )

    private val resolvedSong = Song(
        id = MediaId("download_10"),
        title = "Offline Track",
        artist = "Offline Artist",
        album = "Offline Album",
        durationMs = 180000L,
        source = SongSource.ARCLUNE_DOWNLOAD,
        uri = dummyUri
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        observeDownloadsUseCase = Mockito.mock(ObserveDownloadsUseCase::class.java)
        cancelDownloadUseCase = Mockito.mock(CancelDownloadUseCase::class.java)
        retryDownloadUseCase = Mockito.mock(RetryDownloadUseCase::class.java)
        removeDownloadUseCase = Mockito.mock(RemoveDownloadUseCase::class.java)
        downloadedMediaDataSource = Mockito.mock(DownloadedMediaDataSource::class.java)
        playSongUseCase = Mockito.mock(PlaySongUseCase::class.java)

        whenever(observeDownloadsUseCase()).thenReturn(flowOf(listOf(completedDownload)))

        viewModel = DownloadsViewModel(
            observeDownloadsUseCase,
            PauseDownloadUseCase(Mockito.mock(com.arclune.domain.repository.DownloadRepository::class.java)),
            cancelDownloadUseCase,
            retryDownloadUseCase,
            removeDownloadUseCase,
            downloadedMediaDataSource,
            playSongUseCase
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun playDownload_resolvesAndPlaysCorrectSong() = runTest(testDispatcher) {
        whenever(downloadedMediaDataSource.getDownloadedSongs())
            .thenReturn(listOf(resolvedSong))

        viewModel.playDownload(10L)
        advanceUntilIdle()

        verify(playSongUseCase).invoke(
            eq(resolvedSong),
            eq(listOf(resolvedSong))
        )
    }

    @Test
    fun playDownload_missingFile_doesNotCrashOrCallPlay() = runTest(testDispatcher) {
        // File was deleted — getDownloadedSongs returns empty
        whenever(downloadedMediaDataSource.getDownloadedSongs())
            .thenReturn(emptyList())

        viewModel.playDownload(10L)
        advanceUntilIdle()

        // PlaySongUseCase must NOT be called when no valid song is found
        Mockito.verifyNoInteractions(playSongUseCase)
    }

    @Test
    fun playDownload_wrongId_doesNotCrashOrCallPlay() = runTest(testDispatcher) {
        // resolvedSong has id download_10, but we request download_999
        whenever(downloadedMediaDataSource.getDownloadedSongs())
            .thenReturn(listOf(resolvedSong))

        viewModel.playDownload(999L)
        advanceUntilIdle()

        Mockito.verifyNoInteractions(playSongUseCase)
    }

    @Test
    fun playDownload_usesAllDownloadedSongsAsQueue() = runTest(testDispatcher) {
        val anotherSong = resolvedSong.copy(
            id = MediaId("download_11"),
            title = "Another Track"
        )
        whenever(downloadedMediaDataSource.getDownloadedSongs())
            .thenReturn(listOf(resolvedSong, anotherSong))

        viewModel.playDownload(10L)
        advanceUntilIdle()

        // Queue should be the full list of valid downloads
        verify(playSongUseCase).invoke(
            eq(resolvedSong),
            eq(listOf(resolvedSong, anotherSong))
        )
    }

    // ── Regression: existing actions unchanged ────────────────────────────────

    @Test
    fun initialState_hasDownloads() = runTest(testDispatcher) {
        advanceUntilIdle()
        // UI state normalizes volatile counters (bytes/timestamps) so
        // per-byte progress callbacks don't re-emit the list.
        assertThat(viewModel.uiState.value.downloads)
            .containsExactly(completedDownload.withoutVolatileProgress())
    }

    @Test
    fun cancel_callsCancelUseCase() = runTest(testDispatcher) {
        viewModel.cancel(10L)
        advanceUntilIdle()
        verify(cancelDownloadUseCase).invoke(10L)
    }

    @Test
    fun retry_callsRetryUseCase() = runTest(testDispatcher) {
        viewModel.retry(10L)
        advanceUntilIdle()
        verify(retryDownloadUseCase).invoke(10L)
    }

    @Test
    fun remove_callsRemoveUseCase() = runTest(testDispatcher) {
        viewModel.remove(10L)
        advanceUntilIdle()
        verify(removeDownloadUseCase).invoke(10L)
    }
}

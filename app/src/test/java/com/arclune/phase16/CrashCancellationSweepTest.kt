package com.arclune.phase16

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import com.arclune.core.common.Result
import com.arclune.core.model.MediaId
import com.arclune.core.platform.PermissionManager
import com.arclune.data.db.HistoryDao
import com.arclune.data.download.DownloadedMediaDataSource
import com.arclune.data.media.ArtworkDataSource
import com.arclune.data.media.MediaStoreDataSource
import com.arclune.data.repository.MusicRepositoryImpl
import com.arclune.data.sources.LocalMusicSource
import com.arclune.data.sources.SavedProviderTrackDataSource
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.repository.DiscoveryRepository
import com.arclune.domain.repository.DownloadRepository
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.usecase.AddSongToPlaylistUseCase
import com.arclune.domain.usecase.CreatePlaylistUseCase
import com.arclune.domain.usecase.EnqueueDownloadUseCase
import com.arclune.domain.usecase.GetDownloadCapabilityUseCase
import com.arclune.domain.usecase.GetMostInteractedPlaylistsUseCase
import com.arclune.domain.usecase.GetPlaybackCapabilityUseCase
import com.arclune.domain.usecase.GetPlaylistSongsUseCase
import com.arclune.domain.usecase.GetPlaylistsUseCase
import com.arclune.domain.usecase.GetRecentlyPlayedUseCase
import com.arclune.domain.usecase.GetSongsUseCase
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.domain.usecase.SearchDiscoveryUseCase
import com.arclune.domain.usecase.ToggleFavoriteUseCase
import com.arclune.playback.PlaybackController
import com.arclune.ui.discover.DiscoverViewModel
import com.arclune.ui.downloads.SongDownloadHelper
import com.arclune.ui.home.HomeViewModel
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.junit.runner.RunWith
import org.mockito.kotlin.anyOrNull
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.atomic.AtomicInteger

/**
 * Phase 1.6: Crash & Cancellation Sweep Regression Suite.
 *
 * Verifies that:
 * 1. MediaStoreDataSource preserves CancellationException and does not swallow it into emptyList().
 * 2. HomeViewModel cancels superseded load jobs and propagates cancellation without false UI completion.
 * 3. DiscoverViewModel enrichItems halts promptly on cancellation and does not swallow CancellationException.
 * 4. MusicRepository getRecentlyPlayedSongs rethrows CancellationException across flow operators.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class CrashCancellationSweepTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun mediaStoreDataSource_whenCancelled_rethrowsCancellationException_andDoesNotReturnEmptyList() = runTest(testDispatcher) {
        val context = mock<Context>()
        val contentResolver = mock<ContentResolver>()
        val artworkDataSource = mock<ArtworkDataSource>()

        whenever(context.contentResolver).thenReturn(contentResolver)
        whenever(contentResolver.query(anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull())).thenAnswer {
            throw CancellationException("Simulated coroutine cancellation during MediaStore query")
        }

        val dataSource = MediaStoreDataSource(
            context = context,
            ioDispatcher = testDispatcher,
            artworkDataSource = artworkDataSource
        )

        var caughtCancellation = false
        try {
            dataSource.querySongs()
        } catch (e: CancellationException) {
            caughtCancellation = true
        }

        assertThat(caughtCancellation).isTrue()
    }

    @Test
    fun homeViewModel_cancelsPriorJobOnRepeatedLoad_andPropagatesCancellation(): Unit = kotlinx.coroutines.runBlocking {
        kotlinx.coroutines.Dispatchers.setMain(kotlinx.coroutines.test.UnconfinedTestDispatcher())
        try {
            val song1 = Song(
                id = MediaId("song_1"),
                title = "First Song",
                artist = "Artist",
                album = "Album",
                durationMs = 180000,
                source = SongSource.DEVICE,
                uri = mock()
            )
            val song2 = Song(
                id = MediaId("song_2"),
                title = "Second Song",
                artist = "Artist",
                album = "Album",
                durationMs = 180000,
                source = SongSource.DEVICE,
                uri = mock()
            )

            val getSongsUseCase = mock<GetSongsUseCase>()
            val firstCallStarted = java.util.concurrent.CountDownLatch(1)
            var callCount = 0
            whenever(getSongsUseCase.invoke()).thenAnswer {
                callCount++
                if (callCount == 1) {
                    flow {
                        firstCallStarted.countDown()
                        kotlinx.coroutines.delay(2000)
                        emit(listOf(song1))
                    }
                } else {
                    flowOf(listOf(song2))
                }
            }

            val musicRepository = mock<MusicRepository>()
            whenever(musicRepository.getSongs()).thenReturn(flowOf(emptyList()))
            whenever(musicRepository.getFavoriteSongIds()).thenReturn(flowOf(emptySet()))

            val getRecentlyPlayedUseCase = mock<GetRecentlyPlayedUseCase>()
            whenever(getRecentlyPlayedUseCase.invoke()).thenReturn(flowOf(emptyList()))

            val permissionManager = mock<PermissionManager>()
            whenever(permissionManager.hasAudioPermission()).thenReturn(true)
            val playSongUseCase = mock<PlaySongUseCase>()
            val toggleFavoriteUseCase = mock<ToggleFavoriteUseCase>()
            val addSongToPlaylistUseCase = mock<AddSongToPlaylistUseCase>()
            val createPlaylistUseCase = mock<CreatePlaylistUseCase>()
            val getPlaylistsUseCase = mock<GetPlaylistsUseCase>()
            whenever(getPlaylistsUseCase.invoke()).thenReturn(flowOf(emptyList()))
            val getMostInteractedPlaylistsUseCase = mock<GetMostInteractedPlaylistsUseCase>()
            whenever(getMostInteractedPlaylistsUseCase.invoke(any())).thenReturn(flowOf(emptyList()))
            val getPlaylistSongsUseCase = mock<GetPlaylistSongsUseCase>()
            val songDownloadHelper = mock<SongDownloadHelper>()

            val viewModel = HomeViewModel(
                getSongsUseCase = getSongsUseCase,
                getRecentlyPlayedUseCase = getRecentlyPlayedUseCase,
                permissionManager = permissionManager,
                playSongUseCase = playSongUseCase,
                toggleFavoriteUseCase = toggleFavoriteUseCase,
                addSongToPlaylistUseCase = addSongToPlaylistUseCase,
                createPlaylistUseCase = createPlaylistUseCase,
                getPlaylistsUseCase = getPlaylistsUseCase,
                getMostInteractedPlaylistsUseCase = getMostInteractedPlaylistsUseCase,
                getPlaylistSongsUseCase = getPlaylistSongsUseCase,
                songDownloadHelper = songDownloadHelper,
                musicRepository = musicRepository
            )

            // Trigger loadHomeData while first is running (cancels prior job)
            firstCallStarted.await(1, java.util.concurrent.TimeUnit.SECONDS)
            viewModel.loadHomeData(force = true)

            kotlinx.coroutines.withTimeout(5_000L) {
                while (viewModel.uiState.value.isLoading) {
                    kotlinx.coroutines.delay(50L)
                }
            }

            // Verify that the completed data reflects the second call and state is not stuck in loading
            assertThat(viewModel.uiState.value.isLoading).isFalse()
            assertThat(viewModel.uiState.value.totalSongs).isEqualTo(1)
            assertThat(viewModel.uiState.value.recentlyAddedSongs.first().id.value).isEqualTo("song_2")
        } finally {
            kotlinx.coroutines.Dispatchers.setMain(testDispatcher)
        }
    }

    @Test
    fun discoverViewModel_enrichItems_abortsImmediatelyOnCancellation() = runTest(testDispatcher) {
        val discoveryRepository = mock<DiscoveryRepository>()
        val getDownloadCapabilityUseCase = mock<GetDownloadCapabilityUseCase>()
        val getPlaybackCapabilityUseCase = mock<GetPlaybackCapabilityUseCase>()
        val enqueueDownloadUseCase = mock<EnqueueDownloadUseCase>()
        val playbackController = mock<PlaybackController>()
        val savedTrackDataSource = mock<SavedProviderTrackDataSource>()
        val provider = mock<MusicProvider>()
        whenever(provider.providerId).thenReturn("test_provider")

        val items = (1..10).map { i ->
            DiscoveryItem(
                provider = "test_provider",
                providerItemId = "item_$i",
                title = "Item $i",
                artist = "Artist",
                album = "Album",
                artworkUrl = null,
                durationMs = 180000
            )
        }

        whenever(discoveryRepository.search(any())).thenReturn(Result.Success(items))
        whenever(discoveryRepository.search(any(), anyOrNull())).thenReturn(Result.Success(items))

        val invocationCount = AtomicInteger(0)
        whenever(getDownloadCapabilityUseCase.invoke(any())).thenAnswer {
            val count = invocationCount.incrementAndGet()
            if (count == 2) {
                throw CancellationException("Enrichment cancelled mid-stream")
            }
            DownloadCapability.NotDownloadable
        }

        val searchUseCase = SearchDiscoveryUseCase(
            discoveryRepository = discoveryRepository,
            defaultDispatcher = testDispatcher
        )

        val viewModel = DiscoverViewModel(
            searchDiscoveryUseCase = searchUseCase,
            getDownloadCapabilityUseCase = getDownloadCapabilityUseCase,
            getPlaybackCapabilityUseCase = getPlaybackCapabilityUseCase,
            enqueueDownloadUseCase = enqueueDownloadUseCase,
            playbackController = playbackController,
            savedTrackDataSource = savedTrackDataSource,
            providers = listOf(provider)
        )

        viewModel.search("test")
        advanceUntilIdle()

        // If CancellationException had been swallowed, invocationCount would reach 10.
        // With prompt cancellation, it must halt immediately when cancelled at count 2.
        assertThat(invocationCount.get()).isEqualTo(2)
    }

    @Test
    fun musicRepository_getRecentlyPlayedSongs_rethrowsCancellationException() = runTest(testDispatcher) {
        val historyDao = mock<HistoryDao>()
        val localMusicSource = mock<LocalMusicSource>()
        val downloadedMediaDataSource = mock<DownloadedMediaDataSource>()
        val savedProviderTrackDataSource = mock<SavedProviderTrackDataSource>()

        whenever(historyDao.observeRecentSongIds(any())).thenReturn(flowOf(listOf("song_1")))
        whenever(localMusicSource.getSongs()).thenAnswer {
            throw CancellationException("Flow operator cancelled")
        }

        val repository = MusicRepositoryImpl(
            localMusicSource = localMusicSource,
            downloadedMediaDataSource = downloadedMediaDataSource,
            savedProviderTrackDataSource = savedProviderTrackDataSource,
            favoriteDao = mock(),
            playlistDao = mock(),
            playlistSongDao = mock(),
            historyDao = historyDao
        )

        var caughtCancellation = false
        try {
            repository.getRecentlyPlayedSongs().first()
        } catch (e: CancellationException) {
            caughtCancellation = true
        }

        assertThat(caughtCancellation).isTrue()
    }
}

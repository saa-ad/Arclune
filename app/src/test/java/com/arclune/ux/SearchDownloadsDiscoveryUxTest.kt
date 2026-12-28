package com.arclune.ux

import android.net.Uri
import com.arclune.core.common.Result
import com.arclune.core.model.MediaId
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.Download
import com.arclune.domain.model.DownloadStatus
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.repository.DiscoveryRepository
import com.arclune.domain.repository.DownloadRepository
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.search.SearchDeduplicator
import com.arclune.domain.search.SearchQueryNormalizer
import com.arclune.domain.search.SearchRanker
import com.arclune.domain.search.SearchRelevanceScorer
import com.arclune.domain.search.SearchResultNormalizer
import com.arclune.domain.usecase.AddSongToPlaylistUseCase
import com.arclune.domain.usecase.CancelDownloadUseCase
import com.arclune.domain.usecase.CreatePlaylistUseCase
import com.arclune.domain.usecase.GetPlaylistsUseCase
import com.arclune.domain.usecase.ObserveDownloadsUseCase
import com.arclune.domain.usecase.PauseDownloadUseCase
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.domain.usecase.RemoveDownloadUseCase
import com.arclune.domain.usecase.RetryDownloadUseCase
import com.arclune.domain.usecase.SearchDiscoveryUseCase
import com.arclune.domain.usecase.SearchSongsUseCase
import com.arclune.domain.usecase.ToggleFavoriteUseCase
import com.arclune.playback.PlaybackController
import com.arclune.ui.downloads.DownloadsViewModel
import com.arclune.ui.downloads.SongDownloadHelper
import com.arclune.ui.downloads.computeDownloadActivitySummary
import com.arclune.ui.library.LibraryContentState
import com.arclune.ui.library.LibraryTab
import com.arclune.ui.library.LibraryUiState
import com.arclune.ui.search.SearchViewModel
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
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
import org.mockito.kotlin.any
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SearchDownloadsDiscoveryUxTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // Phase 1: Typing 20 characters does NOT trigger provider searches; explicit submit triggers exactly once
    @Test
    fun searchViewModel_typingDoesNotSearch_explicitSubmitTriggersOnceAndDedupes() = runTest(testDispatcher) {
        val searchCalls = AtomicInteger(0)
        val discoveryRepo = object : DiscoveryRepository {
            override suspend fun search(query: String): Result<List<DiscoveryItem>> {
                searchCalls.incrementAndGet()
                return Result.Success(emptyList())
            }
        }
        val musicRepo = Mockito.mock(MusicRepository::class.java)
        whenever(musicRepo.getSongs()).thenReturn(flowOf(emptyList()))
        whenever(musicRepo.getPlaylists()).thenReturn(flowOf(emptyList()))
        whenever(musicRepo.getRecentlyPlayedSongs()).thenReturn(flowOf(emptyList()))
        whenever(musicRepo.getFavoriteSongIds()).thenReturn(flowOf(emptySet()))
        val downloadRepo = Mockito.mock(DownloadRepository::class.java)
        whenever(downloadRepo.observeDownloads()).thenReturn(flowOf(emptyList()))
        val playbackController = Mockito.mock(PlaybackController::class.java)
        whenever(playbackController.playbackState).thenReturn(MutableStateFlow(com.arclune.domain.model.PlaybackState()))

        val vm = SearchViewModel(
            searchSongsUseCase = SearchSongsUseCase(musicRepo),
            searchDiscoveryUseCase = SearchDiscoveryUseCase(discoveryRepo, defaultDispatcher = testDispatcher),
            playSongUseCase = PlaySongUseCase(playbackController),
            toggleFavoriteUseCase = ToggleFavoriteUseCase(musicRepo),
            addSongToPlaylistUseCase = AddSongToPlaylistUseCase(musicRepo),
            createPlaylistUseCase = CreatePlaylistUseCase(musicRepo),
            getPlaylistsUseCase = GetPlaylistsUseCase(musicRepo),
            songDownloadHelper = SongDownloadHelper(
                ObserveDownloadsUseCase(downloadRepo),
                com.arclune.domain.usecase.EnqueueDownloadUseCase(downloadRepo)
            ),
            musicRepository = musicRepo
        )
        advanceUntilIdle()

        val text = "twenty character q!!"
        for (i in 1..text.length) {
            vm.updateQuery(text.substring(0, i))
        }
        advanceUntilIdle()
        assertThat(searchCalls.get()).isEqualTo(0)

        vm.submitSearch()
        advanceUntilIdle()
        assertThat(searchCalls.get()).isEqualTo(1)
    }

    // Phase 2: YTM full track beats clean-titled Apple Music preview-only result despite presentation noise
    @Test
    fun searchRanker_prefersMatchingYtmFullTrack_overItunesPreviewWithCleanTitleBonus() {
        val norm = SearchQueryNormalizer()
        val ranker = SearchRanker(norm, SearchResultNormalizer(norm), SearchDeduplicator(), SearchRelevanceScorer())

        val itunesPreview = DiscoveryItem(
            provider = "itunes",
            providerItemId = "it_1",
            title = "Midnight Echo",
            artist = "Luna Vale",
            durationMs = 30_000L,
            previewUrl = "https://audio-ssl.itunes.apple.com/preview.m4a"
        )
        val ytmFull = DiscoveryItem(
            provider = "ytm",
            providerItemId = "yt_1",
            title = "Midnight Echo (Official Audio)",
            artist = "Luna Vale",
            durationMs = 210_000L,
            extra = mapOf("capabilities" to "STREAM,DOWNLOAD")
        )

        val ranked = ranker.rank("Midnight Echo", listOf(itunesPreview, ytmFull))
        assertThat(ranked.first().provider).isEqualTo("ytm")
        assertThat(ranked.first().providerItemId).isEqualTo("yt_1")
    }

    // Phase 2: SearchDiscoveryUseCase prioritizes YTM over JioSaavn/Audius/iTunes on equivalent scores
    @Test
    fun searchDiscoveryUseCase_prioritizesYtmTieBreaker() = runTest(testDispatcher) {
        val jiosaavn = DiscoveryItem(
            provider = "jiosaavn",
            providerItemId = "js_1",
            title = "Starlight",
            artist = "Nova",
            durationMs = 200_000L,
            extra = mapOf("streamUri" to "https://jio.test/a.m4a")
        )
        val ytm = DiscoveryItem(
            provider = "ytm",
            providerItemId = "yt_1",
            title = "Starlight",
            artist = "Nova",
            durationMs = 200_000L,
            extra = mapOf("capabilities" to "STREAM,DOWNLOAD")
        )
        val repo = object : DiscoveryRepository {
            override suspend fun search(query: String) = Result.Success(listOf(jiosaavn, ytm))
        }

        val useCase = SearchDiscoveryUseCase(repo, defaultDispatcher = testDispatcher)
        val results = (useCase("Starlight") as Result.Success).data
        assertThat(results.first().provider).isEqualTo("ytm")
    }

    // Phase 3: LibraryUiState.downloadedCount ignores remote-streamed ARCLUNE_DOWNLOAD songs
    @Test
    fun libraryUiState_downloadedCountExcludesRemoteStreamedTracks() {
        val remoteStream = Song(
            id = MediaId("full:ytm:abc"),
            title = "Remote Stream",
            artist = "Artist",
            album = "Album",
            durationMs = 200_000L,
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.parse("https://example.com/stream.m4a")
        )
        val realDownload = Song(
            id = MediaId("download_7"),
            title = "Real Offline",
            artist = "Artist",
            album = "Album",
            durationMs = 200_000L,
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.parse("file:///data/app/downloads/real.mp3")
        )
        val state = LibraryUiState(
            contentState = LibraryContentState.Loaded(
                songs = listOf(remoteStream, realDownload),
                albums = emptyList(),
                artists = emptyList(),
                playlists = emptyList<Playlist>()
            )
        )
        assertThat(state.downloadedCount).isEqualTo(1)
    }

    // Phase 4: Persistent download activity summary aggregates truthfully & hides when inactive
    @Test
    fun computeDownloadActivitySummary_aggregatesActiveQueuedPausedAndHidesWhenDone() {
        val completed = Download(id = 1, provider = "ytm", providerItemId = "a", title = "Done", artist = "A", status = DownloadStatus.COMPLETED, isDownloaded = true)
        val cancelled = Download(id = 2, provider = "ytm", providerItemId = "b", title = "Cancel", artist = "A", status = DownloadStatus.CANCELLED)
        assertThat(computeDownloadActivitySummary(listOf(completed, cancelled))).isNull()

        val active = Download(id = 3, provider = "ytm", providerItemId = "c", title = "Skyline", artist = "A", status = DownloadStatus.DOWNLOADING, progress = 45)
        val queued1 = Download(id = 4, provider = "ytm", providerItemId = "d", title = "Echo", artist = "A", status = DownloadStatus.QUEUED)
        val queued2 = Download(id = 5, provider = "ytm", providerItemId = "e", title = "Drift", artist = "A", status = DownloadStatus.QUEUED)

        val summary = computeDownloadActivitySummary(listOf(completed, queued1, active, queued2))!!
        assertThat(summary.primaryDownload.id).isEqualTo(3L)
        assertThat(summary.activeCount).isEqualTo(3)
        assertThat(summary.label).isEqualTo("Downloading Skyline + 2 others")
        assertThat(summary.progressFraction).isWithin(0.001f).of(0.45f)
        assertThat(summary.isPausedOnly).isFalse()

        val paused = Download(id = 6, provider = "ytm", providerItemId = "f", title = "Hold", artist = "A", status = DownloadStatus.PAUSED, progress = 20)
        val pausedSummary = computeDownloadActivitySummary(listOf(paused))!!
        assertThat(pausedSummary.isPausedOnly).isTrue()
        assertThat(pausedSummary.label).isEqualTo("Paused Hold")
    }

    // Phase 5: Library selector strictly follows Songs -> Downloads -> Albums -> Artists
    @Test
    fun libraryTabDisplayOrder_isSongsDownloadsAlbumsArtists() {
        assertThat(LibraryTab.displayOrder).containsExactly(
            LibraryTab.SONGS,
            LibraryTab.DOWNLOADS,
            LibraryTab.ALBUMS,
            LibraryTab.ARTISTS
        ).inOrder()
    }

    // Phase 8: DownloadsViewModel.refresh() triggers reload and clears isRefreshing on emission
    @Test
    fun downloadsViewModel_refreshClearsIsRefreshingAfterEmission() = runTest(testDispatcher) {
        val flow = MutableStateFlow<List<Download>>(emptyList())
        val repo = Mockito.mock(DownloadRepository::class.java)
        whenever(repo.observeDownloads()).thenReturn(flow)
        val vm = DownloadsViewModel(
            observeDownloadsUseCase = ObserveDownloadsUseCase(repo),
            pauseDownloadUseCase = PauseDownloadUseCase(repo),
            cancelDownloadUseCase = CancelDownloadUseCase(repo),
            retryDownloadUseCase = RetryDownloadUseCase(repo),
            removeDownloadUseCase = RemoveDownloadUseCase(repo),
            downloadedMediaDataSource = Mockito.mock(com.arclune.data.download.DownloadedMediaDataSource::class.java),
            playSongUseCase = PlaySongUseCase(Mockito.mock(PlaybackController::class.java))
        )
        advanceUntilIdle()
        assertThat(vm.uiState.value.isLoading).isFalse()
        assertThat(vm.uiState.value.isRefreshing).isFalse()

        vm.refresh()
        advanceUntilIdle()
        assertThat(vm.uiState.value.isRefreshing).isFalse()
        assertThat(vm.uiState.value.errorMessage).isNull()
    }
}

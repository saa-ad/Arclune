package com.arclune.ui.player

import com.arclune.core.model.MediaId
import com.arclune.domain.model.LyricsLine
import com.arclune.domain.model.PlaybackState
import com.arclune.domain.model.RepeatMode
import com.arclune.domain.model.ShuffleState
import com.arclune.domain.model.Song
import com.arclune.domain.repository.LyricsRepository
import com.arclune.domain.usecase.GetLyricsUseCase
import com.arclune.playback.PlaybackController
import com.arclune.playback.queue.QueueManager
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito
import com.arclune.domain.model.SongSource
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.repository.SettingsRepository
import com.arclune.domain.usecase.ObserveIsFavoriteUseCase
import com.arclune.domain.usecase.ToggleFavoriteUseCase
import com.arclune.domain.visualizer.VisualizerController
import com.arclune.domain.visualizer.VisualizerMode
import com.arclune.domain.visualizer.VisualizerState

/** Returns a no-op [GetLyricsUseCase] backed by a repository that always returns empty lyrics. */
private fun fakeLyricsUseCase() = GetLyricsUseCase(
    object : LyricsRepository {
        override suspend fun getLyrics(song: Song): List<LyricsLine> = emptyList()
        override suspend fun getLyricsOffsetMs(songId: String): Long = 0L
        override suspend fun setLyricsOffsetMs(songId: String, offsetMs: Long) {}
    }
)

private fun fakeVisualizerController() = object : VisualizerController {
    private val _state = MutableStateFlow(VisualizerState())
    override val visualizerState = _state
    override fun attach(sessionId: Int) {}
    override fun setPlaying(isPlaying: Boolean) {}
    override fun release() {}
}

private fun fakeHistoryMusicRepository() = object : MusicRepository {
        override fun getSongs() = flowOf(emptyList<Song>())
        override fun getAlbums() = flowOf(emptyList<com.arclune.domain.model.Album>())
        override fun getArtists() = flowOf(emptyList<com.arclune.domain.model.Artist>())
        override fun getPlaylists() = flowOf(emptyList<com.arclune.domain.model.Playlist>())
        override fun getPlaylistsWithCounts() = flowOf(emptyList<com.arclune.domain.model.Playlist>())
        override fun getFavoriteSongIds() = flowOf(emptySet<com.arclune.core.model.MediaId>())
        override fun getRecentlyPlayedSongs() = flowOf(emptyList<com.arclune.domain.model.Song>())
        override fun searchSongs(query: String) = flowOf(emptyList<com.arclune.domain.model.Song>())
        override fun getPlaylistSongs(playlistId: Long) = flowOf(emptyList<com.arclune.domain.model.Song>())
        override suspend fun isFavorite(songId: com.arclune.core.model.MediaId) = false
        override fun observeIsFavorite(songId: com.arclune.core.model.MediaId) = flowOf(false)
        override suspend fun toggleFavorite(songId: com.arclune.core.model.MediaId) = false
        override suspend fun createPlaylist(name: String) = 0L
        override suspend fun renamePlaylist(playlistId: Long, newName: String) {}
        override suspend fun deletePlaylist(playlistId: Long) {}
        override suspend fun addSongToPlaylist(playlistId: Long, songId: com.arclune.core.model.MediaId) {}
        override suspend fun removeSongFromPlaylist(playlistId: Long, songId: com.arclune.core.model.MediaId) {}
        override suspend fun recordRecentlyPlayed(songId: com.arclune.core.model.MediaId) {}
        override suspend fun clearHistory() {}
    }

private class FakeFavoriteMusicRepository : MusicRepository {
    private val favoriteIds = MutableStateFlow<Set<String>>(emptySet())
    fun setFavorite(songId: String, isFav: Boolean) {
        favoriteIds.value = if (isFav) favoriteIds.value + songId else favoriteIds.value - songId
    }
    override fun getSongs() = flowOf(emptyList<Song>())
    override fun getAlbums() = flowOf(emptyList<com.arclune.domain.model.Album>())
    override fun getArtists() = flowOf(emptyList<com.arclune.domain.model.Artist>())
    override fun getPlaylists() = flowOf(emptyList<com.arclune.domain.model.Playlist>())
    override fun getPlaylistsWithCounts() = flowOf(emptyList<com.arclune.domain.model.Playlist>())
    override fun getFavoriteSongIds() = favoriteIds.map { set -> set.map { MediaId(it) }.toSet() }
    override fun getRecentlyPlayedSongs() = flowOf(emptyList<Song>())
    override fun searchSongs(query: String) = flowOf(emptyList<Song>())
    override fun getPlaylistSongs(playlistId: Long) = flowOf(emptyList<Song>())
    override suspend fun isFavorite(songId: MediaId) = favoriteIds.value.contains(songId.value)
    override fun observeIsFavorite(songId: MediaId): Flow<Boolean> =
        favoriteIds.map { it.contains(songId.value) }
    override suspend fun toggleFavorite(songId: MediaId): Boolean {
        val current = favoriteIds.value
        val isFav = current.contains(songId.value)
        favoriteIds.value = if (isFav) current - songId.value else current + songId.value
        return !isFav
    }
    override suspend fun createPlaylist(name: String) = 0L
    override suspend fun renamePlaylist(playlistId: Long, newName: String) {}
    override suspend fun deletePlaylist(playlistId: Long) {}
    override suspend fun addSongToPlaylist(playlistId: Long, songId: MediaId) {}
    override suspend fun removeSongFromPlaylist(playlistId: Long, songId: MediaId) {}
    override suspend fun recordRecentlyPlayed(songId: MediaId) {}
    override suspend fun clearHistory() {}
}

private fun fakeSettingsRepository() = object : SettingsRepository {
    private val _isDarkTheme = MutableStateFlow(true)
    private val _visualizerModeIndex = MutableStateFlow(0)
    private val _visualizerSensitivity = MutableStateFlow(1.0f)
    override val isDarkTheme: kotlinx.coroutines.flow.Flow<Boolean> = _isDarkTheme
    override val visualizerModeIndex: kotlinx.coroutines.flow.Flow<Int> = _visualizerModeIndex
    override val visualizerSensitivity: kotlinx.coroutines.flow.Flow<Float> = _visualizerSensitivity
    override suspend fun setDarkTheme(isDark: Boolean) { _isDarkTheme.value = isDark }
    override suspend fun setVisualizerModeIndex(index: Int) { _visualizerModeIndex.value = index }
    override suspend fun setVisualizerSensitivity(sensitivity: Float) { _visualizerSensitivity.value = sensitivity }
}


class MainPlayerViewModelTest {

    @OptIn(ExperimentalCoroutinesApi::class)
    private val testDispatcher = UnconfinedTestDispatcher()
    private val viewModelStore = androidx.lifecycle.ViewModelStore()
    private var vmCounter = 0

    private lateinit var fakePlaybackController: FakePlaybackController
    private lateinit var queueManager: QueueManager
    private lateinit var fakeFavoriteRepository: FakeFavoriteMusicRepository
    private lateinit var viewModel: MainPlayerViewModel
    private val dummyUri: Uri = Mockito.mock(Uri::class.java)

    private val song1 by lazy {
        Song(
            id = MediaId("song_1"),
            title = "Starlight Echoes",
            artist = "Solaris",
            album = "Nebula Dream",
            durationMs = 240000L,
            source = SongSource.DEVICE,
            uri = dummyUri
        )
    }

    private val song2 by lazy {
        Song(
            id = MediaId("song_2"),
            title = "Midnight Horizon",
            artist = "Luminescent",
            album = "Twilight Drift",
            durationMs = 180000L,
            source = SongSource.DEVICE,
            uri = dummyUri
        )
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        fakePlaybackController = FakePlaybackController()
        queueManager = QueueManager()
        fakeFavoriteRepository = FakeFavoriteMusicRepository()
        viewModel = MainPlayerViewModel(
            playbackController = fakePlaybackController,
            queueManager = queueManager,
            getLyricsUseCase = fakeLyricsUseCase(),
            visualizerController = fakeVisualizerController(),
            persistStreamedSongUseCase = fakePersistStreamedSongUseCase(fakeFavoriteRepository),
            songDownloadHelper = fakeSongDownloadHelper(),
            toggleFavoriteUseCase = ToggleFavoriteUseCase(fakeFavoriteRepository),
            observeIsFavoriteUseCase = ObserveIsFavoriteUseCase(fakeFavoriteRepository),
            settingsRepository = fakeSettingsRepository()
        ).also { viewModelStore.put("setup", it) }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @After
    fun tearDown() {
        viewModelStore.clear()
        Dispatchers.resetMain()
    }

    @Test
    fun getQueuePositionInfo_returnsNull_whenNoSongPlaying() {
        fakePlaybackController.updateState(PlaybackState(currentSong = null))
        assertThat(viewModel.getQueuePositionInfo()).isNull()
    }

    @Test
    fun getQueuePositionInfo_returnsNull_whenQueueIsEmpty() {
        fakePlaybackController.updateState(PlaybackState(currentSong = song1))
        assertThat(viewModel.getQueuePositionInfo()).isNull()
    }

    @Test
    fun getQueuePositionInfo_returnsFormattedString_whenTrackInQueue() {
        queueManager.setQueue(listOf(song1, song2), startIndex = 0)
        fakePlaybackController.updateState(PlaybackState(currentSong = song1))

        val info = viewModel.getQueuePositionInfo()
        assertThat(info).isEqualTo("TRACK 1 OF 2")
    }

    @Test
    fun getQueuePositionInfo_updatesWhenSecondTrackPlays() {
        queueManager.setQueue(listOf(song1, song2), startIndex = 1)
        fakePlaybackController.updateState(PlaybackState(currentSong = song2))

        val info = viewModel.getQueuePositionInfo()
        assertThat(info).isEqualTo("TRACK 2 OF 2")
    }

    @Test
    fun isCurrentFavorite_remainsTrueDuringProgressTicks_withoutFluttering() {
        fakeFavoriteRepository.setFavorite(song1.id.value, true)
        fakePlaybackController.updateState(PlaybackState(currentSong = song1, currentPositionMs = 0L, isPlaying = true))

        assertThat(viewModel.isCurrentFavorite.value).isTrue()

        // Simulate 20 rapid progress ticks (e.g. 50ms ticker)
        for (i in 1..20) {
            fakePlaybackController.updateState(
                PlaybackState(currentSong = song1, currentPositionMs = i * 50L, isPlaying = true)
            )
            assertThat(viewModel.isCurrentFavorite.value).isTrue()
        }
    }

    @Test
    fun isCurrentFavorite_updatesWhenSongChanges() {
        fakeFavoriteRepository.setFavorite(song1.id.value, true)
        fakeFavoriteRepository.setFavorite(song2.id.value, false)

        fakePlaybackController.updateState(PlaybackState(currentSong = song1))
        assertThat(viewModel.isCurrentFavorite.value).isTrue()

        fakePlaybackController.updateState(PlaybackState(currentSong = song2))
        assertThat(viewModel.isCurrentFavorite.value).isFalse()
    }

    @Test
    fun isCurrentFavorite_previewSongIsNeverFavorite() {
        val previewSong = song1.copy(source = SongSource.PREVIEW)
        fakeFavoriteRepository.setFavorite(previewSong.id.value, true)

        fakePlaybackController.updateState(PlaybackState(currentSong = previewSong))
        assertThat(viewModel.isCurrentFavorite.value).isFalse()
    }

    @Test
    fun toggleFavorite_togglesPersistedStateAndUpdatesFlow() {
        fakePlaybackController.updateState(PlaybackState(currentSong = song1))
        assertThat(viewModel.isCurrentFavorite.value).isFalse()

        viewModel.toggleFavorite()
        assertThat(viewModel.isCurrentFavorite.value).isTrue()

        viewModel.toggleFavorite()
        assertThat(viewModel.isCurrentFavorite.value).isFalse()
    }

    // ── Song options → Download Song (existing pipeline) ────────────────────

    private fun downloadTestVm(
        downloadsRepo: com.arclune.domain.repository.DownloadRepository
    ): MainPlayerViewModel = MainPlayerViewModel(
        playbackController = fakePlaybackController,
        queueManager = queueManager,
        getLyricsUseCase = fakeLyricsUseCase(),
        visualizerController = fakeVisualizerController(),
        persistStreamedSongUseCase = fakePersistStreamedSongUseCase(fakeFavoriteRepository),
        toggleFavoriteUseCase = ToggleFavoriteUseCase(fakeFavoriteRepository),
        observeIsFavoriteUseCase = ObserveIsFavoriteUseCase(fakeFavoriteRepository),
        settingsRepository = fakeSettingsRepository(),
        songDownloadHelper = com.arclune.ui.downloads.SongDownloadHelper(
            com.arclune.domain.usecase.ObserveDownloadsUseCase(downloadsRepo),
            com.arclune.domain.usecase.EnqueueDownloadUseCase(downloadsRepo)
        )
    ).also { viewModelStore.put("dl_${vmCounter++}", it) }

    private fun streamSong() = Song(
        id = MediaId("full:jamendo:j1"),
        title = "Jam Track",
        artist = "Artist",
        album = "Album",
        durationMs = 180000L,
        source = SongSource.ARCLUNE_DOWNLOAD,
        uri = dummyUri,
        providerId = "jamendo",
        providerTrackId = "j1"
    )

    @Test
    fun downloadSong_enqueuesThroughExistingPipelineWithProviderIdentity() = runTest {
        val downloadsRepo = Mockito.mock(com.arclune.domain.repository.DownloadRepository::class.java)
        wheneverDownloads(downloadsRepo, emptyList())
        org.mockito.kotlin.whenever(
            downloadsRepo.getDownloadCapability(org.mockito.kotlin.any())
        ).thenReturn(
            com.arclune.domain.model.DownloadCapability.Downloadable(
                sourceUrl = "https://example.com/j1.mp3",
                fileName = "Jam Track.mp3"
            )
        )
        org.mockito.kotlin.whenever(
            downloadsRepo.enqueue(org.mockito.kotlin.any())
        ).thenReturn(9L)
        val vm = downloadTestVm(downloadsRepo)

        assertThat(vm.downloadMenuState(streamSong()))
            .isEqualTo(com.arclune.domain.model.SongDownloadMenuState.Ready)
        vm.downloadSong(streamSong())
        advanceUntilIdle()

        // Existing pipeline invoked once with the stable provider identity;
        // repository-level dedup prevents duplicate download rows.
        org.mockito.Mockito.verify(downloadsRepo).enqueue(
            org.mockito.kotlin.argThat {
                provider == "jamendo" && providerItemId == "j1"
            }
        )
    }

    @Test
    fun downloadMenuState_busyWhileQueuedOrDownloading() = runTest {
        val downloadsRepo = Mockito.mock(com.arclune.domain.repository.DownloadRepository::class.java)
        val flow = MutableStateFlow(
            listOf(
                com.arclune.domain.model.Download(
                    id = 3L, provider = "jamendo", providerItemId = "j1",
                    title = "Jam Track", artist = "Artist",
                    status = com.arclune.domain.model.DownloadStatus.QUEUED
                )
            )
        )
        wheneverDownloads(downloadsRepo, flow.value, flow)
        val vm = downloadTestVm(downloadsRepo)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.songDownloads.collect {}
        }

        assertThat(vm.downloadMenuState(streamSong()))
            .isEqualTo(com.arclune.domain.model.SongDownloadMenuState.Busy)
    }

    @Test
    fun downloadMenuState_doneWhenCompletedRecordExists() = runTest {
        val downloadsRepo = Mockito.mock(com.arclune.domain.repository.DownloadRepository::class.java)
        val flow = MutableStateFlow(
            listOf(
                com.arclune.domain.model.Download(
                    id = 3L, provider = "jamendo", providerItemId = "j1",
                    title = "Jam Track", artist = "Artist",
                    status = com.arclune.domain.model.DownloadStatus.COMPLETED
                )
            )
        )
        wheneverDownloads(downloadsRepo, flow.value, flow)
        val vm = downloadTestVm(downloadsRepo)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.songDownloads.collect {}
        }

        assertThat(vm.downloadMenuState(streamSong()))
            .isEqualTo(com.arclune.domain.model.SongDownloadMenuState.Done)
    }

    @Test
    fun downloadMenuState_hiddenForDeviceOnlySong() = runTest {
        assertThat(viewModel.downloadMenuState(song1))
            .isEqualTo(com.arclune.domain.model.SongDownloadMenuState.Hidden)
    }

    private fun wheneverDownloads(
        repo: com.arclune.domain.repository.DownloadRepository,
        value: List<com.arclune.domain.model.Download>,
        flow: kotlinx.coroutines.flow.Flow<List<com.arclune.domain.model.Download>> = flowOf(value)
    ) {
        org.mockito.kotlin.whenever(repo.observeDownloads()).thenReturn(flow)
    }

    private class FakePlaybackController : PlaybackController {
        private val _state = MutableStateFlow(PlaybackState())
        override val playbackState: StateFlow<PlaybackState> = _state.asStateFlow()

        var playCalled = false
        var pauseCalled = false
        var resumeCalled = false
        var skipNextCalled = false
        var skipPreviousCalled = false
        var toggleShuffleCalled = false
        var cycleRepeatCalled = false
        var seekPosition: Long? = null

        fun updateState(newState: PlaybackState) {
            _state.value = newState
        }

        override suspend fun play(song: Song) { playCalled = true }
        override suspend fun playQueue(songs: List<Song>, startIndex: Int) {}
        override fun pause() { pauseCalled = true }
        override fun resume() { resumeCalled = true }
        override fun seekTo(positionMs: Long) { seekPosition = positionMs }
        override fun skipNext() { skipNextCalled = true }
        override fun skipPrevious() { skipPreviousCalled = true }
        override fun toggleShuffle() { toggleShuffleCalled = true }
        override fun cycleRepeatMode() { cycleRepeatCalled = true }
    }
}

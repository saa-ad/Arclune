package com.arclune.ui.player

import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.domain.model.LyricsLine
import com.arclune.domain.model.LyricsState
import com.arclune.domain.model.PlaybackState
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.model.SyncedLine
import com.arclune.domain.provider.ProviderTrack
import com.arclune.domain.repository.LyricsRepository
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.repository.SettingsRepository
import com.arclune.domain.usecase.GetLyricsUseCase
import com.arclune.domain.usecase.ObserveIsFavoriteUseCase
import com.arclune.domain.usecase.ToggleFavoriteUseCase
import com.arclune.domain.visualizer.VisualizerController
import com.arclune.domain.visualizer.VisualizerState
import com.arclune.playback.PlaybackController
import com.arclune.playback.queue.QueueManager
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito

@OptIn(ExperimentalCoroutinesApi::class)
class LyricsComponentTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val viewModelStore = androidx.lifecycle.ViewModelStore()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        viewModelStore.clear()
        Dispatchers.resetMain()
    }

    // ── Binary Search Active Line Calculation Tests ────────────────────────────

    @Test
    fun findActiveLineIndex_whenEmpty_returnsMinusOne() {
        assertThat(findActiveLineIndex(emptyList(), 5000L)).isEqualTo(-1)
    }

    @Test
    fun findActiveLineIndex_whenBeforeFirstLine_returnsMinusOne() {
        val lines = listOf(
            SyncedLine(timeMs = 10000L, text = "Line 1"),
            SyncedLine(timeMs = 20000L, text = "Line 2"),
            SyncedLine(timeMs = 30000L, text = "Line 3")
        )
        assertThat(findActiveLineIndex(lines, 0L)).isEqualTo(-1)
        assertThat(findActiveLineIndex(lines, 9999L)).isEqualTo(-1)
    }

    @Test
    fun findActiveLineIndex_whenExactMatch_returnsCorrectIndex() {
        val lines = listOf(
            SyncedLine(timeMs = 10000L, text = "Line 1"),
            SyncedLine(timeMs = 20000L, text = "Line 2"),
            SyncedLine(timeMs = 30000L, text = "Line 3")
        )
        assertThat(findActiveLineIndex(lines, 10000L)).isEqualTo(0)
        assertThat(findActiveLineIndex(lines, 20000L)).isEqualTo(1)
        assertThat(findActiveLineIndex(lines, 30000L)).isEqualTo(2)
    }

    @Test
    fun findActiveLineIndex_whenBetweenLines_returnsPrecedingIndex() {
        val lines = listOf(
            SyncedLine(timeMs = 10000L, text = "Line 1"),
            SyncedLine(timeMs = 20000L, text = "Line 2"),
            SyncedLine(timeMs = 30000L, text = "Line 3")
        )
        assertThat(findActiveLineIndex(lines, 15000L)).isEqualTo(0)
        assertThat(findActiveLineIndex(lines, 25000L)).isEqualTo(1)
        assertThat(findActiveLineIndex(lines, 29999L)).isEqualTo(1)
    }

    @Test
    fun findActiveLineIndex_whenAfterLastLine_returnsLastIndex() {
        val lines = listOf(
            SyncedLine(timeMs = 10000L, text = "Line 1"),
            SyncedLine(timeMs = 20000L, text = "Line 2"),
            SyncedLine(timeMs = 30000L, text = "Line 3")
        )
        assertThat(findActiveLineIndex(lines, 35000L)).isEqualTo(2)
        assertThat(findActiveLineIndex(lines, 1000000L)).isEqualTo(2)
    }

    @Test
    fun findActiveLineIndex_singleLine() {
        val lines = listOf(SyncedLine(timeMs = 5000L, text = "Only Line"))
        assertThat(findActiveLineIndex(lines, 2000L)).isEqualTo(-1)
        assertThat(findActiveLineIndex(lines, 5000L)).isEqualTo(0)
        assertThat(findActiveLineIndex(lines, 8000L)).isEqualTo(0)
    }

    // ── ViewModel Integration Tests (Task 1) ───────────────────────────────────

    @Test
    fun viewModel_exposesLyricsStateAndPlaybackPosition() = runTest {
        val fakeRepo = FakeLyricsRepository()
        val fakeController = FakePlaybackController()
        val queueManager = QueueManager()

        val viewModel = MainPlayerViewModel(
            playbackController = fakeController,
            queueManager = queueManager,
            getLyricsUseCase = GetLyricsUseCase(fakeRepo),
            visualizerController = fakeVisualizerController(),
            persistStreamedSongUseCase = fakePersistStreamedSongUseCase(fakeHistoryMusicRepository()),
            songDownloadHelper = fakeSongDownloadHelper(),
            toggleFavoriteUseCase = fakeToggleFavoriteUseCase(),
            observeIsFavoriteUseCase = fakeObserveIsFavoriteUseCase(),
            settingsRepository = fakeSettingsRepository(),
            lyricsRepository = fakeRepo
        ).also { viewModelStore.put("vm_state", it) }

        // Launch collectors to activate WhileSubscribed StateFlows
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.lyricsState.collect()
        }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.currentPlaybackPositionMs.collect()
        }

        // Initial states
        assertThat(viewModel.lyricsState.value).isEqualTo(LyricsState.Unavailable)
        assertThat(viewModel.currentPlaybackPositionMs.value).isEqualTo(0L)

        // Update playback controller position
        fakeController.updateState(PlaybackState(currentPositionMs = 12500L, isPlaying = true))
        assertThat(viewModel.currentPlaybackPositionMs.value).isEqualTo(12500L)

        // Update lyrics repository state
        val synced = LyricsState.Synced(listOf(SyncedLine(1000L, "Hello")))
        fakeRepo.emitState(synced)
        assertThat(viewModel.lyricsState.value).isEqualTo(synced)
    }

    @Test
    fun viewModel_resolvesLyricsWhenSongChanges() = runTest {
        val fakeRepo = FakeLyricsRepository()
        val fakeController = FakePlaybackController()
        val queueManager = QueueManager()

        val viewModel = MainPlayerViewModel(
            playbackController = fakeController,
            queueManager = queueManager,
            getLyricsUseCase = GetLyricsUseCase(fakeRepo),
            visualizerController = fakeVisualizerController(),
            persistStreamedSongUseCase = fakePersistStreamedSongUseCase(fakeHistoryMusicRepository()),
            songDownloadHelper = fakeSongDownloadHelper(),
            toggleFavoriteUseCase = fakeToggleFavoriteUseCase(),
            observeIsFavoriteUseCase = fakeObserveIsFavoriteUseCase(),
            settingsRepository = fakeSettingsRepository(),
            lyricsRepository = fakeRepo
        ).also { viewModelStore.put("vm_song_change", it) }

        val dummyUri: Uri = Mockito.mock(Uri::class.java)
        val testSong = Song(
            id = MediaId("song_xyz"),
            title = "Test Song",
            artist = "Test Artist",
            album = "Test Album",
            durationMs = 180000L,
            source = SongSource.DEVICE,
            uri = dummyUri,
            providerId = "jamendo",
            providerTrackId = "track_123"
        )

        fakeController.updateState(PlaybackState(currentSong = testSong, isPlaying = true))

        // Verify resolveLyrics was triggered with track metadata
        assertThat(fakeRepo.lastResolvedTrack).isNotNull()
        assertThat(fakeRepo.lastResolvedTrack?.providerTrackId).isEqualTo("track_123")
        assertThat(fakeRepo.lastResolvedTrack?.title).isEqualTo("Test Song")
        assertThat(fakeRepo.lastResolvedTrack?.artist).isEqualTo("Test Artist")
    }

    // ── Test Fakes ─────────────────────────────────────────────────────────────

    private class FakeLyricsRepository : LyricsRepository {
        private val _state = MutableStateFlow<LyricsState>(LyricsState.Unavailable)
        override val lyricsState: Flow<LyricsState> = _state

        var lastResolvedTrack: ProviderTrack? = null

        fun emitState(newState: LyricsState) {
            _state.value = newState
        }

        override suspend fun resolveLyrics(
            trackId: String,
            title: String,
            artist: String,
            durationMs: Long,
            provider: String?
        ): LyricsState {
            lastResolvedTrack = ProviderTrack(
                providerId = "",
                providerTrackId = trackId,
                title = title,
                artist = artist,
                album = "",
                durationMs = durationMs
            )
            return _state.value
        }

        override suspend fun resolveLyrics(track: ProviderTrack): LyricsState {
            return resolveLyrics(track.providerTrackId, track.title, track.artist, track.durationMs)
        }

        override suspend fun getLyrics(song: Song): List<LyricsLine> = emptyList()
        override suspend fun getLyricsOffsetMs(songId: String): Long = 0L
        override suspend fun setLyricsOffsetMs(songId: String, offsetMs: Long) {}
    }

    private class FakePlaybackController : PlaybackController {
        private val _state = MutableStateFlow(PlaybackState())
        override val playbackState: StateFlow<PlaybackState> = _state.asStateFlow()

        fun updateState(newState: PlaybackState) {
            _state.value = newState
        }

        override suspend fun play(song: Song) {}
        override suspend fun playQueue(songs: List<Song>, startIndex: Int) {}
        override fun pause() {}
        override fun resume() {}
        override fun seekTo(positionMs: Long) {
            _state.value = _state.value.copy(currentPositionMs = positionMs)
        }
        override fun skipNext() {}
        override fun skipPrevious() {}
        override fun toggleShuffle() {}
        override fun cycleRepeatMode() {}
    }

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

    private fun fakeToggleFavoriteUseCase() = ToggleFavoriteUseCase(
        object : MusicRepository {
            override fun getSongs() = flowOf(emptyList<Song>())
            override fun getAlbums() = flowOf(emptyList<com.arclune.domain.model.Album>())
            override fun getArtists() = flowOf(emptyList<com.arclune.domain.model.Artist>())
            override fun getPlaylists() = flowOf(emptyList<com.arclune.domain.model.Playlist>())
            override fun getPlaylistsWithCounts() = flowOf(emptyList<com.arclune.domain.model.Playlist>())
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
    )

    private fun fakeObserveIsFavoriteUseCase() = ObserveIsFavoriteUseCase(
        object : MusicRepository {
            override fun getSongs() = flowOf(emptyList<Song>())
            override fun getAlbums() = flowOf(emptyList<com.arclune.domain.model.Album>())
            override fun getArtists() = flowOf(emptyList<com.arclune.domain.model.Artist>())
            override fun getPlaylists() = flowOf(emptyList<com.arclune.domain.model.Playlist>())
            override fun getPlaylistsWithCounts() = flowOf(emptyList<com.arclune.domain.model.Playlist>())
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
    )

    private fun fakeSettingsRepository() = object : SettingsRepository {
        private val _isDarkTheme = MutableStateFlow(true)
        private val _visualizerModeIndex = MutableStateFlow(0)
        private val _visualizerSensitivity = MutableStateFlow(1.0f)
        override val isDarkTheme: Flow<Boolean> = _isDarkTheme
        override val visualizerModeIndex: Flow<Int> = _visualizerModeIndex
        override val visualizerSensitivity: Flow<Float> = _visualizerSensitivity
        override suspend fun setDarkTheme(isDark: Boolean) { _isDarkTheme.value = isDark }
        override suspend fun setVisualizerModeIndex(index: Int) { _visualizerModeIndex.value = index }
        override suspend fun setVisualizerSensitivity(sensitivity: Float) { _visualizerSensitivity.value = sensitivity }
    }
}

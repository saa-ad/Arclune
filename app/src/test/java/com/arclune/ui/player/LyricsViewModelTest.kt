package com.arclune.ui.player

import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.domain.model.LyricsLine
import com.arclune.domain.model.PlaybackState
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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

/**
 * Unit tests for the lyrics-related behaviour added to [MainPlayerViewModel] in Phase 5.
 *
 * Tests use:
 * - [FakeLyricsPlaybackController] — replays arbitrary [PlaybackState] values.
 * - [FakeLyricsRepository] — returns preset lyrics or throws on demand.
 * - [UnconfinedTestDispatcher] — makes viewModelScope coroutines run eagerly so
 *   state assertions can be made synchronously after each state push.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LyricsViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    private lateinit var fakeController: FakeLyricsPlaybackController
    private lateinit var fakeLyricsRepo: FakeLyricsRepository
    private lateinit var viewModel: MainPlayerViewModel
    private val dummyUri: Uri = Mockito.mock(Uri::class.java)

    private fun makeSong(id: String) = Song(
        id = MediaId(id),
        title = "Song $id",
        artist = "Artist",
        album = "Album",
        durationMs = 180_000L,
        source = SongSource.DEVICE,
        uri = dummyUri
    )

    private val song1 = makeSong("song_1")
    private val song2 = makeSong("song_2")

    private val sampleLyrics = listOf(
        LyricsLine(0L,      "Intro"),
        LyricsLine(5_000L,  "Verse 1"),
        LyricsLine(10_000L, "Verse 2")
    )

    private fun fakeVisualizerController() = object : VisualizerController {
        private val _state = MutableStateFlow(VisualizerState())
        override val visualizerState = _state
        override fun attach(sessionId: Int) {}
        override fun setPlaying(isPlaying: Boolean) {}
        override fun release() {}
    }

    private fun fakeMusicRepoForHistory() = object : MusicRepository {
        override fun getSongs() = flowOf(emptyList<com.arclune.domain.model.Song>())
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

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        fakeController = FakeLyricsPlaybackController()
        fakeLyricsRepo = FakeLyricsRepository()
        val useCase = GetLyricsUseCase(fakeLyricsRepo)
        val fakeRepo = fakeMusicRepoForHistory()
        viewModel = MainPlayerViewModel(
            fakeController,
            QueueManager(),
            useCase,
            fakeVisualizerController(),
            fakePersistStreamedSongUseCase(fakeRepo),
            ToggleFavoriteUseCase(fakeRepo),
            ObserveIsFavoriteUseCase(fakeRepo),
            fakeSettingsRepository(),
            fakeSongDownloadHelper()
        )
    }

    @After
    fun tearDown() {
        androidx.lifecycle.ViewModelStore().apply {
            put("probe", viewModel)
            clear()
        }
        Dispatchers.resetMain()
    }

    // ── Initial state ─────────────────────────────────────────────────────────

    @Test
    fun lyricsUiState_initialState_isEmpty() {
        assertThat(viewModel.lyricsUiState.value).isEqualTo(LyricsUiState.Empty)
    }

    // ── Loading and Loaded ────────────────────────────────────────────────────

    @Test
    fun lyricsUiState_whenSongStartsPlaying_emitsLoaded() = runTest {
        fakeLyricsRepo.lyrics = sampleLyrics

        fakeController.push(PlaybackState(currentSong = song1, currentPositionMs = 0L))
        advanceUntilIdle()

        val state = viewModel.lyricsUiState.value
        assertThat(state).isInstanceOf(LyricsUiState.Loaded::class.java)
        assertThat((state as LyricsUiState.Loaded).lines).isEqualTo(sampleLyrics)
    }

    @Test
    fun lyricsUiState_whenSongStartsPlaying_activeIndexReflectsCurrentPosition() = runTest {
        fakeLyricsRepo.lyrics = sampleLyrics

        // Position at 6000ms → should map to index 1 (Verse 1, which starts at 5000ms)
        fakeController.push(PlaybackState(currentSong = song1, currentPositionMs = 6_000L))
        advanceUntilIdle()

        val state = viewModel.lyricsUiState.value as LyricsUiState.Loaded
        assertThat(state.activeIndex).isEqualTo(1)
    }

    // ── Empty (no lyrics found) ───────────────────────────────────────────────

    @Test
    fun lyricsUiState_whenNoLrcFound_isEmpty() = runTest {
        fakeLyricsRepo.lyrics = emptyList()

        fakeController.push(PlaybackState(currentSong = song1))
        advanceUntilIdle()

        assertThat(viewModel.lyricsUiState.value).isEqualTo(LyricsUiState.Empty)
    }

    // ── Error ─────────────────────────────────────────────────────────────────

    @Test
    fun lyricsUiState_whenRepositoryThrows_isError() = runTest {
        fakeLyricsRepo.shouldThrow = true

        fakeController.push(PlaybackState(currentSong = song1))
        advanceUntilIdle()

        assertThat(viewModel.lyricsUiState.value).isEqualTo(LyricsUiState.Error)
    }

    @Test
    fun lyricsUiState_errorDoesNotAffectPlaybackState() = runTest {
        fakeLyricsRepo.shouldThrow = true

        fakeController.push(PlaybackState(currentSong = song1, isPlaying = true))
        advanceUntilIdle()

        // Lyrics are in Error state but playback state flows independently
        assertThat(viewModel.lyricsUiState.value).isEqualTo(LyricsUiState.Error)
        assertThat(fakeController.playbackState.value.isPlaying).isTrue()
    }

    // ── Song change clears stale lyrics ───────────────────────────────────────

    @Test
    fun lyricsUiState_whenSongChanges_staleStateClearedBeforeLoad() = runTest {
        fakeLyricsRepo.lyrics = sampleLyrics

        // Load lyrics for song1
        fakeController.push(PlaybackState(currentSong = song1))
        advanceUntilIdle()
        assertThat(viewModel.lyricsUiState.value).isInstanceOf(LyricsUiState.Loaded::class.java)

        // Switch to a new song (no lyrics found this time)
        fakeLyricsRepo.lyrics = emptyList()
        fakeController.push(PlaybackState(currentSong = song2))
        advanceUntilIdle()

        assertThat(viewModel.lyricsUiState.value).isEqualTo(LyricsUiState.Empty)
    }

    @Test
    fun lyricsUiState_whenSongChangesToNull_isEmpty() = runTest {
        fakeLyricsRepo.lyrics = sampleLyrics

        fakeController.push(PlaybackState(currentSong = song1))
        advanceUntilIdle()

        fakeController.push(PlaybackState(currentSong = null))
        advanceUntilIdle()

        assertThat(viewModel.lyricsUiState.value).isEqualTo(LyricsUiState.Empty)
    }

    // ── Active lyric index updates ────────────────────────────────────────────

    @Test
    fun lyricsUiState_activeIndexUpdatesWhenPositionCrossesTimestamp() = runTest {
        fakeLyricsRepo.lyrics = sampleLyrics

        fakeController.push(PlaybackState(currentSong = song1, currentPositionMs = 0L))
        advanceUntilIdle()

        val initial = viewModel.lyricsUiState.value as LyricsUiState.Loaded
        assertThat(initial.activeIndex).isEqualTo(0)  // "Intro" at 0ms

        // Advance past Verse 1 threshold (5000ms)
        fakeController.push(PlaybackState(currentSong = song1, currentPositionMs = 5_000L))
        advanceUntilIdle()

        val updated = viewModel.lyricsUiState.value as LyricsUiState.Loaded
        assertThat(updated.activeIndex).isEqualTo(1)  // "Verse 1" at 5000ms
    }

    @Test
    fun lyricsUiState_activeIndexDoesNotChangeWhenStillWithinSameLine() = runTest {
        fakeLyricsRepo.lyrics = sampleLyrics

        fakeController.push(PlaybackState(currentSong = song1, currentPositionMs = 5_500L))
        advanceUntilIdle()

        val state1 = viewModel.lyricsUiState.value as LyricsUiState.Loaded
        assertThat(state1.activeIndex).isEqualTo(1)

        // Tick within the same lyric line — index should not change
        fakeController.push(PlaybackState(currentSong = song1, currentPositionMs = 7_000L))
        advanceUntilIdle()

        val state2 = viewModel.lyricsUiState.value as LyricsUiState.Loaded
        assertThat(state2.activeIndex).isEqualTo(1)
    }

    @Test
    fun lyricsUiState_beforeFirstTimestamp_activeIndexIsMinusOne() = runTest {
        val lyricsStartingLater = listOf(
            LyricsLine(3_000L, "Late start"),
            LyricsLine(8_000L, "Second")
        )
        fakeLyricsRepo.lyrics = lyricsStartingLater

        fakeController.push(PlaybackState(currentSong = song1, currentPositionMs = 0L))
        advanceUntilIdle()

        val state = viewModel.lyricsUiState.value as LyricsUiState.Loaded
        assertThat(state.activeIndex).isEqualTo(-1)
    }

    // ── Existing queue API is unaffected ──────────────────────────────────────

    @Test
    fun getQueuePositionInfo_stillWorksAfterLyricsIntegration() {
        assertThat(viewModel.getQueuePositionInfo()).isNull()
    }

    // ── Test doubles ──────────────────────────────────────────────────────────

    private class FakeLyricsPlaybackController : PlaybackController {
        private val _state = MutableStateFlow(PlaybackState())
        override val playbackState: StateFlow<PlaybackState> = _state.asStateFlow()

        fun push(state: PlaybackState) { _state.value = state }

        override suspend fun play(song: Song) {}
        override suspend fun playQueue(songs: List<Song>, startIndex: Int) {}
        override fun pause() {}
        override fun resume() {}
        override fun seekTo(positionMs: Long) {}
        override fun skipNext() {}
        override fun skipPrevious() {}
        override fun toggleShuffle() {}
        override fun cycleRepeatMode() {}
    }

    private class FakeLyricsRepository : LyricsRepository {
        var lyrics: List<LyricsLine> = emptyList()
        var shouldThrow: Boolean = false

        override suspend fun getLyrics(song: Song): List<LyricsLine> {
            if (shouldThrow) throw RuntimeException("Simulated repository failure")
            return lyrics
        }

        override suspend fun getLyricsOffsetMs(songId: String): Long = 0L
        override suspend fun setLyricsOffsetMs(songId: String, offsetMs: Long) {}
    }
}

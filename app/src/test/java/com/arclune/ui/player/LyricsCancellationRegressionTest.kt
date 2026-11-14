package com.arclune.ui.player

import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.data.lyrics.LrcParser
import com.arclune.data.lyrics.LyricsJsonParser
import com.arclune.data.repository.LyricsRepositoryImpl
import com.arclune.domain.model.PlaybackState
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito

/**
 * PART N regression: a CANCELLED lyrics load must never fabricate
 * [LyricsUiState.Error] ("Lyrics unavailable").
 *
 * Production sequence: song M starts loading (slow read in flight) → track
 * change/null-flap cancels it → the outgoing job's CancellationException used
 * to be caught by `catch (_: Exception)` and published as Error, landing AFTER
 * newer Loading/Loaded/Empty states and stranding "Lyrics unavailable" with no
 * recovery until the next track change — including for tracks (e.g. Maikhana
 * revisits) whose lyrics are valid and cached.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LyricsCancellationRegressionTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val dummyUri: Uri = Mockito.mock(Uri::class.java)

    private lateinit var fakePlayback: FakePlaybackController
    private lateinit var viewModel: MainPlayerViewModel
    private lateinit var slowGate: CompletableDeferred<String?>

    private fun song(id: String, title: String, artist: String) = Song(
        id = MediaId(id),
        title = title,
        artist = artist,
        album = "",
        durationMs = 180000L,
        source = SongSource.DEVICE,
        uri = dummyUri
    )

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
        override fun seekTo(positionMs: Long) {}
        override fun skipNext() {}
        override fun skipPrevious() {}
        override fun toggleShuffle() {}
        override fun cycleRepeatMode() {}
    }

    private fun emptyMusicRepo() = object : MusicRepository {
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
        override fun observeIsFavorite(songId: MediaId): Flow<Boolean> = flowOf(false)
        override suspend fun toggleFavorite(songId: MediaId) = false
        override suspend fun createPlaylist(name: String) = 0L
        override suspend fun renamePlaylist(playlistId: Long, newName: String) {}
        override suspend fun deletePlaylist(playlistId: Long) {}
        override suspend fun addSongToPlaylist(playlistId: Long, songId: MediaId) {}
        override suspend fun removeSongFromPlaylist(playlistId: Long, songId: MediaId) {}
        override suspend fun recordRecentlyPlayed(songId: MediaId) {}
        override suspend fun clearHistory() {}
    }

    private fun fakeSettings() = object : SettingsRepository {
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

    private fun fakeVisualizer() = object : VisualizerController {
        private val _state = MutableStateFlow(VisualizerState())
        override val visualizerState = _state
        override fun attach(sessionId: Int) {}
        override fun setPlaying(isPlaying: Boolean) {}
        override fun release() {}
    }

    private lateinit var successorGate: CompletableDeferred<String?>

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        slowGate = CompletableDeferred()
        successorGate = CompletableDeferred()
        fakePlayback = FakePlaybackController()
        val musicRepo = emptyMusicRepo()
        // Both songs suspend in their sidecar reads behind controllable gates.
        val realLyricsRepo = LyricsRepositoryImpl(
            lrcContentProvider = { s ->
                if (s.id.value == "slow-1") slowGate.await()
                else if (s.id.value == "fast-1") successorGate.await()
                else null
            },
            jsonContentProvider = { null },
            lrcParser = LrcParser(),
            jsonParser = LyricsJsonParser(),
            // Phase 1.1: getLyrics is confined to ioDispatcher in production;
            // inject the virtual-time dispatcher so gate timing stays exact.
            ioDispatcher = testDispatcher
        )
        viewModel = MainPlayerViewModel(
            playbackController = fakePlayback,
            queueManager = QueueManager(),
            getLyricsUseCase = GetLyricsUseCase(realLyricsRepo),
            visualizerController = fakeVisualizer(),
            persistStreamedSongUseCase = fakePersistStreamedSongUseCase(musicRepo),
            songDownloadHelper = fakeSongDownloadHelper(),
            toggleFavoriteUseCase = ToggleFavoriteUseCase(musicRepo),
            observeIsFavoriteUseCase = ObserveIsFavoriteUseCase(musicRepo),
            settingsRepository = fakeSettings(),
            lyricsRepository = realLyricsRepo
        )
    }

    @After
    fun tearDown() {
        // Cancel the ViewModel scope so collectors/gated loads never leak
        // into subsequent tests' uncaught-exception detectors.
        androidx.lifecycle.ViewModelStore().apply {
            put("probe", viewModel)
            clear()
        }
        Dispatchers.resetMain()
    }

    @Test
    fun cancelledLoad_neverEmitsError_onNullFlap() {
        val slow = song("slow-1", "Slow Song", "Singer")
        // Slow load starts and suspends in its sidecar read.
        fakePlayback.updateState(PlaybackState(currentSong = slow, isPlaying = true))
        assertThat(viewModel.lyricsUiState.value).isEqualTo(LyricsUiState.Loading)

        // Queue transition clears the song: outgoing load is cancelled.
        fakePlayback.updateState(PlaybackState(currentSong = null, isPlaying = false))
        // Cancellation must not fabricate "Lyrics unavailable".
        assertThat(viewModel.lyricsUiState.value).isEqualTo(LyricsUiState.Empty)

        // Releasing the gate now must not resurrect anything either.
        slowGate.complete("[00:01.00]Too late")
        assertThat(viewModel.lyricsUiState.value).isEqualTo(LyricsUiState.Empty)
    }

    @Test
    fun cancelledSlowLoad_neverEmitsError_duringSuccessorLoad() {
        val slow = song("slow-1", "Slow Song", "Singer")
        val fast = song("fast-1", "Fast Song", "Singer")

        fakePlayback.updateState(PlaybackState(currentSong = slow, isPlaying = true))
        assertThat(viewModel.lyricsUiState.value).isEqualTo(LyricsUiState.Loading)

        // Skip to the successor while the slow load is still suspended; the
        // successor load also suspends, so the only runnable continuation is
        // the cancelled job's resumption.
        fakePlayback.updateState(PlaybackState(currentSong = fast, isPlaying = true))
        testDispatcher.scheduler.advanceUntilIdle()

        // A cancelled load is silent: the UI must still show Loading for the
        // successor, never a fabricated Error. (On a real Main.immediate
        // dispatcher the same spurious Error can land after a synchronously
        // completing successor and strand "Lyrics unavailable" with no
        // recovery until the next track change.)
        assertThat(viewModel.lyricsUiState.value).isEqualTo(LyricsUiState.Loading)

        // Successor completes normally once its read is released.
        successorGate.complete("[00:01.00]Fast line")
        testDispatcher.scheduler.advanceUntilIdle()
        val state = viewModel.lyricsUiState.value
        assertThat(state).isInstanceOf(LyricsUiState.Loaded::class.java)
        assertThat((state as LyricsUiState.Loaded).lines.first().text).isEqualTo("Fast line")

        // The stale gate release afterwards changes nothing.
        slowGate.complete("[00:01.00]Too late")
        testDispatcher.scheduler.advanceUntilIdle()
        val after = viewModel.lyricsUiState.value
        assertThat(after).isInstanceOf(LyricsUiState.Loaded::class.java)
        assertThat((after as LyricsUiState.Loaded).lines.first().text).isEqualTo("Fast line")
    }
}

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
 * PART L/N regression: the displayed panel state ([LyricsUiState], the exact
 * state PlayerScreen renders) across the full runtime sequence, driven through
 * the REAL [MainPlayerViewModel] + REAL [LyricsRepositoryImpl] with Maikhana
 * sidecar bytes.
 *
 * Pins: first load → Loaded; leave/re-enter (null flap) → recovery;
 * switch-away-and-back → Loaded; pause/resume/seek (position-only updates)
 * never destroy content; rapid track changes converge on the latest track.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LyricsRuntimeSequenceTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val dummyUri: Uri = Mockito.mock(Uri::class.java)

    private lateinit var fakePlayback: FakePlaybackController
    private lateinit var viewModel: MainPlayerViewModel

    private val maikhanaLrc = """
        [ti:Maikhana]
        [ar:Aric]
        [00:18.06]Oh Jaana Oh Jaana tu chalta firta Maikhana
        [00:28.27]Oh Jaana Oh Jaana tu chalta firta Maikhana
    """.trimIndent()

    private fun song(id: String, title: String, artist: String) = Song(
        id = MediaId(id),
        title = title,
        artist = artist,
        album = "",
        durationMs = 147725L,
        source = SongSource.DEVICE,
        uri = dummyUri
    )

    private val maikhana: Song get() = song("maikhana-1", "Maikhana", "Aric")
    private val other: Song get() = song("other-1", "No Lyrics Song", "Nobody")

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

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        fakePlayback = FakePlaybackController()
        val musicRepo = emptyMusicRepo()
        val realLyricsRepo = LyricsRepositoryImpl(
            lrcContentProvider = { s -> if (s.id.value == "maikhana-1") maikhanaLrc else null },
            jsonContentProvider = { null },
            lrcParser = LrcParser(),
            jsonParser = LyricsJsonParser(),
            // Phase 1.1: getLyrics is confined to ioDispatcher in production;
            // inject the virtual-time dispatcher so loads stay synchronous here.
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
        // Cancel the ViewModel scope so collectors/IO loads never leak into
        // subsequent tests' uncaught-exception detectors.
        androidx.lifecycle.ViewModelStore().apply {
            put("probe", viewModel)
            clear()
        }
        Dispatchers.resetMain()
    }

    private fun loadedLines(): List<com.arclune.domain.model.LyricsLine> {
        val state = viewModel.lyricsUiState.value
        assertThat(state).isInstanceOf(LyricsUiState.Loaded::class.java)
        return (state as LyricsUiState.Loaded).lines
    }

    @Test
    fun maikhana_firstLoad_showsLoaded() {
        fakePlayback.updateState(PlaybackState(currentSong = maikhana, isPlaying = true))

        val lines = loadedLines()
        assertThat(lines.first().text).isEqualTo("Oh Jaana Oh Jaana tu chalta firta Maikhana")
    }

    @Test
    fun maikhana_leaveAndReenter_recoversLoaded() {
        fakePlayback.updateState(PlaybackState(currentSong = maikhana, isPlaying = true))
        loadedLines()

        // Leave Player (queue transition clears the song).
        fakePlayback.updateState(PlaybackState(currentSong = null, isPlaying = false))
        assertThat(viewModel.lyricsUiState.value).isEqualTo(LyricsUiState.Empty)

        // Re-enter: same song must recover without Error.
        fakePlayback.updateState(PlaybackState(currentSong = maikhana, isPlaying = true))
        loadedLines()
        assertThat(viewModel.lyricsUiState.value is LyricsUiState.Error).isFalse()
    }

    @Test
    fun maikhana_switchAwayAndBack_showsLoaded() {
        fakePlayback.updateState(PlaybackState(currentSong = maikhana, isPlaying = true))
        loadedLines()

        fakePlayback.updateState(PlaybackState(currentSong = other, isPlaying = true))
        // Lyric-less song: resolving (Loading, IO hop) or resolved (Empty) —
        // never lyrics, never a spurious Error.
        val interim = viewModel.lyricsUiState.value
        assertThat(interim is LyricsUiState.Loaded).isFalse()
        assertThat(interim is LyricsUiState.Error).isFalse()

        fakePlayback.updateState(PlaybackState(currentSong = maikhana, isPlaying = true))
        loadedLines()
    }

    @Test
    fun maikhana_pauseResumeSeek_preserveContent() {
        fakePlayback.updateState(PlaybackState(currentSong = maikhana, isPlaying = true))
        val before = loadedLines()

        // Pause/resume/seek only move position; content must survive all three.
        fakePlayback.updateState(PlaybackState(currentSong = maikhana, isPlaying = false, currentPositionMs = 19000L))
        fakePlayback.updateState(PlaybackState(currentSong = maikhana, isPlaying = true, currentPositionMs = 19000L))
        var state = viewModel.lyricsUiState.value as LyricsUiState.Loaded
        assertThat(state.lines).isEqualTo(before)
        assertThat(state.activeIndex).isEqualTo(0)

        fakePlayback.updateState(PlaybackState(currentSong = maikhana, isPlaying = true, currentPositionMs = 60000L))
        val after = loadedLines()
        assertThat(after).isEqualTo(before)
        // Position advanced past the second line: active index follows.
        state = viewModel.lyricsUiState.value as LyricsUiState.Loaded
        assertThat(state.activeIndex).isEqualTo(1)
    }

    @Test
    fun rapidTrackChanges_convergeOnLatestTrack() {
        val m = maikhana
        val o = other
        fakePlayback.updateState(PlaybackState(currentSong = m, isPlaying = true))
        fakePlayback.updateState(PlaybackState(currentSong = o, isPlaying = true))
        fakePlayback.updateState(PlaybackState(currentSong = m, isPlaying = true))

        loadedLines()
        assertThat(viewModel.lyricsUiState.value is LyricsUiState.Error).isFalse()
    }
}

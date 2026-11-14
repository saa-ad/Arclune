package com.arclune.ui.player

import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.domain.model.LyricsLine
import com.arclune.domain.model.LyricsState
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
 * Physically observed defect (device playtest): tapping "Reload lyrics" while
 * the network sweep misses replaced VISIBLE sidecar lyrics with
 * "No lyrics available" — a failed refresh wiped the panel even though local
 * lyrics still existed. The ViewModel must re-serve local content instead.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RefreshFallbackViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val dummyUri: Uri = Mockito.mock(Uri::class.java)

    private lateinit var fakePlayback: FakePlaybackController
    private lateinit var fakeRepo: FakeLyricsRepo
    private lateinit var viewModel: MainPlayerViewModel

    private fun song() = Song(
        id = MediaId("refresh-fallback-1"),
        title = "Fallback Song",
        artist = "Singer",
        album = "",
        durationMs = 190000L,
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

    private class FakeLyricsRepo(var localLines: List<LyricsLine> = emptyList()) : LyricsRepository {
        var refreshResult: LyricsState = LyricsState.Unavailable

        override suspend fun getLyrics(song: Song): List<LyricsLine> = localLines
        override suspend fun getLyricsOffsetMs(songId: String) = 0L
        override suspend fun setLyricsOffsetMs(songId: String, offsetMs: Long) {}
        override suspend fun forceRefreshLyrics(
            trackId: String,
            title: String,
            artist: String,
            durationMs: Long,
            filePath: String?,
            provider: String?
        ): LyricsState = refreshResult

        override suspend fun forceRefreshLyrics(song: Song): LyricsState = refreshResult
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
        fakeRepo = FakeLyricsRepo()
        val musicRepo = emptyMusicRepo()
        viewModel = MainPlayerViewModel(
            playbackController = fakePlayback,
            queueManager = QueueManager(),
            getLyricsUseCase = GetLyricsUseCase(fakeRepo),
            visualizerController = fakeVisualizer(),
            persistStreamedSongUseCase = fakePersistStreamedSongUseCase(musicRepo),
            songDownloadHelper = fakeSongDownloadHelper(),
            toggleFavoriteUseCase = ToggleFavoriteUseCase(musicRepo),
            observeIsFavoriteUseCase = ObserveIsFavoriteUseCase(musicRepo),
            settingsRepository = fakeSettings(),
            lyricsRepository = fakeRepo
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

    @Test
    fun failedRefresh_reServesExistingLocalLyrics() {
        fakePlayback.updateState(PlaybackState(currentSong = song(), isPlaying = true))
        fakeRepo.localLines = listOf(
            LyricsLine(timestampMs = 10_000L, text = "Existing local lyric line"),
            LyricsLine(timestampMs = 20_000L, text = "Second local line")
        )
        fakeRepo.refreshResult = LyricsState.Unavailable

        viewModel.refreshLyrics(song())

        val state = viewModel.lyricsUiState.value
        assertThat(state).isInstanceOf(LyricsUiState.Loaded::class.java)
        assertThat((state as LyricsUiState.Loaded).lines.first().text)
            .isEqualTo("Existing local lyric line")
    }

    @Test
    fun failedRefresh_withNoLocalLyrics_showsEmpty() {
        fakePlayback.updateState(PlaybackState(currentSong = song(), isPlaying = true))
        fakeRepo.localLines = emptyList()
        fakeRepo.refreshResult = LyricsState.Unavailable

        viewModel.refreshLyrics(song())

        assertThat(viewModel.lyricsUiState.value).isEqualTo(LyricsUiState.Empty)
    }

    @Test
    fun successfulRefresh_stillPublishesFreshResult() {
        fakePlayback.updateState(PlaybackState(currentSong = song(), isPlaying = true))
        fakeRepo.localLines = listOf(LyricsLine(timestampMs = 10_000L, text = "Old local line"))
        fakeRepo.refreshResult = LyricsState.Plain("Fresh network plain lyrics")

        viewModel.refreshLyrics(song())

        val state = viewModel.lyricsUiState.value
        assertThat(state).isInstanceOf(LyricsUiState.Loaded::class.java)
        assertThat((state as LyricsUiState.Loaded).lines.first().text)
            .isEqualTo("Fresh network plain lyrics")
    }
}

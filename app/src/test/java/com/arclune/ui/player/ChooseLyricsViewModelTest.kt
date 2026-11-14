package com.arclune.ui.player

import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.domain.model.LyricsLine
import com.arclune.domain.model.LyricsSourceOption
import com.arclune.domain.model.LyricsState
import com.arclune.domain.model.PlaybackState
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.model.SyncedLine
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
 * ViewModel-level Choose-lyrics tests: the existing dropdown path
 * (MainPlayerViewModel.chooseLyricsProvider) publishes the chosen provider's
 * lines into [LyricsUiState] without disturbing reload/offset semantics.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ChooseLyricsViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val dummyUri: Uri = Mockito.mock(Uri::class.java)

    private lateinit var fakePlayback: FakePlaybackController
    private lateinit var viewModel: MainPlayerViewModel

    private fun song() = Song(
        id = MediaId("choose-vm-1"),
        title = "Choose Song",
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

    private class FakeLyricsRepo : LyricsRepository {
        val options = MutableStateFlow(
            listOf(
                LyricsSourceOption("lrclib", "LRCLIB", isSynced = true, isWordSynced = false),
                LyricsSourceOption("qq", "QQ Music", isSynced = true, isWordSynced = false)
            )
        )
        val activeId = MutableStateFlow<String?>(null)
        var chosenId: String? = null

        override val lyricsOptions: Flow<List<LyricsSourceOption>> = options
        override val activeLyricsProviderId: Flow<String?> = activeId

        override suspend fun getLyrics(song: Song): List<LyricsLine> = emptyList()
        override suspend fun getLyricsOffsetMs(songId: String) = 0L
        override suspend fun setLyricsOffsetMs(songId: String, offsetMs: Long) {}

        override suspend fun chooseLyricsProvider(
            trackId: String,
            title: String,
            artist: String,
            durationMs: Long,
            providerId: String,
            provider: String?
        ): LyricsState {
            chosenId = providerId
            activeId.value = providerId
            return LyricsState.Synced(
                listOf(SyncedLine(12000L, "Chosen provider line"))
            )
        }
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

    private lateinit var fakeRepo: FakeLyricsRepo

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
    fun chooseLyrics_publishesChosenLinesAndActiveSource() {
        fakePlayback.updateState(PlaybackState(currentSong = song(), isPlaying = true))
        viewModel.chooseLyricsProvider("qq")

        assertThat(fakeRepo.chosenId).isEqualTo("qq")
        val state = viewModel.lyricsUiState.value
        assertThat(state).isInstanceOf(LyricsUiState.Loaded::class.java)
        assertThat((state as LyricsUiState.Loaded).lines.first().text)
            .isEqualTo("Chosen provider line")
        assertThat(viewModel.activeLyricsProviderId.value).isEqualTo("qq")
    }

    @Test
    fun `chooseLyrics exposes only validated options from repository`() {
        val options = viewModel.lyricsOptions.value
        assertThat(options.map { it.providerId }).containsExactly("lrclib", "qq")
        assertThat(options.map { it.displayName }).containsExactly("LRCLIB", "QQ Music")
    }
}

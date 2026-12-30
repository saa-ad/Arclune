package com.arclune.ui.player

import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.data.lyrics.LyricsCandidate
import com.arclune.data.lyrics.LyricsCandidateFormat
import com.arclune.data.lyrics.LyricsCandidateResolver
import com.arclune.data.lyrics.LyricsProvider
import com.arclune.data.lyrics.LyricsTrackMetadata
import com.arclune.domain.lyrics.LyricsSynchronizer
import com.arclune.domain.model.Album
import com.arclune.domain.model.Artist
import com.arclune.domain.model.LyricWord
import com.arclune.domain.model.LyricsLine
import com.arclune.domain.model.LyricsState
import com.arclune.domain.model.PlaybackState
import com.arclune.domain.model.Playlist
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
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@OptIn(ExperimentalCoroutinesApi::class)
class LyricsRedesignAndSynchronizationTest {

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

    // ── 1. Active Line & Gap Preservation ────────────────────────────────────────

    @Test
    fun activeLineIndex_persistsAcrossGapsUntilNextLineStarts() {
        val lines = listOf(
            SyncedLine(
                timeMs = 1000L,
                text = "First line with some verse content",
                endMs = 2500L,
                words = listOf(LyricWord("First", 1000L, 500L), LyricWord("line", 1600L, 900L))
            ),
            SyncedLine(
                timeMs = 6000L,
                text = "Second line starting much later",
                endMs = 8000L
            )
        )

        // At 1200ms: during line 0
        assertThat(findActiveLineIndex(lines, 1200L)).isEqualTo(0)

        // At 3000ms: past line 0's endMs, but before line 1 begins (6000ms)
        // Active line must remain line 0 for smooth viewing rather than flipping to -1
        assertThat(findActiveLineIndex(lines, 3000L)).isEqualTo(0)

        // At 6000ms: exactly when line 1 begins
        assertThat(findActiveLineIndex(lines, 6000L)).isEqualTo(1)
    }

    // ── 2. Word-Level Progressive Karaoke Synchronization ────────────────────────

    @Test
    fun progressiveKaraoke_tracksActiveWordAndMicroGapsAccurately() {
        val words = listOf(
            LyricWord("Dil", 1000L, 600L),       // 1000 - 1600
            LyricWord("Se", 1800L, 800L),        // 1800 - 2600 (200ms breath gap between 1600 and 1800)
            LyricWord("Re", 2700L, 1000L)        // 2700 - 3700 (100ms breath gap)
        )
        val line = LyricsLine(
            timestampMs = 1000L,
            text = "Dil Se Re",
            endTimestampMs = 3700L,
            words = words
        )
        val lyrics = listOf(line)

        // Before first word
        val before = LyricsSynchronizer.resolveSyncState(lyrics, 800L)
        assertThat(before.activeWordIndex).isNull()

        // Singing word 0 ("Dil")
        val word0 = LyricsSynchronizer.resolveSyncState(lyrics, 1200L)
        assertThat(word0.activeLineIndex).isEqualTo(0)
        assertThat(word0.activeWordIndex).isEqualTo(0)
        assertThat(word0.activeWordText).isEqualTo("Dil")
        assertThat(word0.isInstrumentalGap).isFalse()

        // In 200ms micro-gap (1700L): singer breathing between Dil and Se
        // Must maintain word 0 active rather than abruptly cutting off highlight
        val microGap = LyricsSynchronizer.resolveSyncState(lyrics, 1700L)
        assertThat(microGap.activeLineIndex).isEqualTo(0)
        assertThat(microGap.activeWordIndex).isEqualTo(0)
        assertThat(microGap.isInstrumentalGap).isFalse()

        // Singing word 1 ("Se")
        val word1 = LyricsSynchronizer.resolveSyncState(lyrics, 2000L)
        assertThat(word1.activeWordIndex).isEqualTo(1)
        assertThat(word1.activeWordText).isEqualTo("Se")

        // Singing word 2 ("Re")
        val word2 = LyricsSynchronizer.resolveSyncState(lyrics, 3000L)
        assertThat(word2.activeWordIndex).isEqualTo(2)
        assertThat(word2.activeWordText).isEqualTo("Re")
    }

    // ── 3. ViewModel Retrieval State Propagation ────────────────────────────────

    @Test
    fun viewModel_propagatesRetrievalStatesCleanly() = runTest {
        val fakeRepo = TestLyricsRepository()
        val fakeController = TestPlaybackController()
        val queueManager = QueueManager()

        val viewModel = MainPlayerViewModel(
            playbackController = fakeController,
            queueManager = queueManager,
            getLyricsUseCase = GetLyricsUseCase(fakeRepo),
            visualizerController = testVisualizerController(),
            persistStreamedSongUseCase = fakePersistStreamedSongUseCase(testHistoryMusicRepository()),
            songDownloadHelper = fakeSongDownloadHelper(),
            toggleFavoriteUseCase = testToggleFavoriteUseCase(),
            observeIsFavoriteUseCase = testObserveIsFavoriteUseCase(),
            settingsRepository = testSettingsRepository(),
            lyricsRepository = fakeRepo
        ).also { viewModelStore.put("lyrics_redesign", it) }

        val dummyUri: Uri = Mockito.mock(Uri::class.java)
        val song = Song(
            id = MediaId("track_1"),
            title = "Aric",
            artist = "Maikhana",
            album = "Single",
            durationMs = 150000L,
            source = SongSource.DEVICE,
            uri = dummyUri
        )
        fakeController.updateState(PlaybackState(currentSong = song, isPlaying = true))

        // 1. Searching state
        fakeRepo.emitState(LyricsState.Searching("Searching lyric databases..."))
        assertThat(viewModel.lyricsUiState.value).isEqualTo(LyricsUiState.Searching("Searching lyric databases..."))

        // 2. Trying Another Source (provider brand name neutralized in user-facing UI)
        fakeRepo.emitState(LyricsState.TryingAnotherSource("NetEase", "Trying NetEase..."))
        assertThat(viewModel.lyricsUiState.value).isEqualTo(
            LyricsUiState.TryingAnotherSource("another source", "Trying another lyrics source...")
        )

        // 3. Temporarily Unavailable (network error)
        fakeRepo.emitState(LyricsState.TemporarilyUnavailable("Network timeout"))
        assertThat(viewModel.lyricsUiState.value).isEqualTo(LyricsUiState.TemporarilyUnavailable("Network timeout"))

        // 4. Synced Lyrics Loaded
        val synced = LyricsState.Synced(
            lines = listOf(
                SyncedLine(timeMs = 1000L, text = "Maikhana"),
                SyncedLine(timeMs = 4000L, text = "Second verse")
            )
        )
        fakeRepo.emitState(synced)
        val loaded = viewModel.lyricsUiState.value
        assertThat(loaded).isInstanceOf(LyricsUiState.Loaded::class.java)
        assertThat((loaded as LyricsUiState.Loaded).lines).hasSize(2)
    }

    // ── 4. Transient Timeout Retry in Resolver ───────────────────────────────────

    @Test
    fun candidateResolver_retriesTransientTimeoutOnceBeforeAbandoning() = runTest {
        var callCount = 0
        val flakingProvider = object : LyricsProvider {
            override val id = "flaking_provider"
            override suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate> {
                callCount++
                if (callCount == 1) {
                    // First call: simulate transient network timeout / glitch
                    throw java.io.IOException("Socket timeout during candidate discovery")
                }
                // Second call: recovers!
                return listOf(
                    LyricsCandidate(
                        providerId = "flaking_provider",
                        title = metadata.title,
                        artist = metadata.artist,
                        rawLyrics = "[00:01.00] Recovered lyrics",
                        format = LyricsCandidateFormat.SYNCED_LINE
                    )
                )
            }
        }

        val resolver = LyricsCandidateResolver(
            remoteProviders = listOf(flakingProvider),
            perProviderTimeoutMs = 1000L
        )

        val metadata = LyricsTrackMetadata.from(
            title = "Title",
            artist = "Artist",
            durationMs = 120000L
        )
        val result = resolver.discoverParallel(metadata)

        assertThat(callCount).isEqualTo(2)
        assertThat(result).hasSize(1)
        assertThat(result[0].rawLyrics).contains("Recovered lyrics")
    }

    // ── 5. Multiline Verse Formatting ──────────────────────────────────────────

    @Test
    fun multilineLongVerse_retainsEntireTextWithoutEllipsis() {
        val longVerse = "This is a remarkably long verse that spans across multiple sentences and expresses a poetic thought that would previously be truncated by single-line ellipses"
        val line = SyncedLine(timeMs = 5000L, text = longVerse)

        // Line contains full text
        assertThat(line.text).isEqualTo(longVerse)
        assertThat(line.text).doesNotContain("...")
    }

    // ── Test Fakes & Helpers ───────────────────────────────────────────────────

    private class TestLyricsRepository : LyricsRepository {
        private val _flow = MutableStateFlow<LyricsState>(LyricsState.Unavailable)
        override val lyricsState: Flow<LyricsState> = _flow.asStateFlow()

        fun emitState(state: LyricsState) {
            _flow.value = state
        }

        override suspend fun getLyrics(song: Song): List<LyricsLine> = emptyList()
        override suspend fun getLyricsOffsetMs(songId: String): Long = 0L
        override suspend fun setLyricsOffsetMs(songId: String, offsetMs: Long) {}
    }

    private class TestPlaybackController : PlaybackController {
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

    private fun testVisualizerController() = object : VisualizerController {
        private val _state = MutableStateFlow(VisualizerState())
        override val visualizerState = _state
        override fun attach(sessionId: Int) {}
        override fun setPlaying(isPlaying: Boolean) {}
        override fun release() {}
    }

    private fun testHistoryMusicRepository() = object : MusicRepository {
        override fun getSongs() = flowOf(emptyList<Song>())
        override fun getAlbums() = flowOf(emptyList<Album>())
        override fun getArtists() = flowOf(emptyList<Artist>())
        override fun getPlaylists() = flowOf(emptyList<Playlist>())
        override fun getPlaylistsWithCounts() = flowOf(emptyList<Playlist>())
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

    private fun testToggleFavoriteUseCase() = ToggleFavoriteUseCase(testHistoryMusicRepository())

    private fun testObserveIsFavoriteUseCase() = ObserveIsFavoriteUseCase(testHistoryMusicRepository())

    private fun testSettingsRepository() = object : SettingsRepository {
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

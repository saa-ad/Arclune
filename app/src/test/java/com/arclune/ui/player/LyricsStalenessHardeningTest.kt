package com.arclune.ui.player

import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.data.db.LyricsEntity
import com.arclune.data.sources.SavedProviderTrackDataSource
import com.arclune.domain.model.LyricsLine
import com.arclune.domain.model.PlaybackState
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.repository.DownloadRepository
import com.arclune.domain.repository.LyricsRepository
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.repository.SettingsRepository
import com.arclune.domain.usecase.EnqueueDownloadUseCase
import com.arclune.domain.usecase.GetLyricsUseCase
import com.arclune.domain.usecase.ObserveDownloadsUseCase
import com.arclune.domain.usecase.ObserveIsFavoriteUseCase
import com.arclune.domain.usecase.PersistStreamedSongUseCase
import com.arclune.domain.usecase.ToggleFavoriteUseCase
import com.arclune.domain.visualizer.VisualizerController
import com.arclune.domain.visualizer.VisualizerState
import com.arclune.playback.PlaybackController
import com.arclune.playback.queue.QueueManager
import com.arclune.ui.downloads.SongDownloadHelper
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
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.mockito.kotlin.any
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner

/**
 * Phase 1.4 follow-up coverage for the ViewModel staleness guards.
 *
 * Worktree-only (like the provider-identity tests): it constructs
 * [MainPlayerViewModel] through its current signature, which is itself
 * still-uncommitted owner work. Proves a late offset load for track A can
 * never overwrite track B, and the publish guard follows live identity.
 */
@RunWith(RobolectricTestRunner::class)
@OptIn(ExperimentalCoroutinesApi::class)
class LyricsStalenessHardeningTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val dummyUri: Uri = Mockito.mock(Uri::class.java)

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class FakePlayback : PlaybackController {
        private val state = MutableStateFlow(PlaybackState())
        override val playbackState: StateFlow<PlaybackState> = state.asStateFlow()
        fun playSong(song: Song) {
            state.value = PlaybackState(currentSong = song, isPlaying = true)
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

    private class FakeVisualizer : VisualizerController {
        private val state = MutableStateFlow(VisualizerState())
        override val visualizerState: StateFlow<VisualizerState> = state.asStateFlow()
        override fun attach(sessionId: Int) {}
        override fun setPlaying(isPlaying: Boolean) {}
        override fun release() {}
    }

    private class FakeSettings : SettingsRepository {
        private val dark = MutableStateFlow(true)
        private val modeIndex = MutableStateFlow(0)
        private val sensitivity = MutableStateFlow(1f)
        override val isDarkTheme: Flow<Boolean> = dark
        override val visualizerModeIndex: Flow<Int> = modeIndex
        override val visualizerSensitivity: Flow<Float> = sensitivity
        override suspend fun setDarkTheme(isDark: Boolean) {}
        override suspend fun setVisualizerModeIndex(index: Int) {}
        override suspend fun setVisualizerSensitivity(sensitivity: Float) {}
    }

    private class ScriptedLyricsRepo(
        val offsetByKey: suspend (String) -> Long = { 0L }
    ) : LyricsRepository {
        val persisted = mutableListOf<Pair<String, Long>>()
        override suspend fun getLyrics(song: Song): List<LyricsLine> = emptyList()
        override suspend fun getLyricsOffsetMs(songId: String): Long = offsetByKey(songId)
        override suspend fun setLyricsOffsetMs(songId: String, offsetMs: Long) {
            persisted += songId to offsetMs
        }
    }

    private fun playerSong(id: String, title: String) = Song(
        id = MediaId(id),
        title = title,
        artist = "Singer",
        album = "",
        durationMs = 180000L,
        source = SongSource.DEVICE,
        uri = dummyUri
    )

    private fun playerViewModel(
        playback: FakePlayback,
        lyricsRepo: LyricsRepository
    ): MainPlayerViewModel {
        val musicRepo = Mockito.mock(MusicRepository::class.java)
        whenever(musicRepo.observeIsFavorite(any())).thenReturn(flowOf(false))
        val downloadRepo = Mockito.mock(DownloadRepository::class.java)
        whenever(downloadRepo.observeDownloads()).thenReturn(flowOf(emptyList()))
        return MainPlayerViewModel(
            playbackController = playback,
            queueManager = QueueManager(),
            getLyricsUseCase = GetLyricsUseCase(lyricsRepo),
            visualizerController = FakeVisualizer(),
            persistStreamedSongUseCase = PersistStreamedSongUseCase(
                Mockito.mock(SavedProviderTrackDataSource::class.java),
                musicRepo
            ),
            toggleFavoriteUseCase = ToggleFavoriteUseCase(musicRepo),
            observeIsFavoriteUseCase = ObserveIsFavoriteUseCase(musicRepo),
            settingsRepository = FakeSettings(),
            songDownloadHelper = SongDownloadHelper(
                ObserveDownloadsUseCase(downloadRepo),
                EnqueueDownloadUseCase(downloadRepo)
            ),
            lyricsRepository = lyricsRepo
        )
    }

    @Test
    fun lateOffsetLoad_neverOverwritesNewTrack() {
        val playback = FakePlayback()
        val gateA = CompletableDeferred<Long>()
        val scripted = ScriptedLyricsRepo(
            offsetByKey = { key ->
                if (key == LyricsEntity.getDeterministicId("", "Song A", "Singer")) {
                    gateA.await()
                } else {
                    0L
                }
            }
        )
        val viewModel = playerViewModel(playback, scripted)
        val store = androidx.lifecycle.ViewModelStore().apply {
            put("vm", viewModel)
        }

        playback.playSong(playerSong("track-A", "Song A"))
        // A suspends in its offset load; B loads immediately.
        playback.playSong(playerSong("track-B", "Song B"))
        assertThat(viewModel.syncOffsetMs.value).isEqualTo(0L)

        // A's late offset must be dropped, not applied over B.
        gateA.complete(30L)
        assertThat(viewModel.syncOffsetMs.value).isEqualTo(0L)

        store.clear()
    }

    @Test
    fun isCurrentSong_matchesLivePlaybackIdentity() {
        val playback = FakePlayback()
        val viewModel = playerViewModel(playback, ScriptedLyricsRepo())
        val store = androidx.lifecycle.ViewModelStore().apply { put("vm", viewModel) }

        assertThat(viewModel.isCurrentSong(null)).isTrue()
        playback.playSong(playerSong("track-A", "Song A"))
        assertThat(viewModel.isCurrentSong("track-A")).isTrue()
        assertThat(viewModel.isCurrentSong("track-B")).isFalse()
        playback.playSong(playerSong("track-B", "Song B"))
        assertThat(viewModel.isCurrentSong("track-A")).isFalse()
        assertThat(viewModel.isCurrentSong("track-B")).isTrue()

        store.clear()
    }
}

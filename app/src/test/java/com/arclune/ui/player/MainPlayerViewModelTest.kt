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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito
import com.arclune.domain.model.SongSource
import com.arclune.domain.visualizer.VisualizerController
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


class MainPlayerViewModelTest {

    @OptIn(ExperimentalCoroutinesApi::class)
    private val testDispatcher = UnconfinedTestDispatcher()

    private lateinit var fakePlaybackController: FakePlaybackController
    private lateinit var queueManager: QueueManager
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
        viewModel = MainPlayerViewModel(
            playbackController = fakePlaybackController,
            queueManager = queueManager,
            getLyricsUseCase = fakeLyricsUseCase(),
            visualizerController = fakeVisualizerController()
        )
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @After
    fun tearDown() {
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

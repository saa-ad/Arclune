package com.arclune.domain.usecase

import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.domain.model.PlaybackState
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.playback.PlaybackController
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito

class PlaySongUseCaseTest {

    private val dummyUri: Uri = Mockito.mock(Uri::class.java)

    private class FakePlaybackController : PlaybackController {
        override val playbackState: StateFlow<PlaybackState> = MutableStateFlow(PlaybackState())
        var lastPlayedSong: Song? = null
        var lastPlayedQueue: List<Song> = emptyList()
        var lastStartIndex: Int = -1

        override suspend fun play(song: Song) {
            lastPlayedSong = song
        }

        override suspend fun playQueue(songs: List<Song>, startIndex: Int) {
            lastPlayedQueue = songs
            lastStartIndex = startIndex
        }

        override fun pause() {}
        override fun resume() {}
        override fun seekTo(positionMs: Long) {}
        override fun skipNext() {}
        override fun skipPrevious() {}
        override fun toggleShuffle() {}
        override fun cycleRepeatMode() {}
    }

    private lateinit var fakePlaybackController: FakePlaybackController
    private lateinit var playSongUseCase: PlaySongUseCase

    private fun createSong(id: String, title: String): Song {
        return Song(
            id = MediaId(id),
            title = title,
            artist = "Artist",
            album = "Album",
            durationMs = 180000L,
            source = SongSource.DEVICE,
            uri = dummyUri
        )
    }

    @Before
    fun setUp() {
        fakePlaybackController = FakePlaybackController()
        playSongUseCase = PlaySongUseCase(fakePlaybackController)
    }

    @Test
    fun invoke_withSongOnly_callsPlay() = runTest {
        val song = createSong("1", "Aura")
        playSongUseCase(song)

        assertThat(fakePlaybackController.lastPlayedSong).isEqualTo(song)
    }

    @Test
    fun invoke_withQueue_callsPlayQueueWithCorrectIndex() = runTest {
        val song1 = createSong("1", "Aura")
        val song2 = createSong("2", "Glue")
        val song3 = createSong("3", "Opal")
        val queue = listOf(song1, song2, song3)

        playSongUseCase(song2, queue)

        assertThat(fakePlaybackController.lastPlayedQueue).containsExactly(song1, song2, song3).inOrder()
        assertThat(fakePlaybackController.lastStartIndex).isEqualTo(1)
    }

    @Test
    fun invoke_withSongNotInQueue_playsSongDirectlyWithoutDefaultingToZero() = runTest {
        val song1 = createSong("1", "Aura")
        val song2 = createSong("2", "Glue")
        val foreignSong = createSong("99", "Unlisted")
        val queue = listOf(song1, song2)

        playSongUseCase(foreignSong, queue)

        assertThat(fakePlaybackController.lastPlayedSong).isEqualTo(foreignSong)
        assertThat(fakePlaybackController.lastStartIndex).isEqualTo(-1)
    }

    @Test
    fun invoke_withSongMatchedByProviderTrackId_usesMatchedIndex() = runTest {
        val song1 = createSong("1", "Aura").copy(providerTrackId = "yt_11111111")
        val song2 = createSong("2", "Glue").copy(providerTrackId = "yt_22222222")
        val queue = listOf(song1, song2)

        // Synthesized song with different MediaId but matching providerTrackId
        val clickedSong = createSong("diff_id", "Glue").copy(providerTrackId = "yt_22222222")

        playSongUseCase(clickedSong, queue)

        assertThat(fakePlaybackController.lastPlayedQueue).containsExactly(song1, song2).inOrder()
        assertThat(fakePlaybackController.lastStartIndex).isEqualTo(1)
    }
}

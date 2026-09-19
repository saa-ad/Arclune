package com.arclune.playback.mapper

import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.domain.model.PlaybackState
import com.arclune.domain.model.RepeatMode
import com.arclune.domain.model.ShuffleState
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.mockito.Mockito

class PlaybackStateMapperTest {

    private val dummyUri: Uri = Mockito.mock(Uri::class.java)

    private val sampleSong = Song(
        id = MediaId("song_1"),
        title = "Solaris",
        artist = "Photay",
        album = "Onism",
        durationMs = 200000L,
        source = SongSource.DEVICE,
        uri = dummyUri
    )

    @Test
    fun map_withNullPlayer_returnsCleanDefaultState() {
        val state = PlaybackStateMapper.map(player = null, currentSong = sampleSong)

        assertThat(state.currentSong?.title).isEqualTo("Solaris")
        assertThat(state.isPlaying).isFalse()
        assertThat(state.isBuffering).isFalse()
        assertThat(state.currentPositionMs).isEqualTo(0L)
        assertThat(state.repeatMode).isEqualTo(RepeatMode.OFF)
        assertThat(state.shuffleState).isEqualTo(ShuffleState.OFF)
        assertThat(state.progress).isEqualTo(0f)
    }

    @Test
    fun playbackState_progress_calculatesAccurately() {
        val state1 = PlaybackState(
            currentSong = sampleSong,
            currentPositionMs = 100000L,
            durationMs = 200000L
        )
        assertThat(state1.progress).isEqualTo(0.5f)

        val stateZeroDuration = PlaybackState(
            currentSong = sampleSong,
            currentPositionMs = 100000L,
            durationMs = 0L
        )
        assertThat(stateZeroDuration.progress).isEqualTo(0f)

        val stateOverflow = PlaybackState(
            currentSong = sampleSong,
            currentPositionMs = 300000L,
            durationMs = 200000L
        )
        assertThat(stateOverflow.progress).isEqualTo(1.0f)
    }
}

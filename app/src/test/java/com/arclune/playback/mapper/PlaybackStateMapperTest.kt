package com.arclune.playback.mapper

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.arclune.core.model.MediaId
import com.arclune.domain.model.PlaybackLifecycleState
import com.arclune.domain.model.PlaybackState
import com.arclune.domain.model.RepeatMode
import com.arclune.domain.model.ShuffleState
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.mockito.Mockito
import org.mockito.kotlin.whenever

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

    @Test
    fun map_distinguishesBufferingReadyAndPlayingStates() {
        val player = Mockito.mock(Player::class.java)
        val item = MediaItem.Builder().setMediaId("song_1").build()
        whenever(player.currentMediaItem).thenReturn(item)
        whenever(player.currentPosition).thenReturn(10_000L)
        whenever(player.duration).thenReturn(200_000L)
        whenever(player.repeatMode).thenReturn(Player.REPEAT_MODE_OFF)

        whenever(player.playbackState).thenReturn(Player.STATE_BUFFERING)
        whenever(player.isPlaying).thenReturn(false)
        val buffering = PlaybackStateMapper.map(player, sampleSong)
        assertThat(buffering.lifecycleState).isEqualTo(PlaybackLifecycleState.BUFFERING)
        assertThat(buffering.isBuffering).isTrue()
        assertThat(buffering.isLoading).isTrue()
        assertThat(buffering.isPlaying).isFalse()

        whenever(player.playbackState).thenReturn(Player.STATE_READY)
        whenever(player.isPlaying).thenReturn(false)
        val ready = PlaybackStateMapper.map(player, sampleSong)
        assertThat(ready.lifecycleState).isEqualTo(PlaybackLifecycleState.READY)
        assertThat(ready.isBuffering).isFalse()
        assertThat(ready.isLoading).isFalse()
        assertThat(ready.isPlaying).isFalse()

        whenever(player.isPlaying).thenReturn(true)
        val playing = PlaybackStateMapper.map(player, sampleSong)
        assertThat(playing.lifecycleState).isEqualTo(PlaybackLifecycleState.PLAYING)
        assertThat(playing.isLoading).isFalse()
        assertThat(playing.isPlaying).isTrue()
        assertThat(playing.confirmedMediaId).isEqualTo("song_1")
    }
}

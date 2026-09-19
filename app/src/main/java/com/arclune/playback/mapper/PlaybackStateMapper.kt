package com.arclune.playback.mapper

import androidx.media3.common.Player
import com.arclune.domain.model.PlaybackState
import com.arclune.domain.model.RepeatMode
import com.arclune.domain.model.ShuffleState
import com.arclune.domain.model.Song

object PlaybackStateMapper {

    fun map(
        player: Player?,
        currentSong: Song?
    ): PlaybackState {
        if (player == null) {
            return PlaybackState(currentSong = currentSong)
        }

        val isPlaying = player.isPlaying
        val isBuffering = player.playbackState == Player.STATE_BUFFERING
        val currentPosition = player.currentPosition.coerceAtLeast(0L)
        val duration = if (player.duration > 0) player.duration else (currentSong?.durationMs ?: 0L)

        val repeatMode = when (player.repeatMode) {
            Player.REPEAT_MODE_ALL -> RepeatMode.REPEAT_ALL
            Player.REPEAT_MODE_ONE -> RepeatMode.REPEAT_ONE
            else -> RepeatMode.OFF
        }

        val shuffleState = if (player.shuffleModeEnabled) ShuffleState.ON else ShuffleState.OFF
        val audioSessionId = try {
            (player as? androidx.media3.exoplayer.ExoPlayer)?.audioSessionId ?: 0
        } catch (_: Exception) {
            0
        }

        return PlaybackState(
            currentSong = currentSong,
            isPlaying = isPlaying,
            currentPositionMs = currentPosition,
            durationMs = duration,
            repeatMode = repeatMode,
            shuffleState = shuffleState,
            isBuffering = isBuffering,
            audioSessionId = if (audioSessionId != android.media.AudioManager.ERROR) audioSessionId else 0
        )
    }
}

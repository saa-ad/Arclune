package com.arclune.playback.mapper

import androidx.media3.common.Player
import com.arclune.domain.model.PlaybackLifecycleState
import com.arclune.domain.model.PlaybackState
import com.arclune.domain.model.RepeatMode
import com.arclune.domain.model.ShuffleState
import com.arclune.domain.model.Song

object PlaybackStateMapper {

    fun map(
        player: Player?,
        currentSong: Song?,
        shuffleEnabledOverride: Boolean? = null
    ): PlaybackState {
        if (player == null) {
            return PlaybackState(currentSong = currentSong)
        }

        val isPlaying = player.isPlaying
        val isBuffering = player.playbackState == Player.STATE_BUFFERING
        val currentPosition = player.currentPosition.coerceAtLeast(0L)
        val duration = if (player.duration > 0) player.duration else (currentSong?.durationMs ?: 0L)
        val confirmedMediaId = player.currentMediaItem?.mediaId

        val repeatMode = when (player.repeatMode) {
            Player.REPEAT_MODE_ALL -> RepeatMode.REPEAT_ALL
            Player.REPEAT_MODE_ONE -> RepeatMode.REPEAT_ONE
            else -> RepeatMode.OFF
        }

        val isShuffle = shuffleEnabledOverride ?: player.shuffleModeEnabled
        val shuffleState = if (isShuffle) ShuffleState.ON else ShuffleState.OFF

        val lifecycleState = when {
            currentSong == null && confirmedMediaId == null -> PlaybackLifecycleState.IDLE
            isBuffering -> PlaybackLifecycleState.BUFFERING
            isPlaying -> PlaybackLifecycleState.PLAYING
            player.playbackState == Player.STATE_READY || player.playbackState == Player.STATE_ENDED -> PlaybackLifecycleState.READY
            currentSong != null -> PlaybackLifecycleState.PREPARING
            else -> PlaybackLifecycleState.IDLE
        }

        return PlaybackState(
            currentSong = currentSong,
            isPlaying = isPlaying,
            currentPositionMs = currentPosition,
            durationMs = duration,
            repeatMode = repeatMode,
            shuffleState = shuffleState,
            isBuffering = isBuffering,
            audioSessionId = 0,
            lifecycleState = lifecycleState,
            pendingSong = if (lifecycleState == PlaybackLifecycleState.PREPARING) currentSong else null,
            confirmedMediaId = confirmedMediaId,
            activePlayerSong = currentSong.takeIf { confirmedMediaId != null },
            isPlayerCurrentlyPlaying = isPlaying
        )
    }
}

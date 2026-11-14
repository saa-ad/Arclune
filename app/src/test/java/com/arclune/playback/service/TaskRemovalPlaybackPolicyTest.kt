package com.arclune.playback.service

import androidx.media3.common.Player
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.mockito.Mockito
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

/**
 * Recents-dismiss regression tests (Part 3).
 *
 * [TaskRemovalPlaybackPolicy] is the entire body of
 * `ArclunePlaybackService.onTaskRemoved` — the framework invokes that
 * callback only when the app task is explicitly removed from Recents
 * (never for Home/app-switch/lock), so these tests pin the exact
 * lifecycle path: active playback pauses, position/queue preserved by
 * the `pause()` contract, and idle players stop the service instead.
 */
class TaskRemovalPlaybackPolicyTest {

    private fun player(
        playWhenReady: Boolean,
        mediaItemCount: Int
    ): Player {
        val player = Mockito.mock(Player::class.java)
        whenever(player.playWhenReady).thenReturn(playWhenReady)
        whenever(player.mediaItemCount).thenReturn(mediaItemCount)
        return player
    }

    @Test
    fun activePlayback_pausesAndKeepsService() {
        val player = player(playWhenReady = true, mediaItemCount = 3)

        val action = TaskRemovalPlaybackPolicy.onTaskRemoved(player)

        assertThat(action).isEqualTo(TaskRemovalAction.Paused)
        // The one lightweight state operation: pause preserves position and
        // queue by player contract. Nothing destructive may happen here.
        verify(player).pause()
        verify(player, never()).stop()
        verify(player, never()).release()
        verify(player, never()).clearMediaItems()
        verify(player, never()).seekToDefaultPosition()
    }

    @Test
    fun pausedPlayer_stopsServiceInstead() {
        val player = player(playWhenReady = false, mediaItemCount = 3)

        val action = TaskRemovalPlaybackPolicy.onTaskRemoved(player)

        assertThat(action).isEqualTo(TaskRemovalAction.StopService)
        verify(player, never()).pause()
    }

    @Test
    fun emptyQueue_stopsServiceInstead() {
        val player = player(playWhenReady = true, mediaItemCount = 0)

        val action = TaskRemovalPlaybackPolicy.onTaskRemoved(player)

        assertThat(action).isEqualTo(TaskRemovalAction.StopService)
        verify(player, never()).pause()
    }

    @Test
    fun nullPlayer_stopsServiceWithoutCrashing() {
        assertThat(TaskRemovalPlaybackPolicy.onTaskRemoved(null))
            .isEqualTo(TaskRemovalAction.StopService)
    }
}

package com.arclune.playback

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * In-process singleton that bridges the ExoPlayer audio session ID from
 * [ArclunePlaybackService] (which owns the real ExoPlayer) to
 * [PlaybackControllerImpl] (which only holds a MediaController client).
 *
 * MediaController does NOT forward onAudioSessionIdChanged across the IPC
 * boundary, so this broadcaster is the authoritative source for the session ID
 * within the same process.
 *
 * The service writes here whenever ExoPlayer reports a new audio session;
 * the controller subscribes and mirrors the value into PlaybackState.
 */
@Singleton
class AudioSessionBroadcaster @Inject constructor() {

    private val _audioSessionId = MutableStateFlow(0)
    val audioSessionId: StateFlow<Int> = _audioSessionId.asStateFlow()

    /** Called by [ArclunePlaybackService] when ExoPlayer reports a new audio session ID. */
    fun onSessionId(sessionId: Int) {
        val sanitized = if (sessionId != android.media.AudioManager.ERROR) sessionId else 0
        _audioSessionId.value = sanitized
    }
}

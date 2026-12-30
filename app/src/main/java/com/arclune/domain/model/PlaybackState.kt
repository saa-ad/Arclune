package com.arclune.domain.model

/**
 * Authoritative playback lifecycle stages exposed by [PlaybackController].
 *
 * Loading states ([RESOLVING], [PREPARING], [BUFFERING]) are represented explicitly
 * so UI surfaces never infer loading from `isPlaying == false`.
 */
enum class PlaybackLifecycleState {
    IDLE,
    RESOLVING,
    PREPARING,
    BUFFERING,
    READY,
    PLAYING,
    FAILED
}

/**
 * Sanitized failure classifications suitable for UI state handling and retry logic.
 */
enum class PlaybackFailureCategory {
    UNAVAILABLE_SOURCE,
    UNSUPPORTED_OR_PREVIEW_ONLY,
    RESOLVER_ERROR,
    CONTROLLER_UNAVAILABLE,
    PLAYER_ERROR
}

/**
 * User-safe error descriptor attached to [PlaybackState] when [PlaybackLifecycleState.FAILED]
 * is reached for an active request. Never contains raw exceptions, stack traces, or credentials.
 */
data class PlaybackError(
    val category: PlaybackFailureCategory,
    val userMessage: String,
    val failedSong: Song? = null,
    val retryable: Boolean = true,
    val requestId: Long = 0L
)

private fun defaultLifecycleState(
    currentSong: Song?,
    isPlaying: Boolean,
    isBuffering: Boolean
): PlaybackLifecycleState = when {
    currentSong == null && !isPlaying && !isBuffering -> PlaybackLifecycleState.IDLE
    isBuffering -> PlaybackLifecycleState.BUFFERING
    isPlaying -> PlaybackLifecycleState.PLAYING
    currentSong != null -> PlaybackLifecycleState.READY
    else -> PlaybackLifecycleState.IDLE
}

private fun defaultPendingSong(
    currentSong: Song?,
    lifecycleState: PlaybackLifecycleState
): Song? = when (lifecycleState) {
    PlaybackLifecycleState.RESOLVING,
    PlaybackLifecycleState.PREPARING -> currentSong
    else -> null
}

data class PlaybackState(
    val currentSong: Song? = null,
    val isPlaying: Boolean = false,
    val currentPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val shuffleState: ShuffleState = ShuffleState.OFF,
    val isBuffering: Boolean = false,
    val audioSessionId: Int = 0,
    val lifecycleState: PlaybackLifecycleState = defaultLifecycleState(currentSong, isPlaying, isBuffering),
    val pendingSong: Song? = defaultPendingSong(currentSong, lifecycleState),
    val confirmedMediaId: String? = null,
    val activePlayerSong: Song? = null,
    val isPlayerCurrentlyPlaying: Boolean = false,
    val activeRequestId: Long = 0L,
    val error: PlaybackError? = null,
    val playbackContext: PlaybackContext = PlaybackContext.None
) {
    val progress: Float
        get() = if (durationMs > 0) (currentPositionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

    val isLoading: Boolean
        get() = lifecycleState == PlaybackLifecycleState.RESOLVING ||
            lifecycleState == PlaybackLifecycleState.PREPARING ||
            lifecycleState == PlaybackLifecycleState.BUFFERING

    val isFailed: Boolean
        get() = lifecycleState == PlaybackLifecycleState.FAILED && error != null
}

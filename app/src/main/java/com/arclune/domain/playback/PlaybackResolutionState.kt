package com.arclune.domain.playback

import com.arclune.domain.model.Song

/**
 * Seven-state non-blocking lifecycle for Search-to-Full-Playback resolution.
 */
sealed interface PlaybackResolutionState {
    val target: RecordingIdentity?

    /** Idle or queued awaiting resolution dispatch. */
    data class Waiting(
        override val target: RecordingIdentity? = null
    ) : PlaybackResolutionState

    /** Actively searching configured playback providers concurrently. */
    data class Searching(
        override val target: RecordingIdentity,
        val checkedProviders: Int = 0,
        val totalProviders: Int = 0
    ) : PlaybackResolutionState

    /** Evaluating collected candidates against [RecordingIdentityMatcher]. */
    data class MatchingCandidate(
        override val target: RecordingIdentity,
        val candidateCount: Int
    ) : PlaybackResolutionState

    /** Verified full recording located; ready for explicit user play confirmation. */
    data class FullVersionFound(
        override val target: RecordingIdentity,
        val resolvedSong: Song,
        val confidence: Double
    ) : PlaybackResolutionState

    /** Full playback has been handed off to the existing playback controller. */
    data class PlaybackReady(
        override val target: RecordingIdentity,
        val resolvedSong: Song
    ) : PlaybackResolutionState

    /** Transient provider/network failure allowing user retry without re-querying clean misses. */
    data class Retry(
        override val target: RecordingIdentity,
        val message: String,
        val failedProviderCount: Int = 0
    ) : PlaybackResolutionState

    /** All eligible configured providers checked; no verified studio match found. */
    data class NotFound(
        override val target: RecordingIdentity,
        val providersChecked: Int,
        val previewAvailable: Boolean = false
    ) : PlaybackResolutionState
}

sealed interface PlaybackResolutionOutcome {
    data class Resolved(val song: Song, val confidence: Double) : PlaybackResolutionOutcome
    data class FailedRetryable(val reason: String, val failedProviders: Set<String>) : PlaybackResolutionOutcome
    data class NotFound(val providersChecked: Int) : PlaybackResolutionOutcome
}

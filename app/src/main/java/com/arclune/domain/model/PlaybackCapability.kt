package com.arclune.domain.model

/**
 * Capability check for a discovery item's playback availability.
 * Mirrors the [DownloadCapability] pattern.
 */
sealed interface PlaybackCapability {
    /**
     * No authorized playback available.
     */
    data object NotPlayable : PlaybackCapability

    /**
     * Only a preview (e.g., 30-second iTunes preview) is available.
     * The [previewUrl] points to the authorized preview media.
     */
    data class PreviewOnly(
        val previewUrl: String
    ) : PlaybackCapability

    /**
     * Full authorized playback stream is available.
     * The [streamUrl] points to the authorized full-track media.
     */
    data class FullPlayback(
        val streamUrl: String
    ) : PlaybackCapability
}
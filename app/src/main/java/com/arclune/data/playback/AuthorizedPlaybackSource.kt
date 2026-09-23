package com.arclune.data.playback

import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.PlaybackCapability

/**
 * Determines the authorized playback capability for a [DiscoveryItem].
 * Mirrors [AuthorizedDownloadSource] pattern.
 */
interface AuthorizedPlaybackSource {
    suspend fun getCapability(item: DiscoveryItem): PlaybackCapability
}
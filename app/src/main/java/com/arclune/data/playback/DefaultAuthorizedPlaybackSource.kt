package com.arclune.data.playback

import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.PlaybackCapability
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Composite [AuthorizedPlaybackSource] that chains demo, iTunes, and provider sources.
 * Priority: Demo (full playback) > Provider (full playback if available) > iTunes (preview only) > NotPlayable
 */
@Singleton
class DefaultAuthorizedPlaybackSource @Inject constructor(
    private val demoSource: DemoAuthorizedPlaybackSource,
    private val itunesSource: ItunesAuthorizedPlaybackSource,
    private val providerSource: ProviderPlaybackSource
) : AuthorizedPlaybackSource {
    override suspend fun getCapability(item: DiscoveryItem): PlaybackCapability {
        // Check demo first (authorized full playback for test content)
        val demoCapability = demoSource.getCapability(item)
        if (demoCapability is PlaybackCapability.FullPlayback) {
            return demoCapability
        }

        // Check provider sources (Jamendo, etc.) for full playback
        val providerCapability = providerSource.getCapability(item)
        if (providerCapability is PlaybackCapability.FullPlayback) {
            return providerCapability
        }

        // Fall back to iTunes (preview only)
        return itunesSource.getCapability(item)
    }
}
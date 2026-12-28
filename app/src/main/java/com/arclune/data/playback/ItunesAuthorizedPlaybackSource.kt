package com.arclune.data.playback

import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.provider.ProviderFormatter
import javax.inject.Inject
import javax.inject.Singleton

/**
 * iTunes Search API provides only 30-second authorized previews via [DiscoveryItem.previewUrl].
 * No authorized full-track streaming URL is exposed by the API.
 *
 * This source returns [PlaybackCapability.PreviewOnly] when a previewUrl is present,
 * otherwise [PlaybackCapability.NotPlayable].
 */
@Singleton
class ItunesAuthorizedPlaybackSource @Inject constructor() : AuthorizedPlaybackSource {
    override suspend fun getCapability(item: DiscoveryItem): PlaybackCapability {
        if (ProviderFormatter.canonicalProviderId(item.provider) != "itunes") {
            return PlaybackCapability.NotPlayable
        }
        return if (item.previewUrl != null) {
            PlaybackCapability.PreviewOnly(item.previewUrl!!)
        } else {
            PlaybackCapability.NotPlayable
        }
    }
}
package com.arclune.data.playback

import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.PlaybackCapability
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
        if (!item.provider.equals("itunes", ignoreCase = true)) {
            return PlaybackCapability.NotPlayable
        }
        return if (item.previewUrl != null) {
            PlaybackCapability.PreviewOnly(item.previewUrl!!)
        } else {
            PlaybackCapability.NotPlayable
        }
    }
}
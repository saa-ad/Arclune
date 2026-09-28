package com.arclune.data.playback

import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderTrack
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Adapter that resolves playback capability via [MusicProvider] implementations.
 * Delegates to the provider that matches the item's provider ID.
 */
@Singleton
class ProviderPlaybackSource @Inject constructor(
    private val providers: List<@JvmSuppressWildcards MusicProvider>
) : AuthorizedPlaybackSource {

    override suspend fun getCapability(item: DiscoveryItem): PlaybackCapability {
        val provider = providers.find { it.providerId == item.provider }
        if (provider == null) {
            return PlaybackCapability.NotPlayable
        }

        // Fast path: if streamUri or streamUrl already in extra, return FullPlayback directly
        val immediateStream = item.extra["streamUri"] ?: item.extra["streamUrl"] ?: item.extra["audioUrl"]
        if (!immediateStream.isNullOrBlank()) {
            return PlaybackCapability.FullPlayback(immediateStream)
        }

        // Try to get the track from the provider to resolve full capability
        val trackResult = provider.getTrack(item.providerItemId)
        return when (trackResult) {
            is com.arclune.core.common.Result.Success -> {
                trackResult.data?.let { track ->
                    provider.getPlaybackCapability(track)
                } ?: PlaybackCapability.NotPlayable
            }
            is com.arclune.core.common.Result.Error -> PlaybackCapability.NotPlayable
            else -> PlaybackCapability.NotPlayable
        }
    }
}
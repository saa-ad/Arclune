package com.arclune.data.download

import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderTrack
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Adapter that resolves download capability via [MusicProvider] implementations.
 * Delegates to the provider that matches the item's provider ID.
 */
@Singleton
class ProviderDownloadSource @Inject constructor(
    private val providers: List<@JvmSuppressWildcards MusicProvider>
) : AuthorizedDownloadSource {

    override suspend fun getCapability(item: DiscoveryItem): DownloadCapability {
        val provider = providers.find { it.providerId == item.provider }
        if (provider == null) {
            return DownloadCapability.NotDownloadable
        }

        // Try to get the track from the provider to resolve full capability
        val trackResult = provider.getTrack(item.providerItemId)
        return when (trackResult) {
            is com.arclune.core.common.Result.Success -> {
                trackResult.data?.let { track ->
                    provider.getDownloadCapability(track)
                } ?: DownloadCapability.NotDownloadable
            }
            is com.arclune.core.common.Result.Error -> DownloadCapability.NotDownloadable
            else -> DownloadCapability.NotDownloadable
        }
    }
}
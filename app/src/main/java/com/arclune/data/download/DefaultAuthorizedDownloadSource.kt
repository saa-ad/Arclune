package com.arclune.data.download

import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.DownloadCapability
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DefaultAuthorizedDownloadSource @Inject constructor(
    private val demoSource: DemoAuthorizedDownloadSource,
    private val providerSource: ProviderDownloadSource
) : DetailedAuthorizedDownloadSource {
    override suspend fun getCapability(item: DiscoveryItem): DownloadCapability =
        resolveCapabilityWithDetails(item).capability

    override suspend fun resolveCapabilityWithDetails(
        item: DiscoveryItem,
        onStatusUpdate: ((String) -> Unit)?
    ): DownloadCapabilityResolution {
        // Check demo first (authorized test content)
        val demoCapability = demoSource.getCapability(item)
        if (demoCapability is DownloadCapability.Downloadable) {
            return DownloadCapabilityResolution(capability = demoCapability)
        }

        // Check provider sources (with authorized multi-provider fallback when unavailable)
        return providerSource.resolveCapabilityWithDetails(item, onStatusUpdate)
    }
}

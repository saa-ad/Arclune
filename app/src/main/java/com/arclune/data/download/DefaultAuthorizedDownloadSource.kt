package com.arclune.data.download

import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.DownloadCapability
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DefaultAuthorizedDownloadSource @Inject constructor(
    private val demoSource: DemoAuthorizedDownloadSource,
    private val providerSource: ProviderDownloadSource
) : AuthorizedDownloadSource {
    override suspend fun getCapability(item: DiscoveryItem): DownloadCapability {
        // Check demo first (authorized test content)
        val demoCapability = demoSource.getCapability(item)
        if (demoCapability is DownloadCapability.Downloadable) {
            return demoCapability
        }

        // Check provider sources (Jamendo, etc.) for authorized downloads
        return providerSource.getCapability(item)
    }
}

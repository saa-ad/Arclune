package com.arclune.data.download

import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.DownloadCapability
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DefaultAuthorizedDownloadSource @Inject constructor(
    private val demoSource: DemoAuthorizedDownloadSource
) : AuthorizedDownloadSource {
    override suspend fun getCapability(item: DiscoveryItem): DownloadCapability {
        // Check demo first (authorized test content)
        val demoCapability = demoSource.getCapability(item)
        if (demoCapability is DownloadCapability.Downloadable) {
            return demoCapability
        }
        // All other providers (including iTunes) are not downloadable in Phase 9
        // Do NOT treat previewUrl as downloadable
        return DownloadCapability.NotDownloadable
    }
}

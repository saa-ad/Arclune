package com.arclune.data.download

import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.DownloadCapability
import javax.inject.Inject
import javax.inject.Singleton

/**
 * iTunes Search API does NOT expose authorized full-track downloads.
 * previewUrl is a 30s preview and must not be treated as downloadable.
 * This source always returns NotDownloadable for iTunes items.
 *
 * A separate Demo source handles authorized test downloads.
 */
@Singleton
class ItunesAuthorizedDownloadSource @Inject constructor() : AuthorizedDownloadSource {
    override suspend fun getCapability(item: DiscoveryItem): DownloadCapability {
        // Explicitly never downloadable via iTunes in Phase 9
        return DownloadCapability.NotDownloadable
    }
}

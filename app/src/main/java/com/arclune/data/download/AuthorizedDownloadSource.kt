package com.arclune.data.download

import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.DownloadCapability

/**
 * Determines whether a [DiscoveryItem] is legitimately downloadable.
 * iTunes previewUrl is NOT considered an authorized full download.
 */
interface AuthorizedDownloadSource {
    suspend fun getCapability(item: DiscoveryItem): DownloadCapability
}

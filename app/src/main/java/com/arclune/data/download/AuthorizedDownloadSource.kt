package com.arclune.data.download

import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.DownloadCapability

/**
 * Rich result of resolving a download capability, preserving optional provenance
 * and user-facing fallback explanation without changing [DownloadCapability].
 */
data class DownloadCapabilityResolution(
    val capability: DownloadCapability,
    val userMessage: String? = null,
    val searchedAlternates: Boolean = false,
    val fallbackSourceProvider: String? = null,
    val fallbackSourceTrackId: String? = null,
    val matchConfidence: Double? = null,
    val isrcMatched: Boolean = false
)

/**
 * Determines whether a [DiscoveryItem] is legitimately downloadable.
 * iTunes previewUrl is NOT considered an authorized full download.
 */
interface AuthorizedDownloadSource {
    suspend fun getCapability(item: DiscoveryItem): DownloadCapability
}

/**
 * Optional extension of [AuthorizedDownloadSource] that returns rich fallback
 * provenance and user-facing failure details alongside [DownloadCapability].
 * Kept as a sub-interface so existing [AuthorizedDownloadSource] fakes and mocks
 * only need to implement/stub [getCapability].
 */
interface DetailedAuthorizedDownloadSource : AuthorizedDownloadSource {
    suspend fun resolveCapabilityWithDetails(
        item: DiscoveryItem,
        onStatusUpdate: ((String) -> Unit)? = null
    ): DownloadCapabilityResolution
}

package com.arclune.domain.search

import com.arclune.domain.model.DiscoveryItem
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Normalized representation of a [DiscoveryItem] for relevance scoring and deduplication.
 * Preserves the original [DiscoveryItem] untouched for UI rendering and playback routing.
 */
data class NormalizedSearchResult(
    val originalItem: DiscoveryItem,
    val normalizedTitle: String,
    val titleTokens: List<String>,
    val normalizedArtist: String,
    val artistTokens: List<String>,
    val normalizedAlbum: String,
    val albumTokens: List<String>,
    val durationMs: Long,
    val provider: String,
    val providerItemId: String
)

/**
 * Normalizes [DiscoveryItem] instances for provider-neutral scoring and deduplication.
 */
@Singleton
class SearchResultNormalizer @Inject constructor(
    private val queryNormalizer: SearchQueryNormalizer
) {

    fun normalize(item: DiscoveryItem): NormalizedSearchResult {
        val normTitle = SearchQueryNormalizer.normalizeString(item.title)
        val titleTokens = SearchQueryNormalizer.tokenize(normTitle)

        val normArtist = SearchQueryNormalizer.normalizeString(item.artist)
        val artistTokens = SearchQueryNormalizer.tokenize(normArtist)

        val normAlbum = SearchQueryNormalizer.normalizeString(item.album)
        val albumTokens = SearchQueryNormalizer.tokenize(normAlbum)

        return NormalizedSearchResult(
            originalItem = item,
            normalizedTitle = normTitle,
            titleTokens = titleTokens,
            normalizedArtist = normArtist,
            artistTokens = artistTokens,
            normalizedAlbum = normAlbum,
            albumTokens = albumTokens,
            durationMs = com.arclune.core.util.TimeUtils.normalizeDurationMs(item.durationMs),
            provider = item.provider,
            providerItemId = item.providerItemId
        )
    }
}

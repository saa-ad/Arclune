package com.arclune.domain.search

import com.arclune.core.util.TimeUtils
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.provider.ProviderTrack
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

/**
 * Deduplicates search results across providers based on stable identity and fuzzy metadata matching.
 * Performs Cross-Provider Metadata Enrichment (e.g. iTunes high-quality metadata + JioSaavn full audio).
 *
 * Rules:
 * 1. Provider + providerItemId identity collapses duplicates from the same provider.
 * 2. Normalized Title + Normalized Artist + Similar Duration collapses duplicate recordings across providers.
 * 3. Best Audio Track is identified (Priority: JioSaavn -> Jamendo -> others).
 * 4. Best Metadata Track is identified (Priority: iTunes -> JioSaavn -> others).
 * 5. Merged track inherits playback identity (providerId, providerTrackId, streamUri, capabilities)
 *    strictly from Best Audio, and rich metadata (title, artist, album, artworkUrl) from Best Metadata.
 * 6. Merging preserves alternate provider identities in [DiscoveryItem.extra] ("alternateProviders")
 *    so provider filters never lose results.
 */
@Singleton
class SearchDeduplicator @Inject constructor() {

    fun deduplicate(results: List<NormalizedSearchResult>): List<NormalizedSearchResult> {
        if (results.size <= 1) return results

        val deduplicated = mutableListOf<NormalizedSearchResult>()

        for (candidate in results) {
            val existingIndex = deduplicated.indexOfFirst { existing ->
                isDuplicate(existing, candidate)
            }

            if (existingIndex < 0) {
                deduplicated.add(candidate)
            } else {
                // Merge duplicate into best item
                val existing = deduplicated[existingIndex]
                val merged = mergeItems(existing, candidate)
                deduplicated[existingIndex] = merged
            }
        }

        return deduplicated
    }

    private fun isDuplicate(a: NormalizedSearchResult, b: NormalizedSearchResult): Boolean {
        // 1. Direct provider + item ID match
        if (a.provider.equals(b.provider, ignoreCase = true) && a.providerItemId == b.providerItemId) {
            return true
        }

        // 2. Cleaned and normalized title and artist must match
        val titleA = normalizedCleanTitle(a.originalItem.title)
        val titleB = normalizedCleanTitle(b.originalItem.title)
        if (titleA.isBlank() || titleB.isBlank() || titleA != titleB) {
            return false
        }

        val artistA = normalizedCleanArtist(a.originalItem.artist)
        val artistB = normalizedCleanArtist(b.originalItem.artist)
        val artistsMatch = when {
            artistA == artistB -> true
            artistA.isBlank() || artistB.isBlank() -> true
            artistA == "unknown artist" || artistB == "unknown artist" -> true
            else -> false
        }
        if (!artistsMatch) return false

        // 3. Duration check if both durations are known (> 0)
        val durA = TimeUtils.normalizeDurationMs(a.durationMs)
        val durB = TimeUtils.normalizeDurationMs(b.durationMs)
        if (durA > 0 && durB > 0) {
            val diff = abs(durA - durB)
            if (diff > DURATION_TOLERANCE_MS) {
                return false
            }
        }

        return true
    }

    private fun mergeItems(existing: NormalizedSearchResult, incoming: NormalizedSearchResult): NormalizedSearchResult {
        val bestAudio = if (audioPriority(incoming.provider) < audioPriority(existing.provider)) {
            incoming
        } else {
            existing
        }

        val bestMetadata = when {
            metadataPriority(incoming.provider) < metadataPriority(existing.provider) -> incoming
            metadataPriority(existing.provider) < metadataPriority(incoming.provider) -> existing
            completenessScore(incoming.originalItem) > completenessScore(existing.originalItem) -> incoming
            else -> existing
        }

        val audioItem = bestAudio.originalItem
        val metadataItem = bestMetadata.originalItem

        // Collect all distinct provider IDs
        val existingProviders = extractProviders(existing.originalItem)
        val incomingProviders = extractProviders(incoming.originalItem)
        val allProviders = (existingProviders + incomingProviders).distinct()

        val mergedExtra = audioItem.extra.toMutableMap().apply {
            put("alternateProviders", allProviders.joinToString(","))
            // Carry over secondary resourceUrl or detailUrl if missing in audioItem
            metadataItem.extra.forEach { (k, v) ->
                putIfAbsent(k, v)
            }
            // STRICTLY preserve audio track playback stream capabilities
            audioItem.extra["streamUri"]?.let { put("streamUri", it) }
            audioItem.extra["streamUrl"]?.let { put("streamUrl", it) }
            audioItem.extra["audioUrl"]?.let { put("audioUrl", it) }
            audioItem.extra["capabilities"]?.let { put("capabilities", it) }
        }

        val mergedItem = DiscoveryItem(
            provider = audioItem.provider,
            providerItemId = audioItem.providerItemId,
            title = metadataItem.title.ifBlank { audioItem.title },
            artist = metadataItem.artist.ifBlank { audioItem.artist },
            album = metadataItem.album ?: audioItem.album,
            artworkUrl = metadataItem.artworkUrl ?: audioItem.artworkUrl,
            durationMs = if (audioItem.durationMs > 0) audioItem.durationMs else metadataItem.durationMs,
            previewUrl = audioItem.previewUrl ?: metadataItem.previewUrl,
            licenseUrl = audioItem.licenseUrl ?: metadataItem.licenseUrl,
            extra = mergedExtra
        )

        return bestAudio.copy(originalItem = mergedItem)
    }

    fun mergeProviderTracks(audioTrack: ProviderTrack, metadataTrack: ProviderTrack): ProviderTrack {
        return audioTrack.copy(
            title = metadataTrack.title.ifBlank { audioTrack.title },
            artist = metadataTrack.artist.ifBlank { audioTrack.artist },
            album = metadataTrack.album ?: audioTrack.album,
            artworkUrl = metadataTrack.artworkUrl ?: audioTrack.artworkUrl
        )
    }

    private fun completenessScore(item: DiscoveryItem): Int {
        var score = 0
        if (!item.previewUrl.isNullOrBlank()) score += 4
        if (!item.artworkUrl.isNullOrBlank()) score += 2
        if (item.durationMs > 0) score += 1
        return score
    }

    private fun extractProviders(item: DiscoveryItem): List<String> {
        val alternates = item.extra["alternateProviders"]
            ?.split(",")
            ?.map { it.trim() }
            ?.filter { it.isNotBlank() }
            ?: emptyList()
        return listOf(item.provider) + alternates
    }

    private fun audioPriority(provider: String): Int {
        return when (provider.lowercase()) {
            "jiosaavn" -> 1
            "jamendo" -> 2
            "mp3pm" -> 3
            "ccmixter", "openverse", "musopen" -> 4
            "itunes" -> 10
            "internet_archive", "archiveorg", "archive" -> 11
            else -> 5
        }
    }

    private fun metadataPriority(provider: String): Int {
        return when (provider.lowercase()) {
            "itunes" -> 1
            "jiosaavn" -> 2
            "jamendo" -> 3
            else -> 4
        }
    }

    companion object {
        private const val DURATION_TOLERANCE_MS = 20000L

        private val TITLE_CLEANUP_REGEX = Regex(
            """(?i)\s*[\(\[\{]\s*(?:official\s*(?:audio|video|music\s*video|lyric\s*video|visualizer|hd|4k)?|lyric\s*video|lyrics|audio|music\s*video|video|visualizer|remastered|remaster|hd|4k|hq|extended|radio\s*edit|live)\s*[\)\]\}]"""
        )

        fun normalizedCleanTitle(rawTitle: String?): String {
            if (rawTitle.isNullOrBlank()) return ""
            val stripped = rawTitle.replace(TITLE_CLEANUP_REGEX, "").trim()
            return SearchQueryNormalizer.normalizeString(stripped)
        }

        fun normalizedCleanArtist(rawArtist: String?): String {
            if (rawArtist.isNullOrBlank()) return ""
            val stripped = rawArtist.replace(TITLE_CLEANUP_REGEX, "").trim()
            return SearchQueryNormalizer.normalizeString(stripped)
        }
    }
}

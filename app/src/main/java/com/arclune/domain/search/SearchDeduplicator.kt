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

        // Pairwise comparison is O(n²), but the per-pair work must stay O(1).
        // Cleaning (parenthetical stripping + Unicode normalization + regex) is
        // computed ONCE per item here; previously it re-ran up to 4× per pair,
        // which dominated search latency (~225ms for 250 results on desktop JVM).
        // Comparison semantics are unchanged: the same pure functions produce
        // the same keys, and merged items refresh their cached keys.
        val deduplicated = ArrayList<NormalizedSearchResult>(results.size)
        val cleanTitles = ArrayList<String>(results.size)
        val cleanArtists = ArrayList<String>(results.size)

        for (candidate in results) {
            val candidateTitle = normalizedCleanTitle(candidate.originalItem.title)
            val candidateArtist = normalizedCleanArtist(candidate.originalItem.artist)

            var existingIndex = -1
            for (i in deduplicated.indices) {
                if (isDuplicate(
                        existing = deduplicated[i],
                        existingTitle = cleanTitles[i],
                        existingArtist = cleanArtists[i],
                        candidate = candidate,
                        candidateTitle = candidateTitle,
                        candidateArtist = candidateArtist
                    )
                ) {
                    existingIndex = i
                    break
                }
            }

            if (existingIndex < 0) {
                deduplicated.add(candidate)
                cleanTitles.add(candidateTitle)
                cleanArtists.add(candidateArtist)
            } else {
                // Merge duplicate into best item
                val merged = mergeItems(deduplicated[existingIndex], candidate)
                deduplicated[existingIndex] = merged
                cleanTitles[existingIndex] = normalizedCleanTitle(merged.originalItem.title)
                cleanArtists[existingIndex] = normalizedCleanArtist(merged.originalItem.artist)
            }
        }

        return deduplicated
    }

    private fun isDuplicate(
        existing: NormalizedSearchResult,
        existingTitle: String,
        existingArtist: String,
        candidate: NormalizedSearchResult,
        candidateTitle: String,
        candidateArtist: String
    ): Boolean {
        // 1. Direct provider + item ID match
        if (existing.provider.equals(candidate.provider, ignoreCase = true) &&
            existing.providerItemId == candidate.providerItemId
        ) {
            return true
        }

        // 2. Cleaned and normalized title and artist must match
        val titleA = existingTitle
        val titleB = candidateTitle
        if (titleA.isBlank() || titleB.isBlank() || titleA != titleB) {
            return false
        }

        val artistA = existingArtist
        val artistB = candidateArtist
        val artistsMatch = when {
            artistA.isBlank() || artistB.isBlank() || artistA == "unknown artist" || artistB == "unknown artist" -> false
            artistA == artistB -> true
            isCollaborationMatch(artistA, artistB) -> true
            else -> false
        }
        if (!artistsMatch) return false

        // 3. Duration check if both durations are known (> 0)
        val durA = TimeUtils.normalizeDurationMs(existing.durationMs)
        val durB = TimeUtils.normalizeDurationMs(candidate.durationMs)
        if (durA > 0 && durB > 0) {
            val diff = abs(durA - durB)
            if (diff > DURATION_TOLERANCE_MS) {
                return false
            }
        }

        return true
    }

    private fun isCollaborationMatch(a: String, b: String): Boolean {
        val delimiters = Regex("[,&/]|\\b(?:feat|ft|featuring|and|with)\\b", RegexOption.IGNORE_CASE)
        val tokensA = a.split(delimiters).map { it.trim() }.filter { it.isNotBlank() }
        val tokensB = b.split(delimiters).map { it.trim() }.filter { it.isNotBlank() }
        if (tokensA.size <= 1 && tokensB.size <= 1) return false
        return tokensA.any { tA -> tokensB.any { tB -> tA.equals(tB, ignoreCase = true) } }
    }

    private fun audioCapabilityLevel(item: DiscoveryItem): Int {
        val hasStream = !(item.extra["streamUri"] ?: item.extra["streamUrl"] ?: item.extra["audioUrl"]).isNullOrBlank()
        val caps = item.extra["capabilities"]?.split(",")?.map { it.trim().uppercase() } ?: emptyList()
        val isNeteaseVip = item.provider.equals("netease", ignoreCase = true) &&
            item.extra["fee"] != null && item.extra["fee"] != "0"

        val hasFullStream = !isNeteaseVip && (hasStream || caps.contains("STREAM"))
        if (hasFullStream) return 2 // Full playback
        if (!item.previewUrl.isNullOrBlank() || !item.extra["itunesPreviewUrl"].isNullOrBlank()) return 1 // Preview only
        return 0 // No playable audio
    }

    private fun hasPlayableAudio(item: DiscoveryItem): Boolean =
        audioCapabilityLevel(item) > 0

    private fun mergeItems(existing: NormalizedSearchResult, incoming: NormalizedSearchResult): NormalizedSearchResult {
        val incomingAudioLevel = audioCapabilityLevel(incoming.originalItem)
        val existingAudioLevel = audioCapabilityLevel(existing.originalItem)

        val bestAudio = when {
            incomingAudioLevel > existingAudioLevel -> incoming
            existingAudioLevel > incomingAudioLevel -> existing
            audioPriority(incoming.provider) < audioPriority(existing.provider) -> incoming
            else -> existing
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
            // Retain iTunes preview URL for reference without overriding full stream behavior
            if (metadataItem.provider.equals("itunes", ignoreCase = true) && !metadataItem.previewUrl.isNullOrBlank()) {
                put("itunesPreviewUrl", metadataItem.previewUrl)
            } else if (existing.originalItem.provider.equals("itunes", ignoreCase = true) && !existing.originalItem.previewUrl.isNullOrBlank()) {
                put("itunesPreviewUrl", existing.originalItem.previewUrl)
            }
            // STRICTLY preserve audio track playback stream capabilities from either candidate
            (audioItem.extra["streamUri"] ?: metadataItem.extra["streamUri"])?.let { put("streamUri", it) }
            (audioItem.extra["streamUrl"] ?: metadataItem.extra["streamUrl"])?.let { put("streamUrl", it) }
            (audioItem.extra["audioUrl"] ?: metadataItem.extra["audioUrl"])?.let { put("audioUrl", it) }
            (audioItem.extra["capabilities"] ?: metadataItem.extra["capabilities"])?.let { put("capabilities", it) }
        }

        // Full-stream providers should never have their previewUrl populated by a 30s iTunes preview,
        // which misclassifies full-track items as preview-only in Discover and Player.
        // If best audio is preview tier (e.g. iTunes), ensure previewUrl is faithfully preserved.
        val effectivePreviewUrl = when {
            audioItem.provider.equals("itunes", ignoreCase = true) -> {
                audioItem.previewUrl
                    ?: (if (bestAudio == existing) incoming.originalItem.previewUrl else existing.originalItem.previewUrl)
            }
            audioCapabilityLevel(audioItem) == 1 -> {
                audioItem.previewUrl
                    ?: incoming.originalItem.previewUrl
                    ?: existing.originalItem.previewUrl
            }
            else -> {
                audioItem.previewUrl
            }
        }

        val mergedItem = DiscoveryItem(
            provider = audioItem.provider,
            providerItemId = audioItem.providerItemId,
            title = metadataItem.title.ifBlank { audioItem.title },
            artist = metadataItem.artist.ifBlank { audioItem.artist },
            album = metadataItem.album ?: audioItem.album,
            artworkUrl = metadataItem.artworkUrl ?: audioItem.artworkUrl,
            durationMs = if (audioItem.durationMs > 0) audioItem.durationMs else metadataItem.durationMs,
            previewUrl = effectivePreviewUrl,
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
            "audius" -> 2
            "jamendo" -> 3
            "mp3pm" -> 4
            "ccmixter", "openverse", "musopen" -> 5
            "netease", "163" -> 6
            "kugou" -> 7
            "internet_archive", "archiveorg", "archive" -> 8
            "itunes" -> 99
            else -> 9
        }
    }

    private fun metadataPriority(provider: String): Int {
        return when (provider.lowercase()) {
            "itunes" -> 1
            "jiosaavn" -> 2
            "audius" -> 3
            "jamendo" -> 4
            "netease", "163" -> 5
            "kugou" -> 6
            "internet_archive", "archiveorg", "archive" -> 7
            else -> 8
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

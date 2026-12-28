package com.arclune.domain.search

import com.arclune.core.util.TimeUtils
import com.arclune.domain.catalog.CatalogProvenanceExtras
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.provider.ProviderFormatter
import com.arclune.domain.provider.ProviderTrack
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

/**
 * Deduplicates search results across providers based on stable identity, ISRC,
 * variant compatibility, primary-artist matching, and duration proximity.
 * Performs Cross-Provider Metadata Enrichment while strictly preserving metadata provenance.
 */
@Singleton
class SearchDeduplicator @Inject constructor() {

    fun deduplicate(results: List<NormalizedSearchResult>): List<NormalizedSearchResult> {
        if (results.size <= 1) return results

        val deduplicated = ArrayList<NormalizedSearchResult>(results.size)
        val cleanTitles = ArrayList<String>(results.size)
        val cleanArtists = ArrayList<String>(results.size)
        val variants = ArrayList<RecordingVariantProfile>(results.size)
        val isrcs = ArrayList<String?>(results.size)

        for (candidate in results) {
            val candidateVariant = RecordingVariantClassifier.classify(
                rawTitle = candidate.originalItem.title,
                rawArtist = candidate.originalItem.artist,
                rawAlbum = candidate.originalItem.album
            )
            val (titleNoFeat, _) = RecordingVariantClassifier.extractTitleAndFeaturedArtists(
                candidate.originalItem.title
            )
            val candidateTitle = SearchQueryNormalizer.normalizeString(titleNoFeat)
                .ifBlank { candidateVariant.normalizedCleanedTitle }
                .ifBlank { normalizedCleanTitle(candidate.originalItem.title) }
            val candidateArtist = normalizedCleanArtist(candidate.originalItem.artist)
            val candidateIsrc = normalizeIsrc(
                candidate.originalItem.isrc ?: candidate.originalItem.extra["isrc"]
            )

            var existingIndex = -1
            for (i in deduplicated.indices) {
                if (isDuplicate(
                        existing = deduplicated[i],
                        existingTitle = cleanTitles[i],
                        existingArtist = cleanArtists[i],
                        existingVariant = variants[i],
                        existingIsrc = isrcs[i],
                        candidate = candidate,
                        candidateTitle = candidateTitle,
                        candidateArtist = candidateArtist,
                        candidateVariant = candidateVariant,
                        candidateIsrc = candidateIsrc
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
                variants.add(candidateVariant)
                isrcs.add(candidateIsrc)
            } else {
                val merged = mergeItems(deduplicated[existingIndex], candidate)
                deduplicated[existingIndex] = merged
                val mergedVariant = RecordingVariantClassifier.classify(
                    rawTitle = merged.originalItem.title,
                    rawArtist = merged.originalItem.artist,
                    rawAlbum = merged.originalItem.album
                )
                val (mergedNoFeat, _) = RecordingVariantClassifier.extractTitleAndFeaturedArtists(
                    merged.originalItem.title
                )
                cleanTitles[existingIndex] = SearchQueryNormalizer.normalizeString(mergedNoFeat)
                    .ifBlank { mergedVariant.normalizedCleanedTitle }
                    .ifBlank { normalizedCleanTitle(merged.originalItem.title) }
                cleanArtists[existingIndex] = normalizedCleanArtist(merged.originalItem.artist)
                variants[existingIndex] = mergedVariant
                isrcs[existingIndex] = normalizeIsrc(
                    merged.originalItem.isrc ?: merged.originalItem.extra["isrc"]
                )
            }
        }

        return deduplicated
    }

    private fun isDuplicate(
        existing: NormalizedSearchResult,
        existingTitle: String,
        existingArtist: String,
        existingVariant: RecordingVariantProfile,
        existingIsrc: String?,
        candidate: NormalizedSearchResult,
        candidateTitle: String,
        candidateArtist: String,
        candidateVariant: RecordingVariantProfile,
        candidateIsrc: String?
    ): Boolean {
        // 1. Direct canonical provider + item ID match
        if (ProviderFormatter.isSameProvider(existing.provider, candidate.provider) &&
            existing.providerItemId == candidate.providerItemId
        ) {
            return true
        }

        // 2. Variant compatibility: never collapse Remix/Live/Cover/Acoustic/Instrumental/Karaoke into Studio
        if (!RecordingVariantClassifier.areVariantsCompatible(existingVariant, candidateVariant)) {
            return false
        }

        // 3. Exact ISRC match (when both carry a valid normalized ISRC)
        if (existingIsrc != null && candidateIsrc != null) {
            return existingIsrc == candidateIsrc
        }

        // 4. Cleaned normalized title + artist (including primary-artist collaboration match)
        if (existingTitle.isBlank() || candidateTitle.isBlank() || existingTitle != candidateTitle) {
            return false
        }

        val artistsMatch = when {
            existingArtist.isBlank() || candidateArtist.isBlank() ||
                existingArtist == "unknown artist" || candidateArtist == "unknown artist" -> false
            existingArtist == candidateArtist -> true
            isCollaborationMatch(existing.originalItem.artist, candidate.originalItem.artist) -> true
            else -> false
        }
        if (!artistsMatch) return false

        // 5. Duration check if both durations are known (> 0)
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

    private fun isCollaborationMatch(rawA: String, rawB: String): Boolean {
        val creditsA = RecordingVariantClassifier.splitArtistCredits(rawA)
        val creditsB = RecordingVariantClassifier.splitArtistCredits(rawB)
        if (creditsA.isEmpty() || creditsB.isEmpty()) return false
        if (creditsA.size == 1 && creditsB.size == 1) return creditsA[0] == creditsB[0]
        // Primary artist must match; secondary featured credits alone must not merge covers/unrelated tracks.
        return creditsA[0] == creditsB[0]
    }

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
            metadataPriority(incoming.originalItem) < metadataPriority(existing.originalItem) -> incoming
            metadataPriority(existing.originalItem) < metadataPriority(incoming.originalItem) -> existing
            completenessScore(incoming.originalItem) > completenessScore(existing.originalItem) -> incoming
            else -> existing
        }

        val audioItem = bestAudio.originalItem
        val metadataItem = bestMetadata.originalItem
        val otherItem = if (audioItem === incoming.originalItem) existing.originalItem else incoming.originalItem
        val audioCanonical = ProviderFormatter.canonicalProviderId(audioItem.provider)
            .ifBlank { audioItem.provider.trim().lowercase() }
        val metadataCanonical = effectiveMetadataProvider(metadataItem)
        val otherCanonical = ProviderFormatter.canonicalProviderId(otherItem.provider)
            .ifBlank { otherItem.provider.trim().lowercase() }
        val sameCanonicalMetadata = audioCanonical.isNotEmpty() && audioCanonical == metadataCanonical
        val sameCanonicalOther = audioCanonical.isNotEmpty() && audioCanonical == otherCanonical

        // Collect all distinct providers preserving original raw labels (e.g. "audius,iTunes")
        val allProviders = (extractProviders(existing.originalItem) + extractProviders(incoming.originalItem))
            .filter { it.isNotBlank() }
            .distinctBy { ProviderFormatter.canonicalProviderId(it).ifBlank { it.trim().lowercase() } }

        fun MutableMap<String, String>.enrichExtraFrom(source: DiscoveryItem, sameProvider: Boolean) {
            if (sameProvider) {
                source.extra.forEach { (k, v) ->
                    putIfAbsent(k, v)
                }
                (this["streamUri"] ?: source.extra["streamUri"])?.let { put("streamUri", it) }
                (this["streamUrl"] ?: source.extra["streamUrl"])?.let { put("streamUrl", it) }
                (this["audioUrl"] ?: source.extra["audioUrl"])?.let { put("audioUrl", it) }
                (this["capabilities"] ?: source.extra["capabilities"])?.let { put("capabilities", it) }
            } else {
                source.extra.forEach { (k, v) ->
                    if (k in CROSS_PROVIDER_DESCRIPTIVE_EXTRA_KEYS) {
                        putIfAbsent(k, v)
                    }
                }
            }
        }

        fun sourceProviderOf(predicate: (DiscoveryItem) -> Boolean, vararg candidates: DiscoveryItem): String? {
            for (candidate in candidates) {
                if (predicate(candidate)) {
                    val pid = effectiveMetadataProvider(candidate)
                    if (pid.isNotBlank()) return pid
                }
            }
            return null
        }

        val resolvedTitleSource = metadataItem.extra[CatalogProvenanceExtras.SOURCE_TITLE_PROVIDER]
            ?.takeIf { it.isNotBlank() }
            ?: sourceProviderOf({ it.title.isNotBlank() }, metadataItem, audioItem, otherItem)
        val resolvedArtistSource = metadataItem.extra[CatalogProvenanceExtras.SOURCE_ARTIST_PROVIDER]
            ?.takeIf { it.isNotBlank() }
            ?: sourceProviderOf({ it.artist.isNotBlank() }, metadataItem, audioItem, otherItem)
        val resolvedAlbumSource = metadataItem.extra[CatalogProvenanceExtras.SOURCE_ALBUM_PROVIDER]
            ?.takeIf { it.isNotBlank() }
            ?: sourceProviderOf({ !it.album.isNullOrBlank() }, metadataItem, audioItem, otherItem)
        val resolvedArtworkSource = metadataItem.extra[CatalogProvenanceExtras.SOURCE_ARTWORK_PROVIDER]
            ?.takeIf { it.isNotBlank() }
            ?: sourceProviderOf({ !it.artworkUrl.isNullOrBlank() }, metadataItem, audioItem, otherItem)
        val resolvedDurationSource = sourceProviderOf({ it.durationMs > 0L }, audioItem, metadataItem, otherItem)

        val collectionIdHolder = listOf(metadataItem, otherItem, audioItem).firstOrNull { candidate ->
            !candidate.extra[CatalogProvenanceExtras.METADATA_ALBUM_ID].isNullOrBlank() ||
                !candidate.extra[CatalogProvenanceExtras.METADATA_ARTIST_ID].isNullOrBlank() ||
                !candidate.extra["album_id"].isNullOrBlank() ||
                !candidate.extra["albumId"].isNullOrBlank() ||
                !candidate.extra["artist_id"].isNullOrBlank() ||
                !candidate.extra["artistId"].isNullOrBlank()
        }
        val collectionIdsProvider = collectionIdHolder?.let { holder ->
            holder.extra[CatalogProvenanceExtras.COLLECTION_IDS_PROVIDER]
                ?.trim()?.takeIf { it.isNotBlank() }
                ?: effectiveMetadataProvider(holder)
        }
        val preservedMetaAlbumId = collectionIdHolder?.let {
            it.extra[CatalogProvenanceExtras.METADATA_ALBUM_ID]
                ?: it.extra["album_id"]
                ?: it.extra["albumId"]
        }?.trim()?.takeIf { it.isNotBlank() }
        val preservedMetaArtistId = collectionIdHolder?.let {
            it.extra[CatalogProvenanceExtras.METADATA_ARTIST_ID]
                ?: it.extra["artist_id"]
                ?: it.extra["artistId"]
        }?.trim()?.takeIf { it.isNotBlank() }

        val effectiveMetaTrackId = metadataItem.extra[CatalogProvenanceExtras.METADATA_TRACK_ID]
            ?.trim()?.takeIf { it.isNotBlank() }
            ?: metadataItem.providerItemId
        val mergedIsrc = normalizeIsrc(
            metadataItem.isrc ?: audioItem.isrc ?: otherItem.isrc
                ?: metadataItem.extra["isrc"] ?: audioItem.extra["isrc"] ?: otherItem.extra["isrc"]
        )

        val mergedExtra = audioItem.extra.toMutableMap().apply {
            put("alternateProviders", allProviders.joinToString(","))
            enrichExtraFrom(metadataItem, sameCanonicalMetadata)
            enrichExtraFrom(otherItem, sameCanonicalOther)

            put(CatalogProvenanceExtras.METADATA_PROVIDER, metadataCanonical)
            put(CatalogProvenanceExtras.METADATA_TRACK_ID, effectiveMetaTrackId)
            put(CatalogProvenanceExtras.PLAYBACK_PROVIDER, audioCanonical)
            put(CatalogProvenanceExtras.PLAYBACK_TRACK_ID, audioItem.providerItemId)
            collectionIdsProvider?.takeIf { it.isNotBlank() }?.let {
                put(CatalogProvenanceExtras.COLLECTION_IDS_PROVIDER, it)
            }
            preservedMetaAlbumId?.let { put(CatalogProvenanceExtras.METADATA_ALBUM_ID, it) }
            preservedMetaArtistId?.let { put(CatalogProvenanceExtras.METADATA_ARTIST_ID, it) }
            resolvedTitleSource?.let { put(CatalogProvenanceExtras.SOURCE_TITLE_PROVIDER, it) }
            resolvedArtistSource?.let { put(CatalogProvenanceExtras.SOURCE_ARTIST_PROVIDER, it) }
            resolvedAlbumSource?.let { put(CatalogProvenanceExtras.SOURCE_ALBUM_PROVIDER, it) }
            resolvedArtworkSource?.let { put(CatalogProvenanceExtras.SOURCE_ARTWORK_PROVIDER, it) }
            resolvedDurationSource?.let { put(CatalogProvenanceExtras.SOURCE_DURATION_PROVIDER, it) }
            mergedIsrc?.let { put("isrc", it) }

            if (audioCanonical != "itunes") {
                val itunesPreview = when {
                    metadataCanonical == "itunes" && !metadataItem.previewUrl.isNullOrBlank() -> metadataItem.previewUrl
                    !metadataItem.extra["itunesPreviewUrl"].isNullOrBlank() -> metadataItem.extra["itunesPreviewUrl"]
                    ProviderFormatter.canonicalProviderId(existing.originalItem.provider) == "itunes" ->
                        existing.originalItem.previewUrl
                    ProviderFormatter.canonicalProviderId(incoming.originalItem.provider) == "itunes" ->
                        incoming.originalItem.previewUrl
                    else -> null
                }
                if (!itunesPreview.isNullOrBlank()) {
                    put("itunesPreviewUrl", itunesPreview)
                }
            }
        }

        val effectivePreviewUrl = when {
            audioCanonical == "itunes" -> {
                audioItem.previewUrl
                    ?: incoming.originalItem.takeIf { ProviderFormatter.canonicalProviderId(it.provider) == "itunes" }?.previewUrl
                    ?: existing.originalItem.takeIf { ProviderFormatter.canonicalProviderId(it.provider) == "itunes" }?.previewUrl
            }
            sameCanonicalOther && audioCapabilityLevel(audioItem) == 1 -> {
                audioItem.previewUrl
                    ?: incoming.originalItem.previewUrl
                    ?: existing.originalItem.previewUrl
            }
            else -> audioItem.previewUrl
        }

        val mergedItem = DiscoveryItem(
            provider = audioItem.provider,
            providerItemId = audioItem.providerItemId,
            title = metadataItem.title.ifBlank { audioItem.title }.ifBlank { otherItem.title },
            artist = metadataItem.artist.ifBlank { audioItem.artist }.ifBlank { otherItem.artist },
            album = metadataItem.album ?: audioItem.album ?: otherItem.album,
            artworkUrl = metadataItem.artworkUrl ?: audioItem.artworkUrl ?: otherItem.artworkUrl,
            durationMs = when {
                audioItem.durationMs > 0 -> audioItem.durationMs
                metadataItem.durationMs > 0 -> metadataItem.durationMs
                else -> otherItem.durationMs
            },
            previewUrl = effectivePreviewUrl,
            licenseUrl = audioItem.licenseUrl ?: metadataItem.licenseUrl ?: otherItem.licenseUrl,
            extra = mergedExtra,
            isrc = mergedIsrc
        )

        val normTitle = SearchQueryNormalizer.normalizeString(mergedItem.title)
        val normArtist = SearchQueryNormalizer.normalizeString(mergedItem.artist)
        val normAlbum = SearchQueryNormalizer.normalizeString(mergedItem.album)
        return bestAudio.copy(
            originalItem = mergedItem,
            normalizedTitle = normTitle,
            titleTokens = SearchQueryNormalizer.tokenize(normTitle),
            normalizedArtist = normArtist,
            artistTokens = SearchQueryNormalizer.tokenize(normArtist),
            normalizedAlbum = normAlbum,
            albumTokens = SearchQueryNormalizer.tokenize(normAlbum)
        )
    }

    fun mergeProviderTracks(audioTrack: ProviderTrack, metadataTrack: ProviderTrack): ProviderTrack {
        val audioPid = ProviderFormatter.canonicalProviderId(audioTrack.providerId)
            .ifBlank { audioTrack.providerId.trim().lowercase() }
        val metaPid = ProviderFormatter.canonicalProviderId(metadataTrack.providerId)
            .ifBlank { metadataTrack.providerId.trim().lowercase() }
        val sameProvider = audioPid.isNotEmpty() && audioPid == metaPid

        val titleFromMeta = metadataTrack.title.isNotBlank()
        val artistFromMeta = metadataTrack.artist.isNotBlank()
        val albumFromMeta = !metadataTrack.album.isNullOrBlank()
        val artworkFromMeta = !metadataTrack.artworkUrl.isNullOrBlank()
        val durationFromAudio = audioTrack.durationMs > 0L

        val alternateProviders = buildSet {
            add(audioTrack.providerId)
            add(metadataTrack.providerId)
            listOf(audioTrack.extra["alternateProviders"], metadataTrack.extra["alternateProviders"])
                .forEach { raw ->
                    raw?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() }?.let(::addAll)
                }
        }.filter { it.isNotBlank() }

        val effectiveMetaPid = metadataTrack.extra[CatalogProvenanceExtras.METADATA_PROVIDER]
            ?.trim()?.takeIf { it.isNotBlank() }
            ?: metaPid
        val effectiveMetaTrackId = metadataTrack.extra[CatalogProvenanceExtras.METADATA_TRACK_ID]
            ?.trim()?.takeIf { it.isNotBlank() }
            ?: metadataTrack.providerTrackId
        val metaAlbumId = metadataTrack.extra[CatalogProvenanceExtras.METADATA_ALBUM_ID]
            ?.trim()?.takeIf { it.isNotBlank() }
            ?: metadataTrack.providerAlbumId?.trim()?.takeIf { it.isNotBlank() }
            ?: audioTrack.providerAlbumId?.trim()?.takeIf { it.isNotBlank() }
        val metaArtistId = metadataTrack.extra[CatalogProvenanceExtras.METADATA_ARTIST_ID]
            ?.trim()?.takeIf { it.isNotBlank() }
            ?: metadataTrack.providerArtistId?.trim()?.takeIf { it.isNotBlank() }
            ?: audioTrack.providerArtistId?.trim()?.takeIf { it.isNotBlank() }
        val collectionProvider = metadataTrack.extra[CatalogProvenanceExtras.COLLECTION_IDS_PROVIDER]
            ?.trim()?.takeIf { it.isNotBlank() }
            ?: if (!metadataTrack.providerAlbumId.isNullOrBlank() || !metadataTrack.providerArtistId.isNullOrBlank()) {
                metaPid
            } else {
                audioPid
            }
        val mergedIsrc = normalizeIsrc(
            metadataTrack.isrc ?: audioTrack.isrc
                ?: metadataTrack.extra["isrc"] ?: audioTrack.extra["isrc"]
        )

        val mergedExtra = audioTrack.extra.toMutableMap().apply {
            if (sameProvider) {
                metadataTrack.extra.forEach { (k, v) -> putIfAbsent(k, v) }
            } else {
                metadataTrack.extra.forEach { (k, v) ->
                    if (k in CROSS_PROVIDER_DESCRIPTIVE_EXTRA_KEYS || k.startsWith("source_") || k.startsWith("metadata_")) {
                        putIfAbsent(k, v)
                    }
                }
            }
            if (alternateProviders.isNotEmpty()) {
                put("alternateProviders", alternateProviders.joinToString(","))
            }
            put(CatalogProvenanceExtras.METADATA_PROVIDER, effectiveMetaPid)
            put(CatalogProvenanceExtras.METADATA_TRACK_ID, effectiveMetaTrackId)
            put(CatalogProvenanceExtras.PLAYBACK_PROVIDER, audioPid)
            put(CatalogProvenanceExtras.PLAYBACK_TRACK_ID, audioTrack.providerTrackId)
            if (collectionProvider.isNotBlank()) {
                put(CatalogProvenanceExtras.COLLECTION_IDS_PROVIDER, collectionProvider)
            }
            metaAlbumId?.let { put(CatalogProvenanceExtras.METADATA_ALBUM_ID, it) }
            metaArtistId?.let { put(CatalogProvenanceExtras.METADATA_ARTIST_ID, it) }
            putIfAbsent(CatalogProvenanceExtras.SOURCE_TITLE_PROVIDER, if (titleFromMeta) metaPid else audioPid)
            putIfAbsent(CatalogProvenanceExtras.SOURCE_ARTIST_PROVIDER, if (artistFromMeta) metaPid else audioPid)
            if (albumFromMeta || !audioTrack.album.isNullOrBlank()) {
                putIfAbsent(CatalogProvenanceExtras.SOURCE_ALBUM_PROVIDER, if (albumFromMeta) metaPid else audioPid)
            }
            if (artworkFromMeta || !audioTrack.artworkUrl.isNullOrBlank()) {
                putIfAbsent(CatalogProvenanceExtras.SOURCE_ARTWORK_PROVIDER, if (artworkFromMeta) metaPid else audioPid)
            }
            if (durationFromAudio || metadataTrack.durationMs > 0L) {
                putIfAbsent(CatalogProvenanceExtras.SOURCE_DURATION_PROVIDER, if (durationFromAudio) audioPid else metaPid)
            }
            mergedIsrc?.let { put("isrc", it) }
        }

        return audioTrack.copy(
            title = metadataTrack.title.ifBlank { audioTrack.title },
            artist = metadataTrack.artist.ifBlank { audioTrack.artist },
            album = metadataTrack.album ?: audioTrack.album,
            artworkUrl = metadataTrack.artworkUrl ?: audioTrack.artworkUrl,
            durationMs = if (audioTrack.durationMs > 0L) audioTrack.durationMs else metadataTrack.durationMs,
            genres = metadataTrack.genres.ifEmpty { audioTrack.genres },
            releaseDate = metadataTrack.releaseDate ?: audioTrack.releaseDate,
            trackNumber = if (metadataTrack.trackNumber > 0) metadataTrack.trackNumber else audioTrack.trackNumber,
            discNumber = if (metadataTrack.discNumber > 0) metadataTrack.discNumber else audioTrack.discNumber,
            language = metadataTrack.language ?: audioTrack.language,
            providerAlbumId = audioTrack.providerAlbumId ?: if (sameProvider) metadataTrack.providerAlbumId else null,
            providerArtistId = audioTrack.providerArtistId ?: if (sameProvider) metadataTrack.providerArtistId else null,
            extra = mergedExtra,
            isrc = mergedIsrc
        )
    }

    private fun effectiveMetadataProvider(item: DiscoveryItem): String {
        val fromExtra = item.extra[CatalogProvenanceExtras.METADATA_PROVIDER]?.trim()
        if (!fromExtra.isNullOrBlank()) {
            return ProviderFormatter.canonicalProviderId(fromExtra).ifBlank { fromExtra.lowercase() }
        }
        return ProviderFormatter.canonicalProviderId(item.provider).ifBlank { item.provider.trim().lowercase() }
    }

    private fun metadataPriority(item: DiscoveryItem): Int =
        Companion.metadataPriority(effectiveMetadataProvider(item))

    private fun completenessScore(item: DiscoveryItem): Int {
        var score = 0
        if (!item.album.isNullOrBlank()) score += 2
        if (!item.artworkUrl.isNullOrBlank()) score += 2
        if (item.durationMs > 0) score += 1
        if (!item.previewUrl.isNullOrBlank()) score += 1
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
        return when (ProviderFormatter.canonicalProviderId(provider)) {
            "ytm" -> 1
            "jiosaavn" -> 2
            "audius" -> 3
            "jamendo" -> 4
            "mp3pm" -> 5
            "ccmixter", "openverse", "musopen" -> 6
            "netease" -> 7
            "kugou" -> 8
            "internet_archive" -> 9
            "itunes" -> 99
            else -> 10
        }
    }

    companion object {
        private const val DURATION_TOLERANCE_MS = 12_000L

        private val LAZY_FULL_STREAM_PROVIDERS = setOf(
            "internet_archive",
            "musopen",
            "ytm"
        )

        private val CROSS_PROVIDER_DESCRIPTIVE_EXTRA_KEYS = setOf(
            "genre",
            "genres",
            "release_date",
            "releaseDate",
            "language",
            "track_number",
            "trackNumber",
            "disc_number",
            "discNumber",
            "isrc"
        )

        /**
         * Classifies playback capability level of a [DiscoveryItem]:
         * - 2: Full-track streamable (immediate or lazy full-track resolution)
         * - 1: Preview-only (30s preview or restricted trial)
         * - 0: No playable audio
         *
         * Lazy full-track providers (e.g., Internet Archive, Musopen, YTM) return 2
         * so 30s previews never win tie-breaks over full-track recordings.
         */
        fun audioCapabilityLevel(item: DiscoveryItem): Int {
            val canonicalPid = ProviderFormatter.canonicalProviderId(item.provider)
            if (canonicalPid == "itunes") {
                return if (!item.previewUrl.isNullOrBlank()) 1 else 0
            }
            val hasStream = !(item.extra["streamUri"] ?: item.extra["streamUrl"] ?: item.extra["audioUrl"]).isNullOrBlank()
            val caps = item.extra["capabilities"]?.split(",")?.map { it.trim().uppercase() } ?: emptyList()
            val isNeteaseVip = canonicalPid == "netease" &&
                item.extra["fee"] != null && item.extra["fee"] != "0"
            val isAudiusDisallowed = canonicalPid == "audius" &&
                item.extra["isStreamable"]?.equals("false", ignoreCase = true) == true
            val isLazyFullStream = canonicalPid in LAZY_FULL_STREAM_PROVIDERS

            val hasFullStream = !isNeteaseVip && !isAudiusDisallowed &&
                (hasStream || caps.contains("STREAM") || isLazyFullStream)
            if (hasFullStream) return 2
            if (!item.previewUrl.isNullOrBlank()) return 1
            return 0
        }

        fun metadataPriority(provider: String): Int {
            return when (ProviderFormatter.canonicalProviderId(provider)) {
                "itunes" -> 1
                "jiosaavn" -> 2
                "audius" -> 3
                "jamendo" -> 4
                "ytm" -> 5
                "netease" -> 6
                "kugou" -> 7
                "internet_archive" -> 8
                else -> 9
            }
        }

        fun normalizeIsrc(raw: String?): String? {
            val cleaned = raw?.trim()?.replace("-", "")?.uppercase().orEmpty()
            return cleaned.takeIf { it.length == 12 && it.all(Char::isLetterOrDigit) }
        }

        private val TITLE_CLEANUP_REGEX = Regex(
            """(?i)\s*[\(\[\{]\s*(?:official\s*(?:audio|video|music\s*video|lyric\s*video|visualizer|hd|4k)?|lyric\s*video|lyrics|audio|music\s*video|video|visualizer|remastered(?:\s+\d{4})?|remaster(?:\s+\d{4})?|hd|4k|hq|explicit|clean)\s*[\)\]\}]"""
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

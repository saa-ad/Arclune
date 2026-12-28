package com.arclune.domain.recommendation

import com.arclune.domain.model.Song
import com.arclune.domain.provider.ProviderFormatter
import com.arclune.domain.search.RecordingVariantClassifier
import com.arclune.domain.search.RecordingVariantProfile
import com.arclune.domain.search.SearchDeduplicator
import com.arclune.domain.search.SearchQueryNormalizer
import kotlin.math.abs

/**
 * Provider-neutral, normalized metadata features used by playlist context analysis,
 * recommendation scoring, and conservative recording identity checks.
 *
 * This extractor never fabricates missing metadata: absent or placeholder values are
 * represented as `null` / empty collections.
 */
data class RecommendationTrackFeatures(
    val mediaId: String,
    val providerKey: String?,
    val isrc: String?,
    val primaryTitleKey: String?,
    val titleTokens: Set<String>,
    val artists: List<String>,
    val primaryArtist: String?,
    val genres: List<String>,
    val albumKey: String?,
    val year: Int?,
    val durationMs: Long?,
    val hasLyrics: Boolean,
    val variant: RecordingVariantProfile
)

object RecommendationFeatureExtractor {

    private val IGNORED_GENRES = setOf(
        "unknown",
        "unknown genre",
        "music",
        "audio",
        "other",
        "none",
        "n a",
        "na",
        "uncategorized"
    )

    private val PLACEHOLDER_ARTISTS = setOf(
        "unknown",
        "unknown artist",
        "various",
        "various artists",
        "va"
    )

    private val STOP_WORDS = setOf(
        "the", "a", "an", "and", "or", "in", "on", "at", "to", "for", "of",
        "with", "by", "feat", "ft", "remix", "version", "original", "unknown",
        "album", "artist", "song", "track"
    )

    fun extract(song: Song): RecommendationTrackFeatures {
        val variant = RecordingVariantClassifier.classify(
            rawTitle = song.title,
            rawArtist = song.artist,
            rawAlbum = song.album
        )

        val (titleWithoutFeat, titleFeaturedArtists) =
            RecordingVariantClassifier.extractTitleAndFeaturedArtists(song.title)
        val normalizedTitle = SearchQueryNormalizer.normalizeString(titleWithoutFeat)
            .ifBlank { variant.normalizedCleanedTitle }
            .ifBlank { SearchQueryNormalizer.normalizeString(song.title) }
        val titleTokens = SearchQueryNormalizer.tokenize(normalizedTitle)
            .filter { it.length > 1 && it !in STOP_WORDS }
            .toSet()

        val artists = linkedSetOf<String>()
        artists.addAll(RecordingVariantClassifier.splitArtistCredits(song.artist))
        if (artists.isEmpty()) {
            artists.addAll(RecordingVariantClassifier.splitArtistCredits(song.albumArtist))
        }
        for (featured in titleFeaturedArtists) {
            val normalized = SearchQueryNormalizer.normalizeString(featured)
            if (normalized.isNotBlank() && normalized !in PLACEHOLDER_ARTISTS) {
                artists.add(normalized)
            }
        }
        val cleanedArtists = artists
            .map { SearchQueryNormalizer.normalizeString(it) }
            .filter { it.isNotBlank() && it !in PLACEHOLDER_ARTISTS }
            .distinct()

        val genres = song.effectiveGenres()
            .map { SearchQueryNormalizer.normalizeString(it) }
            .filter { it.isNotBlank() && it !in IGNORED_GENRES }
            .distinct()

        val albumKey = SearchQueryNormalizer.normalizeString(song.album)
            .takeIf { it.isNotBlank() && it != "unknown album" && it != "unknown" }

        val year = song.year.takeIf { it in 1850..2100 }
        val durationMs = song.durationMs.takeIf { it > 0L }

        val providerKey = canonicalProviderKey(song)
        val isrc = SearchDeduplicator.normalizeIsrc(song.isrc)

        return RecommendationTrackFeatures(
            mediaId = song.id.value,
            providerKey = providerKey,
            isrc = isrc,
            primaryTitleKey = normalizedTitle.takeIf { it.isNotBlank() },
            titleTokens = titleTokens,
            artists = cleanedArtists,
            primaryArtist = cleanedArtists.firstOrNull(),
            genres = genres,
            albumKey = albumKey,
            year = year,
            durationMs = durationMs,
            hasLyrics = song.lyricsUri != null,
            variant = variant
        )
    }

    fun canonicalProviderKey(song: Song): String? {
        val pid = ProviderFormatter.canonicalProviderId(song.providerId)
        val ptid = song.providerTrackId?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (pid.isEmpty()) return null
        return "$pid:$ptid"
    }
}

/**
 * Conservative recording identity used for playlist exclusion and cross-provider
 * candidate deduplication. Mirrors the existing search deduplication rules:
 * canonical provider identity first, variant compatibility, ISRC, then normalized
 * title + primary artist + duration proximity.
 */
internal object RecommendationIdentity {

    private const val DURATION_TOLERANCE_MS = 12_000L

    fun isSameRecording(featuresA: RecommendationTrackFeatures, featuresB: RecommendationTrackFeatures): Boolean {
        if (featuresA.mediaId == featuresB.mediaId) return true

        val providerA = featuresA.providerKey
        val providerB = featuresB.providerKey
        if (providerA != null && providerB != null && providerA.equals(providerB, ignoreCase = true)) {
            return true
        }

        if (isMediaIdEquivalentToProviderKey(featuresA, providerB) ||
            isMediaIdEquivalentToProviderKey(featuresB, providerA)
        ) {
            return true
        }

        if (!RecordingVariantClassifier.areVariantsCompatible(featuresA.variant, featuresB.variant)) {
            return false
        }

        val isrcA = featuresA.isrc
        val isrcB = featuresB.isrc
        if (isrcA != null && isrcB != null) {
            return isrcA == isrcB
        }

        val titleA = featuresA.primaryTitleKey ?: return false
        val titleB = featuresB.primaryTitleKey ?: return false
        if (titleA != titleB) return false

        val artistA = featuresA.primaryArtist ?: return false
        val artistB = featuresB.primaryArtist ?: return false
        if (artistA != artistB) return false

        val durationA = featuresA.durationMs
        val durationB = featuresB.durationMs
        if (durationA != null && durationB != null && abs(durationA - durationB) > DURATION_TOLERANCE_MS) {
            return false
        }

        return true
    }

    fun isSameRecording(songA: Song, songB: Song): Boolean =
        isSameRecording(RecommendationFeatureExtractor.extract(songA), RecommendationFeatureExtractor.extract(songB))

    fun isSameRecording(song: Song, features: RecommendationTrackFeatures): Boolean =
        isSameRecording(RecommendationFeatureExtractor.extract(song), features)

    private fun isMediaIdEquivalentToProviderKey(
        features: RecommendationTrackFeatures,
        otherProviderKey: String?
    ): Boolean {
        if (otherProviderKey == null) return false
        val rawId = features.mediaId
        val directKey = features.providerKey
        if (directKey != null && directKey.equals(otherProviderKey, ignoreCase = true)) return true
        if (rawId.equals(otherProviderKey, ignoreCase = true)) return true
        return PREFIXES.any { prefix ->
            rawId.equals("$prefix$otherProviderKey", ignoreCase = true)
        }
    }

    private val PREFIXES = listOf("full:", "online:", "preview:")

    fun candidatePriority(song: Song): Int {
        val isLocalUri = song.uri != android.net.Uri.EMPTY
        val playability = when {
            song.isDownloaded && isLocalUri -> 6
            song.source == com.arclune.domain.model.SongSource.DEVICE && isLocalUri -> 5
            isLocalUri && !song.isPreviewOnly -> 4
            !song.isPreviewOnly && !song.source.name.contains("PREVIEW") -> 3
            song.isPreviewOnly -> 1
            else -> 2
        }
        val providerBias = when (ProviderFormatter.canonicalProviderId(song.providerId)) {
            "jiosaavn" -> 6
            "ytm" -> 5
            "audius" -> 4
            "jamendo" -> 3
            "itunes" -> 1
            else -> 2
        }
        return playability * 10 + providerBias
    }
}

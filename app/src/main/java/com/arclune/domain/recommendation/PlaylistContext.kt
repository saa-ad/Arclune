package com.arclune.domain.recommendation

import com.arclune.domain.model.Song
import kotlin.math.abs
import kotlin.math.ceil

/**
 * Inferred structural identity of a playlist or listening context.
 *
 * The analyzer is deterministic and metadata-driven: it never invents genres,
 * eras, or artists when metadata is missing. [SPARSE] is returned when there is
 * not enough genre metadata to classify a playlist as coherent or mixed.
 */
enum class PlaylistIdentity {
    EMPTY,
    SPARSE,
    COHERENT,
    MIXED,
    ARTIST_CENTERED,
    PERIOD
}

data class EraContext(
    val centerYear: Double,
    val minYear: Int,
    val maxYear: Int,
    val spreadYears: Int
)

data class PlaylistSeedProfile(
    val index: Int,
    val song: Song,
    val features: RecommendationTrackFeatures,
    val weight: Float,
    val isOutlier: Boolean
)

/**
 * Aggregated, weighted context extracted from playlist seed tracks.
 * Outlier seeds are retained for explanation but carry a reduced weight so they
 * cannot dominate recommendations for the rest of the playlist.
 */
data class PlaylistContext(
    val seeds: List<PlaylistSeedProfile>,
    val identity: PlaylistIdentity,
    val identityReasons: List<String>,
    val genreWeights: Map<String, Float>,
    val artistWeights: Map<String, Float>,
    val albumWeights: Map<String, Float>,
    val era: EraContext?,
    val targetDurationMs: Double?,
    val playlistHasLyrics: Boolean,
    val genreCoverage: Float,
    val artistCoverage: Float,
    val yearCoverage: Float,
    val metadataCoverage: Float,
    val outlierSeedIndices: Set<Int>,
    val dominantArtist: String?
) {
    val isEmpty: Boolean get() = seeds.isEmpty()
    val coreSeeds: List<PlaylistSeedProfile> get() = seeds.filter { !it.isOutlier }
    val dominantGenre: String? get() = genreWeights.maxByOrNull { it.value }?.key
    val hasCoreSeeds: Boolean get() = seeds.any { !it.isOutlier }
}

/**
 * Builds a [PlaylistContext] from raw songs. Pure and deterministic.
 */
class PlaylistContextAnalyzer {

    fun analyze(songs: List<Song>, emphasizedSong: Song? = null): PlaylistContext {
        if (songs.isEmpty()) {
            return PlaylistContext(
                seeds = emptyList(),
                identity = PlaylistIdentity.EMPTY,
                identityReasons = listOf("playlist is empty"),
                genreWeights = emptyMap(),
                artistWeights = emptyMap(),
                albumWeights = emptyMap(),
                era = null,
                targetDurationMs = null,
                playlistHasLyrics = false,
                genreCoverage = 0f,
                artistCoverage = 0f,
                yearCoverage = 0f,
                metadataCoverage = 0f,
                outlierSeedIndices = emptySet(),
                dominantArtist = null
            )
        }

        val rawFeatures = songs.map { RecommendationFeatureExtractor.extract(it) }
        val emphasizedIndex = emphasizedSong?.let { emphasized ->
            val emphasizedFeatures = RecommendationFeatureExtractor.extract(emphasized)
            songs.indices.firstOrNull { index ->
                RecommendationIdentity.isSameRecording(rawFeatures[index], emphasizedFeatures)
            }
        }
        val baseWeights = songs.indices.map { index ->
            if (index == emphasizedIndex) EMPHASIZED_SEED_WEIGHT else 1f
        }.toMutableList()

        val total = songs.size.toFloat()
        val genreSeedCount = rawFeatures.count { it.genres.isNotEmpty() }
        val artistSeedCount = rawFeatures.count { it.primaryArtist != null }
        val yearSeeds = rawFeatures.mapNotNull { it.year }
        val genreCoverage = genreSeedCount / total
        val artistCoverage = artistSeedCount / total
        val yearCoverage = yearSeeds.size / total
        val metadataCoverage = (genreCoverage * 0.5f) + (artistCoverage * 0.3f) + (yearCoverage * 0.2f)

        val genreCounts = linkedMapOf<String, Float>()
        for (index in songs.indices) {
            val weight = baseWeights[index]
            for (genre in rawFeatures[index].genres) {
                genreCounts[genre] = (genreCounts[genre] ?: 0f) + weight
            }
        }
        val totalGenreEntries = genreCounts.values.sum().takeIf { it > 0f } ?: 1f
        val topGenreWeight = genreCounts.values.maxOrNull() ?: 0f
        val topGenreShare = if (genreCounts.isEmpty()) 0f else topGenreWeight / totalGenreEntries

        val artistCounts = linkedMapOf<String, Int>()
        for (features in rawFeatures) {
            val primary = features.primaryArtist ?: continue
            artistCounts[primary] = (artistCounts[primary] ?: 0) + 1
        }
        val dominantArtist = artistCounts.maxByOrNull { it.value }?.key
        val dominantArtistCount = artistCounts[dominantArtist] ?: 0
        val artistCentered = songs.size >= 2 &&
            dominantArtist != null &&
            dominantArtistCount >= 2 &&
            artistSeedCount >= 2 &&
            dominantArtistCount.toFloat() / artistSeedCount.toFloat() >= 0.60f &&
            dominantArtistCount.toFloat() / total >= 0.50f

        val sortedYears = yearSeeds.sorted()
        val medianYear = if (sortedYears.isNotEmpty()) {
            val mid = sortedYears.size / 2
            if (sortedYears.size % 2 == 1) sortedYears[mid].toDouble()
            else (sortedYears[mid - 1] + sortedYears[mid]) / 2.0
        } else {
            null
        }
        val yearSpan = if (sortedYears.size >= 2) sortedYears.last() - sortedYears.first() else 0
        val nearMedianCount = if (medianYear != null) {
            yearSeeds.count { abs(it - medianYear) <= 5.0 }
        } else {
            0
        }
        val period = yearSeeds.size >= 2 &&
            yearSeeds.size >= ceil(0.60f * total).toInt() &&
            medianYear != null &&
            (yearSpan <= 6 || nearMedianCount.toFloat() / yearSeeds.size.toFloat() >= 0.70f)

        val genreCoherent = genreSeedCount > 0 &&
            genreCoverage >= 0.50f &&
            (topGenreShare >= 0.55f || (genreSeedCount == 1 && songs.size <= 2))

        val hasGenreMetadata = genreSeedCount > 0 && genreCoverage >= 0.40f
        val identity = when {
            artistCentered -> PlaylistIdentity.ARTIST_CENTERED
            period -> PlaylistIdentity.PERIOD
            !hasGenreMetadata -> PlaylistIdentity.SPARSE
            genreCoherent -> PlaylistIdentity.COHERENT
            else -> PlaylistIdentity.MIXED
        }

        val reasons = mutableListOf<String>()
        when (identity) {
            PlaylistIdentity.ARTIST_CENTERED -> {
                reasons.add("$dominantArtist appears in $dominantArtistCount of ${songs.size} tracks")
                if (period && medianYear != null) {
                    reasons.add("tracks cluster around ${medianYear.toInt()} (${sortedYears.first()}-${sortedYears.last()})")
                }
                if (genreCoherent) {
                    reasons.add("genre support centers on ${genreCounts.maxByOrNull { it.value }?.key}")
                }
            }
            PlaylistIdentity.PERIOD -> {
                reasons.add("${yearSeeds.size} of ${songs.size} tracks cluster between ${sortedYears.first()}-${sortedYears.last()}")
                if (genreCoherent) {
                    reasons.add("genre support centers on ${genreCounts.maxByOrNull { it.value }?.key}")
                }
            }
            PlaylistIdentity.COHERENT -> {
                reasons.add("genre support centers on ${genreCounts.maxByOrNull { it.value }?.key}")
            }
            PlaylistIdentity.MIXED -> {
                val topGenres = genreCounts.entries.sortedByDescending { it.value }.take(3).map { it.key }
                reasons.add("multiple genre clusters (${topGenres.joinToString(", ")})")
            }
            PlaylistIdentity.SPARSE -> {
                reasons.add("genre metadata present on $genreSeedCount of ${songs.size} tracks")
            }
            PlaylistIdentity.EMPTY -> reasons.add("playlist is empty")
        }

        // Outlier detection is only meaningful once a context has at least two core seeds.
        val outlierIndices = mutableSetOf<Int>()
        if (songs.size >= 3 && identity in OUTLIER_ELIGIBLE_IDENTITIES) {
            val coreGenreThreshold = topGenreWeight * 0.5f
            val coreGenres = genreCounts
                .filterValues { it >= coreGenreThreshold }
                .keys
            val candidates = mutableListOf<Int>()
            for (index in songs.indices) {
                if (index == emphasizedIndex) continue
                val features = rawFeatures[index]
                val genreMismatch = features.genres.isNotEmpty() &&
                    coreGenres.isNotEmpty() &&
                    features.genres.none { it in coreGenres }
                val yearMismatch = identity == PlaylistIdentity.PERIOD &&
                    features.year != null &&
                    medianYear != null &&
                    abs(features.year - medianYear) > 8.0
                val artistAndYearMismatch = identity == PlaylistIdentity.ARTIST_CENTERED &&
                    features.primaryArtist != null &&
                    dominantArtist != null &&
                    features.primaryArtist != dominantArtist &&
                    features.year != null &&
                    medianYear != null &&
                    abs(features.year - medianYear) > 8.0
                if (genreMismatch || yearMismatch || artistAndYearMismatch) {
                    candidates.add(index)
                }
            }
            val maxAllowedOutliers = minOf((songs.size - 2), songs.size / 2)
            if (candidates.isNotEmpty() && candidates.size <= maxAllowedOutliers) {
                outlierIndices.addAll(candidates)
            }
        }

        val outlierWeight = 0.25f
        val seeds = songs.indices.map { index ->
            val isOutlier = index in outlierIndices
            val weight = if (isOutlier) {
                outlierWeight
            } else {
                baseWeights[index]
            }
            PlaylistSeedProfile(
                index = index,
                song = songs[index],
                features = rawFeatures[index],
                weight = weight,
                isOutlier = isOutlier
            )
        }
        if (outlierIndices.isNotEmpty()) {
            reasons.add("${outlierIndices.size} outlier track(s) down-weighted")
        }

        val genreWeights = linkedMapOf<String, Float>()
        val artistWeights = linkedMapOf<String, Float>()
        val albumWeights = linkedMapOf<String, Float>()
        for (seed in seeds) {
            val features = seed.features
            for (genre in features.genres) {
                genreWeights[genre] = (genreWeights[genre] ?: 0f) + seed.weight
            }
            val primary = features.primaryArtist
            if (primary != null) {
                artistWeights[primary] = (artistWeights[primary] ?: 0f) + seed.weight
            }
            for (featured in features.artists.drop(1)) {
                artistWeights[featured] = (artistWeights[featured] ?: 0f) + (seed.weight * 0.4f)
            }
            val album = features.albumKey
            if (album != null) {
                albumWeights[album] = (albumWeights[album] ?: 0f) + seed.weight
            }
        }

        val weightedYearSum = seeds
            .mapNotNull { seed -> seed.features.year?.let { year -> year * seed.weight.toDouble() to seed.weight.toDouble() } }
        val era = if (weightedYearSum.isEmpty()) {
            null
        } else {
            val center = weightedYearSum.sumOf { it.first } / weightedYearSum.sumOf { it.second }
            val coreYears = seeds.filter { !it.isOutlier }.mapNotNull { it.features.year }
            val yearsForRange = coreYears.ifEmpty { yearSeeds }
            EraContext(
                centerYear = center,
                minYear = yearsForRange.minOrNull() ?: center.toInt(),
                maxYear = yearsForRange.maxOrNull() ?: center.toInt(),
                spreadYears = (yearsForRange.maxOrNull() ?: 0) - (yearsForRange.minOrNull() ?: 0)
            )
        }

        val weightedDuration = seeds.mapNotNull { seed ->
            seed.features.durationMs?.let { duration -> duration * seed.weight.toDouble() to seed.weight.toDouble() }
        }
        val targetDurationMs = if (weightedDuration.isEmpty()) {
            null
        } else {
            weightedDuration.sumOf { it.first } / weightedDuration.sumOf { it.second }
        }

        return PlaylistContext(
            seeds = seeds,
            identity = identity,
            identityReasons = reasons,
            genreWeights = genreWeights,
            artistWeights = artistWeights,
            albumWeights = albumWeights,
            era = era,
            targetDurationMs = targetDurationMs,
            playlistHasLyrics = songs.any { it.lyricsUri != null },
            genreCoverage = genreCoverage,
            artistCoverage = artistCoverage,
            yearCoverage = yearCoverage,
            metadataCoverage = metadataCoverage,
            outlierSeedIndices = outlierIndices,
            dominantArtist = dominantArtist
        )
    }

    private companion object {
        const val EMPHASIZED_SEED_WEIGHT = 2.0f
        val OUTLIER_ELIGIBLE_IDENTITIES = setOf(
            PlaylistIdentity.COHERENT,
            PlaylistIdentity.PERIOD,
            PlaylistIdentity.ARTIST_CENTERED
        )
    }
}

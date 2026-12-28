package com.arclune.domain.recommendation

import com.arclune.domain.model.Song
import com.arclune.domain.search.RecordingVariantClassifier
import com.arclune.domain.search.RecordingVariantProfile
import kotlin.math.abs

data class PlaylistCandidateScore(
    val score: Float,
    val reason: String?,
    val matchedSeedCount: Int,
    val matchedCoreSeedCount: Int,
    val matchedOutlierSeedCount: Int,
    val matchedGenres: List<String>,
    val outlierOnlyMatch: Boolean
)

/**
 * Deterministic, context-aware scorer for playlist recommendation candidates.
 *
 * The scorer combines weighted playlist context (genre affinity, multi-seed artist
 * affinity, era, duration, lyrics, album) with per-seed support and conservative
 * recording-variant compatibility. Candidates that only match an outlier seed are
 * explicitly down-weighted instead of using the outlier to reshape the playlist.
 */
class PlaylistContextScorer {

    fun score(candidateSong: Song, context: PlaylistContext): PlaylistCandidateScore {
        val candidate = RecommendationFeatureExtractor.extract(candidateSong)
        if (context.isEmpty) {
            return PlaylistCandidateScore(
                score = 0f,
                reason = null,
                matchedSeedCount = 0,
                matchedCoreSeedCount = 0,
                matchedOutlierSeedCount = 0,
                matchedGenres = emptyList(),
                outlierOnlyMatch = false
            )
        }

        var score = 0f
        val reasons = mutableListOf<String>()
        val matchedGenres = mutableListOf<String>()

        // 1. Genre / style affinity (weighted by dominant genre affinity)
        val maxGenreWeight = context.genreWeights.values.maxOrNull() ?: 0f
        val genreMatches = if (candidate.genres.isNotEmpty() && maxGenreWeight > 0f) {
            candidate.genres.mapNotNull { genre ->
                context.genreWeights[genre]?.let { genre to it }
            }
        } else {
            emptyList()
        }
        if (genreMatches.isNotEmpty()) {
            val best = genreMatches.maxOf { it.second } / maxGenreWeight
            val average = genreMatches.map { it.second / maxGenreWeight }.average().toFloat()
            val ratio = (0.70f * best + 0.30f * average).coerceIn(0f, 1f)
            score += ratio * GENRE_WEIGHT
            matchedGenres.addAll(genreMatches.map { it.first }.take(2))
            reasons.add("similar style (${matchedGenres.joinToString(", ")})")
        } else if (
            candidate.genres.isEmpty() ||
            context.genreCoverage < 0.5f
        ) {
            // Sparse-metadata fallback: only used when real genre metadata is unavailable.
            val contextTokens = context.seeds.flatMap { it.features.titleTokens }.toSet()
            val commonTokens = candidate.titleTokens.intersect(contextTokens)
            if (commonTokens.isNotEmpty() && contextTokens.isNotEmpty()) {
                val ratio = (commonTokens.size.toFloat() / contextTokens.size.toFloat()).coerceIn(0f, 1f)
                score += ratio * SPARSE_KEYWORD_WEIGHT
                reasons.add("similar keywords (${commonTokens.take(2).joinToString(", ")})")
            }
        }

        // 2. Artist affinity (primary artist weighted above featured credits)
        val maxArtistWeight = context.artistWeights.values.maxOrNull() ?: 0f
        var artistRatio = 0f
        if (maxArtistWeight > 0f && candidate.artists.isNotEmpty()) {
            candidate.artists.forEachIndexed { index, artist ->
                val weight = context.artistWeights[artist] ?: return@forEachIndexed
                val factor = if (index == 0) 1f else 0.65f
                artistRatio = maxOf(artistRatio, ((weight / maxArtistWeight) * factor).coerceIn(0f, 1f))
            }
        }
        if (artistRatio > 0f) {
            score += artistRatio * ARTIST_WEIGHT
            val primaryMatched = candidate.primaryArtist?.let { it in context.artistWeights } == true
            reasons.add(if (primaryMatched) "same artist" else "featured artist connection")
        }

        // 3. Duration proximity
        val targetDuration = context.targetDurationMs
        val candidateDuration = candidate.durationMs
        if (candidateDuration != null && targetDuration != null && targetDuration > 0.0) {
            val ratio = candidateDuration.toDouble() / targetDuration
            if (ratio in 0.80..1.25) {
                score += DURATION_STRONG_WEIGHT
                reasons.add("similar length")
            } else if (ratio in 0.60..1.50) {
                score += DURATION_WEAK_WEIGHT
            }
        }

        // 4. Lyrical presence match (preserves legacy behavior)
        if (candidate.hasLyrics == context.playlistHasLyrics) {
            score += LYRICS_WEIGHT
            if (candidate.hasLyrics) reasons.add("lyrics available")
        }

        // 5. Album affinity
        val candidateAlbum = candidate.albumKey
        val maxAlbumWeight = context.albumWeights.values.maxOrNull() ?: 0f
        if (candidateAlbum != null && maxAlbumWeight > 0f) {
            val albumWeight = context.albumWeights[candidateAlbum]
            if (albumWeight != null) {
                score += (albumWeight / maxAlbumWeight).coerceIn(0f, 1f) * ALBUM_WEIGHT
                reasons.add("same album")
            }
        }

        // 6. Era / period affinity
        val candidateYear = candidate.year
        val era = context.era
        if (candidateYear != null && era != null) {
            val yearDistance = abs(candidateYear.toDouble() - era.centerYear)
            if (yearDistance <= 3.0) {
                score += ERA_STRONG_WEIGHT
                reasons.add("similar era")
            } else if (yearDistance <= 8.0) {
                score += ERA_WEAK_WEIGHT
            }
        }

        // 7. Per-seed support (multi-seed playlists reward candidates supported by more seeds)
        val coreSeeds = context.seeds.filter { !it.isOutlier }
        val outlierSeeds = context.seeds.filter { it.isOutlier }
        val matchedCoreSeeds = coreSeeds.count { seed ->
            candidateSupportsSeed(candidate, seed.features)
        }
        val matchedOutlierSeeds = outlierSeeds.count { seed ->
            candidateSupportsSeed(candidate, seed.features)
        }
        val matchedSeedCount = matchedCoreSeeds + matchedOutlierSeeds
        val outlierOnlyMatch = matchedCoreSeeds == 0 && matchedOutlierSeeds > 0
        if (coreSeeds.size >= 2 && matchedCoreSeeds > 0) {
            val supportRatio = matchedCoreSeeds.toFloat() / coreSeeds.size.toFloat()
            score += supportRatio * MULTI_SEED_SUPPORT_WEIGHT
            if (matchedCoreSeeds >= 2) {
                reasons.add("matches $matchedCoreSeeds playlist tracks")
            }
        }
        if (outlierOnlyMatch) {
            score *= OUTLIER_ONLY_MULTIPLIER
        }

        // 8. Recording-variant compatibility
        val totalSeedWeight = context.seeds.sumOf { it.weight.toDouble() }
        val compatibleWeight = context.seeds
            .filter { seed ->
                RecordingVariantClassifier.areVariantsCompatible(candidate.variant, seed.features.variant)
            }
            .sumOf { it.weight.toDouble() }
        val compatibilityRatio = if (totalSeedWeight > 0.0) {
            (compatibleWeight / totalSeedWeight).toFloat().coerceIn(0f, 1f)
        } else {
            1f
        }
        if (compatibilityRatio < 1f) {
            val severity = variantMismatchSeverity(candidate.variant)
            val multiplier = severity + ((1f - severity) * compatibilityRatio)
            score *= multiplier
            if (candidate.variant.hasAlternateRecordingVariant) {
                reasons.add("alternate version")
            }
        }

        val clampedScore = score.coerceIn(0f, 1f)
        return PlaylistCandidateScore(
            score = clampedScore,
            reason = reasons.takeIf { it.isNotEmpty() }?.joinToString(" + ")?.let { "($it)" },
            matchedSeedCount = matchedSeedCount,
            matchedCoreSeedCount = matchedCoreSeeds,
            matchedOutlierSeedCount = matchedOutlierSeeds,
            matchedGenres = matchedGenres,
            outlierOnlyMatch = outlierOnlyMatch
        )
    }

    private fun candidateSupportsSeed(
        candidate: RecommendationTrackFeatures,
        seed: RecommendationTrackFeatures
    ): Boolean {
        if (candidate.primaryArtist != null &&
            seed.artists.any { it == candidate.primaryArtist }
        ) {
            return true
        }
        if (candidate.artists.any { artist -> seed.artists.any { it == artist } }) {
            return true
        }
        if (candidate.genres.any { genre -> seed.genres.any { it == genre } }) {
            return true
        }
        if (candidate.albumKey != null && candidate.albumKey == seed.albumKey) {
            return true
        }
        if (candidate.year != null && seed.year != null && abs(candidate.year - seed.year) <= 3) {
            return true
        }
        return false
    }

    private fun variantMismatchSeverity(variant: RecordingVariantProfile): Float = when {
        variant.isKaraoke || variant.isTribute || variant.isParody || variant.isSpedUpOrSlowed -> 0.30f
        variant.isRemix || variant.isCover || variant.isInstrumental -> 0.50f
        else -> 0.65f
    }

    private companion object {
        const val GENRE_WEIGHT = 0.32f
        const val SPARSE_KEYWORD_WEIGHT = 0.08f
        const val ARTIST_WEIGHT = 0.25f
        const val DURATION_STRONG_WEIGHT = 0.15f
        const val DURATION_WEAK_WEIGHT = 0.08f
        const val LYRICS_WEIGHT = 0.15f
        const val ALBUM_WEIGHT = 0.10f
        const val ERA_STRONG_WEIGHT = 0.06f
        const val ERA_WEAK_WEIGHT = 0.03f
        const val MULTI_SEED_SUPPORT_WEIGHT = 0.06f
        const val OUTLIER_ONLY_MULTIPLIER = 0.60f
    }
}

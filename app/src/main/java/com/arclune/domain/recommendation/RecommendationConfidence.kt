package com.arclune.domain.recommendation

import com.arclune.domain.model.Song

/**
 * Confidence level for a playlist recommendation, based on how strongly the
 * recommended track relates to the source playlist's tracks.
 *
 * Levels are deterministic and derived from the same scoring factors already
 * computed by [PlaylistRecommendationEngine]. No AI models or fabricated
 * metadata are involved.
 */
enum class RecommendationConfidence {
    /** Strong signal: artist match plus genre/duration/album affinity. */
    HIGH,
    /** Moderate signal: genre match alone, or artist match with weak secondary signals. */
    MEDIUM,
    /** Weak signal: minor keyword or duration similarity, or cold-start fallback. */
    LOW
}

/**
 * A recommended song with its confidence level, score, and a human-readable reason.
 */
data class ScoredRecommendation(
    val song: Song,
    val score: Float,
    val confidence: RecommendationConfidence,
    val reason: String?
) {
    companion object {
        /**
         * Creates a [ScoredRecommendation] from a scored candidate.
         *
         * @param score Raw score from 0.0 to 1.0.
         * @param reason Human-readable explanation of why this track was recommended.
         */
        fun fromScore(song: Song, score: Float, reason: String? = null): ScoredRecommendation {
            val confidence = when {
                score >= 0.50f -> RecommendationConfidence.HIGH
                score >= 0.25f -> RecommendationConfidence.MEDIUM
                else -> RecommendationConfidence.LOW
            }
            return ScoredRecommendation(song = song, score = score, confidence = confidence, reason = reason)
        }
    }
}

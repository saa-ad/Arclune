package com.arclune.data.lyrics

import com.arclune.domain.model.SyncedLine

/**
 * Centralized, quality-aware ranking. Individual providers never decide precedence.
 *
 * Preference: known-good local synced > highly validated word-synced >
 * highly validated line-synced > validated plain > unavailable.
 * A badly synchronized LRC MUST NOT outrank correct plain lyrics.
 */
object LyricsCandidateRanker {

    data class ScoredCandidate(
        val candidate: LyricsCandidate,
        val validation: LyricsCandidateValidation,
        val parsedLines: List<SyncedLine>,
        val score: Float
    )

    fun score(
        candidate: LyricsCandidate,
        validation: LyricsCandidateValidation,
        parsedLines: List<SyncedLine>,
        metadata: LyricsTrackMetadata? = null
    ): Float {
        if (!validation.isUsable) return -1f
        var s = validation.overallScore
        // Format awareness, gated by quality (validation already rejected bad sync).
        when (candidate.format) {
            LyricsCandidateFormat.SYNCED_WORD -> s += 0.12f
            LyricsCandidateFormat.SYNCED_LINE -> s += 0.07f
            LyricsCandidateFormat.SYNCED_UNKNOWN -> s += 0.05f
            LyricsCandidateFormat.PLAIN -> s += 0f
            LyricsCandidateFormat.UNKNOWN -> s -= 0.05f
        }
        // Local/reference authority bonus.
        if (candidate.isLocalAuthoritative) s += 0.15f
        // Exact-ID native hit bonus: a provider resolving its own track id is
        // more trustworthy than a generic text-search candidate at equal quality.
        val requestedId = metadata?.providerTrackId?.trim().orEmpty()
        if (requestedId.isNotEmpty() && candidate.providerTrackId?.trim() == requestedId) {
            s += 0.10f
        }
        // Provider confidence nudges only.
        s += (candidate.providerConfidence - 0.5f) * 0.06f
        // Completeness tie-break nudges.
        s += validation.completenessScore * 0.02f
        return s.coerceIn(-1f, 2f)
    }

    /**
     * Deterministic ranking: score desc, then local authority, then word-sync,
     * then provider id, then title — so repeated launches pick the same winner.
     */
    fun rank(scored: List<ScoredCandidate>): ScoredCandidate? {
        return scored.filter { it.validation.isUsable && it.score >= 0f }
            .sortedWith(
                compareByDescending<ScoredCandidate> { it.score }
                    .thenByDescending { it.candidate.isLocalAuthoritative }
                    .thenByDescending { it.candidate.format == LyricsCandidateFormat.SYNCED_WORD }
                    .thenByDescending { it.validation.timingScore }
                    .thenBy { it.candidate.providerId }
                    .thenBy { it.candidate.title }
            )
            .firstOrNull()
    }
}

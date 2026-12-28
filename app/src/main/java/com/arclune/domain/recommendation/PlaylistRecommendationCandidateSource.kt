package com.arclune.domain.recommendation

import com.arclune.domain.model.Song

/**
 * Context passed to a candidate source so retrieval can be tailored to the
 * inferred playlist structure (dominant artist/genre, era, sparse metadata)
 * without coupling retrieval to scoring or ranking.
 */
data class RecommendationCandidateRequest(
    val context: PlaylistContext,
    val limit: Int = 24,
    val forceRefresh: Boolean = false
)

/**
 * Result of a bounded candidate retrieval pass.
 *
 * [songs] retain their original provider provenance; no identity rewriting or
 * metadata fabrication happens here. [queries] and [relatedTracksSeedKey] are
 * exposed for diagnostics and tests so retrieval remains inspectable.
 */
data class RecommendationCandidateBatch(
    val songs: List<Song>,
    val queries: List<String> = emptyList(),
    val relatedTracksSeedKey: String? = null,
    val failures: Map<String, String> = emptyMap()
) {
    val isEmpty: Boolean get() = songs.isEmpty()
}

/**
 * Retrieval boundary for playlist/completion recommendation candidates.
 *
 * Implementations are expected to:
 * - stay strictly bounded (a small fixed number of network/catalog calls),
 * - never return metadata-only or preview-only entries,
 * - preserve provider identity/provenance on mapped [Song] objects,
 * - isolate provider failures so partial candidates are still returned.
 */
interface PlaylistRecommendationCandidateSource {
    suspend fun retrieveCandidates(request: RecommendationCandidateRequest): RecommendationCandidateBatch

    companion object {
        /** Deterministic no-op source used by offline tests and degraded bindings. */
        val None: PlaylistRecommendationCandidateSource =
            object : PlaylistRecommendationCandidateSource {
                override suspend fun retrieveCandidates(
                    request: RecommendationCandidateRequest
                ): RecommendationCandidateBatch = RecommendationCandidateBatch(songs = emptyList())
            }
    }
}

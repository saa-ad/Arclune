package com.arclune.domain.recommendation

import com.arclune.domain.model.Song
import com.arclune.domain.provider.ProviderFormatter
import java.util.Collections
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random

/**
 * Context-aware recommendation engine for playlists and full-player similarity.
 *
 * Responsibilities are intentionally split:
 * - [PlaylistContextAnalyzer] infers playlist identity and weighted context.
 * - PlaylistRecommendationCandidateSource / use cases retrieve remote candidates.
 * - [PlaylistContextScorer] scores candidates against the inferred context.
 * - This engine applies strict exclusion, cross-provider deduplication, caching,
 *   deterministic ranking, artist diversity caps, and confidence/reason emission.
 *
 * The legacy `generateRecommendations` entry point remains source-compatible while
 * gaining context analysis, recording-variant handling, and multi-seed support.
 */
@Singleton
class PlaylistRecommendationEngine @Inject constructor() {

    private val contextAnalyzer = PlaylistContextAnalyzer()
    private val contextScorer = PlaylistContextScorer()

    private val cache: MutableMap<String, List<ScoredRecommendation>> = Collections.synchronizedMap(
        object : LinkedHashMap<String, List<ScoredRecommendation>>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<ScoredRecommendation>>?): Boolean =
                size > MAX_CACHE_ENTRIES
        }
    )

    /**
     * Stable fingerprint representing the exact track composition of a playlist.
     * Uses canonical provider identity when available so the same track from
     * different providers produces the same fingerprint.
     */
    fun computeFingerprint(playlistSongs: List<Song>): String {
        return playlistSongs.map { canonicalSongKey(it) }.sorted().joinToString(";")
    }

    private fun computeCacheKey(
        namespace: String,
        playlistFingerprint: String,
        candidatePool: List<Song>,
        limit: Int
    ): String {
        val poolFingerprint = candidatePool.map { canonicalSongKey(it) }.sorted().joinToString(";")
        return "$namespace|$playlistFingerprint|$poolFingerprint|$limit"
    }

    /**
     * Returns a canonical identity key for a song: `p:providerId:trackId` when
     * provider identity is available, otherwise `id:mediaId`. This prevents the
     * same track from different providers being treated as separate entries.
     */
    private fun canonicalSongKey(song: Song): String {
        val pid = ProviderFormatter.canonicalProviderId(song.providerId)
        val ptid = song.providerTrackId?.trim()?.takeIf { it.isNotEmpty() }
        return if (pid.isNotEmpty() && ptid != null) "p:$pid:$ptid" else "id:${song.id.value}"
    }

    /**
     * Public access to playlist context analysis for callers that want to inspect
     * identity or drive candidate retrieval without ranking candidates.
     */
    fun analyzeContext(playlistSongs: List<Song>, emphasizedSong: Song? = null): PlaylistContext =
        contextAnalyzer.analyze(playlistSongs, emphasizedSong)

    /**
     * Generates or retrieves multi-factor recommended songs for [playlistSongs].
     *
     * Returns recommendations with [RecommendationConfidence] levels so the UI can
     * explain why each track was suggested (e.g., "same artist" + "same album").
     */
    fun generateRecommendations(
        playlistSongs: List<Song>,
        candidatePool: List<Song>,
        limit: Int = 8,
        forceRefresh: Boolean = false
    ): List<ScoredRecommendation> {
        if (playlistSongs.isEmpty() || candidatePool.isEmpty() || limit <= 0) {
            return emptyList()
        }
        return recommend(
            namespace = "playlist",
            contextSeeds = playlistSongs,
            excludedSongs = playlistSongs,
            emphasizedSong = null,
            candidatePool = candidatePool,
            limit = limit,
            forceRefresh = forceRefresh
        )
    }

    /**
     * Similar-songs experience with optional playlist/queue context.
     *
     * [currentSong] is emphasized as the primary seed while [playlistContextSongs]
     * provide multi-track context. All seed tracks (current track and supplied
     * context tracks) are excluded from results so sibling queue tracks are not
     * re-recommended back into the same playlist.
     */
    fun generateSimilarRecommendations(
        currentSong: Song,
        playlistContextSongs: List<Song> = emptyList(),
        candidatePool: List<Song>,
        limit: Int = 6,
        forceRefresh: Boolean = false
    ): List<ScoredRecommendation> {
        if (candidatePool.isEmpty() || limit <= 0) return emptyList()

        val currentFeatures = RecommendationFeatureExtractor.extract(currentSong)
        val seeds = buildList {
            add(currentSong)
            for (candidate in playlistContextSongs) {
                val features = RecommendationFeatureExtractor.extract(candidate)
                if (!RecommendationIdentity.isSameRecording(features, currentFeatures) &&
                    none { existing ->
                        RecommendationIdentity.isSameRecording(
                            RecommendationFeatureExtractor.extract(existing),
                            features
                        )
                    }
                ) {
                    add(candidate)
                }
            }
        }

        return recommend(
            namespace = "similar:${canonicalSongKey(currentSong)}",
            contextSeeds = seeds,
            excludedSongs = seeds,
            emphasizedSong = currentSong,
            candidatePool = candidatePool,
            limit = limit,
            forceRefresh = forceRefresh
        )
    }

    private fun recommend(
        namespace: String,
        contextSeeds: List<Song>,
        excludedSongs: List<Song>,
        emphasizedSong: Song?,
        candidatePool: List<Song>,
        limit: Int,
        forceRefresh: Boolean
    ): List<ScoredRecommendation> {
        if (contextSeeds.isEmpty() || candidatePool.isEmpty() || limit <= 0) return emptyList()

        val fingerprint = if (emphasizedSong != null) {
            "${canonicalSongKey(emphasizedSong)}|${computeFingerprint(contextSeeds)}"
        } else {
            computeFingerprint(contextSeeds)
        }
        val cacheKey = computeCacheKey(namespace, fingerprint, candidatePool, limit)
        if (!forceRefresh) {
            cache[cacheKey]?.let { return it }
        }

        val excludedFeatures = excludedSongs.map { RecommendationFeatureExtractor.extract(it) }
        val available = candidatePool.filter { candidate ->
            val features = RecommendationFeatureExtractor.extract(candidate)
            excludedFeatures.none { excluded -> RecommendationIdentity.isSameRecording(features, excluded) }
        }
        if (available.isEmpty()) {
            cache[cacheKey] = emptyList()
            return emptyList()
        }

        val deduplicatedCandidates = deduplicateCandidates(available)
        if (deduplicatedCandidates.isEmpty()) {
            cache[cacheKey] = emptyList()
            return emptyList()
        }

        val context = contextAnalyzer.analyze(contextSeeds, emphasizedSong)
        val scored = deduplicatedCandidates.map { candidate ->
            val result = contextScorer.score(candidate, context)
            ScoredRecommendation.fromScore(
                song = candidate,
                score = result.score,
                reason = result.reason
            )
        }

        val sorted = if (forceRefresh) {
            scored.sortedByDescending { it.score + (Random.nextFloat() * 0.12f) }
        } else {
            scored.sortedWith(
                compareByDescending<ScoredRecommendation> { it.score }
                    .thenBy { it.song.title.lowercase() }
                    .thenBy { it.song.id.value }
            )
        }

        val results = diversify(sorted, limit)
        cache[cacheKey] = results
        return results
    }

    private fun deduplicateCandidates(candidates: List<Song>): List<Song> {
        if (candidates.size <= 1) return candidates
        val keptSongs = ArrayList<Song>(candidates.size)
        val keptFeatures = ArrayList<RecommendationTrackFeatures>(candidates.size)
        for (candidate in candidates) {
            val features = RecommendationFeatureExtractor.extract(candidate)
            val duplicateIndex = keptFeatures.indexOfFirst { existing ->
                RecommendationIdentity.isSameRecording(existing, features)
            }
            if (duplicateIndex < 0) {
                keptSongs.add(candidate)
                keptFeatures.add(features)
            } else if (RecommendationIdentity.candidatePriority(candidate) >
                RecommendationIdentity.candidatePriority(keptSongs[duplicateIndex])
            ) {
                // Preserve the winning track's original provider provenance untouched.
                keptSongs[duplicateIndex] = candidate
                keptFeatures[duplicateIndex] = features
            }
        }
        return keptSongs
    }

    private fun diversify(sorted: List<ScoredRecommendation>, limit: Int): List<ScoredRecommendation> {
        if (sorted.isEmpty() || limit <= 0) return emptyList()
        val results = ArrayList<ScoredRecommendation>(limit.coerceAtMost(sorted.size))
        val artistCounts = HashMap<String, Int>()
        val selectedKeys = HashSet<String>(limit)

        // Pass 1: enforce the per-artist cap for genuine diversity.
        for (recommendation in sorted) {
            if (results.size >= limit) break
            val song = recommendation.song
            val key = RecommendationIdentityKey.canonical(song)
            if (!selectedKeys.add(key)) continue
            val artistKey = RecommendationFeatureExtractor.extract(song).primaryArtist
            if (artistKey != null) {
                val count = artistCounts.getOrDefault(artistKey, 0)
                if (count >= MAX_TRACKS_PER_ARTIST) {
                    selectedKeys.remove(key)
                    continue
                }
                artistCounts[artistKey] = count + 1
            }
            results.add(recommendation)
        }

        // Pass 2: if unique artists are exhausted before reaching limit, backfill
        // with remaining highest-scoring candidates so we never under-fill a pool.
        if (results.size < limit) {
            for (recommendation in sorted) {
                if (results.size >= limit) break
                val key = RecommendationIdentityKey.canonical(recommendation.song)
                if (!selectedKeys.add(key)) continue
                results.add(recommendation)
            }
        }
        return results
    }

    private companion object {
        const val MAX_CACHE_ENTRIES = 64
        const val MAX_TRACKS_PER_ARTIST = 2
    }
}

private object RecommendationIdentityKey {
    fun canonical(song: Song): String {
        val pid = ProviderFormatter.canonicalProviderId(song.providerId)
        val ptid = song.providerTrackId?.trim()?.takeIf { it.isNotEmpty() }
        return if (pid.isNotEmpty() && ptid != null) "p:$pid:$ptid" else "id:${song.id.value}"
    }
}

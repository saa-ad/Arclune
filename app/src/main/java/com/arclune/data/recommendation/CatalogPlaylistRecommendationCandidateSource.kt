package com.arclune.data.recommendation

import android.net.Uri
import com.arclune.domain.catalog.CatalogResult
import com.arclune.domain.catalog.CatalogTrack
import com.arclune.domain.catalog.toPlayableSongOrNull
import com.arclune.domain.model.Song
import com.arclune.domain.provider.ProviderFormatter
import com.arclune.domain.recommendation.PlaylistContext
import com.arclune.domain.recommendation.PlaylistIdentity
import com.arclune.domain.recommendation.PlaylistRecommendationCandidateSource
import com.arclune.domain.recommendation.RecommendationCandidateBatch
import com.arclune.domain.recommendation.RecommendationCandidateRequest
import com.arclune.domain.repository.CatalogRepository
import com.arclune.domain.search.SearchQueryNormalizer
import kotlinx.coroutines.CancellationException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Bounded catalog-backed candidate retrieval for playlist recommendations.
 *
 * Strategy (deliberately small to minimize network calls):
 * 1. One related-tracks attempt for the most representative seed when the
 *    provider exposes/returns the optional capability (currently unsupported
 *    providers return immediately without network I/O).
 * 2. At most two catalog search queries derived from the inferred context:
 *    dominant artist (artist affinity) and dominant genre/era (style affinity),
 *    falling back to seed title keywords only when metadata is sparse.
 *
 * The source never fabricates mood/genre metadata and never maps metadata-only,
 * unavailable, or preview-only catalog entries into playlist candidates.
 */
@Singleton
class CatalogPlaylistRecommendationCandidateSource internal constructor(
    private val catalogRepository: CatalogRepository,
    private val uriParser: (String) -> Uri
) : PlaylistRecommendationCandidateSource {

    @Inject
    constructor(catalogRepository: CatalogRepository) : this(
        catalogRepository = catalogRepository,
        uriParser = Uri::parse
    )

    override suspend fun retrieveCandidates(
        request: RecommendationCandidateRequest
    ): RecommendationCandidateBatch {
        val safeLimit = request.limit.coerceIn(1, MAX_TOTAL_CANDIDATES)
        val perCallLimit = (safeLimit / 2).coerceIn(1, MAX_PER_CALL)
        val context = request.context
        val plan = buildQueryPlan(context)

        val collected = LinkedHashMap<String, Song>()
        val failures = linkedMapOf<String, String>()
        val executedQueries = mutableListOf<String>()
        var relatedSeedKey: String? = null

        // 1. Optional provider related-tracks call for one representative seed.
        plan.relatedSeed?.let { seed ->
            val providerId = ProviderFormatter.canonicalProviderId(seed.providerId)
            val trackId = seed.providerTrackId?.trim().orEmpty()
            if (providerId.isNotBlank() && trackId.isNotBlank()) {
                relatedSeedKey = "$providerId:$trackId"
                try {
                    when (val result = catalogRepository.getRelatedTracks(
                        providerId = providerId,
                        providerTrackId = trackId,
                        limit = perCallLimit,
                        offset = 0
                    )) {
                        is CatalogResult.Success -> {
                            addMappedTracks(result.data, collected, safeLimit)
                        }
                        is CatalogResult.Error -> {
                            failures["related:$relatedSeedKey"] = result.message
                        }
                        is CatalogResult.NotFound,
                        is CatalogResult.Unsupported -> Unit
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failures["related:$relatedSeedKey"] = e.message ?: e::class.java.simpleName
                }
            }
        }

        // 2. Bounded catalog search queries (at most two).
        for (query in plan.searchQueries) {
            if (collected.size >= safeLimit) break
            executedQueries.add(query)
            try {
                val batch = catalogRepository.searchTracks(
                    query = query,
                    limit = perCallLimit,
                    offset = 0
                )
                addMappedTracks(batch.items, collected, safeLimit)
                batch.failedProviders.forEach { (provider, failure) ->
                    failures["search:$query:$provider"] = failure.message
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failures["search:$query"] = e.message ?: e::class.java.simpleName
            }
        }

        return RecommendationCandidateBatch(
            songs = collected.values.toList(),
            queries = executedQueries,
            relatedTracksSeedKey = relatedSeedKey,
            failures = failures
        )
    }

    private fun addMappedTracks(
        tracks: List<CatalogTrack>,
        target: LinkedHashMap<String, Song>,
        limit: Int
    ) {
        for (track in tracks) {
            if (target.size >= limit) break
            val song = runCatching { track.toPlayableSongOrNull(uriParser) }.getOrNull() ?: continue
            if (song.isPreviewOnly) continue
            val key = canonicalKey(song)
            target.putIfAbsent(key, song)
        }
    }

    private fun canonicalKey(song: Song): String {
        val provider = ProviderFormatter.canonicalProviderId(song.providerId)
        val trackId = song.providerTrackId?.trim().orEmpty()
        return if (provider.isNotBlank() && trackId.isNotBlank()) {
            "$provider:$trackId"
        } else {
            song.id.value
        }
    }

    internal data class QueryPlan(
        val relatedSeed: Song?,
        val searchQueries: List<String>
    )

    internal fun buildQueryPlan(context: PlaylistContext): QueryPlan {
        if (context.isEmpty) return QueryPlan(null, emptyList())

        val orderedSeeds = context.coreSeeds.ifEmpty { context.seeds }
        val relatedSeed = orderedSeeds.firstOrNull { seed ->
            val pid = ProviderFormatter.canonicalProviderId(seed.song.providerId)
            pid.isNotBlank() && !seed.song.providerTrackId.isNullOrBlank()
        }?.song

        val topArtist = context.artistWeights.entries
            .sortedByDescending { it.value }
            .firstOrNull()
            ?.key
            ?.takeIf { it.isNotBlank() }

        val orderedGenres = context.genreWeights.entries
            .sortedByDescending { it.value }
            .map { it.key }
            .filter { it.isNotBlank() }
        val topGenre = orderedGenres.firstOrNull()

        val queries = mutableListOf<String>()

        when (context.identity) {
            PlaylistIdentity.MIXED -> {
                // Cover both leading genre clusters when the playlist has no single style.
                if (orderedGenres.size >= 2) {
                    queries.add(orderedGenres[0])
                    queries.add(orderedGenres[1])
                } else {
                    topArtist?.let(queries::add)
                    topGenre?.let(queries::add)
                }
            }
            PlaylistIdentity.PERIOD -> {
                val era = context.era
                if (topGenre != null) {
                    queries.add(
                        if (era != null) "$topGenre ${era.centerYear.toInt()}" else topGenre
                    )
                }
                topArtist?.let(queries::add)
            }
            PlaylistIdentity.COHERENT,
            PlaylistIdentity.ARTIST_CENTERED -> {
                topArtist?.let(queries::add)
                topGenre?.let(queries::add)
            }
            PlaylistIdentity.SPARSE,
            PlaylistIdentity.EMPTY -> {
                topArtist?.let(queries::add)
                if (topGenre != null) {
                    queries.add(topGenre)
                }
            }
        }

        if (queries.isEmpty()) {
            // Sparse metadata fallback: use the most informative seed title tokens.
            val tokenQuery = orderedSeeds
                .asSequence()
                .flatMap { it.features.titleTokens.asSequence() }
                .distinct()
                .take(3)
                .joinToString(" ")
                .trim()
            if (tokenQuery.isNotBlank()) queries.add(tokenQuery)
        }

        val distinctQueries = queries
            .map { SearchQueryNormalizer.normalizeString(it) }
            .filter { it.isNotBlank() }
            .distinct()
            .take(MAX_SEARCH_QUERIES)

        return QueryPlan(relatedSeed = relatedSeed, searchQueries = distinctQueries)
    }

    private companion object {
        const val MAX_SEARCH_QUERIES = 2
        const val MAX_PER_CALL = 15
        const val MAX_TOTAL_CANDIDATES = 36
    }
}

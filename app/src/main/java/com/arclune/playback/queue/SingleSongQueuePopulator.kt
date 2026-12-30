package com.arclune.playback.queue

import com.arclune.domain.model.Song
import com.arclune.domain.provider.ProviderFormatter
import com.arclune.domain.recommendation.PlaylistRecommendationEngine
import com.arclune.domain.recommendation.RecommendationFeatureExtractor
import com.arclune.domain.recommendation.RecommendationIdentity
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.repository.SettingsRepository
import com.arclune.domain.usecase.GetPlaylistRecommendationCandidatesUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Generates genuinely similar, playable follow-up tracks for isolated single-song playback.
 *
 * Reuses ARCLUNE's existing [PlaylistRecommendationEngine],
 * [GetPlaylistRecommendationCandidatesUseCase], library catalog, and recent listening history.
 *
 * Policy:
 * - Only returns genuinely similar tracks meeting a positive similarity score threshold.
 * - Never fabricates unrelated filler tracks when candidates are sparse.
 * - Deduplicates against the seed song and across providers using canonical identity.
 * - Excludes recently played tracks when sufficient non-recent similar tracks exist.
 * - Excludes preview-only tracks when the seed song is a full-length track.
 * - Never throws into playback; failures safely return an empty list.
 */
@Singleton
class SingleSongQueuePopulator @Inject constructor(
    private val recommendationEngine: PlaylistRecommendationEngine,
    private val getRecommendationCandidatesUseCase: GetPlaylistRecommendationCandidatesUseCase,
    private val musicRepository: MusicRepository,
    private val settingsRepository: SettingsRepository
) {
    suspend fun populateSimilarTracks(
        seedSong: Song,
        limit: Int = DEFAULT_QUEUE_RECOMMENDATION_LIMIT
    ): List<Song> {
        if (limit <= 0 || seedSong.isPreviewOnly) return emptyList()

        val enabled = try {
            settingsRepository.autoQueueSimilarEnabled.first()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            true
        }
        if (!enabled) return emptyList()

        val librarySongs = try {
            musicRepository.getSongs().first()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }

        val recentlyPlayed = try {
            musicRepository.getRecentlyPlayedSongs().first()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }

        val remoteCandidates = try {
            withTimeoutOrNull(REMOTE_CANDIDATE_TIMEOUT_MS) {
                getRecommendationCandidatesUseCase(
                    playlistSongs = listOf(seedSong),
                    emphasizedSong = seedSong,
                    limit = REMOTE_CANDIDATE_LIMIT,
                    forceRefresh = false
                ).songs
            }.orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }

        val eligiblePool = buildEligibleCandidatePool(
            seedSong = seedSong,
            librarySongs = librarySongs,
            remoteCandidates = remoteCandidates
        )
        if (eligiblePool.isEmpty()) return emptyList()

        val seedFeatures = RecommendationFeatureExtractor.extract(seedSong)
        val scored = recommendationEngine.generateSimilarRecommendations(
            currentSong = seedSong,
            playlistContextSongs = emptyList(),
            candidatePool = eligiblePool,
            limit = limit * 2,
            forceRefresh = false
        ).filter { rec ->
            rec.score >= MIN_SIMILARITY_SCORE &&
                hasSubstantiveAffinity(seedFeatures, RecommendationFeatureExtractor.extract(rec.song))
        }

        if (scored.isEmpty()) return emptyList()

        val recentKeys = recentlyPlayed.take(RECENT_EXCLUSION_WINDOW)
            .mapTo(HashSet()) { canonicalSongIdentity(it) }
        val seedKey = canonicalSongIdentity(seedSong)

        val nonRecent = mutableListOf<Song>()
        val recentFallback = mutableListOf<Song>()
        val seenKeys = hashSetOf(seedKey)

        for (rec in scored) {
            val candidate = rec.song
            val key = canonicalSongIdentity(candidate)
            if (!seenKeys.add(key)) continue
            if (key in recentKeys) {
                recentFallback.add(candidate)
            } else {
                nonRecent.add(candidate)
            }
        }

        // Prefer non-recent similar tracks; only fall back to recent similar matches
        // if fewer than MIN_BEFORE_RECENT_FALLBACK exist, never inventing unrelated tracks.
        val combined = if (nonRecent.size >= MIN_BEFORE_RECENT_FALLBACK) {
            nonRecent
        } else {
            nonRecent + recentFallback
        }
        return combined.take(limit)
    }

    private fun buildEligibleCandidatePool(
        seedSong: Song,
        librarySongs: List<Song>,
        remoteCandidates: List<Song>
    ): List<Song> {
        val seedFeatures = RecommendationFeatureExtractor.extract(seedSong)
        val combined = ArrayList<Song>(librarySongs.size + remoteCandidates.size)
        val seen = HashSet<String>()
        seen.add(canonicalSongIdentity(seedSong))

        for (candidate in librarySongs + remoteCandidates) {
            if (!isPlayableFullTrackCandidate(seedSong, candidate)) continue
            val key = canonicalSongIdentity(candidate)
            if (!seen.add(key)) continue
            val candidateFeatures = RecommendationFeatureExtractor.extract(candidate)
            if (RecommendationIdentity.isSameRecording(seedFeatures, candidateFeatures)) continue
            combined.add(candidate)
        }
        return combined
    }

    private fun isPlayableFullTrackCandidate(seed: Song, candidate: Song): Boolean {
        if (!seed.isPreviewOnly && candidate.isPreviewOnly) return false
        val hasDirectUri = candidate.uri != android.net.Uri.EMPTY
        val hasResolvableProvider = !candidate.providerId.isNullOrBlank() &&
            !candidate.providerTrackId.isNullOrBlank() &&
            !ProviderFormatter.canonicalProviderId(candidate.providerId).equals("itunes", ignoreCase = true)
        return hasDirectUri || hasResolvableProvider
    }

    private fun hasSubstantiveAffinity(
        seed: com.arclune.domain.recommendation.RecommendationTrackFeatures,
        candidate: com.arclune.domain.recommendation.RecommendationTrackFeatures
    ): Boolean {
        val sharesArtist = seed.artists.isNotEmpty() &&
            candidate.artists.any { it in seed.artists }
        if (sharesArtist) return true
        val sharesGenre = seed.genres.isNotEmpty() &&
            candidate.genres.any { it in seed.genres }
        if (sharesGenre) return true
        if (seed.albumKey != null && seed.albumKey == candidate.albumKey) return true
        // Sparse-metadata fallback only when genre metadata is missing on either track.
        if ((seed.genres.isEmpty() || candidate.genres.isEmpty()) &&
            seed.titleTokens.isNotEmpty() &&
            candidate.titleTokens.any { it in seed.titleTokens }
        ) {
            return true
        }
        return false
    }

    internal companion object {
        const val DEFAULT_QUEUE_RECOMMENDATION_LIMIT = 12
        private const val REMOTE_CANDIDATE_LIMIT = 24
        private const val REMOTE_CANDIDATE_TIMEOUT_MS = 6_000L
        private const val RECENT_EXCLUSION_WINDOW = 10
        private const val MIN_BEFORE_RECENT_FALLBACK = 3
        // Require substantive similarity (artist/genre/album/sparse keyword) plus non-trivial score
        // so unrelated tracks with matching duration/lyrics-presence never pad the queue.
        const val MIN_SIMILARITY_SCORE = 0.25f

        fun canonicalSongIdentity(song: Song): String {
            val pid = ProviderFormatter.canonicalProviderId(song.providerId)
            val ptid = song.providerTrackId?.trim()?.takeIf { it.isNotEmpty() }
            return if (pid.isNotEmpty() && ptid != null) "p:$pid:$ptid" else "id:${song.id.value}"
        }
    }
}

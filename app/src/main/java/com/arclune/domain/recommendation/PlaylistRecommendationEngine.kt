package com.arclune.domain.recommendation

import com.arclune.domain.model.Song
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random

/**
 * Intelligent recommendation engine for playlists (Phase 10D Addendum).
 *
 * Requirements:
 * 1. Multi-factor musical similarity: artist affinity, album affinity, genre/mood keywords,
 *    tempo/duration match, and lyrical style.
 * 2. Strict exclusion: tracks already in the playlist are never recommended.
 * 3. Composition fingerprint caching: caches recommendations keyed by the sorted hash of
 *    tracks in the playlist.
 * 4. Dynamic refresh: invalidates or re-evaluates when playlist contents change.
 * 5. Manual refresh: introduces diversity and freshness on user demand.
 */
@Singleton
class PlaylistRecommendationEngine @Inject constructor() {

    private val cache = ConcurrentHashMap<String, List<Song>>()

    /**
     * Stable fingerprint representing the exact track composition of a playlist.
     */
    fun computeFingerprint(playlistSongs: List<Song>): String {
        return playlistSongs.map { it.id.value }.sorted().joinToString(";")
    }

    /**
     * Generates or retrieves multi-factor recommended songs for [playlistSongs].
     */
    fun generateRecommendations(
        playlistSongs: List<Song>,
        candidatePool: List<Song>,
        limit: Int = 8,
        forceRefresh: Boolean = false
    ): List<Song> {
        if (playlistSongs.isEmpty() || candidatePool.isEmpty()) return emptyList()

        val fingerprint = computeFingerprint(playlistSongs)
        if (!forceRefresh) {
            cache[fingerprint]?.let { return it }
        }

        val playlistIds = playlistSongs.map { it.id.value }.toSet()
        val availableCandidates = candidatePool.filter { it.id.value !in playlistIds }
        if (availableCandidates.isEmpty()) return emptyList()

        // 1. Feature extraction from current playlist
        val playlistArtists = playlistSongs.map { it.artist.trim().lowercase() }
            .filter { it.isNotBlank() && it != "unknown artist" }.toSet()
        val playlistAlbums = playlistSongs.map { it.album.trim().lowercase() }
            .filter { it.isNotBlank() && it != "unknown album" }.toSet()

        val avgDuration = playlistSongs.map { it.durationMs }.filter { it > 0 }
            .takeIf { it.isNotEmpty() }?.average() ?: 210_000.0

        val genreKeywords = extractKeywords(playlistSongs)

        // 2. Multi-factor scoring (Phase 10E rebalanced: genre/style +0.35, artist +0.25, duration/tempo +0.15, lyrics +0.15, album +0.10)
        val scored = availableCandidates.map { candidate ->
            var score = 0.0f
            val normArtist = candidate.artist.trim().lowercase()
            val normAlbum = candidate.album.trim().lowercase()

            // Factor 1: Genre / Mood / Style keywords (+0.35)
            val candidateKeywords = extractKeywords(listOf(candidate))
            val commonKeywords = candidateKeywords.intersect(genreKeywords)
            if (commonKeywords.isNotEmpty()) {
                val matchRatio = commonKeywords.size.toFloat() / genreKeywords.size.coerceAtLeast(1).toFloat()
                score += matchRatio.coerceAtMost(1f) * 0.35f
            }

            // Factor 2: Artist affinity (+0.25)
            if (normArtist in playlistArtists) {
                score += 0.25f
            }

            // Factor 3: Tempo / Duration proxy (+0.15)
            if (candidate.durationMs > 0 && avgDuration > 0) {
                val ratio = candidate.durationMs.toDouble() / avgDuration
                if (ratio in 0.8..1.25) {
                    score += 0.15f
                } else if (ratio in 0.6..1.5) {
                    score += 0.08f
                }
            }

            // Factor 4: Lyrical presence match (+0.15)
            val hasLyrics = candidate.lyricsUri != null
            val playlistHasLyrics = playlistSongs.any { it.lyricsUri != null }
            if (hasLyrics == playlistHasLyrics) {
                score += 0.15f
            }

            // Factor 5: Album affinity (+0.10)
            if (normAlbum in playlistAlbums) {
                score += 0.10f
            }

            candidate to score
        }

        // 3. Deterministic or refreshed ranking
        val sorted = if (forceRefresh) {
            scored.sortedByDescending { it.second + (Random.nextFloat() * 0.15f) }
        } else {
            scored.sortedWith(
                compareByDescending<Pair<Song, Float>> { it.second }
                    .thenBy { it.first.title }
            )
        }

        // 4. Apply artist diversity cap: maximum 2 tracks per artist in recommendations
        val maxPerArtist = 2
        val results = mutableListOf<Song>()
        val artistCounts = mutableMapOf<String, Int>()

        for ((song, _) in sorted) {
            if (results.size >= limit) break
            val artistKey = song.artist.trim().lowercase()
            val count = artistCounts.getOrDefault(artistKey, 0)
            if (artistKey.isNotBlank() && artistKey != "unknown artist" && count >= maxPerArtist) {
                continue
            }
            results.add(song)
            artistCounts[artistKey] = count + 1
        }

        // Fallback fill if pool has fewer unique artists than the requested limit
        if (results.size < limit) {
            for ((song, _) in sorted) {
                if (results.size >= limit) break
                if (song !in results) {
                    results.add(song)
                }
            }
        }

        cache[fingerprint] = results
        return results
    }

    private fun extractKeywords(songs: List<Song>): Set<String> {
        val keywords = mutableSetOf<String>()
        val stopWords = setOf("the", "a", "an", "and", "or", "in", "on", "at", "to", "for", "of", "with", "by", "feat", "ft", "remix", "version", "original", "unknown", "album", "artist")
        for (song in songs) {
            val text = "${song.title} ${song.album} ${song.displayName}".lowercase()
            val tokens = text.split(Regex("[^\\p{L}\\p{Nd}]+"))
                .filter { it.length > 2 && it !in stopWords }
            keywords.addAll(tokens)
        }
        return keywords
    }
}

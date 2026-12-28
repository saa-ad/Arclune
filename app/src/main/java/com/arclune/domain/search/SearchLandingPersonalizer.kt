package com.arclune.domain.search

import com.arclune.domain.model.Song
import com.arclune.domain.provider.ProviderFormatter

/**
 * Deterministic, local-first builder for the Search landing discovery surface
 * and history-based prefix suggestions.
 *
 * Uses only signals ARCLUNE actually persists:
 * - Recently played tracks
 * - Favorite tracks
 * - Tracks from user playlists
 * - Local library metadata (artist, genre)
 * - Recent search history queries
 *
 * Guarantees zero duplicate recordings across landing sections via canonical identity keys.
 */
object SearchLandingPersonalizer {

    const val MAX_SECTION_ITEMS = 6
    const val MAX_RECENT_SEARCHES = 8
    const val MAX_PREFIX_SUGGESTIONS = 5
    private const val MAX_SUGGESTED_PER_ARTIST = 2

    private const val WEIGHT_RECENT = 1.5
    private const val WEIGHT_FAVORITE = 1.3
    private const val WEIGHT_PLAYLIST = 0.8

    private const val SCORE_ARTIST_AFFINITY = 2.0
    private const val SCORE_GENRE_AFFINITY = 1.5
    private const val SCORE_HISTORY_MATCH = 0.5

    private val PLACEHOLDER_VALUES = setOf(
        "unknown",
        "<unknown>",
        "unknown artist",
        "unknown album",
        "unknown genre",
        "various",
        "various artists",
        "other",
        "music",
        "audio",
        "none",
        "n/a",
        "na"
    )

    data class LandingSections(
        val recentSearches: List<String>,
        val recentlyPlayed: List<Song>,
        val favorites: List<Song>,
        val suggestedTracks: List<Song>,
        val playlistTracks: List<Song>
    )

    fun buildLandingSections(
        recentlyPlayed: List<Song>,
        favorites: List<Song>,
        playlistTracks: List<Song>,
        librarySongs: List<Song>,
        recentSearches: List<String>,
        maxItemsPerSection: Int = MAX_SECTION_ITEMS,
        maxRecentSearches: Int = MAX_RECENT_SEARCHES
    ): LandingSections {
        val cleanedHistory = recentSearches
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
            .take(maxRecentSearches)

        val seenKeys = HashSet<String>()

        // 1. Recently Played (highest priority for fast access)
        val dedupedRecent = takeUnique(recentlyPlayed, seenKeys, maxItemsPerSection)

        // 2. Favorites (exclude anything already shown in Recently Played)
        val dedupedFavorites = takeUnique(favorites, seenKeys, maxItemsPerSection)

        // 3. Suggested For You (personalized from listening habits, excludes already-shown items)
        val suggested = buildSuggestions(
            recentlyPlayed = recentlyPlayed,
            favorites = favorites,
            playlistTracks = playlistTracks,
            librarySongs = librarySongs,
            recentSearches = cleanedHistory,
            excludedKeys = seenKeys,
            limit = maxItemsPerSection
        )
        for (song in suggested) {
            seenKeys.add(canonicalKey(song))
        }

        // 4. From Your Playlists (exclude anything already shown in sections above)
        val dedupedPlaylistTracks = takeUnique(playlistTracks, seenKeys, maxItemsPerSection)

        return LandingSections(
            recentSearches = cleanedHistory,
            recentlyPlayed = dedupedRecent,
            favorites = dedupedFavorites,
            suggestedTracks = suggested,
            playlistTracks = dedupedPlaylistTracks
        )
    }

    /**
     * Builds deterministic history-based suggestions matching the user's partial query.
     * Prefix matches are ordered ahead of substring matches; recency order is preserved within each tier.
     */
    fun buildPrefixSuggestions(
        rawQuery: String,
        history: List<String>,
        maxSuggestions: Int = MAX_PREFIX_SUGGESTIONS
    ): List<String> {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty() || history.isEmpty() || maxSuggestions <= 0) return emptyList()
        val queryLower = trimmed.lowercase()

        val unique = history
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.equals(trimmed, ignoreCase = true) }
            .distinctBy { it.lowercase() }

        val prefixMatches = mutableListOf<String>()
        val containsMatches = mutableListOf<String>()

        for (entry in unique) {
            val lower = entry.lowercase()
            when {
                lower.startsWith(queryLower) -> prefixMatches.add(entry)
                lower.contains(queryLower) -> containsMatches.add(entry)
            }
        }

        return (prefixMatches + containsMatches).take(maxSuggestions)
    }

    /**
     * Deterministic canonical identity key for deduplicating songs across landing sections.
     */
    fun canonicalKey(song: Song): String {
        val pid = ProviderFormatter.canonicalProviderId(song.providerId)
        val ptid = song.providerTrackId?.trim()?.takeIf { it.isNotEmpty() }
        if (pid.isNotEmpty() && ptid != null) {
            return "prov:$pid:$ptid"
        }
        val normTitle = SearchQueryNormalizer.normalizeString(song.title)
        val normArtist = SearchQueryNormalizer.normalizeString(song.artist)
        if (normTitle.isNotEmpty() && normArtist.isNotEmpty() && normArtist !in PLACEHOLDER_VALUES) {
            return "ta:$normTitle|$normArtist"
        }
        return "id:${song.id.value}"
    }

    private fun takeUnique(
        source: List<Song>,
        seenKeys: MutableSet<String>,
        limit: Int
    ): List<Song> {
        if (source.isEmpty() || limit <= 0) return emptyList()
        val out = ArrayList<Song>(limit.coerceAtMost(source.size))
        for (song in source) {
            if (out.size >= limit) break
            val key = canonicalKey(song)
            if (seenKeys.add(key)) {
                out.add(song)
            }
        }
        return out
    }

    private fun buildSuggestions(
        recentlyPlayed: List<Song>,
        favorites: List<Song>,
        playlistTracks: List<Song>,
        librarySongs: List<Song>,
        recentSearches: List<String>,
        excludedKeys: Set<String>,
        limit: Int
    ): List<Song> {
        if (librarySongs.isEmpty() || limit <= 0) return emptyList()

        val artistAffinity = HashMap<String, Double>()
        val genreAffinity = HashMap<String, Double>()

        fun addSignals(songs: List<Song>, weight: Double) {
            for (song in songs) {
                normalizeArtist(song.artist)?.let { artist ->
                    artistAffinity[artist] = (artistAffinity[artist] ?: 0.0) + weight
                }
                for (genre in extractGenres(song)) {
                    genreAffinity[genre] = (genreAffinity[genre] ?: 0.0) + weight
                }
            }
        }

        addSignals(recentlyPlayed, WEIGHT_RECENT)
        addSignals(favorites, WEIGHT_FAVORITE)
        addSignals(playlistTracks, WEIGHT_PLAYLIST)

        val historyTokens = recentSearches
            .flatMap { SearchQueryNormalizer.tokenize(SearchQueryNormalizer.normalizeString(it)) }
            .filter { it.length >= 3 && it !in PLACEHOLDER_VALUES }
            .toSet()

        if (artistAffinity.isEmpty() && genreAffinity.isEmpty() && historyTokens.isEmpty()) {
            return emptyList()
        }

        // Exclude raw recently played, favorite, and playlist keys so "Suggested For You"
        // only surfaces fresh library tracks rather than pulling tracks out of "From Your Playlists".
        val allExcluded = HashSet<String>(
            excludedKeys.size + recentlyPlayed.size + favorites.size + playlistTracks.size
        )
        allExcluded.addAll(excludedKeys)
        recentlyPlayed.forEach { allExcluded.add(canonicalKey(it)) }
        favorites.forEach { allExcluded.add(canonicalKey(it)) }
        playlistTracks.forEach { allExcluded.add(canonicalKey(it)) }

        val maxArtist = artistAffinity.values.maxOrNull()?.coerceAtLeast(1e-6) ?: 1.0
        val maxGenre = genreAffinity.values.maxOrNull()?.coerceAtLeast(1e-6) ?: 1.0

        val candidates = ArrayList<Pair<Song, Double>>()
        val candidateKeys = HashSet<String>()

        for (song in librarySongs) {
            val key = canonicalKey(song)
            if (key in allExcluded || !candidateKeys.add(key)) continue

            val artistScore = normalizeArtist(song.artist)?.let { artist ->
                ((artistAffinity[artist] ?: 0.0) / maxArtist) * SCORE_ARTIST_AFFINITY
            } ?: 0.0

            val genreScore = extractGenres(song).maxOfOrNull { genre ->
                ((genreAffinity[genre] ?: 0.0) / maxGenre) * SCORE_GENRE_AFFINITY
            } ?: 0.0

            val historyScore = if (historyTokens.isNotEmpty()) {
                val songTokens = SearchQueryNormalizer.tokenize(
                    SearchQueryNormalizer.normalizeString("${song.title} ${song.artist}")
                )
                if (songTokens.any { it in historyTokens }) SCORE_HISTORY_MATCH else 0.0
            } else {
                0.0
            }

            val total = artistScore + genreScore + historyScore
            if (total > 0.0) {
                candidates.add(song to total)
            }
        }

        if (candidates.isEmpty()) return emptyList()

        val sorted = candidates.sortedWith(
            compareByDescending<Pair<Song, Double>> { it.second }
                .thenByDescending { it.first.dateAdded }
                .thenBy { it.first.title.lowercase() }
                .thenBy { it.first.id.value }
        )

        val selected = ArrayList<Song>(limit)
        val artistCounts = HashMap<String, Int>()
        for ((song, _) in sorted) {
            if (selected.size >= limit) break
            val artistKey = normalizeArtist(song.artist) ?: "__unknown__"
            if ((artistCounts[artistKey] ?: 0) >= MAX_SUGGESTED_PER_ARTIST) continue
            selected.add(song)
            artistCounts[artistKey] = (artistCounts[artistKey] ?: 0) + 1
        }
        return selected
    }

    private fun normalizeArtist(raw: String?): String? {
        val cleaned = raw?.trim()?.lowercase()?.replace(WHITESPACE_REGEX, " ").orEmpty()
        if (cleaned.length < 2 || cleaned in PLACEHOLDER_VALUES) return null
        return cleaned
    }

    private fun extractGenres(song: Song): List<String> {
        return song.effectiveGenres()
            .map { it.trim().lowercase() }
            .filter { it.length >= 2 && it !in PLACEHOLDER_VALUES }
            .distinct()
    }

    private val WHITESPACE_REGEX = Regex("\\s+")
}

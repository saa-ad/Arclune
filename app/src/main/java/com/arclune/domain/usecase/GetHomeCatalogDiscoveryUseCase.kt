package com.arclune.domain.usecase

import com.arclune.domain.catalog.CatalogAlbum
import com.arclune.domain.catalog.CatalogArtist
import com.arclune.domain.catalog.CatalogTrack
import com.arclune.domain.model.Song
import com.arclune.domain.provider.ProviderFormatter
import com.arclune.domain.repository.CatalogBatchResult
import com.arclune.domain.repository.CatalogProviderFailure
import com.arclune.domain.repository.CatalogRepository
import com.arclune.ui.library.CatalogCollectionRoute
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope
import javax.inject.Inject

/**
 * Orchestrates deterministic, bounded remote catalogue discovery for Home
 * without altering [PlaylistRecommendationEngine] or local library pipelines.
 */
class GetHomeCatalogDiscoveryUseCase @Inject constructor(
    private val catalogRepository: CatalogRepository
) {

    data class RemoteAlbumDiscovery(
        val album: CatalogAlbum,
        val routeId: String?,
        val providerLabel: String
    )

    data class RemoteArtistDiscovery(
        val artist: CatalogArtist,
        val routeId: String?,
        val providerLabel: String
    )

    data class RemoteTrackDiscovery(
        val track: CatalogTrack,
        val song: Song,
        val isPreviewOnly: Boolean,
        val providerLabel: String
    )

    sealed interface Status {
        data object Loaded : Status
        data class PartialFailure(val failedProviders: Map<String, CatalogProviderFailure>) : Status
        data class AllFailed(val message: String) : Status
    }

    data class DiscoveryResult(
        val seeds: List<String>,
        val albums: List<RemoteAlbumDiscovery>,
        val artists: List<RemoteArtistDiscovery>,
        val tracks: List<RemoteTrackDiscovery>,
        val status: Status
    )

    /**
     * Derives diverse, deduplicated, bounded search seeds combining both
     * favorite/recent artists AND genres (using [Song.effectiveGenres]),
     * so Home never collapses to a single repeated keyword across all shelves.
     */
    fun deriveSeeds(
        favoriteSongs: List<Song>,
        recentlyPlayed: List<Song>,
        curatedPlaylistSongs: List<Song>,
        maxSeeds: Int = DEFAULT_MAX_SEEDS,
        librarySongs: List<Song> = emptyList()
    ): List<String> {
        val safeMax = maxSeeds.coerceIn(1, DEFAULT_MAX_SEEDS)
        val seenKeys = linkedSetOf<String>()
        val collected = mutableListOf<String>()

        fun addCandidate(raw: String?): Boolean {
            if (collected.size >= safeMax) return false
            val cleaned = cleanSeedCandidate(raw) ?: return false
            val key = cleaned.lowercase()
            return if (seenKeys.add(key)) {
                collected.add(cleaned)
                true
            } else false
        }

        // Priority 1: Interleave top artists (frequency-ranked) and effective genres
        // from favorites and recent listening history for genuine variety.
        val personalSongs = (favoriteSongs + recentlyPlayed).distinctBy { it.id.value }
        val rankedArtists = (favoriteSongs + recentlyPlayed)
            .mapNotNull { extractPrimaryArtist(it.artist) }
            .groupingBy { it.lowercase() }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .map { entry ->
                (favoriteSongs + recentlyPlayed)
                    .mapNotNull { extractPrimaryArtist(it.artist) }
                    .first { it.equals(entry.key, ignoreCase = true) }
            }
        val rawPersonalGenres = personalSongs
            .flatMap { song ->
                val effective = song.genres.flatMap(::splitGenres)
                if (effective.isNotEmpty()) effective else splitGenres(song.genre)
            }
        val rankedGenres = rawPersonalGenres
            .groupingBy { it.lowercase() }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .map { entry -> rawPersonalGenres.first { it.equals(entry.key, ignoreCase = true) } }

        val maxRounds = maxOf(rankedArtists.size, rankedGenres.size)
        for (i in 0 until maxRounds) {
            if (i < rankedArtists.size) addCandidate(rankedArtists[i])
            if (collected.size >= safeMax) return collected
            if (i < rankedGenres.size) addCandidate(rankedGenres[i])
            if (collected.size >= safeMax) return collected
        }

        // Priority 2: Library / curated playlist artists and genres when history is sparse
        val secondarySongs = (curatedPlaylistSongs + librarySongs).distinctBy { it.id.value }
        val secondaryArtists = secondarySongs
            .mapNotNull { extractPrimaryArtist(it.artist) }
            .groupingBy { it.lowercase() }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .map { entry ->
                secondarySongs.mapNotNull { extractPrimaryArtist(it.artist) }
                    .first { it.equals(entry.key, ignoreCase = true) }
            }
        for (artist in secondaryArtists) {
            addCandidate(artist)
            if (collected.size >= safeMax) return collected
        }
        for (song in secondarySongs) {
            val gList = song.genres.flatMap(::splitGenres).ifEmpty { splitGenres(song.genre) }
            for (genre in gList) {
                addCandidate(genre)
                if (collected.size >= safeMax) return collected
            }
        }

        // Priority 3: Diverse deterministic fallback seeds for fresh installs / empty libraries
        if (collected.isEmpty()) {
            for (fallback in FALLBACK_SEEDS) {
                addCandidate(fallback)
                if (collected.size >= safeMax) break
            }
        }

        return collected
    }

    fun seedSignature(seeds: List<String>): String =
        seeds.joinToString("\u0000") { it.trim().lowercase() }

    suspend fun discover(seeds: List<String>): DiscoveryResult {
        val cleanSeeds = seeds
            .mapNotNull(::cleanSeedCandidate)
            .distinctBy { it.lowercase() }
            .take(DEFAULT_MAX_SEEDS)
        if (cleanSeeds.isEmpty()) {
            return DiscoveryResult(
                seeds = emptyList(),
                albums = emptyList(),
                artists = emptyList(),
                tracks = emptyList(),
                status = Status.Loaded
            )
        }

        // Spread distinct seeds across albums/artists vs fresh tracks so the same
        // single keyword doesn't clone identical content into every Home shelf.
        val albumArtistSeeds = cleanSeeds.take(2)
        val trackSeeds = if (cleanSeeds.size > 2) cleanSeeds.drop(1) else cleanSeeds

        val perSeedResults = supervisorScope {
            cleanSeeds.map { seed ->
                async {
                    val fetchAlbumArtist = seed in albumArtistSeeds
                    val fetchTracks = seed in trackSeeds
                    val albumsDeferred = async {
                        if (!fetchAlbumArtist) CatalogBatchResult<CatalogAlbum>(emptyList())
                        else safeBatchCall("albums:$seed") {
                            catalogRepository.searchAlbums(
                                query = seed,
                                limitPerProvider = ALBUM_LIMIT_PER_PROVIDER,
                                excludedProviders = HOME_EXCLUDED_PROVIDERS
                            )
                        }
                    }
                    val artistsDeferred = async {
                        if (!fetchAlbumArtist) CatalogBatchResult<CatalogArtist>(emptyList())
                        else safeBatchCall("artists:$seed") {
                            catalogRepository.searchArtists(
                                query = seed,
                                limitPerProvider = ARTIST_LIMIT_PER_PROVIDER,
                                excludedProviders = HOME_EXCLUDED_PROVIDERS
                            )
                        }
                    }
                    val tracksDeferred = async {
                        if (!fetchTracks) CatalogBatchResult<CatalogTrack>(emptyList())
                        else safeBatchCall("tracks:$seed") {
                            catalogRepository.searchTracks(
                                query = seed,
                                limit = TRACK_LIMIT_PER_SEED,
                                excludedProviders = HOME_EXCLUDED_PROVIDERS
                            )
                        }
                    }
                    Triple(
                        albumsDeferred.await(),
                        artistsDeferred.await(),
                        tracksDeferred.await()
                    )
                }
            }.awaitAll()
        }

        val albumsByKey = linkedMapOf<String, RemoteAlbumDiscovery>()
        val artistsByKey = linkedMapOf<String, RemoteArtistDiscovery>()
        val tracksByKey = linkedMapOf<String, RemoteTrackDiscovery>()
        val failedProviders = linkedMapOf<String, CatalogProviderFailure>()
        var anySuccessSignal = false

        for ((albumBatch, artistBatch, trackBatch) in perSeedResults) {
            val filteredAlbums = albumBatch.items.filterNot { isExcludedProvider(it.providerId) }
            val filteredArtists = artistBatch.items.filterNot { isExcludedProvider(it.providerId) }
            val filteredTracks = trackBatch.items.filterNot { isExcludedProvider(it.providerId) }

            if (albumBatch.succeededProviders.any { !isExcludedProvider(it) } || filteredAlbums.isNotEmpty()) {
                anySuccessSignal = true
            }
            if (artistBatch.succeededProviders.any { !isExcludedProvider(it) } || filteredArtists.isNotEmpty()) {
                anySuccessSignal = true
            }
            if (trackBatch.succeededProviders.any { !isExcludedProvider(it) } || filteredTracks.isNotEmpty()) {
                anySuccessSignal = true
            }

            albumBatch.failedProviders
                .filterKeys { !isExcludedProvider(it) }
                .forEach { (pid, failure) -> failedProviders[pid] = failure }
            artistBatch.failedProviders
                .filterKeys { !isExcludedProvider(it) }
                .forEach { (pid, failure) -> failedProviders[pid] = failure }
            trackBatch.failedProviders
                .filterKeys { !isExcludedProvider(it) }
                .forEach { (pid, failure) -> failedProviders[pid] = failure }

            for (album in filteredAlbums) {
                val pid = ProviderFormatter.canonicalProviderId(album.providerId)
                val key = "$pid:${album.providerAlbumId}"
                if (key !in albumsByKey) {
                    val routeId = CatalogCollectionRoute.albumRouteIdOrNull(
                        album = album,
                        isSupported = catalogRepository::supportsAlbumDetail
                    )
                    albumsByKey[key] = RemoteAlbumDiscovery(
                        album = album,
                        routeId = routeId,
                        providerLabel = ProviderFormatter.format(pid)
                    )
                }
            }

            for (artist in filteredArtists) {
                val pid = ProviderFormatter.canonicalProviderId(artist.providerId)
                val key = "$pid:${artist.providerArtistId}"
                if (key !in artistsByKey) {
                    val routeId = CatalogCollectionRoute.artistRouteIdOrNull(
                        artist = artist,
                        isSupported = catalogRepository::supportsArtistDetail
                    )
                    artistsByKey[key] = RemoteArtistDiscovery(
                        artist = artist,
                        routeId = routeId,
                        providerLabel = ProviderFormatter.format(pid)
                    )
                }
            }

            for (track in filteredTracks) {
                val playableSong = track.toPlayableSongOrNull() ?: continue
                val pid = ProviderFormatter.canonicalProviderId(track.providerId)
                val key = "$pid:${track.providerTrackId}"
                if (key !in tracksByKey) {
                    tracksByKey[key] = RemoteTrackDiscovery(
                        track = track,
                        song = playableSong,
                        isPreviewOnly = track.availability.isPreviewOnly,
                        providerLabel = ProviderFormatter.format(pid)
                    )
                }
            }
        }

        // Strictly cap tracks per artist to keep Home Fresh Tracks genuinely diverse
        // rather than letting one repeated artist crowd out other recommendations.
        val artistCounts = mutableMapOf<String, Int>()
        val diversifiedTracks = buildList {
            for (item in tracksByKey.values) {
                val artistKey = item.track.artist.trim().lowercase()
                val count = artistCounts[artistKey] ?: 0
                if (count < MAX_TRACKS_PER_ARTIST) {
                    add(item)
                    artistCounts[artistKey] = count + 1
                    if (size >= MAX_DISPLAY_TRACKS) break
                }
            }
        }
        val albums = albumsByKey.values.distinctBy { it.album.title.trim().lowercase() }.take(MAX_DISPLAY_ALBUMS)
        val artists = artistsByKey.values.distinctBy { it.artist.name.trim().lowercase() }.take(MAX_DISPLAY_ARTISTS)
        val tracks = diversifiedTracks
        val hasAnyItems = albums.isNotEmpty() || artists.isNotEmpty() || tracks.isNotEmpty()

        val status = when {
            failedProviders.isEmpty() -> Status.Loaded
            hasAnyItems || anySuccessSignal -> Status.PartialFailure(failedProviders)
            else -> {
                val firstMsg = failedProviders.values.firstOrNull()?.message
                    ?: "Remote catalogue is currently unavailable"
                Status.AllFailed(firstMsg)
            }
        }

        return DiscoveryResult(
            seeds = cleanSeeds,
            albums = albums,
            artists = artists,
            tracks = tracks,
            status = status
        )
    }

    private suspend fun <T> safeBatchCall(
        label: String,
        block: suspend () -> CatalogBatchResult<T>
    ): CatalogBatchResult<T> {
        return try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            CatalogBatchResult(
                items = emptyList(),
                failedProviders = mapOf(
                    label to CatalogProviderFailure(
                        providerId = label,
                        message = e.message ?: "Remote discovery failed",
                        cause = e
                    )
                )
            )
        }
    }

    private fun splitGenres(rawGenre: String?): List<String> {
        if (rawGenre.isNullOrBlank()) return emptyList()
        return rawGenre.split(',', ';', '/', '|')
            .mapNotNull(::cleanSeedCandidate)
    }

    private fun extractPrimaryArtist(rawArtist: String?): String? {
        if (rawArtist.isNullOrBlank()) return null
        val beforeFeat = rawArtist
            .split(FEAT_SPLIT_REGEX)
            .firstOrNull()
            ?.split(',', '&')
            ?.firstOrNull()
        return cleanSeedCandidate(beforeFeat)
    }

    private fun cleanSeedCandidate(raw: String?): String? {
        val collapsed = raw?.trim()?.replace(WHITESPACE_REGEX, " ").orEmpty()
        if (collapsed.length < 2) return null
        val lower = collapsed.lowercase()
        if (lower in PLACEHOLDER_TOKENS) return null
        return collapsed
    }

    private fun isExcludedProvider(providerId: String): Boolean =
        ProviderFormatter.canonicalProviderId(providerId) in HOME_EXCLUDED_PROVIDERS

    companion object {
        internal const val DEFAULT_MAX_SEEDS = 4
        internal const val ALBUM_LIMIT_PER_PROVIDER = 4
        internal const val ARTIST_LIMIT_PER_PROVIDER = 4
        internal const val TRACK_LIMIT_PER_SEED = 10
        internal const val MAX_DISPLAY_ALBUMS = 10
        internal const val MAX_DISPLAY_ARTISTS = 10
        internal const val MAX_DISPLAY_TRACKS = 12
        internal const val MAX_TRACKS_PER_ARTIST = 2

        internal val HOME_EXCLUDED_PROVIDERS = setOf("internet_archive")

        internal val FALLBACK_SEEDS = listOf(
            "indie rock",
            "alternative pop",
            "electronic chill",
            "acoustic folk"
        )

        private val WHITESPACE_REGEX = Regex("\\s+")
        private val FEAT_SPLIT_REGEX = Regex("\\s+(?:feat\\.?|ft\\.?|featuring|with|x)\\s+", RegexOption.IGNORE_CASE)

        private val PLACEHOLDER_TOKENS = setOf(
            "unknown",
            "<unknown>",
            "unknown artist",
            "unknown album",
            "various artists",
            "various",
            "other",
            "music",
            "audio",
            "none",
            "n/a",
            "na"
        )
    }
}

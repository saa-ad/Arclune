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
     * Derives deterministic, deduplicated, and bounded search seeds with strict priority:
     * 1. Meaningful genres and artists from favorites + recent listening history.
     * 2. Meaningful metadata from curated playlists when Tier 1 has fewer than [maxSeeds].
     * 3. Explicit broad discovery seeds when neither local source yields usable terms.
     */
    fun deriveSeeds(
        favoriteSongs: List<Song>,
        recentlyPlayed: List<Song>,
        curatedPlaylistSongs: List<Song>,
        maxSeeds: Int = DEFAULT_MAX_SEEDS
    ): List<String> {
        val safeMax = maxSeeds.coerceIn(1, DEFAULT_MAX_SEEDS)
        val seenKeys = linkedSetOf<String>()
        val collected = mutableListOf<String>()

        fun addCandidate(raw: String?) {
            if (collected.size >= safeMax) return
            val cleaned = cleanSeedCandidate(raw) ?: return
            val key = cleaned.lowercase()
            if (seenKeys.add(key)) {
                collected.add(cleaned)
            }
        }

        // Priority 1: Meaningful genres, then primary artists from favorites & history
        val personalSeeds = (favoriteSongs + recentlyPlayed).distinctBy { it.id.value }
        for (song in personalSeeds) {
            for (genre in splitGenres(song.genre)) {
                addCandidate(genre)
                if (collected.size >= safeMax) return collected
            }
        }
        for (song in personalSeeds) {
            addCandidate(extractPrimaryArtist(song.artist))
            if (collected.size >= safeMax) return collected
        }

        // Priority 2: Meaningful metadata from curated playlists
        for (song in curatedPlaylistSongs) {
            for (genre in splitGenres(song.genre)) {
                addCandidate(genre)
                if (collected.size >= safeMax) return collected
            }
        }
        for (song in curatedPlaylistSongs) {
            addCandidate(extractPrimaryArtist(song.artist))
            if (collected.size >= safeMax) return collected
        }

        // Priority 3: Broad deterministic fallback seeds for fresh installs / empty libraries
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

        val perSeedResults = supervisorScope {
            cleanSeeds.map { seed ->
                async {
                    val albumsDeferred = async {
                        safeBatchCall("albums:$seed") {
                            catalogRepository.searchAlbums(
                                query = seed,
                                limitPerProvider = ALBUM_LIMIT_PER_PROVIDER,
                                excludedProviders = HOME_EXCLUDED_PROVIDERS
                            )
                        }
                    }
                    val artistsDeferred = async {
                        safeBatchCall("artists:$seed") {
                            catalogRepository.searchArtists(
                                query = seed,
                                limitPerProvider = ARTIST_LIMIT_PER_PROVIDER,
                                excludedProviders = HOME_EXCLUDED_PROVIDERS
                            )
                        }
                    }
                    val tracksDeferred = async {
                        safeBatchCall("tracks:$seed") {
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

        val albums = albumsByKey.values.take(MAX_DISPLAY_ALBUMS)
        val artists = artistsByKey.values.take(MAX_DISPLAY_ARTISTS)
        val tracks = tracksByKey.values.take(MAX_DISPLAY_TRACKS)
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
        internal const val DEFAULT_MAX_SEEDS = 2
        internal const val ALBUM_LIMIT_PER_PROVIDER = 4
        internal const val ARTIST_LIMIT_PER_PROVIDER = 4
        internal const val TRACK_LIMIT_PER_SEED = 12
        internal const val MAX_DISPLAY_ALBUMS = 10
        internal const val MAX_DISPLAY_ARTISTS = 10
        internal const val MAX_DISPLAY_TRACKS = 12

        internal val HOME_EXCLUDED_PROVIDERS = setOf("internet_archive")

        internal val FALLBACK_SEEDS = listOf(
            "ambient electronic",
            "classical piano"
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

package com.arclune.ui.library

import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.core.util.TimeUtils
import com.arclune.data.sources.LocalMusicSource
import com.arclune.domain.catalog.CatalogTrack
import com.arclune.domain.catalog.TrackAvailability
import com.arclune.domain.catalog.canonical.CatalogCanonicalFactory
import com.arclune.domain.catalog.canonical.ReleaseType
import com.arclune.domain.model.Album
import com.arclune.domain.model.Artist
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.playback.PlaybackResolutionOutcome
import com.arclune.domain.playback.RecordingIdentity
import com.arclune.domain.playback.toRecordingIdentity
import com.arclune.domain.provider.ProviderFormatter
import com.arclune.domain.search.RecordingVariantClassifier
import com.arclune.domain.search.SearchQueryNormalizer
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.playback.resolution.PlaybackResolutionCoordinator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.net.URLDecoder

internal sealed interface CollectionNavigationOutcome {
    data class AlbumDetail(val routeId: String) : CollectionNavigationOutcome
    data class ArtistDetail(val routeId: String) : CollectionNavigationOutcome
    data class SearchFallback(val query: String) : CollectionNavigationOutcome
    data object Unavailable : CollectionNavigationOutcome
}

internal data class PlayerCollectionTargets(
    val songId: MediaId? = null,
    val albumId: String? = null,
    val artistId: String? = null
)

internal data class AlbumDetailSnapshot(
    val album: Album,
    val songs: List<Song>,
    val totalDurationMs: Long,
    val navigableArtistId: String?
)

data class ArtistDiscographyCategories(
    val albums: List<Album> = emptyList(),
    val singlesAndEps: List<Album> = emptyList(),
    val compilations: List<Album> = emptyList(),
    val collaborationsAndAppearances: List<Album> = emptyList(),
    val subtitlesByAlbumId: Map<String, String> = emptyMap()
) {
    val totalCount: Int
        get() = albums.size + singlesAndEps.size + compilations.size + collaborationsAndAppearances.size
}

internal data class ArtistDetailSnapshot(
    val artist: Artist,
    val artworkUri: Uri?,
    val albums: List<Album>,
    val songs: List<Song>,
    val totalDurationMs: Long,
    val appearances: List<Album> = emptyList(),
    val genres: List<String> = emptyList()
)

internal object CollectionDetailSupport {

    fun decodeRouteArg(raw: String?): String {
        val value = raw?.trim().orEmpty()
        if (value.isBlank()) return ""
        return try {
            // Preserve literal '+' characters when Navigation Compose has already decoded the argument once.
            if (value.contains('%')) {
                URLDecoder.decode(value.replace("+", "%2B"), "UTF-8").trim()
            } else {
                value
            }
        } catch (_: Exception) {
            value
        }
    }

    fun parseUriOrNull(raw: String?): Uri? {
        val trimmed = raw?.trim()?.takeIf { it.isNotBlank() } ?: return null
        return try {
            Uri.parse(trimmed)
        } catch (_: Throwable) {
            null
        }
    }

    fun toDetailTrackEntry(
        track: CatalogTrack,
        index: Int,
        scopeKeyPrefix: String = track.providerId
    ): AlbumDetailTrackEntry {
        val playableSong = track.toPlayableSongOrNull()
        val label = when (track.availability) {
            is TrackAvailability.MetadataOnly -> "Metadata only"
            is TrackAvailability.Unavailable -> "Unavailable"
            is TrackAvailability.PreviewAvailable -> "Preview"
            is TrackAvailability.Downloaded -> "Downloaded"
            is TrackAvailability.LocalDevice -> "On device"
            is TrackAvailability.Streamable -> null
        }
        return AlbumDetailTrackEntry(
            song = playableSong,
            catalogTrack = track,
            key = "$scopeKeyPrefix:${track.providerTrackId}:$index",
            title = track.title,
            artist = track.artist,
            trackNumber = track.trackNumber,
            discNumber = track.discNumber,
            durationMs = track.durationMs,
            isPlayable = playableSong != null,
            isPreviewOnly = track.availability.isPreviewOnly,
            availabilityLabel = label
        )
    }

    fun deriveAlbumDetailSnapshot(songs: List<Song>, albumId: String): AlbumDetailSnapshot? {
        if (albumId.isBlank() || songs.isEmpty()) return null
        val matchingSongs = LocalMusicSource.sortAlbumSongs(
            songs.filter { LocalMusicSource.canonicalAlbumId(it).value == albumId }
        )
        if (matchingSongs.isEmpty()) return null

        val title = matchingSongs.firstNotNullOfOrNull { song ->
            LocalMusicSource.normalizeMetadataName(song.album, "").takeIf { it.isNotBlank() }
        } ?: "Unknown Album"
        val displayArtist = LocalMusicSource.resolveAlbumOwnerDisplay(matchingSongs.first())
        val artworkUri = matchingSongs.firstNotNullOfOrNull { it.artworkUri }
        val year = matchingSongs.asSequence()
            .map { it.year }
            .filter { it > 0 }
            .maxOrNull() ?: 0

        val album = Album(
            id = MediaId(albumId),
            title = title,
            artist = displayArtist,
            songCount = matchingSongs.size,
            artworkUri = artworkUri,
            year = year
        )
        val totalDurationMs = TimeUtils.sumKnownDurationsMs(matchingSongs.map { it.durationMs })
        val navigableArtistId = resolveNavigableArtistId(
            attributedOwner = displayArtist,
            allSongs = songs
        )

        return AlbumDetailSnapshot(
            album = album,
            songs = matchingSongs,
            totalDurationMs = totalDurationMs,
            navigableArtistId = navigableArtistId
        )
    }

    /**
     * Resolves a clickable artist destination only when the album's owner attribution
     * is non-placeholder AND resolves to a real artist collection via [LocalMusicSource.canonicalArtistId].
     * Prevents dead destinations for compilations (e.g. "Various Artists") or missing tags.
     */
    fun resolveNavigableArtistId(attributedOwner: String, allSongs: List<Song>): String? {
        val cleaned = LocalMusicSource.normalizeMetadataName(attributedOwner, "")
        if (cleaned.isBlank()) return null
        val candidateId = LocalMusicSource.canonicalArtistId(cleaned)
        val hasArtistTracks = allSongs.any { LocalMusicSource.canonicalArtistId(it.artist) == candidateId }
        return if (hasArtistTracks) candidateId.value else null
    }

    fun deriveArtistDetailSnapshot(songs: List<Song>, artistId: String): ArtistDetailSnapshot? {
        if (artistId.isBlank() || songs.isEmpty()) return null
        val matchingSongs = LocalMusicSource.sortArtistSongs(
            songs.filter { LocalMusicSource.canonicalArtistId(it.artist).value == artistId }
        )
        if (matchingSongs.isEmpty()) return null

        val displayName = matchingSongs.firstNotNullOfOrNull { song ->
            LocalMusicSource.normalizeMetadataName(song.artist, "").takeIf { it.isNotBlank() }
        } ?: "Unknown Artist"
        val artworkUri = matchingSongs.firstNotNullOfOrNull { it.artworkUri }
        val sortedAlbums = sortArtistAlbums(LocalMusicSource.deriveAlbums(matchingSongs))
        val primaryAlbumIds = sortedAlbums.mapTo(HashSet()) { it.id.value }
        val displayGenres = matchingSongs.flatMap { song ->
            song.genres.ifEmpty { listOfNotNull(song.genre) }
        }.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        val appearances = deriveArtistAppearances(
            allSongs = songs,
            primaryArtistName = displayName,
            primaryAlbumIds = primaryAlbumIds
        )
        val artist = Artist(
            id = MediaId(artistId),
            name = displayName,
            songCount = matchingSongs.size,
            albumCount = sortedAlbums.size
        )
        val totalDurationMs = TimeUtils.sumKnownDurationsMs(matchingSongs.map { it.durationMs })

        return ArtistDetailSnapshot(
            artist = artist,
            artworkUri = artworkUri,
            albums = sortedAlbums,
            songs = matchingSongs,
            totalDurationMs = totalDurationMs,
            appearances = appearances,
            genres = displayGenres
        )
    }

    fun categorizeArtistReleases(
        releases: List<Album>,
        appearances: List<Album> = emptyList(),
        collectionTypesById: Map<String, String?> = emptyMap()
    ): ArtistDiscographyCategories {
        val albums = mutableListOf<Album>()
        val singlesAndEps = mutableListOf<Album>()
        val compilations = mutableListOf<Album>()
        val subtitles = linkedMapOf<String, String>()

        releases.forEach { album ->
            val explicitType = collectionTypesById[album.id.value]
            val edition = CatalogCanonicalFactory.classifyReleaseEdition(
                title = album.title,
                collectionType = explicitType
            )
            val titleIndicatesEp = Regex("""(?i)\bEP\b""").containsMatchIn(album.title)
            val titleIndicatesSingle = Regex("""(?i)\bSingle\b""").containsMatchIn(album.title)
            val effectiveType = when {
                edition.releaseType != ReleaseType.UNKNOWN -> edition.releaseType
                titleIndicatesEp -> ReleaseType.EP
                titleIndicatesSingle -> ReleaseType.SINGLE
                else -> ReleaseType.ALBUM
            }
            val trackLabel = if (album.songCount == 1) "1 track" else "${album.songCount} tracks"
            val detailLabel = when (effectiveType) {
                ReleaseType.SINGLE -> if (album.songCount > 0) "Single • $trackLabel" else "Single"
                ReleaseType.EP -> if (album.songCount > 0) "EP • $trackLabel" else "EP"
                ReleaseType.COMPILATION -> if (album.songCount > 0) "Compilation • $trackLabel" else "Compilation"
                ReleaseType.ALBUM, ReleaseType.UNKNOWN -> edition.editionTag?.let { "$it • $trackLabel" } ?: trackLabel
            }
            subtitles[album.id.value] = buildReleaseCardSubtitle(album.year, detailLabel)
            when (effectiveType) {
                ReleaseType.COMPILATION -> compilations += album
                ReleaseType.SINGLE, ReleaseType.EP -> singlesAndEps += album
                ReleaseType.ALBUM, ReleaseType.UNKNOWN -> albums += album
            }
        }

        val appearanceIds = linkedSetOf<String>()
        val filteredAppearances = appearances.filter { appearance ->
            appearanceIds.add(appearance.id.value)
        }.onEach { appearance ->
            subtitles[appearance.id.value] = buildReleaseCardSubtitle(appearance.year, "Appearance")
        }

        return ArtistDiscographyCategories(
            albums = albums,
            singlesAndEps = singlesAndEps,
            compilations = compilations,
            collaborationsAndAppearances = sortArtistAlbums(filteredAppearances),
            subtitlesByAlbumId = subtitles
        )
    }

    fun buildReleaseCardSubtitle(year: Int, typeLabel: String): String {
        return listOfNotNull(
            year.takeIf { it > 0 }?.toString(),
            typeLabel.takeIf { it.isNotBlank() }
        ).joinToString(" • ")
    }

    fun deriveArtistAppearances(
        allSongs: List<Song>,
        primaryArtistName: String,
        primaryAlbumIds: Set<String>
    ): List<Album> {
        val cleanArtist = primaryArtistName.trim()
        if (CatalogCanonicalFactory.isPlaceholderName(cleanArtist)) return emptyList()
        val tokenRegex = Regex("""(?i)(?:^|[\s,&/;]|feat\.?|ft\.?|with\s)${Regex.escape(cleanArtist)}(?:$|[\s,&/;)])""")
        val matchingSongs = allSongs.filter { song ->
            val albumId = LocalMusicSource.canonicalAlbumId(song).value
            if (albumId in primaryAlbumIds) return@filter false
            val songArtist = song.artist.trim()
            !songArtist.equals(cleanArtist, ignoreCase = true) && tokenRegex.containsMatchIn(songArtist)
        }
        return LocalMusicSource.deriveAlbums(matchingSongs)
    }

    fun findLocalAlternateEditions(
        allSongs: List<Song>,
        currentAlbum: Album
    ): List<Album> {
        if (allSongs.isEmpty() || CatalogCanonicalFactory.isPlaceholderName(currentAlbum.title)) {
            return emptyList()
        }
        val baseTitle = normalizeBaseReleaseTitle(currentAlbum.title)
        if (baseTitle.isBlank()) return emptyList()
        val cleanOwner = LocalMusicSource.normalizeMetadataName(currentAlbum.artist, "")
        return sortArtistAlbums(
            LocalMusicSource.deriveAlbums(allSongs).filter { candidate ->
                candidate.id != currentAlbum.id &&
                    normalizeBaseReleaseTitle(candidate.title).equals(baseTitle, ignoreCase = true) &&
                    LocalMusicSource.normalizeMetadataName(candidate.artist, "").equals(cleanOwner, ignoreCase = true)
            }
        )
    }

    fun normalizeBaseReleaseTitle(rawTitle: String): String {
        return rawTitle
            .replace(
                Regex("""(?i)\s*[\(\[]\s*(?:deluxe|expanded|remaster(?:ed)?(?:\s+\d{4})?|anniversary|collector'?s|live|acoustic|instrumental|bonus\s+track|edition|version)[^\)\]]*[\)\]]"""),
                ""
            )
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    fun sortCatalogTracksForAlbum(tracks: List<CatalogTrack>): List<CatalogTrack> {
        if (tracks.size <= 1) return tracks
        val distinctDiscs = tracks.asSequence()
            .map { it.discNumber }
            .filter { it > 0 }
            .distinct()
            .take(2)
            .count()
        val isSingleDiscCuratedPlaylist = distinctDiscs <= 1 &&
            tracks.all { it.discNumber <= 0 && ProviderFormatter.canonicalProviderId(it.providerId) == "audius" }
        if (isSingleDiscCuratedPlaylist) return tracks
        return tracks.withIndex()
            .sortedWith(
                compareBy<IndexedValue<CatalogTrack>>(
                    { it.value.discNumber.takeIf { d -> d > 0 } ?: 1 },
                    { it.value.trackNumber.takeIf { t -> t > 0 } ?: Int.MAX_VALUE },
                    { it.index }
                )
            )
            .map { it.value }
    }

    /**
     * Selects popular artist tracks using studio/playable/popularity signals rather than
     * blindly taking the first N raw items or duplicating alternate versions of the same title.
     */
    fun rankPopularTracks(
        tracks: List<AlbumDetailTrackEntry>,
        catalogTracksByKey: Map<String, CatalogTrack> = emptyMap(),
        limit: Int = 10
    ): List<AlbumDetailTrackEntry> {
        if (tracks.size <= 1) return tracks.take(limit)
        val scored = tracks.mapIndexed { idx, entry ->
            val catalog = catalogTracksByKey[entry.key]
            val variant = RecordingVariantClassifier.classify(entry.title, entry.artist)
            val playCountHint = catalog?.let {
                // Higher rank for explicitly full-playable originals and earlier provider popularity order.
                0L
            } ?: 0L
            var score = (tracks.size - idx).toDouble() * 0.5 + playCountHint.toDouble()
            if (entry.isPlayable && !entry.isPreviewOnly) score += 25.0
            else if (entry.isPlayable) score += 10.0
            if (!variant.hasAlternateRecordingVariant) score += 18.0
            if (variant.isKaraoke || variant.isInstrumental || variant.isTribute) score -= 40.0
            Triple(entry, variant.normalizedCleanedTitle.ifBlank { SearchQueryNormalizer.normalizeString(entry.title) }, score)
        }
        val selected = mutableListOf<AlbumDetailTrackEntry>()
        val seenNormalizedTitles = hashSetOf<String>()
        for ((entry, normTitle, _) in scored.sortedByDescending { it.third }) {
            if (seenNormalizedTitles.add(normTitle)) {
                selected += entry
                if (selected.size >= limit) break
            }
        }
        if (selected.size < limit) {
            val usedKeys = selected.mapTo(hashSetOf()) { it.key }
            for (entry in tracks) {
                if (entry.key !in usedKeys) {
                    selected += entry
                    if (selected.size >= limit) break
                }
            }
        }
        return selected
    }

    fun sortArtistAlbums(albums: List<Album>): List<Album> {
        return albums.sortedWith(
            compareBy<Album> { if (it.year > 0) 0 else 1 }
                .thenByDescending { it.year }
                .thenBy { it.title.lowercase() }
                .thenBy { it.artist.lowercase() }
                .thenBy { it.id.value }
        )
    }

    private val activePlayTokens = java.util.WeakHashMap<CoroutineScope, Long>()
    private val activePlayJobs = java.util.WeakHashMap<CoroutineScope, kotlinx.coroutines.Job>()
    private val nextPlayToken = java.util.concurrent.atomic.AtomicLong(0L)

    private fun launchGuardedCollectionAction(
        scope: CoroutineScope,
        block: suspend (isCurrent: () -> Boolean) -> Unit
    ) {
        val token = nextPlayToken.incrementAndGet()
        synchronized(activePlayJobs) {
            activePlayJobs[scope]?.cancel()
            // Publish token BEFORE launch so eager dispatchers (Main.immediate / Unconfined) see it immediately.
            activePlayTokens[scope] = token
        }
        val job = scope.launch {
            val isCurrent = {
                synchronized(activePlayJobs) {
                    activePlayTokens[scope] == token
                }
            }
            try {
                block(isCurrent)
            } finally {
                synchronized(activePlayJobs) {
                    if (activePlayTokens[scope] == token) {
                        activePlayJobs.remove(scope)
                    }
                }
            }
        }
        synchronized(activePlayJobs) {
            if (activePlayTokens[scope] == token && job.isActive) {
                activePlayJobs[scope] = job
            }
        }
    }

    fun launchCollectionSongPlay(
        scope: CoroutineScope,
        playSongUseCase: PlaySongUseCase,
        song: Song,
        collectionSongs: List<Song>,
        resolutionCoordinator: PlaybackResolutionCoordinator? = null,
        explicitIdentity: RecordingIdentity? = null,
        context: com.arclune.domain.model.PlaybackContext = com.arclune.domain.model.PlaybackContext.None
    ) {
        launchGuardedCollectionAction(scope) { isCurrent ->
            val identity = explicitIdentity ?: song.toRecordingIdentity()
            val shouldResolveFull = song.isPreviewOnly && resolutionCoordinator != null
            if (shouldResolveFull) {
                resolutionCoordinator?.startResolution(identity, scope)
            }
            val selectedIndex = collectionSongs.indexOfFirst { it.id == song.id }
            val queue = if (selectedIndex >= 0) {
                collectionSongs
            } else {
                listOf(song)
            }
            val targetSong = if (!song.isPreviewOnly &&
                song.providerId == "ytm" &&
                song.uri == android.net.Uri.EMPTY &&
                resolutionCoordinator != null
            ) {
                playSongUseCase.beginExternalResolution(song)
                val outcome = resolutionCoordinator.resolveForPlayback(identity)
                if (!isCurrent()) return@launchGuardedCollectionAction
                (outcome as? PlaybackResolutionOutcome.Resolved)?.song ?: song
            } else {
                song
            }
            if (!isCurrent()) return@launchGuardedCollectionAction
            val updatedQueue = if (selectedIndex >= 0) {
                queue.toMutableList().apply { this[selectedIndex] = targetSong }
            } else {
                listOf(targetSong)
            }
            val effectiveIndex = if (selectedIndex >= 0) selectedIndex else 0
            if (context.type != com.arclune.domain.model.PlaybackContextType.NONE) {
                playSongUseCase(targetSong, updatedQueue, context, selectedIndex = effectiveIndex)
            } else {
                playSongUseCase(targetSong, updatedQueue)
            }
        }
    }

    fun launchCollectionPlayAll(
        scope: CoroutineScope,
        playSongUseCase: PlaySongUseCase,
        collectionSongs: List<Song>,
        resolutionCoordinator: PlaybackResolutionCoordinator? = null,
        catalogTracks: Map<String, CatalogTrack> = emptyMap(),
        context: com.arclune.domain.model.PlaybackContext = com.arclune.domain.model.PlaybackContext.None
    ) {
        val first = collectionSongs.firstOrNull() ?: return
        if (first.isPreviewOnly && resolutionCoordinator != null) {
            launchGuardedCollectionAction(scope) { isCurrent ->
                playSongUseCase.beginExternalResolution(first)
                val identity = catalogTracks.values
                    .firstOrNull { it.providerTrackId == first.providerTrackId && it.providerId == first.providerId }
                    ?.toRecordingIdentity()
                    ?: first.toRecordingIdentity()
                val outcome = resolutionCoordinator.resolveForPlayback(identity)
                if (!isCurrent()) return@launchGuardedCollectionAction
                val targetSong = (outcome as? PlaybackResolutionOutcome.Resolved)?.song ?: first
                val queue = collectionSongs.toMutableList().apply { this[0] = targetSong }
                if (context.type != com.arclune.domain.model.PlaybackContextType.NONE) {
                    playSongUseCase(targetSong, queue, context, selectedIndex = 0)
                } else {
                    playSongUseCase(targetSong, queue)
                }
            }
            return
        }
        launchCollectionSongPlay(
            scope = scope,
            playSongUseCase = playSongUseCase,
            song = first,
            collectionSongs = collectionSongs,
            context = context
        )
    }

    fun launchCollectionShuffle(
        scope: CoroutineScope,
        playSongUseCase: PlaySongUseCase,
        collectionSongs: List<Song>,
        resolutionCoordinator: PlaybackResolutionCoordinator? = null,
        catalogTracks: Map<String, CatalogTrack> = emptyMap(),
        context: com.arclune.domain.model.PlaybackContext = com.arclune.domain.model.PlaybackContext.None
    ) {
        if (collectionSongs.isEmpty()) return
        launchGuardedCollectionAction(scope) { isCurrent ->
            val startIdx = collectionSongs.indices.random()
            val startSong = collectionSongs[startIdx]
            if (startSong.isPreviewOnly && resolutionCoordinator != null) {
                playSongUseCase.beginExternalResolution(startSong)
                val identity = catalogTracks.values
                    .firstOrNull { it.providerTrackId == startSong.providerTrackId && it.providerId == startSong.providerId }
                    ?.toRecordingIdentity()
                    ?: startSong.toRecordingIdentity()
                val outcome = resolutionCoordinator.resolveForPlayback(identity)
                if (!isCurrent()) return@launchGuardedCollectionAction
                val resolvedStart = (outcome as? PlaybackResolutionOutcome.Resolved)?.song ?: startSong
                val queue = collectionSongs.mapIndexed { idx, s -> if (idx == startIdx) resolvedStart else s }
                playSongUseCase.playShuffled(queue, startIndex = startIdx, context = context)
            } else {
                playSongUseCase.playShuffled(collectionSongs, startIndex = startIdx, context = context)
            }
        }
    }

    /**
     * Resolves canonical Album and Artist detail destinations for [song].
     *
     * Resolution rules (metadata provenance kept independent from playback source):
     * - Metadata provenance IDs (`metadataAlbumId`/`metadataArtistId` paired with their owning
     *   metadata provider, or `providerAlbumId`/`providerArtistId` on `providerId`) resolve directly
     *   for device, downloaded, remote-stream, AND preview tracks (`SongSource.PREVIEW`).
     * - Saved/downloaded tracks present in [librarySongs] that also carry supported remote refs
     *   encode as `arclune_canon:` tokens carrying both remote catalog lookup and offline local fallback.
     * - Purely local tracks resolve deterministically to local SHA-16 album/artist IDs.
     * - Preview or transient stream tracks without resolvable provider collection IDs return null targets
     *   instead of falsely matching unrelated local files by display text.
     */
    fun resolvePlayerCollectionTargets(
        song: Song?,
        librarySongs: List<Song>,
        isAlbumProviderSupported: (String) -> Boolean = CatalogCollectionRoute::isKnownAlbumDetailSupported,
        isArtistProviderSupported: (String) -> Boolean = CatalogCollectionRoute::isKnownArtistDetailSupported
    ): PlayerCollectionTargets {
        if (song == null) {
            return PlayerCollectionTargets(songId = null)
        }

        val collectionPid = song.metadataProvenance?.fieldProvenance?.collectionIdsProviderId
            ?.trim()?.takeIf { it.isNotBlank() }

        val albumMetaId = song.metadataAlbumId?.trim()?.takeIf { it.isNotBlank() }
            ?: song.providerAlbumId?.trim()?.takeIf { it.isNotBlank() }
        val albumMetaPid = when {
            !song.metadataAlbumId.isNullOrBlank() ->
                collectionPid ?: song.metadataProviderId ?: song.providerId
            !song.providerAlbumId.isNullOrBlank() -> song.providerId
            else -> null
        }

        val artistMetaId = song.metadataArtistId?.trim()?.takeIf { it.isNotBlank() }
            ?: song.providerArtistId?.trim()?.takeIf { it.isNotBlank() }
        val artistMetaPid = when {
            !song.metadataArtistId.isNullOrBlank() ->
                collectionPid ?: song.metadataProviderId ?: song.providerId
            !song.providerArtistId.isNullOrBlank() -> song.providerId
            else -> null
        }

        val remoteAlbumRoute = CatalogCollectionRoute.albumRouteIdOrNull(
            providerId = albumMetaPid,
            providerAlbumId = albumMetaId,
            isSupported = isAlbumProviderSupported
        )
        val remoteArtistRoute = CatalogCollectionRoute.artistRouteIdOrNull(
            providerId = artistMetaPid,
            providerArtistId = artistMetaId,
            isSupported = isArtistProviderSupported
        )

        var localAlbumId: String? = null
        var localArtistId: String? = null

        if (song.source != SongSource.PREVIEW && librarySongs.isNotEmpty()) {
            val matchingSong = librarySongs.firstOrNull { candidate ->
                candidate.id == song.id || (
                    !song.providerId.isNullOrBlank() &&
                        !song.providerTrackId.isNullOrBlank() &&
                        ProviderFormatter.isSameProvider(candidate.providerId, song.providerId) &&
                        candidate.providerTrackId.equals(song.providerTrackId, ignoreCase = true)
                    ) || (
                    !song.metadataProviderId.isNullOrBlank() &&
                        !song.metadataTrackId.isNullOrBlank() &&
                        ProviderFormatter.isSameProvider(candidate.effectiveMetadataProviderId, song.metadataProviderId) &&
                        candidate.effectiveMetadataTrackId.equals(song.metadataTrackId, ignoreCase = true)
                    )
            }
            if (matchingSong != null) {
                val candidateAlbumId = LocalMusicSource.canonicalAlbumId(matchingSong).value
                localAlbumId = candidateAlbumId.takeIf { id ->
                    librarySongs.any { LocalMusicSource.canonicalAlbumId(it).value == id }
                }

                val cleanedArtist = LocalMusicSource.normalizeMetadataName(matchingSong.artist, "")
                if (cleanedArtist.isNotBlank()) {
                    val candidateArtistId = LocalMusicSource.canonicalArtistId(cleanedArtist).value
                    localArtistId = candidateArtistId.takeIf { id ->
                        librarySongs.any { LocalMusicSource.canonicalArtistId(it.artist).value == id }
                    }
                }
            }
        }

        val resolvedAlbumId = when {
            localAlbumId != null && remoteAlbumRoute != null ->
                CatalogCollectionRoute.canonicalAlbumRouteIdOrNull(
                    localId = localAlbumId,
                    providerId = albumMetaPid,
                    providerAlbumId = albumMetaId,
                    isSupported = isAlbumProviderSupported
                ) ?: remoteAlbumRoute
            else -> remoteAlbumRoute ?: localAlbumId
        }

        val resolvedArtistId = when {
            localArtistId != null && remoteArtistRoute != null ->
                CatalogCollectionRoute.canonicalArtistRouteIdOrNull(
                    localId = localArtistId,
                    providerId = artistMetaPid,
                    providerArtistId = artistMetaId,
                    isSupported = isArtistProviderSupported
                ) ?: remoteArtistRoute
            else -> remoteArtistRoute ?: localArtistId
        }

        return PlayerCollectionTargets(
            songId = song.id,
            albumId = resolvedAlbumId,
            artistId = resolvedArtistId
        )
    }

    /**
     * Resolves an Artist click from an artist display name (e.g., Activity Top Artists podium)
     * against the unified library + saved catalog tracks, returning either a shared
     * [CollectionNavigationOutcome.ArtistDetail] route or a deliberate fallback.
     */
    fun resolveArtistDestinationForName(
        artistName: String?,
        librarySongs: List<Song>,
        isArtistProviderSupported: (String) -> Boolean = CatalogCollectionRoute::isKnownArtistDetailSupported
    ): CollectionNavigationOutcome {
        val cleaned = LocalMusicSource.normalizeMetadataName(artistName, "")
        if (cleaned.isBlank() || com.arclune.domain.catalog.canonical.CatalogCanonicalFactory.isPlaceholderName(cleaned)) {
            return CollectionNavigationOutcome.Unavailable
        }
        val candidateLocalId = LocalMusicSource.canonicalArtistId(cleaned).value
        val matchingSongs = librarySongs.filter {
            LocalMusicSource.canonicalArtistId(it.artist).value == candidateLocalId
        }
        if (matchingSongs.isEmpty()) {
            return CollectionNavigationOutcome.SearchFallback(cleaned)
        }
        val remotePair = matchingSongs.firstNotNullOfOrNull { song ->
            val pid = if (!song.metadataArtistId.isNullOrBlank()) {
                song.metadataProvenance?.fieldProvenance?.collectionIdsProviderId
                    ?: song.metadataProviderId
                    ?: song.providerId
            } else {
                song.providerId
            }
            val aid = song.metadataArtistId?.takeIf { it.isNotBlank() }
                ?: song.providerArtistId?.takeIf { it.isNotBlank() }
            if (!pid.isNullOrBlank() && !aid.isNullOrBlank() && isArtistProviderSupported(pid)) {
                pid to aid
            } else {
                null
            }
        }
        val routeId = if (remotePair != null) {
            CatalogCollectionRoute.canonicalArtistRouteIdOrNull(
                localId = candidateLocalId,
                providerId = remotePair.first,
                providerArtistId = remotePair.second,
                isSupported = isArtistProviderSupported
            ) ?: candidateLocalId
        } else {
            candidateLocalId
        }
        return CollectionNavigationOutcome.ArtistDetail(routeId)
    }
}

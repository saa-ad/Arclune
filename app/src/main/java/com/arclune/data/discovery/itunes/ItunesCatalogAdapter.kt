package com.arclune.data.discovery.itunes

import com.arclune.domain.catalog.AlbumDetailCapable
import com.arclune.domain.catalog.AlbumSearchCapable
import com.arclune.domain.catalog.ArtistAlbumsCapable
import com.arclune.domain.catalog.ArtistDetailCapable
import com.arclune.domain.catalog.ArtistSearchCapable
import com.arclune.domain.catalog.ArtistTracksCapable
import com.arclune.domain.catalog.CatalogAlbum
import com.arclune.domain.catalog.CatalogArtist
import com.arclune.domain.catalog.CatalogCursor
import com.arclune.domain.catalog.CatalogPage
import com.arclune.domain.catalog.CatalogResult
import com.arclune.domain.catalog.CatalogTrack
import com.arclune.domain.catalog.TrackAvailability
import kotlinx.coroutines.CancellationException
import retrofit2.HttpException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Catalogue browse adapter over the existing Apple iTunes Search & Lookup API.
 *
 * Strictly enforces preview-only iTunes playback rules: tracks with a non-blank
 * preview URL expose [TrackAvailability.PreviewAvailable]; tracks without a preview
 * expose [TrackAvailability.MetadataOnly]. iTunes tracks are never Streamable
 * and never downloadable.
 */
@Singleton
class ItunesCatalogAdapter @Inject constructor(
    private val api: ItunesApiService
) : AlbumSearchCapable,
    AlbumDetailCapable,
    ArtistSearchCapable,
    ArtistDetailCapable,
    ArtistAlbumsCapable,
    ArtistTracksCapable {

    override val providerId: String = "itunes"

    override suspend fun searchAlbums(
        query: String,
        limit: Int,
        offset: Int
    ): CatalogResult<List<CatalogAlbum>> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return CatalogResult.Success(emptyList())

        val boundedLimit = limit.coerceIn(1, MAX_LIMIT)
        val boundedOffset = offset.coerceAtLeast(0)

        return executeSafe("searchAlbums") {
            val response = api.searchCatalog(
                term = trimmed,
                media = "music",
                entity = "album",
                limit = boundedLimit,
                offset = boundedOffset
            )
            val albums = response.results.mapNotNull { dto -> mapToCatalogAlbum(dto) }
            CatalogResult.Success(albums)
        }
    }

    override suspend fun getAlbum(providerAlbumId: String): CatalogResult<CatalogAlbum> {
        val trimmedId = providerAlbumId.trim()
        if (trimmedId.isEmpty()) return CatalogResult.NotFound(providerId, providerAlbumId)

        return executeSafe("getAlbum($trimmedId)") {
            val response = api.lookup(
                id = trimmedId,
                media = "music",
                entity = "song",
                limit = MAX_LIMIT
            )
            if (response.results.isEmpty()) {
                return@executeSafe CatalogResult.NotFound(providerId, trimmedId)
            }

            val collectionDto = response.results.firstOrNull { dto ->
                dto.wrapperType.equals("collection", ignoreCase = true) ||
                    (dto.collectionId?.toString() == trimmedId && dto.trackId == null)
            }
            val songDtos = response.results.filter { dto ->
                dto.trackId != null &&
                    dto.wrapperType.equals("track", ignoreCase = true) &&
                    (dto.kind.isNullOrBlank() || dto.kind.equals("song", ignoreCase = true))
            }

            val headerAlbum = collectionDto?.let { mapToCatalogAlbum(it) }
                ?: deriveAlbumFromTracks(trimmedId, songDtos)
                ?: return@executeSafe CatalogResult.NotFound(providerId, trimmedId)

            val orderedTracks = songDtos
                .mapNotNull { dto -> mapToCatalogTrack(dto) }
                .sortedWith(TRACK_ORDER_COMPARATOR)

            CatalogResult.Success(
                headerAlbum.copy(
                    trackCount = headerAlbum.trackCount.takeIf { it > 0 } ?: orderedTracks.size,
                    tracks = orderedTracks
                )
            )
        }
    }

    override suspend fun searchArtists(
        query: String,
        limit: Int,
        offset: Int
    ): CatalogResult<List<CatalogArtist>> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return CatalogResult.Success(emptyList())

        val boundedLimit = limit.coerceIn(1, MAX_LIMIT)
        val boundedOffset = offset.coerceAtLeast(0)

        return executeSafe("searchArtists") {
            val response = api.searchCatalog(
                term = trimmed,
                media = "music",
                entity = "musicArtist",
                limit = boundedLimit,
                offset = boundedOffset
            )
            val artists = response.results.mapNotNull { dto -> mapToCatalogArtist(dto) }
            CatalogResult.Success(artists)
        }
    }

    override suspend fun getArtist(providerArtistId: String): CatalogResult<CatalogArtist> {
        val trimmedId = providerArtistId.trim()
        if (trimmedId.isEmpty()) return CatalogResult.NotFound(providerId, providerArtistId)

        return executeSafe("getArtist($trimmedId)") {
            val response = api.lookup(
                id = trimmedId,
                media = "music",
                entity = "album",
                limit = DEFAULT_ARTIST_ALBUMS_LIMIT
            )
            if (response.results.isEmpty()) {
                return@executeSafe CatalogResult.NotFound(providerId, trimmedId)
            }

            val artistDto = response.results.firstOrNull { dto ->
                dto.wrapperType.equals("artist", ignoreCase = true) ||
                    (dto.artistId?.toString() == trimmedId && dto.collectionId == null && dto.trackId == null)
            }
            val albums = response.results
                .filter { dto ->
                    dto.wrapperType.equals("collection", ignoreCase = true) ||
                        (dto.collectionId != null && dto.trackId == null)
                }
                .mapNotNull { dto -> mapToCatalogAlbum(dto) }

            val baseArtist = artistDto?.let { mapToCatalogArtist(it) }
                ?: albums.firstOrNull()?.let { firstAlbum ->
                    CatalogArtist(
                        providerId = providerId,
                        providerArtistId = trimmedId,
                        name = firstAlbum.artist,
                        genres = firstAlbum.genres
                    )
                }
                ?: return@executeSafe CatalogResult.NotFound(providerId, trimmedId)

            CatalogResult.Success(baseArtist.copy(albums = albums))
        }
    }

    override suspend fun getArtistAlbums(
        providerArtistId: String,
        limit: Int,
        offset: Int
    ): CatalogResult<List<CatalogAlbum>> {
        val trimmedId = providerArtistId.trim()
        if (trimmedId.isEmpty()) return CatalogResult.NotFound(providerId, providerArtistId)

        val boundedLimit = limit.coerceIn(1, MAX_LIMIT)
        val boundedOffset = offset.coerceAtLeast(0)

        return executeSafe("getArtistAlbums($trimmedId)") {
            val response = api.lookup(
                id = trimmedId,
                media = "music",
                entity = "album",
                limit = boundedLimit,
                offset = boundedOffset
            )
            if (response.results.isEmpty()) {
                return@executeSafe if (boundedOffset == 0) {
                    CatalogResult.NotFound(providerId, trimmedId)
                } else {
                    CatalogResult.Success(emptyList())
                }
            }

            val albums = response.results
                .filter { dto ->
                    dto.wrapperType.equals("collection", ignoreCase = true) ||
                        (dto.collectionId != null && dto.trackId == null)
                }
                .mapNotNull { dto -> mapToCatalogAlbum(dto) }
            CatalogResult.Success(albums)
        }
    }

    override suspend fun getArtistAlbumsPage(
        providerArtistId: String,
        limit: Int,
        cursor: CatalogCursor?
    ): CatalogResult<CatalogPage<CatalogAlbum>> {
        if (cursor == CatalogCursor.End) return CatalogResult.Success(CatalogPage(emptyList()))
        if (cursor != null && cursor !is CatalogCursor.Offset) {
            return CatalogResult.Unsupported(providerId, "getArtistAlbumsPage")
        }
        val boundedLimit = limit.coerceIn(1, DEFAULT_ARTIST_ALBUMS_LIMIT)
        val boundedOffset = (cursor as? CatalogCursor.Offset)?.offset?.coerceAtLeast(0) ?: 0
        val trimmedId = providerArtistId.trim()
        if (trimmedId.isEmpty()) return CatalogResult.NotFound(providerId, providerArtistId)

        return executeSafe("getArtistAlbumsPage($trimmedId)") {
            val response = api.lookup(
                id = trimmedId,
                media = "music",
                entity = "album",
                limit = boundedLimit,
                offset = boundedOffset
            )
            if (response.results.isEmpty()) {
                return@executeSafe if (boundedOffset == 0) {
                    CatalogResult.NotFound(providerId, trimmedId)
                } else {
                    CatalogResult.Success(CatalogPage(emptyList()))
                }
            }
            val albums = response.results
                .filter { dto ->
                    dto.wrapperType.equals("collection", ignoreCase = true) ||
                        (dto.collectionId != null && dto.trackId == null)
                }
                .mapNotNull { dto -> mapToCatalogAlbum(dto) }
            val hasMore = albums.isNotEmpty() && (albums.size >= boundedLimit || response.results.size >= boundedLimit)
            CatalogResult.Success(
                CatalogPage(
                    items = albums,
                    nextCursor = if (hasMore) CatalogCursor.Offset(boundedOffset + albums.size) else null,
                    hasMore = hasMore
                )
            )
        }
    }

    override suspend fun getArtistTracks(
        providerArtistId: String,
        limit: Int,
        offset: Int
    ): CatalogResult<List<CatalogTrack>> {
        val trimmedId = providerArtistId.trim()
        if (trimmedId.isEmpty()) return CatalogResult.NotFound(providerId, providerArtistId)

        val boundedLimit = limit.coerceIn(1, MAX_LIMIT)
        val boundedOffset = offset.coerceAtLeast(0)

        return executeSafe("getArtistTracks($trimmedId)") {
            val response = api.lookup(
                id = trimmedId,
                media = "music",
                entity = "song",
                limit = boundedLimit,
                offset = boundedOffset
            )
            if (response.results.isEmpty()) {
                return@executeSafe if (boundedOffset == 0) {
                    CatalogResult.NotFound(providerId, trimmedId)
                } else {
                    CatalogResult.Success(emptyList())
                }
            }

            val tracks = response.results
                .filter { dto ->
                    dto.trackId != null &&
                        dto.wrapperType.equals("track", ignoreCase = true) &&
                        (dto.kind.isNullOrBlank() || dto.kind.equals("song", ignoreCase = true))
                }
                .mapNotNull { dto -> mapToCatalogTrack(dto) }
            CatalogResult.Success(tracks)
        }
    }

    override suspend fun getArtistTracksPage(
        providerArtistId: String,
        limit: Int,
        cursor: CatalogCursor?
    ): CatalogResult<CatalogPage<CatalogTrack>> {
        if (cursor == CatalogCursor.End) return CatalogResult.Success(CatalogPage(emptyList()))
        if (cursor != null && cursor !is CatalogCursor.Offset) {
            return CatalogResult.Unsupported(providerId, "getArtistTracksPage")
        }
        val boundedLimit = limit.coerceIn(1, DEFAULT_ARTIST_ALBUMS_LIMIT)
        val boundedOffset = (cursor as? CatalogCursor.Offset)?.offset?.coerceAtLeast(0) ?: 0
        val trimmedId = providerArtistId.trim()
        if (trimmedId.isEmpty()) return CatalogResult.NotFound(providerId, providerArtistId)

        return executeSafe("getArtistTracksPage($trimmedId)") {
            val response = api.lookup(
                id = trimmedId,
                media = "music",
                entity = "song",
                limit = boundedLimit,
                offset = boundedOffset
            )
            if (response.results.isEmpty()) {
                return@executeSafe if (boundedOffset == 0) {
                    CatalogResult.NotFound(providerId, trimmedId)
                } else {
                    CatalogResult.Success(CatalogPage(emptyList()))
                }
            }
            val tracks = response.results
                .filter { dto ->
                    dto.trackId != null &&
                        dto.wrapperType.equals("track", ignoreCase = true) &&
                        (dto.kind.isNullOrBlank() || dto.kind.equals("song", ignoreCase = true))
                }
                .mapNotNull { dto -> mapToCatalogTrack(dto) }
            val hasMore = tracks.isNotEmpty() && (tracks.size >= boundedLimit || response.results.size >= boundedLimit)
            CatalogResult.Success(
                CatalogPage(
                    items = tracks,
                    nextCursor = if (hasMore) CatalogCursor.Offset(boundedOffset + tracks.size) else null,
                    hasMore = hasMore
                )
            )
        }
    }

    private suspend inline fun <T> executeSafe(
        operation: String,
        crossinline block: suspend () -> CatalogResult<T>
    ): CatalogResult<T> {
        return try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpException) {
            val code = e.code()
            val message = if (code == 429 || code == 403) {
                "iTunes rate limited during $operation (HTTP $code)"
            } else {
                "iTunes HTTP $code during $operation"
            }
            CatalogResult.Error(providerId, message, e)
        } catch (e: Exception) {
            CatalogResult.Error(providerId, e.message ?: "iTunes $operation failed", e)
        }
    }

    private fun mapToCatalogAlbum(dto: ItunesTrackDto): CatalogAlbum? {
        if (dto.wrapperType != null && !dto.wrapperType.equals("collection", ignoreCase = true)) {
            return null
        }
        val albumId = dto.collectionId?.takeIf { it > 0L }?.toString() ?: return null
        val title = dto.collectionName?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val artist = dto.artistName?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val releaseDate = dto.releaseDate?.trim()?.takeIf { it.isNotBlank() }

        return CatalogAlbum(
            providerId = providerId,
            providerAlbumId = albumId,
            title = title,
            artist = artist,
            providerArtistId = dto.artistId?.takeIf { it > 0L }?.toString(),
            artworkUrl = upgradeArtwork(dto.artworkUrl100),
            year = releaseDate?.take(4)?.toIntOrNull() ?: 0,
            trackCount = dto.trackCount?.takeIf { it > 0 } ?: 0,
            genres = listOfNotNull(dto.primaryGenreName?.trim()?.takeIf { it.isNotBlank() }),
            releaseDate = releaseDate,
            collectionType = dto.collectionType?.trim()?.takeIf { it.isNotBlank() }
        )
    }

    private fun deriveAlbumFromTracks(
        albumId: String,
        songs: List<ItunesTrackDto>
    ): CatalogAlbum? {
        val sample = songs.firstOrNull() ?: return null
        val title = sample.collectionName?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val artist = sample.artistName?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val releaseDate = sample.releaseDate?.trim()?.takeIf { it.isNotBlank() }

        return CatalogAlbum(
            providerId = providerId,
            providerAlbumId = albumId,
            title = title,
            artist = artist,
            providerArtistId = sample.artistId?.takeIf { it > 0L }?.toString(),
            artworkUrl = upgradeArtwork(sample.artworkUrl100),
            year = releaseDate?.take(4)?.toIntOrNull() ?: 0,
            trackCount = sample.trackCount?.takeIf { it > 0 } ?: songs.size,
            genres = listOfNotNull(sample.primaryGenreName?.trim()?.takeIf { it.isNotBlank() }),
            releaseDate = releaseDate,
            collectionType = sample.collectionType?.trim()?.takeIf { it.isNotBlank() }
        )
    }

    private fun mapToCatalogArtist(dto: ItunesTrackDto): CatalogArtist? {
        if (dto.wrapperType != null && !dto.wrapperType.equals("artist", ignoreCase = true)) {
            return null
        }
        val artistId = dto.artistId?.takeIf { it > 0L }?.toString() ?: return null
        val name = dto.artistName?.trim()?.takeIf { it.isNotBlank() } ?: return null

        return CatalogArtist(
            providerId = providerId,
            providerArtistId = artistId,
            name = name,
            artworkUrl = upgradeArtwork(dto.artworkUrl100),
            genres = listOfNotNull(dto.primaryGenreName?.trim()?.takeIf { it.isNotBlank() })
        )
    }

    private fun mapToCatalogTrack(dto: ItunesTrackDto): CatalogTrack? {
        val trackId = dto.trackId?.takeIf { it > 0L }?.toString() ?: return null
        val title = dto.trackName?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val artist = dto.artistName?.trim()?.takeIf { it.isNotBlank() } ?: return null

        val preview = dto.previewUrl?.trim()?.takeIf { it.isNotBlank() }
        val availability = if (preview != null) {
            TrackAvailability.PreviewAvailable(preview)
        } else {
            TrackAvailability.MetadataOnly
        }
        val releaseDate = dto.releaseDate?.trim()?.takeIf { it.isNotBlank() }

        return CatalogTrack(
            providerId = providerId,
            providerTrackId = trackId,
            title = title,
            artist = artist,
            album = dto.collectionName?.trim().orEmpty(),
            durationMs = dto.trackTimeMillis?.takeIf { it > 0L } ?: 0L,
            artworkUrl = upgradeArtwork(dto.artworkUrl100),
            trackNumber = dto.trackNumber?.takeIf { it > 0 } ?: 0,
            discNumber = dto.discNumber?.takeIf { it > 0 } ?: 0,
            year = releaseDate?.take(4)?.toIntOrNull() ?: 0,
            genres = listOfNotNull(dto.primaryGenreName?.trim()?.takeIf { it.isNotBlank() }),
            providerAlbumId = dto.collectionId?.takeIf { it > 0L }?.toString(),
            providerArtistId = dto.artistId?.takeIf { it > 0L }?.toString(),
            availability = availability,
            downloadSupported = false,
            isrc = dto.isrc?.trim()?.takeIf { it.isNotBlank() }
        )
    }

    private fun upgradeArtwork(rawUrl: String?): String? =
        rawUrl?.trim()?.takeIf { it.isNotBlank() }?.replace("100x100bb", "600x600bb")

    private companion object {
        const val MAX_LIMIT = 200
        const val DEFAULT_ARTIST_ALBUMS_LIMIT = 50

        val TRACK_ORDER_COMPARATOR = compareBy<CatalogTrack>(
            { if (it.discNumber > 0) it.discNumber else Int.MAX_VALUE },
            { if (it.trackNumber > 0) it.trackNumber else Int.MAX_VALUE },
            { it.title.lowercase() },
            { it.providerTrackId }
        )
    }
}

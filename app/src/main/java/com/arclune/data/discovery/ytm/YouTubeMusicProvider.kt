package com.arclune.data.discovery.ytm

import com.arclune.core.common.Result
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
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.provider.DownloadInfo
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderTrack
import com.arclune.domain.provider.StreamResolutionResult
import com.arclune.domain.provider.TypedStreamResolutionCapable
import kotlinx.coroutines.CancellationException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * YouTube Music catalogue and full-track playback provider backed by [YouTubeMusicClient]
 * and [YouTubeMusicStreamResolver].
 *
 * Uses stable `ytm:<videoId>` handles rather than persisting expiring googlevideo URLs.
 */
@Singleton
class YouTubeMusicProvider @Inject constructor(
    private val client: YouTubeMusicClient,
    private val streamResolver: YouTubeMusicStreamResolver
) : MusicProvider,
    AlbumSearchCapable,
    AlbumDetailCapable,
    ArtistSearchCapable,
    ArtistDetailCapable,
    ArtistAlbumsCapable,
    ArtistTracksCapable,
    TypedStreamResolutionCapable {

    override val providerId: String = ID
    override val providerName: String = "YouTube Music"

    override suspend fun search(query: String, limit: Int): Result<List<ProviderTrack>> {
        return try {
            val songs = client.searchSongs(query, limit)
            Result.Success(songs.map { it.toProviderTrack() })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.Error(e)
        }
    }

    override suspend fun getTrack(trackId: String): Result<ProviderTrack?> {
        return try {
            val cleanId = trackId.removePrefix("ytm:").trim()
            val item = client.getTrackMetadata(cleanId)
            Result.Success(item?.toProviderTrack())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.Error(e)
        }
    }

    override suspend fun getPlaybackCapability(track: ProviderTrack): PlaybackCapability {
        return when (val outcome = resolvePlaybackCapability(track)) {
            is StreamResolutionResult.Success -> outcome.capability
            is StreamResolutionResult.PreviewOnly -> outcome.capability
            StreamResolutionResult.Unavailable,
            is StreamResolutionResult.RetryableError -> PlaybackCapability.NotPlayable
        }
    }

    override suspend fun resolvePlaybackCapability(track: ProviderTrack): StreamResolutionResult {
        val videoId = track.providerTrackId.removePrefix("ytm:").trim()
        if (videoId.isBlank()) return StreamResolutionResult.Unavailable
        return when (val outcome = streamResolver.resolveStreamOutcome(videoId)) {
            is YouTubeMusicClient.YtmStreamOutcome.Resolved -> {
                if (outcome.stream.url.isNotBlank()) {
                    StreamResolutionResult.Success(
                        PlaybackCapability.FullPlayback(YouTubeMusicStreamResolver.buildLazyUriString(videoId))
                    )
                } else {
                    StreamResolutionResult.Unavailable
                }
            }
            YouTubeMusicClient.YtmStreamOutcome.Unavailable -> StreamResolutionResult.Unavailable
            is YouTubeMusicClient.YtmStreamOutcome.RetryableError ->
                StreamResolutionResult.RetryableError(outcome.reason, outcome.httpCode)
        }
    }

    fun invalidateStream(videoId: String?) {
        val cleanId = videoId?.removePrefix("ytm:")?.trim()?.takeIf { it.isNotBlank() } ?: return
        streamResolver.invalidate(cleanId)
    }

    override suspend fun getDownloadCapability(track: ProviderTrack): DownloadCapability {
        val videoId = track.providerTrackId.removePrefix("ytm:").trim()
        if (videoId.isBlank()) return DownloadCapability.NotDownloadable
        return when (val outcome = streamResolver.resolveStreamOutcome(videoId)) {
            is YouTubeMusicClient.YtmStreamOutcome.Resolved -> {
                if (outcome.stream.url.isBlank()) return DownloadCapability.NotDownloadable
                val ext = if (outcome.stream.mimeType.contains("webm", ignoreCase = true)) ".webm" else ".m4a"
                val safeArtist = track.artist.trim().ifBlank { providerName }
                val safeTitle = track.title.trim().ifBlank { videoId }
                DownloadCapability.Downloadable(
                    // Store stable lazy handle in Room rather than expiring googlevideo URLs.
                    sourceUrl = YouTubeMusicStreamResolver.buildLazyUriString(videoId),
                    fileName = "$safeArtist - $safeTitle$ext",
                    totalBytes = null
                )
            }
            YouTubeMusicClient.YtmStreamOutcome.Unavailable,
            is YouTubeMusicClient.YtmStreamOutcome.RetryableError -> DownloadCapability.NotDownloadable
        }
    }

    override suspend fun getStreamUrl(track: ProviderTrack): Result<String?> {
        return when (val cap = getPlaybackCapability(track)) {
            is PlaybackCapability.FullPlayback -> Result.Success(cap.streamUrl)
            else -> Result.Success(null)
        }
    }

    override suspend fun getDownloadInfo(track: ProviderTrack): Result<DownloadInfo?> {
        return when (val cap = getDownloadCapability(track)) {
            is DownloadCapability.Downloadable -> {
                val format = if (cap.fileName.endsWith(".webm", ignoreCase = true)) {
                    "audio/webm"
                } else {
                    "audio/mp4"
                }
                Result.Success(
                    DownloadInfo(
                        sourceUrl = cap.sourceUrl,
                        fileName = cap.fileName,
                        totalBytes = cap.totalBytes,
                        format = format
                    )
                )
            }
            DownloadCapability.NotDownloadable -> Result.Success(null)
        }
    }

    override suspend fun searchAlbums(
        query: String,
        limit: Int,
        offset: Int
    ): CatalogResult<List<CatalogAlbum>> {
        if (offset > 0) return CatalogResult.Success(emptyList())
        return try {
            val albums = client.searchAlbums(query, limit).map { it.toCatalogAlbum() }
            CatalogResult.Success(albums)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            CatalogResult.Error(ID, e.message ?: "YouTube Music album search failed", e)
        }
    }

    override suspend fun getAlbum(providerAlbumId: String): CatalogResult<CatalogAlbum> {
        return try {
            val detail = client.getAlbumDetail(providerAlbumId)
                ?: return CatalogResult.NotFound(ID, providerAlbumId)
            CatalogResult.Success(
                detail.album.toCatalogAlbum(
                    tracks = detail.tracks.map { it.toCatalogTrack() }
                ).copy(
                    tracksNextCursor = detail.continuationToken?.let { CatalogCursor.Token(it) }
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            CatalogResult.Error(ID, e.message ?: "YouTube Music album lookup failed", e)
        }
    }

    override suspend fun getAlbumTracksPage(
        providerAlbumId: String,
        limit: Int,
        cursor: CatalogCursor?
    ): CatalogResult<CatalogPage<CatalogTrack>> {
        if (cursor == CatalogCursor.End) return CatalogResult.Success(CatalogPage(emptyList()))
        return try {
            val token = (cursor as? CatalogCursor.Token)?.token
            val detail = client.getAlbumDetail(providerAlbumId, token)
                ?: return CatalogResult.NotFound(ID, providerAlbumId)
            val next = detail.continuationToken?.let { CatalogCursor.Token(it) }
            CatalogResult.Success(
                CatalogPage(
                    items = detail.tracks.map { it.toCatalogTrack() },
                    nextCursor = next,
                    totalCount = detail.tracks.size,
                    hasMore = next != null
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            CatalogResult.Error(ID, e.message ?: "YouTube Music album tracks failed", e)
        }
    }

    override suspend fun searchArtists(
        query: String,
        limit: Int,
        offset: Int
    ): CatalogResult<List<CatalogArtist>> {
        if (offset > 0) return CatalogResult.Success(emptyList())
        return try {
            val artists = client.searchArtists(query, limit).map { it.toCatalogArtist() }
            CatalogResult.Success(artists)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            CatalogResult.Error(ID, e.message ?: "YouTube Music artist search failed", e)
        }
    }

    override suspend fun getArtist(providerArtistId: String): CatalogResult<CatalogArtist> {
        return try {
            val detail = client.getArtistDetail(providerArtistId)
                ?: return CatalogResult.NotFound(ID, providerArtistId)
            val combinedReleases = (detail.albums + detail.singles).distinctBy { it.browseId }
            CatalogResult.Success(
                CatalogArtist(
                    providerId = ID,
                    providerArtistId = detail.artist.browseId,
                    name = detail.artist.name,
                    artworkUrl = detail.artist.artworkUrl,
                    albums = combinedReleases.map { it.toCatalogAlbum() },
                    topTracks = detail.topTracks.map { it.toCatalogTrack() },
                    bio = detail.bio
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            CatalogResult.Error(ID, e.message ?: "YouTube Music artist lookup failed", e)
        }
    }

    override suspend fun getArtistAlbums(
        providerArtistId: String,
        limit: Int,
        offset: Int
    ): CatalogResult<List<CatalogAlbum>> {
        if (offset > 0) return CatalogResult.Success(emptyList())
        return try {
            val detail = client.getArtistDetail(providerArtistId)
                ?: return CatalogResult.Success(emptyList())
            val combined = (detail.albums + detail.singles)
                .distinctBy { it.browseId }
                .take(limit.coerceAtLeast(1))
                .map { it.toCatalogAlbum() }
            CatalogResult.Success(combined)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            CatalogResult.Error(ID, e.message ?: "YouTube Music artist albums failed", e)
        }
    }

    override suspend fun getArtistTracks(
        providerArtistId: String,
        limit: Int,
        offset: Int
    ): CatalogResult<List<CatalogTrack>> {
        return when (val page = getArtistTracksPage(providerArtistId, limit, null)) {
            is CatalogResult.Success -> CatalogResult.Success(page.data.items.take(limit.coerceAtLeast(1)))
            is CatalogResult.Error -> page
            is CatalogResult.NotFound -> page
            is CatalogResult.Unsupported -> page
        }
    }

    override suspend fun getArtistTracksPage(
        providerArtistId: String,
        limit: Int,
        cursor: CatalogCursor?
    ): CatalogResult<CatalogPage<CatalogTrack>> {
        if (cursor == CatalogCursor.End) return CatalogResult.Success(CatalogPage(emptyList()))
        return try {
            val tokenStr = (cursor as? CatalogCursor.Token)?.token
            val page = when {
                tokenStr != null && tokenStr.startsWith("songs:") -> {
                    val payload = tokenStr.removePrefix("songs:")
                    val parts = payload.split("|", limit = 2)
                    client.getBrowseTracksPage(browseId = parts[0], params = parts.getOrNull(1))
                }
                tokenStr != null -> {
                    client.getBrowseTracksPage(browseId = providerArtistId, continuationToken = tokenStr)
                }
                else -> {
                    val detail = client.getArtistDetail(providerArtistId)
                    if (detail?.allSongsBrowseId != null) {
                        client.getBrowseTracksPage(browseId = detail.allSongsBrowseId, params = detail.allSongsParams)
                    } else {
                        YtmPage(items = detail?.topTracks.orEmpty(), continuationToken = null)
                    }
                }
            }
            val next = page.continuationToken?.let { CatalogCursor.Token(it) }
            CatalogResult.Success(
                CatalogPage(
                    items = page.items.map { it.toCatalogTrack() },
                    nextCursor = next,
                    hasMore = next != null
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            CatalogResult.Error(ID, e.message ?: "YouTube Music artist tracks failed", e)
        }
    }

    private fun YtmTrackItem.toProviderTrack(): ProviderTrack = ProviderTrack(
        providerId = ID,
        providerTrackId = videoId,
        title = title,
        artist = artist,
        album = album,
        artworkUrl = artworkUrl,
        durationMs = durationMs,
        capabilities = listOf("STREAM", "DOWNLOAD"),
        trackNumber = trackNumber,
        discNumber = discNumber,
        providerAlbumId = albumBrowseId,
        providerArtistId = artistBrowseId,
        extra = buildMap {
            put("videoId", videoId)
            put("capabilities", "STREAM,DOWNLOAD")
            albumBrowseId?.let { put("album_id", it) }
            artistBrowseId?.let { put("artist_id", it) }
        }
    )

    private fun YtmTrackItem.toCatalogTrack(): CatalogTrack = CatalogTrack(
        providerId = ID,
        providerTrackId = videoId,
        title = title,
        artist = artist,
        album = album.orEmpty(),
        durationMs = durationMs,
        artworkUrl = artworkUrl,
        trackNumber = trackNumber,
        discNumber = discNumber,
        year = year,
        providerAlbumId = albumBrowseId,
        providerArtistId = artistBrowseId,
        availability = TrackAvailability.Streamable(streamResolvable = true),
        downloadSupported = true
    )

    private fun YtmAlbumItem.toCatalogAlbum(tracks: List<CatalogTrack> = emptyList()): CatalogAlbum = CatalogAlbum(
        providerId = ID,
        providerAlbumId = browseId,
        title = title,
        artist = artist,
        providerArtistId = artistBrowseId,
        artworkUrl = artworkUrl,
        year = year,
        trackCount = tracks.size,
        tracks = tracks,
        collectionType = collectionType
    )

    private fun YtmArtistItem.toCatalogArtist(): CatalogArtist = CatalogArtist(
        providerId = ID,
        providerArtistId = browseId,
        name = name,
        artworkUrl = artworkUrl
    )

    companion object {
        const val ID = "ytm"
    }
}

package com.arclune.domain.usecase

import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.data.sources.SavedProviderTrackDataSource
import com.arclune.domain.catalog.CatalogProvenanceExtras
import com.arclune.domain.catalog.toExtraMap
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.provider.ProviderFormatter
import com.arclune.domain.provider.ProviderTrack
import com.arclune.domain.repository.MusicRepository
import javax.inject.Inject

/**
 * Gives a played song its full library lifecycle, regardless of audio source.
 *
 * Streaming persists the song's **metadata/identity/lifecycle, never its
 * audio file**: a transient remote stream (`full:` / `online:` id) with provider
 * identity is ensured as a saved provider track (idempotent per
 * provider identity — replaying never duplicates), and history is recorded
 * against the stable `saved_<id>` so Recently Played, Artist → Songs and
 * Album → Songs resolve through the same unified-library paths as
 * downloaded songs. Library songs (device/download/saved) record as-is.
 *
 * Preview songs are returned untouched without persisting to saved tracks or history.
 * Safe to invoke repeatedly for the same song. All database work happens
 * inside [SavedProviderTrackDataSource]/[MusicRepository] on their own
 * background dispatchers — never on the caller's thread.
 *
 * @return the stable history id that was recorded (or `song.id` untouched for previews).
 */
class PersistStreamedSongUseCase @Inject constructor(
    private val savedProviderTrackDataSource: SavedProviderTrackDataSource,
    private val musicRepository: MusicRepository
) {
    suspend operator fun invoke(song: Song): MediaId {
        if (song.isPreviewOnly) {
            return song.id
        }
        val historyId = if (song.isTransientStream) {
            val savedId = savedProviderTrackDataSource.saveTrack(song.toProviderTrack())
            MediaId("saved_$savedId")
        } else {
            song.id
        }
        musicRepository.recordRecentlyPlayed(historyId)
        return historyId
    }
}

/**
 * Transient stream playback: Discover/Search builds `full:<provider>:<id>`
 * and `online:<provider>:<id>` songs that exist only in the queue (either
 * pre-resolved or carrying [Uri.EMPTY] for lazy resolution). Preview-only tracks
 * (`SongSource.PREVIEW` / `preview:` prefix) are never treated as full persistable streams.
 */
internal val Song.isTransientStream: Boolean
    get() = isTransientRemote

/**
 * Carries the played song's metadata into a persistable provider
 * track. Mirrors the fallback mapping used when bookmarking
 * Discover items: stable identity plus display metadata; the live
 * stream URL is preserved when the queue song already holds an
 * authorized remote URL so later resolution has a fallback.
 */
internal fun Song.toProviderTrack(): ProviderTrack {
    val rawProvider = providerId ?: ""
    val provider = ProviderFormatter.canonicalProviderId(rawProvider).ifBlank { rawProvider }
    val trackId = providerTrackId ?: ""
    val cleanGenres = effectiveGenres()
    val isPreview = isPreviewOnly
    val remoteStream = uri.takeIf { it != Uri.EMPTY }?.toString()
        ?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
    val normalizedIsrc = isrc?.trim()?.takeIf { it.isNotBlank() }
    return ProviderTrack(
        providerId = provider,
        providerTrackId = trackId,
        title = title,
        artist = artist,
        album = album.takeIf { it.isNotBlank() },
        artworkUrl = artworkUri?.toString(),
        durationMs = durationMs,
        previewUrl = if (isPreview) remoteStream else null,
        genres = cleanGenres,
        releaseDate = year.takeIf { it > 0 }?.toString(),
        streamUri = if (isPreview) null else remoteStream,
        isrc = normalizedIsrc,
        extra = buildMap {
            metadataProvenance?.let { putAll(it.toExtraMap()) }
            if (isPreview) {
                put("is_preview_only", "true")
                remoteStream?.let { put("previewUrl", it) }
            } else {
                remoteStream?.let {
                    put("streamUri", it)
                    put("streamUrl", it)
                    put("audioUrl", it)
                }
            }
            normalizedIsrc?.let { put("isrc", it) }
            if (trackNumber > 0) put("track_number", trackNumber.toString())
            if (discNumber > 0) put("disc_number", discNumber.toString())
            if (cleanGenres.isNotEmpty()) put("genres", cleanGenres.joinToString(","))
            if (year > 0) put("release_date", year.toString())
            language?.takeIf { it.isNotBlank() }?.let { put("language", it) }
            providerAlbumId?.takeIf { it.isNotBlank() }?.let { put("album_id", it) }
            providerArtistId?.takeIf { it.isNotBlank() }?.let { put("artist_id", it) }
            metadataProviderId?.takeIf { it.isNotBlank() }?.let { put(CatalogProvenanceExtras.METADATA_PROVIDER, it) }
            metadataTrackId?.takeIf { it.isNotBlank() }?.let { put(CatalogProvenanceExtras.METADATA_TRACK_ID, it) }
            metadataAlbumId?.takeIf { it.isNotBlank() }?.let { put(CatalogProvenanceExtras.METADATA_ALBUM_ID, it) }
            metadataArtistId?.takeIf { it.isNotBlank() }?.let { put(CatalogProvenanceExtras.METADATA_ARTIST_ID, it) }
            if (provider.isNotBlank()) putIfAbsent(CatalogProvenanceExtras.PLAYBACK_PROVIDER, provider)
            if (trackId.isNotBlank()) putIfAbsent(CatalogProvenanceExtras.PLAYBACK_TRACK_ID, trackId)
        },
        trackNumber = trackNumber,
        discNumber = discNumber,
        language = language?.takeIf { it.isNotBlank() },
        providerAlbumId = providerAlbumId?.takeIf { it.isNotBlank() },
        providerArtistId = providerArtistId?.takeIf { it.isNotBlank() }
    )
}

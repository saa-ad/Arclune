package com.arclune.domain.usecase

import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.data.sources.SavedProviderTrackDataSource
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.provider.ProviderTrack
import com.arclune.domain.repository.MusicRepository
import javax.inject.Inject

/**
 * Gives a played song its full library lifecycle, regardless of audio source.
 *
 * Streaming persists the song's **metadata/identity/lifecycle, never its
 * audio file**: a transient stream (`full:`/`preview:` id) with provider
 * identity is ensured as a saved provider track (idempotent per
 * provider identity — replaying never duplicates), and history is recorded
 * against the stable `saved_<id>` so Recently Played, Artist → Songs and
 * Album → Songs resolve through the same unified-library paths as
 * downloaded songs. Library songs (device/download/saved) record as-is.
 *
 * Preview songs are returned untouched; callers exclude them from history.
 * Safe to invoke repeatedly for the same song. All database work happens
 * inside [SavedProviderTrackDataSource]/[MusicRepository] on their own
 * background dispatchers — never on the caller's thread.
 *
 * @return the stable history id that was recorded.
 */
class PersistStreamedSongUseCase @Inject constructor(
    private val savedProviderTrackDataSource: SavedProviderTrackDataSource,
    private val musicRepository: MusicRepository
) {
    suspend operator fun invoke(song: Song): MediaId {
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
 * Transient stream playback: Discover builds `full:<provider>:<id>`
 * (and `preview:<provider>:<id>`) songs that exist only in the queue.
 * They carry provider identity but no library row.
 */
internal val Song.isTransientStream: Boolean
    get() {
        if (!providerId.isNullOrBlank() && !providerTrackId.isNullOrBlank()) {
            val id = this.id.value
            if (id.startsWith("full:") || id.startsWith("preview:")) return true
        }
        return false
    }

/**
 * Carries the played song's metadata into a persistable provider
 * track. Mirrors the fallback mapping used when bookmarking
 * Discover items: stable identity plus display metadata; the live
 * stream URL is preserved when the queue song already holds an
 * authorized remote URL so later resolution has a fallback.
 */
internal fun Song.toProviderTrack(): ProviderTrack {
    val provider = providerId ?: ""
    val trackId = providerTrackId ?: ""
    val remoteStream = uri.takeIf { it != Uri.EMPTY }?.toString()
        ?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
    return ProviderTrack(
        providerId = provider,
        providerTrackId = trackId,
        title = title,
        artist = artist,
        album = album.takeIf { it.isNotBlank() },
        artworkUrl = artworkUri?.toString(),
        durationMs = durationMs,
        previewUrl = null,
        streamUri = remoteStream,
        extra = buildMap {
            remoteStream?.let {
                put("streamUri", it)
                put("streamUrl", it)
                put("audioUrl", it)
            }
        }
    )
}

package com.arclune.domain.usecase

import com.arclune.core.model.MediaId
import com.arclune.data.sources.SavedProviderTrackDataSource
import com.arclune.domain.provider.ProviderTrack
import com.arclune.domain.repository.MusicRepository
import javax.inject.Inject

/**
 * Adds any [ProviderTrack] (downloaded or streamed-only) to a user playlist.
 *
 * PLAYLIST MEMBERSHIP != DOWNLOAD STATE: the track is first persisted to the
 * app-owned `saved_provider_tracks` table (stable identity
 * `provider + providerTrackId`, deduped by [SavedProviderTrackDataSource]), then
 * the stable `saved_<id>` reference is inserted into the playlist via the normal
 * [MusicRepository.addSongToPlaylist] path. No download is required, no duplicate
 * playlist rows are created for non-local tracks, and the same playlist/queue/
 * playback pipeline serves downloaded and streamed items seamlessly.
 *
 * Returns the persisted library [MediaId] (`saved_<entityId>`).
 */
class AddProviderTrackToPlaylistUseCase @Inject constructor(
    private val savedTrackDataSource: SavedProviderTrackDataSource,
    private val musicRepository: MusicRepository
) {
    suspend operator fun invoke(playlistId: Long, track: ProviderTrack): MediaId {
        val savedEntityId = savedTrackDataSource.saveTrack(track)
        val songId = MediaId("saved_$savedEntityId")
        musicRepository.addSongToPlaylist(playlistId, songId)
        return songId
    }
}

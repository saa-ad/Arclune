package com.arclune.domain.usecase

import com.arclune.core.model.MediaId
import com.arclune.data.sources.SavedProviderTrackDataSource
import com.arclune.domain.provider.ProviderTrack
import com.arclune.domain.repository.MusicRepository
import javax.inject.Inject

/**
 * Favorites any [ProviderTrack] regardless of download state.
 *
 * FAVORITE STATE != DOWNLOAD STATE: the track is first persisted to the
 * app-owned `saved_provider_tracks` table (stable identity
 * `provider + providerTrackId`), then the stable `saved_<id>` reference is
 * ensured in the Favorites store. A non-downloaded favorite remains playable
 * through normal streaming resolution; a downloaded favorite keeps playing
 * locally. Unfavoriting (via [com.arclune.domain.repository.MusicRepository.toggleFavorite])
 * removes only the favorite row — never the underlying track or other playlist
 * memberships.
 *
 * Returns the persisted library [MediaId] (`saved_<entityId>`). Unlike a raw
 * toggle, this never accidentally unfavorites an already-favorited track.
 */
class FavoriteProviderTrackUseCase @Inject constructor(
    private val savedTrackDataSource: SavedProviderTrackDataSource,
    private val musicRepository: MusicRepository
) {
    suspend operator fun invoke(track: ProviderTrack): MediaId {
        val savedEntityId = savedTrackDataSource.saveTrack(track)
        val songId = MediaId("saved_$savedEntityId")
        if (!musicRepository.isFavorite(songId)) {
            musicRepository.toggleFavorite(songId)
        }
        return songId
    }
}

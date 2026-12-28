package com.arclune.domain.usecase

import com.arclune.core.model.MediaId
import com.arclune.domain.model.Song
import com.arclune.domain.repository.MusicRepository

/**
 * Shared favorite and playlist persistence router used by Home and Collection Detail
 * surfaces so transient remote streams (`online:`) persist through
 * [FavoriteProviderTrackUseCase] / [AddProviderTrackToPlaylistUseCase] while
 * preview-only tracks (`preview:` / `SongSource.PREVIEW`) never promote into
 * saved full library tracks.
 */
internal object RemoteSongLibraryActions {

    suspend fun toggleFavorite(
        song: Song,
        musicRepository: MusicRepository,
        toggleFavoriteUseCase: ToggleFavoriteUseCase,
        favoriteProviderTrackUseCase: FavoriteProviderTrackUseCase?,
        knownFavoriteIds: Set<MediaId> = emptySet()
    ): Boolean {
        if (song.isPreviewOnly) return false

        if (song.isTransientRemote && favoriteProviderTrackUseCase != null) {
            val currentlyFavorite = song.matchesFavoriteIds(knownFavoriteIds) ||
                musicRepository.isFavorite(song.id)
            if (currentlyFavorite) {
                return toggleFavoriteUseCase(song.id)
            }
            favoriteProviderTrackUseCase(song.toProviderTrack())
            return true
        }
        return toggleFavoriteUseCase(song.id)
    }

    suspend fun addSongToPlaylist(
        playlistId: Long,
        song: Song,
        addSongToPlaylistUseCase: AddSongToPlaylistUseCase,
        addProviderTrackToPlaylistUseCase: AddProviderTrackToPlaylistUseCase?
    ) {
        if (song.isPreviewOnly) return

        if (song.isTransientRemote && addProviderTrackToPlaylistUseCase != null) {
            addProviderTrackToPlaylistUseCase(playlistId, song.toProviderTrack())
        } else {
            addSongToPlaylistUseCase(playlistId, song.id)
        }
    }

    suspend fun createPlaylistAndAddSong(
        name: String,
        song: Song,
        createPlaylistUseCase: CreatePlaylistUseCase,
        addSongToPlaylistUseCase: AddSongToPlaylistUseCase,
        addProviderTrackToPlaylistUseCase: AddProviderTrackToPlaylistUseCase?
    ) {
        val trimmed = name.trim()
        if (trimmed.isBlank() || song.isPreviewOnly) return

        val newId = createPlaylistUseCase(trimmed)
        addSongToPlaylist(
            playlistId = newId,
            song = song,
            addSongToPlaylistUseCase = addSongToPlaylistUseCase,
            addProviderTrackToPlaylistUseCase = addProviderTrackToPlaylistUseCase
        )
    }
}

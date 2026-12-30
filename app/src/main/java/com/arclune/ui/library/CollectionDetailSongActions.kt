package com.arclune.ui.library

import com.arclune.core.model.MediaId
import com.arclune.domain.model.Download
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongDownloadMenuState
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.usecase.AddProviderTrackToPlaylistUseCase
import com.arclune.domain.usecase.AddSongToPlaylistUseCase
import com.arclune.domain.usecase.CreatePlaylistUseCase
import com.arclune.domain.usecase.FavoriteProviderTrackUseCase
import com.arclune.domain.usecase.RemoteSongLibraryActions
import com.arclune.domain.usecase.ToggleFavoriteUseCase
import com.arclune.ui.downloads.SongDownloadHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Minimal shared song-action contract for collection detail screens
 * ([AlbumDetailScreen] and [ArtistDetailScreen]), delegating to existing
 * favorite, playlist, download, and local-delete use cases.
 */
interface CollectionDetailSongActionHost {
    val favoriteSongIds: StateFlow<Set<MediaId>>
    val playlists: StateFlow<List<Playlist>>
    val songDownloads: StateFlow<List<Download>>

    fun observeIsFavorite(songId: MediaId): Flow<Boolean>
    fun downloadMenuState(song: Song): SongDownloadMenuState
    fun playSong(song: Song)
    fun toggleFavorite(songId: MediaId)
    fun toggleFavorite(song: Song) = toggleFavorite(song.id)
    fun addSongToPlaylist(playlistId: Long, songId: MediaId)
    fun addSongToPlaylist(playlistId: Long, song: Song) = addSongToPlaylist(playlistId, song.id)
    fun createPlaylistAndAddSong(name: String, songId: MediaId)
    fun createPlaylistAndAddSong(name: String, song: Song) = createPlaylistAndAddSong(name, song.id)
    fun downloadSong(song: Song)
    fun deleteLocalSong(song: Song)
}

class CollectionDetailSongActionDependencies private constructor(
    internal val musicRepository: MusicRepository?,
    internal val toggleFavoriteUseCase: ToggleFavoriteUseCase?,
    internal val addSongToPlaylistUseCase: AddSongToPlaylistUseCase?,
    internal val createPlaylistUseCase: CreatePlaylistUseCase?,
    internal val songDownloadHelper: SongDownloadHelper?,
    internal val favoriteProviderTrackUseCase: FavoriteProviderTrackUseCase?,
    internal val addProviderTrackToPlaylistUseCase: AddProviderTrackToPlaylistUseCase?,
    @Suppress("UNUSED_PARAMETER") marker: Unit
) {
    @Inject
    constructor(
        musicRepository: MusicRepository,
        toggleFavoriteUseCase: ToggleFavoriteUseCase,
        addSongToPlaylistUseCase: AddSongToPlaylistUseCase,
        createPlaylistUseCase: CreatePlaylistUseCase,
        songDownloadHelper: SongDownloadHelper,
        favoriteProviderTrackUseCase: FavoriteProviderTrackUseCase,
        addProviderTrackToPlaylistUseCase: AddProviderTrackToPlaylistUseCase
    ) : this(
        musicRepository = musicRepository,
        toggleFavoriteUseCase = toggleFavoriteUseCase,
        addSongToPlaylistUseCase = addSongToPlaylistUseCase,
        createPlaylistUseCase = createPlaylistUseCase,
        songDownloadHelper = songDownloadHelper,
        favoriteProviderTrackUseCase = favoriteProviderTrackUseCase,
        addProviderTrackToPlaylistUseCase = addProviderTrackToPlaylistUseCase,
        marker = Unit
    )

    // Backward-compatible 5-arg constructor for existing UI & integration tests
    constructor(
        musicRepository: MusicRepository,
        toggleFavoriteUseCase: ToggleFavoriteUseCase,
        addSongToPlaylistUseCase: AddSongToPlaylistUseCase,
        createPlaylistUseCase: CreatePlaylistUseCase,
        songDownloadHelper: SongDownloadHelper
    ) : this(
        musicRepository = musicRepository,
        toggleFavoriteUseCase = toggleFavoriteUseCase,
        addSongToPlaylistUseCase = addSongToPlaylistUseCase,
        createPlaylistUseCase = createPlaylistUseCase,
        songDownloadHelper = songDownloadHelper,
        favoriteProviderTrackUseCase = null,
        addProviderTrackToPlaylistUseCase = null,
        marker = Unit
    )

    internal companion object {
        val Empty = CollectionDetailSongActionDependencies(null, null, null, null, null, null, null, Unit)
    }
}

internal class CollectionDetailSongActionHandler(
    private val scope: CoroutineScope,
    private val dependencies: CollectionDetailSongActionDependencies,
    private val onAfterDelete: () -> Unit
) {
    private val emptyFavorites = MutableStateFlow<Set<MediaId>>(emptySet()).asStateFlow()
    private val emptyPlaylists = MutableStateFlow<List<Playlist>>(emptyList()).asStateFlow()
    private val emptyDownloads = MutableStateFlow<List<Download>>(emptyList()).asStateFlow()

    val favoriteSongIds: StateFlow<Set<MediaId>> = dependencies.musicRepository
        ?.getFavoriteSongIds()
        ?.catch { emit(emptySet()) }
        ?.stateIn(scope, SharingStarted.WhileSubscribed(5000), emptySet())
        ?: emptyFavorites

    val playlists: StateFlow<List<Playlist>> = dependencies.musicRepository
        ?.getPlaylists()
        ?.catch { emit(emptyList()) }
        ?.stateIn(scope, SharingStarted.WhileSubscribed(5000), emptyList())
        ?: emptyPlaylists

    val songDownloads: StateFlow<List<Download>> = dependencies.songDownloadHelper
        ?.observeDownloads()
        ?.catch { emit(emptyList()) }
        ?.stateIn(scope, SharingStarted.WhileSubscribed(5000), emptyList())
        ?: emptyDownloads

    fun observeIsFavorite(songId: MediaId): Flow<Boolean> =
        dependencies.musicRepository?.observeIsFavorite(songId)?.catch { emit(false) } ?: flowOf(false)

    fun downloadMenuState(song: Song): SongDownloadMenuState =
        dependencies.songDownloadHelper?.menuState(song, songDownloads.value)
            ?: SongDownloadMenuState.Hidden

    fun toggleFavorite(songId: MediaId) {
        val useCase = dependencies.toggleFavoriteUseCase ?: return
        scope.launch {
            try {
                useCase(songId)
            } catch (_: Exception) {}
        }
    }

    fun toggleFavorite(song: Song) {
        val repo = dependencies.musicRepository ?: return
        val useCase = dependencies.toggleFavoriteUseCase ?: return
        scope.launch {
            try {
                val wasFav = song.matchesFavoriteIds(favoriteSongIds.value)
                RemoteSongLibraryActions.toggleFavorite(
                    song = song,
                    musicRepository = repo,
                    toggleFavoriteUseCase = useCase,
                    favoriteProviderTrackUseCase = dependencies.favoriteProviderTrackUseCase,
                    knownFavoriteIds = favoriteSongIds.value
                )
                if (wasFav) {
                    com.arclune.ui.components.ArcluneFeedbackHub.info("Song removed from Bookmarks")
                } else {
                    com.arclune.ui.components.ArcluneFeedbackHub.bookmark(
                        message = "Song added to Bookmarks",
                        actionLabel = "View",
                        destinationRoute = com.arclune.ui.navigation.Screen.Bookmarks.route
                    )
                }
            } catch (_: Exception) {
                com.arclune.ui.components.ArcluneFeedbackHub.error("Couldn't update Bookmark")
            }
        }
    }

    fun addSongToPlaylist(playlistId: Long, songId: MediaId) {
        val useCase = dependencies.addSongToPlaylistUseCase ?: return
        scope.launch {
            try {
                useCase(playlistId, songId)
                val name = playlists.value.firstOrNull { it.id == playlistId }?.name ?: "Playlist"
                com.arclune.ui.components.ArcluneFeedbackHub.success(
                    message = "Song added to $name",
                    actionLabel = "Open",
                    destinationRoute = com.arclune.ui.navigation.Screen.PlaylistDetail.routeFor(playlistId)
                )
            } catch (_: Exception) {
                com.arclune.ui.components.ArcluneFeedbackHub.error("Couldn't add song to playlist")
            }
        }
    }

    fun addSongToPlaylist(playlistId: Long, song: Song) {
        val useCase = dependencies.addSongToPlaylistUseCase ?: return
        scope.launch {
            try {
                RemoteSongLibraryActions.addSongToPlaylist(
                    playlistId = playlistId,
                    song = song,
                    addSongToPlaylistUseCase = useCase,
                    addProviderTrackToPlaylistUseCase = dependencies.addProviderTrackToPlaylistUseCase
                )
                val name = playlists.value.firstOrNull { it.id == playlistId }?.name ?: "Playlist"
                com.arclune.ui.components.ArcluneFeedbackHub.success(
                    message = "Song added to $name",
                    actionLabel = "Open",
                    destinationRoute = com.arclune.ui.navigation.Screen.PlaylistDetail.routeFor(playlistId)
                )
            } catch (_: Exception) {
                com.arclune.ui.components.ArcluneFeedbackHub.error("Couldn't add song to playlist")
            }
        }
    }

    fun createPlaylistAndAddSong(name: String, songId: MediaId) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        val createUseCase = dependencies.createPlaylistUseCase ?: return
        val addUseCase = dependencies.addSongToPlaylistUseCase ?: return
        scope.launch {
            try {
                val newId = createUseCase(trimmed)
                addUseCase(newId, songId)
                com.arclune.ui.components.ArcluneFeedbackHub.success(
                    message = "Song added to $trimmed",
                    actionLabel = "Open",
                    destinationRoute = com.arclune.ui.navigation.Screen.PlaylistDetail.routeFor(newId)
                )
            } catch (_: Exception) {
                com.arclune.ui.components.ArcluneFeedbackHub.error("Couldn't create playlist")
            }
        }
    }

    fun createPlaylistAndAddSong(name: String, song: Song) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        val createUseCase = dependencies.createPlaylistUseCase ?: return
        val addUseCase = dependencies.addSongToPlaylistUseCase ?: return
        scope.launch {
            try {
                RemoteSongLibraryActions.createPlaylistAndAddSong(
                    name = trimmed,
                    song = song,
                    createPlaylistUseCase = createUseCase,
                    addSongToPlaylistUseCase = addUseCase,
                    addProviderTrackToPlaylistUseCase = dependencies.addProviderTrackToPlaylistUseCase
                )
                com.arclune.ui.components.ArcluneFeedbackHub.success(
                    message = "Song added to $trimmed",
                    actionLabel = "Open",
                    destinationRoute = com.arclune.ui.navigation.Screen.Playlists.route
                )
            } catch (_: Exception) {
                com.arclune.ui.components.ArcluneFeedbackHub.error("Couldn't create playlist")
            }
        }
    }

    fun downloadSong(song: Song) {
        val helper = dependencies.songDownloadHelper ?: return
        scope.launch {
            helper.download(song)
        }
    }

    fun deleteLocalSong(song: Song) {
        val repo = dependencies.musicRepository ?: return
        scope.launch {
            try {
                repo.deleteLocalSong(song)
                onAfterDelete()
            } catch (_: Exception) {}
        }
    }
}

package com.arclune.ui.playlists

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arclune.core.model.MediaId
import com.arclune.domain.model.Playlist
import com.arclune.domain.repository.BookmarksRepository
import com.arclune.domain.usecase.AddSongToPlaylistUseCase
import com.arclune.domain.usecase.CreatePlaylistUseCase
import com.arclune.domain.usecase.DeletePlaylistUseCase
import com.arclune.domain.usecase.GetPlaylistSongsUseCase
import com.arclune.domain.usecase.GetPlaylistsUseCase
import com.arclune.domain.usecase.RenamePlaylistUseCase
import com.arclune.domain.usecase.SetPlaylistCoverUseCase
import com.arclune.ui.components.selectPlaylistCollageArtworks
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PlaylistsUiState(
    val isLoading: Boolean = true,
    val playlists: List<Playlist> = emptyList(),
    val error: String? = null,
    val isCreating: Boolean = false
)

@HiltViewModel
class PlaylistsViewModel internal constructor(
    private val getPlaylistsUseCase: GetPlaylistsUseCase,
    private val createPlaylistUseCase: CreatePlaylistUseCase,
    private val renamePlaylistUseCase: RenamePlaylistUseCase,
    private val deletePlaylistUseCase: DeletePlaylistUseCase,
    private val getPlaylistSongsUseCase: GetPlaylistSongsUseCase,
    private val setPlaylistCoverUseCase: SetPlaylistCoverUseCase,
    private val bookmarksRepository: BookmarksRepository? = null,
    @Suppress("UNUSED_PARAMETER") marker: Unit = Unit
) : ViewModel() {

    @Inject
    constructor(
        getPlaylistsUseCase: GetPlaylistsUseCase,
        createPlaylistUseCase: CreatePlaylistUseCase,
        renamePlaylistUseCase: RenamePlaylistUseCase,
        deletePlaylistUseCase: DeletePlaylistUseCase,
        getPlaylistSongsUseCase: GetPlaylistSongsUseCase,
        setPlaylistCoverUseCase: SetPlaylistCoverUseCase,
        bookmarksRepository: BookmarksRepository
    ) : this(
        getPlaylistsUseCase = getPlaylistsUseCase,
        createPlaylistUseCase = createPlaylistUseCase,
        renamePlaylistUseCase = renamePlaylistUseCase,
        deletePlaylistUseCase = deletePlaylistUseCase,
        getPlaylistSongsUseCase = getPlaylistSongsUseCase,
        setPlaylistCoverUseCase = setPlaylistCoverUseCase,
        bookmarksRepository = bookmarksRepository as BookmarksRepository?,
        marker = Unit
    )

    fun observeIsPlaylistBookmarked(playlistId: Long): kotlinx.coroutines.flow.Flow<Boolean> =
        bookmarksRepository?.observeIsPlaylistBookmarked(playlistId) ?: flowOf(false)

    fun toggleBookmarkPlaylist(playlist: Playlist) {
        val repo = bookmarksRepository ?: return
        viewModelScope.launch {
            try {
                val fallbackArt = covers.value[playlist.id]?.firstOrNull()?.toString()
                repo.togglePlaylistBookmark(playlist, fallbackArtworkUrl = fallbackArt)
            } catch (_: Exception) {}
        }
    }

    private val _uiState = MutableStateFlow(PlaylistsUiState())
    val uiState: StateFlow<PlaylistsUiState> = _uiState.asStateFlow()

    /**
     * Generated default artwork per playlist: first 4 distinct track artworks
     * in playlist order. Emitted from live song flows, so it updates
     * automatically when contents change. Custom covers ([Playlist.coverPath])
     * live on the model and are never touched here.
     * Phase 1.5: one failing playlist flow must not kill every cover — each
     * inner flow falls back to an empty song list in isolation.
     */
    val covers: StateFlow<Map<Long, List<Uri>>> =
        getPlaylistsUseCase()
            .flatMapLatest { playlists ->
                if (playlists.isEmpty()) {
                    flowOf(emptyMap())
                } else {
                    combine(
                        playlists.map { playlist ->
                            getPlaylistSongsUseCase(playlist.id)
                                .map { songs ->
                                    playlist.id to selectPlaylistCollageArtworks(songs)
                                }
                                .catch { emit(playlist.id to emptyList()) }
                        }
                    ) { pairs -> pairs.toMap() }
                }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    init {
        observePlaylists()
    }

    private fun observePlaylists() {
        viewModelScope.launch {
            getPlaylistsUseCase()
                .catch { e ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            error = com.arclune.ui.components.UserFriendlyErrorFormatter.format(
                                e,
                                "Unable to load playlists."
                            )
                        )
                    }
                }
                .collect { list ->
                    _uiState.update { it.copy(isLoading = false, playlists = list, error = null) }
                }
        }
    }

    fun createPlaylist(name: String, onCreated: (Long) -> Unit = {}) {
        if (name.isBlank()) return
        viewModelScope.launch {
            try {
                val id = createPlaylistUseCase(name.trim())
                onCreated(id)
            } catch (_: Exception) {}
        }
    }

    fun renamePlaylist(id: Long, newName: String) {
        if (newName.isBlank()) return
        viewModelScope.launch {
            try { renamePlaylistUseCase(id, newName.trim()) } catch (_: Exception) {}
        }
    }

    fun deletePlaylist(id: Long) {
        viewModelScope.launch {
            try { deletePlaylistUseCase(id) } catch (_: Exception) {}
        }
    }

    fun setCustomCover(playlistId: Long, uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try { setPlaylistCoverUseCase(playlistId, uri) } catch (_: Exception) {}
        }
    }
}

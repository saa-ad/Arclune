package com.arclune.ui.playlists

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arclune.core.model.MediaId
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.Download
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongDownloadMenuState
import com.arclune.domain.repository.DownloadRepository
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.usecase.AddSongToPlaylistUseCase
import com.arclune.domain.usecase.EnqueueDownloadUseCase
import com.arclune.domain.usecase.GetPlaylistSongsUseCase
import com.arclune.domain.usecase.GetSongsUseCase
import com.arclune.domain.usecase.ObserveDownloadsUseCase
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.domain.usecase.RemoveSongFromPlaylistUseCase
import com.arclune.domain.usecase.SetPlaylistCoverUseCase
import com.arclune.domain.usecase.ToggleFavoriteUseCase
import com.arclune.playback.PlaybackController
import com.arclune.ui.downloads.SongDownloadHelper
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PlaylistDetailUiState(
    val isLoading: Boolean = true,
    val playlist: Playlist? = null,
    val songs: List<Song> = emptyList(),
    val recommendations: List<Song> = emptyList(),
    val isRecommendationsLoading: Boolean = false,
    val error: String? = null
)

@HiltViewModel
class PlaylistDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val getPlaylistSongsUseCase: GetPlaylistSongsUseCase,
    private val addSongToPlaylistUseCase: AddSongToPlaylistUseCase,
    private val removeSongFromPlaylistUseCase: RemoveSongFromPlaylistUseCase,
    private val playSongUseCase: PlaySongUseCase,
    private val getSongsUseCase: GetSongsUseCase,
    private val setPlaylistCoverUseCase: SetPlaylistCoverUseCase,
    private val playbackController: PlaybackController,
    private val musicRepository: MusicRepository,
    private val recommendationEngine: com.arclune.domain.recommendation.PlaylistRecommendationEngine,
    private val toggleFavoriteUseCase: ToggleFavoriteUseCase,
    private val songDownloadHelper: SongDownloadHelper
) : ViewModel() {

    // Backward-compatible constructor for existing tests
    constructor(
        savedStateHandle: SavedStateHandle,
        getPlaylistSongsUseCase: GetPlaylistSongsUseCase,
        addSongToPlaylistUseCase: AddSongToPlaylistUseCase,
        removeSongFromPlaylistUseCase: RemoveSongFromPlaylistUseCase,
        playSongUseCase: PlaySongUseCase,
        getSongsUseCase: GetSongsUseCase,
        setPlaylistCoverUseCase: SetPlaylistCoverUseCase,
        playbackController: PlaybackController,
        musicRepository: MusicRepository,
        recommendationEngine: com.arclune.domain.recommendation.PlaylistRecommendationEngine
    ) : this(
        savedStateHandle,
        getPlaylistSongsUseCase,
        addSongToPlaylistUseCase,
        removeSongFromPlaylistUseCase,
        playSongUseCase,
        getSongsUseCase,
        setPlaylistCoverUseCase,
        playbackController,
        musicRepository,
        recommendationEngine,
        ToggleFavoriteUseCase(musicRepository),
        SongDownloadHelper(
            ObserveDownloadsUseCase(object : DownloadRepository {
                override fun observeDownloads(): Flow<List<Download>> = flowOf(emptyList())
                override fun observeDownload(id: Long): Flow<Download?> = flowOf(null)
                override suspend fun getDownloadCapability(item: DiscoveryItem): DownloadCapability = DownloadCapability.NotDownloadable
                override suspend fun enqueue(item: DiscoveryItem): Long = 0L
                override suspend fun pause(id: Long) {}
                override suspend fun cancel(id: Long) {}
                override suspend fun retry(id: Long) {}
                override suspend fun remove(id: Long) {}
                override suspend fun clearCompleted() {}
            }),
            EnqueueDownloadUseCase(object : DownloadRepository {
                override fun observeDownloads(): Flow<List<Download>> = flowOf(emptyList())
                override fun observeDownload(id: Long): Flow<Download?> = flowOf(null)
                override suspend fun getDownloadCapability(item: DiscoveryItem): DownloadCapability = DownloadCapability.NotDownloadable
                override suspend fun enqueue(item: DiscoveryItem): Long = 0L
                override suspend fun pause(id: Long) {}
                override suspend fun cancel(id: Long) {}
                override suspend fun retry(id: Long) {}
                override suspend fun remove(id: Long) {}
                override suspend fun clearCompleted() {}
            })
        )
    )

    private val playlistId: Long = savedStateHandle.get<Long>("playlistId") ?: 0L

    private val _uiState = MutableStateFlow(PlaylistDetailUiState())
    val uiState: StateFlow<PlaylistDetailUiState> = _uiState.asStateFlow()

    private val _allSongs = MutableStateFlow<List<Song>>(emptyList())
    val allSongs: StateFlow<List<Song>> = _allSongs.asStateFlow()

    val favoriteSongIds: StateFlow<Set<MediaId>> = musicRepository.getFavoriteSongIds()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    val userPlaylists: StateFlow<List<Playlist>> = musicRepository.getPlaylists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val songDownloads: StateFlow<List<Download>> = songDownloadHelper.observeDownloads()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        observePlaylist()
        observeSongs()
        loadAllSongs()
    }

    fun downloadMenuState(song: Song): SongDownloadMenuState =
        songDownloadHelper.menuState(song, songDownloads.value)

    fun downloadSong(song: Song) {
        viewModelScope.launch { songDownloadHelper.download(song) }
    }

    fun toggleFavorite(songId: MediaId) {
        viewModelScope.launch {
            try { toggleFavoriteUseCase(songId) } catch (_: Exception) {}
        }
    }

    fun addSongToPlaylist(targetPlaylistId: Long, songId: MediaId) {
        viewModelScope.launch {
            try { addSongToPlaylistUseCase(targetPlaylistId, songId) } catch (_: Exception) {}
        }
    }

    fun createPlaylistAndAddSong(name: String, songId: MediaId) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            try {
                val newId = musicRepository.createPlaylist(trimmed)
                addSongToPlaylistUseCase(newId, songId)
            } catch (_: Exception) {}
        }
    }

    private fun observePlaylist() {
        viewModelScope.launch {
            musicRepository.getPlaylists()
                .catch { }
                .collect { playlists ->
                    val pl = playlists.find { it.id == playlistId }
                    _uiState.update { it.copy(playlist = pl) }
                }
        }
    }

    private fun loadAllSongs() {
        viewModelScope.launch {
            try {
                val songs = getSongsUseCase().first()
                _allSongs.value = songs
                recomputeRecommendations(_uiState.value.songs, songs)
            } catch (_: Exception) {}
        }
    }

    private fun observeSongs() {
        viewModelScope.launch {
            getPlaylistSongsUseCase(playlistId)
                .catch { e -> _uiState.update { it.copy(isLoading = false, error = e.message) } }
                .collect { songs ->
                    _uiState.update { it.copy(isLoading = false, songs = songs, error = null) }
                    recomputeRecommendations(songs, _allSongs.value)
                }
        }
    }

    private fun recomputeRecommendations(playlistSongs: List<Song>, allSongs: List<Song>, forceRefresh: Boolean = false) {
        if (playlistSongs.isEmpty() || allSongs.isEmpty()) {
            _uiState.update { it.copy(recommendations = emptyList()) }
            return
        }
        val recs = recommendationEngine.generateRecommendations(
            playlistSongs = playlistSongs,
            candidatePool = allSongs,
            limit = 8,
            forceRefresh = forceRefresh
        )
        _uiState.update { it.copy(recommendations = recs) }
    }

    fun refreshRecommendations() {
        recomputeRecommendations(_uiState.value.songs, _allSongs.value, forceRefresh = true)
    }

    fun addRecommendedSong(song: Song) {
        addSong(song.id)
    }

    fun addSong(songId: MediaId) {
        viewModelScope.launch {
            try { addSongToPlaylistUseCase(playlistId, songId) } catch (_: Exception) {}
        }
    }

    fun removeSong(songId: MediaId) {
        viewModelScope.launch {
            try { removeSongFromPlaylistUseCase(playlistId, songId) } catch (_: Exception) {}
        }
    }

    fun playSong(song: Song) {
        viewModelScope.launch {
            val list = _uiState.value.songs
            try { playSongUseCase(song, list, playlistId) } catch (_: Exception) {}
        }
    }

    fun playAll() {
        val songs = _uiState.value.songs
        if (songs.isNotEmpty()) playSong(songs.first())
    }

    fun shufflePlay() {
        val songs = _uiState.value.songs
        if (songs.isEmpty()) return
        viewModelScope.launch {
            try {
                playbackController.setShuffleModeEnabled(true)
                val randomStart = songs.indices.random()
                playSongUseCase(songs[randomStart], songs, playlistId)
            } catch (_: Exception) {}
        }
    }

    fun setCustomCover(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                setPlaylistCoverUseCase(playlistId, uri)
            } catch (_: Exception) {}
        }
    }
}

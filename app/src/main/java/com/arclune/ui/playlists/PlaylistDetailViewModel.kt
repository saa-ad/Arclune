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
import com.arclune.domain.recommendation.PlaylistRecommendationEngine
import com.arclune.domain.recommendation.ScoredRecommendation
import com.arclune.domain.repository.BookmarksRepository
import com.arclune.domain.repository.DownloadRepository
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.usecase.AddProviderTrackToPlaylistUseCase
import com.arclune.domain.usecase.AddSongToPlaylistUseCase
import com.arclune.domain.usecase.DeletePlaylistUseCase
import com.arclune.domain.usecase.EnqueueDownloadUseCase
import com.arclune.domain.usecase.GetPlaylistRecommendationCandidatesUseCase
import com.arclune.domain.usecase.GetPlaylistSongsUseCase
import com.arclune.domain.usecase.GetSongsUseCase
import com.arclune.domain.usecase.ObserveDownloadsUseCase
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.domain.usecase.RemoveSongFromPlaylistUseCase
import com.arclune.domain.usecase.RenamePlaylistUseCase
import com.arclune.domain.usecase.ReorderPlaylistSongsUseCase
import com.arclune.domain.usecase.SetPlaylistCoverUseCase
import com.arclune.domain.usecase.ToggleFavoriteUseCase
import com.arclune.domain.usecase.toProviderTrack
import com.arclune.playback.PlaybackController
import com.arclune.ui.downloads.SongDownloadHelper
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
    val isUserRefreshing: Boolean = false,
    val playlist: Playlist? = null,
    val songs: List<Song> = emptyList(),
    val recommendations: List<ScoredRecommendation> = emptyList(),
    val isRecommendationsLoading: Boolean = false,
    val isBookmarked: Boolean = false,
    val isBookmarkUpdating: Boolean = false,
    val isReorderMode: Boolean = false,
    val isDeleted: Boolean = false,
    val error: String? = null
)

@HiltViewModel
class PlaylistDetailViewModel internal constructor(
    savedStateHandle: SavedStateHandle,
    private val getPlaylistSongsUseCase: GetPlaylistSongsUseCase,
    private val addSongToPlaylistUseCase: AddSongToPlaylistUseCase,
    private val removeSongFromPlaylistUseCase: RemoveSongFromPlaylistUseCase,
    private val playSongUseCase: PlaySongUseCase,
    private val getSongsUseCase: GetSongsUseCase,
    private val setPlaylistCoverUseCase: SetPlaylistCoverUseCase,
    private val playbackController: PlaybackController,
    private val musicRepository: MusicRepository,
    private val recommendationEngine: PlaylistRecommendationEngine,
    private val toggleFavoriteUseCase: ToggleFavoriteUseCase,
    private val songDownloadHelper: SongDownloadHelper,
    private val getRecommendationCandidatesUseCase: GetPlaylistRecommendationCandidatesUseCase? = null,
    private val addProviderTrackToPlaylistUseCase: AddProviderTrackToPlaylistUseCase? = null,
    private val renamePlaylistUseCase: RenamePlaylistUseCase? = null,
    private val deletePlaylistUseCase: DeletePlaylistUseCase? = null,
    private val reorderPlaylistSongsUseCase: ReorderPlaylistSongsUseCase? = null,
    private val bookmarksRepository: BookmarksRepository? = null,
    @Suppress("UNUSED_PARAMETER") marker: Unit = Unit
) : ViewModel() {

    @Inject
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
        recommendationEngine: PlaylistRecommendationEngine,
        toggleFavoriteUseCase: ToggleFavoriteUseCase,
        songDownloadHelper: SongDownloadHelper,
        getRecommendationCandidatesUseCase: GetPlaylistRecommendationCandidatesUseCase,
        addProviderTrackToPlaylistUseCase: AddProviderTrackToPlaylistUseCase,
        renamePlaylistUseCase: RenamePlaylistUseCase,
        deletePlaylistUseCase: DeletePlaylistUseCase,
        reorderPlaylistSongsUseCase: ReorderPlaylistSongsUseCase,
        bookmarksRepository: BookmarksRepository
    ) : this(
        savedStateHandle = savedStateHandle,
        getPlaylistSongsUseCase = getPlaylistSongsUseCase,
        addSongToPlaylistUseCase = addSongToPlaylistUseCase,
        removeSongFromPlaylistUseCase = removeSongFromPlaylistUseCase,
        playSongUseCase = playSongUseCase,
        getSongsUseCase = getSongsUseCase,
        setPlaylistCoverUseCase = setPlaylistCoverUseCase,
        playbackController = playbackController,
        musicRepository = musicRepository,
        recommendationEngine = recommendationEngine,
        toggleFavoriteUseCase = toggleFavoriteUseCase,
        songDownloadHelper = songDownloadHelper,
        getRecommendationCandidatesUseCase = getRecommendationCandidatesUseCase as GetPlaylistRecommendationCandidatesUseCase?,
        addProviderTrackToPlaylistUseCase = addProviderTrackToPlaylistUseCase as AddProviderTrackToPlaylistUseCase?,
        renamePlaylistUseCase = renamePlaylistUseCase as RenamePlaylistUseCase?,
        deletePlaylistUseCase = deletePlaylistUseCase as DeletePlaylistUseCase?,
        reorderPlaylistSongsUseCase = reorderPlaylistSongsUseCase as ReorderPlaylistSongsUseCase?,
        bookmarksRepository = bookmarksRepository as BookmarksRepository?,
        marker = Unit
    )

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
        recommendationEngine: PlaylistRecommendationEngine
    ) : this(
        savedStateHandle = savedStateHandle,
        getPlaylistSongsUseCase = getPlaylistSongsUseCase,
        addSongToPlaylistUseCase = addSongToPlaylistUseCase,
        removeSongFromPlaylistUseCase = removeSongFromPlaylistUseCase,
        playSongUseCase = playSongUseCase,
        getSongsUseCase = getSongsUseCase,
        setPlaylistCoverUseCase = setPlaylistCoverUseCase,
        playbackController = playbackController,
        musicRepository = musicRepository,
        recommendationEngine = recommendationEngine,
        toggleFavoriteUseCase = ToggleFavoriteUseCase(musicRepository),
        songDownloadHelper = SongDownloadHelper(
            ObserveDownloadsUseCase(NoOpDownloadRepository),
            EnqueueDownloadUseCase(NoOpDownloadRepository)
        )
    )

    private val playlistId: Long = savedStateHandle.get<Long>("playlistId") ?: 0L

    private val _uiState = MutableStateFlow(PlaylistDetailUiState())
    val uiState: StateFlow<PlaylistDetailUiState> = _uiState.asStateFlow()

    private val _allSongs = MutableStateFlow<List<Song>>(emptyList())
    val allSongs: StateFlow<List<Song>> = _allSongs.asStateFlow()

    private var remoteRecommendationJob: Job? = null
    private var recommendationGeneration: Long = 0L

    val favoriteSongIds: StateFlow<Set<MediaId>> =
        (bookmarksRepository?.observeBookmarkedSongIds() ?: musicRepository.getFavoriteSongIds())
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    val userPlaylists: StateFlow<List<Playlist>> = musicRepository.getPlaylists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val songDownloads: StateFlow<List<Download>> = songDownloadHelper.observeDownloads()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val bookmarkSupported: Boolean
        get() = bookmarksRepository != null

    init {
        observePlaylist()
        observeSongs()
        observeBookmarkState()
        loadAllSongs()
    }

    fun downloadMenuState(song: Song): SongDownloadMenuState =
        songDownloadHelper.menuState(song, songDownloads.value)

    fun downloadSong(song: Song) {
        viewModelScope.launch { songDownloadHelper.download(song) }
    }

    fun toggleFavorite(songId: MediaId) {
        viewModelScope.launch {
            try {
                val repo = bookmarksRepository
                val matchedSong = _uiState.value.songs.find { it.id == songId }
                    ?: _allSongs.value.find { it.id == songId }
                val bookmarked = if (repo != null && matchedSong != null) {
                    repo.toggleSongBookmark(matchedSong)
                } else if (repo != null) {
                    repo.toggleSongBookmarkById(songId)
                } else {
                    toggleFavoriteUseCase(songId)
                    null
                }
                when (bookmarked) {
                    true -> com.arclune.ui.components.ArcluneFeedbackHub.bookmark(
                        message = "Song added to Bookmarks",
                        actionLabel = "View",
                        destinationRoute = com.arclune.ui.navigation.Screen.Bookmarks.route
                    )
                    false -> com.arclune.ui.components.ArcluneFeedbackHub.info("Song removed from Bookmarks")
                    null -> com.arclune.ui.components.ArcluneFeedbackHub.bookmark(
                        message = "Updated Bookmarks",
                        actionLabel = "View",
                        destinationRoute = com.arclune.ui.navigation.Screen.Bookmarks.route
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                com.arclune.ui.components.ArcluneFeedbackHub.error("Couldn't update Bookmark")
            }
        }
    }

    fun toggleBookmarkPlaylist() {
        val repo = bookmarksRepository ?: return
        val playlist = _uiState.value.playlist ?: return
        if (_uiState.value.isBookmarkUpdating) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBookmarkUpdating = true) }
            try {
                val fallbackArt = _uiState.value.songs
                    .firstOrNull { it.artworkUri != null && it.artworkUri != Uri.EMPTY }
                    ?.artworkUri
                    ?.toString()
                val bookmarked = repo.togglePlaylistBookmark(playlist, fallbackArtworkUrl = fallbackArt)
                _uiState.update { it.copy(isBookmarked = bookmarked, isBookmarkUpdating = false) }
                if (bookmarked) {
                    com.arclune.ui.components.ArcluneFeedbackHub.bookmark(
                        message = "Playlist added to Bookmarks",
                        actionLabel = "View",
                        destinationRoute = com.arclune.ui.navigation.Screen.Bookmarks.route
                    )
                } else {
                    com.arclune.ui.components.ArcluneFeedbackHub.info("Playlist removed from Bookmarks")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _uiState.update { it.copy(isBookmarkUpdating = false) }
                com.arclune.ui.components.ArcluneFeedbackHub.error("Couldn't update playlist bookmark")
            }
        }
    }

    fun toggleReorderMode() {
        if (_uiState.value.playlist?.isCurated == true) return
        _uiState.update { it.copy(isReorderMode = !it.isReorderMode) }
    }

    fun exitReorderMode() {
        _uiState.update { it.copy(isReorderMode = false) }
    }

    fun moveSongUp(songId: MediaId) {
        val current = _uiState.value.songs
        val index = current.indexOfFirst { it.id == songId }
        if (index <= 0 || _uiState.value.playlist?.isCurated == true) return
        val reordered = current.toMutableList().apply {
            val item = removeAt(index)
            add(index - 1, item)
        }
        persistReorder(reordered)
    }

    fun moveSongDown(songId: MediaId) {
        val current = _uiState.value.songs
        val index = current.indexOfFirst { it.id == songId }
        if (index < 0 || index >= current.lastIndex || _uiState.value.playlist?.isCurated == true) return
        val reordered = current.toMutableList().apply {
            val item = removeAt(index)
            add(index + 1, item)
        }
        persistReorder(reordered)
    }

    fun reorderSongs(orderedSongIds: List<MediaId>) {
        if (_uiState.value.playlist?.isCurated == true) return
        val currentById = _uiState.value.songs.associateBy { it.id }
        val reordered = orderedSongIds.mapNotNull { currentById[it] }
        if (reordered.size != _uiState.value.songs.size) return
        persistReorder(reordered)
    }

    private fun persistReorder(reordered: List<Song>) {
        _uiState.update { it.copy(songs = reordered) }
        val orderedIds = reordered.map { it.id }
        viewModelScope.launch {
            try {
                val useCase = reorderPlaylistSongsUseCase
                if (useCase != null) {
                    useCase(playlistId, orderedIds)
                } else {
                    musicRepository.reorderPlaylistSongs(playlistId, orderedIds)
                }
                playbackController.refreshPlaybackContextQueue(playlistId, reordered)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {}
        }
    }

    fun moveSongByIndex(fromIndex: Int, toIndex: Int) {
        val current = _uiState.value.songs
        if (_uiState.value.playlist?.isCurated == true) return
        if (fromIndex !in current.indices || toIndex !in current.indices || fromIndex == toIndex) return
        val reordered = current.toMutableList().apply {
            val item = removeAt(fromIndex)
            add(toIndex, item)
        }
        persistReorder(reordered)
    }

    fun previewReorderInMemory(fromIndex: Int, toIndex: Int) {
        if (_uiState.value.playlist?.isCurated == true) return
        _uiState.update { state ->
            val current = state.songs
            if (fromIndex !in current.indices || toIndex !in current.indices || fromIndex == toIndex) {
                state
            } else {
                val mutable = current.toMutableList().apply {
                    val item = removeAt(fromIndex)
                    add(toIndex, item)
                }
                state.copy(songs = mutable)
            }
        }
    }

    fun commitCurrentOrder() {
        if (_uiState.value.playlist?.isCurated == true) return
        val current = _uiState.value.songs
        if (current.isEmpty()) return
        persistReorder(current)
    }

    fun renamePlaylist(newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isBlank() || _uiState.value.playlist?.isCurated == true) return
        viewModelScope.launch {
            try {
                val useCase = renamePlaylistUseCase
                if (useCase != null) {
                    useCase(playlistId, trimmed)
                } else {
                    musicRepository.renamePlaylist(playlistId, trimmed)
                }
                _uiState.update { state ->
                    state.copy(playlist = state.playlist?.copy(name = trimmed))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {}
        }
    }

    fun deletePlaylist() {
        viewModelScope.launch {
            try {
                val useCase = deletePlaylistUseCase
                if (useCase != null) {
                    useCase(playlistId)
                } else {
                    musicRepository.deletePlaylist(playlistId)
                }
                val deletedName = _uiState.value.playlist?.name ?: "Playlist"
                _uiState.update { it.copy(isDeleted = true) }
                com.arclune.ui.components.ArcluneFeedbackHub.info("\"$deletedName\" deleted")
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                com.arclune.ui.components.ArcluneFeedbackHub.error("Couldn't delete playlist")
            }
        }
    }

    fun addSongToPlaylist(targetPlaylistId: Long, songId: MediaId) {
        viewModelScope.launch {
            try {
                addSongToPlaylistUseCase(targetPlaylistId, songId)
                val targetName = runCatching {
                    musicRepository.getPlaylists().first().firstOrNull { it.id == targetPlaylistId }?.name
                }.getOrNull() ?: "Playlist"
                com.arclune.ui.components.ArcluneFeedbackHub.success(
                    message = "Song added to $targetName",
                    actionLabel = "Open",
                    destinationRoute = com.arclune.ui.navigation.Screen.PlaylistDetail.routeFor(targetPlaylistId)
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                com.arclune.ui.components.ArcluneFeedbackHub.error("Couldn't add song to playlist")
            }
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

    private fun observeBookmarkState() {
        val repo = bookmarksRepository ?: return
        viewModelScope.launch {
            repo.observeIsPlaylistBookmarked(playlistId)
                .catch { }
                .collect { saved ->
                    _uiState.update { it.copy(isBookmarked = saved) }
                }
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

    private fun recomputeRecommendations(
        playlistSongs: List<Song>,
        allSongs: List<Song>,
        forceRefresh: Boolean = false
    ) {
        remoteRecommendationJob?.cancel()
        val generation = ++recommendationGeneration
        if (playlistSongs.isEmpty()) {
            _uiState.update { it.copy(recommendations = emptyList(), isRecommendationsLoading = false) }
            return
        }

        val candidatesUseCase = getRecommendationCandidatesUseCase
        remoteRecommendationJob = viewModelScope.launch {
            val localRecommendations = if (allSongs.isEmpty()) {
                emptyList()
            } else if (playlistSongs.size >= 20 || allSongs.size >= 150) {
                // Keep large-playlist scoring off the Main thread so opening/updating 95-song playlists never janks.
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    recommendationEngine.generateRecommendations(
                        playlistSongs = playlistSongs,
                        candidatePool = allSongs,
                        limit = RECOMMENDATION_LIMIT,
                        forceRefresh = forceRefresh
                    )
                }
            } else {
                recommendationEngine.generateRecommendations(
                    playlistSongs = playlistSongs,
                    candidatePool = allSongs,
                    limit = RECOMMENDATION_LIMIT,
                    forceRefresh = forceRefresh
                )
            }
            if (generation != recommendationGeneration) return@launch
            _uiState.update { it.copy(recommendations = localRecommendations) }

            if (candidatesUseCase == null) return@launch
            _uiState.update { it.copy(isRecommendationsLoading = true) }
            try {
                val remoteBatch = candidatesUseCase(
                    playlistSongs = playlistSongs,
                    limit = RECOMMENDATION_CANDIDATE_LIMIT,
                    forceRefresh = forceRefresh
                )
                if (generation != recommendationGeneration) return@launch
                if (remoteBatch.songs.isEmpty()) {
                    _uiState.update { it.copy(isRecommendationsLoading = false) }
                    return@launch
                }
                val combinedPool = buildList {
                    addAll(allSongs)
                    addAll(remoteBatch.songs)
                }
                val merged = if (playlistSongs.size >= 20 || combinedPool.size >= 100) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                        recommendationEngine.generateRecommendations(
                            playlistSongs = playlistSongs,
                            candidatePool = combinedPool,
                            limit = RECOMMENDATION_LIMIT,
                            forceRefresh = forceRefresh
                        )
                    }
                } else {
                    recommendationEngine.generateRecommendations(
                        playlistSongs = playlistSongs,
                        candidatePool = combinedPool,
                        limit = RECOMMENDATION_LIMIT,
                        forceRefresh = forceRefresh
                    )
                }
                if (generation != recommendationGeneration) return@launch
                _uiState.update {
                    it.copy(
                        recommendations = merged,
                        isRecommendationsLoading = false
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (generation == recommendationGeneration) {
                    _uiState.update { it.copy(isRecommendationsLoading = false) }
                }
            }
        }
    }

    fun refreshRecommendations() {
        recomputeRecommendations(_uiState.value.songs, _allSongs.value, forceRefresh = true)
    }

    fun refreshFromUser() {
        if (_uiState.value.isUserRefreshing) return
        _uiState.update { it.copy(isUserRefreshing = true) }
        recomputeRecommendations(_uiState.value.songs, _allSongs.value, forceRefresh = true)
        viewModelScope.launch {
            try {
                remoteRecommendationJob?.join()
            } finally {
                _uiState.update { it.copy(isUserRefreshing = false) }
            }
        }
    }

    fun addRecommendedSong(song: Song) {
        if (song.isTransientRemote) {
            val addRemoteUseCase = addProviderTrackToPlaylistUseCase
            if (addRemoteUseCase != null) {
                viewModelScope.launch {
                    try {
                        addRemoteUseCase(playlistId, song.toProviderTrack())
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {}
                }
                return
            }
        }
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

    fun playSong(song: Song, selectedIndex: Int? = null) {
        viewModelScope.launch {
            val list = _uiState.value.songs
            if (selectedIndex != null && list.isEmpty()) return@launch
            val context = com.arclune.domain.model.PlaybackContext.playlist(
                playlistId = playlistId,
                title = _uiState.value.playlist?.name
            )
            try {
                playSongUseCase(song, list, context, selectedIndex = selectedIndex)
            } catch (_: Exception) {}
        }
    }

    fun playAll() {
        val songs = _uiState.value.songs
        if (songs.isNotEmpty()) playSong(songs.first(), selectedIndex = 0)
    }

    fun shufflePlay() {
        val songs = _uiState.value.songs
        if (songs.isEmpty()) return
        viewModelScope.launch {
            try {
                val randomStart = songs.indices.random()
                val context = com.arclune.domain.model.PlaybackContext.playlist(
                    playlistId = playlistId,
                    title = _uiState.value.playlist?.name
                )
                playSongUseCase.playShuffled(
                    queue = songs,
                    startIndex = randomStart,
                    playlistId = playlistId,
                    context = context
                )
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

    private companion object {
        const val RECOMMENDATION_LIMIT = 8
        const val RECOMMENDATION_CANDIDATE_LIMIT = 24
    }

    private object NoOpDownloadRepository : DownloadRepository {
        override fun observeDownloads(): Flow<List<Download>> = flowOf(emptyList())
        override fun observeDownload(id: Long): Flow<Download?> = flowOf(null)
        override suspend fun getDownloadCapability(item: DiscoveryItem): DownloadCapability = DownloadCapability.NotDownloadable
        override suspend fun enqueue(item: DiscoveryItem): Long = 0L
        override suspend fun pause(id: Long) {}
        override suspend fun cancel(id: Long) {}
        override suspend fun retry(id: Long) {}
        override suspend fun remove(id: Long) {}
        override suspend fun clearCompleted() {}
    }
}

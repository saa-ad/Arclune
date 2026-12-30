package com.arclune.ui.library

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arclune.core.platform.PermissionManager
import com.arclune.data.sources.LocalMusicSource
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.usecase.GetPlaylistsUseCase
import com.arclune.domain.usecase.GetSongsUseCase
import com.arclune.ui.components.selectPlaylistCollageArtworks
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.core.model.MediaId
import com.arclune.domain.model.BookmarkCounts
import com.arclune.domain.model.Download
import com.arclune.domain.model.SongDownloadMenuState
import com.arclune.domain.repository.BookmarksRepository
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.usecase.AddSongToPlaylistUseCase
import com.arclune.domain.usecase.CreatePlaylistUseCase
import com.arclune.domain.usecase.DeletePlaylistUseCase
import com.arclune.domain.usecase.RemoveDownloadUseCase
import com.arclune.domain.usecase.RenamePlaylistUseCase
import com.arclune.domain.usecase.SetPlaylistCoverUseCase
import com.arclune.domain.usecase.ToggleFavoriteUseCase
import com.arclune.ui.downloads.SongDownloadHelper
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@HiltViewModel
class LibraryViewModel internal constructor(
    private val getSongsUseCase: GetSongsUseCase,
    private val getPlaylistsUseCase: GetPlaylistsUseCase,
    private val localMusicSource: LocalMusicSource,
    val permissionManager: PermissionManager,
    private val playSongUseCase: com.arclune.domain.usecase.PlaySongUseCase,
    private val toggleFavoriteUseCase: ToggleFavoriteUseCase,
    private val addSongToPlaylistUseCase: AddSongToPlaylistUseCase,
    private val removeDownloadUseCase: RemoveDownloadUseCase,
    private val createPlaylistUseCase: CreatePlaylistUseCase,
    private val songDownloadHelper: SongDownloadHelper,
    private val musicRepository: MusicRepository,
    @Dispatcher(ArcluneDispatchers.Default) private val defaultDispatcher: CoroutineDispatcher,
    private val renamePlaylistUseCase: RenamePlaylistUseCase,
    private val deletePlaylistUseCase: DeletePlaylistUseCase,
    private val setPlaylistCoverUseCase: SetPlaylistCoverUseCase?,
    private val bookmarksRepository: BookmarksRepository? = null
) : ViewModel() {

    @Inject
    constructor(
        getSongsUseCase: GetSongsUseCase,
        getPlaylistsUseCase: GetPlaylistsUseCase,
        localMusicSource: LocalMusicSource,
        permissionManager: PermissionManager,
        playSongUseCase: com.arclune.domain.usecase.PlaySongUseCase,
        toggleFavoriteUseCase: ToggleFavoriteUseCase,
        addSongToPlaylistUseCase: AddSongToPlaylistUseCase,
        removeDownloadUseCase: RemoveDownloadUseCase,
        createPlaylistUseCase: CreatePlaylistUseCase,
        songDownloadHelper: SongDownloadHelper,
        musicRepository: MusicRepository,
        renamePlaylistUseCase: RenamePlaylistUseCase,
        deletePlaylistUseCase: DeletePlaylistUseCase,
        setPlaylistCoverUseCase: SetPlaylistCoverUseCase,
        bookmarksRepository: BookmarksRepository,
        @Dispatcher(ArcluneDispatchers.Default) defaultDispatcher: CoroutineDispatcher
    ) : this(
        getSongsUseCase,
        getPlaylistsUseCase,
        localMusicSource,
        permissionManager,
        playSongUseCase,
        toggleFavoriteUseCase,
        addSongToPlaylistUseCase,
        removeDownloadUseCase,
        createPlaylistUseCase,
        songDownloadHelper,
        musicRepository,
        defaultDispatcher,
        renamePlaylistUseCase,
        deletePlaylistUseCase,
        setPlaylistCoverUseCase as SetPlaylistCoverUseCase?,
        bookmarksRepository
    )

    constructor(
        getSongsUseCase: GetSongsUseCase,
        getPlaylistsUseCase: GetPlaylistsUseCase,
        localMusicSource: LocalMusicSource,
        permissionManager: PermissionManager,
        playSongUseCase: com.arclune.domain.usecase.PlaySongUseCase,
        toggleFavoriteUseCase: ToggleFavoriteUseCase,
        addSongToPlaylistUseCase: AddSongToPlaylistUseCase,
        removeDownloadUseCase: RemoveDownloadUseCase,
        createPlaylistUseCase: CreatePlaylistUseCase,
        songDownloadHelper: SongDownloadHelper,
        musicRepository: MusicRepository,
        renamePlaylistUseCase: RenamePlaylistUseCase,
        deletePlaylistUseCase: DeletePlaylistUseCase,
        setPlaylistCoverUseCase: SetPlaylistCoverUseCase,
        @Dispatcher(ArcluneDispatchers.Default) defaultDispatcher: CoroutineDispatcher
    ) : this(
        getSongsUseCase,
        getPlaylistsUseCase,
        localMusicSource,
        permissionManager,
        playSongUseCase,
        toggleFavoriteUseCase,
        addSongToPlaylistUseCase,
        removeDownloadUseCase,
        createPlaylistUseCase,
        songDownloadHelper,
        musicRepository,
        defaultDispatcher,
        renamePlaylistUseCase,
        deletePlaylistUseCase,
        setPlaylistCoverUseCase as SetPlaylistCoverUseCase?,
        null
    )

    constructor(
        getSongsUseCase: GetSongsUseCase,
        getPlaylistsUseCase: GetPlaylistsUseCase,
        localMusicSource: LocalMusicSource,
        permissionManager: PermissionManager,
        playSongUseCase: com.arclune.domain.usecase.PlaySongUseCase,
        toggleFavoriteUseCase: ToggleFavoriteUseCase,
        addSongToPlaylistUseCase: AddSongToPlaylistUseCase,
        removeDownloadUseCase: RemoveDownloadUseCase,
        createPlaylistUseCase: CreatePlaylistUseCase,
        songDownloadHelper: SongDownloadHelper,
        musicRepository: MusicRepository,
        @Dispatcher(ArcluneDispatchers.Default) defaultDispatcher: CoroutineDispatcher
    ) : this(
        getSongsUseCase,
        getPlaylistsUseCase,
        localMusicSource,
        permissionManager,
        playSongUseCase,
        toggleFavoriteUseCase,
        addSongToPlaylistUseCase,
        removeDownloadUseCase,
        createPlaylistUseCase,
        songDownloadHelper,
        musicRepository,
        defaultDispatcher,
        RenamePlaylistUseCase(musicRepository),
        DeletePlaylistUseCase(musicRepository),
        null
    )

    constructor(
        getSongsUseCase: GetSongsUseCase,
        getPlaylistsUseCase: GetPlaylistsUseCase,
        localMusicSource: LocalMusicSource,
        permissionManager: PermissionManager,
        playSongUseCase: com.arclune.domain.usecase.PlaySongUseCase,
        toggleFavoriteUseCase: ToggleFavoriteUseCase,
        addSongToPlaylistUseCase: AddSongToPlaylistUseCase,
        removeDownloadUseCase: RemoveDownloadUseCase,
        createPlaylistUseCase: CreatePlaylistUseCase,
        songDownloadHelper: SongDownloadHelper,
        musicRepository: MusicRepository
    ) : this(
        getSongsUseCase,
        getPlaylistsUseCase,
        localMusicSource,
        permissionManager,
        playSongUseCase,
        toggleFavoriteUseCase,
        addSongToPlaylistUseCase,
        removeDownloadUseCase,
        createPlaylistUseCase,
        songDownloadHelper,
        musicRepository,
        Dispatchers.Default,
        RenamePlaylistUseCase(musicRepository),
        DeletePlaylistUseCase(musicRepository),
        null
    )

    val favoriteSongIds: StateFlow<Set<MediaId>> =
        (bookmarksRepository?.observeBookmarkedSongIds() ?: musicRepository.getFavoriteSongIds())
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    val bookmarkCounts: StateFlow<BookmarkCounts> =
        (bookmarksRepository?.observeCounts()
            ?: musicRepository.getFavoriteSongIds().map { ids ->
                BookmarkCounts(all = ids.size, songs = ids.size)
            })
            .catch { emit(BookmarkCounts()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), BookmarkCounts())

    fun observeIsPlaylistBookmarked(playlistId: Long): kotlinx.coroutines.flow.Flow<Boolean> =
        bookmarksRepository?.observeIsPlaylistBookmarked(playlistId) ?: flowOf(false)

    fun toggleBookmarkPlaylist(playlist: Playlist) {
        val repo = bookmarksRepository ?: return
        viewModelScope.launch {
            try {
                val fallbackArt = playlistCovers.value[playlist.id]?.firstOrNull()?.toString()
                val bookmarked = repo.togglePlaylistBookmark(playlist, fallbackArtworkUrl = fallbackArt)
                emitFeedback(if (bookmarked) "Bookmarked \"${playlist.name}\"" else "Removed bookmark for \"${playlist.name}\"")
            } catch (_: Exception) {
                emitFeedback("Unable to update bookmark", isError = true)
            }
        }
    }

    val playlists: StateFlow<List<Playlist>> = getPlaylistsUseCase()
        .map { prioritizeUserPlaylists(it) }
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /**
     * Derived playlist collage artworks for playlists lacking a custom [Playlist.coverPath].
     * Reuses [selectPlaylistCollageArtworks], skips playlists that already have custom covers,
     * caps quick-rail queries cleanly, and isolates per-playlist errors.
     */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val playlistCovers: StateFlow<Map<Long, List<Uri>>> =
        playlists
            .map { list -> list.take(MAX_QUICK_RAIL_PLAYLISTS) }
            .distinctUntilChanged()
            .flatMapLatest { railPlaylists ->
                val needsCollage = railPlaylists.filter { it.coverPath.isNullOrBlank() }
                if (needsCollage.isEmpty()) {
                    flowOf(emptyMap())
                } else {
                    combine(
                        needsCollage.map { playlist ->
                            musicRepository.getPlaylistSongs(playlist.id)
                                .map { tracks -> playlist.id to selectPlaylistCollageArtworks(tracks) }
                                .distinctUntilChanged()
                                .catch { emit(playlist.id to emptyList()) }
                        }
                    ) { pairs -> pairs.toMap() }
                }
            }
            .flowOn(defaultDispatcher)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    /**
     * Canonical download records for the context-menu download affordance and active download summary.
     */
    val songDownloads: StateFlow<List<Download>> = songDownloadHelper.observeDownloads()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun downloadMenuState(song: Song): SongDownloadMenuState =
        songDownloadHelper.menuState(song, songDownloads.value)

    fun downloadSong(song: Song) {
        viewModelScope.launch { songDownloadHelper.download(song) }
    }

    fun observeIsFavorite(songId: MediaId): kotlinx.coroutines.flow.Flow<Boolean> =
        musicRepository.observeIsFavorite(songId)

    private val _uiState = MutableStateFlow(LibraryUiState())
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()

    private var feedbackJob: kotlinx.coroutines.Job? = null
    private var nextFeedbackId = 0L

    fun dismissFeedback() {
        feedbackJob?.cancel()
        _uiState.update { it.copy(feedbackMessage = null) }
    }

    private fun emitFeedback(message: String, isError: Boolean = false) {
        val id = ++nextFeedbackId
        feedbackJob?.cancel()
        _uiState.update {
            it.copy(feedbackMessage = LibraryFeedbackMessage(id = id, message = message, isError = isError))
        }
        feedbackJob = viewModelScope.launch {
            kotlinx.coroutines.delay(FEEDBACK_AUTO_DISMISS_MS)
            _uiState.update { state ->
                if (state.feedbackMessage?.id == id) state.copy(feedbackMessage = null) else state
            }
        }
    }

    fun playSong(song: Song) {
        val songs = (uiState.value.contentState as? LibraryContentState.Loaded)?.songs.orEmpty()
        playSongInContext(song, songs)
    }

    fun playDownloadedSong(song: Song) {
        val songs = (uiState.value.contentState as? LibraryContentState.Loaded)?.songs.orEmpty()
        playSongInContext(song, filterDownloadedSongs(songs))
    }

    fun playAlbumSong(song: Song, albumId: String) {
        val songs = (uiState.value.contentState as? LibraryContentState.Loaded)?.songs.orEmpty()
        val albumSongs = LocalMusicSource.groupSongsByAlbumId(songs)[albumId].orEmpty()
        playSongInContext(song, albumSongs)
    }

    fun playArtistSong(song: Song, artistId: String) {
        val songs = (uiState.value.contentState as? LibraryContentState.Loaded)?.songs.orEmpty()
        val artistSongs = LocalMusicSource.groupSongsByArtistId(songs)[artistId].orEmpty()
        playSongInContext(song, artistSongs)
    }

    fun playAllAlbum(albumId: String) {
        val songs = (uiState.value.contentState as? LibraryContentState.Loaded)?.songs.orEmpty()
        val albumSongs = LocalMusicSource.groupSongsByAlbumId(songs)[albumId].orEmpty()
        if (albumSongs.isNotEmpty()) {
            playSongInContext(albumSongs.first(), albumSongs)
        }
    }

    fun shuffleAlbum(albumId: String) {
        val songs = (uiState.value.contentState as? LibraryContentState.Loaded)?.songs.orEmpty()
        val albumSongs = LocalMusicSource.groupSongsByAlbumId(songs)[albumId].orEmpty()
        playShuffledInContext(albumSongs)
    }

    fun playAllArtist(artistId: String) {
        val songs = (uiState.value.contentState as? LibraryContentState.Loaded)?.songs.orEmpty()
        val artistSongs = LocalMusicSource.groupSongsByArtistId(songs)[artistId].orEmpty()
        if (artistSongs.isNotEmpty()) {
            playSongInContext(artistSongs.first(), artistSongs)
        }
    }

    fun shuffleArtist(artistId: String) {
        val songs = (uiState.value.contentState as? LibraryContentState.Loaded)?.songs.orEmpty()
        val artistSongs = LocalMusicSource.groupSongsByArtistId(songs)[artistId].orEmpty()
        playShuffledInContext(artistSongs)
    }

    private fun playSongInContext(song: Song, contextQueue: List<Song>) {
        viewModelScope.launch {
            val queue = if (contextQueue.any { it.id == song.id }) {
                contextQueue
            } else {
                listOf(song)
            }
            playSongUseCase(song, queue)
        }
    }

    private fun playShuffledInContext(contextQueue: List<Song>) {
        if (contextQueue.isEmpty()) return
        viewModelScope.launch {
            playSongUseCase.playShuffled(contextQueue)
        }
    }

    fun toggleFavorite(songId: MediaId) {
        viewModelScope.launch {
            try {
                val added = toggleFavoriteUseCase(songId)
                emitFeedback(if (added) "Added to Bookmarks" else "Removed from Bookmarks")
            } catch (_: Exception) {
                emitFeedback("Could not update Bookmarks", isError = true)
            }
        }
    }

    fun addSongToPlaylist(playlistId: Long, songId: MediaId) {
        viewModelScope.launch {
            try {
                addSongToPlaylistUseCase(playlistId, songId)
                val targetName = playlists.value.firstOrNull { it.id == playlistId }?.name
                emitFeedback(
                    if (!targetName.isNullOrBlank()) "Added to \"$targetName\"" else "Added to playlist"
                )
            } catch (_: Exception) {
                emitFeedback("Could not add to playlist", isError = true)
            }
        }
    }

    fun createPlaylistAndAddSong(name: String, songId: MediaId) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            try {
                val newId = createPlaylistUseCase(trimmed)
                addSongToPlaylistUseCase(newId, songId)
                loadMusic(forceRefresh = false)
                emitFeedback("Created \"$trimmed\" and added track")
            } catch (_: Exception) {
                emitFeedback("Could not create playlist", isError = true)
            }
        }
    }

    fun renamePlaylist(playlistId: Long, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            try {
                renamePlaylistUseCase(playlistId, trimmed)
                emitFeedback("Renamed playlist to \"$trimmed\"")
            } catch (_: Exception) {
                emitFeedback("Could not rename playlist", isError = true)
            }
        }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            try {
                deletePlaylistUseCase(playlistId)
                emitFeedback("Playlist deleted")
            } catch (_: Exception) {
                emitFeedback("Could not delete playlist", isError = true)
            }
        }
    }

    fun setPlaylistCover(playlistId: Long, uri: Uri) {
        val useCase = setPlaylistCoverUseCase ?: return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                useCase(playlistId, uri)
                emitFeedback("Playlist cover updated")
            } catch (_: Exception) {
                emitFeedback("Could not update playlist cover", isError = true)
            }
        }
    }

    fun deleteLocalSong(song: Song) {
        viewModelScope.launch {
            try {
                musicRepository.deleteLocalSong(song)
                refresh()
                emitFeedback("Deleted \"${song.title}\"")
            } catch (e: Exception) {
                android.util.Log.e("LibraryViewModel", "Error deleting local song: ${song.title}", e)
                emitFeedback("Could not delete \"${song.title}\"", isError = true)
            }
        }
    }

    fun deleteDownloadedSong(song: Song) {
        deleteLocalSong(song)
    }

    private var libraryJob: kotlinx.coroutines.Job? = null
    private var sortJob: kotlinx.coroutines.Job? = null
    private val sortGeneration = java.util.concurrent.atomic.AtomicLong(0L)

    init {
        checkPermissionAndLoad()
    }

    fun checkPermissionAndLoad() {
        if (permissionManager.hasAudioPermission()) {
            loadMusic()
        } else {
            _uiState.update { it.copy(contentState = LibraryContentState.PermissionRequired) }
        }
    }

    fun onPermissionResult(granted: Boolean) {
        if (granted) {
            loadMusic(forceRefresh = true)
        } else {
            _uiState.update { it.copy(contentState = LibraryContentState.PermissionDenied) }
        }
    }

    fun loadMusic(forceRefresh: Boolean = false) {
        if (forceRefresh) {
            _uiState.update { it.copy(isRefreshing = true) }
            localMusicSource.clearCache()
        } else if (_uiState.value.contentState !is LibraryContentState.Loaded) {
            _uiState.update { it.copy(contentState = LibraryContentState.Loading) }
        }

        if (libraryJob?.isActive == true && !forceRefresh) {
            return
        }

        libraryJob?.cancel()
        libraryJob = viewModelScope.launch {
            try {
                kotlinx.coroutines.flow.combine(
                    getSongsUseCase(),
                    getPlaylistsUseCase()
                ) { songs, playlists ->
                    songs to prioritizeUserPlaylists(playlists)
                }.collect { (songs, playlists) ->
                    // Phase 1.1: groupBy + multi-sort over the full library per
                    // emission. CPU-bound (HomeViewModel already does this on
                    // IO); keep it off Main, publish the result back on Main.
                    val sortGenAtStart = sortGeneration.get()
                    val derived = withContext(defaultDispatcher) {
                        val albums = LocalMusicSource.deriveAlbums(songs)
                        val artists = LocalMusicSource.deriveArtists(songs)
                        val latestSort = _uiState.value.sortOption
                        val sortedSongs = sortSongs(songs, latestSort)
                        Triple(albums, artists, sortedSongs)
                    }
                    val (albums, artists, sortedSongs) = derived

                    if (songs.isEmpty()) {
                        _uiState.update {
                            it.copy(
                                contentState = LibraryContentState.Empty,
                                isRefreshing = false
                            )
                        }
                    } else {
                        val finalSongs = if (sortGeneration.get() != sortGenAtStart) {
                            withContext(defaultDispatcher) { sortSongs(songs, _uiState.value.sortOption) }
                        } else {
                            sortedSongs
                        }
                        _uiState.update {
                            it.copy(
                                contentState = LibraryContentState.Loaded(
                                    songs = finalSongs,
                                    albums = albums,
                                    artists = artists,
                                    playlists = playlists
                                ),
                                isRefreshing = false
                            )
                        }
                    }
                }
            } catch (e: SecurityException) {
                _uiState.update {
                    it.copy(
                        contentState = LibraryContentState.PermissionDenied,
                        isRefreshing = false
                    )
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                // Superseded load (forceRefresh cancels the prior job): stay
                // silent so the stale job can never clear a newer load's state.
                throw e
            } catch (e: Exception) {
                // Phase 1.5: a failed refresh must not destroy previously valid
                // data. Keep the existing Loaded content and just end the
                // refresh; only surface Error when there is nothing to show.
                _uiState.update { current ->
                    if (current.contentState is LibraryContentState.Loaded) {
                        current.copy(isRefreshing = false)
                    } else {
                        current.copy(
                            contentState = LibraryContentState.Error(
                                com.arclune.ui.components.UserFriendlyErrorFormatter.format(
                                    e,
                                    "Failed to load audio library"
                                )
                            ),
                            isRefreshing = false
                        )
                    }
                }
            }
        }
    }

    fun selectTab(tab: LibraryTab) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun setSortOption(option: SongSortOption) {
        val gen = sortGeneration.incrementAndGet()
        sortJob?.cancel()
        val currentContent = _uiState.value.contentState as? LibraryContentState.Loaded
        if (currentContent == null) {
            _uiState.update { it.copy(sortOption = option) }
            return
        }
        val snapshotSongs = currentContent.songs
        if (snapshotSongs.size <= SYNC_SORT_THRESHOLD) {
            val sortedSongs = sortSongs(snapshotSongs, option)
            _uiState.update { current ->
                val latestLoaded = current.contentState as? LibraryContentState.Loaded
                if (latestLoaded != null) {
                    current.copy(sortOption = option, contentState = latestLoaded.copy(songs = sortedSongs))
                } else {
                    current.copy(sortOption = option)
                }
            }
            return
        }
        _uiState.update { it.copy(sortOption = option) }
        sortJob = viewModelScope.launch {
            val sortedSongs = withContext(defaultDispatcher) {
                sortSongs(snapshotSongs, option)
            }
            if (sortGeneration.get() != gen) return@launch
            _uiState.update { current ->
                val latestLoaded = current.contentState as? LibraryContentState.Loaded ?: return@update current
                if (current.sortOption != option) return@update current
                current.copy(contentState = latestLoaded.copy(songs = sortedSongs))
            }
        }
    }

    fun refresh() {
        if (permissionManager.hasAudioPermission()) {
            loadMusic(forceRefresh = true)
        } else {
            _uiState.update {
                it.copy(
                    contentState = LibraryContentState.PermissionRequired,
                    isRefreshing = false
                )
            }
        }
    }

    companion object {
        private const val MAX_QUICK_RAIL_PLAYLISTS = 12
        private const val SYNC_SORT_THRESHOLD = 250
        internal const val FEEDBACK_AUTO_DISMISS_MS = 2200L

        /**
         * Orders playlists so all user-created playlists (`!isCurated`) appear before
         * all curated playlists (`isCurated`), preserving the exact internal order
         * within each group.
         */
        fun prioritizeUserPlaylists(playlists: List<Playlist>): List<Playlist> {
            if (playlists.size <= 1) return playlists
            val (userCreated, curated) = playlists.partition { !it.isCurated }
            return if (userCreated.isEmpty() || curated.isEmpty()) {
                playlists
            } else {
                userCreated + curated
            }
        }

        fun filterDownloadedSongs(songs: List<Song>): List<Song> {
            return songs.filter {
                it.isDownloaded ||
                    (it.id.value.startsWith("download_") && it.localAudioUri != null)
            }
        }

        fun sortSongs(songs: List<Song>, sortOption: SongSortOption): List<Song> {
            return when (sortOption) {
                SongSortOption.TITLE -> songs.sortedBy { it.title.lowercase() }
                SongSortOption.ARTIST -> songs.sortedWith(
                    compareBy({ it.artist.lowercase() }, { it.title.lowercase() })
                )
                SongSortOption.ALBUM -> songs.sortedWith(
                    compareBy({ it.album.lowercase() }, { it.trackNumber })
                )
                SongSortOption.DURATION -> songs.sortedByDescending { it.durationMs }
                SongSortOption.DATE_ADDED -> songs.sortedByDescending { it.dateAdded }
            }
        }
    }
}

package com.arclune.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arclune.core.common.Result
import com.arclune.core.model.MediaId
import com.arclune.domain.catalog.CatalogAlbum
import com.arclune.domain.catalog.CatalogArtist
import com.arclune.domain.catalog.toPlayableSongOrNull
import com.arclune.domain.model.Album
import com.arclune.domain.model.Artist
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.Download
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongDownloadMenuState
import com.arclune.domain.model.SongSource
import com.arclune.domain.playback.PlaybackResolutionState
import com.arclune.domain.playback.toRecordingIdentity
import com.arclune.domain.provider.ProviderFormatter
import com.arclune.playback.PlaybackController
import com.arclune.playback.resolution.PlaybackResolutionCoordinator
import com.arclune.domain.repository.CatalogBatchResult
import com.arclune.domain.repository.CatalogRepository
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.search.SearchLandingPersonalizer
import com.arclune.domain.search.SearchQueryNormalizer
import com.arclune.domain.search.SearchRelevanceScorer
import com.arclune.domain.usecase.AddSongToPlaylistUseCase
import com.arclune.domain.usecase.CreatePlaylistUseCase
import com.arclune.domain.usecase.GetFavoriteSongsUseCase
import com.arclune.domain.usecase.GetPlaylistSongsUseCase
import com.arclune.domain.usecase.GetPlaylistsUseCase
import com.arclune.domain.usecase.GetRecentlyPlayedUseCase
import com.arclune.domain.usecase.GetSearchHistoryUseCase
import com.arclune.domain.usecase.SaveSearchQueryUseCase
import com.arclune.domain.usecase.SearchDiscoveryUseCase
import com.arclune.domain.usecase.SearchSongsUseCase
import com.arclune.domain.usecase.ToggleFavoriteUseCase
import com.arclune.ui.downloads.SongDownloadHelper
import com.arclune.ui.library.CatalogCollectionRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import javax.inject.Inject

enum class SearchCategory(val title: String) {
    ALL("All"),
    SONGS("Tracks"),
    ALBUMS("Albums"),
    ARTISTS("Artists"),
    PLAYLISTS("Playlists")
}

data class SearchRemoteAlbumResult(
    val album: CatalogAlbum,
    val routeId: String?,
    val providerLabel: String
)

data class SearchRemoteArtistResult(
    val artist: CatalogArtist,
    val routeId: String?,
    val providerLabel: String
)

data class SearchLandingSection(
    val id: String,
    val title: String,
    val subtitle: String,
    val songs: List<Song>
)

data class SearchLandingState(
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val hasLoaded: Boolean = false,
    val recentSearches: List<String> = emptyList(),
    val recentlyPlayed: List<Song> = emptyList(),
    val favorites: List<Song> = emptyList(),
    val suggestedTracks: List<Song> = emptyList(),
    val playlistTracks: List<Song> = emptyList()
) {
    val sections: List<SearchLandingSection>
        get() = buildList {
            if (recentlyPlayed.isNotEmpty()) {
                add(
                    SearchLandingSection(
                        id = SECTION_RECENTLY_PLAYED,
                        title = "Jump Back In",
                        subtitle = "Recently played on your device",
                        songs = recentlyPlayed
                    )
                )
            }
            if (favorites.isNotEmpty()) {
                add(
                    SearchLandingSection(
                        id = SECTION_FAVORITES,
                        title = "Favorites",
                        subtitle = "Your liked tracks",
                        songs = favorites
                    )
                )
            }
            if (suggestedTracks.isNotEmpty()) {
                add(
                    SearchLandingSection(
                        id = SECTION_SUGGESTED,
                        title = "Suggested For You",
                        subtitle = "Based on your listening habits",
                        songs = suggestedTracks
                    )
                )
            }
            if (playlistTracks.isNotEmpty()) {
                add(
                    SearchLandingSection(
                        id = SECTION_PLAYLIST_TRACKS,
                        title = "From Your Playlists",
                        subtitle = "Quick picks from your collections",
                        songs = playlistTracks
                    )
                )
            }
        }

    val hasContent: Boolean
        get() = sections.isNotEmpty()

    companion object {
        const val SECTION_RECENTLY_PLAYED = "recently_played"
        const val SECTION_FAVORITES = "favorites"
        const val SECTION_SUGGESTED = "suggested"
        const val SECTION_PLAYLIST_TRACKS = "playlist_tracks"
    }
}

data class SearchUiState(
    val query: String = "",
    val selectedCategory: SearchCategory = SearchCategory.ALL,
    val results: List<Song> = emptyList(), // "On This Device" local tracks
    val localAlbums: List<Album> = emptyList(),
    val localArtists: List<Artist> = emptyList(),
    val onlineResults: List<DiscoveryItem> = emptyList(), // "Online Catalog" remote tracks
    val onlineAlbums: List<SearchRemoteAlbumResult> = emptyList(),
    val onlineArtists: List<SearchRemoteArtistResult> = emptyList(),
    val isSearching: Boolean = false,
    val isSearchingOnline: Boolean = false,
    val isSearchingAlbums: Boolean = false,
    val isSearchingArtists: Boolean = false,
    val trackErrorMessage: String? = null,
    val albumErrorMessage: String? = null,
    val artistErrorMessage: String? = null,
    val partialWarningMessage: String? = null,
    val downloadErrorMessage: String? = null,
    val searchHistory: List<String> = emptyList(),
    val prefixSuggestions: List<String> = emptyList(),
    val landingState: SearchLandingState = SearchLandingState()
)

@HiltViewModel
class SearchViewModel private constructor(
    private val searchSongsUseCase: SearchSongsUseCase,
    private val searchDiscoveryUseCase: SearchDiscoveryUseCase,
    private val playSongUseCase: com.arclune.domain.usecase.PlaySongUseCase,
    private val toggleFavoriteUseCase: ToggleFavoriteUseCase,
    private val addSongToPlaylistUseCase: AddSongToPlaylistUseCase,
    private val createPlaylistUseCase: CreatePlaylistUseCase,
    private val getPlaylistsUseCase: GetPlaylistsUseCase,
    private val songDownloadHelper: SongDownloadHelper,
    private val musicRepository: MusicRepository,
    private val catalogRepository: CatalogRepository?,
    private val resolutionCoordinator: PlaybackResolutionCoordinator?,
    private val playbackController: PlaybackController?,
    private val getSearchHistoryUseCase: GetSearchHistoryUseCase?,
    private val saveSearchQueryUseCase: SaveSearchQueryUseCase?,
    private val getRecentlyPlayedUseCase: GetRecentlyPlayedUseCase?,
    private val getFavoriteSongsUseCase: GetFavoriteSongsUseCase?,
    private val getPlaylistSongsUseCase: GetPlaylistSongsUseCase?,
    @Suppress("UNUSED_PARAMETER") marker: Unit
) : ViewModel() {

    @Inject
    constructor(
        searchSongsUseCase: SearchSongsUseCase,
        searchDiscoveryUseCase: SearchDiscoveryUseCase,
        playSongUseCase: com.arclune.domain.usecase.PlaySongUseCase,
        toggleFavoriteUseCase: ToggleFavoriteUseCase,
        addSongToPlaylistUseCase: AddSongToPlaylistUseCase,
        createPlaylistUseCase: CreatePlaylistUseCase,
        getPlaylistsUseCase: GetPlaylistsUseCase,
        songDownloadHelper: SongDownloadHelper,
        musicRepository: MusicRepository,
        catalogRepository: CatalogRepository,
        resolutionCoordinator: PlaybackResolutionCoordinator,
        playbackController: PlaybackController,
        getSearchHistoryUseCase: GetSearchHistoryUseCase,
        saveSearchQueryUseCase: SaveSearchQueryUseCase,
        getRecentlyPlayedUseCase: GetRecentlyPlayedUseCase,
        getFavoriteSongsUseCase: GetFavoriteSongsUseCase,
        getPlaylistSongsUseCase: GetPlaylistSongsUseCase
    ) : this(
        searchSongsUseCase = searchSongsUseCase,
        searchDiscoveryUseCase = searchDiscoveryUseCase,
        playSongUseCase = playSongUseCase,
        toggleFavoriteUseCase = toggleFavoriteUseCase,
        addSongToPlaylistUseCase = addSongToPlaylistUseCase,
        createPlaylistUseCase = createPlaylistUseCase,
        getPlaylistsUseCase = getPlaylistsUseCase,
        songDownloadHelper = songDownloadHelper,
        musicRepository = musicRepository,
        catalogRepository = catalogRepository as CatalogRepository?,
        resolutionCoordinator = resolutionCoordinator as PlaybackResolutionCoordinator?,
        playbackController = playbackController as PlaybackController?,
        getSearchHistoryUseCase = getSearchHistoryUseCase as GetSearchHistoryUseCase?,
        saveSearchQueryUseCase = saveSearchQueryUseCase as SaveSearchQueryUseCase?,
        getRecentlyPlayedUseCase = getRecentlyPlayedUseCase as GetRecentlyPlayedUseCase?,
        getFavoriteSongsUseCase = getFavoriteSongsUseCase as GetFavoriteSongsUseCase?,
        getPlaylistSongsUseCase = getPlaylistSongsUseCase as GetPlaylistSongsUseCase?,
        marker = Unit
    )

    constructor(
        searchSongsUseCase: SearchSongsUseCase,
        searchDiscoveryUseCase: SearchDiscoveryUseCase,
        playSongUseCase: com.arclune.domain.usecase.PlaySongUseCase,
        toggleFavoriteUseCase: ToggleFavoriteUseCase,
        addSongToPlaylistUseCase: AddSongToPlaylistUseCase,
        createPlaylistUseCase: CreatePlaylistUseCase,
        getPlaylistsUseCase: GetPlaylistsUseCase,
        songDownloadHelper: SongDownloadHelper,
        musicRepository: MusicRepository,
        catalogRepository: CatalogRepository
    ) : this(
        searchSongsUseCase = searchSongsUseCase,
        searchDiscoveryUseCase = searchDiscoveryUseCase,
        playSongUseCase = playSongUseCase,
        toggleFavoriteUseCase = toggleFavoriteUseCase,
        addSongToPlaylistUseCase = addSongToPlaylistUseCase,
        createPlaylistUseCase = createPlaylistUseCase,
        getPlaylistsUseCase = getPlaylistsUseCase,
        songDownloadHelper = songDownloadHelper,
        musicRepository = musicRepository,
        catalogRepository = catalogRepository as CatalogRepository?,
        resolutionCoordinator = null,
        playbackController = null,
        getSearchHistoryUseCase = null,
        saveSearchQueryUseCase = null,
        getRecentlyPlayedUseCase = null,
        getFavoriteSongsUseCase = null,
        getPlaylistSongsUseCase = null,
        marker = Unit
    )

    constructor(
        searchSongsUseCase: SearchSongsUseCase,
        searchDiscoveryUseCase: SearchDiscoveryUseCase,
        playSongUseCase: com.arclune.domain.usecase.PlaySongUseCase,
        toggleFavoriteUseCase: ToggleFavoriteUseCase,
        addSongToPlaylistUseCase: AddSongToPlaylistUseCase,
        createPlaylistUseCase: CreatePlaylistUseCase,
        getPlaylistsUseCase: GetPlaylistsUseCase,
        songDownloadHelper: SongDownloadHelper,
        musicRepository: MusicRepository
    ) : this(
        searchSongsUseCase = searchSongsUseCase,
        searchDiscoveryUseCase = searchDiscoveryUseCase,
        playSongUseCase = playSongUseCase,
        toggleFavoriteUseCase = toggleFavoriteUseCase,
        addSongToPlaylistUseCase = addSongToPlaylistUseCase,
        createPlaylistUseCase = createPlaylistUseCase,
        getPlaylistsUseCase = getPlaylistsUseCase,
        songDownloadHelper = songDownloadHelper,
        musicRepository = musicRepository,
        catalogRepository = null,
        resolutionCoordinator = null,
        playbackController = null,
        getSearchHistoryUseCase = null,
        saveSearchQueryUseCase = null,
        getRecentlyPlayedUseCase = null,
        getFavoriteSongsUseCase = null,
        getPlaylistSongsUseCase = null,
        marker = Unit
    )

    constructor(
        searchSongsUseCase: SearchSongsUseCase,
        searchDiscoveryUseCase: SearchDiscoveryUseCase,
        playSongUseCase: com.arclune.domain.usecase.PlaySongUseCase,
        toggleFavoriteUseCase: ToggleFavoriteUseCase,
        addSongToPlaylistUseCase: AddSongToPlaylistUseCase,
        createPlaylistUseCase: CreatePlaylistUseCase,
        getPlaylistsUseCase: GetPlaylistsUseCase,
        songDownloadHelper: SongDownloadHelper,
        musicRepository: MusicRepository,
        catalogRepository: CatalogRepository?,
        getSearchHistoryUseCase: GetSearchHistoryUseCase?,
        saveSearchQueryUseCase: SaveSearchQueryUseCase?,
        getRecentlyPlayedUseCase: GetRecentlyPlayedUseCase?,
        getFavoriteSongsUseCase: GetFavoriteSongsUseCase?,
        getPlaylistSongsUseCase: GetPlaylistSongsUseCase?
    ) : this(
        searchSongsUseCase = searchSongsUseCase,
        searchDiscoveryUseCase = searchDiscoveryUseCase,
        playSongUseCase = playSongUseCase,
        toggleFavoriteUseCase = toggleFavoriteUseCase,
        addSongToPlaylistUseCase = addSongToPlaylistUseCase,
        createPlaylistUseCase = createPlaylistUseCase,
        getPlaylistsUseCase = getPlaylistsUseCase,
        songDownloadHelper = songDownloadHelper,
        musicRepository = musicRepository,
        catalogRepository = catalogRepository,
        resolutionCoordinator = null,
        playbackController = null,
        getSearchHistoryUseCase = getSearchHistoryUseCase,
        saveSearchQueryUseCase = saveSearchQueryUseCase,
        getRecentlyPlayedUseCase = getRecentlyPlayedUseCase,
        getFavoriteSongsUseCase = getFavoriteSongsUseCase,
        getPlaylistSongsUseCase = getPlaylistSongsUseCase,
        marker = Unit
    )

    private val queryNormalizer = SearchQueryNormalizer()
    private val resultNormalizer = com.arclune.domain.search.SearchResultNormalizer(queryNormalizer)
    private val relevanceScorer = SearchRelevanceScorer()

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private val _fallbackResolutionState = MutableStateFlow<PlaybackResolutionState>(PlaybackResolutionState.Waiting())
    val playbackResolutionState: StateFlow<PlaybackResolutionState>
        get() = resolutionCoordinator?.resolutionState ?: _fallbackResolutionState.asStateFlow()

    val favoriteSongIds: StateFlow<Set<MediaId>> = musicRepository.getFavoriteSongIds()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    /**
     * User playlists for the shared Add-to-Playlist chooser. Favorites is always
     * offered by the chooser as the permanent system entry, so streamed-only and
     * downloaded results can be filed without creating a playlist first.
     */
    val playlists: StateFlow<List<Playlist>> = getPlaylistsUseCase()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /**
     * Canonical download records for the context-menu download affordance.
     * The menu row flips Ready/Busy/Done reactively as downloads progress.
     */
    val songDownloads: StateFlow<List<Download>> = songDownloadHelper.observeDownloads()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun downloadMenuState(song: Song): SongDownloadMenuState =
        songDownloadHelper.menuState(song, songDownloads.value)

    fun downloadSong(song: Song) {
        viewModelScope.launch {
            val res = songDownloadHelper.downloadWithResult(song)
            if (!res.started && !res.errorMessage.isNullOrBlank()) {
                _uiState.update { it.copy(downloadErrorMessage = res.errorMessage) }
            }
        }
    }

    fun clearDownloadError() {
        _uiState.update { it.copy(downloadErrorMessage = null) }
    }

    fun playSong(song: Song) {
        viewModelScope.launch {
            playSongUseCase(song, _uiState.value.results)
        }
    }

    fun playLandingSong(song: Song, sectionSongs: List<Song>) {
        viewModelScope.launch {
            val queue = if (sectionSongs.isNotEmpty()) sectionSongs else listOf(song)
            playSongUseCase(song, queue)
        }
    }

    fun toggleFavorite(songId: MediaId) {
        viewModelScope.launch {
            try { toggleFavoriteUseCase(songId) } catch (_: Exception) {}
        }
    }

    fun addSongToPlaylist(playlistId: Long, songId: MediaId) {
        viewModelScope.launch {
            try { addSongToPlaylistUseCase(playlistId, songId) } catch (_: Exception) {}
        }
    }

    fun createPlaylistAndAddSong(name: String, songId: MediaId) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            try {
                val newId = createPlaylistUseCase(trimmed)
                addSongToPlaylistUseCase(newId, songId)
            } catch (_: Exception) {}
        }
    }

    private var searchJob: Job? = null
    private var searchGeneration = 0L
    private var landingJob: Job? = null
    private var landingGeneration = 0L
    private var historyObserverJob: Job? = null

    @Volatile
    private var cachedRecentlyPlayedIds: Set<String> = emptySet()

    @Volatile
    private var cachedFavoriteKeys: Set<String> = emptySet()

    init {
        observeSearchHistory()
        loadLandingContent(forceRefresh = false)
    }

    private fun observeSearchHistory() {
        val useCase = getSearchHistoryUseCase ?: return
        historyObserverJob?.cancel()
        historyObserverJob = viewModelScope.launch {
            safeFlow(useCase()).collect { history ->
                val cleaned = history
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .distinctBy { it.lowercase() }
                _uiState.update { state ->
                    val prefixSuggestions = if (state.query.isBlank()) {
                        emptyList()
                    } else {
                        SearchLandingPersonalizer.buildPrefixSuggestions(state.query, cleaned)
                    }
                    state.copy(
                        searchHistory = cleaned,
                        prefixSuggestions = prefixSuggestions,
                        landingState = state.landingState.copy(
                            recentSearches = cleaned.take(SearchLandingPersonalizer.MAX_RECENT_SEARCHES)
                        )
                    )
                }
            }
        }
    }

    fun refreshLanding() {
        loadLandingContent(forceRefresh = true)
    }

    fun loadLandingContent(forceRefresh: Boolean = false) {
        val current = _uiState.value.landingState
        if (!forceRefresh && (current.isLoading || current.hasLoaded)) return

        landingGeneration += 1
        val generation = landingGeneration
        landingJob?.cancel()

        _uiState.update { state ->
            state.copy(
                landingState = state.landingState.copy(
                    isLoading = true,
                    errorMessage = null
                )
            )
        }

        landingJob = viewModelScope.launch {
            var failureCount = 0
            var attemptedCount = 0

            val recentlyPlayed = try {
                attemptedCount++
                val flow = getRecentlyPlayedUseCase?.invoke() ?: musicRepository.getRecentlyPlayedSongs()
                safeFlow(flow).first()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failureCount++
                emptyList()
            }

            val favorites = try {
                attemptedCount++
                val favFlow = getFavoriteSongsUseCase?.invoke()
                if (favFlow != null) {
                    safeFlow(favFlow).first()
                } else {
                    emptyList()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failureCount++
                emptyList()
            }

            val librarySongs = try {
                attemptedCount++
                safeFlow(musicRepository.getSongs()).first()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failureCount++
                emptyList()
            }

            val playlistTracks = try {
                attemptedCount++
                val allPlaylists = safeFlow(getPlaylistsUseCase()).first()
                    .filter { it.songCount > 0 }
                    .take(MAX_LANDING_PLAYLISTS)
                if (allPlaylists.isEmpty()) {
                    emptyList()
                } else {
                    supervisorScope {
                        allPlaylists.map { playlist ->
                            async {
                                try {
                                    val pFlow = getPlaylistSongsUseCase?.invoke(playlist.id)
                                        ?: musicRepository.getPlaylistSongs(playlist.id)
                                    safeFlow(pFlow).first().take(MAX_TRACKS_PER_LANDING_PLAYLIST)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                    emptyList()
                                }
                            }
                        }.awaitAll().flatten()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failureCount++
                emptyList()
            }

            if (generation != landingGeneration) return@launch

            val filteredRecent = recentlyPlayed.filterNot(::isExcludedFromSearchLanding)
            val filteredFavorites = favorites.filterNot(::isExcludedFromSearchLanding)
            val filteredPlaylistTracks = playlistTracks.filterNot(::isExcludedFromSearchLanding)
            val filteredLibrary = librarySongs.filterNot(::isExcludedFromSearchLanding)

            val historySnapshot = _uiState.value.searchHistory
            val sections = SearchLandingPersonalizer.buildLandingSections(
                recentlyPlayed = filteredRecent,
                favorites = filteredFavorites,
                playlistTracks = filteredPlaylistTracks,
                librarySongs = filteredLibrary,
                recentSearches = historySnapshot
            )

            cachedRecentlyPlayedIds = filteredRecent
                .mapTo(HashSet()) { SearchLandingPersonalizer.canonicalKey(it) }
            cachedFavoriteKeys = filteredFavorites
                .mapTo(HashSet()) { SearchLandingPersonalizer.canonicalKey(it) }

            val allFailed = attemptedCount > 0 && failureCount >= attemptedCount
            val errorMsg = if (allFailed) {
                "Unable to load your music right now."
            } else {
                null
            }

            _uiState.update { state ->
                state.copy(
                    landingState = SearchLandingState(
                        isLoading = false,
                        errorMessage = errorMsg,
                        hasLoaded = true,
                        recentSearches = sections.recentSearches,
                        recentlyPlayed = sections.recentlyPlayed,
                        favorites = sections.favorites,
                        suggestedTracks = sections.suggestedTracks,
                        playlistTracks = sections.playlistTracks
                    )
                )
            }
        }
    }

    private var lastSubmittedQuery: String = ""

    fun submitSearch(queryOverride: String? = null) {
        val target = (queryOverride ?: _uiState.value.query).trim()
        if (target.isEmpty()) return
        val currentState = _uiState.value
        if (target.equals(lastSubmittedQuery, ignoreCase = true) &&
            (currentState.isSearching || currentState.isSearchingOnline)
        ) {
            return
        }
        lastSubmittedQuery = target
        persistSearchQuery(target)
        executeSearch(target, debounceMs = 0L)
    }

    fun selectRecentQuery(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        submitSearch(trimmed)
    }

    fun deleteSearchHistoryEntry(query: String) {
        val useCase = saveSearchQueryUseCase ?: return
        viewModelScope.launch {
            try {
                useCase.delete(query)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    fun clearSearchHistory() {
        val useCase = saveSearchQueryUseCase ?: return
        viewModelScope.launch {
            try {
                useCase.clearAll()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    private fun persistSearchQuery(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        val useCase = saveSearchQueryUseCase ?: return
        viewModelScope.launch {
            try {
                useCase(trimmed)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    fun selectCategory(category: SearchCategory) {
        _uiState.update { it.copy(selectedCategory = category) }
    }

    fun retrySearch() {
        val currentQuery = _uiState.value.query
        if (currentQuery.isBlank()) return
        executeSearch(currentQuery, debounceMs = 0L)
    }

    fun updateQuery(newQuery: String) {
        // Explicit submission only: typing updates local input & history prefix suggestions
        // without firing provider requests on every character.
        if (newQuery.isBlank()) {
            lastSubmittedQuery = ""
            searchGeneration += 1
            searchJob?.cancel()
            _uiState.update {
                it.copy(
                    query = newQuery,
                    results = emptyList(),
                    localAlbums = emptyList(),
                    localArtists = emptyList(),
                    onlineResults = emptyList(),
                    onlineAlbums = emptyList(),
                    onlineArtists = emptyList(),
                    isSearching = false,
                    isSearchingOnline = false,
                    isSearchingAlbums = false,
                    isSearchingArtists = false,
                    trackErrorMessage = null,
                    albumErrorMessage = null,
                    artistErrorMessage = null,
                    partialWarningMessage = null,
                    prefixSuggestions = emptyList()
                )
            }
            return
        }
        _uiState.update { state ->
            state.copy(
                query = newQuery,
                prefixSuggestions = SearchLandingPersonalizer.buildPrefixSuggestions(
                    rawQuery = newQuery,
                    history = state.searchHistory
                )
            )
        }
    }

    private fun executeSearch(newQuery: String, debounceMs: Long) {
        searchGeneration += 1
        val generation = searchGeneration
        searchJob?.cancel()

        if (newQuery.isBlank()) {
            _uiState.update {
                it.copy(
                    query = newQuery,
                    results = emptyList(),
                    localAlbums = emptyList(),
                    localArtists = emptyList(),
                    onlineResults = emptyList(),
                    onlineAlbums = emptyList(),
                    onlineArtists = emptyList(),
                    isSearching = false,
                    isSearchingOnline = false,
                    isSearchingAlbums = false,
                    isSearchingArtists = false,
                    trackErrorMessage = null,
                    albumErrorMessage = null,
                    artistErrorMessage = null,
                    partialWarningMessage = null,
                    prefixSuggestions = emptyList()
                )
            }
            return
        }

        val hasCatalog = catalogRepository != null
        _uiState.update { state ->
            state.copy(
                query = newQuery,
                results = emptyList(),
                localAlbums = emptyList(),
                localArtists = emptyList(),
                onlineResults = emptyList(),
                onlineAlbums = emptyList(),
                onlineArtists = emptyList(),
                isSearching = true,
                isSearchingOnline = true,
                isSearchingAlbums = hasCatalog,
                isSearchingArtists = hasCatalog,
                trackErrorMessage = null,
                albumErrorMessage = null,
                artistErrorMessage = null,
                partialWarningMessage = null,
                prefixSuggestions = SearchLandingPersonalizer.buildPrefixSuggestions(
                    rawQuery = newQuery,
                    history = state.searchHistory
                )
            )
        }

        val trimmedQuery = newQuery.trim()
        searchJob = viewModelScope.launch {
            if (debounceMs > 0L) {
                delay(debounceMs)
            }
            if (generation != searchGeneration) return@launch

            // 1. Local library search (tracks, albums, artists)
            val normalizedQuery = queryNormalizer.normalize(trimmedQuery)
            val localTracks = try {
                val raw = safeFlow(searchSongsUseCase(trimmedQuery)).first()
                rankLocalSongs(raw, normalizedQuery)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }

            val localAlbums = try {
                val allAlbums = safeFlow(musicRepository.getAlbums()).first()
                filterAndRankLocalAlbums(allAlbums, trimmedQuery, normalizedQuery)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }

            val localArtists = try {
                val allArtists = safeFlow(musicRepository.getArtists()).first()
                filterAndRankLocalArtists(allArtists, trimmedQuery, normalizedQuery)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }

            if (generation != searchGeneration) return@launch
            _uiState.update {
                it.copy(
                    results = localTracks,
                    localAlbums = localAlbums,
                    localArtists = localArtists,
                    isSearching = false
                )
            }

            // 2. Concurrent remote searches for Tracks, Albums, and Artists
            supervisorScope {
                val tracksDeferred = async {
                    try {
                        searchDiscoveryUseCase(trimmedQuery)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Result.Error(e, e.message ?: "Unable to search online tracks")
                    }
                }
                val albumsDeferred = async {
                    val repo = catalogRepository ?: return@async null
                    try {
                        repo.searchAlbums(
                            query = trimmedQuery,
                            limitPerProvider = REMOTE_ENTITY_LIMIT_PER_PROVIDER
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        CatalogBatchResult(
                            items = emptyList(),
                            failedProviders = mapOf(
                                "albums" to com.arclune.domain.repository.CatalogProviderFailure(
                                    providerId = "albums",
                                    message = e.message ?: "Unable to search online albums",
                                    cause = e
                                )
                            )
                        )
                    }
                }
                val artistsDeferred = async {
                    val repo = catalogRepository ?: return@async null
                    try {
                        repo.searchArtists(
                            query = trimmedQuery,
                            limitPerProvider = REMOTE_ENTITY_LIMIT_PER_PROVIDER
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        CatalogBatchResult(
                            items = emptyList(),
                            failedProviders = mapOf(
                                "artists" to com.arclune.domain.repository.CatalogProviderFailure(
                                    providerId = "artists",
                                    message = e.message ?: "Unable to search online artists",
                                    cause = e
                                )
                            )
                        )
                    }
                }

                val trackRes = tracksDeferred.await()
                val albumBatch = albumsDeferred.await()
                val artistBatch = artistsDeferred.await()
                if (generation != searchGeneration) return@supervisorScope

                val onlineTracks = when (trackRes) {
                    is Result.Success -> trackRes.data
                    else -> emptyList()
                }
                val trackError = (trackRes as? Result.Error)?.let {
                    it.message?.takeIf { msg -> msg.isNotBlank() } ?: "Unable to load online tracks"
                }

                val mappedAlbums = albumBatch?.items.orEmpty().map { album ->
                    SearchRemoteAlbumResult(
                        album = album,
                        routeId = catalogRepository?.let { repo ->
                            CatalogCollectionRoute.albumRouteIdOrNull(
                                album = album,
                                isSupported = repo::supportsAlbumDetail
                            )
                        },
                        providerLabel = ProviderFormatter.format(album.providerId)
                    )
                }
                val albumError = if (albumBatch != null && albumBatch.isAllFailed) {
                    albumBatch.failedProviders.values.firstOrNull()?.message
                        ?: "Unable to load online albums"
                } else {
                    null
                }

                val mappedArtists = artistBatch?.items.orEmpty().map { artist ->
                    SearchRemoteArtistResult(
                        artist = artist,
                        routeId = catalogRepository?.let { repo ->
                            CatalogCollectionRoute.artistRouteIdOrNull(
                                artist = artist,
                                isSupported = repo::supportsArtistDetail
                            )
                        },
                        providerLabel = ProviderFormatter.format(artist.providerId)
                    )
                }
                val artistError = if (artistBatch != null && artistBatch.isAllFailed) {
                    artistBatch.failedProviders.values.firstOrNull()?.message
                        ?: "Unable to load online artists"
                } else {
                    null
                }

                val hasAnyRemotePartialFailure =
                    (albumBatch?.failedProviders?.isNotEmpty() == true) ||
                        (artistBatch?.failedProviders?.isNotEmpty() == true) ||
                        trackError != null
                val hasAnyRemoteResults =
                    onlineTracks.isNotEmpty() || mappedAlbums.isNotEmpty() || mappedArtists.isNotEmpty()
                val partialWarning = if (hasAnyRemotePartialFailure && hasAnyRemoteResults) {
                    "Some music providers could not be reached."
                } else {
                    null
                }

                _uiState.update {
                    it.copy(
                        onlineResults = onlineTracks,
                        onlineAlbums = mappedAlbums,
                        onlineArtists = mappedArtists,
                        isSearchingOnline = false,
                        isSearchingAlbums = false,
                        isSearchingArtists = false,
                        trackErrorMessage = trackError,
                        albumErrorMessage = albumError,
                        artistErrorMessage = artistError,
                        partialWarningMessage = partialWarning
                    )
                }
            }
        }
    }

    private fun <T> safeFlow(flow: Flow<T>?): Flow<T> =
        (flow ?: emptyFlow()).catch { e ->
            if (e is CancellationException) throw e
        }

    private fun rankLocalSongs(
        songs: List<Song>,
        normalizedQuery: com.arclune.domain.search.NormalizedQuery
    ): List<Song> {
        if (songs.size <= 1 || normalizedQuery.isBlank) return songs
        val favIds = favoriteSongIds.value
        val favKeys = cachedFavoriteKeys
        val recentKeys = cachedRecentlyPlayedIds
        return songs
            .map { song ->
                val item = DiscoveryItem(
                    provider = "local",
                    providerItemId = song.id.value,
                    title = song.title,
                    artist = song.artist,
                    album = song.album,
                    durationMs = song.durationMs,
                    isrc = song.isrc
                )
                val baseScore = relevanceScorer.score(resultNormalizer.normalize(item), normalizedQuery)
                val boost = if (baseScore > 0.0) {
                    val key = SearchLandingPersonalizer.canonicalKey(song)
                    var b = 0.0
                    if (song.id in favIds || key in favKeys) b += FAVORITE_RELEVANCE_BOOST
                    if (key in recentKeys) b += RECENT_RELEVANCE_BOOST
                    b
                } else {
                    0.0
                }
                song to (baseScore + boost)
            }
            .sortedWith(
                compareByDescending<Pair<Song, Double>> { it.second }
                    .thenBy { it.first.title.lowercase() }
                    .thenBy { it.first.id.value }
            )
            .map { it.first }
    }

    private fun filterAndRankLocalAlbums(
        albums: List<Album>,
        rawQuery: String,
        normalizedQuery: com.arclune.domain.search.NormalizedQuery
    ): List<Album> {
        if (albums.isEmpty() || normalizedQuery.isBlank) return emptyList()
        return albums
            .mapNotNull { album ->
                val score = relevanceScorer.scoreAlbum(album.title, album.artist, normalizedQuery)
                val substringMatch = album.title.contains(rawQuery, ignoreCase = true) ||
                    album.artist.contains(rawQuery, ignoreCase = true)
                if (score > 0.0 || substringMatch) album to score else null
            }
            .sortedWith(
                compareByDescending<Pair<Album, Double>> { it.second }
                    .thenBy { it.first.title.lowercase() }
            )
            .map { it.first }
    }

    private fun filterAndRankLocalArtists(
        artists: List<Artist>,
        rawQuery: String,
        normalizedQuery: com.arclune.domain.search.NormalizedQuery
    ): List<Artist> {
        if (artists.isEmpty() || normalizedQuery.isBlank) return emptyList()
        return artists
            .mapNotNull { artist ->
                val score = relevanceScorer.scoreArtist(artist.name, normalizedQuery)
                val substringMatch = artist.name.contains(rawQuery, ignoreCase = true)
                if (score > 0.0 || substringMatch) artist to score else null
            }
            .sortedWith(
                compareByDescending<Pair<Artist, Double>> { it.second }
                    .thenBy { it.first.name.lowercase() }
            )
            .map { it.first }
    }

    private fun isExcludedFromSearchLanding(song: Song): Boolean {
        val canonicalPid = ProviderFormatter.canonicalProviderId(song.providerId)
        return canonicalPid in LANDING_EXCLUDED_PROVIDERS
    }

    internal companion object {
        internal val LANDING_EXCLUDED_PROVIDERS = setOf("internet_archive", "musopen")
        const val SEARCH_DEBOUNCE_MS = 300L
        const val REMOTE_ENTITY_LIMIT_PER_PROVIDER = 12
        const val MAX_LANDING_PLAYLISTS = 3
        const val MAX_TRACKS_PER_LANDING_PLAYLIST = 6
        const val FAVORITE_RELEVANCE_BOOST = 20.0
        const val RECENT_RELEVANCE_BOOST = 12.0
    }

    private var discoveryPlayJob: Job? = null

    fun playDiscoveryItem(item: DiscoveryItem) {
        discoveryPlayJob?.cancel()
        discoveryPlayJob = viewModelScope.launch {
            val identity = item.toRecordingIdentity()
            val song = item.toPlayableSongOrNull()
            if (song == null || song.isPreviewOnly) {
                resolutionCoordinator?.startResolution(identity, viewModelScope)
            }
            if (song != null) {
                playSongUseCase(song, listOf(song))
            }
        }
    }

    fun playResolvedFullSong() {
        val state = playbackResolutionState.value as? PlaybackResolutionState.FullVersionFound ?: return
        val controller = playbackController
        val coordinator = resolutionCoordinator
        if (controller != null && coordinator != null) {
            coordinator.playResolved(controller, viewModelScope)
        } else {
            viewModelScope.launch {
                playSongUseCase(state.resolvedSong, listOf(state.resolvedSong))
            }
        }
    }

    fun retryFullSongResolution() {
        resolutionCoordinator?.retry(viewModelScope, playbackController)
    }

    fun dismissResolutionBanner() {
        resolutionCoordinator?.dismiss()
    }

    fun downloadDiscoveryItem(item: DiscoveryItem) {
        viewModelScope.launch {
            val res = songDownloadHelper.downloadDiscoveryItemWithResult(item)
            if (!res.started && !res.errorMessage.isNullOrBlank()) {
                _uiState.update { it.copy(downloadErrorMessage = res.errorMessage) }
            }
        }
    }

    fun clearQuery() {
        updateQuery("")
    }
}

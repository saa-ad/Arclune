package com.arclune.ui.discover

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arclune.core.common.Result
import com.arclune.core.model.MediaId
import com.arclune.domain.catalog.CatalogAlbum
import com.arclune.domain.catalog.CatalogArtist
import com.arclune.domain.catalog.CatalogCursor
import com.arclune.domain.catalog.TrackAvailability
import com.arclune.domain.catalog.toCatalogTrack
import com.arclune.domain.catalog.toPlayableSongOrNull
import com.arclune.domain.catalog.toProviderTrack
import com.arclune.domain.model.Album
import com.arclune.domain.model.Artist
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.Download
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.DownloadStatus
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.model.PlaybackFailureCategory
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.playback.PlaybackResolutionOutcome
import com.arclune.domain.playback.PlaybackResolutionState
import com.arclune.domain.playback.toRecordingIdentity
import com.arclune.domain.provider.MusicProvider
import com.arclune.playback.resolution.PlaybackResolutionCoordinator
import com.arclune.domain.provider.ProviderFormatter
import com.arclune.domain.provider.ProviderTrack
import com.arclune.domain.repository.BookmarksRepository
import com.arclune.domain.repository.CatalogBatchResult
import com.arclune.domain.repository.CatalogRepository
import com.arclune.domain.repository.DiscoveryRepository
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.search.SearchDeduplicator
import com.arclune.domain.search.SearchLandingPersonalizer
import com.arclune.domain.search.SearchQueryNormalizer
import com.arclune.domain.search.SearchRanker
import com.arclune.domain.search.SearchRelevanceScorer
import com.arclune.domain.search.SearchResultNormalizer

import com.arclune.ui.library.CatalogCollectionRoute
import com.arclune.domain.usecase.AddProviderTrackToPlaylistUseCase
import com.arclune.domain.usecase.AddSongToPlaylistUseCase
import com.arclune.domain.usecase.CreatePlaylistUseCase
import com.arclune.domain.usecase.DiscoverFeedSection
import com.arclune.domain.usecase.EnqueueDownloadUseCase
import com.arclune.domain.usecase.FavoriteProviderTrackUseCase
import com.arclune.domain.usecase.GetDiscoverFeedUseCase
import com.arclune.domain.usecase.GetDownloadCapabilityUseCase
import com.arclune.domain.usecase.GetPlaybackCapabilityUseCase
import com.arclune.domain.usecase.GetPlaylistsUseCase
import com.arclune.domain.usecase.GetSearchHistoryUseCase
import com.arclune.domain.usecase.ObserveDownloadsUseCase
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.domain.usecase.RemoveSongFromPlaylistUseCase
import com.arclune.domain.usecase.SaveSearchQueryUseCase
import com.arclune.domain.usecase.SearchDiscoveryUseCase
import com.arclune.playback.PlaybackController
import com.arclune.data.sources.SavedProviderTrackDataSource
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException
import javax.inject.Inject

enum class DiscoverCategoryFilter(val label: String) {
    ALL("All"),
    SONGS("Songs"),
    ALBUMS("Albums"),
    ARTISTS("Artists"),
    PLAYLISTS("Playlists")
}

enum class DiscoverAvailabilityFilter(val label: String) {
    ALL("All"),
    FULL_PLAYBACK("Full Play"),
    PREVIEW_ONLY("Preview")
}

enum class DiscoverRegionFilter(val label: String) {
    ALL("All Regions"),
    SOUTH_ASIA("South Asia"),
    EAST_ASIA("East Asia"),
    GLOBAL_INDIE("Global Indie")
}

data class DiscoverRemoteAlbumResult(
    val album: CatalogAlbum,
    val routeId: String?,
    val providerLabel: String
)

data class DiscoverRemoteArtistResult(
    val artist: CatalogArtist,
    val routeId: String?,
    val providerLabel: String
)

/**
 * Discover shows one unified music discovery and integrated catalog search experience.
 * Supports Songs, Albums, Artists, Playlists, online catalog providers + local library results.
 */
data class DiscoverUiState(
    val query: String = "",
    /** Last query explicitly submitted to local/provider search. */
    val submittedQuery: String = "",
    /** Full composite search result across all aggregated providers. */
    val items: List<DiscoveryItem> = emptyList(),
    val localSongs: List<Song> = emptyList(),
    val localAlbums: List<Album> = emptyList(),
    val localArtists: List<Artist> = emptyList(),
    val localPlaylists: List<Playlist> = emptyList(),
    val remoteAlbums: List<DiscoverRemoteAlbumResult> = emptyList(),
    val remoteArtists: List<DiscoverRemoteArtistResult> = emptyList(),
    val selectedCategory: DiscoverCategoryFilter = DiscoverCategoryFilter.ALL,
    val selectedProviderFilter: String? = null,
    val selectedAvailabilityFilter: DiscoverAvailabilityFilter = DiscoverAvailabilityFilter.ALL,
    val selectedGenreFilter: String? = null,
    val selectedRegionFilter: DiscoverRegionFilter = DiscoverRegionFilter.ALL,
    val isLoading: Boolean = false,
    /**
     * Contextual micro-copy for the active search. Chosen once when the
     * search starts and held stable until it completes — never re-picked
     * per recomposition.
     */
    val loadingMessage: String? = null,
    val errorMessage: String? = null,
    val playbackErrorMessage: String? = null,
    val downloadErrorMessage: String? = null,
    val downloadStatusMessage: String? = null,
    val partialWarningMessage: String? = null,
    val isOffline: Boolean = false,
    val hasSearched: Boolean = false,
    val searchHistory: List<String> = emptyList(),
    val hasMoreTracks: Boolean = false,
    val isLoadingMoreTracks: Boolean = false,
    val hasMoreAlbums: Boolean = false,
    val isLoadingMoreAlbums: Boolean = false,
    val hasMoreArtists: Boolean = false,
    val isLoadingMoreArtists: Boolean = false,
    val feedSections: List<DiscoverFeedSection> = emptyList(),
    val curatedCollections: List<Playlist> = emptyList(),
    /** Ordinary user-created library playlists (never labeled as curated). */
    val userPlaylists: List<Playlist> = emptyList(),
    /** Real cover collage artwork URIs keyed by playlist ID (up to 4 per playlist). */
    val curatedCollectionCovers: Map<Long, List<Uri>> = emptyMap(),
    /** Genuine personal library sections for the Search landing screen. */
    val landingRecentlyPlayed: List<Song> = emptyList(),
    val landingFavorites: List<Song> = emptyList(),
    val landingSuggestedTracks: List<Song> = emptyList(),
    val landingPlaylistTracks: List<Song> = emptyList(),
    /** Genuine local library artwork URIs keyed by lowercase normalized title/artist/album for matching recent searches. */
    val libraryArtworkByQuery: Map<String, Uri> = emptyMap(),
    val isLandingLibraryLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val isFeedLoading: Boolean = false,
    val feedErrorMessage: String? = null,
    val downloadableIds: Set<String> = emptySet(),
    val enqueuedIds: Set<String> = emptySet(),
    /** Canonical download records keyed by `"canonicalProvider:providerItemId"`. */
    val downloadsByKey: Map<String, Download> = emptyMap(),
    /** Composite identity ("provider:providerItemId") of the item currently being previewed. */
    val previewingId: String? = null,
    /** Composite identities of items that support full playback (not just preview). */
    val fullPlaybackIds: Set<String> = emptySet(),
    /** Composite identities of lazy-stream items (e.g. YTM) whose Play button stays stable while resolving on demand. */
    val resolvablePlaybackIds: Set<String> = emptySet(),
    /** Composite identities of items that support preview playback. */
    val previewPlaybackIds: Set<String> = emptySet(),
    /** Composite identities of items that can be persisted as library entries (provider is registered). */
    val saveableIds: Set<String> = emptySet(),
    /** Composite identities of items that are saved to the Arclune library. */
    val savedIds: Set<String> = emptySet(),
) {
    val availableProviders: List<String>
        get() = buildList {
            items.forEach { add(ProviderFormatter.canonicalProviderId(it.provider).ifBlank { it.provider.lowercase() }) }
            remoteAlbums.forEach { add(ProviderFormatter.canonicalProviderId(it.album.providerId).ifBlank { it.album.providerId.lowercase() }) }
            remoteArtists.forEach { add(ProviderFormatter.canonicalProviderId(it.artist.providerId).ifBlank { it.artist.providerId.lowercase() }) }
        }.filter { it.isNotBlank() }.distinct()

    val availableGenres: List<String>
        get() = items.flatMap { item ->
            val raw = item.extra["genres"] ?: item.extra["genre"]
            raw?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() }.orEmpty()
        }.distinct().sorted()

    val filteredItems: List<DiscoveryItem>
        get() = items.filter { item ->
            val pid = ProviderFormatter.canonicalProviderId(item.provider).ifBlank { item.provider.lowercase() }
            val key = "${pid}:${item.providerItemId}"
            val providerOk = selectedProviderFilter == null || pid == selectedProviderFilter
            val availOk = when (selectedAvailabilityFilter) {
                DiscoverAvailabilityFilter.ALL -> true
                DiscoverAvailabilityFilter.FULL_PLAYBACK ->
                    fullPlaybackIds.contains(key) || resolvablePlaybackIds.contains(key) ||
                        fullPlaybackIds.contains(item.identityKey) || resolvablePlaybackIds.contains(item.identityKey)
                DiscoverAvailabilityFilter.PREVIEW_ONLY ->
                    item.previewUrl != null && !fullPlaybackIds.contains(key) && !fullPlaybackIds.contains(item.identityKey)
            }
            val itemGenres = (item.extra["genres"] ?: item.extra["genre"])
                ?.split(",")?.map { it.trim() }.orEmpty()
            val genreOk = selectedGenreFilter == null || itemGenres.any { it.equals(selectedGenreFilter, ignoreCase = true) }
            val itemLang = item.extra["language"]?.trim()?.lowercase()
            val regionOk = when (selectedRegionFilter) {
                DiscoverRegionFilter.ALL -> true
                DiscoverRegionFilter.SOUTH_ASIA ->
                    pid == "jiosaavn" || itemLang in setOf("hi", "ur", "pa", "ta", "te", "bn", "mr", "gu", "kn", "ml", "hindi", "urdu", "punjabi", "tamil", "telugu")
                DiscoverRegionFilter.EAST_ASIA ->
                    pid == "netease" || pid == "kugou" || itemLang in setOf("zh", "ja", "ko", "chinese", "japanese", "korean")
                DiscoverRegionFilter.GLOBAL_INDIE ->
                    pid in setOf("audius", "openverse", "ccmixter", "musopen")
            }
            providerOk && availOk && genreOk && regionOk
        }

    /** Results filtered by category and active metadata filters. */
    val visibleItems: List<DiscoveryItem>
        get() = when (selectedCategory) {
            DiscoverCategoryFilter.ALL,
            DiscoverCategoryFilter.SONGS -> filteredItems
            else -> emptyList()
        }

    val visibleLocalSongs: List<Song>
        get() = when (selectedCategory) {
            DiscoverCategoryFilter.ALL,
            DiscoverCategoryFilter.SONGS -> localSongs
            else -> emptyList()
        }

    val visibleAlbums: List<Album>
        get() = when (selectedCategory) {
            DiscoverCategoryFilter.ALL,
            DiscoverCategoryFilter.ALBUMS -> localAlbums
            else -> emptyList()
        }

    val visibleRemoteAlbums: List<DiscoverRemoteAlbumResult>
        get() = when (selectedCategory) {
            DiscoverCategoryFilter.ALL,
            DiscoverCategoryFilter.ALBUMS -> remoteAlbums.filter {
                selectedProviderFilter == null ||
                    ProviderFormatter.canonicalProviderId(it.album.providerId) == selectedProviderFilter
            }
            else -> emptyList()
        }

    val visibleArtists: List<Artist>
        get() = when (selectedCategory) {
            DiscoverCategoryFilter.ALL,
            DiscoverCategoryFilter.ARTISTS -> localArtists
            else -> emptyList()
        }

    val visibleRemoteArtists: List<DiscoverRemoteArtistResult>
        get() = when (selectedCategory) {
            DiscoverCategoryFilter.ALL,
            DiscoverCategoryFilter.ARTISTS -> remoteArtists.filter {
                selectedProviderFilter == null ||
                    ProviderFormatter.canonicalProviderId(it.artist.providerId) == selectedProviderFilter
            }
            else -> emptyList()
        }

    val visiblePlaylists: List<Playlist>
        get() = when (selectedCategory) {
            DiscoverCategoryFilter.ALL,
            DiscoverCategoryFilter.PLAYLISTS -> localPlaylists
            else -> emptyList()
        }

    val hasActiveMetadataFilters: Boolean
        get() = selectedProviderFilter != null ||
            selectedAvailabilityFilter != DiscoverAvailabilityFilter.ALL ||
            selectedGenreFilter != null ||
            selectedRegionFilter != DiscoverRegionFilter.ALL

    /** True when the user has typed a new query while results for an earlier submission remain visible. */
    val hasPendingQueryEdit: Boolean
        get() = hasSearched &&
            query.trim().isNotEmpty() &&
            submittedQuery.isNotEmpty() &&
            !query.trim().equals(submittedQuery, ignoreCase = true)

    val hasAnyRawSearchResults: Boolean
        get() = items.isNotEmpty() || localSongs.isNotEmpty() || localAlbums.isNotEmpty() ||
            remoteAlbums.isNotEmpty() || localArtists.isNotEmpty() || remoteArtists.isNotEmpty() ||
            localPlaylists.isNotEmpty()

    val hasAnyLandingContent: Boolean
        get() = landingRecentlyPlayed.isNotEmpty() ||
            landingFavorites.isNotEmpty() ||
            landingSuggestedTracks.isNotEmpty() ||
            landingPlaylistTracks.isNotEmpty() ||
            curatedCollections.isNotEmpty() ||
            userPlaylists.isNotEmpty() ||
            feedSections.isNotEmpty()

    fun countForCategory(category: DiscoverCategoryFilter): Int = when (category) {
        DiscoverCategoryFilter.ALL ->
            filteredItems.size + localSongs.size + localAlbums.size +
                visibleRemoteAlbumsCount + localArtists.size + visibleRemoteArtistsCount + localPlaylists.size
        DiscoverCategoryFilter.SONGS -> filteredItems.size + localSongs.size
        DiscoverCategoryFilter.ALBUMS -> localAlbums.size + visibleRemoteAlbumsCount
        DiscoverCategoryFilter.ARTISTS -> localArtists.size + visibleRemoteArtistsCount
        DiscoverCategoryFilter.PLAYLISTS -> localPlaylists.size
    }

    private val visibleRemoteAlbumsCount: Int
        get() = remoteAlbums.count {
            selectedProviderFilter == null ||
                ProviderFormatter.canonicalProviderId(it.album.providerId) == selectedProviderFilter
        }

    private val visibleRemoteArtistsCount: Int
        get() = remoteArtists.count {
            selectedProviderFilter == null ||
                ProviderFormatter.canonicalProviderId(it.artist.providerId) == selectedProviderFilter
        }

    val isInitial: Boolean get() = !hasSearched && !isLoading && errorMessage == null
    val isEmpty: Boolean get() = hasSearched && !isLoading &&
        visibleItems.isEmpty() && visibleLocalSongs.isEmpty() && visibleAlbums.isEmpty() &&
        visibleRemoteAlbums.isEmpty() && visibleArtists.isEmpty() && visibleRemoteArtists.isEmpty() &&
        visiblePlaylists.isEmpty() && errorMessage == null
    val isSuccess: Boolean get() = hasSearched && !isLoading &&
        (visibleItems.isNotEmpty() || visibleLocalSongs.isNotEmpty() || visibleAlbums.isNotEmpty() ||
         visibleRemoteAlbums.isNotEmpty() || visibleArtists.isNotEmpty() || visibleRemoteArtists.isNotEmpty() ||
         visiblePlaylists.isNotEmpty()) && errorMessage == null
}

/** Stable composite identity, mirroring [com.arclune.domain.provider.ProviderTrack.stableId]. */
internal val DiscoveryItem.identityKey: String get() = "$provider:$providerItemId"

private object NoOpMusicRepository : com.arclune.domain.repository.MusicRepository {
    override fun getSongs() = kotlinx.coroutines.flow.flowOf(emptyList<Song>())
    override fun getAlbums() = kotlinx.coroutines.flow.flowOf(emptyList<com.arclune.domain.model.Album>())
    override fun getArtists() = kotlinx.coroutines.flow.flowOf(emptyList<com.arclune.domain.model.Artist>())
    override fun getPlaylists() = kotlinx.coroutines.flow.flowOf(emptyList<com.arclune.domain.model.Playlist>())
    override fun getPlaylistsWithCounts() = kotlinx.coroutines.flow.flowOf(emptyList<com.arclune.domain.model.Playlist>())
    override fun getFavoriteSongIds() = kotlinx.coroutines.flow.flowOf(emptySet<MediaId>())
    override fun getRecentlyPlayedSongs() = kotlinx.coroutines.flow.flowOf(emptyList<Song>())
    override fun searchSongs(query: String) = kotlinx.coroutines.flow.flowOf(emptyList<Song>())
    override fun getPlaylistSongs(playlistId: Long) = kotlinx.coroutines.flow.flowOf(emptyList<Song>())
    override suspend fun isFavorite(songId: MediaId) = false
    override fun observeIsFavorite(songId: MediaId) = kotlinx.coroutines.flow.flowOf(false)
    override suspend fun toggleFavorite(songId: MediaId) = false
    override suspend fun createPlaylist(name: String) = 0L
    override suspend fun renamePlaylist(playlistId: Long, newName: String) {}
    override suspend fun deletePlaylist(playlistId: Long) {}
    override suspend fun addSongToPlaylist(playlistId: Long, songId: MediaId) {}
    override suspend fun removeSongFromPlaylist(playlistId: Long, songId: MediaId) {}
    override suspend fun recordRecentlyPlayed(songId: MediaId) {}
    override suspend fun clearHistory() {}
}

private object NoOpSearchHistoryDao : com.arclune.data.db.SearchHistoryDao {
    override fun observeSearchHistory(): kotlinx.coroutines.flow.Flow<List<String>> =
        kotlinx.coroutines.flow.flowOf(emptyList())
    override suspend fun insert(entity: com.arclune.data.db.SearchHistoryEntity) {}
    override suspend fun delete(query: String) {}
    override suspend fun clearAll() {}
}

@HiltViewModel
class DiscoverViewModel internal constructor(
    private val searchDiscoveryUseCase: SearchDiscoveryUseCase,
    private val getDownloadCapabilityUseCase: GetDownloadCapabilityUseCase,
    private val getPlaybackCapabilityUseCase: GetPlaybackCapabilityUseCase,
    private val enqueueDownloadUseCase: EnqueueDownloadUseCase,
    private val playbackController: PlaybackController,
    private val savedTrackDataSource: SavedProviderTrackDataSource,
    private val providers: List<@JvmSuppressWildcards MusicProvider>,
    private val addSongToPlaylistUseCase: AddSongToPlaylistUseCase,
    private val removeSongFromPlaylistUseCase: RemoveSongFromPlaylistUseCase,
    private val getPlaylistsUseCase: GetPlaylistsUseCase,
    private val createPlaylistUseCase: CreatePlaylistUseCase,
    private val addProviderTrackToPlaylistUseCase: AddProviderTrackToPlaylistUseCase,
    private val favoriteProviderTrackUseCase: FavoriteProviderTrackUseCase,
    private val musicRepository: MusicRepository,
    private val playSongUseCase: PlaySongUseCase,
    private val resolutionCoordinator: PlaybackResolutionCoordinator?,
    private val catalogRepository: CatalogRepository?,
    private val discoveryRepository: DiscoveryRepository?,
    private val savedStateHandle: SavedStateHandle,
    private val getDiscoverFeedUseCase: GetDiscoverFeedUseCase? = null,
    private val saveSearchQueryUseCase: SaveSearchQueryUseCase = SaveSearchQueryUseCase(NoOpSearchHistoryDao),
    private val getSearchHistoryUseCase: GetSearchHistoryUseCase = GetSearchHistoryUseCase(NoOpSearchHistoryDao),
    private val observeDownloadsUseCase: ObserveDownloadsUseCase? = null,
    private val bookmarksRepository: BookmarksRepository? = null,
    @Suppress("UNUSED_PARAMETER") marker: Unit
) : ViewModel() {

    @Inject
    constructor(
        searchDiscoveryUseCase: SearchDiscoveryUseCase,
        getDownloadCapabilityUseCase: GetDownloadCapabilityUseCase,
        getPlaybackCapabilityUseCase: GetPlaybackCapabilityUseCase,
        enqueueDownloadUseCase: EnqueueDownloadUseCase,
        playbackController: PlaybackController,
        savedTrackDataSource: SavedProviderTrackDataSource,
        providers: List<@JvmSuppressWildcards MusicProvider>,
        addSongToPlaylistUseCase: AddSongToPlaylistUseCase,
        removeSongFromPlaylistUseCase: RemoveSongFromPlaylistUseCase,
        getPlaylistsUseCase: GetPlaylistsUseCase,
        createPlaylistUseCase: CreatePlaylistUseCase,
        addProviderTrackToPlaylistUseCase: AddProviderTrackToPlaylistUseCase,
        favoriteProviderTrackUseCase: FavoriteProviderTrackUseCase,
        musicRepository: MusicRepository,
        playSongUseCase: PlaySongUseCase,
        resolutionCoordinator: PlaybackResolutionCoordinator,
        catalogRepository: CatalogRepository,
        discoveryRepository: DiscoveryRepository,
        savedStateHandle: SavedStateHandle,
        getDiscoverFeedUseCase: GetDiscoverFeedUseCase,
        saveSearchQueryUseCase: SaveSearchQueryUseCase,
        getSearchHistoryUseCase: GetSearchHistoryUseCase,
        observeDownloadsUseCase: ObserveDownloadsUseCase,
        bookmarksRepository: BookmarksRepository
    ) : this(
        searchDiscoveryUseCase = searchDiscoveryUseCase,
        getDownloadCapabilityUseCase = getDownloadCapabilityUseCase,
        getPlaybackCapabilityUseCase = getPlaybackCapabilityUseCase,
        enqueueDownloadUseCase = enqueueDownloadUseCase,
        playbackController = playbackController,
        savedTrackDataSource = savedTrackDataSource,
        providers = providers,
        addSongToPlaylistUseCase = addSongToPlaylistUseCase,
        removeSongFromPlaylistUseCase = removeSongFromPlaylistUseCase,
        getPlaylistsUseCase = getPlaylistsUseCase,
        createPlaylistUseCase = createPlaylistUseCase,
        addProviderTrackToPlaylistUseCase = addProviderTrackToPlaylistUseCase,
        favoriteProviderTrackUseCase = favoriteProviderTrackUseCase,
        musicRepository = musicRepository,
        playSongUseCase = playSongUseCase,
        resolutionCoordinator = resolutionCoordinator,
        catalogRepository = catalogRepository,
        discoveryRepository = discoveryRepository,
        savedStateHandle = savedStateHandle,
        getDiscoverFeedUseCase = getDiscoverFeedUseCase,
        saveSearchQueryUseCase = saveSearchQueryUseCase,
        getSearchHistoryUseCase = getSearchHistoryUseCase,
        observeDownloadsUseCase = observeDownloadsUseCase as ObserveDownloadsUseCase?,
        bookmarksRepository = bookmarksRepository as BookmarksRepository?,
        marker = Unit
    )

    constructor(
        searchDiscoveryUseCase: SearchDiscoveryUseCase,
        getDownloadCapabilityUseCase: GetDownloadCapabilityUseCase,
        getPlaybackCapabilityUseCase: GetPlaybackCapabilityUseCase,
        enqueueDownloadUseCase: EnqueueDownloadUseCase,
        playbackController: PlaybackController,
        savedTrackDataSource: SavedProviderTrackDataSource,
        providers: List<MusicProvider>,
        addSongToPlaylistUseCase: AddSongToPlaylistUseCase,
        removeSongFromPlaylistUseCase: RemoveSongFromPlaylistUseCase,
        getPlaylistsUseCase: GetPlaylistsUseCase,
        createPlaylistUseCase: CreatePlaylistUseCase,
        addProviderTrackToPlaylistUseCase: AddProviderTrackToPlaylistUseCase,
        favoriteProviderTrackUseCase: FavoriteProviderTrackUseCase,
        musicRepository: MusicRepository,
        playSongUseCase: PlaySongUseCase
    ) : this(
        searchDiscoveryUseCase = searchDiscoveryUseCase,
        getDownloadCapabilityUseCase = getDownloadCapabilityUseCase,
        getPlaybackCapabilityUseCase = getPlaybackCapabilityUseCase,
        enqueueDownloadUseCase = enqueueDownloadUseCase,
        playbackController = playbackController,
        savedTrackDataSource = savedTrackDataSource,
        providers = providers,
        addSongToPlaylistUseCase = addSongToPlaylistUseCase,
        removeSongFromPlaylistUseCase = removeSongFromPlaylistUseCase,
        getPlaylistsUseCase = getPlaylistsUseCase,
        createPlaylistUseCase = createPlaylistUseCase,
        addProviderTrackToPlaylistUseCase = addProviderTrackToPlaylistUseCase,
        favoriteProviderTrackUseCase = favoriteProviderTrackUseCase,
        musicRepository = musicRepository,
        playSongUseCase = playSongUseCase,
        resolutionCoordinator = null,
        catalogRepository = null,
        discoveryRepository = null,
        savedStateHandle = SavedStateHandle(),
        saveSearchQueryUseCase = SaveSearchQueryUseCase(NoOpSearchHistoryDao),
        getSearchHistoryUseCase = GetSearchHistoryUseCase(NoOpSearchHistoryDao),
        marker = Unit
    )

    // Backward-compatible secondary constructor for existing tests
    constructor(
        searchDiscoveryUseCase: SearchDiscoveryUseCase,
        getDownloadCapabilityUseCase: GetDownloadCapabilityUseCase,
        getPlaybackCapabilityUseCase: GetPlaybackCapabilityUseCase,
        enqueueDownloadUseCase: EnqueueDownloadUseCase,
        playbackController: PlaybackController,
        savedTrackDataSource: SavedProviderTrackDataSource,
        providers: List<MusicProvider>,
        addSongToPlaylistUseCase: AddSongToPlaylistUseCase,
        removeSongFromPlaylistUseCase: RemoveSongFromPlaylistUseCase,
        getPlaylistsUseCase: GetPlaylistsUseCase,
        createPlaylistUseCase: CreatePlaylistUseCase,
        addProviderTrackToPlaylistUseCase: AddProviderTrackToPlaylistUseCase,
        favoriteProviderTrackUseCase: FavoriteProviderTrackUseCase
    ) : this(
        searchDiscoveryUseCase,
        getDownloadCapabilityUseCase,
        getPlaybackCapabilityUseCase,
        enqueueDownloadUseCase,
        playbackController,
        savedTrackDataSource,
        providers,
        addSongToPlaylistUseCase,
        removeSongFromPlaylistUseCase,
        getPlaylistsUseCase,
        createPlaylistUseCase,
        addProviderTrackToPlaylistUseCase,
        favoriteProviderTrackUseCase,
        NoOpMusicRepository,
        PlaySongUseCase(playbackController)
    )

    constructor(
        searchDiscoveryUseCase: SearchDiscoveryUseCase,
        getDownloadCapabilityUseCase: GetDownloadCapabilityUseCase,
        getPlaybackCapabilityUseCase: GetPlaybackCapabilityUseCase,
        enqueueDownloadUseCase: EnqueueDownloadUseCase,
        playbackController: PlaybackController,
        savedTrackDataSource: SavedProviderTrackDataSource,
        providers: List<MusicProvider>
    ) : this(
        searchDiscoveryUseCase,
        getDownloadCapabilityUseCase,
        getPlaybackCapabilityUseCase,
        enqueueDownloadUseCase,
        playbackController,
        savedTrackDataSource,
        providers,
        AddSongToPlaylistUseCase(NoOpMusicRepository),
        RemoveSongFromPlaylistUseCase(NoOpMusicRepository),
        GetPlaylistsUseCase(NoOpMusicRepository),
        CreatePlaylistUseCase(NoOpMusicRepository),
        AddProviderTrackToPlaylistUseCase(savedTrackDataSource, NoOpMusicRepository),
        FavoriteProviderTrackUseCase(savedTrackDataSource, NoOpMusicRepository),
        NoOpMusicRepository,
        PlaySongUseCase(playbackController)
    )

    // Test hook for URI parsing in JVM unit tests where android.net.Uri is mocked
    internal var uriParser: (String) -> Uri = { Uri.parse(it) }

    private val _uiState = MutableStateFlow(DiscoverUiState())
    val uiState: StateFlow<DiscoverUiState> = _uiState.asStateFlow()

    private val _fallbackResolutionState = MutableStateFlow<PlaybackResolutionState>(PlaybackResolutionState.Waiting())
    val playbackResolutionState: StateFlow<PlaybackResolutionState>
        get() = resolutionCoordinator?.resolutionState ?: _fallbackResolutionState.asStateFlow()

    /**
     * User playlists for the shared Add-to-Playlist chooser. Favorites is always
     * offered by the chooser as the permanent system entry (backed by the
     * Favorites store, not a playlist row — single source of truth), so it is
     * available even when no custom playlist exists yet.
     */
    val playlists: StateFlow<List<Playlist>> = getPlaylistsUseCase()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private var searchJob: Job? = null
    private var feedJob: Job? = null
    private var landingLibraryJob: Job? = null
    private var curatedCoversJob: Job? = null
    private var refreshJob: Job? = null
    private var loadMoreTracksJob: Job? = null
    private var loadMoreAlbumsJob: Job? = null
    private var loadMoreArtistsJob: Job? = null
    private var playbackJob: Job? = null
    private var playbackRequestId: Long = 0L
    private var currentQuery: String = ""
    private var lastPersistedQuery: String? = null
    private var tracksCursors: Map<String, CatalogCursor?> = emptyMap()
    private var albumsCursors: Map<String, CatalogCursor?> = emptyMap()
    private var artistsCursors: Map<String, CatalogCursor?> = emptyMap()
    private val fallbackRanker by lazy {
        val norm = SearchQueryNormalizer()
        SearchRanker(norm, SearchResultNormalizer(norm), SearchDeduplicator(), SearchRelevanceScorer())
    }

    init {
        observeDownloadsUseCase?.let { observe ->
            viewModelScope.launch {
                observe()
                    .catch { emit(emptyList()) }
                    .collect { list ->
                        val byKey = list.associateBy { dl ->
                            val canonicalPid = ProviderFormatter.canonicalProviderId(dl.provider)
                                .ifBlank { dl.provider.lowercase() }
                            "$canonicalPid:${dl.providerItemId}"
                        }
                        val activeKeys = byKey.filterValues { dl ->
                            dl.status == DownloadStatus.QUEUED ||
                                dl.status == DownloadStatus.DOWNLOADING ||
                                dl.status == DownloadStatus.PAUSED
                        }.keys
                        _uiState.update { state ->
                            state.copy(
                                downloadsByKey = byKey,
                                enqueuedIds = activeKeys
                            )
                        }
                    }
            }
        }

        viewModelScope.launch {
            getSearchHistoryUseCase()
                .catch { emit(emptyList()) }
                .distinctUntilChanged()
                .collect { history ->
                    _uiState.update { it.copy(searchHistory = history) }
                }
        }

        val restoredCategory = savedStateHandle.get<String>(STATE_CATEGORY)
            ?.let { runCatching { DiscoverCategoryFilter.valueOf(it) }.getOrNull() }
            ?: DiscoverCategoryFilter.ALL
        val restoredProvider = savedStateHandle.get<String>(STATE_PROVIDER)
        val restoredAvailability = savedStateHandle.get<String>(STATE_AVAILABILITY)
            ?.let { runCatching { DiscoverAvailabilityFilter.valueOf(it) }.getOrNull() }
            ?: DiscoverAvailabilityFilter.ALL
        val restoredGenre = savedStateHandle.get<String>(STATE_GENRE)
        val restoredRegion = savedStateHandle.get<String>(STATE_REGION)
            ?.let { runCatching { DiscoverRegionFilter.valueOf(it) }.getOrNull() }
            ?: DiscoverRegionFilter.ALL
        val restoredQuery = savedStateHandle.get<String>(STATE_QUERY).orEmpty()

        if (restoredCategory != DiscoverCategoryFilter.ALL ||
            restoredProvider != null ||
            restoredAvailability != DiscoverAvailabilityFilter.ALL ||
            restoredGenre != null ||
            restoredRegion != DiscoverRegionFilter.ALL ||
            restoredQuery.isNotBlank()
        ) {
            _uiState.update {
                it.copy(
                    query = restoredQuery,
                    selectedCategory = restoredCategory,
                    selectedProviderFilter = restoredProvider,
                    selectedAvailabilityFilter = restoredAvailability,
                    selectedGenreFilter = restoredGenre,
                    selectedRegionFilter = restoredRegion
                )
            }
            if (restoredQuery.isNotBlank()) {
                search(restoredQuery)
                loadLandingLibrary(forceRefresh = false)
            } else {
                loadBrowseFeed()
                loadLandingLibrary(forceRefresh = false)
            }
        } else {
            loadBrowseFeed()
            loadLandingLibrary(forceRefresh = false)
        }

        val stateFlow = playbackController.playbackState
        if (stateFlow != null) {
            viewModelScope.launch {
                stateFlow
                    .map { state -> Triple(state.currentSong?.id?.value, state.isPlaying, state.lifecycleState) }
                    .distinctUntilChanged()
                    .collect { (songId, isPlaying, lifecycle) ->
                        val currentPreviewKey = _uiState.value.previewingId ?: return@collect
                        val expectedPreviewMediaId = "preview:$currentPreviewKey"
                        val previewStillActive = songId == expectedPreviewMediaId &&
                            (isPlaying ||
                                lifecycle == com.arclune.domain.model.PlaybackLifecycleState.PREPARING ||
                                lifecycle == com.arclune.domain.model.PlaybackLifecycleState.BUFFERING ||
                                lifecycle == com.arclune.domain.model.PlaybackLifecycleState.RESOLVING)
                        if (!previewStillActive) {
                            _uiState.update { it.copy(previewingId = null) }
                        }
                    }
            }
        }
    }

    fun selectSearchHistory(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        onQueryChange(trimmed)
        search(query = trimmed, debounceMs = 0L)
    }

    fun deleteSearchHistory(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        if (lastPersistedQuery == trimmed) {
            lastPersistedQuery = null
        }
        viewModelScope.launch {
            try {
                saveSearchQueryUseCase.delete(trimmed)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    fun clearSearchHistory() {
        lastPersistedQuery = null
        viewModelScope.launch {
            try {
                saveSearchQueryUseCase.clearAll()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    private fun persistSearchQuery(trimmed: String) {
        if (trimmed.isEmpty()) return
        if (trimmed == lastPersistedQuery || trimmed == _uiState.value.searchHistory.firstOrNull()) {
            lastPersistedQuery = trimmed
            return
        }
        lastPersistedQuery = trimmed
        viewModelScope.launch {
            try {
                saveSearchQueryUseCase(trimmed)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    fun clearPlaybackError() {
        _uiState.update { state ->
            state.copy(
                playbackErrorMessage = null,
                errorMessage = if (state.errorMessage == state.playbackErrorMessage) null else state.errorMessage
            )
        }
    }

    fun onQueryChange(newQuery: String) {
        savedStateHandle[STATE_QUERY] = newQuery
        _uiState.update { it.copy(query = newQuery, errorMessage = null, isOffline = false) }
        // Do not auto-search on every keystroke; UI uses updateQuery() for debounced search or search() on IME action
    }

    fun updateQuery(newQuery: String) {
        savedStateHandle[STATE_QUERY] = newQuery
        if (newQuery.isBlank()) {
            clearSearch()
        } else {
            // Explicit submission only: typing updates local query state without hitting providers.
            _uiState.update { it.copy(query = newQuery, errorMessage = null, isOffline = false) }
        }
    }

    fun search(query: String = _uiState.value.query, debounceMs: Long = 0L) {
        val trimmed = query.trim()
        if (debounceMs == 0L && trimmed.isNotBlank() &&
            trimmed.equals(currentQuery, ignoreCase = true) &&
            _uiState.value.isLoading
        ) {
            return
        }
        currentQuery = trimmed
        savedStateHandle[STATE_QUERY] = query

        // Cancel obsolete search and pagination jobs
        searchJob?.cancel()
        loadMoreTracksJob?.cancel()
        loadMoreAlbumsJob?.cancel()
        loadMoreArtistsJob?.cancel()

        if (trimmed.isBlank()) {
            tracksCursors = emptyMap()
            albumsCursors = emptyMap()
            artistsCursors = emptyMap()
            _uiState.update {
                it.copy(
                    query = query,
                    isLoading = false,
                    loadingMessage = null,
                    items = emptyList(),
                    remoteAlbums = emptyList(),
                    remoteArtists = emptyList(),
                    localSongs = emptyList(),
                    localAlbums = emptyList(),
                    localArtists = emptyList(),
                    localPlaylists = emptyList(),
                    errorMessage = null,
                    partialWarningMessage = null,
                    isOffline = false,
                    hasSearched = false,
                    hasMoreTracks = false,
                    hasMoreAlbums = false,
                    hasMoreArtists = false
                )
            }
            return
        }

        searchJob = viewModelScope.launch {
            if (debounceMs > 0L) {
                delay(debounceMs)
            }
            if (trimmed != currentQuery) return@launch

            if (debounceMs == 0L) {
                persistSearchQuery(trimmed)
            }

            tracksCursors = emptyMap()
            albumsCursors = emptyMap()
            artistsCursors = emptyMap()
            _uiState.update {
                it.copy(
                    query = query,
                    submittedQuery = trimmed,
                    isLoading = true,
                    // Picked once per search; stable until completion.
                    loadingMessage = SearchLoadingMessages.pick(),
                    errorMessage = null,
                    partialWarningMessage = null,
                    isOffline = false,
                    hasSearched = true,
                    hasMoreTracks = false,
                    hasMoreAlbums = false,
                    hasMoreArtists = false
                )
            }

            supervisorScope {
                val localSongsDeferred = async {
                    try {
                        musicRepository.searchSongs(trimmed).first()
                    } catch (_: Exception) {
                        emptyList<Song>()
                    }
                }
                val localAlbumsDeferred = async {
                    try {
                        musicRepository.getAlbums().first().filter {
                            it.title.contains(trimmed, ignoreCase = true) || it.artist.contains(trimmed, ignoreCase = true)
                        }
                    } catch (_: Exception) {
                        emptyList()
                    }
                }
                val localArtistsDeferred = async {
                    try {
                        musicRepository.getArtists().first().filter {
                            it.name.contains(trimmed, ignoreCase = true)
                        }
                    } catch (_: Exception) {
                        emptyList()
                    }
                }
                val localPlaylistsDeferred = async {
                    try {
                        musicRepository.getPlaylists().first().filter {
                            it.name.contains(trimmed, ignoreCase = true)
                        }
                    } catch (_: Exception) {
                        emptyList()
                    }
                }

                val tracksBatchDeferred = async {
                    val repo = discoveryRepository
                    if (repo != null) {
                        try {
                            when (val pageRes = repo.searchTracksPage(trimmed, TRACK_PAGE_LIMIT, emptyMap())) {
                                is Result.Success -> pageRes.data to null
                                is Result.Error -> null to pageRes
                                is Result.Loading -> null to null
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            null to Result.Error(e)
                        }
                    } else {
                        null to null
                    }
                }

                val albumsDeferred = async {
                    val repo = catalogRepository ?: return@async null
                    try {
                        repo.searchAlbumsPage(
                            query = trimmed,
                            limitPerProvider = REMOTE_ENTITY_LIMIT_PER_PROVIDER,
                            cursors = emptyMap()
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                }

                val artistsDeferred = async {
                    val repo = catalogRepository ?: return@async null
                    try {
                        repo.searchArtistsPage(
                            query = trimmed,
                            limitPerProvider = REMOTE_ENTITY_LIMIT_PER_PROVIDER,
                            cursors = emptyMap()
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                }

                val (tracksBatch, tracksPageError) = tracksBatchDeferred.await()
                val result: Result<List<DiscoveryItem>> = when {
                    tracksBatch != null -> {
                        if (tracksBatch.isAllFailed) {
                            val firstCause = tracksBatch.failedProviders.values.firstOrNull()?.cause
                            Result.Error(
                                firstCause as? Exception ?: IOException("All music sources failed")
                            )
                        } else {
                            tracksCursors = tracksBatch.providerCursors
                            val ranked = fallbackRanker.rank(
                                rawQuery = trimmed,
                                items = tracksBatch.items,
                                providerPrioritySelector = SearchRanker::defaultTrackProviderPriority,
                                dropZeroScoreNoise = true,
                                filterUnplayable = true
                            )
                            Result.Success(ranked)
                        }
                    }
                    tracksPageError != null -> tracksPageError
                    else -> try {
                        searchDiscoveryUseCase(trimmed)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Result.Error(e)
                    }
                }

                val albumBatch = albumsDeferred.await()
                val artistBatch = artistsDeferred.await()
                val localSongs = localSongsDeferred.await()
                val localAlbums = localAlbumsDeferred.await()
                val localArtists = localArtistsDeferred.await()
                val localPlaylists = localPlaylistsDeferred.await()

                // Prevent stale result overwrite: only apply if query still matches current
                if (trimmed != currentQuery) return@supervisorScope

                val mappedAlbums = albumBatch?.items.orEmpty().map { album ->
                    DiscoverRemoteAlbumResult(
                        album = album,
                        routeId = catalogRepository?.let { repo ->
                            CatalogCollectionRoute.albumRouteIdOrNull(album, repo::supportsAlbumDetail)
                        },
                        providerLabel = ProviderFormatter.format(album.providerId)
                    )
                }
                val mappedArtists = artistBatch?.items.orEmpty().map { artist ->
                    DiscoverRemoteArtistResult(
                        artist = artist,
                        routeId = catalogRepository?.let { repo ->
                            CatalogCollectionRoute.artistRouteIdOrNull(artist, repo::supportsArtistDetail)
                        },
                        providerLabel = ProviderFormatter.format(artist.providerId)
                    )
                }

                if (albumBatch != null) {
                    albumsCursors = albumBatch.providerCursors
                }
                if (artistBatch != null) {
                    artistsCursors = artistBatch.providerCursors
                }

                val hasMoreTracks = tracksBatch?.providerPages?.any { it.hasMore && it.nextCursor != null } == true
                val hasMoreAlbums = albumBatch?.providerPages?.any { it.hasMore && it.nextCursor != null } == true
                val hasMoreArtists = artistBatch?.providerPages?.any { it.hasMore && it.nextCursor != null } == true

                val partialFailures = buildList {
                    if (tracksBatch?.isPartialFailure == true) {
                        addAll(tracksBatch.failedProviders.keys)
                    }
                    if (albumBatch?.isPartialFailure == true) {
                        addAll(albumBatch.failedProviders.keys)
                    }
                    if (artistBatch?.isPartialFailure == true) {
                        addAll(artistBatch.failedProviders.keys)
                    }
                }.distinct()
                val partialWarning = if (partialFailures.isNotEmpty()) {
                    "Some online sources couldn't respond. Showing available results."
                } else {
                    null
                }

                when (result) {
                    is Result.Success -> {
                        val items = result.data.distinctBy {
                            val pid = ProviderFormatter.canonicalProviderId(it.provider)
                                .ifBlank { it.provider.lowercase() }
                            "$pid:${it.providerItemId}"
                        }

                        // Eagerly pre-populate capabilities to prevent UI flicker.
                        val initial = initialCapabilityIds(items)

                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                isRefreshing = false,
                                loadingMessage = null,
                                items = items,
                                remoteAlbums = mappedAlbums,
                                remoteArtists = mappedArtists,
                                localSongs = localSongs,
                                localAlbums = localAlbums,
                                localArtists = localArtists,
                                localPlaylists = localPlaylists,
                                errorMessage = null,
                                partialWarningMessage = partialWarning,
                                isOffline = false,
                                hasMoreTracks = hasMoreTracks,
                                hasMoreAlbums = hasMoreAlbums,
                                hasMoreArtists = hasMoreArtists,
                                fullPlaybackIds = initial.fullPlayback,
                                resolvablePlaybackIds = initial.resolvablePlayback,
                                previewPlaybackIds = initial.previewPlayback,
                                downloadableIds = initial.downloadable
                            )
                        }
                        // Compute capabilities without triggering 2N getTrack() calls on lazy providers.
                        val expectedQuery = trimmed
                        launch {
                            enrichItems(
                                items = items,
                                initialFullPlayback = initial.fullPlayback,
                                initialResolvablePlayback = initial.resolvablePlayback,
                                initialDownloadable = initial.downloadable,
                                initialPreviewPlayback = initial.previewPlayback,
                                expectedQuery = expectedQuery
                            )
                        }
                    }
                    is Result.Error -> {
                        val isOffline = result.exception is IOException
                        val hasOtherResults = localSongs.isNotEmpty() || localAlbums.isNotEmpty() ||
                            localArtists.isNotEmpty() || localPlaylists.isNotEmpty() ||
                            mappedAlbums.isNotEmpty() || mappedArtists.isNotEmpty()
                        val msg = when {
                            isOffline && hasOtherResults -> null
                            isOffline -> "No internet connection. Local library remains available."
                            result.message?.contains("timeout", ignoreCase = true) == true -> "Request timed out. Please try again."
                            else -> com.arclune.ui.components.UserFriendlyErrorFormatter.format(
                                result.exception,
                                "Something went wrong. Please try again."
                            )
                        }
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                isRefreshing = false,
                                loadingMessage = null,
                                items = emptyList(),
                                remoteAlbums = mappedAlbums,
                                remoteArtists = mappedArtists,
                                localSongs = localSongs,
                                localAlbums = localAlbums,
                                localArtists = localArtists,
                                localPlaylists = localPlaylists,
                                errorMessage = msg,
                                partialWarningMessage = partialWarning,
                                hasMoreAlbums = hasMoreAlbums,
                                hasMoreArtists = hasMoreArtists,
                                isOffline = isOffline
                            )
                        }
                    }
                    is Result.Loading -> Unit
                }
            }
        }
    }

    fun loadMoreTracks() {
        val repo = discoveryRepository ?: return
        val expectedQuery = currentQuery
        val state = _uiState.value
        if (expectedQuery.isBlank() || !state.hasMoreTracks || state.isLoadingMoreTracks) return
        loadMoreTracksJob?.cancel()
        loadMoreTracksJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMoreTracks = true) }
            try {
                when (val res = repo.searchTracksPage(expectedQuery, TRACK_PAGE_LIMIT, tracksCursors)) {
                    is Result.Success -> {
                        if (expectedQuery != currentQuery) return@launch
                        tracksCursors = res.data.providerCursors
                        val existing = _uiState.value.items
                        val seen = existing.mapTo(mutableSetOf()) {
                            val pid = ProviderFormatter.canonicalProviderId(it.provider).ifBlank { it.provider.lowercase() }
                            "$pid:${it.providerItemId}"
                        }
                        val appended = res.data.items.filter {
                            val pid = ProviderFormatter.canonicalProviderId(it.provider).ifBlank { it.provider.lowercase() }
                            seen.add("$pid:${it.providerItemId}")
                        }
                        val merged = fallbackRanker.rank(
                            expectedQuery,
                            existing + appended,
                            providerPrioritySelector = SearchRanker::defaultTrackProviderPriority,
                            dropZeroScoreNoise = true,
                            filterUnplayable = true
                        )
                        val initial = initialCapabilityIds(merged)
                        val more = res.data.providerPages.any { it.hasMore && it.nextCursor != null }
                        _uiState.update {
                            it.copy(
                                items = merged,
                                hasMoreTracks = more,
                                isLoadingMoreTracks = false,
                                fullPlaybackIds = it.fullPlaybackIds + initial.fullPlayback,
                                resolvablePlaybackIds = it.resolvablePlaybackIds + initial.resolvablePlayback,
                                previewPlaybackIds = it.previewPlaybackIds + initial.previewPlayback,
                                downloadableIds = it.downloadableIds + initial.downloadable
                            )
                        }
                    }
                    else -> _uiState.update { it.copy(isLoadingMoreTracks = false) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _uiState.update { it.copy(isLoadingMoreTracks = false) }
            }
        }
    }

    fun loadMoreAlbums() {
        val repo = catalogRepository ?: return
        val expectedQuery = currentQuery
        val state = _uiState.value
        if (expectedQuery.isBlank() || !state.hasMoreAlbums || state.isLoadingMoreAlbums) return
        loadMoreAlbumsJob?.cancel()
        loadMoreAlbumsJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMoreAlbums = true) }
            try {
                val batch = repo.searchAlbumsPage(expectedQuery, REMOTE_ENTITY_LIMIT_PER_PROVIDER, albumsCursors)
                if (expectedQuery != currentQuery) return@launch
                albumsCursors = batch.providerCursors
                val existing = _uiState.value.remoteAlbums
                val seen = existing.mapTo(mutableSetOf()) { "${it.album.providerId}:${it.album.providerAlbumId}" }
                val appended = batch.items
                    .filter { seen.add("${it.providerId}:${it.providerAlbumId}") }
                    .map { album ->
                        DiscoverRemoteAlbumResult(
                            album = album,
                            routeId = CatalogCollectionRoute.albumRouteIdOrNull(album, repo::supportsAlbumDetail),
                            providerLabel = ProviderFormatter.format(album.providerId)
                        )
                    }
                val more = batch.providerPages.any { it.hasMore && it.nextCursor != null }
                _uiState.update {
                    it.copy(
                        remoteAlbums = existing + appended,
                        hasMoreAlbums = more,
                        isLoadingMoreAlbums = false
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _uiState.update { it.copy(isLoadingMoreAlbums = false) }
            }
        }
    }

    fun loadMoreArtists() {
        val repo = catalogRepository ?: return
        val expectedQuery = currentQuery
        val state = _uiState.value
        if (expectedQuery.isBlank() || !state.hasMoreArtists || state.isLoadingMoreArtists) return
        loadMoreArtistsJob?.cancel()
        loadMoreArtistsJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMoreArtists = true) }
            try {
                val batch = repo.searchArtistsPage(expectedQuery, REMOTE_ENTITY_LIMIT_PER_PROVIDER, artistsCursors)
                if (expectedQuery != currentQuery) return@launch
                artistsCursors = batch.providerCursors
                val existing = _uiState.value.remoteArtists
                val seen = existing.mapTo(mutableSetOf()) { "${it.artist.providerId}:${it.artist.providerArtistId}" }
                val appended = batch.items
                    .filter { seen.add("${it.providerId}:${it.providerArtistId}") }
                    .map { artist ->
                        DiscoverRemoteArtistResult(
                            artist = artist,
                            routeId = CatalogCollectionRoute.artistRouteIdOrNull(artist, repo::supportsArtistDetail),
                            providerLabel = ProviderFormatter.format(artist.providerId)
                        )
                    }
                val more = batch.providerPages.any { it.hasMore && it.nextCursor != null }
                _uiState.update {
                    it.copy(
                        remoteArtists = existing + appended,
                        hasMoreArtists = more,
                        isLoadingMoreArtists = false
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _uiState.update { it.copy(isLoadingMoreArtists = false) }
            }
        }
    }

    fun selectCategory(category: DiscoverCategoryFilter) {
        savedStateHandle[STATE_CATEGORY] = category.name
        _uiState.update { it.copy(selectedCategory = category) }
    }

    fun selectProviderFilter(providerId: String?) {
        val normalized = providerId?.let { ProviderFormatter.canonicalProviderId(it) }?.takeIf { it.isNotBlank() }
        savedStateHandle[STATE_PROVIDER] = normalized
        _uiState.update { it.copy(selectedProviderFilter = normalized) }
    }

    fun selectAvailabilityFilter(filter: DiscoverAvailabilityFilter) {
        savedStateHandle[STATE_AVAILABILITY] = filter.name
        _uiState.update { it.copy(selectedAvailabilityFilter = filter) }
    }

    fun selectGenreFilter(genre: String?) {
        val clean = genre?.trim()?.takeIf { it.isNotBlank() }
        savedStateHandle[STATE_GENRE] = clean
        _uiState.update { it.copy(selectedGenreFilter = clean) }
    }

    fun selectRegionFilter(filter: DiscoverRegionFilter) {
        savedStateHandle[STATE_REGION] = filter.name
        _uiState.update { it.copy(selectedRegionFilter = filter) }
    }

    fun clearFilters() {
        savedStateHandle[STATE_PROVIDER] = null
        savedStateHandle[STATE_AVAILABILITY] = DiscoverAvailabilityFilter.ALL.name
        savedStateHandle[STATE_GENRE] = null
        savedStateHandle[STATE_REGION] = DiscoverRegionFilter.ALL.name
        _uiState.update {
            it.copy(
                selectedProviderFilter = null,
                selectedAvailabilityFilter = DiscoverAvailabilityFilter.ALL,
                selectedGenreFilter = null,
                selectedRegionFilter = DiscoverRegionFilter.ALL
            )
        }
    }

    fun playLocalSong(song: Song) {
        val currentLocal = _uiState.value.localSongs
        viewModelScope.launch {
            playSongUseCase(song, if (currentLocal.isNotEmpty()) currentLocal else listOf(song))
        }
    }

    fun playLandingSong(song: Song, sectionSongs: List<Song>) {
        viewModelScope.launch {
            val queue = if (sectionSongs.isNotEmpty()) sectionSongs else listOf(song)
            playSongUseCase(song, queue)
        }
    }

    fun refreshLanding() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            _uiState.update { it.copy(isRefreshing = true) }
            try {
                supervisorScope {
                    val feedDeferred = async {
                        val useCase = getDiscoverFeedUseCase ?: return@async
                        loadBrowseFeedSuspend(forceRefresh = true, useCase = useCase)
                    }
                    val libraryDeferred = async {
                        loadLandingLibrarySuspend()
                    }
                    feedDeferred.await()
                    libraryDeferred.await()
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                _uiState.update { it.copy(isRefreshing = false) }
            }
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        loadMoreTracksJob?.cancel()
        loadMoreAlbumsJob?.cancel()
        loadMoreArtistsJob?.cancel()
        currentQuery = ""
        tracksCursors = emptyMap()
        albumsCursors = emptyMap()
        artistsCursors = emptyMap()
        savedStateHandle[STATE_QUERY] = ""
        stopPreview()
        // Return to Search landing cleanly while preserving loaded feed and personal library sections.
        _uiState.update { state ->
            DiscoverUiState(
                query = "",
                submittedQuery = "",
                selectedCategory = state.selectedCategory,
                searchHistory = state.searchHistory,
                feedSections = state.feedSections,
                curatedCollections = state.curatedCollections,
                userPlaylists = state.userPlaylists,
                curatedCollectionCovers = state.curatedCollectionCovers,
                landingRecentlyPlayed = state.landingRecentlyPlayed,
                landingFavorites = state.landingFavorites,
                landingSuggestedTracks = state.landingSuggestedTracks,
                landingPlaylistTracks = state.landingPlaylistTracks,
                libraryArtworkByQuery = state.libraryArtworkByQuery,
                isLandingLibraryLoading = state.isLandingLibraryLoading,
                downloadsByKey = state.downloadsByKey,
                enqueuedIds = state.enqueuedIds
            )
        }
        if (_uiState.value.feedSections.isEmpty()) {
            loadBrowseFeed()
        }
        if (!_uiState.value.isLandingLibraryLoading &&
            _uiState.value.landingRecentlyPlayed.isEmpty() &&
            _uiState.value.landingFavorites.isEmpty() &&
            _uiState.value.landingSuggestedTracks.isEmpty() &&
            _uiState.value.landingPlaylistTracks.isEmpty()
        ) {
            loadLandingLibrary(forceRefresh = false)
        }
    }

    fun loadLandingLibrary(forceRefresh: Boolean = false) {
        if (!forceRefresh && _uiState.value.isLandingLibraryLoading) return
        landingLibraryJob?.cancel()
        landingLibraryJob = viewModelScope.launch {
            loadLandingLibrarySuspend()
        }
    }

    private suspend fun loadLandingLibrarySuspend() {
        _uiState.update { it.copy(isLandingLibraryLoading = true) }
        try {
            val recentlyPlayed = try {
                safeFlow(musicRepository.getRecentlyPlayedSongs()).first()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }

            val favoriteIds = try {
                safeFlow(musicRepository.getFavoriteSongIds()).first()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptySet()
            }

            val librarySongs = try {
                safeFlow(musicRepository.getSongs()).first()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }

            val allAlbums = try {
                safeFlow(musicRepository.getAlbums()).first()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }

            val favorites = if (favoriteIds.isNotEmpty()) {
                librarySongs.filter { it.id in favoriteIds }
            } else {
                emptyList()
            }

            val playlists = try {
                safeFlow(musicRepository.getPlaylists()).first()
                    .filter { it.songCount > 0 }
                    .take(MAX_LANDING_PLAYLISTS)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }

            val playlistTracks = if (playlists.isEmpty()) {
                emptyList()
            } else {
                supervisorScope {
                    playlists.map { playlist ->
                        async {
                            try {
                                safeFlow(musicRepository.getPlaylistSongs(playlist.id))
                                    .first()
                                    .take(MAX_TRACKS_PER_LANDING_PLAYLIST)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                emptyList()
                            }
                        }
                    }.awaitAll().flatten()
                }
            }

            val filteredRecent = recentlyPlayed.filterNot(::isExcludedFromLanding)
            val filteredFavorites = favorites.filterNot(::isExcludedFromLanding)
            val filteredPlaylistTracks = playlistTracks.filterNot(::isExcludedFromLanding)
            val filteredLibrary = librarySongs.filterNot(::isExcludedFromLanding)

            val sections = SearchLandingPersonalizer.buildLandingSections(
                recentlyPlayed = filteredRecent,
                favorites = filteredFavorites,
                playlistTracks = filteredPlaylistTracks,
                librarySongs = filteredLibrary,
                recentSearches = _uiState.value.searchHistory
            )

            // Build genuine local artwork lookup for matching recent search entries.
            val artworkLookup = LinkedHashMap<String, Uri>()
            for (song in filteredLibrary) {
                val art = song.artworkUri ?: continue
                val titleKey = song.title.trim().lowercase()
                val artistKey = song.artist.trim().lowercase()
                val albumKey = song.album.trim().lowercase()
                if (titleKey.isNotEmpty()) artworkLookup.putIfAbsent(titleKey, art)
                if (artistKey.isNotEmpty()) artworkLookup.putIfAbsent(artistKey, art)
                if (albumKey.isNotEmpty()) artworkLookup.putIfAbsent(albumKey, art)
            }
            for (album in allAlbums) {
                val art = album.artworkUri ?: continue
                val titleKey = album.title.trim().lowercase()
                val artistKey = album.artist.trim().lowercase()
                if (titleKey.isNotEmpty()) artworkLookup.putIfAbsent(titleKey, art)
                if (artistKey.isNotEmpty()) artworkLookup.putIfAbsent(artistKey, art)
            }

            _uiState.update {
                it.copy(
                    landingRecentlyPlayed = sections.recentlyPlayed,
                    landingFavorites = sections.favorites,
                    landingSuggestedTracks = sections.suggestedTracks,
                    landingPlaylistTracks = sections.playlistTracks,
                    libraryArtworkByQuery = artworkLookup,
                    isLandingLibraryLoading = false
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            _uiState.update { it.copy(isLandingLibraryLoading = false) }
        }
    }

    private fun loadCuratedCollectionCovers(playlists: List<Playlist>) {
        if (playlists.isEmpty()) return
        curatedCoversJob?.cancel()
        curatedCoversJob = viewModelScope.launch {
            val covers = supervisorScope {
                playlists.distinctBy { it.id }.take(12).map { playlist ->
                    async {
                        val uris = try {
                            safeFlow(musicRepository.getPlaylistSongs(playlist.id))
                                .first()
                                .mapNotNull { it.artworkUri }
                                .distinct()
                                .take(4)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            emptyList()
                        }
                        playlist.id to uris
                    }
                }.awaitAll().toMap()
            }
            _uiState.update { state ->
                state.copy(curatedCollectionCovers = state.curatedCollectionCovers + covers)
            }
        }
    }

    private fun isExcludedFromLanding(song: Song): Boolean {
        val canonicalPid = ProviderFormatter.canonicalProviderId(song.providerId)
        return canonicalPid in LANDING_EXCLUDED_PROVIDERS
    }

    private fun <T> safeFlow(flow: kotlinx.coroutines.flow.Flow<T>?): kotlinx.coroutines.flow.Flow<T> =
        (flow ?: kotlinx.coroutines.flow.emptyFlow()).catch { e ->
            if (e is CancellationException) throw e
        }

    fun loadBrowseFeed(forceRefresh: Boolean = false) {
        val useCase = getDiscoverFeedUseCase ?: return
        if (!forceRefresh && _uiState.value.feedSections.isNotEmpty()) return
        feedJob?.cancel()
        feedJob = viewModelScope.launch {
            loadBrowseFeedSuspend(forceRefresh = forceRefresh, useCase = useCase)
        }
    }

    private suspend fun loadBrowseFeedSuspend(
        forceRefresh: Boolean,
        useCase: GetDiscoverFeedUseCase
    ) {
        _uiState.update { it.copy(isFeedLoading = true, feedErrorMessage = null) }
        try {
            val feed = useCase(forceRefresh = forceRefresh)
            val allFeedItems = feed.sections.flatMap { it.items }
            val initial = initialCapabilityIds(allFeedItems)
            _uiState.update {
                it.copy(
                    feedSections = feed.sections,
                    curatedCollections = feed.curatedCollections,
                    userPlaylists = feed.userPlaylists,
                    isFeedLoading = false,
                    feedErrorMessage = if (feed.sections.isEmpty() &&
                        feed.curatedCollections.isEmpty() &&
                        feed.userPlaylists.isEmpty() &&
                        feed.partialFailures.isNotEmpty()
                    ) {
                        "Unable to load discovery feed. Pull or tap to retry."
                    } else null,
                    fullPlaybackIds = it.fullPlaybackIds + initial.fullPlayback,
                    resolvablePlaybackIds = it.resolvablePlaybackIds + initial.resolvablePlayback,
                    previewPlaybackIds = it.previewPlaybackIds + initial.previewPlayback,
                    downloadableIds = it.downloadableIds + initial.downloadable
                )
            }
            val playlistsNeedingCovers = feed.userPlaylists + feed.curatedCollections
            if (playlistsNeedingCovers.isNotEmpty()) {
                loadCuratedCollectionCovers(playlistsNeedingCovers)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            _uiState.update {
                it.copy(
                    isFeedLoading = false,
                    feedErrorMessage = "Unable to load discovery feed. Tap to retry."
                )
            }
        }
    }

    fun retry() {
        val target = currentQuery.ifBlank { _uiState.value.query }
        if (target.isBlank()) {
            refreshLanding()
            return
        }
        if (_uiState.value.isLoading) return
        _uiState.update { it.copy(isRefreshing = true) }
        search(target)
    }

    /** Eager capability hints for search results. */
    private data class InitialCapabilities(
        val fullPlayback: Set<String>,
        val resolvablePlayback: Set<String>,
        val downloadable: Set<String>,
        val previewPlayback: Set<String>
    )

    /**
     * Computes eager capability hints in a single pass over [items].
     * Predicates are identical to the previous three-pass implementation:
     * full playback = authorized stream present, STREAM capability, or a
     * full-stream provider; downloadable = STREAM capability or a
     * full-stream provider; preview = iTunes item with a preview URL.
     */
    private fun initialCapabilityIds(items: List<DiscoveryItem>): InitialCapabilities {
        val fullPlayback = mutableSetOf<String>()
        val resolvablePlayback = mutableSetOf<String>()
        val downloadable = mutableSetOf<String>()
        val previewPlayback = mutableSetOf<String>()
        for (item in items) {
            val key = item.identityKey
            val caps = item.extra["capabilities"]?.split(",")?.map { it.trim().uppercase() } ?: emptyList()
            val rawStream = (
                item.extra["streamUri"] ?: item.extra["streamUrl"] ?: item.extra["audioUrl"]
                )?.trim()
            val provider = item.provider
            val canonicalPid = ProviderFormatter.canonicalProviderId(provider)
            val hasStream = com.arclune.domain.search.SearchPlayabilityFilter.isPlayableHttpUrl(rawStream) ||
                (canonicalPid == "ytm" && rawStream?.startsWith("ytm:", ignoreCase = true) == true)

            val isNeteaseVip = canonicalPid == "netease" &&
                item.extra["fee"] != null && item.extra["fee"] != "0"

            if (canonicalPid == "itunes") {
                if (com.arclune.domain.search.SearchPlayabilityFilter.isPlayableHttpUrl(item.previewUrl)) {
                    previewPlayback.add(key)
                }
                continue
            }

            if (canonicalPid == "ytm" && !hasStream) {
                if (caps.contains("STREAM")) {
                    resolvablePlayback.add(key)
                }
                downloadable.add(key)
            } else {
                val hasFullStream = !isNeteaseVip && (hasStream || caps.contains("STREAM"))
                if (hasFullStream) {
                    fullPlayback.add(key)
                    downloadable.add(key)
                }
            }
            if (com.arclune.domain.search.SearchPlayabilityFilter.isPlayableHttpUrl(item.previewUrl)) {
                previewPlayback.add(key)
            }
        }
        return InitialCapabilities(fullPlayback, resolvablePlayback, downloadable, previewPlayback)
    }

    /**
     * Resolves download/playback/save capabilities per item.
     * Search owns these sets: a new search replaces them.
     * Phase 1.5: [expectedQuery] guards the final publish — a stale search's
     * late enrichment must never overwrite a newer search's capability sets.
     */
    private suspend fun enrichItems(
        items: List<DiscoveryItem>,
        initialFullPlayback: Set<String>,
        initialResolvablePlayback: Set<String>,
        initialDownloadable: Set<String>,
        initialPreviewPlayback: Set<String>,
        expectedQuery: String
    ) {
        val downloadable = initialDownloadable.toMutableSet()
        val fullPlayback = initialFullPlayback.toMutableSet()
        val resolvablePlayback = initialResolvablePlayback.toMutableSet()
        val previewPlayback = initialPreviewPlayback.toMutableSet()
        val saveable = items.mapTo(mutableSetOf()) { it.identityKey }

        // Batch read saved tracks once instead of N sequential Room queries.
        val savedKeys = try {
            val savedSongs = savedTrackDataSource.observeSavedTracks().firstOrNull().orEmpty()
            savedSongs.mapNotNullTo(mutableSetOf()) { song ->
                val pid = song.providerId?.let { ProviderFormatter.canonicalProviderId(it) } ?: return@mapNotNullTo null
                val ptid = song.providerTrackId?.takeIf { it.isNotBlank() } ?: return@mapNotNullTo null
                "$pid:$ptid"
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptySet()
        }
        val saved = items.mapNotNullTo(mutableSetOf()) { item ->
            val key = item.identityKey
            val canonicalPid = ProviderFormatter.canonicalProviderId(item.provider)
            if (key in savedKeys || "$canonicalPid:${item.providerItemId}" in savedKeys) key else null
        }

        // Skip per-item network getTrack() calls for lazy-stream providers that lack an immediate stream URL
        // (they are resolved on demand when tapped), eliminating 2N HTTP requests on search render.
        val itemsToEnrich = items.filter { item ->
            val pid = ProviderFormatter.canonicalProviderId(item.provider)
            val hasImmediateStream = !(
                item.extra["streamUri"] ?: item.extra["streamUrl"] ?: item.extra["audioUrl"]
                ).isNullOrBlank()
            hasImmediateStream || pid !in LAZY_STREAM_PROVIDERS
        }

        // Resolve download + playback capabilities concurrently in bounded batches of 4,
        // cancelling sibling coroutines immediately if any child raises CancellationException.
        for (chunk in itemsToEnrich.chunked(4)) {
            if (expectedQuery != currentQuery) return
            coroutineScope {
                val scopeJob = coroutineContext.job
                chunk.map { item ->
                    async {
                        ensureActive()
                        try {
                            val key = item.identityKey
                            val dlCap = try {
                                getDownloadCapabilityUseCase(item)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                null
                            }
                            val pbCap = try {
                                getPlaybackCapabilityUseCase(item)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                null
                            }
                            Triple(key, dlCap, pbCap)
                        } catch (e: CancellationException) {
                            scopeJob.cancel(e)
                            throw e
                        }
                    }
                }.awaitAll()
            }.forEach { (key, dlCap, pbCap) ->
                if (dlCap is DownloadCapability.Downloadable) {
                    downloadable.add(key)
                } else if (dlCap is DownloadCapability.NotDownloadable) {
                    downloadable.remove(key)
                }
                when (pbCap) {
                    is PlaybackCapability.FullPlayback -> {
                        fullPlayback.add(key)
                        resolvablePlayback.remove(key)
                        previewPlayback.remove(key)
                    }
                    is PlaybackCapability.PreviewOnly -> {
                        fullPlayback.remove(key)
                        resolvablePlayback.remove(key)
                        previewPlayback.add(key)
                    }
                    is PlaybackCapability.NotPlayable -> {
                        fullPlayback.remove(key)
                        previewPlayback.remove(key)
                    }
                    null -> Unit
                }
            }
        }
        // Stale enrichment must never overwrite a newer search's sets.
        if (expectedQuery != currentQuery) return
        _uiState.update {
            it.copy(
                downloadableIds = downloadable,
                fullPlaybackIds = fullPlayback,
                resolvablePlaybackIds = resolvablePlayback,
                previewPlaybackIds = previewPlayback,
                saveableIds = saveable,
                savedIds = saved
            )
        }
    }

    fun isDownloadable(item: DiscoveryItem): Boolean =
        _uiState.value.downloadableIds.contains(item.identityKey)

    fun isEnqueued(item: DiscoveryItem): Boolean =
        _uiState.value.enqueuedIds.contains(item.identityKey)

    fun hasFullPlayback(item: DiscoveryItem): Boolean =
        _uiState.value.fullPlaybackIds.contains(item.identityKey)

    fun hasPreviewPlayback(item: DiscoveryItem): Boolean =
        _uiState.value.previewPlaybackIds.contains(item.identityKey)

    fun isSaved(item: DiscoveryItem): Boolean =
        _uiState.value.savedIds.contains(item.identityKey) || _uiState.value.savedIds.contains(item.providerItemId)

    fun canSave(item: DiscoveryItem): Boolean =
        _uiState.value.saveableIds.contains(item.identityKey)

    fun clearDownloadError() {
        _uiState.update { it.copy(downloadErrorMessage = null) }
    }

    fun clearDownloadStatus() {
        _uiState.update { it.copy(downloadStatusMessage = null) }
    }

    fun downloadFor(item: DiscoveryItem): Download? {
        val canonicalPid = ProviderFormatter.canonicalProviderId(item.provider)
            .ifBlank { item.provider.lowercase() }
        return _uiState.value.downloadsByKey["$canonicalPid:${item.providerItemId}"]
    }

    fun enqueue(item: DiscoveryItem) {
        viewModelScope.launch {
            try {
                val capability = getDownloadCapabilityUseCase(item)
                if (capability is DownloadCapability.NotDownloadable) {
                    _uiState.update {
                        it.copy(
                            downloadErrorMessage = "\"${item.title}\" is not currently available for offline download."
                        )
                    }
                    return@launch
                }
                if (capability is DownloadCapability.Downloadable &&
                    capability.isFallback &&
                    !capability.sourceProvider.isNullOrBlank()
                ) {
                    _uiState.update {
                        it.copy(
                            downloadStatusMessage = "Original source unavailable — downloading verified match."
                        )
                    }
                }
                enqueueDownloadUseCase(item)
                if (observeDownloadsUseCase == null) {
                    _uiState.update { it.copy(enqueuedIds = it.enqueuedIds + item.identityKey) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: com.arclune.domain.model.DownloadUnavailableException) {
                _uiState.update {
                    it.copy(downloadErrorMessage = e.userMessage)
                }
            } catch (e: IllegalArgumentException) {
                _uiState.update {
                    it.copy(
                        downloadErrorMessage = "\"${item.title}\" is not currently available for offline download."
                    )
                }
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        downloadErrorMessage = "Unable to start download for \"${item.title}\". Please try again."
                    )
                }
            }
        }
    }

    /**
     * Saves a discovered track to the Arclune library and adds it to the "Bookmarks" playlist.
     * Persists provider identity and metadata for later playback resolution.
     *
     * This is the library-save path (bookmark semantics), distinct from playlist
     * membership: use [addToPlaylist]/[favoriteTrack] for real playlist/Favorites
     * membership without requiring a download.
     */
    fun saveTrack(item: DiscoveryItem) {
        viewModelScope.launch {
            try {
                val providerTrack = resolveProviderTrack(item)
                val savedEntityId = savedTrackDataSource.saveTrack(providerTrack)
                val songMediaId = MediaId("saved_$savedEntityId")

                val repo = bookmarksRepository
                if (repo != null) {
                    // Canonical Bookmarks path: avoid creating/polluting a legacy "Bookmarks" user playlist.
                    val song = com.arclune.domain.model.Song(
                        id = songMediaId,
                        title = providerTrack.title,
                        artist = providerTrack.artist,
                        album = providerTrack.album.orEmpty(),
                        durationMs = providerTrack.durationMs,
                        source = SongSource.ARCLUNE_DOWNLOAD,
                        uri = Uri.EMPTY,
                        artworkUri = providerTrack.artworkUrl?.takeIf { it.isNotBlank() }?.let(uriParser),
                        providerId = providerTrack.providerId,
                        providerTrackId = providerTrack.providerTrackId
                    )
                    if (!repo.observeIsSongBookmarked(song).first()) {
                        repo.toggleSongBookmark(song)
                    }
                } else {
                    // Legacy fallback preserved solely for unit tests constructing DiscoverViewModel without BookmarksRepository.
                    val playlists = try { getPlaylistsUseCase().first() } catch (_: Exception) { emptyList() }
                    val bookmarksPlaylist = playlists.find { it.name.equals("Bookmarks", ignoreCase = true) }
                    val bookmarksPlaylistId = bookmarksPlaylist?.id ?: createPlaylistUseCase("Bookmarks")
                    addSongToPlaylistUseCase(bookmarksPlaylistId, songMediaId)
                }

                markSaved(item)
            } catch (_: Exception) {}
        }
    }

    /**
     * Adds a discovered track directly to any user playlist without downloading.
     * The track is persisted (stable `provider + providerTrackId` identity) and the
     * stable `saved_<id>` reference is inserted; duplicates are ignored per the
     * existing playlist semantics.
     */
    fun addToPlaylist(playlistId: Long, item: DiscoveryItem) {
        viewModelScope.launch {
            try {
                val providerTrack = resolveProviderTrack(item)
                addProviderTrackToPlaylistUseCase(playlistId, providerTrack)
                markSaved(item)
            } catch (_: Exception) {}
        }
    }

    /**
     * Favorites a discovered track without downloading. The track appears in
     * Favorites (streaming-resolvable) regardless of download state.
     */
    fun favoriteTrack(item: DiscoveryItem) {
        viewModelScope.launch {
            try {
                val providerTrack = resolveProviderTrack(item)
                favoriteProviderTrackUseCase(providerTrack)
                markSaved(item)
            } catch (_: Exception) {}
        }
    }

    /**
     * Creates a new playlist and adds the discovered track to it without downloading.
     */
    fun createPlaylistAndAdd(name: String, item: DiscoveryItem) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            try {
                val newId = createPlaylistUseCase(trimmed)
                val providerTrack = resolveProviderTrack(item)
                addProviderTrackToPlaylistUseCase(newId, providerTrack)
                markSaved(item)
            } catch (_: Exception) {}
        }
    }

    /** Resolves a [DiscoveryItem] to a full [ProviderTrack], preserving merged metadata provenance. */
    private suspend fun resolveProviderTrack(item: DiscoveryItem): ProviderTrack {
        val baseline = buildFallbackProviderTrack(item)
        val provider = providers.find { ProviderFormatter.isSameProvider(it.providerId, item.provider) }
            ?: return baseline
        val trackResult = try { provider.getTrack(item.providerItemId) } catch (_: Exception) { null }
        val liveTrack = (trackResult as? Result.Success)?.data ?: return baseline
        return com.arclune.domain.search.SearchDeduplicator().mergeProviderTracks(
            audioTrack = liveTrack,
            metadataTrack = baseline
        )
    }

    private fun markSaved(item: DiscoveryItem) {
        _uiState.update { it.copy(savedIds = it.savedIds + item.identityKey + item.providerItemId) }
    }

    /**
     * Removes a saved track from the Arclune library and "Bookmarks" playlist.
     */
    fun removeSavedTrack(item: DiscoveryItem) {
        viewModelScope.launch {
            try {
                val entity = savedTrackDataSource.getSavedEntity(item.provider, item.providerItemId)
                val repo = bookmarksRepository
                if (repo != null) {
                    val canonicalPid = ProviderFormatter.canonicalProviderId(item.provider)
                    val key = com.arclune.domain.model.BookmarkKeyResolver.songKey(
                        songId = item.identityKey,
                        providerId = canonicalPid,
                        providerTrackId = item.providerItemId
                    )
                    repo.removeBookmark(key)
                    if (entity != null) {
                        repo.removeBookmark("song:local:saved_${entity.id}")
                    }
                }
                val playlists = try { getPlaylistsUseCase().first() } catch (_: Exception) { emptyList() }
                val bookmarksPlaylist = playlists.find { it.name.equals("Bookmarks", ignoreCase = true) }
                if (bookmarksPlaylist != null) {
                    if (entity != null) {
                        removeSongFromPlaylistUseCase(bookmarksPlaylist.id, MediaId("saved_${entity.id}"))
                    }
                    removeSongFromPlaylistUseCase(bookmarksPlaylist.id, MediaId(item.identityKey))
                    removeSongFromPlaylistUseCase(bookmarksPlaylist.id, MediaId(item.providerItemId))
                }
                savedTrackDataSource.removeTrack(item.provider, item.providerItemId)
                _uiState.update { it.copy(savedIds = it.savedIds - item.identityKey - item.providerItemId) }
            } catch (_: Exception) {}
        }
    }

    private fun buildFallbackProviderTrack(item: DiscoveryItem): ProviderTrack =
        item.toProviderTrack()

    /**
     * Toggles preview playback for [item].
     *
     * - If [item] is already previewing → stops playback and clears preview state.
     * - Otherwise → creates a transient [Song] from the 30-second preview URL
     *   and plays it through the existing [PlaybackController].
     *
     * The preview Song uses [SongSource.PREVIEW] and is NEVER inserted into MediaStore,
     * Room, or the user's personal library. It plays transiently as a catalog preview.
     */
    fun togglePreview(item: DiscoveryItem) {
        val previewUrl = item.previewUrl?.takeIf { it.isNotBlank() } ?: return
        val key = item.identityKey
        val currentlyPreviewing = _uiState.value.previewingId

        if (currentlyPreviewing == key) {
            stopPreview()
            return
        }

        playbackRequestId++
        val requestId = playbackRequestId
        playbackJob?.cancel()

        val catalogTrack = item.toCatalogTrack()
        val previewTrack = catalogTrack.copy(
            durationMs = catalogTrack.durationMs.takeIf { it > 0 } ?: 30_000L,
            availability = TrackAvailability.PreviewAvailable(previewUrl)
        )
        val previewSong = previewTrack.toPlayableSongOrNull(uriParser) ?: return

        _uiState.update { it.copy(previewingId = key) }
        resolutionCoordinator?.startResolution(item.toRecordingIdentity(), viewModelScope)

        playbackJob = viewModelScope.launch {
            try {
                if (requestId != playbackRequestId) return@launch
                playbackController.play(previewSong)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (requestId == playbackRequestId) {
                    _uiState.update { it.copy(previewingId = null) }
                }
            }
        }
    }

    /**
     * Plays full playback for [item] if [PlaybackCapability.FullPlayback] is available.
     * Uses the authorized full-track stream URL from the capability.
     */
    fun playFull(item: DiscoveryItem) {
        playbackRequestId++
        val requestId = playbackRequestId
        playbackJob?.cancel()

        val identity = item.toRecordingIdentity()
        val activeBannerTarget = resolutionCoordinator?.resolutionState?.value?.target
        if (activeBannerTarget != null && activeBannerTarget.stableKey != identity.stableKey) {
            resolutionCoordinator?.dismiss()
        }

        val canonicalPid = ProviderFormatter.canonicalProviderId(item.provider)
        val optimisticTrack = item.toCatalogTrack().copy(
            availability = TrackAvailability.Streamable(streamResolvable = true)
        )
        val optimisticSong = optimisticTrack.toPlayableSongOrNull(uriParser)?.copy(
            id = MediaId("full:$canonicalPid:${item.providerItemId}")
        )
        if (optimisticSong != null) {
            playbackController.beginExternalResolution(optimisticSong)
        }

        playbackJob = viewModelScope.launch {
            try {
                android.util.Log.i(
                    "ARCLUNE_PLAYBACK_TRACE",
                    "Discover playFull selected provider=$canonicalPid trackId=${item.providerItemId}"
                )
                val capability = getPlaybackCapabilityUseCase(item)
                if (requestId != playbackRequestId) return@launch
                android.util.Log.i(
                    "ARCLUNE_PLAYBACK_TRACE",
                    "Discover playFull initialCapability provider=$canonicalPid trackId=${item.providerItemId} capability=${capability::class.simpleName}"
                )

                if (capability is PlaybackCapability.FullPlayback && canonicalPid != "itunes") {
                    val baseSong = optimisticSong ?: return@launch
                    val fullSong = baseSong.copy(
                        uri = uriParser(capability.streamUrl)
                    )

                    playbackController.play(fullSong)
                    _uiState.update { it.copy(errorMessage = null, playbackErrorMessage = null, previewingId = null) }
                } else {
                    android.util.Log.i(
                        "ARCLUNE_PLAYBACK_TRACE",
                        "Discover playFull starting coordinator resolution provider=$canonicalPid trackId=${item.providerItemId}"
                    )
                    val resolvedFull = resolutionCoordinator?.resolveForPlayback(identity)
                    if (requestId != playbackRequestId) return@launch
                    android.util.Log.i(
                        "ARCLUNE_PLAYBACK_TRACE",
                        "Discover playFull coordinator outcome=${resolvedFull?.let { it::class.simpleName }}"
                    )
                    when (resolvedFull) {
                        is PlaybackResolutionOutcome.Resolved -> {
                            playbackController.play(resolvedFull.song)
                            _uiState.update { it.copy(errorMessage = null, playbackErrorMessage = null, previewingId = null) }
                        }
                        is PlaybackResolutionOutcome.FailedRetryable -> {
                            if (optimisticSong != null) {
                                playbackController.failExternalResolution(
                                    song = optimisticSong,
                                    category = PlaybackFailureCategory.RESOLVER_ERROR,
                                    retryable = true
                                )
                            }
                            val msg = resolvedFull.reason
                            _uiState.update {
                                it.copy(errorMessage = msg, playbackErrorMessage = msg)
                            }
                        }
                        else -> {
                            if (optimisticSong != null) {
                                playbackController.failExternalResolution(
                                    song = optimisticSong,
                                    category = PlaybackFailureCategory.UNAVAILABLE_SOURCE,
                                    retryable = true
                                )
                            }
                            // Never silently downgrade an explicit full-track request to preview playback.
                            val msg = "Full playback for \"${item.title}\" is currently unavailable. Tap to retry."
                            _uiState.update {
                                it.copy(errorMessage = msg, playbackErrorMessage = msg)
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (requestId == playbackRequestId) {
                    if (optimisticSong != null) {
                        playbackController.failExternalResolution(
                            song = optimisticSong,
                            category = PlaybackFailureCategory.RESOLVER_ERROR,
                            retryable = true
                        )
                    }
                    val msg = "Unable to resolve stream for \"${item.title}\". Tap to retry."
                    _uiState.update {
                        it.copy(errorMessage = msg, playbackErrorMessage = msg)
                    }
                }
            }
        }
    }

    /**
     * Stops any active preview. Safe to call even when no preview is active.
     * Should be called when leaving the Discover screen to avoid leaving a
     * stale preview in the playback queue.
     */
    fun stopPreview() {
        playbackJob?.cancel()
        if (_uiState.value.previewingId != null) {
            playbackController.pause()
            _uiState.update { it.copy(previewingId = null) }
        }
    }

    fun playResolvedFullSong() {
        resolutionCoordinator?.playResolved(playbackController, viewModelScope)
    }

    fun retryFullSongResolution() {
        resolutionCoordinator?.retry(viewModelScope, playbackController)
    }

    fun dismissResolutionBanner() {
        resolutionCoordinator?.dismiss()
    }

    override fun onCleared() {
        feedJob?.cancel()
        landingLibraryJob?.cancel()
        curatedCoversJob?.cancel()
        refreshJob?.cancel()
        stopPreview()
        super.onCleared()
    }

    private companion object {
        const val SEARCH_DEBOUNCE_MS = 300L
        const val TRACK_PAGE_LIMIT = 25
        const val REMOTE_ENTITY_LIMIT_PER_PROVIDER = 12
        const val MAX_LANDING_PLAYLISTS = 3
        const val MAX_TRACKS_PER_LANDING_PLAYLIST = 6
        const val STATE_QUERY = "discover_query"
        const val STATE_CATEGORY = "discover_category"
        const val STATE_PROVIDER = "discover_provider_filter"
        const val STATE_AVAILABILITY = "discover_availability_filter"
        const val STATE_GENRE = "discover_genre_filter"
        const val STATE_REGION = "discover_region_filter"
        val LAZY_STREAM_PROVIDERS = setOf("ytm", "musopen", "netease")
        val LANDING_EXCLUDED_PROVIDERS = setOf("internet_archive", "musopen")
    }
}

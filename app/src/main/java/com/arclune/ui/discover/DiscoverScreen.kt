package com.arclune.ui.discover

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.BookmarkAdded
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.FilterListOff
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.arclune.core.util.TimeUtils
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.Download
import com.arclune.domain.model.DownloadStatus
import com.arclune.domain.model.Song
import com.arclune.domain.provider.ProviderFormatter
import com.arclune.domain.search.SearchLandingPersonalizer
import com.arclune.ui.components.AddToPlaylistDialog
import com.arclune.ui.components.ArcluneChip
import com.arclune.ui.components.ArcluneIconButton
import com.arclune.ui.components.ArclunePullToRefreshBox
import com.arclune.ui.components.CrimsonActionRow
import com.arclune.ui.components.EmptyState
import com.arclune.ui.components.PlaybackResolutionBanner
import com.arclune.ui.components.PlaylistItemRow
import com.arclune.ui.components.SongItemRow
import com.arclune.ui.components.TopEdgeFadeScrim
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.theme.ArcluneThemeVariant
import com.arclune.ui.theme.SketchAlbumHeroFrame

private enum class DiscoverPaneState {
    LANDING,
    LOADING,
    RESULTS,
    EMPTY,
    ERROR
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverScreen(
    viewModel: DiscoverViewModel,
    modifier: Modifier = Modifier,
    currentPlayingSongId: String? = null,
    isPlaying: Boolean = false,
    showBackButton: Boolean = false,
    onNavigateBack: () -> Unit = {},
    onNavigateToPlaylistDetail: ((Long) -> Unit)? = null,
    onAlbumClick: (String) -> Unit = {},
    onArtistClick: (String) -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val resolutionState by viewModel.playbackResolutionState.collectAsStateWithLifecycle()
    var itemForDataDialog by remember { mutableStateOf<DiscoveryItem?>(null) }
    var playlistPickerItem by remember { mutableStateOf<DiscoveryItem?>(null) }
    val searchFocus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    var isSearchFocused by remember { mutableStateOf(false) }
    var isSuggestionsOpen by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val landingListState = rememberLazyListState()
    val resultsListState = rememberLazyListState()
    val isReducedMotion = ArcluneTheme.isReducedMotion

    val isResultsMode = uiState.hasSearched ||
        uiState.isLoading ||
        (uiState.errorMessage != null && uiState.playbackErrorMessage == null && !uiState.hasAnyRawSearchResults)

    val dismissSuggestions: () -> Unit = {
        isSuggestionsOpen = false
        focusManager.clearFocus()
    }

    val scrollDismissConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y != 0f && (isSuggestionsOpen || isSearchFocused)) {
                    isSuggestionsOpen = false
                    focusManager.clearFocus()
                }
                return Offset.Zero
            }
        }
    }

    BackHandler(enabled = isSuggestionsOpen || uiState.query.isNotBlank() || uiState.hasSearched) {
        if (isSuggestionsOpen) {
            dismissSuggestions()
        } else {
            isSuggestionsOpen = false
            focusManager.clearFocus()
            viewModel.clearSearch()
        }
    }

    DisposableEffect(viewModel) {
        onDispose {
            viewModel.stopPreview()
        }
    }

    LaunchedEffect(uiState.playbackErrorMessage) {
        val message = uiState.playbackErrorMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.clearPlaybackError()
    }

    LaunchedEffect(uiState.downloadErrorMessage) {
        val message = uiState.downloadErrorMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.clearDownloadError()
    }

    LaunchedEffect(uiState.downloadStatusMessage) {
        val message = uiState.downloadStatusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.clearDownloadStatus()
    }

    // Subtle atmospheric artwork tint drawn from real active preview, top result, or personal library.
    val ambientArtworkUri = remember(
        isResultsMode,
        uiState.previewingId,
        uiState.visibleItems,
        uiState.landingRecentlyPlayed,
        uiState.landingFavorites
    ) {
        if (isResultsMode) {
            val previewItem = uiState.previewingId?.let { id ->
                uiState.visibleItems.find { it.identityKey == id }
            }
            (previewItem ?: uiState.visibleItems.firstOrNull())?.artworkUrl
                ?.takeIf { it.isNotBlank() }
                ?.let(Uri::parse)
                ?: uiState.localSongs.firstOrNull()?.artworkUri
        } else {
            uiState.landingRecentlyPlayed.firstOrNull()?.artworkUri
                ?: uiState.landingFavorites.firstOrNull()?.artworkUri
        }
    }

    val activeListState = if (isResultsMode) resultsListState else landingListState
    val isScrolled by remember(activeListState) {
        derivedStateOf {
            activeListState.firstVisibleItemIndex > 0 || activeListState.firstVisibleItemScrollOffset > 28
        }
    }
    val topScrimAlpha by animateFloatAsState(
        targetValue = if (isScrolled) 0.90f else 0f,
        animationSpec = if (isReducedMotion) tween(0) else tween(180),
        label = "searchTopScrimAlpha"
    )

    val adaptiveLayout = ArcluneTheme.adaptiveLayout
    val maxWidthModifier = if (adaptiveLayout.contentMaxWidth != Dp.Unspecified) {
        Modifier.widthIn(max = adaptiveLayout.contentMaxWidth)
    } else {
        Modifier
    }

    val paneState = when {
        uiState.isLoading -> DiscoverPaneState.LOADING
        uiState.errorMessage != null && uiState.playbackErrorMessage == null && !uiState.hasAnyRawSearchResults ->
            DiscoverPaneState.ERROR
        uiState.isEmpty -> DiscoverPaneState.EMPTY
        uiState.isSuccess -> DiscoverPaneState.RESULTS
        else -> DiscoverPaneState.LANDING
    }

    Box(modifier = modifier.fillMaxSize()) {
        SearchAtmosphereBackdrop(
            ambientArtworkUri = ambientArtworkUri,
            height = if (isResultsMode) 200.dp else 280.dp,
            modifier = Modifier.align(Alignment.TopCenter)
        )

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            containerColor = Color.Transparent,
            contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0)
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.TopCenter
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(maxWidthModifier)
                        .fillMaxSize()
                        .imePadding()
                ) {
                    SearchHeader(
                        query = uiState.query,
                        isResultsMode = isResultsMode,
                        showPendingEditHint = uiState.hasPendingQueryEdit,
                        showScreenBackButton = showBackButton,
                        isSearchFocused = isSearchFocused,
                        focusRequester = searchFocus,
                        onQueryChange = { newValue ->
                            viewModel.updateQuery(newValue)
                            isSuggestionsOpen = isSearchFocused && newValue.isNotBlank()
                        },
                        onFocusChange = { focused ->
                            isSearchFocused = focused
                            isSuggestionsOpen = focused && uiState.query.isNotBlank()
                        },
                        onSubmit = {
                            if (uiState.query.isNotBlank()) {
                                dismissSuggestions()
                                viewModel.search()
                            }
                        },
                        onClear = {
                            isSuggestionsOpen = false
                            focusManager.clearFocus()
                            viewModel.clearSearch()
                        },
                        onBack = {
                            if (isResultsMode) {
                                isSuggestionsOpen = false
                                focusManager.clearFocus()
                                viewModel.clearSearch()
                            } else {
                                onNavigateBack()
                            }
                        }
                    )

                    // Category & refinement filter chips shown only in submitted Results mode.
                    if (uiState.hasSearched) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 4.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = ArcluneTheme.spacing.medium, vertical = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                DiscoverCategoryFilter.entries.forEach { category ->
                                    val count = if (!uiState.isLoading) uiState.countForCategory(category) else 0
                                    val chipLabel = if (count > 0 && category != DiscoverCategoryFilter.ALL) {
                                        "${category.label} · $count"
                                    } else {
                                        category.label
                                    }
                                    ArcluneChip(
                                        text = chipLabel,
                                        selected = uiState.selectedCategory == category,
                                        onClick = { viewModel.selectCategory(category) }
                                    )
                                }
                            }

                            val showTrackRefinements = uiState.selectedCategory == DiscoverCategoryFilter.ALL ||
                                uiState.selectedCategory == DiscoverCategoryFilter.SONGS
                            val showProviderRefinements = uiState.selectedCategory != DiscoverCategoryFilter.PLAYLISTS &&
                                uiState.availableProviders.size > 1
                            if (showTrackRefinements || showProviderRefinements || uiState.hasActiveMetadataFilters) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState())
                                        .padding(horizontal = ArcluneTheme.spacing.medium, vertical = 2.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (uiState.hasActiveMetadataFilters) {
                                        ArcluneChip(
                                            text = "Reset filters",
                                            selected = false,
                                            onClick = viewModel::clearFilters
                                        )
                                    }
                                    if (showTrackRefinements) {
                                        DiscoverAvailabilityFilter.entries
                                            .filter { it != DiscoverAvailabilityFilter.ALL }
                                            .forEach { avail ->
                                                ArcluneChip(
                                                    text = avail.label,
                                                    selected = uiState.selectedAvailabilityFilter == avail,
                                                    onClick = {
                                                        viewModel.selectAvailabilityFilter(
                                                            if (uiState.selectedAvailabilityFilter == avail) {
                                                                DiscoverAvailabilityFilter.ALL
                                                            } else {
                                                                avail
                                                            }
                                                        )
                                                    }
                                                )
                                            }
                                        DiscoverRegionFilter.entries
                                            .filter { it != DiscoverRegionFilter.ALL }
                                            .forEach { region ->
                                                ArcluneChip(
                                                    text = region.label,
                                                    selected = uiState.selectedRegionFilter == region,
                                                    onClick = {
                                                        viewModel.selectRegionFilter(
                                                            if (uiState.selectedRegionFilter == region) {
                                                                DiscoverRegionFilter.ALL
                                                            } else {
                                                                region
                                                            }
                                                        )
                                                    }
                                                )
                                            }
                                    }
                                    if (showProviderRefinements) {
                                        uiState.availableProviders.forEach { pid ->
                                            ArcluneChip(
                                                text = ProviderFormatter.format(pid),
                                                selected = uiState.selectedProviderFilter == pid,
                                                onClick = {
                                                    viewModel.selectProviderFilter(
                                                        if (uiState.selectedProviderFilter == pid) null else pid
                                                    )
                                                }
                                            )
                                        }
                                    }
                                    if (showTrackRefinements) {
                                        uiState.availableGenres.take(6).forEach { genre ->
                                            ArcluneChip(
                                                text = genre,
                                                selected = uiState.selectedGenreFilter.equals(genre, ignoreCase = true),
                                                onClick = {
                                                    viewModel.selectGenreFilter(
                                                        if (uiState.selectedGenreFilter.equals(genre, ignoreCase = true)) {
                                                            null
                                                        } else {
                                                            genre
                                                        }
                                                    )
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    PlaybackResolutionBanner(
                        state = resolutionState,
                        onPlayFullSong = viewModel::playResolvedFullSong,
                        onRetry = viewModel::retryFullSongResolution,
                        onDismiss = viewModel::dismissResolutionBanner
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .nestedScroll(scrollDismissConnection)
                    ) {
                        ArclunePullToRefreshBox(
                            isRefreshing = uiState.isRefreshing,
                            onRefresh = {
                                if (isResultsMode) {
                                    viewModel.retry()
                                } else {
                                    viewModel.refreshLanding()
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        ) {
                            var paneVisible by remember(paneState) { mutableStateOf(isReducedMotion) }
                            LaunchedEffect(paneState, isReducedMotion) {
                                paneVisible = true
                            }
                            val paneAlpha by animateFloatAsState(
                                targetValue = if (paneVisible || isReducedMotion) 1f else 0.92f,
                                animationSpec = if (isReducedMotion) tween(0) else tween(160),
                                label = "searchPaneAlpha"
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer { alpha = paneAlpha }
                            ) {
                                when (paneState) {
                                    DiscoverPaneState.LOADING -> {
                                        Box(
                                            modifier = Modifier.fillMaxSize(),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            DiscoverSearchLoading(
                                                message = uiState.loadingMessage
                                                    ?: SearchLoadingMessages.MESSAGES.first(),
                                                modifier = Modifier.padding(horizontal = ArcluneTheme.spacing.large)
                                            )
                                        }
                                    }

                                    DiscoverPaneState.ERROR -> {
                                        EmptyState(
                                            icon = if (uiState.isOffline) Icons.Outlined.WifiOff else Icons.Outlined.Explore,
                                            title = if (uiState.isOffline) "You're offline" else "Something went wrong",
                                            description = uiState.errorMessage ?: "Please try again.",
                                            actionLabel = "Retry",
                                            onAction = viewModel::retry
                                        )
                                    }

                                    DiscoverPaneState.EMPTY -> {
                                        if (uiState.hasActiveMetadataFilters && uiState.hasAnyRawSearchResults) {
                                            EmptyState(
                                                icon = Icons.Outlined.FilterListOff,
                                                title = "No matches for these filters",
                                                description = "Results exist for \"${uiState.submittedQuery.ifBlank { uiState.query }.trim()}\", but none match your active filters.",
                                                actionLabel = "Clear filters",
                                                onAction = viewModel::clearFilters
                                            )
                                        } else {
                                            EmptyState(
                                                icon = Icons.Outlined.MusicNote,
                                                title = "No results for \"${uiState.submittedQuery.ifBlank { uiState.query }.trim()}\"",
                                                description = "Try a different song, artist, album, or genre. Search covers your device library and online catalog."
                                            )
                                        }
                                    }

                                    DiscoverPaneState.RESULTS -> {
                                        DiscoverResultsContent(
                                            uiState = uiState,
                                            currentPlayingSongId = currentPlayingSongId,
                                            isPlaying = isPlaying,
                                            listState = resultsListState,
                                            onPlayLocalSong = viewModel::playLocalSong,
                                            onAlbumClick = onAlbumClick,
                                            onArtistClick = onArtistClick,
                                            onNavigateToPlaylistDetail = onNavigateToPlaylistDetail,
                                            onSaveItem = { item ->
                                                val itemKey = item.identityKey
                                                val isSaved = uiState.savedIds.contains(itemKey) || uiState.savedIds.contains(item.providerItemId)
                                                if (isSaved) viewModel.removeSavedTrack(item) else viewModel.saveTrack(item)
                                            },
                                            onPlayFull = viewModel::playFull,
                                            onTogglePreview = viewModel::togglePreview,
                                            onEnqueue = viewModel::enqueue,
                                            onOpenPlaylistPicker = { playlistPickerItem = it },
                                            onOpenItemDetails = { itemForDataDialog = it },
                                            onLoadMoreTracks = viewModel::loadMoreTracks,
                                            onLoadMoreAlbums = viewModel::loadMoreAlbums,
                                            onLoadMoreArtists = viewModel::loadMoreArtists
                                        )
                                    }

                                    DiscoverPaneState.LANDING -> {
                                        DiscoverLandingFeed(
                                            uiState = uiState,
                                            isSearchFocused = isSearchFocused,
                                            currentPlayingSongId = currentPlayingSongId,
                                            isPlaying = isPlaying,
                                            listState = landingListState,
                                            onRefresh = viewModel::refreshLanding,
                                            onSelectCategory = { category ->
                                                dismissSuggestions()
                                                viewModel.onQueryChange(category)
                                                viewModel.search(category)
                                            },
                                            onSelectRecentQuery = { selectedQuery ->
                                                dismissSuggestions()
                                                viewModel.selectSearchHistory(selectedQuery)
                                            },
                                            onDeleteRecentQuery = viewModel::deleteSearchHistory,
                                            onClearRecentHistory = viewModel::clearSearchHistory,
                                            onOpenCuratedPlaylist = { playlistId ->
                                                onNavigateToPlaylistDetail?.invoke(playlistId)
                                            },
                                            onPlayLandingSong = viewModel::playLandingSong,
                                            onPlayFeedItem = { item ->
                                                val itemKey = item.identityKey
                                                if (uiState.fullPlaybackIds.contains(itemKey) ||
                                                    uiState.resolvablePlaybackIds.contains(itemKey)
                                                ) {
                                                    viewModel.playFull(item)
                                                } else {
                                                    viewModel.togglePreview(item)
                                                }
                                            },
                                            onSaveFeedItem = { item ->
                                                val itemKey = item.identityKey
                                                val isSaved = uiState.savedIds.contains(itemKey) || uiState.savedIds.contains(item.providerItemId)
                                                if (isSaved) viewModel.removeSavedTrack(item) else viewModel.saveTrack(item)
                                            },
                                            onEnqueueFeedItem = viewModel::enqueue,
                                            onOpenPlaylistPicker = { playlistPickerItem = it },
                                            onOpenItemDetails = { itemForDataDialog = it }
                                        )
                                    }
                                }
                            }
                        }

                        if (topScrimAlpha > 0.01f) {
                            TopEdgeFadeScrim(
                                modifier = Modifier.align(Alignment.TopCenter),
                                height = 18.dp,
                                topAlpha = topScrimAlpha
                            )
                        }

                        if (isSuggestionsOpen && uiState.query.isNotBlank()) {
                            val suggestions = remember(uiState.query, uiState.searchHistory) {
                                SearchLandingPersonalizer.buildPrefixSuggestions(
                                    rawQuery = uiState.query,
                                    history = uiState.searchHistory
                                )
                            }
                            SearchTypingSuggestionsOverlay(
                                query = uiState.query,
                                suggestions = suggestions,
                                artworkByQuery = uiState.libraryArtworkByQuery,
                                onSubmitCurrent = {
                                    dismissSuggestions()
                                    viewModel.search()
                                },
                                onSelectSuggestion = { selected ->
                                    dismissSuggestions()
                                    viewModel.selectSearchHistory(selected)
                                },
                                onDeleteSuggestion = viewModel::deleteSearchHistory,
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .padding(top = 4.dp)
                                    .zIndex(2f)
                            )
                        }
                    }
                }
            }
        }

        if (playlistPickerItem != null) {
            val item = playlistPickerItem!!
            AddToPlaylistDialog(
                playlists = playlists,
                onPickFavorites = {
                    viewModel.favoriteTrack(item)
                    playlistPickerItem = null
                },
                onPickPlaylist = { playlistId ->
                    viewModel.addToPlaylist(playlistId, item)
                    playlistPickerItem = null
                },
                onCreatePlaylist = { name ->
                    viewModel.createPlaylistAndAdd(name, item)
                    playlistPickerItem = null
                },
                onDismiss = { playlistPickerItem = null }
            )
        }

        if (itemForDataDialog != null) {
            val item = itemForDataDialog!!
            val artistRouteId = com.arclune.ui.library.CatalogCollectionRoute.resolveArtistRouteForDiscoveryItem(item)
            val albumRouteId = com.arclune.ui.library.CatalogCollectionRoute.resolveAlbumRouteForDiscoveryItem(item)
            AlertDialog(
                onDismissRequest = { itemForDataDialog = null },
                containerColor = ArcluneTheme.colors.secondaryBg,
                title = {
                    Text(
                        "Track Details",
                        color = ArcluneTheme.colors.textPrimary,
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                text = {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DiscoveryDetailField("Title", item.title)
                        DiscoveryDetailField(
                            label = "Artist",
                            value = item.artist,
                            onClick = artistRouteId?.let { route ->
                                {
                                    itemForDataDialog = null
                                    onArtistClick(route)
                                }
                            }
                        )
                        DiscoveryDetailField(
                            label = "Album",
                            value = item.album ?: "Unknown Album",
                            onClick = albumRouteId?.let { route ->
                                {
                                    itemForDataDialog = null
                                    onAlbumClick(route)
                                }
                            }
                        )
                        DiscoveryDetailField("Source", resolveDiscoveryItemSourceLabel(item))
                        DiscoveryDetailField("Provider", resolveDiscoveryItemProviderLabel(item))
                        DiscoveryDetailField("Duration", TimeUtils.formatDuration(item.durationMs))
                        if (!item.previewUrl.isNullOrBlank()) {
                            DiscoveryDetailField("Preview URL", item.previewUrl)
                        }
                        if (!item.licenseUrl.isNullOrBlank()) {
                            DiscoveryDetailField("License", item.licenseUrl)
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { itemForDataDialog = null }) {
                        Text("Close", color = ArcluneTheme.colors.accent)
                    }
                }
            )
        }
    }
}

fun resolveDiscoveryItemSourceLabel(item: DiscoveryItem): String = "Online Track"

fun resolveDiscoveryItemProviderLabel(item: DiscoveryItem): String = ProviderFormatter.format(item.provider)

@Composable
private fun DiscoverLandingFeed(
    uiState: DiscoverUiState,
    isSearchFocused: Boolean,
    currentPlayingSongId: String?,
    isPlaying: Boolean,
    listState: LazyListState,
    onRefresh: () -> Unit,
    onSelectCategory: (String) -> Unit,
    onSelectRecentQuery: (String) -> Unit,
    onDeleteRecentQuery: (String) -> Unit,
    onClearRecentHistory: () -> Unit,
    onOpenCuratedPlaylist: (Long) -> Unit,
    onPlayLandingSong: (Song, List<Song>) -> Unit,
    onPlayFeedItem: (DiscoveryItem) -> Unit,
    onSaveFeedItem: (DiscoveryItem) -> Unit,
    onEnqueueFeedItem: (DiscoveryItem) -> Unit,
    onOpenPlaylistPicker: (DiscoveryItem) -> Unit,
    onOpenItemDetails: (DiscoveryItem) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 6.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Recent Searches (genuine Room history only)
        if (uiState.searchHistory.isNotEmpty() || isSearchFocused) {
            item(key = "landing_recent_searches") {
                SearchLandingRecentSection(
                    history = uiState.searchHistory,
                    artworkByQuery = uiState.libraryArtworkByQuery,
                    onSelectQuery = onSelectRecentQuery,
                    onDeleteQuery = onDeleteRecentQuery,
                    onClearAll = onClearRecentHistory
                )
            }
        }

        // 2. Jump Back In (real local recently played)
        if (uiState.landingRecentlyPlayed.isNotEmpty()) {
            item(key = "landing_jump_back_in") {
                SearchJumpBackInSection(
                    songs = uiState.landingRecentlyPlayed,
                    currentPlayingSongId = currentPlayingSongId,
                    isPlaying = isPlaying,
                    onSongClick = { song -> onPlayLandingSong(song, uiState.landingRecentlyPlayed) }
                )
            }
        }

        // 3. Ordinary user playlists (honest "Playlists" label — never labeled curated)
        if (uiState.userPlaylists.isNotEmpty()) {
            item(key = "landing_user_playlists") {
                SearchCuratedCollectionsShelf(
                    collections = uiState.userPlaylists,
                    coversByPlaylistId = uiState.curatedCollectionCovers,
                    onOpenPlaylist = onOpenCuratedPlaylist,
                    sectionTitle = "Playlists",
                    sectionSubtitle = "Your playlists",
                    showCuratedBadge = false
                )
            }
        }

        // 3b. Genuine curated collections only (strictly `isCurated == true` from CuratedPlaylistDataSource)
        val realCurated = uiState.curatedCollections.filter { it.isCurated }
        if (realCurated.isNotEmpty()) {
            item(key = "landing_curated_collections") {
                SearchCuratedCollectionsShelf(
                    collections = realCurated,
                    coversByPlaylistId = uiState.curatedCollectionCovers,
                    onOpenPlaylist = onOpenCuratedPlaylist,
                    sectionTitle = "Featured Collections",
                    sectionSubtitle = "Curated collections from ARCLUNE",
                    showCuratedBadge = true
                )
            }
        }

        // 4. Live source-backed discovery feed (e.g. Audius Trending & Charts)
        uiState.feedSections.forEach { section ->
            item(key = "feed_section_${section.type.name}") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = ArcluneTheme.spacing.medium)
                    ) {
                        Text(
                            text = section.title.uppercase(),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.2.sp
                            ),
                            color = ArcluneTheme.colors.accent
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = section.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = ArcluneTheme.colors.textSecondary
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        section.items.take(6).forEach { item ->
                            key("feed_${section.type.name}_${item.provider}:${item.providerItemId}") {
                                val itemKey = item.identityKey
                                val canonicalPid = ProviderFormatter.canonicalProviderId(item.provider)
                                    .ifBlank { item.provider.lowercase() }
                                val canonicalKey = "$canonicalPid:${item.providerItemId}"
                                val hasFull = uiState.fullPlaybackIds.contains(itemKey) ||
                                    uiState.resolvablePlaybackIds.contains(itemKey)
                                DiscoveryItemRow(
                                    item = item,
                                    isDownloadable = uiState.downloadableIds.contains(itemKey),
                                    isEnqueued = uiState.enqueuedIds.contains(itemKey) || uiState.enqueuedIds.contains(canonicalKey),
                                    download = uiState.downloadsByKey[canonicalKey],
                                    isPreviewing = uiState.previewingId == itemKey,
                                    hasFullPlayback = hasFull,
                                    isSaved = uiState.savedIds.contains(itemKey),
                                    canSave = uiState.saveableIds.contains(itemKey),
                                    onDownloadClick = { onEnqueueFeedItem(item) },
                                    onPreviewClick = { onPlayFeedItem(item) },
                                    onFullPlayClick = { onPlayFeedItem(item) },
                                    onSaveClick = { onSaveFeedItem(item) },
                                    onAddToPlaylistClick = { onOpenPlaylistPicker(item) },
                                    onLongClick = { onOpenItemDetails(item) }
                                )
                            }
                        }
                    }
                }
            }
        }

        // 5. Explore Music (curated static Genres & Moods tiles)
        item(key = "landing_explore_categories") {
            SearchExploreCategoriesSection(onSelectCategory = onSelectCategory)
        }

        // 6. Personal Library shelves (Bookmarks, Suggestions, From Your Playlists)
        if (uiState.landingFavorites.isNotEmpty()) {
            item(key = "landing_favorites") {
                SearchLibraryTrackSection(
                    title = "Bookmarks",
                    subtitle = "Your saved tracks",
                    songs = uiState.landingFavorites,
                    currentPlayingSongId = currentPlayingSongId,
                    isPlaying = isPlaying,
                    onSongClick = { song -> onPlayLandingSong(song, uiState.landingFavorites) }
                )
            }
        }

        if (uiState.landingSuggestedTracks.isNotEmpty()) {
            item(key = "landing_suggested") {
                SearchLibraryTrackSection(
                    title = "From Your Library",
                    subtitle = "Picked from your listening habits",
                    songs = uiState.landingSuggestedTracks,
                    currentPlayingSongId = currentPlayingSongId,
                    isPlaying = isPlaying,
                    onSongClick = { song -> onPlayLandingSong(song, uiState.landingSuggestedTracks) }
                )
            }
        }

        if (uiState.landingPlaylistTracks.isNotEmpty()) {
            item(key = "landing_playlist_tracks") {
                SearchLibraryTrackSection(
                    title = "From Your Playlists",
                    subtitle = "Quick picks from your collections",
                    songs = uiState.landingPlaylistTracks,
                    currentPlayingSongId = currentPlayingSongId,
                    isPlaying = isPlaying,
                    onSongClick = { song -> onPlayLandingSong(song, uiState.landingPlaylistTracks) }
                )
            }
        }

        if (uiState.isFeedLoading && uiState.feedSections.isEmpty()) {
            item(key = "feed_loading") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = ArcluneTheme.spacing.medium, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = ArcluneTheme.colors.accent
                    )
                    Text(
                        text = "Loading live catalog…",
                        style = MaterialTheme.typography.bodySmall,
                        color = ArcluneTheme.colors.textSecondary
                    )
                }
            }
        }

        // 7. Honest offline / empty hint when no dynamic items exist
        if (uiState.feedErrorMessage != null && uiState.feedSections.isEmpty()) {
            item(key = "feed_error_note") {
                SearchLandingEmptyNote(
                    hasError = true,
                    errorMessage = uiState.feedErrorMessage,
                    onRetry = onRefresh
                )
            }
        } else if (!uiState.isFeedLoading && !uiState.hasAnyLandingContent) {
            item(key = "landing_empty_note") {
                SearchLandingEmptyNote(
                    hasError = false,
                    errorMessage = null,
                    onRetry = onRefresh
                )
            }
        }
    }
}

@Composable
internal fun DiscoverResultsContent(
    uiState: DiscoverUiState,
    currentPlayingSongId: String? = null,
    isPlaying: Boolean = false,
    listState: LazyListState = rememberLazyListState(),
    onPlayLocalSong: (Song) -> Unit = {},
    onAlbumClick: (String) -> Unit = {},
    onArtistClick: (String) -> Unit = {},
    onNavigateToPlaylistDetail: ((Long) -> Unit)? = null,
    onSaveItem: (DiscoveryItem) -> Unit = {},
    onPlayFull: (DiscoveryItem) -> Unit = {},
    onTogglePreview: (DiscoveryItem) -> Unit = {},
    onEnqueue: (DiscoveryItem) -> Unit = {},
    onOpenPlaylistPicker: (DiscoveryItem) -> Unit = {},
    onOpenItemDetails: (DiscoveryItem) -> Unit = {},
    onLoadMoreTracks: () -> Unit = {},
    onLoadMoreAlbums: () -> Unit = {},
    onLoadMoreArtists: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val heroItem = uiState.previewingId?.let { previewing ->
        uiState.visibleItems.find { it.identityKey == previewing }
    }

    val isAllTab = uiState.selectedCategory == DiscoverCategoryFilter.ALL
    val effectiveQuery = uiState.submittedQuery.ifBlank { uiState.query }.trim()
    val exactLocalTop = if (isAllTab && heroItem == null) {
        uiState.visibleLocalSongs.firstOrNull {
            effectiveQuery.isNotEmpty() && it.title.equals(effectiveQuery, ignoreCase = true)
        }
    } else null
    val topOnlineItem = if (isAllTab && heroItem == null && exactLocalTop == null) {
        uiState.visibleItems.firstOrNull()
    } else null
    val topLocalFallback = if (isAllTab && heroItem == null && exactLocalTop == null && topOnlineItem == null) {
        uiState.visibleLocalSongs.firstOrNull()
    } else null
    val promotedLocalSong = exactLocalTop ?: topLocalFallback

    val displayLocalSongs = if (promotedLocalSong != null && uiState.visibleLocalSongs.size > 1) {
        uiState.visibleLocalSongs.filterNot { it.id == promotedLocalSong.id }
    } else if (promotedLocalSong != null) {
        emptyList()
    } else {
        uiState.visibleLocalSongs
    }

    val displayOnlineItems = if (topOnlineItem != null && uiState.visibleItems.size > 1) {
        uiState.visibleItems.filterNot { it.identityKey == topOnlineItem.identityKey }
    } else if (topOnlineItem != null) {
        emptyList()
    } else {
        uiState.visibleItems
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 6.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (uiState.isOffline) {
            item(key = "offline_banner") {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = ArcluneTheme.spacing.medium),
                    shape = RoundedCornerShape(12.dp),
                    color = ArcluneTheme.colors.elevatedSurface.copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.WifiOff,
                            contentDescription = null,
                            tint = ArcluneTheme.colors.accent,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Offline mode — showing local library results",
                            style = MaterialTheme.typography.bodySmall,
                            color = ArcluneTheme.colors.textSecondary
                        )
                    }
                }
            }
        }

        if (uiState.partialWarningMessage != null) {
            item(key = "partial_warning_banner") {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = ArcluneTheme.spacing.medium),
                    shape = RoundedCornerShape(12.dp),
                    color = ArcluneTheme.colors.elevatedSurface.copy(alpha = 0.80f),
                    border = BorderStroke(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.45f))
                ) {
                    Text(
                        text = uiState.partialWarningMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = ArcluneTheme.colors.textSecondary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                    )
                }
            }
        }

        // Active preview hero
        if (heroItem != null) {
            val heroKey = heroItem.identityKey
            val heroCanonicalKey = "${ProviderFormatter.canonicalProviderId(heroItem.provider).ifBlank { heroItem.provider.lowercase() }}:${heroItem.providerItemId}"
            val heroFull = (uiState.fullPlaybackIds.contains(heroKey) || uiState.resolvablePlaybackIds.contains(heroKey)) &&
                ProviderFormatter.canonicalProviderId(heroItem.provider) != "itunes"
            item(key = "hero:$heroKey") {
                DiscoverHero(
                    item = heroItem,
                    isSaved = uiState.savedIds.contains(heroKey) || uiState.savedIds.contains(heroItem.providerItemId),
                    canSave = uiState.saveableIds.contains(heroKey),
                    isDownloadable = uiState.downloadableIds.contains(heroKey),
                    isEnqueued = uiState.enqueuedIds.contains(heroKey) || uiState.enqueuedIds.contains(heroCanonicalKey),
                    download = uiState.downloadsByKey[heroCanonicalKey],
                    hasFullPlayback = heroFull,
                    isPreviewing = true,
                    onSaveClick = { onSaveItem(heroItem) },
                    onPlayClick = {
                        if (heroFull) onPlayFull(heroItem) else onTogglePreview(heroItem)
                    },
                    onAddToPlaylistClick = { onOpenPlaylistPicker(heroItem) },
                    onDownloadClick = { onEnqueue(heroItem) }
                )
            }
        } else if (promotedLocalSong != null) {
            item(key = "top_result_local_${promotedLocalSong.id.value}") {
                SearchTopResultLocalCard(
                    song = promotedLocalSong,
                    isPlaying = isPlaying && currentPlayingSongId == promotedLocalSong.id.value,
                    onPlayClick = { onPlayLocalSong(promotedLocalSong) }
                )
            }
        } else if (topOnlineItem != null) {
            val topKey = topOnlineItem.identityKey
            val topFull = (uiState.fullPlaybackIds.contains(topKey) || uiState.resolvablePlaybackIds.contains(topKey)) &&
                ProviderFormatter.canonicalProviderId(topOnlineItem.provider) != "itunes"
            item(key = "top_result_online_$topKey") {
                SearchTopResultDiscoveryCard(
                    item = topOnlineItem,
                    hasFullPlayback = topFull,
                    isPreviewing = uiState.previewingId == topKey,
                    isSaved = uiState.savedIds.contains(topKey) || uiState.savedIds.contains(topOnlineItem.providerItemId),
                    canSave = uiState.saveableIds.contains(topKey),
                    onPlayClick = {
                        if (topFull) onPlayFull(topOnlineItem) else onTogglePreview(topOnlineItem)
                    },
                    onSaveClick = { onSaveItem(topOnlineItem) },
                    onLongClick = { onOpenItemDetails(topOnlineItem) }
                )
            }
        }

        // Songs — Online Catalog
        if (displayOnlineItems.isNotEmpty()) {
            item(key = "header_online_catalog") {
                SectionHeader(title = "ONLINE CATALOG", count = uiState.visibleItems.size)
            }
            items(
                items = displayOnlineItems,
                key = { "${it.provider.lowercase()}:${it.providerItemId}" }
            ) { item ->
                val itemKey = item.identityKey
                val canonicalKey = "${ProviderFormatter.canonicalProviderId(item.provider).ifBlank { item.provider.lowercase() }}:${item.providerItemId}"
                val isItunes = ProviderFormatter.canonicalProviderId(item.provider) == "itunes"
                val hasFull = (uiState.fullPlaybackIds.contains(itemKey) || uiState.resolvablePlaybackIds.contains(itemKey)) && !isItunes
                DiscoveryItemRow(
                    item = item,
                    isDownloadable = uiState.downloadableIds.contains(itemKey),
                    isEnqueued = uiState.enqueuedIds.contains(itemKey) || uiState.enqueuedIds.contains(canonicalKey),
                    download = uiState.downloadsByKey[canonicalKey],
                    isPreviewing = uiState.previewingId == itemKey,
                    hasFullPlayback = hasFull,
                    isSaved = uiState.savedIds.contains(itemKey),
                    canSave = uiState.saveableIds.contains(itemKey),
                    onDownloadClick = { onEnqueue(item) },
                    onPreviewClick = { onTogglePreview(item) },
                    onFullPlayClick = { onPlayFull(item) },
                    onSaveClick = { onSaveItem(item) },
                    onAddToPlaylistClick = { onOpenPlaylistPicker(item) },
                    onLongClick = { onOpenItemDetails(item) }
                )
            }
            if (uiState.hasMoreTracks) {
                item(key = "load_more_tracks") {
                    LoadMoreButton(
                        label = "Load more tracks",
                        loadingLabel = "Loading tracks…",
                        isLoading = uiState.isLoadingMoreTracks,
                        onClick = onLoadMoreTracks
                    )
                }
            }
        }

        // Songs — In Your Library
        if (displayLocalSongs.isNotEmpty()) {
            item(key = "header_local_songs") {
                SectionHeader(title = "IN YOUR LIBRARY", count = uiState.visibleLocalSongs.size)
            }
            items(
                items = displayLocalSongs,
                key = { "local_song_${it.id.value}" }
            ) { song ->
                SongItemRow(
                    song = song,
                    onClick = { onPlayLocalSong(song) },
                    isPlaying = isPlaying && currentPlayingSongId == song.id.value,
                    isDownloaded = song.isDownloaded
                )
            }
        }

        // Artists (local + online, profile-style rows with larger circular portrait)
        val totalArtists = uiState.visibleArtists.size + uiState.visibleRemoteArtists.size
        if (totalArtists > 0) {
            item(key = "header_artists") {
                SectionHeader(title = "ARTISTS", count = totalArtists)
            }
            items(
                items = uiState.visibleArtists,
                key = { "artist_${it.id.value}" }
            ) { artist ->
                val subtitle = buildString {
                    append(if (artist.albumCount == 1) "1 album" else "${artist.albumCount} albums")
                    append(" • ")
                    append(if (artist.songCount == 1) "1 track" else "${artist.songCount} tracks")
                    append(" • Library")
                }
                SearchResultsArtistRow(
                    name = artist.name,
                    subtitle = subtitle,
                    artworkUri = null,
                    navigable = true,
                    onClick = { onArtistClick(artist.id.value) }
                )
            }
            items(
                items = uiState.visibleRemoteArtists,
                key = { "remote_artist_${it.artist.providerId}:${it.artist.providerArtistId}" }
            ) { remote ->
                SearchResultsArtistRow(
                    name = remote.artist.name,
                    subtitle = if (!remote.routeId.isNullOrBlank()) remote.providerLabel else "${remote.providerLabel} • Unavailable",
                    artworkUri = remote.artist.artworkUrl?.let(Uri::parse),
                    navigable = !remote.routeId.isNullOrBlank(),
                    onClick = { remote.routeId?.let(onArtistClick) }
                )
            }
            if (uiState.hasMoreArtists) {
                item(key = "load_more_artists") {
                    LoadMoreButton(
                        label = "Load more artists",
                        loadingLabel = "Loading artists…",
                        isLoading = uiState.isLoadingMoreArtists,
                        onClick = onLoadMoreArtists
                    )
                }
            }
        }

        // Albums — horizontal cover-led shelf on All; structured rows on Albums tab
        val totalAlbums = uiState.visibleAlbums.size + uiState.visibleRemoteAlbums.size
        if (totalAlbums > 0) {
            item(key = "header_albums") {
                SectionHeader(title = "ALBUMS", count = totalAlbums)
            }
            if (isAllTab) {
                item(key = "albums_shelf") {
                    SearchResultsAlbumShelf(
                        localAlbums = uiState.visibleAlbums,
                        remoteAlbums = uiState.visibleRemoteAlbums,
                        onAlbumClick = onAlbumClick
                    )
                }
            } else {
                items(
                    items = uiState.visibleAlbums,
                    key = { "album_${it.id.value}" }
                ) { album ->
                    val countLabel = if (album.songCount == 1) "1 track" else "${album.songCount} tracks"
                    SearchResultsAlbumRow(
                        title = album.title,
                        subtitle = "${album.artist} • $countLabel • Library",
                        artworkUri = album.artworkUri,
                        navigable = true,
                        onClick = { onAlbumClick(album.id.value) }
                    )
                }
                items(
                    items = uiState.visibleRemoteAlbums,
                    key = { "remote_album_${it.album.providerId}:${it.album.providerAlbumId}" }
                ) { remote ->
                    val yearPart = remote.album.year.takeIf { it > 0 }?.let { " • $it" }.orEmpty()
                    val countPart = remote.album.trackCount.takeIf { it > 0 }?.let {
                        if (it == 1) " • 1 track" else " • $it tracks"
                    }.orEmpty()
                    SearchResultsAlbumRow(
                        title = remote.album.title,
                        subtitle = "${remote.album.artist}$yearPart$countPart • ${remote.providerLabel}",
                        artworkUri = remote.album.artworkUrl?.let(Uri::parse),
                        navigable = !remote.routeId.isNullOrBlank(),
                        onClick = { remote.routeId?.let(onAlbumClick) }
                    )
                }
            }
            if (uiState.hasMoreAlbums) {
                item(key = "load_more_albums") {
                    LoadMoreButton(
                        label = "Load more albums",
                        loadingLabel = "Loading albums…",
                        isLoading = uiState.isLoadingMoreAlbums,
                        onClick = onLoadMoreAlbums
                    )
                }
            }
        }

        // Playlists
        if (uiState.visiblePlaylists.isNotEmpty()) {
            item(key = "header_playlists") {
                SectionHeader(title = "PLAYLISTS", count = uiState.visiblePlaylists.size)
            }
            items(
                items = uiState.visiblePlaylists,
                key = { "playlist_${it.id}" }
            ) { playlist ->
                PlaylistItemRow(
                    playlist = playlist,
                    collageArtworks = uiState.curatedCollectionCovers[playlist.id].orEmpty(),
                    onClick = { onNavigateToPlaylistDetail?.invoke(playlist.id) }
                )
            }
        }
    }
}

@Composable
private fun LoadMoreButton(
    label: String,
    loadingLabel: String,
    isLoading: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(ArcluneTheme.cornerRadius.pill),
            color = ArcluneTheme.colors.elevatedSurface.copy(alpha = 0.85f),
            border = BorderStroke(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.55f))
        ) {
            TextButton(
                onClick = onClick,
                enabled = !isLoading,
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp)
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = ArcluneTheme.colors.accent
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(
                    text = if (isLoading) loadingLabel else label,
                    color = ArcluneTheme.colors.accent,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                )
            }
        }
    }
}

@Composable
private fun DiscoveryDetailField(
    label: String,
    value: String,
    onClick: (() -> Unit)? = null
) {
    val rowModifier = if (onClick != null) {
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp)
    } else {
        Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
    }
    Column(modifier = rowModifier) {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = ArcluneTheme.colors.textMuted)
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = if (onClick != null) ArcluneTheme.colors.accent else ArcluneTheme.colors.textPrimary
        )
    }
}

@Composable
private fun SectionHeader(title: String, count: Int) {
    Text(
        text = "$title ($count)",
        style = MaterialTheme.typography.labelMedium.copy(
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.1.sp
        ),
        color = ArcluneTheme.colors.accent,
        modifier = Modifier.padding(horizontal = ArcluneTheme.spacing.medium, vertical = 4.dp)
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DiscoveryItemRow(
    item: DiscoveryItem,
    isDownloadable: Boolean = false,
    isEnqueued: Boolean = false,
    download: Download? = null,
    isPreviewing: Boolean = false,
    hasFullPlayback: Boolean = false,
    isSaved: Boolean = false,
    canSave: Boolean = true,
    onDownloadClick: () -> Unit = {},
    onPreviewClick: () -> Unit = {},
    onFullPlayClick: () -> Unit = {},
    onSaveClick: () -> Unit = {},
    onAddToPlaylistClick: () -> Unit = {},
    onLongClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isItunes = ProviderFormatter.canonicalProviderId(item.provider) == "itunes"
    val effectiveFull = hasFullPlayback && !isItunes
    val hasPlayablePreview = com.arclune.domain.search.SearchPlayabilityFilter.isPlayableHttpUrl(item.previewUrl)
    val isPreviewOnly = !effectiveFull && hasPlayablePreview
    val canTriggerPlay = effectiveFull || isPreviewOnly

    Row(
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(
                enabled = canTriggerPlay,
                onClick = {
                    if (effectiveFull) onFullPlayClick() else if (isPreviewOnly) onPreviewClick()
                },
                onLongClick = onLongClick
            )
            .padding(horizontal = ArcluneTheme.spacing.medium, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        DiscoverArtworkThumbnail(item = item)

        Spacer(modifier = Modifier.width(12.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium
                ),
                color = if (isPreviewing) ArcluneTheme.colors.accent else ArcluneTheme.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = item.artist + if (!item.album.isNullOrBlank()) " • ${item.album}" else "",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                color = ArcluneTheme.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SearchCapabilityBadge(
                    isPreviewing = isPreviewing,
                    hasFullPlayback = effectiveFull,
                    isPreviewOnly = isPreviewOnly
                )
                if (item.durationMs > 0) {
                    Text(
                        text = TimeUtils.formatDuration(item.durationMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = ArcluneTheme.colors.textMuted
                    )
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            if (effectiveFull) {
                IconButton(
                    onClick = onFullPlayClick,
                    modifier = Modifier.sizeIn(minWidth = 40.dp, minHeight = 48.dp).size(40.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PlayArrow,
                        contentDescription = "Play ${item.title}",
                        tint = ArcluneTheme.colors.accent,
                        modifier = Modifier.size(20.dp)
                    )
                }
            } else if (isPreviewOnly) {
                IconButton(
                    onClick = onPreviewClick,
                    modifier = Modifier.sizeIn(minWidth = 40.dp, minHeight = 48.dp).size(40.dp)
                ) {
                    Icon(
                        imageVector = if (isPreviewing) Icons.Outlined.Stop else Icons.Outlined.PlayArrow,
                        contentDescription = if (isPreviewing) "Stop preview of ${item.title}" else "Preview ${item.title}",
                        tint = if (isPreviewing) ArcluneTheme.colors.accent else ArcluneTheme.colors.textSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            if ((isDownloadable || download != null) && !isItunes && !isPreviewOnly) {
                when (download?.status) {
                    DownloadStatus.COMPLETED -> {
                        if (download.isDownloaded) {
                            Box(
                                modifier = Modifier.sizeIn(minWidth = 40.dp, minHeight = 48.dp).size(40.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CheckCircle,
                                    contentDescription = "${item.title} downloaded offline",
                                    tint = ArcluneTheme.colors.accent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        } else {
                            IconButton(
                                onClick = onDownloadClick,
                                modifier = Modifier.sizeIn(minWidth = 40.dp, minHeight = 48.dp).size(40.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CloudDownload,
                                    contentDescription = "Re-download ${item.title}",
                                    tint = ArcluneTheme.colors.accent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                    DownloadStatus.QUEUED -> {
                        Text(
                            text = "Queued",
                            style = MaterialTheme.typography.labelSmall,
                            color = ArcluneTheme.colors.accent,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }
                    DownloadStatus.DOWNLOADING -> {
                        Box(
                            modifier = Modifier.sizeIn(minWidth = 40.dp, minHeight = 48.dp).size(40.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (download.progress >= 0) {
                                Text(
                                    text = "${download.progress}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ArcluneTheme.colors.accent
                                )
                            } else {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = ArcluneTheme.colors.accent
                                )
                            }
                        }
                    }
                    DownloadStatus.PAUSED -> {
                        Text(
                            text = "Paused",
                            style = MaterialTheme.typography.labelSmall,
                            color = ArcluneTheme.colors.textSecondary,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }
                    DownloadStatus.FAILED,
                    DownloadStatus.CANCELLED -> {
                        IconButton(
                            onClick = onDownloadClick,
                            modifier = Modifier.sizeIn(minWidth = 40.dp, minHeight = 48.dp).size(40.dp)
                        ) {
                            Icon(
                                imageVector = if (download.status == DownloadStatus.FAILED) Icons.Outlined.ErrorOutline else Icons.Outlined.CloudDownload,
                                contentDescription = "Retry download ${item.title}",
                                tint = if (download.status == DownloadStatus.FAILED) ArcluneTheme.colors.error else ArcluneTheme.colors.accent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    else -> {
                        if (isEnqueued) {
                            Text(
                                text = "Queued",
                                style = MaterialTheme.typography.labelSmall,
                                color = ArcluneTheme.colors.accent,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                        } else {
                            IconButton(
                                onClick = onDownloadClick,
                                modifier = Modifier.sizeIn(minWidth = 40.dp, minHeight = 48.dp).size(40.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CloudDownload,
                                    contentDescription = "Download ${item.title}",
                                    tint = ArcluneTheme.colors.textSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (canSave) {
                IconButton(
                    onClick = onSaveClick,
                    modifier = Modifier.sizeIn(minWidth = 40.dp, minHeight = 48.dp).size(40.dp)
                ) {
                    Icon(
                        imageVector = if (isSaved) Icons.Outlined.BookmarkAdded else Icons.Outlined.Bookmark,
                        contentDescription = if (isSaved) "Remove ${item.title} from library" else "Save ${item.title} to library",
                        tint = if (isSaved) ArcluneTheme.colors.accent else ArcluneTheme.colors.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = onAddToPlaylistClick,
                    modifier = Modifier.sizeIn(minWidth = 40.dp, minHeight = 48.dp).size(40.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.PlaylistAdd,
                        contentDescription = "Add ${item.title} to playlist",
                        tint = ArcluneTheme.colors.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

/**
 * Shared, provider-neutral animated artwork thumbnail for Discover/Search item rows.
 */
@Composable
fun DiscoverArtworkThumbnail(
    item: DiscoveryItem,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isReduced = ArcluneTheme.isReducedMotion
    val itemIdentityKey = "${item.provider.lowercase()}:${item.providerItemId}"
    var entered by remember(itemIdentityKey) { mutableStateOf(isReduced) }

    LaunchedEffect(itemIdentityKey) {
        if (!isReduced) {
            entered = true
        }
    }

    val alpha by animateFloatAsState(
        targetValue = if (entered || isReduced) 1f else 0f,
        animationSpec = if (isReduced) tween(0) else ArcluneTheme.motion.enter,
        label = "discoverArtworkAlpha"
    )

    val scale by animateFloatAsState(
        targetValue = if (entered || isReduced) 1f else 0.88f,
        animationSpec = if (isReduced) tween(0) else ArcluneTheme.motion.springArtwork,
        label = "discoverArtworkScale"
    )

    val artworkModel: Any? = remember(item.provider.lowercase(), item.providerItemId, item.artworkUrl) {
        val rawUrl = item.artworkUrl?.takeIf { it.isNotBlank() }
        if (rawUrl != null) {
            rawUrl
        } else {
            com.arclune.data.download.DownloadIntegrity.resolveExistingCoverFile(
                coversDir = java.io.File(context.filesDir, "covers"),
                providerId = item.provider,
                providerItemId = item.providerItemId
            )
        }
    }

    val imageKey = "${item.provider.lowercase()}:${item.providerItemId}:${item.artworkUrl.orEmpty()}"

    Box(
        modifier = modifier
            .size(50.dp)
            .graphicsLayer {
                this.alpha = alpha
                scaleX = scale
                scaleY = scale
                shape = RoundedCornerShape(10.dp)
                clip = true
            }
            .background(ArcluneTheme.colors.secondaryBg),
        contentAlignment = Alignment.Center
    ) {
        key(imageKey) {
            if (artworkModel != null) {
                SubcomposeAsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(artworkModel)
                        .memoryCacheKey(imageKey)
                        .diskCacheKey(imageKey)
                        .crossfade(200)
                        .build(),
                    contentDescription = "${item.title} artwork",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    loading = {
                        Icon(
                            imageVector = Icons.Outlined.MusicNote,
                            contentDescription = null,
                            tint = ArcluneTheme.colors.textMuted,
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    error = {
                        Icon(
                            imageVector = Icons.Outlined.MusicNote,
                            contentDescription = null,
                            tint = ArcluneTheme.colors.textMuted,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                )
            } else {
                Icon(
                    imageVector = Icons.Outlined.MusicNote,
                    contentDescription = null,
                    tint = ArcluneTheme.colors.textMuted,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

/**
 * Active preview hero preserving Sketch torn-paper framing and full canonical download/playlist actions.
 */
@Composable
private fun DiscoverHero(
    item: DiscoveryItem,
    isSaved: Boolean,
    canSave: Boolean,
    isDownloadable: Boolean,
    isEnqueued: Boolean,
    download: Download? = null,
    hasFullPlayback: Boolean,
    isPreviewing: Boolean,
    onSaveClick: () -> Unit,
    onPlayClick: () -> Unit,
    onDownloadClick: () -> Unit,
    onAddToPlaylistClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = ArcluneTheme.spacing.medium, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val isSketchHero = ArcluneTheme.config.variant == ArcluneThemeVariant.SKETCH
        Box(
            modifier = Modifier
                .fillMaxWidth(0.58f)
                .aspectRatio(1f)
                .then(
                    if (isSketchHero) Modifier
                    else Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(ArcluneTheme.colors.secondaryBg)
                ),
            contentAlignment = Alignment.Center
        ) {
            val context = LocalContext.current
            val artworkModel: Any? = remember(item.provider.lowercase(), item.providerItemId, item.artworkUrl) {
                val rawUrl = item.artworkUrl?.takeIf { it.isNotBlank() }
                if (rawUrl != null) {
                    rawUrl
                } else {
                    com.arclune.data.download.DownloadIntegrity.resolveExistingCoverFile(
                        coversDir = java.io.File(context.filesDir, "covers"),
                        providerId = item.provider,
                        providerItemId = item.providerItemId
                    )
                }
            }
            val heroImageKey = "${item.provider.lowercase()}:${item.providerItemId}:${item.artworkUrl.orEmpty()}"
            key(heroImageKey) {
                if (artworkModel != null) {
                    if (isSketchHero) {
                        SketchAlbumHeroFrame(modifier = Modifier.fillMaxSize()) {
                            SubcomposeAsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(artworkModel)
                                    .memoryCacheKey(heroImageKey)
                                    .diskCacheKey(heroImageKey)
                                    .crossfade(true)
                                    .build(),
                                contentDescription = "${item.title} artwork",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                                loading = {
                                    Icon(
                                        imageVector = Icons.Outlined.MusicNote,
                                        contentDescription = null,
                                        tint = ArcluneTheme.colors.textMuted,
                                        modifier = Modifier.size(40.dp)
                                    )
                                },
                                error = {
                                    Icon(
                                        imageVector = Icons.Outlined.MusicNote,
                                        contentDescription = null,
                                        tint = ArcluneTheme.colors.textMuted,
                                        modifier = Modifier.size(40.dp)
                                    )
                                }
                            )
                        }
                    } else {
                        SubcomposeAsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(artworkModel)
                                .memoryCacheKey(heroImageKey)
                                .diskCacheKey(heroImageKey)
                                .crossfade(true)
                                .build(),
                            contentDescription = "${item.title} artwork",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                            loading = {
                                Icon(
                                    imageVector = Icons.Outlined.MusicNote,
                                    contentDescription = null,
                                    tint = ArcluneTheme.colors.textMuted,
                                    modifier = Modifier.size(40.dp)
                                )
                            },
                            error = {
                                Icon(
                                    imageVector = Icons.Outlined.MusicNote,
                                    contentDescription = null,
                                    tint = ArcluneTheme.colors.textMuted,
                                    modifier = Modifier.size(40.dp)
                                )
                            }
                        )
                    }
                } else {
                    Icon(
                        imageVector = Icons.Outlined.MusicNote,
                        contentDescription = null,
                        tint = ArcluneTheme.colors.textMuted,
                        modifier = Modifier.size(40.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = item.title,
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold),
            color = ArcluneTheme.colors.textPrimary,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = item.artist,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
            color = ArcluneTheme.colors.textSecondary,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(modifier = Modifier.height(4.dp))
        SearchCapabilityBadge(
            isPreviewing = isPreviewing && !hasFullPlayback,
            hasFullPlayback = hasFullPlayback,
            isPreviewOnly = !hasFullPlayback && item.previewUrl != null
        )

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (canSave) {
                ArcluneIconButton(
                    onClick = onSaveClick,
                    icon = if (isSaved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                    contentDescription = if (isSaved) "Remove bookmark" else "Bookmark",
                    tint = if (isSaved) ArcluneTheme.colors.accent else ArcluneTheme.colors.textPrimary,
                    customButtonSize = 40.dp,
                    customIconSize = 20.dp
                )
            }
            ArcluneIconButton(
                onClick = onPlayClick,
                icon = if (isPreviewing && !hasFullPlayback) Icons.Outlined.Stop else Icons.Outlined.PlayArrow,
                contentDescription = "Play",
                tint = ArcluneTheme.colors.accent,
                customButtonSize = 44.dp,
                customIconSize = 22.dp
            )
            if (isDownloadable || download != null) {
                when (download?.status) {
                    DownloadStatus.COMPLETED -> if (download.isDownloaded) {
                        Text(
                            text = "Offline",
                            style = MaterialTheme.typography.labelSmall,
                            color = ArcluneTheme.colors.accent
                        )
                    } else {
                        ArcluneIconButton(
                            onClick = onDownloadClick,
                            icon = Icons.Outlined.CloudDownload,
                            contentDescription = "Re-download",
                            tint = ArcluneTheme.colors.textPrimary,
                            customButtonSize = 40.dp,
                            customIconSize = 20.dp
                        )
                    }
                    DownloadStatus.DOWNLOADING -> Text(
                        text = if (download.progress >= 0) "${download.progress}%" else "Downloading",
                        style = MaterialTheme.typography.labelSmall,
                        color = ArcluneTheme.colors.accent
                    )
                    DownloadStatus.QUEUED -> Text(
                        text = "Queued",
                        style = MaterialTheme.typography.labelSmall,
                        color = ArcluneTheme.colors.accent
                    )
                    DownloadStatus.PAUSED -> Text(
                        text = "Paused",
                        style = MaterialTheme.typography.labelSmall,
                        color = ArcluneTheme.colors.textSecondary
                    )
                    DownloadStatus.FAILED,
                    DownloadStatus.CANCELLED -> ArcluneIconButton(
                        onClick = onDownloadClick,
                        icon = if (download.status == DownloadStatus.FAILED) Icons.Outlined.ErrorOutline else Icons.Outlined.CloudDownload,
                        contentDescription = "Retry download",
                        tint = if (download.status == DownloadStatus.FAILED) ArcluneTheme.colors.error else ArcluneTheme.colors.textPrimary,
                        customButtonSize = 40.dp,
                        customIconSize = 20.dp
                    )
                    else -> if (isEnqueued) {
                        Text(
                            text = "Queued",
                            style = MaterialTheme.typography.labelSmall,
                            color = ArcluneTheme.colors.accent
                        )
                    } else {
                        ArcluneIconButton(
                            onClick = onDownloadClick,
                            icon = Icons.Outlined.CloudDownload,
                            contentDescription = "Download",
                            tint = ArcluneTheme.colors.textPrimary,
                            customButtonSize = 40.dp,
                            customIconSize = 20.dp
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        CrimsonActionRow(
            onClick = onAddToPlaylistClick,
            icon = Icons.AutoMirrored.Outlined.PlaylistAdd,
            label = "Playlist/Add",
            trailingText = if (isSaved) "Saved" else null
        )

        Spacer(modifier = Modifier.height(8.dp))

        if (isDownloadable || download != null) {
            val isCompletedOffline = download?.status == DownloadStatus.COMPLETED && download.isDownloaded
            val isInProgressOrPaused = download?.status == DownloadStatus.DOWNLOADING ||
                download?.status == DownloadStatus.QUEUED ||
                download?.status == DownloadStatus.PAUSED
            val canTriggerDownload = !isCompletedOffline && !isInProgressOrPaused && !isEnqueued
            val downloadLabel = when (download?.status) {
                DownloadStatus.COMPLETED -> if (download.isDownloaded) "Downloaded" else "Re-download"
                DownloadStatus.DOWNLOADING -> if (download.progress >= 0) "Downloading ${download.progress}%" else "Downloading"
                DownloadStatus.QUEUED -> "Queued"
                DownloadStatus.PAUSED -> "Paused"
                DownloadStatus.FAILED -> "Retry Download"
                DownloadStatus.CANCELLED -> "Cancelled — Retry"
                else -> if (isEnqueued) "Queued" else "Download"
            }
            CrimsonActionRow(
                onClick = { if (canTriggerDownload) onDownloadClick() },
                icon = when (download?.status) {
                    DownloadStatus.COMPLETED -> if (download.isDownloaded) Icons.Outlined.CheckCircle else Icons.Outlined.CloudDownload
                    DownloadStatus.FAILED -> Icons.Outlined.ErrorOutline
                    else -> Icons.Outlined.CloudDownload
                },
                label = downloadLabel,
                trailingText = when (download?.status) {
                    DownloadStatus.COMPLETED -> if (download.isDownloaded) "Offline" else null
                    DownloadStatus.FAILED -> "Failed"
                    DownloadStatus.CANCELLED -> "Retry"
                    DownloadStatus.PAUSED -> "Paused"
                    DownloadStatus.QUEUED -> "Queued"
                    else -> if (isEnqueued) "Queued" else null
                }
            )
        }
    }
}

@Composable
internal fun RecentSearchesSection(
    history: List<String>,
    isSearchFocused: Boolean,
    onSelectQuery: (String) -> Unit,
    onDeleteQuery: (String) -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = ArcluneTheme.spacing.medium, vertical = ArcluneTheme.spacing.extraSmall)
    ) {
        if (history.isEmpty()) {
            if (isSearchFocused) {
                Text(
                    text = "No recent searches yet",
                    style = MaterialTheme.typography.bodySmall,
                    color = ArcluneTheme.colors.textMuted,
                    modifier = Modifier.padding(vertical = ArcluneTheme.spacing.extraSmall)
                )
            }
            return
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Recent Searches",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = ArcluneTheme.colors.textSecondary
            )
            Text(
                text = "Clear",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = ArcluneTheme.colors.accent,
                modifier = Modifier
                    .clickable(onClick = onClearAll)
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            )
        }

        history.take(6).forEachIndexed { index, query ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { onSelectQuery(query) }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.History,
                    contentDescription = null,
                    tint = ArcluneTheme.colors.textMuted,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = query,
                    style = MaterialTheme.typography.bodyMedium,
                    color = ArcluneTheme.colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = { onDeleteQuery(query) },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Remove $query from search history",
                        tint = ArcluneTheme.colors.textMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            if (index < history.take(6).lastIndex) {
                HorizontalDivider(
                    color = ArcluneTheme.colors.border.copy(alpha = 0.35f),
                    thickness = 0.5.dp
                )
            }
        }
    }
}

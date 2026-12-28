package com.arclune.ui.search

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.WifiOff
import com.arclune.ui.components.PlaybackResolutionBanner
import com.arclune.ui.components.SongListSkeleton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arclune.domain.catalog.toCatalogTrack
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.Download
import com.arclune.domain.model.DownloadStatus
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.provider.ProviderFormatter
import com.arclune.ui.components.AddToPlaylistDialog
import com.arclune.ui.components.ArcluneArtwork
import com.arclune.ui.components.ArcluneChip
import com.arclune.ui.components.ArcluneIconButton
import com.arclune.ui.components.EmptyState
import com.arclune.ui.components.PlaylistItemRow
import com.arclune.ui.components.SongContextMenuDialog
import com.arclune.ui.components.SongDataDialog
import com.arclune.ui.components.SongItemRow
import com.arclune.ui.theme.ArcluneTheme

@Composable
fun SearchScreen(
    viewModel: SearchViewModel,
    currentPlayingSongId: String?,
    isPlaying: Boolean,
    onNavigateBack: () -> Unit = {},
    onNavigateToPlaylist: ((Long) -> Unit)? = null,
    onAlbumClick: (String) -> Unit = {},
    onArtistClick: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val favoriteSongIds by viewModel.favoriteSongIds.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val songDownloads by viewModel.songDownloads.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current

    var contextMenuSong by remember { mutableStateOf<Song?>(null) }
    var songForPlaylistPicker by remember { mutableStateOf<Song?>(null) }
    var songForDataDialog by remember { mutableStateOf<Song?>(null) }
    var isSearchFieldFocused by remember { mutableStateOf(false) }
    var isHistoryOverlayOpen by remember { mutableStateOf(false) }
    val selectedCategory = uiState.selectedCategory

    val dismissHistoryOverlay: () -> Unit = {
        isHistoryOverlayOpen = false
        focusManager.clearFocus()
    }

    val scrollDismissConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y != 0f && (isHistoryOverlayOpen || isSearchFieldFocused)) {
                    isHistoryOverlayOpen = false
                    focusManager.clearFocus()
                }
                return Offset.Zero
            }
        }
    }

    val quickQueries = remember {
        listOf(
            "Rock",
            "Lo-Fi",
            "Electronic",
            "Jazz",
            "Classical",
            "Acoustic",
            "Ambient"
        )
    }

    val matchingPlaylists = remember(playlists, uiState.query) {
        if (uiState.query.isBlank()) emptyList()
        else playlists.filter { it.name.contains(uiState.query, ignoreCase = true) }
    }

    // P6-010: Predictive back handling — dismiss overlay first, then query before navigating away
    BackHandler(enabled = isHistoryOverlayOpen || uiState.query.isNotEmpty()) {
        if (isHistoryOverlayOpen) {
            dismissHistoryOverlay()
        } else {
            isHistoryOverlayOpen = false
            focusManager.clearFocus()
            viewModel.clearQuery()
        }
    }

    val adaptiveLayout = ArcluneTheme.adaptiveLayout
    val contentModifier = Modifier
        .fillMaxWidth()
        .let { if (adaptiveLayout.contentMaxWidth != Dp.Unspecified) it.widthIn(max = adaptiveLayout.contentMaxWidth) else it }

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .imePadding()
            .then(contentModifier)
    ) {
        // Top Search Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ArcluneIconButton(
                onClick = onNavigateBack,
                icon = Icons.AutoMirrored.Outlined.ArrowBack,
                contentDescription = "Back",
                customButtonSize = 48.dp,
                customIconSize = 22.dp
            )
            Spacer(modifier = Modifier.width(8.dp))
            OutlinedTextField(
                value = uiState.query,
                onValueChange = { newValue ->
                    viewModel.updateQuery(newValue)
                    isHistoryOverlayOpen = isSearchFieldFocused && newValue.isNotBlank()
                },
                placeholder = {
                    Text(
                        text = "Search title, artist, album, playlist…",
                        color = ArcluneTheme.colors.textMuted,
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = null,
                        tint = ArcluneTheme.colors.textSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                },
                trailingIcon = {
                    if (uiState.query.isNotEmpty()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    isHistoryOverlayOpen = false
                                    viewModel.submitSearch()
                                    focusManager.clearFocus()
                                },
                                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Search,
                                    contentDescription = "Submit search",
                                    tint = ArcluneTheme.colors.accent,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            IconButton(
                                onClick = {
                                    isHistoryOverlayOpen = false
                                    viewModel.clearQuery()
                                    focusManager.clearFocus()
                                },
                                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = "Clear search",
                                    tint = ArcluneTheme.colors.textSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    isHistoryOverlayOpen = false
                    viewModel.submitSearch()
                    focusManager.clearFocus()
                }),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = ArcluneTheme.colors.cardSurface,
                    unfocusedContainerColor = ArcluneTheme.colors.cardSurface,
                    focusedBorderColor = ArcluneTheme.colors.accent,
                    unfocusedBorderColor = ArcluneTheme.colors.border.copy(alpha = 0.5f),
                    focusedTextColor = ArcluneTheme.colors.textPrimary,
                    unfocusedTextColor = ArcluneTheme.colors.textPrimary,
                    cursorColor = ArcluneTheme.colors.accent
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp)
                    .onFocusChanged { focusState ->
                        val gainedFocus = focusState.isFocused && !isSearchFieldFocused
                        isSearchFieldFocused = focusState.isFocused
                        if (gainedFocus) {
                            isHistoryOverlayOpen = true
                        } else if (!focusState.isFocused) {
                            isHistoryOverlayOpen = false
                        }
                    }
            )
        }

        val resolutionState by viewModel.playbackResolutionState.collectAsStateWithLifecycle()
        PlaybackResolutionBanner(
            state = resolutionState,
            onPlayFullSong = viewModel::playResolvedFullSong,
            onRetry = viewModel::retryFullSongResolution,
            onDismiss = viewModel::dismissResolutionBanner
        )

        if (!uiState.downloadErrorMessage.isNullOrBlank()) {
            SearchStatusBanner(
                message = uiState.downloadErrorMessage!!,
                actionLabel = "Dismiss",
                onRetry = viewModel::clearDownloadError,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .nestedScroll(scrollDismissConnection)
        ) {
            val isSearchRefreshing = if (uiState.query.isBlank()) {
                uiState.landingState.isLoading && uiState.landingState.hasLoaded
            } else {
                uiState.isSearching || uiState.isSearchingOnline
            }
            com.arclune.ui.components.ArclunePullToRefreshBox(
                isRefreshing = isSearchRefreshing,
                onRefresh = {
                    if (uiState.query.isBlank()) viewModel.refreshLanding() else viewModel.retrySearch()
                },
                modifier = Modifier.fillMaxSize()
            ) {
                SearchScreenResultsPane(
                    uiState = uiState,
                    matchingPlaylists = matchingPlaylists,
                    quickQueries = quickQueries,
                    currentPlayingSongId = currentPlayingSongId,
                    isPlaying = isPlaying,
                    horizontalPadding = adaptiveLayout.horizontalPadding,
                    onSelectCategory = viewModel::selectCategory,
                    onSelectQuickQuery = { query ->
                        dismissHistoryOverlay()
                        viewModel.selectRecentQuery(query)
                    },
                    onRetry = viewModel::retrySearch,
                    onPlaySong = viewModel::playSong,
                    onLongClickSong = { contextMenuSong = it },
                    onPlayDiscoveryItem = viewModel::playDiscoveryItem,
                    onDownloadDiscoveryItem = viewModel::downloadDiscoveryItem,
                    onPlaylistClick = { onNavigateToPlaylist?.invoke(it) },
                    onAlbumClick = onAlbumClick,
                    onArtistClick = onArtistClick,
                    onPlayLandingSong = viewModel::playLandingSong,
                    onSelectRecentQuery = { query ->
                        dismissHistoryOverlay()
                        viewModel.selectRecentQuery(query)
                    },
                    onClearSearchHistory = viewModel::clearSearchHistory,
                    onRetryLanding = viewModel::refreshLanding,
                    songDownloads = songDownloads,
                    modifier = Modifier.fillMaxSize()
                )
            }
            com.arclune.ui.components.TopEdgeFadeScrim(
                modifier = Modifier.align(Alignment.TopCenter),
                height = 16.dp
            )

            if (isHistoryOverlayOpen) {
                val overlayItems = if (uiState.query.isBlank()) {
                    uiState.searchHistory.take(8)
                } else {
                    uiState.prefixSuggestions
                }
                val showOverlay = if (uiState.query.isBlank()) {
                    true
                } else {
                    overlayItems.isNotEmpty()
                }
                if (showOverlay) {
                    SearchHistoryOverlayPanel(
                        items = overlayItems,
                        isSuggestionMode = uiState.query.isNotBlank(),
                        onSelectQuery = { selected ->
                            dismissHistoryOverlay()
                            viewModel.selectRecentQuery(selected)
                        },
                        onDeleteQuery = viewModel::deleteSearchHistoryEntry,
                        onClearAll = viewModel::clearSearchHistory,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 2.dp)
                            .zIndex(2f)
                    )
                }
            }
        }
    }

    // Context dialogs
    if (contextMenuSong != null) {
        val song = contextMenuSong!!
        SongContextMenuDialog(
            song = song,
            isFavorite = favoriteSongIds.contains(song.id),
            onDismiss = { contextMenuSong = null },
            onPlay = { viewModel.playSong(song) },
            onToggleFavorite = { viewModel.toggleFavorite(song.id) },
            onViewData = { songForDataDialog = song; contextMenuSong = null },
            onAddToPlaylist = { songForPlaylistPicker = song; contextMenuSong = null },
            downloadMenuState = viewModel.downloadMenuState(song),
            onDownloadClick = { viewModel.downloadSong(song) }
        )
    }

    if (songForPlaylistPicker != null) {
        val song = songForPlaylistPicker!!
        AddToPlaylistDialog(
            playlists = playlists,
            onPickFavorites = {
                viewModel.toggleFavorite(song.id)
                songForPlaylistPicker = null
            },
            onPickPlaylist = { playlistId ->
                viewModel.addSongToPlaylist(playlistId, song.id)
                songForPlaylistPicker = null
            },
            onCreatePlaylist = { name ->
                viewModel.createPlaylistAndAddSong(name, song.id)
                songForPlaylistPicker = null
            },
            onDismiss = { songForPlaylistPicker = null }
        )
    }

    if (songForDataDialog != null) {
        SongDataDialog(
            song = songForDataDialog!!,
            onDismiss = { songForDataDialog = null }
        )
    }
}

@Composable
internal fun SearchScreenResultsPane(
    uiState: SearchUiState,
    matchingPlaylists: List<Playlist>,
    quickQueries: List<String>,
    currentPlayingSongId: String?,
    isPlaying: Boolean,
    horizontalPadding: Dp,
    onSelectCategory: (SearchCategory) -> Unit,
    onSelectQuickQuery: (String) -> Unit,
    onRetry: () -> Unit,
    onPlaySong: (Song) -> Unit,
    onLongClickSong: (Song) -> Unit,
    onPlayDiscoveryItem: (DiscoveryItem) -> Unit,
    onDownloadDiscoveryItem: (DiscoveryItem) -> Unit,
    onPlaylistClick: (Long) -> Unit,
    onAlbumClick: (String) -> Unit,
    onArtistClick: (String) -> Unit,
    onPlayLandingSong: (Song, List<Song>) -> Unit = { song, _ -> onPlaySong(song) },
    onSelectRecentQuery: (String) -> Unit = onSelectQuickQuery,
    onClearSearchHistory: () -> Unit = {},
    onRetryLanding: () -> Unit = onRetry,
    songDownloads: List<Download> = emptyList(),
    modifier: Modifier = Modifier
) {
    val selectedCategory = uiState.selectedCategory
    Column(modifier = modifier) {
        // Filter chips row (shown when user has an active query)
        if (uiState.query.isNotBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SearchCategory.entries.forEach { category ->
                    ArcluneChip(
                        text = category.title,
                        selected = selectedCategory == category,
                        onClick = { onSelectCategory(category) }
                    )
                }
            }
        }

        val hasTracks = uiState.results.isNotEmpty() || uiState.onlineResults.isNotEmpty()
        val hasAlbums = uiState.localAlbums.isNotEmpty() || uiState.onlineAlbums.isNotEmpty()
        val hasArtists = uiState.localArtists.isNotEmpty() || uiState.onlineArtists.isNotEmpty()
        val hasAnyAllResults = hasTracks || hasAlbums || hasArtists || matchingPlaylists.isNotEmpty()

        val activeCategoryLoading = when (selectedCategory) {
            SearchCategory.ALL -> uiState.isSearching || (
                !hasAnyAllResults && (uiState.isSearchingOnline || uiState.isSearchingAlbums || uiState.isSearchingArtists)
            )
            SearchCategory.SONGS -> uiState.isSearching || (!hasTracks && uiState.isSearchingOnline)
            SearchCategory.ALBUMS -> uiState.isSearching || (!hasAlbums && uiState.isSearchingAlbums)
            SearchCategory.ARTISTS -> uiState.isSearching || (!hasArtists && uiState.isSearchingArtists)
            SearchCategory.PLAYLISTS -> false
        }

        // Main content area
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = horizontalPadding)
        ) {
            when {
                uiState.query.isBlank() -> {
                    SearchLandingContent(
                        landingState = uiState.landingState,
                        quickQueries = quickQueries,
                        currentPlayingSongId = currentPlayingSongId,
                        isPlaying = isPlaying,
                        onSelectQuickQuery = onSelectQuickQuery,
                        onSelectRecentQuery = onSelectRecentQuery,
                        onClearSearchHistory = onClearSearchHistory,
                        onPlayLandingSong = onPlayLandingSong,
                        onLongClickSong = onLongClickSong,
                        onRetryLanding = onRetryLanding
                    )
                }

                activeCategoryLoading -> {
                    SongListSkeleton(
                        count = 6,
                        modifier = Modifier.padding(top = 12.dp)
                    )
                }

                selectedCategory == SearchCategory.PLAYLISTS && matchingPlaylists.isEmpty() -> {
                    EmptyState(
                        icon = Icons.Outlined.SearchOff,
                        title = "No playlists found",
                        description = "No playlists matched \"${uiState.query}\"."
                    )
                }

                selectedCategory == SearchCategory.ARTISTS && !hasArtists -> {
                    val err = uiState.artistErrorMessage
                    if (err != null) {
                        EmptyState(
                            icon = Icons.Outlined.WifiOff,
                            title = "Unable to load artists",
                            description = err,
                            actionLabel = "Retry",
                            onAction = onRetry
                        )
                    } else {
                        EmptyState(
                            icon = Icons.Outlined.SearchOff,
                            title = "No artists found",
                            description = "No artists matched \"${uiState.query}\"."
                        )
                    }
                }

                selectedCategory == SearchCategory.ALBUMS && !hasAlbums -> {
                    val err = uiState.albumErrorMessage
                    if (err != null) {
                        EmptyState(
                            icon = Icons.Outlined.WifiOff,
                            title = "Unable to load albums",
                            description = err,
                            actionLabel = "Retry",
                            onAction = onRetry
                        )
                    } else {
                        EmptyState(
                            icon = Icons.Outlined.SearchOff,
                            title = "No albums found",
                            description = "No albums matched \"${uiState.query}\"."
                        )
                    }
                }

                selectedCategory == SearchCategory.SONGS && !hasTracks -> {
                    val err = uiState.trackErrorMessage
                    if (err != null) {
                        EmptyState(
                            icon = Icons.Outlined.WifiOff,
                            title = "Unable to load tracks",
                            description = err,
                            actionLabel = "Retry",
                            onAction = onRetry
                        )
                    } else {
                        EmptyState(
                            icon = Icons.Outlined.SearchOff,
                            title = "No tracks found",
                            description = "No tracks matched \"${uiState.query}\"."
                        )
                    }
                }

                selectedCategory == SearchCategory.ALL && !hasAnyAllResults -> {
                    val err = uiState.trackErrorMessage ?: uiState.albumErrorMessage ?: uiState.artistErrorMessage
                    if (err != null) {
                        EmptyState(
                            icon = Icons.Outlined.WifiOff,
                            title = "Search unavailable",
                            description = err,
                            actionLabel = "Retry",
                            onAction = onRetry
                        )
                    } else {
                        EmptyState(
                            icon = Icons.Outlined.SearchOff,
                            title = "No results found",
                            description = "No music matched \"${uiState.query}\"."
                        )
                    }
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = ArcluneTheme.spacing.large, top = 8.dp)
                    ) {
                        val partialMessage = when (selectedCategory) {
                            SearchCategory.ALL -> uiState.partialWarningMessage
                            SearchCategory.SONGS -> uiState.trackErrorMessage
                            SearchCategory.ALBUMS -> uiState.albumErrorMessage
                            SearchCategory.ARTISTS -> uiState.artistErrorMessage
                            SearchCategory.PLAYLISTS -> null
                        }
                        if (!partialMessage.isNullOrBlank()) {
                            item(key = "search_partial_warning") {
                                SearchStatusBanner(
                                    message = partialMessage,
                                    onRetry = onRetry,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                                )
                            }
                        }

                        // Artists section (ALL or ARTISTS)
                        if ((selectedCategory == SearchCategory.ALL || selectedCategory == SearchCategory.ARTISTS) &&
                            (hasArtists || uiState.isSearchingArtists)
                        ) {
                            val totalArtistCount = uiState.localArtists.size + uiState.onlineArtists.size
                            item(key = "section_artists_header") {
                                Text(
                                    text = "Artists ($totalArtistCount)",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = ArcluneTheme.colors.textPrimary,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                )
                            }
                            if (uiState.isSearchingArtists && !hasArtists) {
                                item(key = "artists_skeleton") {
                                    SongListSkeleton(count = 2, modifier = Modifier.padding(horizontal = 16.dp))
                                }
                            }
                            items(items = uiState.localArtists, key = { "loc_art_${it.id.value}" }) { artist ->
                                SearchArtistRow(
                                    name = artist.name,
                                    subtitle = buildString {
                                        append(if (artist.albumCount == 1) "1 album" else "${artist.albumCount} albums")
                                        append(" • ")
                                        append(if (artist.songCount == 1) "1 track" else "${artist.songCount} tracks")
                                    },
                                    sourceLabel = "On Device",
                                    artworkUrl = null,
                                    navigable = true,
                                    onClick = { onArtistClick(artist.id.value) }
                                )
                            }
                            items(
                                items = uiState.onlineArtists,
                                key = { "rem_art_${it.artist.providerId}_${it.artist.providerArtistId}" }
                            ) { item ->
                                val routeId = item.routeId
                                SearchArtistRow(
                                    name = item.artist.name,
                                    subtitle = if (routeId != null) "Artist" else "Detail unavailable",
                                    sourceLabel = item.providerLabel,
                                    artworkUrl = item.artist.artworkUrl,
                                    navigable = routeId != null,
                                    onClick = { if (routeId != null) onArtistClick(routeId) }
                                )
                            }
                        }

                        // Albums section (ALL or ALBUMS)
                        if ((selectedCategory == SearchCategory.ALL || selectedCategory == SearchCategory.ALBUMS) &&
                            (hasAlbums || uiState.isSearchingAlbums)
                        ) {
                            val totalAlbumCount = uiState.localAlbums.size + uiState.onlineAlbums.size
                            item(key = "section_albums_header") {
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "Albums ($totalAlbumCount)",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = ArcluneTheme.colors.textPrimary,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                )
                            }
                            if (uiState.isSearchingAlbums && !hasAlbums) {
                                item(key = "albums_skeleton") {
                                    SongListSkeleton(count = 2, modifier = Modifier.padding(horizontal = 16.dp))
                                }
                            }
                            items(items = uiState.localAlbums, key = { "loc_alb_${it.id.value}" }) { album ->
                                val trackLabel = if (album.songCount == 1) "1 track" else "${album.songCount} tracks"
                                SearchAlbumRow(
                                    title = album.title,
                                    subtitle = "${album.artist} • $trackLabel",
                                    sourceLabel = "On Device",
                                    artworkUrl = album.artworkUri?.toString(),
                                    navigable = true,
                                    onClick = { onAlbumClick(album.id.value) }
                                )
                            }
                            items(
                                items = uiState.onlineAlbums,
                                key = { "rem_alb_${it.album.providerId}_${it.album.providerAlbumId}" }
                            ) { item ->
                                val routeId = item.routeId
                                val yearPart = item.album.year.takeIf { it > 0 }?.let { " • $it" }.orEmpty()
                                val countPart = item.album.trackCount.takeIf { it > 0 }?.let {
                                    if (it == 1) " • 1 track" else " • $it tracks"
                                }.orEmpty()
                                SearchAlbumRow(
                                    title = item.album.title,
                                    subtitle = "${item.album.artist}$yearPart$countPart",
                                    sourceLabel = item.providerLabel,
                                    artworkUrl = item.album.artworkUrl,
                                    navigable = routeId != null,
                                    onClick = { if (routeId != null) onAlbumClick(routeId) }
                                )
                            }
                        }

                        // Playlists section if category is ALL or PLAYLISTS
                        if ((selectedCategory == SearchCategory.ALL || selectedCategory == SearchCategory.PLAYLISTS) && matchingPlaylists.isNotEmpty()) {
                            item(key = "section_playlists_header") {
                                Text(
                                    text = "Playlists (${matchingPlaylists.size})",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = ArcluneTheme.colors.textPrimary,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                )
                            }
                            items(items = matchingPlaylists, key = { "pl_${it.id}" }) { playlist ->
                                PlaylistItemRow(
                                    playlist = playlist,
                                    onClick = { onPlaylistClick(playlist.id) }
                                )
                            }
                        }

                        // Local Tracks section ("On This Device")
                        if ((selectedCategory == SearchCategory.ALL || selectedCategory == SearchCategory.SONGS) &&
                            uiState.results.isNotEmpty()
                        ) {
                            item(key = "section_local_songs_header") {
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "On This Device (${uiState.results.size})",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = ArcluneTheme.colors.textPrimary,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                )
                            }

                            items(
                                items = uiState.results,
                                key = { it.id.value }
                            ) { song ->
                                SongItemRow(
                                    song = song,
                                    onClick = { onPlaySong(song) },
                                    onLongClick = { onLongClickSong(song) },
                                    isPlaying = isPlaying && currentPlayingSongId == song.id.value,
                                    isDownloaded = song.isDownloaded
                                )
                            }
                        }

                        // Online Tracks section
                        if (selectedCategory == SearchCategory.ALL || selectedCategory == SearchCategory.SONGS) {
                            if (uiState.onlineResults.isNotEmpty() || uiState.isSearchingOnline) {
                                item(key = "section_online_header") {
                                    Spacer(modifier = Modifier.height(14.dp))
                                    Text(
                                        text = "Online Tracks (${uiState.onlineResults.size})",
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = ArcluneTheme.colors.textPrimary,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                    )
                                }

                                if (uiState.isSearchingOnline && uiState.onlineResults.isEmpty()) {
                                    item(key = "online_skeleton") {
                                        SongListSkeleton(count = 3, modifier = Modifier.padding(horizontal = 16.dp))
                                    }
                                }

                                items(
                                    items = uiState.onlineResults,
                                    key = { "online_${it.provider}_${it.providerItemId}" }
                                ) { item ->
                                    val matchingDownload = remember(songDownloads, item.provider, item.providerItemId) {
                                        songDownloads.firstOrNull { dl ->
                                            ProviderFormatter.isSameProvider(dl.provider, item.provider) &&
                                                dl.providerItemId == item.providerItemId
                                        }
                                    }
                                    OnlineSearchResultRow(
                                        item = item,
                                        download = matchingDownload,
                                        onClick = { onPlayDiscoveryItem(item) },
                                        onDownloadClick = { onDownloadDiscoveryItem(item) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OnlineSearchResultRow(
    item: DiscoveryItem,
    download: Download? = null,
    onClick: () -> Unit,
    onDownloadClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ArcluneArtwork(
            artworkUri = item.artworkUrl?.let { android.net.Uri.parse(it) },
            contentDescription = null,
            modifier = Modifier.size(48.dp)
        )

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = ArcluneTheme.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = item.artist + if (!item.album.isNullOrBlank()) " • ${item.album}" else "",
                style = MaterialTheme.typography.bodyMedium,
                color = ArcluneTheme.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(top = 2.dp)
            ) {
                // Provider source badge
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(ArcluneTheme.colors.accent.copy(alpha = 0.15f))
                        .border(1.dp, ArcluneTheme.colors.accent.copy(alpha = 0.35f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 6.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = ProviderFormatter.format(item.provider),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = ArcluneTheme.colors.accent
                    )
                }
                if (ProviderFormatter.canonicalProviderId(item.provider) == "itunes" && !item.previewUrl.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(ArcluneTheme.colors.elevatedSurface)
                            .border(1.dp, ArcluneTheme.colors.border, RoundedCornerShape(4.dp))
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = "Preview",
                            style = MaterialTheme.typography.labelSmall,
                            color = ArcluneTheme.colors.textSecondary
                        )
                    }
                }
                if (item.durationMs > 0) {
                    Text(
                        text = "• ${com.arclune.core.util.TimeUtils.formatDuration(item.durationMs)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = ArcluneTheme.colors.textMuted
                    )
                }
            }
        }

        val downloadSupported = remember(item) { item.toCatalogTrack().downloadSupported }
        if (downloadSupported || download != null) {
            when (download?.status) {
                DownloadStatus.COMPLETED -> {
                    if (download.isDownloaded) {
                        Box(
                            modifier = Modifier.size(48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CheckCircle,
                                contentDescription = "${item.title} downloaded offline",
                                tint = ArcluneTheme.colors.accent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    } else {
                        IconButton(
                            onClick = onDownloadClick,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Download,
                                contentDescription = "Re-download ${item.title}",
                                tint = ArcluneTheme.colors.textMuted,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
                DownloadStatus.QUEUED -> {
                    Box(
                        modifier = Modifier.size(48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = ArcluneTheme.colors.textMuted
                        )
                    }
                }
                DownloadStatus.DOWNLOADING -> {
                    Box(
                        modifier = Modifier.size(48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (download.progress in 0..100) {
                            CircularProgressIndicator(
                                progress = { download.progress / 100f },
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = ArcluneTheme.colors.accent
                            )
                        } else {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = ArcluneTheme.colors.accent
                            )
                        }
                    }
                }
                DownloadStatus.PAUSED -> {
                    Box(
                        modifier = Modifier.size(48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Paused",
                            style = MaterialTheme.typography.labelSmall,
                            color = ArcluneTheme.colors.textSecondary
                        )
                    }
                }
                DownloadStatus.FAILED,
                DownloadStatus.CANCELLED -> {
                    IconButton(
                        onClick = onDownloadClick,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = if (download.status == DownloadStatus.FAILED) Icons.Outlined.ErrorOutline else Icons.Outlined.Download,
                            contentDescription = "Retry download for ${item.title}",
                            tint = if (download.status == DownloadStatus.FAILED) ArcluneTheme.colors.error else ArcluneTheme.colors.accent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                null -> {
                    IconButton(
                        onClick = onDownloadClick,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Download,
                            contentDescription = "Download ${item.title}",
                            tint = ArcluneTheme.colors.textMuted,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchArtistRow(
    name: String,
    subtitle: String,
    sourceLabel: String,
    artworkUrl: String?,
    navigable: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val rowMod = if (navigable) {
        modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    } else {
        modifier.fillMaxWidth()
    }
    Row(
        modifier = rowMod.padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!artworkUrl.isNullOrBlank()) {
            ArcluneArtwork(
                artworkUri = android.net.Uri.parse(artworkUrl),
                contentDescription = null,
                shape = CircleShape,
                modifier = Modifier.size(48.dp)
            )
        } else {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(ArcluneTheme.colors.cardSurface)
                    .border(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.5f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Person,
                    contentDescription = null,
                    tint = ArcluneTheme.colors.accent,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = name,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = ArcluneTheme.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = ArcluneTheme.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            SearchSourceBadge(label = sourceLabel, modifier = Modifier.padding(top = 2.dp))
        }

        if (navigable) {
            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = "Open artist $name",
                tint = ArcluneTheme.colors.textMuted,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun SearchAlbumRow(
    title: String,
    subtitle: String,
    sourceLabel: String,
    artworkUrl: String?,
    navigable: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val rowMod = if (navigable) {
        modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    } else {
        modifier.fillMaxWidth()
    }
    Row(
        modifier = rowMod.padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!artworkUrl.isNullOrBlank()) {
            ArcluneArtwork(
                artworkUri = android.net.Uri.parse(artworkUrl),
                contentDescription = null,
                modifier = Modifier.size(48.dp)
            )
        } else {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(ArcluneTheme.colors.cardSurface)
                    .border(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.5f), RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Album,
                    contentDescription = null,
                    tint = ArcluneTheme.colors.accent,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = ArcluneTheme.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = ArcluneTheme.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            SearchSourceBadge(label = sourceLabel, modifier = Modifier.padding(top = 2.dp))
        }

        if (navigable) {
            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = "Open album $title",
                tint = ArcluneTheme.colors.textMuted,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun SearchSourceBadge(
    label: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(ArcluneTheme.colors.accent.copy(alpha = 0.15f))
            .border(1.dp, ArcluneTheme.colors.accent.copy(alpha = 0.35f), RoundedCornerShape(4.dp))
            .padding(horizontal = 6.dp, vertical = 1.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = ArcluneTheme.colors.accent
        )
    }
}

@Composable
private fun SearchStatusBanner(
    message: String,
    onRetry: () -> Unit,
    actionLabel: String = "Retry",
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(ArcluneTheme.colors.cardSurface, shape)
            .border(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.5f), shape)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = ArcluneTheme.colors.textSecondary,
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = actionLabel,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = ArcluneTheme.colors.accent,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable(onClick = onRetry)
                .padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun SearchLandingContent(
    landingState: SearchLandingState,
    quickQueries: List<String>,
    currentPlayingSongId: String?,
    isPlaying: Boolean,
    onSelectQuickQuery: (String) -> Unit,
    onSelectRecentQuery: (String) -> Unit,
    onClearSearchHistory: () -> Unit,
    onPlayLandingSong: (Song, List<Song>) -> Unit,
    onLongClickSong: (Song) -> Unit,
    onRetryLanding: () -> Unit
) {
    when {
        landingState.isLoading && !landingState.hasContent -> {
            SongListSkeleton(
                count = 6,
                modifier = Modifier.padding(top = 12.dp)
            )
        }

        landingState.errorMessage != null && !landingState.hasContent -> {
            EmptyState(
                icon = Icons.Outlined.WifiOff,
                title = "Unable to load suggestions",
                description = landingState.errorMessage,
                actionLabel = "Retry",
                onAction = onRetryLanding
            )
        }

        !landingState.hasContent -> {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (quickQueries.isNotEmpty()) {
                    QuickSearchChipsBlock(
                        quickQueries = quickQueries,
                        onSelectQuickQuery = onSelectQuickQuery
                    )
                }

                Spacer(modifier = Modifier.weight(1f))

                EmptyState(
                    icon = Icons.Outlined.Search,
                    title = "Search your music",
                    description = "Find tracks by song title, artist, album, or playlist."
                )

                Spacer(modifier = Modifier.weight(1f))
            }
        }

        else -> {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 8.dp, bottom = ArcluneTheme.spacing.large)
            ) {
                if (!landingState.errorMessage.isNullOrBlank()) {
                    item(key = "landing_error_banner") {
                        SearchStatusBanner(
                            message = landingState.errorMessage,
                            onRetry = onRetryLanding,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                        )
                    }
                }

                // Ordered, deduplicated, personalized music sections (empty sections hidden)
                landingState.sections.forEach { section ->
                    item(key = "landing_section_header_${section.id}") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 6.dp)
                        ) {
                            Text(
                                text = section.title,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = ArcluneTheme.colors.textPrimary
                            )
                            Text(
                                text = section.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = ArcluneTheme.colors.textSecondary
                            )
                        }
                    }
                    items(
                        items = section.songs,
                        key = { "landing_${section.id}_${it.id.value}" }
                    ) { song ->
                        SongItemRow(
                            song = song,
                            onClick = { onPlayLandingSong(song, section.songs) },
                            onLongClick = { onLongClickSong(song) },
                            isPlaying = isPlaying && currentPlayingSongId == song.id.value,
                            isDownloaded = song.isDownloaded
                        )
                    }
                }

                // Compact Quick Search starting points
                if (quickQueries.isNotEmpty()) {
                    item(key = "landing_quick_search") {
                        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp)) {
                            QuickSearchChipsBlock(
                                quickQueries = quickQueries,
                                onSelectQuickQuery = onSelectQuickQuery
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SearchHistoryOverlayPanel(
    items: List<String>,
    isSuggestionMode: Boolean,
    onSelectQuery: (String) -> Unit,
    onDeleteQuery: (String) -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dedupedItems = remember(items) {
        items.map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = ArcluneTheme.colors.cardSurface,
        shadowElevation = 8.dp,
        border = androidx.compose.foundation.BorderStroke(
            width = 1.dp,
            color = ArcluneTheme.colors.border.copy(alpha = 0.6f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            if (dedupedItems.isEmpty()) {
                Text(
                    text = "No recent searches yet",
                    style = MaterialTheme.typography.bodySmall,
                    color = ArcluneTheme.colors.textMuted,
                    modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp)
                )
                return@Column
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isSuggestionMode) "Suggestions" else "Recent Searches",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = ArcluneTheme.colors.textSecondary
                )
                if (!isSuggestionMode) {
                    Text(
                        text = "Clear History",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = ArcluneTheme.colors.accent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClick = onClearAll)
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            dedupedItems.forEachIndexed { index, entry ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onSelectQuery(entry) }
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = if (isSuggestionMode) Icons.Outlined.Search else Icons.Outlined.History,
                        contentDescription = null,
                        tint = ArcluneTheme.colors.textMuted,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = entry,
                        style = MaterialTheme.typography.bodyMedium,
                        color = ArcluneTheme.colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { onDeleteQuery(entry) },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Remove $entry from search history",
                            tint = ArcluneTheme.colors.textMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                if (index < dedupedItems.lastIndex) {
                    HorizontalDivider(
                        color = ArcluneTheme.colors.border.copy(alpha = 0.35f),
                        thickness = 0.5.dp
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickSearchChipsBlock(
    quickQueries: List<String>,
    onSelectQuickQuery: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column {
            Text(
                text = "Quick Search",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = ArcluneTheme.colors.textPrimary
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "Jump straight to a mood or genre",
                style = MaterialTheme.typography.bodySmall,
                color = ArcluneTheme.colors.textSecondary
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            quickQueries.forEach { tag ->
                ArcluneChip(
                    text = tag,
                    selected = false,
                    onClick = { onSelectQuickQuery(tag) }
                )
            }
        }
    }
}

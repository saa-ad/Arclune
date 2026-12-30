package com.arclune.ui.library

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arclune.data.sources.LocalMusicSource
import com.arclune.domain.model.Album
import com.arclune.domain.model.Artist
import com.arclune.domain.model.DownloadStatus
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.ui.components.ARTWORK_CAROUSEL_SIZE_PX
import com.arclune.ui.components.ARTWORK_THUMBNAIL_SIZE_PX
import com.arclune.ui.components.AddToPlaylistDialog
import com.arclune.ui.components.ArcluneArtwork
import com.arclune.ui.components.ArcluneCrossfadeIcon
import com.arclune.ui.components.ArcluneEmptyState
import com.arclune.ui.components.ArcluneHaptics
import com.arclune.ui.components.ArcluneIconButton
import com.arclune.ui.components.ArtworkVariant
import com.arclune.ui.components.CrimsonActionRow
import com.arclune.ui.components.CrimsonDeletePlaylistDialog
import com.arclune.ui.components.CrimsonDialogShell
import com.arclune.ui.components.CrimsonHairline
import com.arclune.ui.components.CrimsonRenamePlaylistDialog
import com.arclune.ui.components.PlaylistContextMenuDialog
import com.arclune.ui.components.PlaylistCoverArt
import com.arclune.ui.components.SongContextMenuDialog
import com.arclune.ui.navigation.collectionSharedArtwork
import com.arclune.ui.components.SongDataDialog
import com.arclune.ui.components.SongItemRow
import com.arclune.ui.components.SongListSkeleton
import com.arclune.ui.components.arcluneDesktopHover
import com.arclune.ui.components.arcluneMaskReveal
import com.arclune.ui.components.arclunePress
import com.arclune.ui.theme.ArcluneTheme
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    currentPlayingSongId: String?,
    isPlaying: Boolean,
    onNavigateToSearch: () -> Unit = {},
    onNavigateToFavorites: () -> Unit = {},
    onNavigateToPlaylists: () -> Unit = {},
    onNavigateToPlaylistDetail: (Long) -> Unit = {},
    onNavigateToAlbumDetail: (String) -> Unit = {},
    onNavigateToArtistDetail: (String) -> Unit = {},
    onNavigateToDownloads: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val favoriteSongIds by viewModel.favoriteSongIds.collectAsStateWithLifecycle()
    val bookmarkCounts by viewModel.bookmarkCounts.collectAsStateWithLifecycle()
    val livePlaylists by viewModel.playlists.collectAsStateWithLifecycle()
    val playlistCovers by viewModel.playlistCovers.collectAsStateWithLifecycle()
    val songDownloads by viewModel.songDownloads.collectAsStateWithLifecycle()

    var contextMenuSong by remember { mutableStateOf<Song?>(null) }
    var songForPlaylistPicker by remember { mutableStateOf<Song?>(null) }
    var songForDataDialog by remember { mutableStateOf<Song?>(null) }
    var songToDeleteConfirm by remember { mutableStateOf<Song?>(null) }
    var contextMenuPlaylist by remember { mutableStateOf<Playlist?>(null) }
    var renameTargetPlaylist by remember { mutableStateOf<Playlist?>(null) }
    var renamePlaylistText by remember { mutableStateOf("") }
    var deleteTargetPlaylist by remember { mutableStateOf<Playlist?>(null) }
    var coverPickerTargetPlaylistId by remember { mutableStateOf<Long?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        viewModel.onPermissionResult(isGranted)
    }

    val playlistCoverPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val targetId = coverPickerTargetPlaylistId
        coverPickerTargetPlaylistId = null
        if (uri != null && targetId != null) {
            viewModel.setPlaylistCover(targetId, uri)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.checkPermissionAndLoad()
    }

    val isReducedMotion = ArcluneTheme.isReducedMotion
    val libraryListState = rememberLazyListState()
    val loadedPlaylists = (uiState.contentState as? LibraryContentState.Loaded)?.playlists
    val displayPlaylists = remember(loadedPlaylists, livePlaylists) {
        val raw = if (!loadedPlaylists.isNullOrEmpty()) loadedPlaylists else livePlaylists
        LibraryViewModel.prioritizeUserPlaylists(raw)
    }
    var showRefreshingIndicator by remember { mutableStateOf(false) }
    LaunchedEffect(uiState.isRefreshing) {
        if (uiState.isRefreshing) {
            delay(200L)
            showRefreshingIndicator = true
        } else {
            showRefreshingIndicator = false
        }
    }
    val activeDownloadCount = remember(songDownloads) {
        songDownloads.count {
            it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED
        }
    }
    val totalDownloadRecords = remember(songDownloads) { songDownloads.size }

    val headerSummary = when (val content = uiState.contentState) {
        is LibraryContentState.Loaded -> {
            val totalTracks = content.songs.size
            val offlineCount = uiState.downloadedCount
            val trackLabel = if (totalTracks == 1) "1 track" else "$totalTracks tracks"
            if (offlineCount > 0) "$trackLabel • $offlineCount offline" else trackLabel
        }
        else -> null
    }

    val adaptiveLayout = ArcluneTheme.adaptiveLayout
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val effectiveMaxWidth = remember(adaptiveLayout.contentMaxWidth, screenWidthDp) {
        when {
            adaptiveLayout.contentMaxWidth != Dp.Unspecified -> adaptiveLayout.contentMaxWidth
            screenWidthDp >= 840 -> 720.dp
            screenWidthDp >= 600 -> 560.dp
            else -> Dp.Unspecified
        }
    }
    val albumGridColumns = remember(screenWidthDp, adaptiveLayout.isLandscape) {
        when {
            adaptiveLayout.isLandscape && screenWidthDp >= 840 -> 4
            screenWidthDp >= 600 -> 3
            else -> 2
        }
    }

    val loadedState = uiState.contentState as? LibraryContentState.Loaded
    val loadedSongs = loadedState?.songs.orEmpty()
    val artistArtworks = remember(loadedSongs) {
        buildMap<String, Uri> {
            for (song in loadedSongs) {
                val art = song.artworkUri ?: continue
                val artistKey = LocalMusicSource.canonicalArtistId(song.artist).value
                putIfAbsent(artistKey, art)
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            containerColor = Color.Transparent
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.TopCenter
            ) {
                Column(
                    modifier = Modifier
                        .let {
                            if (effectiveMaxWidth != Dp.Unspecified) {
                                it.widthIn(max = effectiveMaxWidth)
                            } else {
                                it
                            }
                        }
                        .fillMaxWidth()
                        .fillMaxSize()
                ) {
                AnimatedVisibility(
                    visible = showRefreshingIndicator && uiState.contentState is LibraryContentState.Loaded,
                    enter = if (isReducedMotion) {
                        EnterTransition.None
                    } else {
                        expandVertically(tween(180, easing = EaseOutCubic)) +
                            fadeIn(tween(180, easing = EaseOutCubic))
                    },
                    exit = if (isReducedMotion) {
                        ExitTransition.None
                    } else {
                        shrinkVertically(tween(140, easing = EaseOutCubic)) +
                            fadeOut(tween(140, easing = EaseOutCubic))
                    }
                ) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp),
                        color = ArcluneTheme.colors.accent,
                        trackColor = ArcluneTheme.colors.border.copy(alpha = 0.25f)
                    )
                }

                when (val state = uiState.contentState) {
                    is LibraryContentState.Loading -> {
                        Column(modifier = Modifier.fillMaxSize()) {
                            LibraryHeader(
                                summary = headerSummary,
                                isRefreshing = showRefreshingIndicator,
                                onSearchClick = onNavigateToSearch,
                                onRefreshClick = viewModel::refresh
                            )
                            QuickCollectionsHub(
                                favoriteCount = favoriteSongIds.size,
                                playlists = displayPlaylists,
                                playlistCovers = playlistCovers,
                                onFavoritesClick = onNavigateToFavorites,
                                onPlaylistsClick = onNavigateToPlaylists,
                                onPlaylistDetailClick = onNavigateToPlaylistDetail,
                                onPlaylistLongClick = { contextMenuPlaylist = it }
                            )
                            SongListSkeleton(
                                count = 6,
                                modifier = Modifier.padding(top = 8.dp)
                            )
                        }
                    }

                    is LibraryContentState.PermissionRequired -> {
                        LibraryNonLoadedWithHub(
                            headerSummary = headerSummary,
                            isRefreshing = showRefreshingIndicator,
                            onSearchClick = onNavigateToSearch,
                            onRefreshClick = viewModel::refresh,
                            favoriteCount = bookmarkCounts.all,
                            playlists = displayPlaylists,
                            playlistCovers = playlistCovers,
                            onFavoritesClick = onNavigateToFavorites,
                            onPlaylistsClick = onNavigateToPlaylists,
                            onPlaylistDetailClick = onNavigateToPlaylistDetail,
                            onPlaylistLongClick = { contextMenuPlaylist = it }
                        ) {
                            ArcluneEmptyState(
                                icon = Icons.Outlined.Folder,
                                title = "Audio Permission Required",
                                description = "ARCLUNE is an offline music player. Permission to read audio on your device is needed to build your local library.",
                                actionLabel = "Grant Access",
                                onAction = {
                                    val permission = viewModel.permissionManager.getRequiredAudioPermission()
                                    permissionLauncher.launch(permission)
                                }
                            )
                        }
                    }

                    is LibraryContentState.PermissionDenied -> {
                        LibraryNonLoadedWithHub(
                            headerSummary = headerSummary,
                            isRefreshing = showRefreshingIndicator,
                            onSearchClick = onNavigateToSearch,
                            onRefreshClick = viewModel::refresh,
                            favoriteCount = bookmarkCounts.all,
                            playlists = displayPlaylists,
                            playlistCovers = playlistCovers,
                            onFavoritesClick = onNavigateToFavorites,
                            onPlaylistsClick = onNavigateToPlaylists,
                            onPlaylistDetailClick = onNavigateToPlaylistDetail,
                            onPlaylistLongClick = { contextMenuPlaylist = it }
                        ) {
                            ArcluneEmptyState(
                                icon = Icons.Outlined.Lock,
                                title = "Permission Denied",
                                description = "Storage access was denied. ARCLUNE requires audio permission to display your local songs.",
                                actionLabel = "Try Again",
                                onAction = {
                                    val permission = viewModel.permissionManager.getRequiredAudioPermission()
                                    permissionLauncher.launch(permission)
                                }
                            )
                        }
                    }

                    is LibraryContentState.Empty -> {
                        LibraryNonLoadedWithHub(
                            headerSummary = headerSummary,
                            isRefreshing = showRefreshingIndicator,
                            onSearchClick = onNavigateToSearch,
                            onRefreshClick = viewModel::refresh,
                            favoriteCount = bookmarkCounts.all,
                            playlists = displayPlaylists,
                            playlistCovers = playlistCovers,
                            onFavoritesClick = onNavigateToFavorites,
                            onPlaylistsClick = onNavigateToPlaylists,
                            onPlaylistDetailClick = onNavigateToPlaylistDetail,
                            onPlaylistLongClick = { contextMenuPlaylist = it }
                        ) {
                            ArcluneEmptyState(
                                icon = Icons.Outlined.MusicNote,
                                title = "No music found on device",
                                description = "Add audio files to your device storage or download tracks from Discover to view them here.",
                                actionLabel = "Scan Again",
                                onAction = viewModel::refresh
                            )
                        }
                    }

                    is LibraryContentState.Error -> {
                        LibraryNonLoadedWithHub(
                            headerSummary = headerSummary,
                            isRefreshing = showRefreshingIndicator,
                            onSearchClick = onNavigateToSearch,
                            onRefreshClick = viewModel::refresh,
                            favoriteCount = bookmarkCounts.all,
                            playlists = displayPlaylists,
                            playlistCovers = playlistCovers,
                            onFavoritesClick = onNavigateToFavorites,
                            onPlaylistsClick = onNavigateToPlaylists,
                            onPlaylistDetailClick = onNavigateToPlaylistDetail,
                            onPlaylistLongClick = { contextMenuPlaylist = it }
                        ) {
                            ArcluneEmptyState(
                                icon = Icons.Outlined.MusicNote,
                                title = "Unable to load library",
                                description = state.message,
                                actionLabel = "Retry",
                                onAction = viewModel::refresh
                            )
                        }
                    }

                    is LibraryContentState.Loaded -> {
                        val downloadedSongs = remember(state.songs) {
                            LibraryViewModel.filterDownloadedSongs(state.songs)
                        }
                        val albumRows = remember(state.albums, albumGridColumns) {
                            state.albums.chunked(albumGridColumns)
                        }
                        val uniqueSongs = remember(state.songs) {
                            state.songs.distinctBy { it.id.value }
                        }
                        val uniqueDownloadedSongs = remember(downloadedSongs) {
                            downloadedSongs.distinctBy { it.id.value }
                        }

                        LazyColumn(
                            state = libraryListState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = ArcluneTheme.spacing.large)
                        ) {
                            item(key = "library_header") {
                                LibraryHeader(
                                    summary = headerSummary,
                                    isRefreshing = showRefreshingIndicator,
                                    onSearchClick = onNavigateToSearch,
                                    onRefreshClick = viewModel::refresh
                                )
                            }

                            item(key = "quick_collections_hub") {
                                QuickCollectionsHub(
                                    favoriteCount = bookmarkCounts.all,
                                    playlists = displayPlaylists,
                                    playlistCovers = playlistCovers,
                                    onFavoritesClick = onNavigateToFavorites,
                                    onPlaylistsClick = onNavigateToPlaylists,
                                    onPlaylistDetailClick = onNavigateToPlaylistDetail,
                                    onPlaylistLongClick = { contextMenuPlaylist = it }
                                )
                            }

                            item(key = "collection_filter_rail") {
                                CollectionFilterRail(
                                    selectedTab = uiState.selectedTab,
                                    songsCount = state.songs.size,
                                    albumsCount = state.albums.size,
                                    artistsCount = state.artists.size,
                                    downloadsCount = downloadedSongs.size,
                                    onSelectTab = viewModel::selectTab
                                )
                            }

                            when (uiState.selectedTab) {
                                LibraryTab.SONGS -> {
                                    if (state.songs.isEmpty()) {
                                        item(key = "songs_empty_state") {
                                            ArcluneEmptyState(
                                                icon = Icons.Outlined.MusicNote,
                                                title = "No music found on device",
                                                description = "Add audio files to your device storage to view and manage them in ARCLUNE.",
                                                actionLabel = "Scan Again",
                                                onAction = viewModel::refresh
                                            )
                                        }
                                    } else {
                                        item(key = "songs_sort_bar") {
                                            LibrarySortHeaderBar(
                                                trackCount = state.songs.size,
                                                sortOption = uiState.sortOption,
                                                onSelectSort = viewModel::setSortOption
                                            )
                                        }
                                        items(
                                            items = uniqueSongs,
                                            key = { it.id.value }
                                        ) { song ->
                                            val isCurrent = currentPlayingSongId == song.id.value
                                            SongItemRow(
                                                song = song,
                                                onClick = { viewModel.playSong(song) },
                                                onLongClick = { contextMenuSong = song },
                                                onMoreClick = { contextMenuSong = song },
                                                isSelected = isCurrent,
                                                isPlaying = isPlaying && isCurrent,
                                                isDownloaded = song.isDownloaded,
                                                modifier = Modifier
                                                    .arcluneDesktopHover(hoverScale = 1.01f)
                                                    .animateItem(
                                                        fadeInSpec = if (isReducedMotion) null else tween(180, easing = EaseOutCubic),
                                                        placementSpec = if (isReducedMotion) null else tween(200, easing = EaseOutCubic),
                                                        fadeOutSpec = if (isReducedMotion) null else tween(140, easing = EaseOutCubic)
                                                    )
                                            )
                                        }
                                    }
                                }

                                LibraryTab.ALBUMS -> {
                                    if (state.albums.isEmpty()) {
                                        item(key = "albums_empty_state") {
                                            ArcluneEmptyState(
                                                icon = Icons.Outlined.MusicNote,
                                                title = "No albums found",
                                                description = "Album metadata will be grouped from your tracks automatically."
                                            )
                                        }
                                    } else {
                                        item(key = "albums_count_header") {
                                            CollectionCountHeader(
                                                count = state.albums.size,
                                                singular = "album",
                                                plural = "albums"
                                            )
                                        }
                                        items(
                                            items = albumRows,
                                            key = { row -> "album_row_${row.first().id.value}" }
                                        ) { rowAlbums ->
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .animateItem(
                                                        fadeInSpec = if (isReducedMotion) null else tween(180, easing = EaseOutCubic),
                                                        placementSpec = if (isReducedMotion) null else tween(200, easing = EaseOutCubic),
                                                        fadeOutSpec = if (isReducedMotion) null else tween(140, easing = EaseOutCubic)
                                                    )
                                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                                            ) {
                                                rowAlbums.forEach { album ->
                                                    LibraryAlbumCard(
                                                        album = album,
                                                        onClick = { onNavigateToAlbumDetail(album.id.value) },
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                }
                                                repeat(albumGridColumns - rowAlbums.size) {
                                                    Spacer(modifier = Modifier.weight(1f))
                                                }
                                            }
                                        }
                                    }
                                }

                                LibraryTab.ARTISTS -> {
                                    if (state.artists.isEmpty()) {
                                        item(key = "artists_empty_state") {
                                            ArcluneEmptyState(
                                                icon = Icons.Outlined.MusicNote,
                                                title = "No artists found",
                                                description = "Artist metadata will be organized from your tracks automatically."
                                            )
                                        }
                                    } else {
                                        item(key = "artists_count_header") {
                                            CollectionCountHeader(
                                                count = state.artists.size,
                                                singular = "artist",
                                                plural = "artists"
                                            )
                                        }
                                        items(
                                            items = state.artists,
                                            key = { it.id.value }
                                        ) { artist ->
                                            LibraryArtistRow(
                                                artist = artist,
                                                artworkUri = artistArtworks[artist.id.value],
                                                onClick = { onNavigateToArtistDetail(artist.id.value) },
                                                modifier = Modifier.animateItem(
                                                    fadeInSpec = if (isReducedMotion) null else tween(180, easing = EaseOutCubic),
                                                    placementSpec = if (isReducedMotion) null else tween(200, easing = EaseOutCubic),
                                                    fadeOutSpec = if (isReducedMotion) null else tween(140, easing = EaseOutCubic)
                                                )
                                            )
                                        }
                                    }
                                }

                                LibraryTab.DOWNLOADS -> {
                                    item(key = "downloads_manager_bridge") {
                                        DownloadsManagerBridge(
                                            activeDownloadCount = activeDownloadCount,
                                            totalDownloadRecords = totalDownloadRecords,
                                            onOpenDownloads = onNavigateToDownloads
                                        )
                                    }
                                    if (downloadedSongs.isEmpty()) {
                                        item(key = "downloads_empty_state") {
                                            ArcluneEmptyState(
                                                icon = Icons.Outlined.CloudDownload,
                                                title = "No offline downloads yet",
                                                description = "Downloaded catalog tracks appear here for offline playback."
                                            )
                                        }
                                    } else {
                                        item(key = "downloads_sort_bar") {
                                            LibrarySortHeaderBar(
                                                trackCount = downloadedSongs.size,
                                                sortOption = uiState.sortOption,
                                                onSelectSort = viewModel::setSortOption
                                            )
                                        }
                                        items(
                                            items = uniqueDownloadedSongs,
                                            key = { "dl_${it.id.value}" }
                                        ) { song ->
                                            val isCurrent = currentPlayingSongId == song.id.value
                                            SongItemRow(
                                                song = song,
                                                onClick = { viewModel.playDownloadedSong(song) },
                                                onLongClick = { contextMenuSong = song },
                                                onMoreClick = { contextMenuSong = song },
                                                isSelected = isCurrent,
                                                isPlaying = isPlaying && isCurrent,
                                                isDownloaded = true,
                                                modifier = Modifier
                                                    .arcluneDesktopHover(hoverScale = 1.01f)
                                                    .animateItem(
                                                        fadeInSpec = if (isReducedMotion) null else tween(180, easing = EaseOutCubic),
                                                        placementSpec = if (isReducedMotion) null else tween(200, easing = EaseOutCubic),
                                                        fadeOutSpec = if (isReducedMotion) null else tween(140, easing = EaseOutCubic)
                                                    )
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
        }

        // Shared Crimson Song Context Menu
        contextMenuSong?.let { song ->
            val observedEquivFav by remember(song.id.value) {
                viewModel.observeIsFavorite(song.id)
            }.collectAsStateWithLifecycle(initialValue = false)
            val isFav = observedEquivFav || song.matchesFavoriteIds(favoriteSongIds)
            val isDownloaded = song.source == SongSource.ARCLUNE_DOWNLOAD || song.id.value.startsWith("download_")
            val isLocalFile = isDownloaded || song.source == SongSource.DEVICE || song.uri.scheme == "file"

            SongContextMenuDialog(
                song = song,
                isFavorite = isFav,
                downloadMenuState = viewModel.downloadMenuState(song),
                onDismiss = { contextMenuSong = null },
                onPlay = { viewModel.playSong(song) },
                onToggleFavorite = { viewModel.toggleFavorite(song.id) },
                onAddToPlaylist = {
                    songForPlaylistPicker = song
                    contextMenuSong = null
                },
                onDownloadClick = { viewModel.downloadSong(song) },
                onDelete = if (isLocalFile) {
                    {
                        songToDeleteConfirm = song
                        contextMenuSong = null
                    }
                } else null,
                onViewData = {
                    songForDataDialog = song
                    contextMenuSong = null
                }
            )
        }

        // Add to Playlist Picker Dialog
        if (songForPlaylistPicker != null) {
            val song = songForPlaylistPicker!!
            AddToPlaylistDialog(
                playlists = displayPlaylists,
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

        // Poka-yoke Delete Confirmation Dialog (Shared Crimson Shell)
        songToDeleteConfirm?.let { song ->
            CrimsonDialogShell(
                onDismissRequest = { songToDeleteConfirm = null },
                title = "Delete Song"
            ) { dismiss ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    Text(
                        text = "Are you sure you want to delete \"${song.title}\"? The physical audio file and its metadata will be permanently deleted from your device.",
                        color = ArcluneTheme.colors.textSecondary,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(role = Role.Button) { dismiss() }
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Cancel",
                                style = MaterialTheme.typography.labelLarge,
                                color = ArcluneTheme.colors.textMuted
                            )
                        }
                        Box(
                            modifier = Modifier
                                .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(role = Role.Button) {
                                    viewModel.deleteLocalSong(song)
                                    dismiss()
                                }
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Delete",
                                style = MaterialTheme.typography.labelLarge,
                                color = ArcluneTheme.colors.error,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
        }

        // View Data Dialog
        if (songForDataDialog != null) {
            SongDataDialog(
                song = songForDataDialog!!,
                onDismiss = { songForDataDialog = null }
            )
        }

        // Playlist Context Menu & Shared Management Dialogs
        contextMenuPlaylist?.let { menuPlaylist ->
            val isPlaylistBookmarked by remember(menuPlaylist.id) {
                viewModel.observeIsPlaylistBookmarked(menuPlaylist.id)
            }.collectAsStateWithLifecycle(initialValue = false)
            PlaylistContextMenuDialog(
                playlist = menuPlaylist,
                onDismiss = { contextMenuPlaylist = null },
                onOpen = { onNavigateToPlaylistDetail(menuPlaylist.id) },
                onRename = {
                    renameTargetPlaylist = menuPlaylist
                    renamePlaylistText = menuPlaylist.name
                },
                onDelete = { deleteTargetPlaylist = menuPlaylist },
                onChangeCover = {
                    coverPickerTargetPlaylistId = menuPlaylist.id
                    playlistCoverPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                isBookmarked = isPlaylistBookmarked,
                onToggleBookmark = { viewModel.toggleBookmarkPlaylist(menuPlaylist) }
            )
        }

        deleteTargetPlaylist?.let { pendingDelete ->
            CrimsonDeletePlaylistDialog(
                playlistName = pendingDelete.name,
                onConfirm = { viewModel.deletePlaylist(pendingDelete.id) },
                onDismiss = { deleteTargetPlaylist = null }
            )
        }

        renameTargetPlaylist?.let { pendingRename ->
            CrimsonRenamePlaylistDialog(
                currentName = displayPlaylists.find { it.id == pendingRename.id }?.name
                    ?: pendingRename.name,
                name = renamePlaylistText,
                onNameChange = { renamePlaylistText = it },
                onConfirm = { viewModel.renamePlaylist(pendingRename.id, renamePlaylistText) },
                onDismiss = { renameTargetPlaylist = null }
            )
        }

        // Subtle pulse confirmation pill for completed Library actions
        LibraryFeedbackBanner(
            feedback = uiState.feedbackMessage,
            onDismiss = viewModel::dismissFeedback,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp, vertical = 14.dp)
        )
    }
}

@Composable
private fun LibraryFeedbackBanner(
    feedback: LibraryFeedbackMessage?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isReducedMotion = ArcluneTheme.isReducedMotion
    val pulseScale = remember { Animatable(1f) }
    LaunchedEffect(feedback?.id, isReducedMotion) {
        if (feedback != null && !isReducedMotion) {
            pulseScale.snapTo(0.88f)
            pulseScale.animateTo(1.12f, tween(130, easing = EaseOutCubic))
            pulseScale.animateTo(1.0f, tween(150, easing = EaseOutCubic))
        } else {
            pulseScale.snapTo(1f)
        }
    }

    AnimatedVisibility(
        visible = feedback != null,
        modifier = modifier,
        enter = if (isReducedMotion) {
            EnterTransition.None
        } else {
            fadeIn(tween(180, easing = EaseOutCubic)) +
                scaleIn(initialScale = 0.96f, animationSpec = tween(180, easing = EaseOutCubic)) +
                slideInVertically(tween(200, easing = EaseOutCubic)) { it / 3 }
        },
        exit = if (isReducedMotion) {
            ExitTransition.None
        } else {
            fadeOut(tween(140, easing = EaseOutCubic)) +
                scaleOut(targetScale = 0.97f, animationSpec = tween(140, easing = EaseOutCubic)) +
                slideOutVertically(tween(140, easing = EaseOutCubic)) { it / 3 }
        }
    ) {
        if (feedback != null) {
            val borderTint = if (feedback.isError) {
                ArcluneTheme.colors.error.copy(alpha = 0.5f)
            } else {
                ArcluneTheme.colors.accent.copy(alpha = 0.45f)
            }
            val iconTint = if (feedback.isError) ArcluneTheme.colors.error else ArcluneTheme.colors.accent
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = ArcluneTheme.colors.elevatedSurface.copy(alpha = 0.96f),
                tonalElevation = 0.dp,
                shadowElevation = 6.dp,
                border = androidx.compose.foundation.BorderStroke(1.dp, borderTint),
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite }
            ) {
                Row(
                    modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = if (feedback.isError) Icons.Outlined.ErrorOutline else Icons.Outlined.CheckCircle,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier
                            .size(18.dp)
                            .graphicsLayer {
                                scaleX = pulseScale.value
                                scaleY = pulseScale.value
                            }
                    )
                    Text(
                        text = feedback.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = ArcluneTheme.colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Box(
                        modifier = Modifier
                            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            .clip(CircleShape)
                            .clickable(
                                role = Role.Button,
                                onClickLabel = "Dismiss notification",
                                onClick = onDismiss
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Dismiss notification",
                            tint = ArcluneTheme.colors.textMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryHeader(
    summary: String?,
    isRefreshing: Boolean,
    onSearchClick: () -> Unit,
    onRefreshClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Library",
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontSize = 28.sp,
                    letterSpacing = (-0.4).sp,
                    fontWeight = FontWeight.Bold
                ),
                color = ArcluneTheme.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!summary.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = summary,
                    style = MaterialTheme.typography.labelMedium,
                    color = ArcluneTheme.colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        ArcluneIconButton(
            onClick = onSearchClick,
            icon = Icons.Outlined.Search,
            contentDescription = "Search Library",
            customButtonSize = 48.dp,
            customIconSize = 22.dp
        )
        Spacer(modifier = Modifier.width(4.dp))
        val isReducedMotion = ArcluneTheme.isReducedMotion
        AnimatedContent(
            targetState = isRefreshing,
            transitionSpec = {
                if (isReducedMotion) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else {
                    fadeIn(tween(160, easing = EaseOutCubic)) togetherWith
                        fadeOut(tween(120, easing = EaseOutCubic))
                }
            },
            label = "libraryRefreshIndicator"
        ) { refreshing ->
            if (refreshing) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .semantics { contentDescription = "Refreshing Library" },
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = ArcluneTheme.colors.accent
                    )
                }
            } else {
                ArcluneIconButton(
                    onClick = onRefreshClick,
                    icon = Icons.Outlined.Refresh,
                    contentDescription = "Refresh Library",
                    customButtonSize = 48.dp,
                    customIconSize = 22.dp
                )
            }
        }
    }
}

@Composable
private fun LibraryNonLoadedWithHub(
    headerSummary: String?,
    isRefreshing: Boolean,
    onSearchClick: () -> Unit,
    onRefreshClick: () -> Unit,
    favoriteCount: Int,
    playlists: List<Playlist>,
    playlistCovers: Map<Long, List<Uri>>,
    onFavoritesClick: () -> Unit,
    onPlaylistsClick: () -> Unit,
    onPlaylistDetailClick: (Long) -> Unit,
    onPlaylistLongClick: (Playlist) -> Unit,
    emptyStateContent: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = ArcluneTheme.spacing.large)
    ) {
        LibraryHeader(
            summary = headerSummary,
            isRefreshing = isRefreshing,
            onSearchClick = onSearchClick,
            onRefreshClick = onRefreshClick
        )
        QuickCollectionsHub(
            favoriteCount = favoriteCount,
            playlists = playlists,
            playlistCovers = playlistCovers,
            onFavoritesClick = onFavoritesClick,
            onPlaylistsClick = onPlaylistsClick,
            onPlaylistDetailClick = onPlaylistDetailClick,
            onPlaylistLongClick = onPlaylistLongClick
        )
        emptyStateContent()
    }
}

@Composable
private fun QuickCollectionsHub(
    favoriteCount: Int,
    playlists: List<Playlist>,
    playlistCovers: Map<Long, List<Uri>>,
    onFavoritesClick: () -> Unit,
    onPlaylistsClick: () -> Unit,
    onPlaylistDetailClick: (Long) -> Unit,
    onPlaylistLongClick: (Playlist) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            FavoritesHeroCard(
                favoriteCount = favoriteCount,
                onClick = onFavoritesClick,
                modifier = Modifier.weight(1f)
            )
            PlaylistsHeroCard(
                playlistCount = playlists.size,
                leadingPlaylist = playlists.firstOrNull(),
                leadingCollage = playlists.firstOrNull()?.let { playlistCovers[it.id] }.orEmpty(),
                onClick = onPlaylistsClick,
                modifier = Modifier.weight(1f)
            )
        }

        if (playlists.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Playlists",
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = ArcluneTheme.colors.textPrimary,
                    maxLines = 1
                )
                Box(
                    modifier = Modifier
                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(role = Role.Button, onClick = onPlaylistsClick)
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    Text(
                        text = "See All",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = ArcluneTheme.colors.accent
                    )
                }
            }
            val isReducedMotion = ArcluneTheme.isReducedMotion
            val playlistRailState = rememberLazyListState()
            val playlistSnapFlingBehavior = rememberSnapFlingBehavior(lazyListState = playlistRailState)
            LazyRow(
                state = playlistRailState,
                flingBehavior = playlistSnapFlingBehavior,
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(
                    items = playlists.take(12),
                    key = { it.id }
                ) { playlist ->
                    QuickPlaylistCard(
                        playlist = playlist,
                        collageArtworks = playlistCovers[playlist.id].orEmpty(),
                        onClick = { onPlaylistDetailClick(playlist.id) },
                        onLongClick = { onPlaylistLongClick(playlist) },
                        modifier = Modifier.animateItem(
                            fadeInSpec = if (isReducedMotion) null else tween(180, easing = EaseOutCubic),
                            placementSpec = if (isReducedMotion) null else tween(200, easing = EaseOutCubic),
                            fadeOutSpec = if (isReducedMotion) null else tween(140, easing = EaseOutCubic)
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun FavoritesHeroCard(
    favoriteCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val subtitle = when (favoriteCount) {
        0 -> "No saved items"
        1 -> "1 saved item"
        else -> "$favoriteCount saved items"
    }
    val interactionSource = remember { MutableInteractionSource() }
    val cardShape = RoundedCornerShape(14.dp)
    Row(
        modifier = modifier
            .sizeIn(minHeight = 68.dp)
            .arcluneDesktopHover()
            .arclunePress(interactionSource = interactionSource, pressedScale = 0.97f)
            .clip(cardShape)
            .background(ArcluneTheme.colors.elevatedSurface.copy(alpha = 0.72f), cardShape)
            .border(1.dp, ArcluneTheme.colors.accent.copy(alpha = 0.28f), cardShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(ArcluneTheme.colors.accent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.Bookmark,
                contentDescription = null,
                tint = ArcluneTheme.colors.accent,
                modifier = Modifier.size(20.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Bookmarks",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = ArcluneTheme.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = ArcluneTheme.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PlaylistsHeroCard(
    playlistCount: Int,
    leadingPlaylist: Playlist?,
    leadingCollage: List<Uri>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val subtitle = when (playlistCount) {
        0 -> "No playlists"
        1 -> "1 playlist"
        else -> "$playlistCount playlists"
    }
    val interactionSource = remember { MutableInteractionSource() }
    val cardShape = RoundedCornerShape(14.dp)
    Row(
        modifier = modifier
            .sizeIn(minHeight = 68.dp)
            .arcluneDesktopHover()
            .arclunePress(interactionSource = interactionSource, pressedScale = 0.97f)
            .clip(cardShape)
            .background(ArcluneTheme.colors.elevatedSurface.copy(alpha = 0.72f), cardShape)
            .border(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.50f), cardShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(ArcluneTheme.colors.cardSurface),
            contentAlignment = Alignment.Center
        ) {
            if (leadingPlaylist != null) {
                PlaylistCoverArt(
                    coverPath = leadingPlaylist.coverPath,
                    collageArtworks = leadingCollage,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    fallback = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.QueueMusic,
                            contentDescription = null,
                            tint = ArcluneTheme.colors.accent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                )
            } else {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.QueueMusic,
                    contentDescription = null,
                    tint = ArcluneTheme.colors.accent,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Playlists",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = ArcluneTheme.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = ArcluneTheme.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QuickPlaylistCard(
    playlist: Playlist,
    collageArtworks: List<Uri>,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val coverShape = RoundedCornerShape(12.dp)
    Column(
        modifier = modifier
            .width(128.dp)
            .sizeIn(minHeight = 48.dp)
            .arcluneDesktopHover()
            .arclunePress(interactionSource = interactionSource, pressedScale = 0.97f)
            .clip(coverShape)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClickLabel = "Open ${playlist.name}",
                onClick = {
                    ArcluneHaptics.click(haptic)
                    onClick()
                },
                onLongClickLabel = "Playlist options for ${playlist.name}",
                onLongClick = {
                    ArcluneHaptics.click(haptic)
                    onLongClick()
                }
            )
            .padding(bottom = 4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(128.dp)
                .clip(coverShape)
                .arcluneMaskReveal(key = playlist.id)
                .background(ArcluneTheme.colors.cardSurface)
                .border(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.30f), coverShape),
            contentAlignment = Alignment.Center
        ) {
            PlaylistCoverArt(
                coverPath = playlist.coverPath,
                collageArtworks = collageArtworks,
                contentDescription = "${playlist.name} cover",
                modifier = Modifier.fillMaxSize(),
                fallback = {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.QueueMusic,
                        contentDescription = null,
                        tint = ArcluneTheme.colors.accent,
                        modifier = Modifier.size(34.dp)
                    )
                }
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = playlist.name,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = ArcluneTheme.colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        val countLabel = if (playlist.songCount == 1) "1 track" else "${playlist.songCount} tracks"
        Text(
            text = countLabel,
            style = MaterialTheme.typography.labelSmall,
            color = ArcluneTheme.colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun CollectionFilterRail(
    selectedTab: LibraryTab,
    songsCount: Int,
    albumsCount: Int,
    artistsCount: Int,
    downloadsCount: Int,
    onSelectTab: (LibraryTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LibraryTab.displayOrder.forEach { tab ->
                val count = when (tab) {
                    LibraryTab.SONGS -> songsCount
                    LibraryTab.ALBUMS -> albumsCount
                    LibraryTab.ARTISTS -> artistsCount
                    LibraryTab.DOWNLOADS -> downloadsCount
                }
                val isSelected = selectedTab == tab
                LibraryCollectionFilterPill(
                    text = "${tab.title} · $count",
                    selected = isSelected,
                    onClick = { onSelectTab(tab) },
                    modifier = Modifier.semantics {
                        contentDescription = "${tab.title}, $count"
                        selected = isSelected
                        role = Role.Tab
                    }
                )
            }
        }
        CrimsonHairline(
            color = ArcluneTheme.colors.border.copy(alpha = 0.45f),
            modifier = Modifier.padding(horizontal = 16.dp)
        )
    }
}

@Composable
private fun LibraryCollectionFilterPill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isReducedMotion = ArcluneTheme.isReducedMotion
    val pillShape = RoundedCornerShape(12.dp)
    val fillColor by animateColorAsState(
        targetValue = if (selected) {
            ArcluneTheme.colors.accent
        } else {
            ArcluneTheme.colors.elevatedSurface.copy(alpha = 0.60f)
        },
        animationSpec = if (isReducedMotion) snap() else tween(160, easing = EaseOutCubic),
        label = "libraryFilterPillFill"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) {
            ArcluneTheme.colors.accentBright.copy(alpha = 0.70f)
        } else {
            ArcluneTheme.colors.border.copy(alpha = 0.45f)
        },
        animationSpec = if (isReducedMotion) snap() else tween(160, easing = EaseOutCubic),
        label = "libraryFilterPillBorder"
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) Color.White else ArcluneTheme.colors.textSecondary,
        animationSpec = if (isReducedMotion) snap() else tween(160, easing = EaseOutCubic),
        label = "libraryFilterPillText"
    )

    Box(
        modifier = modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .arcluneDesktopHover()
            .arclunePress(interactionSource = interactionSource, pressedScale = 0.96f)
            .clip(pillShape)
            .background(fillColor)
            .border(1.dp, borderColor, pillShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    ArcluneHaptics.click(haptic)
                    onClick()
                }
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge.copy(
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            ),
            color = textColor,
            maxLines = 1
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LibrarySortHeaderBar(
    trackCount: Int,
    sortOption: SongSortOption,
    onSelectSort: (SongSortOption) -> Unit,
    modifier: Modifier = Modifier
) {
    var sortExpanded by remember { mutableStateOf(false) }
    val isReducedMotion = ArcluneTheme.isReducedMotion
    val haptic = LocalHapticFeedback.current
    val countLabel = if (trackCount == 1) "1 track" else "$trackCount tracks"

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = countLabel,
                style = MaterialTheme.typography.labelMedium,
                color = ArcluneTheme.colors.textSecondary,
                maxLines = 1
            )

            val sortHeaderInteraction = remember { MutableInteractionSource() }
            Row(
                modifier = Modifier
                    .sizeIn(minHeight = 48.dp)
                    .arclunePress(interactionSource = sortHeaderInteraction, pressedScale = 0.96f)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(
                        interactionSource = sortHeaderInteraction,
                        indication = androidx.compose.foundation.LocalIndication.current,
                        role = Role.Button,
                        onClickLabel = if (sortExpanded) "Hide sort options" else "Show sort options",
                        onClick = {
                            ArcluneHaptics.click(haptic)
                            sortExpanded = !sortExpanded
                        }
                    )
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.Sort,
                    contentDescription = null,
                    tint = ArcluneTheme.colors.accent,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Sort: ${sortOption.displayName}",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = ArcluneTheme.colors.textPrimary,
                    maxLines = 1
                )
                ArcluneCrossfadeIcon(
                    imageVector = if (sortExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = null,
                    tint = ArcluneTheme.colors.textMuted,
                    modifier = Modifier.size(16.dp),
                    isReducedMotion = isReducedMotion
                )
            }
        }

        AnimatedVisibility(
            visible = sortExpanded,
            enter = if (isReducedMotion) {
                EnterTransition.None
            } else {
                expandVertically(tween(200, easing = EaseOutCubic)) +
                    fadeIn(tween(180, easing = EaseOutCubic))
            },
            exit = if (isReducedMotion) {
                ExitTransition.None
            } else {
                shrinkVertically(tween(160, easing = EaseOutCubic)) +
                    fadeOut(tween(120, easing = EaseOutCubic))
            }
        ) {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SongSortOption.entries.forEach { option ->
                    val isSelected = option == sortOption
                    val chipShape = RoundedCornerShape(10.dp)
                    val chipBg by animateColorAsState(
                        targetValue = if (isSelected) {
                            ArcluneTheme.colors.accent.copy(alpha = 0.18f)
                        } else {
                            ArcluneTheme.colors.elevatedSurface.copy(alpha = 0.65f)
                        },
                        animationSpec = if (isReducedMotion) snap() else tween(150, easing = EaseOutCubic),
                        label = "sortChipBg"
                    )
                    val chipBorder by animateColorAsState(
                        targetValue = if (isSelected) {
                            ArcluneTheme.colors.accent.copy(alpha = 0.70f)
                        } else {
                            ArcluneTheme.colors.border.copy(alpha = 0.45f)
                        },
                        animationSpec = if (isReducedMotion) snap() else tween(150, easing = EaseOutCubic),
                        label = "sortChipBorder"
                    )
                    val chipInteraction = remember { MutableInteractionSource() }
                    Row(
                        modifier = Modifier
                            .sizeIn(minHeight = 48.dp)
                            .arclunePress(interactionSource = chipInteraction, pressedScale = 0.96f)
                            .clip(chipShape)
                            .background(chipBg)
                            .border(1.dp, chipBorder, chipShape)
                            .clickable(
                                interactionSource = chipInteraction,
                                indication = androidx.compose.foundation.LocalIndication.current,
                                role = Role.RadioButton
                            ) {
                                ArcluneHaptics.click(haptic)
                                onSelectSort(option)
                                sortExpanded = false
                            }
                            .semantics {
                                selected = isSelected
                                role = Role.RadioButton
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Outlined.Check,
                                contentDescription = "Selected",
                                tint = ArcluneTheme.colors.accent,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Text(
                            text = option.displayName,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (isSelected) ArcluneTheme.colors.accent else ArcluneTheme.colors.textSecondary,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CollectionCountHeader(
    count: Int,
    singular: String,
    plural: String,
    modifier: Modifier = Modifier
) {
    val label = if (count == 1) "1 $singular" else "$count $plural"
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = ArcluneTheme.colors.textMuted,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    )
}

@Composable
private fun LibraryAlbumCard(
    album: Album,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val artworkShape = RoundedCornerShape(12.dp)
    val countLabel = if (album.songCount == 1) "1 track" else "${album.songCount} tracks"
    val metadataLabel = if (album.year > 0) "${album.year} • $countLabel" else countLabel
    Column(
        modifier = modifier
            .sizeIn(minHeight = 48.dp)
            .arcluneDesktopHover()
            .arclunePress(interactionSource = interactionSource, pressedScale = 0.97f)
            .clip(artworkShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = {
                    ArcluneHaptics.click(haptic)
                    onClick()
                }
            )
            .padding(bottom = 8.dp)
    ) {
        ArcluneArtwork(
            artworkUri = album.artworkUri,
            contentDescription = "${album.title} artwork",
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .collectionSharedArtwork(
                    kind = "album",
                    artworkKey = album.artworkUri?.let { "${album.id.value}|$it" },
                    shape = artworkShape
                )
                .arcluneMaskReveal(key = album.id.value)
                .border(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.30f), artworkShape),
            shape = artworkShape,
            targetSize = ARTWORK_CAROUSEL_SIZE_PX,
            variant = ArtworkVariant.STANDARD
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = album.title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = ArcluneTheme.colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = album.artist,
            style = MaterialTheme.typography.bodySmall,
            color = ArcluneTheme.colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = metadataLabel,
            style = MaterialTheme.typography.labelSmall,
            color = ArcluneTheme.colors.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun LibraryArtistRow(
    artist: Artist,
    artworkUri: Uri?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val rowShape = RoundedCornerShape(12.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .sizeIn(minHeight = 68.dp)
            .arcluneDesktopHover(hoverScale = 1.01f)
            .arclunePress(interactionSource = interactionSource, pressedScale = 0.985f)
            .clip(rowShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = {
                    ArcluneHaptics.click(haptic)
                    onClick()
                }
            )
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        ArtistAvatarBadge(
            artistName = artist.name,
            artworkUri = artworkUri,
            size = 52.dp,
            modifier = Modifier.collectionSharedArtwork(
                kind = "artist",
                artworkKey = artworkUri?.let { "${artist.id.value}|$it" },
                shape = CircleShape
            )
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = artist.name,
                style = MaterialTheme.typography.titleMedium,
                color = ArcluneTheme.colors.textPrimary,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            val tracksText = if (artist.songCount == 1) "1 track" else "${artist.songCount} tracks"
            val albumsText = if (artist.albumCount == 1) "1 album" else "${artist.albumCount} albums"
            Text(
                text = "$tracksText • $albumsText",
                style = MaterialTheme.typography.bodySmall,
                color = ArcluneTheme.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = Icons.Outlined.ChevronRight,
            contentDescription = null,
            tint = ArcluneTheme.colors.textMuted,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun ArtistAvatarBadge(
    artistName: String,
    artworkUri: Uri?,
    size: Dp,
    modifier: Modifier = Modifier
) {
    if (artworkUri != null) {
        ArcluneArtwork(
            artworkUri = artworkUri,
            contentDescription = "$artistName artwork",
            modifier = modifier
                .size(size)
                .border(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.30f), CircleShape),
            shape = CircleShape,
            targetSize = ARTWORK_THUMBNAIL_SIZE_PX
        )
    } else {
        val initial = remember(artistName) {
            artistName.trim().firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString()
        }
        Box(
            modifier = modifier
                .size(size)
                .clip(CircleShape)
                .background(ArcluneTheme.colors.deep.copy(alpha = 0.55f))
                .border(1.dp, ArcluneTheme.colors.accent.copy(alpha = 0.35f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (initial != null) {
                Text(
                    text = initial,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = ArcluneTheme.colors.textPrimary
                )
            } else {
                Icon(
                    imageVector = Icons.Outlined.Person,
                    contentDescription = null,
                    tint = ArcluneTheme.colors.accent,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
private fun DownloadsManagerBridge(
    activeDownloadCount: Int,
    totalDownloadRecords: Int,
    onOpenDownloads: () -> Unit,
    modifier: Modifier = Modifier
) {
    val trailingText = when {
        activeDownloadCount > 0 -> "$activeDownloadCount downloading"
        totalDownloadRecords > 0 -> "Manage ($totalDownloadRecords)"
        else -> "Manage"
    }
    CrimsonActionRow(
        onClick = onOpenDownloads,
        icon = Icons.Outlined.CloudDownload,
        label = "Download Manager",
        trailingText = trailingText,
        modifier = modifier
            .sizeIn(minHeight = 48.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp)
    )
}

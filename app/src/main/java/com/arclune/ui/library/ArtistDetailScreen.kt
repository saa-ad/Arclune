package com.arclune.ui.library

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arclune.core.util.TimeUtils
import com.arclune.domain.model.Album
import com.arclune.domain.model.Artist
import com.arclune.domain.model.Song
import com.arclune.ui.components.ARTWORK_CAROUSEL_SIZE_PX
import com.arclune.ui.components.ARTWORK_THUMBNAIL_SIZE_PX
import com.arclune.ui.components.ArcluneArtwork
import com.arclune.ui.components.ArcluneButton
import com.arclune.ui.components.ArcluneEmptyState
import com.arclune.ui.components.ArtworkVariant
import com.arclune.ui.components.ButtonSize
import com.arclune.ui.components.ButtonVariant
import com.arclune.ui.components.CrimsonHairline
import com.arclune.ui.components.SongItemRow
import com.arclune.ui.navigation.collectionSharedArtwork
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.theme.ReducedMotionPolicy
import com.arclune.ui.theme.rememberArtworkPalette
import kotlinx.coroutines.launch

@Composable
fun ArtistDetailScreen(
    viewModel: ArtistDetailViewModel,
    currentPlayingSongId: String?,
    isPlaying: Boolean,
    onBack: () -> Unit = {},
    onAlbumClick: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val metrics = rememberCollectionDetailLayoutMetrics()
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val isReducedMotion = ArcluneTheme.isReducedMotion
    val motion = ArcluneTheme.motion
    val coroutineScope = rememberCoroutineScope()

    val collapseRangePx = with(density) { if (metrics.compactButtons) 140.dp.toPx() else 220.dp.toPx() }
    val collapseMotion by remember(listState, collapseRangePx, isReducedMotion) {
        derivedStateOf {
            ReducedMotionPolicy.resolveHeroCollapseMotion(
                firstVisibleItemIndex = listState.firstVisibleItemIndex,
                firstVisibleItemScrollOffsetPx = listState.firstVisibleItemScrollOffset.toFloat(),
                collapseRangePx = collapseRangePx,
                isReducedMotion = isReducedMotion,
                stickyRevealThreshold = motion.stickyBarRevealThreshold
            )
        }
    }

    var contextMenuSong by remember { mutableStateOf<Song?>(null) }
    var overflowExpanded by remember { mutableStateOf(false) }
    var showAllPopular by remember(uiState.artistId) { mutableStateOf(false) }
    var showCompleteCatalogue by remember(uiState.artistId) { mutableStateOf(false) }
    var activeJumpKey by remember(uiState.artistId) { mutableStateOf<String?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            viewModel.refresh()
        }
    }

    val loadedArtist = uiState.contentState as? ArtistDetailContentState.Loaded
    val artistPalette = rememberArtworkPalette(loadedArtist?.artworkUri)

    Box(modifier = modifier.fillMaxSize()) {
        if (loadedArtist != null) {
            CollectionAtmosphericBackdrop(
                topColor = if (loadedArtist.artworkUri != null) {
                    artistPalette.gradientTop
                } else {
                    ArcluneTheme.colors.deep.copy(alpha = 0.72f)
                },
                accentColor = if (loadedArtist.artworkUri != null) {
                    artistPalette.dominantColor
                } else {
                    ArcluneTheme.colors.accent
                },
                height = if (metrics.compactButtons) 240.dp else 400.dp,
                artworkUri = loadedArtist.artworkUri,
                collapseMotionProvider = { collapseMotion },
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
            topBar = {
                CollectionDetailTopBar(
                    title = uiState.artist?.name.orEmpty(),
                    showTitle = collapseMotion.showStickyBar,
                    collapseProgress = collapseMotion.progress,
                    onBack = onBack,
                    actions = {
                        if (loadedArtist != null) {
                            Box {
                                IconButton(
                                    onClick = { overflowExpanded = true },
                                    modifier = Modifier
                                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                        .semantics { contentDescription = "More artist options" }
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.MoreVert,
                                        contentDescription = null,
                                        tint = ArcluneTheme.colors.textPrimary
                                    )
                                }
                                DropdownMenu(
                                    expanded = overflowExpanded,
                                    onDismissRequest = { overflowExpanded = false },
                                    containerColor = ArcluneTheme.colors.cardSurface
                                ) {
                                    if (loadedArtist.songs.isNotEmpty()) {
                                        DropdownMenuItem(
                                            text = { Text("Play top tracks", color = ArcluneTheme.colors.textPrimary) },
                                            onClick = {
                                                overflowExpanded = false
                                                viewModel.playAll()
                                            }
                                        )
                                    }
                                    if (loadedArtist.followSupported) {
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = if (loadedArtist.isFollowed) "Unfollow artist" else "Follow artist",
                                                    color = ArcluneTheme.colors.textPrimary
                                                )
                                            },
                                            onClick = {
                                                overflowExpanded = false
                                                viewModel.toggleFollowArtist()
                                            }
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text("Refresh", color = ArcluneTheme.colors.textPrimary) },
                                        onClick = {
                                            overflowExpanded = false
                                            viewModel.refresh()
                                        }
                                    )
                                }
                            }
                        }
                    }
                )
            }
        ) { innerPadding ->
            val topOverlayInset = innerPadding.calculateTopPadding()
            CollectionDetailCenteredBox(
                paddingValues = innerPadding,
                maxWidth = metrics.effectiveMaxWidth,
                applyTopPadding = false
            ) {
                val resolutionState by viewModel.playbackResolutionState.collectAsStateWithLifecycle()
                val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
                val hasActiveBanner = !(resolutionState is com.arclune.domain.playback.PlaybackResolutionState.Waiting && resolutionState.target == null)
                val listTopInset = if (hasActiveBanner) 0.dp else topOverlayInset
                Column(modifier = Modifier.fillMaxSize()) {
                    if (hasActiveBanner) {
                        Box(modifier = Modifier.padding(top = topOverlayInset)) {
                            com.arclune.ui.components.PlaybackResolutionBanner(
                                state = resolutionState,
                                onPlayFullSong = viewModel::playResolvedFullSong,
                                onRetry = viewModel::retryFullSongResolution,
                                onDismiss = viewModel::dismissResolutionBanner
                            )
                        }
                    }
                    com.arclune.ui.components.ArclunePullToRefreshBox(
                        isRefreshing = isRefreshing,
                        onRefresh = viewModel::refresh,
                        indicatorTopPadding = listTopInset,
                        modifier = Modifier.weight(1f)
                    ) {
                        when (val contentState = uiState.contentState) {
                    is ArtistDetailContentState.Loading -> {
                        Column(modifier = Modifier.fillMaxSize().padding(top = listTopInset)) {
                            Text(
                                text = "Loading artist information…",
                                style = MaterialTheme.typography.bodySmall,
                                color = ArcluneTheme.colors.textSecondary,
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                            )
                            CollectionDetailSkeleton(
                                isCircularHero = true,
                                contentDescription = "Loading artist details",
                                isReducedMotion = isReducedMotion
                            )
                        }
                    }

                    is ArtistDetailContentState.PermissionRequired -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState()),
                            contentAlignment = Alignment.Center
                        ) {
                            ArcluneEmptyState(
                                icon = Icons.Outlined.Folder,
                                title = "Audio Permission Required",
                                description = "ARCLUNE needs permission to read audio on your device to display this artist.",
                                actionLabel = "Grant Access",
                                onAction = {
                                    val permission = viewModel.permissionManager.getRequiredAudioPermission()
                                    permissionLauncher.launch(permission)
                                }
                            )
                        }
                    }

                    is ArtistDetailContentState.Empty -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState()),
                            contentAlignment = Alignment.Center
                        ) {
                            ArcluneEmptyState(
                                icon = Icons.Outlined.Person,
                                title = "Artist not found",
                                description = "No tracks by this artist were found in your library.",
                                actionLabel = "Refresh",
                                onAction = viewModel::refresh
                            )
                        }
                    }

                    is ArtistDetailContentState.Error -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState()),
                            contentAlignment = Alignment.Center
                        ) {
                            ArcluneEmptyState(
                                icon = Icons.Outlined.MusicNote,
                                title = "Unable to load artist",
                                description = contentState.message,
                                actionLabel = "Retry",
                                onAction = viewModel::refresh
                            )
                        }
                    }

                    is ArtistDetailContentState.Loaded -> {
                        var hasEntered by remember(contentState.artist.id.value) { mutableStateOf(false) }
                        LaunchedEffect(contentState.artist.id.value) {
                            hasEntered = true
                        }

                        val categories = contentState.releaseCategories
                        val popularAll = contentState.popularTracks.ifEmpty { contentState.tracks.take(10) }
                        val popularVisibleCount = if (showAllPopular || popularAll.size <= 5) popularAll.size else 5
                        val hasAlbumsSection = categories.albums.isNotEmpty() ||
                            contentState.albumsSectionState is ArtistSectionState.Loading ||
                            contentState.albumsSectionState is ArtistSectionState.Failed ||
                            (contentState.isRemoteCatalog && contentState.albumsSectionState is ArtistSectionState.Empty)
                        val hasPopularSection = contentState.tracksSectionState !is ArtistSectionState.Unsupported
                        val hasSinglesSection = categories.singlesAndEps.isNotEmpty()
                        val hasCompilationsSection = categories.compilations.isNotEmpty()
                        val hasAppearancesSection = categories.collaborationsAndAppearances.isNotEmpty()
                        val hasCompleteCatalogueBand = contentState.tracks.size > 5
                        val aboutFacts = buildArtistAboutFacts(contentState)
                        val hasAboutSection = !contentState.bio.isNullOrBlank() || aboutFacts.isNotEmpty()

                        val jumpAnchors = remember(
                            hasPopularSection,
                            hasAlbumsSection,
                            hasSinglesSection,
                            hasCompilationsSection,
                            hasAppearancesSection,
                            hasCompleteCatalogueBand,
                            hasAboutSection,
                            popularVisibleCount,
                            popularAll.size,
                            contentState.albumsSectionState,
                            contentState.tracksSectionState,
                            contentState.isLoadingMoreTracks,
                            contentState.tracksHasMore,
                            contentState.tracksLoadMoreError
                        ) {
                            val showPopularToggleCount = if (popularAll.size > 5) 1 else 0
                            val showInlineLoadMoreCount = if (!hasCompleteCatalogueBand &&
                                (contentState.isLoadingMoreTracks || contentState.tracksHasMore || contentState.tracksLoadMoreError != null)
                            ) 1 else 0
                            buildArtistJumpAnchors(
                                hasPopular = hasPopularSection,
                                hasAlbums = hasAlbumsSection,
                                albumsStatus = contentState.albumsSectionState,
                                popularRowCount = popularVisibleCount + showPopularToggleCount + showInlineLoadMoreCount,
                                tracksStatus = contentState.tracksSectionState,
                                hasSingles = hasSinglesSection,
                                hasCompilations = hasCompilationsSection,
                                hasAppearances = hasAppearancesSection,
                                hasCompleteCatalogue = hasCompleteCatalogueBand,
                                hasAbout = hasAboutSection
                            )
                        }

                        val containerEntranceModifier = if (isReducedMotion || hasEntered) {
                            Modifier
                        } else {
                            Modifier.graphicsLayer { alpha = 0.96f }
                        }

                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = metrics.horizontalPadding)
                                .then(containerEntranceModifier),
                            contentPadding = PaddingValues(
                                top = listTopInset,
                                bottom = ArcluneTheme.spacing.large
                            )
                        ) {
                            item(key = "artist_hero") {
                                ArtistHeroSection(
                                    artist = contentState.artist,
                                    artworkUri = contentState.artworkUri,
                                    albumCount = contentState.albums.size,
                                    trackCount = contentState.tracks.size,
                                    playableTrackCount = contentState.songs.size,
                                    totalDurationMs = contentState.totalDurationMs,
                                    genres = contentState.genres,
                                    providerLabel = contentState.providerLabel,
                                    isVerified = contentState.isVerified,
                                    isFollowed = contentState.isFollowed,
                                    isFollowUpdating = contentState.isFollowUpdating,
                                    followSupported = contentState.followSupported,
                                    followError = contentState.followError,
                                    metrics = metrics,
                                    collapseMotionProvider = { collapseMotion },
                                    onPlayAll = viewModel::playAll,
                                    onShuffleAll = viewModel::shuffleAll,
                                    onToggleFollow = viewModel::toggleFollowArtist
                                )
                            }

                            if (!metrics.compactButtons && jumpAnchors.size >= 2) {
                                item(key = "artist_jump_pills") {
                                    CategoryJumpStrip(
                                        anchors = jumpAnchors,
                                        activeKey = activeJumpKey ?: jumpAnchors.firstOrNull()?.key,
                                        onSelect = { anchor ->
                                            activeJumpKey = anchor.key
                                            coroutineScope.launch {
                                                if (isReducedMotion) {
                                                    listState.scrollToItem(anchor.listIndex)
                                                } else {
                                                    listState.animateScrollToItem(anchor.listIndex)
                                                }
                                            }
                                        }
                                    )
                                }
                            }

                            if (metrics.compactButtons && hasAlbumsSection) {
                                artistAlbumsSection(
                                    albumsSectionState = contentState.albumsSectionState,
                                    releases = categories.albums,
                                    subtitlesById = categories.subtitlesByAlbumId,
                                    navigableIds = contentState.navigableAlbumIds,
                                    cardWidth = metrics.albumShelfCardWidth,
                                    isRemoteCatalog = contentState.isRemoteCatalog,
                                    isLoadingMore = contentState.isLoadingMoreAlbums,
                                    hasMore = contentState.albumsHasMore,
                                    loadMoreError = contentState.albumsLoadMoreError,
                                    onAlbumClick = onAlbumClick,
                                    onLoadMore = viewModel::loadMoreAlbums,
                                    onRetrySection = viewModel::retryAlbumsSection
                                )
                            }

                            // 5. Popular Tracks (5 initial rows, progressive Show more up to 10)
                            if (hasPopularSection) {
                                item(key = "artist_popular_header") {
                                    val tracksLabel = when (contentState.tracksSectionState) {
                                        is ArtistSectionState.Loading -> "Loading"
                                        is ArtistSectionState.Failed -> "Unavailable"
                                        else -> if (contentState.tracks.size == 1) "1 track" else "${contentState.tracks.size} tracks"
                                    }
                                    CollectionDetailSectionHeader(
                                        title = "Popular",
                                        trailing = tracksLabel
                                    )
                                }

                                when (val tracksState = contentState.tracksSectionState) {
                                    is ArtistSectionState.Loading -> {
                                        item(key = "artist_songs_loading") {
                                            CollectionSectionStatusStrip(
                                                message = "Loading tracks…",
                                                onRetry = null
                                            )
                                        }
                                    }
                                    is ArtistSectionState.Failed -> {
                                        item(key = "artist_songs_failed") {
                                            CollectionSectionStatusStrip(
                                                message = tracksState.message,
                                                onRetry = viewModel::retryTracksSection
                                            )
                                        }
                                    }
                                    is ArtistSectionState.Empty -> {
                                        if (contentState.tracks.isEmpty()) {
                                            item(key = "artist_songs_empty") {
                                                CollectionSectionStatusStrip(
                                                    message = "No tracks returned by this provider",
                                                    onRetry = null
                                                )
                                            }
                                        }
                                    }
                                    is ArtistSectionState.Unsupported -> Unit
                                    is ArtistSectionState.Loaded -> {
                                        itemsIndexed(
                                            items = popularAll.take(popularVisibleCount),
                                            key = { _, entry -> "popular_${entry.key}" }
                                        ) { idx, entry ->
                                            ArtistTrackEntryRow(
                                                rank = idx + 1,
                                                entry = entry,
                                                currentPlayingSongId = currentPlayingSongId,
                                                isPlaying = isPlaying,
                                                onPlaySong = viewModel::playSong,
                                                onContextMenu = { contextMenuSong = it }
                                            )
                                        }
                                        if (popularAll.size > 5) {
                                            item(key = "artist_popular_toggle") {
                                                val toggleLabel = if (showAllPopular) {
                                                    "Show fewer tracks"
                                                } else {
                                                    "Show all ${popularAll.size} popular tracks"
                                                }
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .sizeIn(minHeight = 48.dp)
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .clickable(role = Role.Button) {
                                                            showAllPopular = !showAllPopular
                                                        }
                                                        .padding(horizontal = 8.dp, vertical = 10.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Text(
                                                        text = toggleLabel,
                                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                                        color = ArcluneTheme.colors.accentBright
                                                    )
                                                    Icon(
                                                        imageVector = if (showAllPopular) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                                        contentDescription = null,
                                                        tint = ArcluneTheme.colors.accentBright,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        }
                                        if (!hasCompleteCatalogueBand &&
                                            (contentState.isLoadingMoreTracks || contentState.tracksHasMore || contentState.tracksLoadMoreError != null)
                                        ) {
                                            item(key = "artist_songs_load_more") {
                                                ArtistTracksLoadMoreRow(
                                                    isLoading = contentState.isLoadingMoreTracks,
                                                    errorMessage = contentState.tracksLoadMoreError,
                                                    onLoadMore = viewModel::loadMoreTracks
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // 6. Albums (rendered here in standard portrait/tablet flow; hoisted above fold on compact landscape)
                            if (!metrics.compactButtons && hasAlbumsSection) {
                                artistAlbumsSection(
                                    albumsSectionState = contentState.albumsSectionState,
                                    releases = categories.albums,
                                    subtitlesById = categories.subtitlesByAlbumId,
                                    navigableIds = contentState.navigableAlbumIds,
                                    cardWidth = metrics.albumShelfCardWidth,
                                    isRemoteCatalog = contentState.isRemoteCatalog,
                                    isLoadingMore = contentState.isLoadingMoreAlbums,
                                    hasMore = contentState.albumsHasMore,
                                    loadMoreError = contentState.albumsLoadMoreError,
                                    onAlbumClick = onAlbumClick,
                                    onLoadMore = viewModel::loadMoreAlbums,
                                    onRetrySection = viewModel::retryAlbumsSection
                                )
                            }

                            // 7. Singles & EPs (omitted completely if empty)
                            if (hasSinglesSection) {
                                releaseShelfSection(
                                    keyPrefix = "singles",
                                    title = "Singles & EPs",
                                    releases = categories.singlesAndEps,
                                    subtitlesById = categories.subtitlesByAlbumId,
                                    navigableIds = contentState.navigableAlbumIds,
                                    cardWidth = metrics.albumShelfCardWidth,
                                    onAlbumClick = onAlbumClick
                                )
                            }

                            // 8. Compilations (omitted completely if empty)
                            if (hasCompilationsSection) {
                                releaseShelfSection(
                                    keyPrefix = "compilations",
                                    title = "Compilations",
                                    releases = categories.compilations,
                                    subtitlesById = categories.subtitlesByAlbumId,
                                    navigableIds = contentState.navigableAlbumIds,
                                    cardWidth = metrics.albumShelfCardWidth,
                                    onAlbumClick = onAlbumClick
                                )
                            }

                            // 9. Collaborations & Appearances (omitted completely if empty)
                            if (hasAppearancesSection) {
                                releaseShelfSection(
                                    keyPrefix = "appearances",
                                    title = "Collaborations & Appearances",
                                    releases = categories.collaborationsAndAppearances,
                                    subtitlesById = categories.subtitlesByAlbumId,
                                    navigableIds = contentState.navigableAlbumIds,
                                    cardWidth = metrics.albumShelfCardWidth,
                                    onAlbumClick = onAlbumClick
                                )
                            }

                            // 10. Complete Track Catalogue (progressive expansion)
                            if (hasCompleteCatalogueBand) {
                                item(key = "artist_complete_catalogue") {
                                    CompleteCatalogueSection(
                                        tracks = contentState.tracks,
                                        expanded = showCompleteCatalogue,
                                        isLoadingMore = contentState.isLoadingMoreTracks,
                                        hasMore = contentState.tracksHasMore,
                                        loadMoreError = contentState.tracksLoadMoreError,
                                        currentPlayingSongId = currentPlayingSongId,
                                        isPlaying = isPlaying,
                                        onToggleExpand = { showCompleteCatalogue = !showCompleteCatalogue },
                                        onPlaySong = viewModel::playSong,
                                        onContextMenu = { contextMenuSong = it },
                                        onLoadMore = viewModel::loadMoreTracks
                                    )
                                }
                            }

                            // 11. Biography & Verified Credits
                            if (hasAboutSection) {
                                item(key = "artist_about_block") {
                                    EditorialMetadataBlock(
                                        title = "ABOUT & CREDITS",
                                        bio = contentState.bio,
                                        facts = aboutFacts
                                    )
                                }
                            }

                            // 12. Related Artists (rendered strictly iff verified data exists)
                            if (contentState.relatedArtists.isNotEmpty()) {
                                item(key = "artist_related_header") {
                                    CollectionDetailSectionHeader(
                                        title = "Related Artists",
                                        trailing = null
                                    )
                                }
                                item(key = "artist_related_row") {
                                    LazyRow(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 8.dp),
                                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                                    ) {
                                        items(
                                            items = contentState.relatedArtists,
                                            key = { "${it.providerId}:${it.providerArtistId}" }
                                        ) { rel ->
                                            RelatedArtistTile(rel.name, rel.artworkUrl)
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

            CollectionDetailSongDialogs(
                contextMenuSong = contextMenuSong,
                onDismissContextMenu = { contextMenuSong = null },
                actionHost = viewModel
            )
        }
    }
}

private fun LazyListScope.artistAlbumsSection(
    albumsSectionState: ArtistSectionState,
    releases: List<Album>,
    subtitlesById: Map<String, String>,
    navigableIds: Set<String>,
    cardWidth: Dp,
    isRemoteCatalog: Boolean,
    isLoadingMore: Boolean,
    hasMore: Boolean,
    loadMoreError: String?,
    onAlbumClick: (String) -> Unit,
    onLoadMore: () -> Unit,
    onRetrySection: () -> Unit
) {
    item(key = "artist_albums_header") {
        val albumsLabel = when (albumsSectionState) {
            is ArtistSectionState.Loading -> "Loading"
            is ArtistSectionState.Failed -> "Unavailable"
            else -> if (releases.size == 1) "1 album" else "${releases.size} albums"
        }
        CollectionDetailSectionHeader(
            title = "Albums",
            trailing = albumsLabel
        )
    }

    when (albumsSectionState) {
        is ArtistSectionState.Loading -> {
            item(key = "artist_albums_loading") {
                CollectionSectionStatusStrip(
                    message = "Loading albums…",
                    onRetry = null
                )
            }
        }
        is ArtistSectionState.Failed -> {
            item(key = "artist_albums_failed") {
                CollectionSectionStatusStrip(
                    message = albumsSectionState.message,
                    onRetry = onRetrySection
                )
            }
        }
        is ArtistSectionState.Empty -> {
            if (isRemoteCatalog && releases.isEmpty()) {
                item(key = "artist_albums_empty") {
                    CollectionSectionStatusStrip(
                        message = "No albums available from this provider",
                        onRetry = null
                    )
                }
            }
        }
        is ArtistSectionState.Unsupported -> Unit
        is ArtistSectionState.Loaded -> {
            if (releases.isNotEmpty()) {
                item(key = "artist_albums_shelf") {
                    ArtistReleaseLazyRow(
                        releases = releases,
                        subtitlesById = subtitlesById,
                        navigableIds = navigableIds,
                        cardWidth = cardWidth,
                        isLoadingMore = isLoadingMore,
                        hasMore = hasMore,
                        loadMoreError = loadMoreError,
                        onAlbumClick = onAlbumClick,
                        onLoadMore = onLoadMore
                    )
                }
            }
        }
    }
}

private fun LazyListScope.releaseShelfSection(
    keyPrefix: String,
    title: String,
    releases: List<Album>,
    subtitlesById: Map<String, String>,
    navigableIds: Set<String>,
    cardWidth: Dp,
    onAlbumClick: (String) -> Unit
) {
    item(key = "artist_${keyPrefix}_header") {
        CollectionDetailSectionHeader(
            title = title,
            trailing = if (releases.size == 1) "1 release" else "${releases.size} releases"
        )
    }
    item(key = "artist_${keyPrefix}_shelf") {
        ArtistReleaseLazyRow(
            releases = releases,
            subtitlesById = subtitlesById,
            navigableIds = navigableIds,
            cardWidth = cardWidth,
            isLoadingMore = false,
            hasMore = false,
            loadMoreError = null,
            onAlbumClick = onAlbumClick,
            onLoadMore = {}
        )
    }
}

@Composable
private fun ArtistReleaseLazyRow(
    releases: List<Album>,
    subtitlesById: Map<String, String>,
    navigableIds: Set<String>,
    cardWidth: Dp,
    isLoadingMore: Boolean,
    hasMore: Boolean,
    loadMoreError: String?,
    onAlbumClick: (String) -> Unit,
    onLoadMore: () -> Unit
) {
    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        items(
            items = releases,
            key = { it.id.value }
        ) { album ->
            val isClickable = album.id.value in navigableIds
            val trackCountLabel = if (album.songCount == 1) "1 track" else "${album.songCount} tracks"
            val subtitle = subtitlesById[album.id.value]
                ?: if (album.year > 0) "${album.year} • $trackCountLabel" else trackCountLabel
            DiscographyCard(
                album = album,
                subtitle = subtitle,
                cardWidth = cardWidth,
                clickable = isClickable,
                onClick = { if (isClickable) onAlbumClick(album.id.value) }
            )
        }
        if (isLoadingMore || hasMore || loadMoreError != null) {
            item(key = "artist_albums_load_more") {
                ArtistAlbumsLoadMoreTile(
                    cardWidth = cardWidth,
                    isLoading = isLoadingMore,
                    errorMessage = loadMoreError,
                    onLoadMore = onLoadMore
                )
            }
        }
    }
}

@Composable
private fun ArtistHeroSection(
    artist: Artist,
    artworkUri: Uri?,
    albumCount: Int,
    trackCount: Int,
    playableTrackCount: Int,
    totalDurationMs: Long,
    genres: List<String>,
    providerLabel: String?,
    isVerified: Boolean,
    isFollowed: Boolean,
    isFollowUpdating: Boolean,
    followSupported: Boolean,
    followError: String?,
    metrics: CollectionDetailLayoutMetrics,
    collapseMotionProvider: () -> ReducedMotionPolicy.HeroCollapseMotionState,
    onPlayAll: () -> Unit,
    onShuffleAll: () -> Unit,
    onToggleFollow: () -> Unit,
    modifier: Modifier = Modifier
) {
    val statsLine = remember(albumCount, trackCount, totalDurationMs) {
        buildArtistMetadataLine(
            albumCount = albumCount,
            trackCount = trackCount,
            totalDurationMs = totalDurationMs
        )
    }
    val subMetadata = remember(genres) {
        genres.take(2).joinToString(" • ")
    }

    val avatarParallaxModifier = Modifier.graphicsLayer {
        val m = collapseMotionProvider()
        translationY = m.artworkTranslationPx
        scaleX = m.artworkScale
        scaleY = m.artworkScale
        alpha = m.artworkAlpha
    }
    val titleFadeModifier = Modifier.graphicsLayer {
        alpha = collapseMotionProvider().heroTitleAlpha
    }

    if (metrics.useHorizontalHero) {
        val verticalPad = if (metrics.compactButtons) 4.dp else ArcluneTheme.spacing.medium
        val columnSpacing = if (metrics.compactButtons) 4.dp else 6.dp
        Row(
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = verticalPad),
            horizontalArrangement = Arrangement.spacedBy(if (metrics.compactButtons) 16.dp else 24.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ArtistHeroAvatar(
                artistId = artist.id.value,
                artistName = artist.name,
                artworkUri = artworkUri,
                size = metrics.artistAvatarSize,
                modifier = avatarParallaxModifier
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(columnSpacing)
            ) {
                if (!metrics.compactButtons) {
                    ArtistEyebrowRow(isVerified = isVerified, centered = false)
                }
                Text(
                    text = artist.name,
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontSize = if (metrics.compactButtons) 20.sp else 28.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = ArcluneTheme.colors.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = titleFadeModifier
                )
                CollectionMetadataLine(text = statsLine)
                if (subMetadata.isNotBlank()) {
                    Text(
                        text = subMetadata,
                        style = MaterialTheme.typography.labelMedium,
                        color = ArcluneTheme.colors.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(if (metrics.compactButtons) 2.dp else 6.dp))
                CollectionActionGroup(
                    enabled = playableTrackCount > 0,
                    compact = metrics.compactButtons,
                    centered = false,
                    onPlayAll = onPlayAll,
                    onShuffleAll = onShuffleAll,
                    saveFollowState = if (followSupported) isFollowed else null,
                    isSaveFollowBusy = isFollowUpdating,
                    onToggleSaveFollow = if (followSupported) onToggleFollow else null,
                    saveFollowActiveIcon = Icons.Filled.Check,
                    saveFollowInactiveIcon = Icons.Outlined.PersonAdd,
                    saveFollowActiveLabel = "Following ${artist.name}",
                    saveFollowInactiveLabel = "Follow ${artist.name}"
                )
                if (!followError.isNullOrBlank()) {
                    Text(
                        text = followError,
                        style = MaterialTheme.typography.bodySmall,
                        color = ArcluneTheme.colors.error
                    )
                }
            }
        }
    } else {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .padding(top = ArcluneTheme.spacing.small, bottom = ArcluneTheme.spacing.medium),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ArtistHeroAvatar(
                artistId = artist.id.value,
                artistName = artist.name,
                artworkUri = artworkUri,
                size = metrics.artistAvatarSize,
                modifier = avatarParallaxModifier
            )
            Spacer(modifier = Modifier.height(18.dp))
            ArtistEyebrowRow(isVerified = isVerified, centered = true)
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = artist.name,
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontSize = 28.sp,
                    lineHeight = 34.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = ArcluneTheme.colors.textPrimary,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = titleFadeModifier
            )
            Spacer(modifier = Modifier.height(6.dp))
            CollectionMetadataLine(
                text = statsLine,
                textAlign = TextAlign.Center
            )
            if (subMetadata.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = subMetadata,
                    style = MaterialTheme.typography.labelMedium,
                    color = ArcluneTheme.colors.textMuted,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(18.dp))
            CollectionActionGroup(
                enabled = playableTrackCount > 0,
                compact = false,
                centered = true,
                onPlayAll = onPlayAll,
                onShuffleAll = onShuffleAll,
                saveFollowState = if (followSupported) isFollowed else null,
                isSaveFollowBusy = isFollowUpdating,
                onToggleSaveFollow = if (followSupported) onToggleFollow else null,
                saveFollowActiveIcon = Icons.Filled.Check,
                saveFollowInactiveIcon = Icons.Outlined.PersonAdd,
                saveFollowActiveLabel = "Following ${artist.name}",
                saveFollowInactiveLabel = "Follow ${artist.name}"
            )
            if (!followError.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = followError,
                    style = MaterialTheme.typography.bodySmall,
                    color = ArcluneTheme.colors.error,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun ArtistEyebrowRow(
    isVerified: Boolean,
    centered: Boolean
) {
    Row(
        horizontalArrangement = if (centered) Arrangement.Center else Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "ARTIST",
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                letterSpacing = 2.4.sp,
                fontWeight = FontWeight.SemiBold
            ),
            color = ArcluneTheme.colors.accent
        )
        if (isVerified) {
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = Icons.Filled.Verified,
                contentDescription = "Verified artist",
                tint = ArcluneTheme.colors.accentBright,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

@Composable
private fun ArtistHeroAvatar(
    artistId: String,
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
                .collectionSharedArtwork(
                    kind = "artist",
                    artworkKey = "${artistId}|$artworkUri",
                    shape = CircleShape
                )
                .shadow(
                    elevation = 16.dp,
                    shape = CircleShape,
                    ambientColor = ArcluneTheme.colors.deep.copy(alpha = 0.7f),
                    spotColor = Color.Black.copy(alpha = 0.65f)
                )
                .border(1.5.dp, Color.White.copy(alpha = 0.22f), CircleShape),
            shape = CircleShape,
            iconSize = 56.dp,
            targetSize = ARTWORK_CAROUSEL_SIZE_PX,
            placeholderTargetSize = ARTWORK_THUMBNAIL_SIZE_PX
        )
    } else {
        val initial = remember(artistName) {
            artistName.trim().firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString()
        }
        Box(
            modifier = modifier
                .size(size)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            ArcluneTheme.colors.deep.copy(alpha = 0.9f),
                            ArcluneTheme.colors.elevatedSurface
                        )
                    )
                )
                .border(1.5.dp, ArcluneTheme.colors.accent.copy(alpha = 0.58f), CircleShape)
                .padding(6.dp)
                .border(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.45f), CircleShape)
                .semantics { contentDescription = "$artistName avatar" },
            contentAlignment = Alignment.Center
        ) {
            if (initial != null) {
                Text(
                    text = initial,
                    style = MaterialTheme.typography.displayMedium.copy(fontWeight = FontWeight.Bold),
                    color = ArcluneTheme.colors.textPrimary
                )
            } else {
                Icon(
                    imageVector = Icons.Outlined.Person,
                    contentDescription = null,
                    tint = ArcluneTheme.colors.accent,
                    modifier = Modifier.size(56.dp)
                )
            }
        }
    }
}

@Composable
private fun ArtistTrackEntryRow(
    rank: Int?,
    entry: AlbumDetailTrackEntry,
    currentPlayingSongId: String?,
    isPlaying: Boolean,
    onPlaySong: (Song) -> Unit,
    onContextMenu: (Song) -> Unit
) {
    val song = entry.song
    if (entry.isPlayable && song != null) {
        val isCurrent = currentPlayingSongId == song.id.value
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (rank != null) {
                Text(
                    text = rank.toString(),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFeatureSettings = "tnum",
                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium
                    ),
                    color = if (isCurrent) ArcluneTheme.colors.accentBright else ArcluneTheme.colors.textMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(24.dp)
                )
            }
            SongItemRow(
                song = song,
                onClick = { onPlaySong(song) },
                onLongClick = { onContextMenu(song) },
                onMoreClick = { onContextMenu(song) },
                isSelected = isCurrent,
                isPlaying = isPlaying && isCurrent,
                isDownloaded = song.isDownloaded,
                modifier = Modifier.weight(1f)
            )
        }
    } else {
        ArtistUnplayableTrackRow(
            title = entry.title,
            subtitle = entry.availabilityLabel ?: "Unavailable"
        )
    }
}

@Composable
private fun CompleteCatalogueSection(
    tracks: List<AlbumDetailTrackEntry>,
    expanded: Boolean,
    isLoadingMore: Boolean,
    hasMore: Boolean,
    loadMoreError: String?,
    currentPlayingSongId: String?,
    isPlaying: Boolean,
    onToggleExpand: () -> Unit,
    onPlaySong: (Song) -> Unit,
    onContextMenu: (Song) -> Unit,
    onLoadMore: () -> Unit
) {
    val isReducedMotion = ArcluneTheme.isReducedMotion
    val motion = ArcluneTheme.motion
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 18.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(ArcluneTheme.colors.secondaryBg, RoundedCornerShape(14.dp))
            .border(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
            .then(
                if (isReducedMotion) Modifier
                else Modifier.animateContentSize(animationSpec = motion.expandShort)
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .sizeIn(minHeight = 56.dp)
                .clickable(role = Role.Button) { onToggleExpand() }
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Complete Catalogue",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = ArcluneTheme.colors.textPrimary
                )
                val subtitle = if (hasMore) {
                    "${tracks.size}+ tracks loaded • Tap to browse all"
                } else {
                    "${tracks.size} tracks loaded • Tap to ${if (expanded) "collapse" else "browse all"}"
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = ArcluneTheme.colors.textSecondary
                )
            }
            Icon(
                imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = if (expanded) "Collapse catalogue" else "Expand catalogue",
                tint = ArcluneTheme.colors.accentBright
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = if (isReducedMotion) androidx.compose.animation.EnterTransition.None
            else expandVertically(tween(200, easing = EaseOutCubic)) + fadeIn(tween(160)),
            exit = if (isReducedMotion) androidx.compose.animation.ExitTransition.None
            else shrinkVertically(tween(200, easing = EaseOutCubic)) + fadeOut(tween(120))
        ) {
            Column(modifier = Modifier.padding(bottom = 8.dp)) {
                CrimsonHairline(color = ArcluneTheme.colors.border.copy(alpha = 0.4f))
                tracks.forEachIndexed { idx, entry ->
                    ArtistTrackEntryRow(
                        rank = idx + 1,
                        entry = entry,
                        currentPlayingSongId = currentPlayingSongId,
                        isPlaying = isPlaying,
                        onPlaySong = onPlaySong,
                        onContextMenu = onContextMenu
                    )
                }
                if (isLoadingMore || hasMore || loadMoreError != null) {
                    Box(modifier = Modifier.padding(horizontal = 12.dp)) {
                        ArtistTracksLoadMoreRow(
                            isLoading = isLoadingMore,
                            errorMessage = loadMoreError,
                            onLoadMore = onLoadMore
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RelatedArtistTile(name: String, artworkUrl: String?) {
    Column(
        modifier = Modifier.width(88.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        ArcluneArtwork(
            artworkUri = CollectionDetailSupport.parseUriOrNull(artworkUrl),
            contentDescription = "$name artwork",
            modifier = Modifier
                .size(80.dp)
                .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape),
            shape = CircleShape,
            targetSize = ARTWORK_THUMBNAIL_SIZE_PX
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = name,
            style = MaterialTheme.typography.bodySmall,
            color = ArcluneTheme.colors.textPrimary,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ArtistAlbumsLoadMoreTile(
    cardWidth: Dp,
    isLoading: Boolean,
    errorMessage: String?,
    onLoadMore: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(cardWidth)
            .clip(RoundedCornerShape(12.dp))
            .background(ArcluneTheme.colors.elevatedSurface.copy(alpha = 0.55f))
            .border(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        when {
            isLoading -> {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = ArcluneTheme.colors.accent
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Loading…",
                    style = MaterialTheme.typography.labelSmall,
                    color = ArcluneTheme.colors.textSecondary
                )
            }
            errorMessage != null -> {
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.labelSmall,
                    color = ArcluneTheme.colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(8.dp))
                ArcluneButton(
                    text = "Retry",
                    onClick = onLoadMore,
                    variant = ButtonVariant.SECONDARY,
                    size = ButtonSize.SMALL
                )
            }
            else -> {
                ArcluneButton(
                    text = "Load more",
                    onClick = onLoadMore,
                    variant = ButtonVariant.SECONDARY,
                    size = ButtonSize.SMALL
                )
            }
        }
    }
}

@Composable
private fun ArtistTracksLoadMoreRow(
    isLoading: Boolean,
    errorMessage: String?,
    onLoadMore: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(ArcluneTheme.colors.elevatedSurface.copy(alpha = 0.45f))
            .border(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        when {
            isLoading -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = ArcluneTheme.colors.accent
                    )
                    Text(
                        text = "Loading more tracks…",
                        style = MaterialTheme.typography.bodySmall,
                        color = ArcluneTheme.colors.textSecondary
                    )
                }
            }
            errorMessage != null -> {
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = ArcluneTheme.colors.textSecondary,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.width(12.dp))
                ArcluneButton(
                    text = "Retry",
                    onClick = onLoadMore,
                    variant = ButtonVariant.SECONDARY,
                    size = ButtonSize.SMALL
                )
            }
            else -> {
                Text(
                    text = "More tracks available",
                    style = MaterialTheme.typography.bodySmall,
                    color = ArcluneTheme.colors.textSecondary
                )
                ArcluneButton(
                    text = "Load more",
                    onClick = onLoadMore,
                    variant = ButtonVariant.SECONDARY,
                    size = ButtonSize.SMALL
                )
            }
        }
    }
}

@Composable
private fun ArtistUnplayableTrackRow(
    title: String,
    subtitle: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .sizeIn(minHeight = 52.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = ArcluneTheme.colors.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = ArcluneTheme.colors.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun buildArtistAboutFacts(state: ArtistDetailContentState.Loaded): List<CollectionMetadataFact> {
    val years = state.albums.map { it.year }.filter { it > 0 }
    val span = when {
        years.isEmpty() -> null
        years.min() == years.max() -> years.min().toString()
        else -> "${years.min()} – ${years.max()}"
    }
    return buildList {
        span?.let { add(CollectionMetadataFact("Catalogue Span", it)) }
        if (state.genres.isNotEmpty()) {
            add(CollectionMetadataFact("Genres", state.genres.take(4).joinToString(" • ")))
        }
        add(CollectionMetadataFact("Source", if (state.isRemoteCatalog) "Online Catalog" else "On Device"))
    }
}

private fun buildArtistJumpAnchors(
    hasPopular: Boolean,
    hasAlbums: Boolean,
    albumsStatus: ArtistSectionState,
    popularRowCount: Int,
    tracksStatus: ArtistSectionState,
    hasSingles: Boolean,
    hasCompilations: Boolean,
    hasAppearances: Boolean,
    hasCompleteCatalogue: Boolean,
    hasAbout: Boolean
): List<ArtistSectionAnchor> {
    val anchors = mutableListOf<ArtistSectionAnchor>()
    // index 0 = hero, index 1 = jump pills strip
    var cursor = 2
    if (hasPopular) {
        anchors += ArtistSectionAnchor("popular", "Popular", cursor)
        cursor += 1 // header
        cursor += when (tracksStatus) {
            is ArtistSectionState.Loading, is ArtistSectionState.Failed, is ArtistSectionState.Empty -> 1
            is ArtistSectionState.Unsupported -> 0
            is ArtistSectionState.Loaded -> popularRowCount
        }
    }
    if (hasAlbums) {
        anchors += ArtistSectionAnchor("albums", "Albums", cursor)
        cursor += 1 + when (albumsStatus) {
            is ArtistSectionState.Loaded -> 1
            else -> 1
        }
    }
    if (hasSingles) {
        anchors += ArtistSectionAnchor("singles", "Singles & EPs", cursor)
        cursor += 2
    }
    if (hasCompilations) {
        anchors += ArtistSectionAnchor("compilations", "Compilations", cursor)
        cursor += 2
    }
    if (hasAppearances) {
        anchors += ArtistSectionAnchor("appearances", "Appearances", cursor)
        cursor += 2
    }
    if (hasCompleteCatalogue) {
        anchors += ArtistSectionAnchor("catalogue", "All Songs", cursor)
        cursor += 1
    }
    if (hasAbout) {
        anchors += ArtistSectionAnchor("about", "About", cursor)
    }
    return anchors
}

internal fun buildArtistMetadataLine(
    albumCount: Int,
    trackCount: Int,
    totalDurationMs: Long
): String {
    val parts = buildList {
        add(if (albumCount == 1) "1 album" else "$albumCount albums")
        add(if (trackCount == 1) "1 track" else "$trackCount tracks")
        val durationLabel = TimeUtils.formatTotalDuration(totalDurationMs)
        if (durationLabel.isNotBlank()) add(durationLabel)
    }
    return parts.joinToString(" • ")
}

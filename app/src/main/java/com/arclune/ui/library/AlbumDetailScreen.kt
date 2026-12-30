package com.arclune.ui.library

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arclune.core.util.TimeUtils
import com.arclune.domain.model.Album
import com.arclune.domain.model.Song
import com.arclune.ui.components.ARTWORK_CAROUSEL_SIZE_PX
import com.arclune.ui.components.ARTWORK_HERO_SIZE_PX
import com.arclune.ui.components.ArcluneArtwork
import com.arclune.ui.components.ArcluneButton
import com.arclune.ui.components.ArcluneEmptyState
import com.arclune.ui.components.ArcluneHaptics
import com.arclune.ui.components.ArtworkVariant
import com.arclune.ui.components.ButtonSize
import com.arclune.ui.components.ButtonVariant
import com.arclune.ui.components.arclunePress
import com.arclune.ui.navigation.collectionSharedArtwork
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.theme.ArcluneThemeVariant
import com.arclune.ui.theme.ReducedMotionPolicy
import com.arclune.ui.theme.SketchAlbumHeroFrame
import com.arclune.ui.theme.rememberArtworkPalette

@Composable
fun AlbumDetailScreen(
    viewModel: AlbumDetailViewModel,
    currentPlayingSongId: String?,
    isPlaying: Boolean,
    onBack: () -> Unit = {},
    onArtistClick: (String) -> Unit = {},
    onAlbumClick: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val metrics = rememberCollectionDetailLayoutMetrics()
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val isReducedMotion = ArcluneTheme.isReducedMotion
    val motion = ArcluneTheme.motion

    val collapseRangePx = with(density) { if (metrics.compactButtons) 150.dp.toPx() else 240.dp.toPx() }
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

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            viewModel.refresh()
        }
    }

    val loadedState = uiState.contentState as? AlbumDetailContentState.Loaded
    val loadedAlbum = loadedState?.album
    val albumPalette = rememberArtworkPalette(loadedAlbum?.artworkUri)

    Box(modifier = modifier.fillMaxSize()) {
        if (loadedAlbum != null) {
            CollectionAtmosphericBackdrop(
                topColor = if (loadedAlbum.artworkUri != null) {
                    albumPalette.gradientTop
                } else {
                    ArcluneTheme.colors.deep.copy(alpha = 0.72f)
                },
                accentColor = if (loadedAlbum.artworkUri != null) {
                    albumPalette.dominantColor
                } else {
                    ArcluneTheme.colors.accent
                },
                height = if (metrics.compactButtons) 250.dp else 440.dp,
                artworkUri = loadedAlbum.artworkUri,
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
                    title = uiState.album?.title.orEmpty(),
                    showTitle = collapseMotion.showStickyBar,
                    collapseProgress = collapseMotion.progress,
                    onBack = onBack,
                    actions = {
                        if (loadedState != null) {
                            Box {
                                IconButton(
                                    onClick = { overflowExpanded = true },
                                    modifier = Modifier
                                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                        .semantics { contentDescription = "More album options" }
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
                                    if (loadedState.saveSupported) {
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = if (loadedState.isSaved) "Remove Bookmark" else "Bookmark Album",
                                                    color = ArcluneTheme.colors.textPrimary
                                                )
                                            },
                                            onClick = {
                                                overflowExpanded = false
                                                viewModel.toggleSaveAlbum()
                                            }
                                        )
                                    }
                                    loadedState.artistId?.takeIf { it.isNotBlank() }?.let { validArtistId ->
                                        DropdownMenuItem(
                                            text = { Text("Go to artist", color = ArcluneTheme.colors.textPrimary) },
                                            onClick = {
                                                overflowExpanded = false
                                                onArtistClick(validArtistId)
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
                    is AlbumDetailContentState.Loading -> {
                        Column(modifier = Modifier.fillMaxSize().padding(top = listTopInset)) {
                            Text(
                                text = "Finding album details…",
                                style = MaterialTheme.typography.bodySmall,
                                color = ArcluneTheme.colors.textSecondary,
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                            )
                            CollectionDetailSkeleton(
                                isCircularHero = false,
                                contentDescription = "Loading album details",
                                isReducedMotion = isReducedMotion
                            )
                        }
                    }

                    is AlbumDetailContentState.PermissionRequired -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState()),
                            contentAlignment = Alignment.Center
                        ) {
                            ArcluneEmptyState(
                                icon = Icons.Outlined.Folder,
                                title = "Audio Permission Required",
                                description = "ARCLUNE needs permission to read audio on your device to display this album.",
                                actionLabel = "Grant Access",
                                onAction = {
                                    val permission = viewModel.permissionManager.getRequiredAudioPermission()
                                    permissionLauncher.launch(permission)
                                }
                            )
                        }
                    }

                    is AlbumDetailContentState.Empty -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState()),
                            contentAlignment = Alignment.Center
                        ) {
                            ArcluneEmptyState(
                                icon = Icons.Outlined.Album,
                                title = "Album not found",
                                description = "This album may have been removed or has no playable tracks.",
                                actionLabel = "Refresh",
                                onAction = viewModel::refresh
                            )
                        }
                    }

                    is AlbumDetailContentState.Error -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState()),
                            contentAlignment = Alignment.Center
                        ) {
                            ArcluneEmptyState(
                                icon = Icons.Outlined.MusicNote,
                                title = "Unable to load album",
                                description = contentState.message,
                                actionLabel = "Retry",
                                onAction = viewModel::refresh
                            )
                        }
                    }

                    is AlbumDetailContentState.Loaded -> {
                        val discTrackCounts = remember(contentState.tracks) {
                            contentState.tracks
                                .filter { it.discNumber > 0 }
                                .groupingBy { it.discNumber }
                                .eachCount()
                        }
                        val showDiscHeaders = discTrackCounts.size > 1
                        val previewCount = remember(contentState.tracks) {
                            contentState.tracks.count { it.isPreviewOnly }
                        }
                        val noticeBannerText = contentState.incompleteTracklistNote
                            ?: if (previewCount > 0 && previewCount == contentState.tracks.size) {
                                "30s previews available"
                            } else null

                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = metrics.horizontalPadding),
                            contentPadding = PaddingValues(
                                top = listTopInset,
                                bottom = ArcluneTheme.spacing.large
                            )
                        ) {
                            item(key = "album_hero") {
                                AlbumHeroSection(
                                    album = contentState.album,
                                    trackCount = contentState.reportedTrackCount,
                                    playableCount = contentState.songs.size,
                                    totalDurationMs = contentState.totalDurationMs,
                                    artistId = contentState.artistId,
                                    releaseTypeLabel = contentState.releaseTypeLabel,
                                    editionTag = contentState.editionTag,
                                    isSaved = contentState.isSaved,
                                    isSaveUpdating = contentState.isSaveUpdating,
                                    saveSupported = contentState.saveSupported,
                                    saveError = contentState.saveError,
                                    metrics = metrics,
                                    collapseMotionProvider = { collapseMotion },
                                    ambientColor = albumPalette.dominantColor,
                                    onArtistClick = onArtistClick,
                                    onPlayAll = viewModel::playAll,
                                    onShuffleAll = viewModel::shuffleAll,
                                    onToggleSave = viewModel::toggleSaveAlbum
                                )
                            }

                            noticeBannerText?.let { note ->
                                item(key = "album_notice_banner") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(bottom = 10.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(ArcluneTheme.colors.secondaryBg, RoundedCornerShape(10.dp))
                                            .border(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                                            .padding(horizontal = 14.dp, vertical = 9.dp)
                                    ) {
                                        Text(
                                            text = note,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = ArcluneTheme.colors.textSecondary
                                        )
                                    }
                                }
                            }

                            item(key = "album_tracks_header") {
                                val displayedCount = if (contentState.tracks.isNotEmpty()) {
                                    contentState.tracks.size
                                } else {
                                    contentState.reportedTrackCount
                                }
                                val tracksLabel = if (displayedCount == 1) "1 track" else "$displayedCount tracks"
                                CollectionDetailSectionHeader(
                                    title = "Tracks",
                                    trailing = tracksLabel
                                )
                            }

                            itemsIndexed(
                                items = contentState.tracks,
                                key = { _, entry -> entry.key }
                            ) { index, entry ->
                                val prevDisc = if (index > 0) contentState.tracks[index - 1].discNumber else null
                                val needsDiscHeader = showDiscHeaders &&
                                    entry.discNumber > 0 &&
                                    entry.discNumber != prevDisc
                                Column {
                                    if (needsDiscHeader) {
                                        DiscSectionHeader(
                                            discNumber = entry.discNumber,
                                            trackCount = discTrackCounts[entry.discNumber] ?: 0
                                        )
                                    }
                                    val song = entry.song
                                    val isCurrent = song != null && currentPlayingSongId == song.id.value
                                    val displayArtist = entry.artist.takeIf {
                                        it.isNotBlank() && !it.equals(contentState.album.artist, ignoreCase = true)
                                    }
                                    AlbumTrackRow(
                                        trackIndex = index + 1,
                                        title = entry.title,
                                        trackNumber = entry.trackNumber,
                                        durationMs = entry.durationMs,
                                        featuredArtist = displayArtist,
                                        isPlayable = entry.isPlayable && song != null,
                                        isDownloaded = song?.isDownloaded == true,
                                        availabilityBadge = when {
                                            !entry.isPlayable -> entry.availabilityLabel ?: "Unavailable"
                                            entry.isPreviewOnly -> "Preview"
                                            else -> null
                                        },
                                        isSelected = isCurrent,
                                        isPlaying = isPlaying && isCurrent,
                                        onClick = { if (song != null) viewModel.playSong(song) },
                                        onLongClick = { if (song != null) contextMenuSong = song },
                                        onMoreClick = { if (song != null) contextMenuSong = song }
                                    )
                                }
                            }

                            if (contentState.isLoadingMoreTracks || contentState.hasMoreTracks || contentState.tracksLoadMoreError != null) {
                                item(key = "album_tracks_load_more") {
                                    AlbumTracksLoadMoreRow(
                                        isLoading = contentState.isLoadingMoreTracks,
                                        errorMessage = contentState.tracksLoadMoreError,
                                        onLoadMore = viewModel::loadMoreTracks
                                    )
                                }
                            }

                            val releaseFacts = buildReleaseFacts(contentState)
                            if (releaseFacts.isNotEmpty()) {
                                item(key = "album_release_footer") {
                                    EditorialMetadataBlock(
                                        title = "RELEASE INFORMATION",
                                        bio = null,
                                        facts = releaseFacts
                                    )
                                }
                            }

                            if (contentState.alternateEditions.isNotEmpty()) {
                                item(key = "album_alternate_editions_header") {
                                    CollectionDetailSectionHeader(
                                        title = "Other Editions",
                                        trailing = "${contentState.alternateEditions.size}"
                                    )
                                }
                                item(key = "album_alternate_editions_row") {
                                    LazyRow(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 8.dp, bottom = 12.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        items(
                                            items = contentState.alternateEditions,
                                            key = { it.id.value }
                                        ) { edition ->
                                            val subtitle = CollectionDetailSupport.buildReleaseCardSubtitle(
                                                year = edition.year,
                                                typeLabel = if (edition.songCount == 1) "1 track" else "${edition.songCount} tracks"
                                            )
                                            DiscographyCard(
                                                album = edition,
                                                subtitle = subtitle,
                                                cardWidth = 132.dp,
                                                clickable = true,
                                                onClick = { onAlbumClick(edition.id.value) }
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

            CollectionDetailSongDialogs(
                contextMenuSong = contextMenuSong,
                onDismissContextMenu = { contextMenuSong = null },
                actionHost = viewModel
            )
        }
    }
}

@Composable
private fun AlbumHeroSection(
    album: Album,
    trackCount: Int,
    playableCount: Int,
    totalDurationMs: Long,
    artistId: String?,
    releaseTypeLabel: String,
    editionTag: String?,
    isSaved: Boolean,
    isSaveUpdating: Boolean,
    saveSupported: Boolean,
    saveError: String?,
    metrics: CollectionDetailLayoutMetrics,
    collapseMotionProvider: () -> ReducedMotionPolicy.HeroCollapseMotionState,
    ambientColor: Color,
    onArtistClick: (String) -> Unit,
    onPlayAll: () -> Unit,
    onShuffleAll: () -> Unit,
    onToggleSave: () -> Unit,
    modifier: Modifier = Modifier
) {
    val metadataLine = remember(album.year, trackCount, totalDurationMs, editionTag) {
        val base = buildAlbumMetadataLine(
            year = album.year,
            trackCount = trackCount,
            totalDurationMs = totalDurationMs
        )
        if (!editionTag.isNullOrBlank()) "$base • $editionTag" else base
    }
    val heroParallaxModifier = if (metrics.useHorizontalHero) {
        Modifier
    } else {
        Modifier.graphicsLayer {
            val m = collapseMotionProvider()
            translationY = m.artworkTranslationPx
            scaleX = m.artworkScale
            scaleY = m.artworkScale
            alpha = m.artworkAlpha
        }
    }
    val titleFadeModifier = if (metrics.useHorizontalHero) {
        Modifier
    } else {
        Modifier.graphicsLayer {
            alpha = collapseMotionProvider().heroTitleAlpha
        }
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
            AlbumHeroArtwork(
                albumId = album.id.value,
                artworkUri = album.artworkUri,
                albumTitle = album.title,
                size = metrics.albumArtworkSize,
                ambientColor = ambientColor,
                modifier = heroParallaxModifier
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(columnSpacing)
            ) {
                if (!metrics.compactButtons) {
                    val eyebrow = when (releaseTypeLabel) {
                        "Single", "EP" -> releaseTypeLabel.uppercase()
                        else -> "ALBUM"
                    }
                    Text(
                        text = eyebrow,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            letterSpacing = 2.2.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = ArcluneTheme.colors.accent
                    )
                }
                Text(
                    text = album.title,
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontSize = if (metrics.compactButtons) 20.sp else 26.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = ArcluneTheme.colors.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = titleFadeModifier
                )
                AlbumArtistAttribution(
                    artistName = album.artist,
                    artistId = artistId,
                    centered = false,
                    onArtistClick = onArtistClick
                )
                CollectionMetadataLine(text = metadataLine)
                Spacer(modifier = Modifier.height(if (metrics.compactButtons) 2.dp else 6.dp))
                CollectionActionGroup(
                    enabled = playableCount > 0,
                    compact = metrics.compactButtons,
                    centered = false,
                    onPlayAll = onPlayAll,
                    onShuffleAll = onShuffleAll,
                    saveFollowState = if (saveSupported) isSaved else null,
                    isSaveFollowBusy = isSaveUpdating,
                    onToggleSaveFollow = if (saveSupported) onToggleSave else null,
                    saveFollowActiveIcon = Icons.Filled.Bookmark,
                    saveFollowInactiveIcon = Icons.Outlined.BookmarkBorder,
                    saveFollowActiveLabel = "Bookmarked ${album.title}",
                    saveFollowInactiveLabel = "Bookmark ${album.title}"
                )
                if (!saveError.isNullOrBlank()) {
                    Text(
                        text = saveError,
                        style = MaterialTheme.typography.bodySmall,
                        color = ArcluneTheme.colors.error
                    )
                }
            }
        }
    } else {
        val coverSize = (metrics.albumArtworkSize + 16.dp).coerceAtLeast(240.dp)
        Column(
            modifier = modifier
                .fillMaxWidth()
                .padding(top = ArcluneTheme.spacing.small, bottom = ArcluneTheme.spacing.medium),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AlbumHeroArtwork(
                albumId = album.id.value,
                artworkUri = album.artworkUri,
                albumTitle = album.title,
                size = coverSize,
                ambientColor = ambientColor,
                modifier = heroParallaxModifier
            )
            Spacer(modifier = Modifier.height(20.dp))
            val eyebrow = when (releaseTypeLabel) {
                "Single", "EP" -> releaseTypeLabel.uppercase()
                else -> "ALBUM"
            }
            Text(
                text = eyebrow,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    letterSpacing = 2.4.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                color = ArcluneTheme.colors.accent
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = album.title,
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontSize = 27.sp,
                    lineHeight = 32.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = ArcluneTheme.colors.textPrimary,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = titleFadeModifier
            )
            Spacer(modifier = Modifier.height(8.dp))
            AlbumArtistAttribution(
                artistName = album.artist,
                artistId = artistId,
                centered = true,
                onArtistClick = onArtistClick
            )
            Spacer(modifier = Modifier.height(6.dp))
            CollectionMetadataLine(
                text = metadataLine,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(18.dp))
            CollectionActionGroup(
                enabled = playableCount > 0,
                compact = false,
                centered = true,
                onPlayAll = onPlayAll,
                onShuffleAll = onShuffleAll,
                saveFollowState = if (saveSupported) isSaved else null,
                isSaveFollowBusy = isSaveUpdating,
                onToggleSaveFollow = if (saveSupported) onToggleSave else null,
                saveFollowActiveIcon = Icons.Filled.Bookmark,
                saveFollowInactiveIcon = Icons.Outlined.BookmarkBorder,
                saveFollowActiveLabel = "Bookmarked ${album.title}",
                saveFollowInactiveLabel = "Bookmark ${album.title}"
            )
            if (!saveError.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = saveError,
                    style = MaterialTheme.typography.bodySmall,
                    color = ArcluneTheme.colors.error,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun AlbumHeroArtwork(
    albumId: String,
    artworkUri: Uri?,
    albumTitle: String,
    size: Dp,
    ambientColor: Color,
    modifier: Modifier = Modifier
) {
    val isSketch = ArcluneTheme.config.variant == ArcluneThemeVariant.SKETCH
    val artworkShape = RoundedCornerShape(16.dp)
    val semanticsModifier = modifier
        .size(size)
        .collectionSharedArtwork(
            kind = "album",
            artworkKey = artworkUri?.let { "${albumId}|$it" },
            shape = artworkShape
        )
        .semantics { contentDescription = "$albumTitle artwork" }

    when {
        isSketch -> {
            SketchAlbumHeroFrame(modifier = semanticsModifier) {
                ArcluneArtwork(
                    artworkUri = artworkUri,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    shape = artworkShape,
                    iconSize = 60.dp,
                    targetSize = ARTWORK_HERO_SIZE_PX,
                    variant = ArtworkVariant.STANDARD,
                    placeholderTargetSize = ARTWORK_CAROUSEL_SIZE_PX
                )
            }
        }
        artworkUri == null -> {
            Box(
                modifier = semanticsModifier
                    .clip(artworkShape)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                ArcluneTheme.colors.deep.copy(alpha = 0.85f),
                                ArcluneTheme.colors.elevatedSurface
                            )
                        )
                    )
                    .border(1.dp, Color.White.copy(alpha = 0.14f), artworkShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Album,
                    contentDescription = null,
                    tint = ArcluneTheme.colors.accentBright.copy(alpha = 0.72f),
                    modifier = Modifier.size(64.dp)
                )
            }
        }
        else -> {
            ArcluneArtwork(
                artworkUri = artworkUri,
                contentDescription = null,
                modifier = semanticsModifier
                    .shadow(
                        elevation = 18.dp,
                        shape = artworkShape,
                        ambientColor = ambientColor.copy(alpha = 0.65f),
                        spotColor = Color.Black.copy(alpha = 0.7f)
                    )
                    .border(1.dp, Color.White.copy(alpha = 0.16f), artworkShape),
                shape = artworkShape,
                iconSize = 64.dp,
                targetSize = ARTWORK_HERO_SIZE_PX,
                variant = ArtworkVariant.STANDARD,
                placeholderTargetSize = ARTWORK_CAROUSEL_SIZE_PX
            )
        }
    }
}

@Composable
private fun AlbumArtistAttribution(
    artistName: String,
    artistId: String?,
    centered: Boolean,
    onArtistClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val validArtistId = artistId?.takeIf { it.isNotBlank() }
    if (validArtistId == null) {
        Text(
            text = artistName,
            style = MaterialTheme.typography.titleMedium,
            color = ArcluneTheme.colors.textSecondary,
            textAlign = if (centered) TextAlign.Center else TextAlign.Start,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = modifier
        )
    } else {
        val haptic = LocalHapticFeedback.current
        val interactionSource = remember { MutableInteractionSource() }
        val pillShape = RoundedCornerShape(999.dp)
        Row(
            modifier = modifier
                .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                .arclunePress(interactionSource = interactionSource, pressedScale = 0.97f)
                .clip(pillShape)
                .background(ArcluneTheme.colors.elevatedSurface.copy(alpha = 0.72f), pillShape)
                .border(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.58f), pillShape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onClick = {
                        ArcluneHaptics.click(haptic)
                        onArtistClick(validArtistId)
                    }
                )
                .semantics(mergeDescendants = true) {
                    contentDescription = "View artist $artistName"
                    role = Role.Button
                }
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = artistName,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = ArcluneTheme.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = ArcluneTheme.colors.accent,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AlbumTrackRow(
    trackIndex: Int,
    title: String,
    trackNumber: Int,
    durationMs: Long,
    featuredArtist: String?,
    isPlayable: Boolean,
    isDownloaded: Boolean,
    availabilityBadge: String?,
    isSelected: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isReducedMotion = ArcluneTheme.isReducedMotion
    val rowShape = RoundedCornerShape(12.dp)
    val interactionSource = remember { MutableInteractionSource() }
    val stateText = when {
        !isPlayable -> availabilityBadge ?: "Unavailable"
        isPlaying -> "Playing"
        isSelected -> "Selected"
        isDownloaded -> "Downloaded"
        availabilityBadge != null -> availabilityBadge
        else -> null
    }
    val targetRowBg = when {
        !isPlayable -> Color.Transparent
        isPlaying -> ArcluneTheme.colors.deep.copy(alpha = 0.36f)
        isSelected -> ArcluneTheme.colors.elevatedSurface.copy(alpha = 0.72f)
        else -> Color.Transparent
    }
    val rowBackground by animateColorAsState(
        targetValue = targetRowBg,
        animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 120, easing = FastOutSlowInEasing),
        label = "albumTrackRowBg"
    )
    val borderModifier = if (isPlayable && (isSelected || isPlaying)) {
        Modifier.border(
            width = 1.dp,
            color = ArcluneTheme.colors.accent.copy(alpha = if (isPlaying) 0.45f else 0.25f),
            shape = rowShape
        )
    } else {
        Modifier
    }

    val displayNumber = (trackNumber.takeIf { it > 0 } ?: trackIndex)
        .toString()
        .padStart(2, '0')

    val interactiveModifier = if (isPlayable) {
        Modifier
            .arclunePress(interactionSource = interactionSource, pressedScale = 0.985f)
            .clip(rowShape)
            .background(rowBackground, rowShape)
            .then(borderModifier)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick
            )
    } else {
        Modifier
            .clip(rowShape)
            .background(rowBackground, rowShape)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .sizeIn(minHeight = 56.dp)
            .then(interactiveModifier)
            .semantics {
                if (stateText != null) stateDescription = stateText
            }
            .padding(start = 8.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isPlayable && (isSelected || isPlaying)) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(24.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(ArcluneTheme.colors.accent)
            )
            Spacer(modifier = Modifier.width(6.dp))
        }

        Box(
            modifier = Modifier.width(if (isPlayable && (isSelected || isPlaying)) 28.dp else 36.dp),
            contentAlignment = Alignment.Center
        ) {
            when {
                isPlaying -> {
                    Icon(
                        imageVector = Icons.Filled.GraphicEq,
                        contentDescription = null,
                        tint = ArcluneTheme.colors.accentBright,
                        modifier = Modifier.size(18.dp)
                    )
                }
                isSelected -> {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        tint = ArcluneTheme.colors.accent,
                        modifier = Modifier.size(18.dp)
                    )
                }
                else -> {
                    Text(
                        text = displayNumber,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.Medium,
                            fontFeatureSettings = "tnum"
                        ),
                        color = ArcluneTheme.colors.textMuted.copy(alpha = if (isPlayable) 1f else 0.55f),
                        maxLines = 1
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(10.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = if (isPlayable && (isSelected || isPlaying)) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = when {
                    !isPlayable -> ArcluneTheme.colors.textMuted
                    isPlaying -> ArcluneTheme.colors.accentBright
                    else -> ArcluneTheme.colors.textPrimary
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val subtitleText = listOfNotNull(
                featuredArtist?.takeIf { it.isNotBlank() },
                availabilityBadge?.takeIf { it.isNotBlank() }
            ).joinToString(" • ")
            if (subtitleText.isNotBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitleText,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isPlayable) ArcluneTheme.colors.textSecondary else ArcluneTheme.colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (durationMs > 0) {
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = TimeUtils.formatDuration(durationMs),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFeatureSettings = "tnum"
                ),
                color = if (isPlayable && (isSelected || isPlaying)) ArcluneTheme.colors.textSecondary else ArcluneTheme.colors.textMuted
            )
        }

        if (isPlayable) {
            IconButton(
                onClick = onMoreClick,
                modifier = Modifier
                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                    .semantics { contentDescription = "More options for $title" }
            ) {
                Icon(
                    imageVector = Icons.Outlined.MoreVert,
                    contentDescription = null,
                    tint = ArcluneTheme.colors.textMuted
                )
            }
        } else {
            Spacer(modifier = Modifier.width(12.dp))
        }
    }
}

private fun buildReleaseFacts(state: AlbumDetailContentState.Loaded): List<CollectionMetadataFact> {
    return buildList {
        val dateDisplay = state.releaseDate?.takeIf { it.isNotBlank() }
            ?: state.album.year.takeIf { it > 0 }?.toString()
        dateDisplay?.let { add(CollectionMetadataFact("Released", it)) }

        val runtime = TimeUtils.formatTotalDuration(state.totalDurationMs)
        val editionDetail = buildList {
            add(state.releaseTypeLabel)
            add(if (state.reportedTrackCount == 1) "1 track" else "${state.reportedTrackCount} tracks")
            if (runtime.isNotBlank()) add(runtime)
        }.joinToString(" • ")
        add(CollectionMetadataFact("Edition", editionDetail))

        if (state.genres.isNotEmpty()) {
            add(CollectionMetadataFact("Genres", state.genres.take(4).joinToString(" • ")))
        }
        if (state.contributorCredits.isNotEmpty()) {
            add(CollectionMetadataFact("Featured", state.contributorCredits.take(4).joinToString(", ")))
        }
        val sourceText = buildList {
            if (!state.isRemoteCatalog) add("On Device") else add("Online Catalog")
            if (state.downloadedCount > 0) add("${state.downloadedCount} downloaded")
        }.joinToString(" • ")
        if (sourceText.isNotBlank()) {
            add(CollectionMetadataFact("Source", sourceText))
        }
    }
}

internal fun buildAlbumMetadataLine(
    year: Int,
    trackCount: Int,
    totalDurationMs: Long
): String {
    val parts = buildList {
        if (year > 0) add(year.toString())
        add(if (trackCount == 1) "1 track" else "$trackCount tracks")
        val durationLabel = TimeUtils.formatTotalDuration(totalDurationMs)
        if (durationLabel.isNotBlank()) add(durationLabel)
    }
    return parts.joinToString(" • ")
}

@Composable
private fun AlbumTracksLoadMoreRow(
    isLoading: Boolean,
    errorMessage: String?,
    onLoadMore: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp)
            .padding(horizontal = 4.dp),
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

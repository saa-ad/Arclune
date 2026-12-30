package com.arclune.ui.bookmarks

import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.SubcomposeAsyncImage
import com.arclune.core.util.TimeUtils
import com.arclune.domain.model.BookmarkCounts
import com.arclune.domain.model.BookmarkFilter
import com.arclune.domain.model.BookmarkItem
import com.arclune.domain.model.BookmarkSort
import com.arclune.domain.model.BookmarkType
import com.arclune.domain.provider.ProviderFormatter
import com.arclune.ui.components.ArclunePullToRefreshBox
import com.arclune.ui.components.EmptyState
import com.arclune.ui.components.PlaylistCoverArt
import com.arclune.ui.components.SongListSkeleton
import com.arclune.ui.components.TopEdgeFadeScrim
import com.arclune.ui.library.CollectionAtmosphericBackdrop
import com.arclune.ui.library.CollectionDetailCenteredBox
import com.arclune.ui.library.CollectionDetailTopBar
import com.arclune.ui.library.rememberCollectionDetailLayoutMetrics
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.theme.ReducedMotionPolicy
import com.arclune.ui.theme.rememberArtworkPalette

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookmarksScreen(
    viewModel: BookmarksViewModel,
    currentPlayingSongId: String?,
    isPlaying: Boolean,
    onNavigateBack: () -> Unit = {},
    onNavigateToDiscover: () -> Unit = {},
    onAlbumClick: (String) -> Unit = {},
    onArtistClick: (String) -> Unit = {},
    onPlaylistClick: (Long) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val metrics = rememberCollectionDetailLayoutMetrics()
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val isReducedMotion = ArcluneTheme.isReducedMotion
    val motion = ArcluneTheme.motion
    var sortMenuExpanded by remember { mutableStateOf(false) }

    val collapseRangePx = with(density) { if (metrics.compactButtons) 140.dp.toPx() else 210.dp.toPx() }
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

    val heroPalette = rememberArtworkPalette(uiState.heroArtworkUri)

    Box(modifier = modifier.fillMaxSize()) {
        CollectionAtmosphericBackdrop(
            topColor = if (uiState.heroArtworkUri != null) {
                heroPalette.gradientTop
            } else {
                ArcluneTheme.colors.deep.copy(alpha = 0.72f)
            },
            accentColor = if (uiState.heroArtworkUri != null) {
                heroPalette.dominantColor
            } else {
                ArcluneTheme.colors.accent
            },
            height = if (metrics.compactButtons) 240.dp else 400.dp,
            artworkUri = uiState.heroArtworkUri,
            collapseMotionProvider = { collapseMotion },
            modifier = Modifier.align(Alignment.TopCenter)
        )

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            topBar = {
                CollectionDetailTopBar(
                    title = "Bookmarks",
                    showTitle = collapseMotion.showStickyBar,
                    onBack = onNavigateBack,
                    actions = {
                        Box {
                            IconButton(
                                onClick = { sortMenuExpanded = !sortMenuExpanded },
                                modifier = Modifier
                                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                    .semantics { contentDescription = "Sort bookmarks" }
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.Sort,
                                    contentDescription = null,
                                    tint = ArcluneTheme.colors.textPrimary
                                )
                            }
                            DropdownMenu(
                                expanded = sortMenuExpanded,
                                onDismissRequest = { sortMenuExpanded = false },
                                containerColor = ArcluneTheme.colors.cardSurface
                            ) {
                                BookmarkSort.entries.forEach { sort ->
                                    DropdownMenuItem(
                                        leadingIcon = {
                                            if (uiState.selectedSort == sort) {
                                                Icon(
                                                    imageVector = Icons.Outlined.Check,
                                                    contentDescription = null,
                                                    tint = ArcluneTheme.colors.accent
                                                )
                                            }
                                        },
                                        text = {
                                            Text(
                                                text = sort.label,
                                                color = if (uiState.selectedSort == sort) {
                                                    ArcluneTheme.colors.accent
                                                } else {
                                                    ArcluneTheme.colors.textPrimary
                                                }
                                            )
                                        },
                                        onClick = {
                                            if (sortMenuExpanded) {
                                                sortMenuExpanded = false
                                                viewModel.selectSort(sort)
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                )
            }
        ) { innerPadding ->
            CollectionDetailCenteredBox(
                paddingValues = innerPadding,
                maxWidth = metrics.effectiveMaxWidth
            ) {
                when {
                    uiState.isLoading -> {
                        SongListSkeleton(
                            count = 6,
                            modifier = Modifier.padding(top = 16.dp)
                        )
                    }
                    uiState.error != null -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            EmptyState(
                                icon = Icons.Outlined.BookmarkBorder,
                                title = "Unable to load bookmarks",
                                description = uiState.error ?: "Something went wrong.",
                                actionLabel = "Retry",
                                onAction = viewModel::refresh
                            )
                        }
                    }
                    else -> {
                        ArclunePullToRefreshBox(
                            isRefreshing = uiState.isRefreshing,
                            onRefresh = viewModel::refresh,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = metrics.horizontalPadding),
                                contentPadding = PaddingValues(bottom = ArcluneTheme.spacing.large)
                            ) {
                                item(key = "bookmarks_hero") {
                                    BookmarksHeroHeader(
                                        counts = uiState.counts,
                                        collageArtworks = uiState.collageArtworks,
                                        ambientColor = heroPalette.dominantColor,
                                        hasPlayableSongs = uiState.allItems.any {
                                            it.type == BookmarkType.SONG && it.hydratedSong != null
                                        },
                                        collapseMotionProvider = { collapseMotion },
                                        onPlaySongs = viewModel::playAllSongs
                                    )
                                }

                                item(key = "bookmarks_filter_rail") {
                                    BookmarksFilterRail(
                                        selectedFilter = uiState.selectedFilter,
                                        counts = uiState.counts,
                                        selectedSort = uiState.selectedSort,
                                        onSelectFilter = viewModel::selectFilter,
                                        onOpenSort = { sortMenuExpanded = true }
                                    )
                                }

                                if (uiState.visibleItems.isEmpty()) {
                                    item(key = "bookmarks_empty") {
                                        val (title, description) = emptyCopyFor(uiState.selectedFilter)
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = ArcluneTheme.spacing.large)
                                        ) {
                                            EmptyState(
                                                icon = Icons.Outlined.BookmarkBorder,
                                                title = title,
                                                description = description,
                                                actionLabel = "Explore Discover",
                                                onAction = onNavigateToDiscover
                                            )
                                        }
                                    }
                                } else {
                                    items(
                                        items = uiState.visibleItems,
                                        key = { it.bookmarkKey }
                                    ) { item ->
                                        when (item.type) {
                                            BookmarkType.SONG -> BookmarkedSongRow(
                                                item = item,
                                                isCurrent = item.hydratedSong?.id?.value == currentPlayingSongId,
                                                isPlaying = isPlaying && item.hydratedSong?.id?.value == currentPlayingSongId,
                                                showTypePill = uiState.selectedFilter == BookmarkFilter.ALL,
                                                onClick = { viewModel.playSongBookmark(item) },
                                                onRemoveBookmark = { viewModel.removeBookmark(item) }
                                            )
                                            BookmarkType.ALBUM -> BookmarkedAlbumRow(
                                                item = item,
                                                showTypePill = uiState.selectedFilter == BookmarkFilter.ALL,
                                                onClick = {
                                                    if (item.routeToken.isNotBlank()) {
                                                        onAlbumClick(item.routeToken)
                                                    }
                                                },
                                                onRemoveBookmark = { viewModel.removeBookmark(item) }
                                            )
                                            BookmarkType.ARTIST -> BookmarkedArtistRow(
                                                item = item,
                                                showTypePill = uiState.selectedFilter == BookmarkFilter.ALL,
                                                onClick = {
                                                    if (item.routeToken.isNotBlank()) {
                                                        onArtistClick(item.routeToken)
                                                    }
                                                },
                                                onRemoveBookmark = { viewModel.removeBookmark(item) }
                                            )
                                            BookmarkType.PLAYLIST -> BookmarkedPlaylistRow(
                                                item = item,
                                                showTypePill = uiState.selectedFilter == BookmarkFilter.ALL,
                                                onClick = {
                                                    item.routeToken.toLongOrNull()?.let(onPlaylistClick)
                                                },
                                                onRemoveBookmark = { viewModel.removeBookmark(item) }
                                            )
                                        }
                                    }
                                }
                            }
                            TopEdgeFadeScrim(
                                modifier = Modifier.align(Alignment.TopCenter),
                                height = 16.dp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BookmarksHeroHeader(
    counts: BookmarkCounts,
    collageArtworks: List<Uri>,
    ambientColor: Color,
    hasPlayableSongs: Boolean,
    collapseMotionProvider: () -> ReducedMotionPolicy.HeroCollapseMotionState,
    onPlaySongs: () -> Unit
) {
    val coverShape = RoundedCornerShape(18.dp)
    val breakdown = remember(counts) {
        buildList {
            if (counts.songs > 0) add(if (counts.songs == 1) "1 song" else "${counts.songs} songs")
            if (counts.albums > 0) add(if (counts.albums == 1) "1 album" else "${counts.albums} albums")
            if (counts.artists > 0) add(if (counts.artists == 1) "1 artist" else "${counts.artists} artists")
            if (counts.playlists > 0) add(if (counts.playlists == 1) "1 playlist" else "${counts.playlists} playlists")
        }.joinToString(" • ")
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = ArcluneTheme.spacing.small, bottom = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(164.dp)
                .graphicsLayer {
                    val m = collapseMotionProvider()
                    translationY = m.artworkTranslationPx
                    scaleX = m.artworkScale
                    scaleY = m.artworkScale
                    alpha = m.artworkAlpha
                }
                .shadow(
                    elevation = 16.dp,
                    shape = coverShape,
                    ambientColor = ambientColor.copy(alpha = 0.42f),
                    spotColor = ambientColor.copy(alpha = 0.50f)
                )
                .clip(coverShape)
                .background(ArcluneTheme.colors.secondaryBg, coverShape)
                .border(1.dp, Color.White.copy(alpha = 0.10f), coverShape),
            contentAlignment = Alignment.Center
        ) {
            PlaylistCoverArt(
                coverPath = null,
                collageArtworks = collageArtworks,
                contentDescription = "Bookmarks collection artwork",
                modifier = Modifier.fillMaxSize(),
                fallback = {
                    Icon(
                        imageVector = Icons.Filled.Bookmark,
                        contentDescription = null,
                        tint = ArcluneTheme.colors.accent,
                        modifier = Modifier.size(56.dp)
                    )
                }
            )
        }

        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "UNIFIED LIBRARY",
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                letterSpacing = 2.4.sp,
                fontWeight = FontWeight.SemiBold
            ),
            color = ArcluneTheme.colors.accent
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Bookmarks",
            style = MaterialTheme.typography.headlineMedium.copy(
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold
            ),
            color = ArcluneTheme.colors.textPrimary,
            textAlign = TextAlign.Center,
            modifier = Modifier.graphicsLayer {
                alpha = collapseMotionProvider().heroTitleAlpha
            }
        )
        Spacer(modifier = Modifier.height(4.dp))
        val totalLabel = when (counts.all) {
            0 -> "No saved items yet"
            1 -> "1 saved item"
            else -> "${counts.all} saved items"
        }
        Text(
            text = if (breakdown.isNotBlank()) "$totalLabel • $breakdown" else totalLabel,
            style = MaterialTheme.typography.bodySmall,
            color = ArcluneTheme.colors.textSecondary,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        if (hasPlayableSongs) {
            Spacer(modifier = Modifier.height(14.dp))
            Surface(
                onClick = onPlaySongs,
                shape = RoundedCornerShape(12.dp),
                color = ArcluneTheme.colors.accent,
                modifier = Modifier.sizeIn(minWidth = 148.dp, minHeight = 46.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Play Songs",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White
                    )
                }
            }
        }
    }
}

@Composable
private fun BookmarksFilterRail(
    selectedFilter: BookmarkFilter,
    counts: BookmarkCounts,
    selectedSort: BookmarkSort,
    onSelectFilter: (BookmarkFilter) -> Unit,
    onOpenSort: () -> Unit
) {
    val isReducedMotion = ArcluneTheme.isReducedMotion
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BookmarkFilter.entries.forEach { filter ->
                val count = counts.countFor(filter)
                val isSelected = selectedFilter == filter
                val fillColor by animateColorAsState(
                    targetValue = if (isSelected) {
                        ArcluneTheme.colors.accent
                    } else {
                        ArcluneTheme.colors.elevatedSurface.copy(alpha = 0.65f)
                    },
                    animationSpec = if (isReducedMotion) snap() else tween(160, easing = EaseOutCubic),
                    label = "bookmarkFilterFill"
                )
                val textColor by animateColorAsState(
                    targetValue = if (isSelected) Color.White else ArcluneTheme.colors.textSecondary,
                    animationSpec = if (isReducedMotion) snap() else tween(160, easing = EaseOutCubic),
                    label = "bookmarkFilterText"
                )
                Box(
                    modifier = Modifier
                        .sizeIn(minWidth = 48.dp, minHeight = 42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(fillColor)
                        .border(
                            1.dp,
                            if (isSelected) ArcluneTheme.colors.accentBright.copy(alpha = 0.7f)
                            else ArcluneTheme.colors.border.copy(alpha = 0.45f),
                            RoundedCornerShape(12.dp)
                        )
                        .clickable { onSelectFilter(filter) }
                        .semantics {
                            contentDescription = "${filter.label}, $count"
                            selected = isSelected
                            role = Role.Tab
                        }
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${filter.label} · $count",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontSize = 13.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = textColor,
                        maxLines = 1
                    )
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            val activeCount = counts.countFor(selectedFilter)
            Text(
                text = if (activeCount == 1) "1 item" else "$activeCount items",
                style = MaterialTheme.typography.labelMedium,
                color = ArcluneTheme.colors.textSecondary
            )
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button, onClick = onOpenSort)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.Sort,
                    contentDescription = null,
                    tint = ArcluneTheme.colors.accent,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = selectedSort.label,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = ArcluneTheme.colors.textPrimary,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun BookmarkedSongRow(
    item: BookmarkItem,
    isCurrent: Boolean,
    isPlaying: Boolean,
    showTypePill: Boolean,
    onClick: () -> Unit,
    onRemoveBookmark: () -> Unit
) {
    val canPlay = item.hydratedSong != null
    val durationLabel = if (item.durationMs > 0L) TimeUtils.formatDuration(item.durationMs) else null
    val subtitle = buildString {
        append(item.subtitle.ifBlank { "Unknown Artist" })
        if (!item.isAvailable) append(" • Unavailable offline")
        else if (durationLabel != null) append(" • $durationLabel")
    }
    BookmarkRowShell(
        title = item.title,
        subtitle = subtitle,
        typeLabel = if (showTypePill) "Song" else null,
        isHighlighted = isCurrent,
        onClick = if (canPlay) onClick else null,
        onRemoveBookmark = onRemoveBookmark,
        artwork = {
            BookmarkArtworkThumbnail(
                artworkUrl = item.artworkUrl,
                isCircular = false,
                fallbackIcon = Icons.Outlined.MusicNote,
                contentDescription = item.title
            )
        },
        trailingStatus = {
            if (isPlaying) {
                Icon(
                    imageVector = Icons.Outlined.GraphicEq,
                    contentDescription = "Playing",
                    tint = ArcluneTheme.colors.accent,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    )
}

@Composable
private fun BookmarkedAlbumRow(
    item: BookmarkItem,
    showTypePill: Boolean,
    onClick: () -> Unit,
    onRemoveBookmark: () -> Unit
) {
    val subtitle = buildList {
        item.subtitle.takeIf { it.isNotBlank() }?.let(::add)
        item.releaseType?.takeIf { it.isNotBlank() }?.let(::add)
        if (item.year > 0) add(item.year.toString())
        if (item.trackCount > 0) add(if (item.trackCount == 1) "1 track" else "${item.trackCount} tracks")
    }.joinToString(" • ").ifBlank { "Saved Album" }

    BookmarkRowShell(
        title = item.title,
        subtitle = subtitle,
        typeLabel = if (showTypePill) "Album" else null,
        isHighlighted = false,
        onClick = onClick,
        onRemoveBookmark = onRemoveBookmark,
        artwork = {
            BookmarkArtworkThumbnail(
                artworkUrl = item.artworkUrl,
                isCircular = false,
                fallbackIcon = Icons.Outlined.Album,
                contentDescription = item.title
            )
        }
    )
}

@Composable
private fun BookmarkedArtistRow(
    item: BookmarkItem,
    showTypePill: Boolean,
    onClick: () -> Unit,
    onRemoveBookmark: () -> Unit
) {
    val subtitle = item.subtitle.takeIf {
        it.isNotBlank() && !it.equals(item.providerId, ignoreCase = true)
    } ?: "Artist"

    BookmarkRowShell(
        title = item.title,
        subtitle = subtitle,
        typeLabel = if (showTypePill) "Artist" else null,
        isHighlighted = false,
        onClick = onClick,
        onRemoveBookmark = onRemoveBookmark,
        artwork = {
            BookmarkArtworkThumbnail(
                artworkUrl = item.artworkUrl,
                isCircular = true,
                fallbackIcon = Icons.Outlined.Person,
                contentDescription = item.title
            )
        }
    )
}

@Composable
private fun BookmarkedPlaylistRow(
    item: BookmarkItem,
    showTypePill: Boolean,
    onClick: () -> Unit,
    onRemoveBookmark: () -> Unit
) {
    val countLabel = if (item.trackCount == 1) "1 track" else "${item.trackCount} tracks"
    val subtitle = buildList {
        item.subtitle.takeIf { it.isNotBlank() }?.let(::add)
        add(countLabel)
        if (!item.isAvailable) add("Unavailable")
    }.joinToString(" • ")

    BookmarkRowShell(
        title = item.title,
        subtitle = subtitle,
        typeLabel = if (showTypePill) "Playlist" else null,
        isHighlighted = false,
        onClick = if (item.isAvailable) onClick else null,
        onRemoveBookmark = onRemoveBookmark,
        artwork = {
            BookmarkArtworkThumbnail(
                artworkUrl = item.artworkUrl,
                isCircular = false,
                fallbackIcon = Icons.AutoMirrored.Outlined.QueueMusic,
                contentDescription = item.title
            )
        }
    )
}

@Composable
private fun BookmarkRowShell(
    title: String,
    subtitle: String,
    typeLabel: String?,
    isHighlighted: Boolean,
    onClick: (() -> Unit)?,
    onRemoveBookmark: () -> Unit,
    artwork: @Composable () -> Unit,
    trailingStatus: (@Composable () -> Unit)? = null
) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(shape)
            .background(
                if (isHighlighted) ArcluneTheme.colors.accent.copy(alpha = 0.14f)
                else ArcluneTheme.colors.elevatedSurface.copy(alpha = 0.45f),
                shape
            )
            .border(
                1.dp,
                if (isHighlighted) ArcluneTheme.colors.accent.copy(alpha = 0.40f)
                else ArcluneTheme.colors.border.copy(alpha = 0.25f),
                shape
            )
            .then(
                if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick)
                else Modifier
            )
            .padding(start = 10.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        artwork()
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = if (isHighlighted) ArcluneTheme.colors.accent else ArcluneTheme.colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (!typeLabel.isNullOrBlank()) {
                    Text(
                        text = typeLabel.uppercase(),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.sp,
                            letterSpacing = 0.8.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = ArcluneTheme.colors.accent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(ArcluneTheme.colors.accent.copy(alpha = 0.14f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = ArcluneTheme.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (trailingStatus != null) {
            Spacer(modifier = Modifier.width(6.dp))
            trailingStatus()
        }
        IconButton(
            onClick = onRemoveBookmark,
            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Bookmark,
                contentDescription = "Remove bookmark for $title",
                tint = ArcluneTheme.colors.accent,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun BookmarkArtworkThumbnail(
    artworkUrl: String?,
    isCircular: Boolean,
    fallbackIcon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String
) {
    val shape = if (isCircular) CircleShape else RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .size(52.dp)
            .clip(shape)
            .background(ArcluneTheme.colors.cardSurface, shape)
            .border(1.dp, Color.White.copy(alpha = 0.08f), shape),
        contentAlignment = Alignment.Center
    ) {
        if (!artworkUrl.isNullOrBlank()) {
            SubcomposeAsyncImage(
                model = artworkUrl,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                error = {
                    Icon(
                        imageVector = fallbackIcon,
                        contentDescription = null,
                        tint = ArcluneTheme.colors.textMuted,
                        modifier = Modifier.size(24.dp)
                    )
                },
                loading = {
                    Icon(
                        imageVector = fallbackIcon,
                        contentDescription = null,
                        tint = ArcluneTheme.colors.textMuted.copy(alpha = 0.5f),
                        modifier = Modifier.size(22.dp)
                    )
                }
            )
        } else {
            Icon(
                imageVector = fallbackIcon,
                contentDescription = null,
                tint = ArcluneTheme.colors.accent.copy(alpha = 0.85f),
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

private fun emptyCopyFor(filter: BookmarkFilter): Pair<String, String> = when (filter) {
    BookmarkFilter.ALL -> "No bookmarks yet" to
        "Bookmark songs, albums, artists, and playlists anywhere in ARCLUNE to keep them together here."
    BookmarkFilter.SONGS -> "No bookmarked songs" to
        "Tap the bookmark icon on any song or in the player to save it here."
    BookmarkFilter.ALBUMS -> "No bookmarked albums" to
        "Open any album and tap Bookmark to save it to your collection."
    BookmarkFilter.ARTISTS -> "No bookmarked artists" to
        "Follow or bookmark artists from their detail page to see them here."
    BookmarkFilter.PLAYLISTS -> "No bookmarked playlists" to
        "Open any playlist and tap Bookmark to keep it close at hand."
}

package com.arclune.ui.activity

import android.net.Uri
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arclune.core.util.ActivityPeriodUtils
import com.arclune.domain.model.ActivityPeriod
import com.arclune.domain.model.DailyListeningPoint
import com.arclune.domain.model.ListeningHistoryEntry
import com.arclune.domain.model.Song
import com.arclune.domain.model.TopAlbumItem
import com.arclune.domain.model.TopArtistItem
import com.arclune.domain.model.TopPlaylistItem
import com.arclune.domain.model.TopSongItem
import com.arclune.ui.components.ARTWORK_CAROUSEL_SIZE_PX
import com.arclune.ui.components.ARTWORK_THUMBNAIL_SIZE_PX
import com.arclune.ui.components.ArcluneArtwork
import com.arclune.ui.components.ArcluneHaptics
import com.arclune.ui.components.ArclunePullToRefreshBox
import com.arclune.ui.components.ArtworkVariant
import com.arclune.ui.components.PlaylistCoverArt
import com.arclune.ui.components.TopEdgeFadeScrim
import com.arclune.ui.components.arcluneDesktopHover
import com.arclune.ui.components.arclunePress
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.theme.rememberArtworkPalette

/**
 * Redesigned Activity (Listening Insights) Screen.
 *
 * Immersive personal listening dashboard backed strictly by real Room playback sessions,
 * playlist playback attribution, foreground usage sessions, and library history.
 */
@Composable
fun ActivityScreen(
    viewModel: ActivityViewModel,
    onNavigateToDiscover: () -> Unit = {},
    onNavigateToPlaylists: () -> Unit = {},
    onPlaylistClick: (Long) -> Unit = {},
    onArtistClick: (TopArtistItem) -> Unit = {},
    onAlbumClick: (TopAlbumItem) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isReducedMotion = ArcluneTheme.isReducedMotion
    val adaptiveLayout = ArcluneTheme.adaptiveLayout
    val listState = rememberLazyListState()
    val insights = uiState.insights

    val ambientArtworkUri = remember(
        insights.topSongs,
        insights.mostPlayedPlaylist,
        insights.recentlyPlayed,
        insights.playlistCoversById
    ) {
        insights.topSongs.firstOrNull()?.song?.artworkUri
            ?: insights.mostPlayedPlaylist?.let { top ->
                top.coverPath?.takeIf(String::isNotBlank)?.let(Uri::parse)
                    ?: insights.playlistCoversById[top.playlistId]?.firstOrNull()?.let(Uri::parse)
            }
            ?: insights.recentlyPlayed.firstOrNull()?.artworkUri
    }

    val isScrolled by remember(listState) {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 28
        }
    }
    val topScrimAlpha by animateFloatAsState(
        targetValue = if (isScrolled) 0.90f else 0f,
        animationSpec = if (isReducedMotion) tween(0) else tween(180),
        label = "activityTopScrimAlpha"
    )

    val maxWidthModifier = if (adaptiveLayout.contentMaxWidth != Dp.Unspecified) {
        Modifier.widthIn(max = adaptiveLayout.contentMaxWidth)
    } else {
        Modifier
    }

    Box(modifier = modifier.fillMaxSize()) {
        ActivityAtmosphereBackdrop(
            ambientArtworkUri = ambientArtworkUri,
            modifier = Modifier.align(Alignment.TopCenter)
        )

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0, 0, 0, 0)
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.TopCenter
            ) {
                ArclunePullToRefreshBox(
                    isRefreshing = uiState.isRefreshing,
                    onRefresh = viewModel::refresh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(maxWidthModifier)
                        .fillMaxSize()
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            top = 12.dp,
                            bottom = 32.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        // 1. Header + Period Selector
                        item(key = "activity_header") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .statusBarsPadding()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = adaptiveLayout.horizontalPadding)
                                ) {
                                    Text(
                                        text = "YOUR ACTIVITY",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 10.sp,
                                            letterSpacing = 1.8.sp,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = ArcluneTheme.colors.accent
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "Listening Insights",
                                        style = MaterialTheme.typography.headlineMedium.copy(
                                            fontSize = 26.sp,
                                            lineHeight = 30.sp,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = (-0.4).sp
                                        ),
                                        color = ArcluneTheme.colors.textPrimary
                                    )
                                }
                                Spacer(modifier = Modifier.height(14.dp))
                                ActivityPeriodSelector(
                                    selectedPeriod = uiState.selectedPeriod,
                                    onPeriodSelect = viewModel::setPeriod,
                                    horizontalPadding = adaptiveLayout.horizontalPadding
                                )
                            }
                        }

                        // 2. Hero Listening Overview Card (real metrics only)
                        item(key = "activity_hero_overview") {
                            ListeningOverviewHeroCard(
                                period = uiState.selectedPeriod,
                                listeningTimeMs = insights.listeningTimeMs,
                                appUsageTimeMs = insights.appUsageTimeMs,
                                totalTracksPlayed = insights.totalTracksPlayed,
                                uniqueArtists = insights.uniqueArtists,
                                uniqueAlbums = insights.uniqueAlbums,
                                ambientArtworkUri = ambientArtworkUri,
                                modifier = Modifier.padding(horizontal = adaptiveLayout.horizontalPadding)
                            )
                        }

                        if (!insights.hasAnyActivity) {
                            item(key = "activity_empty") {
                                WelcomeActivityEmptyState(
                                    onExploreClick = onNavigateToDiscover,
                                    onPlaylistsClick = onNavigateToPlaylists,
                                    modifier = Modifier.padding(horizontal = adaptiveLayout.horizontalPadding)
                                )
                            }
                        } else {
                            // 3. Lightweight Daily Activity Summary (real buckets only)
                            if (insights.dailyListening.any { it.listenedMs > 0L }) {
                                item(key = "daily_listening_strip") {
                                    DailyListeningStripCard(
                                        points = insights.dailyListening,
                                        period = uiState.selectedPeriod,
                                        modifier = Modifier.padding(horizontal = adaptiveLayout.horizontalPadding)
                                    )
                                }
                            }

                            // 4. Most Played Playlist Spotlight (genuine playback provenance)
                            item(key = "most_played_playlist_section") {
                                Column(
                                    modifier = Modifier.padding(horizontal = adaptiveLayout.horizontalPadding),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    ActivitySectionHeader(
                                        title = "Most Played Playlist",
                                        subtitle = "Most track plays started from a playlist (${uiState.selectedPeriod.title.lowercase()})"
                                    )
                                    val topPlaylist = insights.mostPlayedPlaylist
                                    if (topPlaylist != null) {
                                        MostPlayedPlaylistHeroCard(
                                            playlist = topPlaylist,
                                            periodLabel = uiState.selectedPeriod.title,
                                            collageUris = insights.playlistCoversById[topPlaylist.playlistId].orEmpty(),
                                            onClick = { onPlaylistClick(topPlaylist.playlistId) }
                                        )
                                        val runnersUp = insights.topPlaylists.drop(1)
                                        if (runnersUp.isNotEmpty()) {
                                            RankedPlaylistsCard(
                                                playlists = runnersUp,
                                                playlistCoversById = insights.playlistCoversById,
                                                onPlaylistClick = { onPlaylistClick(it.playlistId) }
                                            )
                                        }
                                    } else {
                                        SectionEmptyCard(
                                            message = "No playlist-attributed plays in ${uiState.selectedPeriod.title.lowercase()} yet. Start playback from any playlist to track it here.",
                                            actionLabel = "Open Playlists",
                                            onActionClick = onNavigateToPlaylists
                                        )
                                    }
                                }
                            }

                            // 5. Recently Played (artwork-led horizontal rail)
                            if (insights.recentlyPlayed.isNotEmpty()) {
                                item(key = "recently_played_section") {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        ActivitySectionHeader(
                                            title = "Recently Played",
                                            subtitle = "Pick up where you left off",
                                            modifier = Modifier.padding(horizontal = adaptiveLayout.horizontalPadding)
                                        )
                                        RecentlyPlayedRail(
                                            songs = insights.recentlyPlayed,
                                            horizontalPadding = adaptiveLayout.horizontalPadding,
                                            onSongClick = { song ->
                                                viewModel.playSong(song, insights.recentlyPlayed)
                                            }
                                        )
                                    }
                                }
                            }

                            // 6. Top Songs (Podium + ranked #4-#5)
                            if (insights.topSongs.isNotEmpty()) {
                                item(key = "top_songs_section") {
                                    Column(
                                        modifier = Modifier.padding(horizontal = adaptiveLayout.horizontalPadding),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        ActivitySectionHeader(
                                            title = "Top Songs",
                                            subtitle = "Most played tracks during ${uiState.selectedPeriod.title.lowercase()}"
                                        )
                                        TopSongsPodium(
                                            songs = insights.topSongs.take(3),
                                            onSongClick = { item ->
                                                viewModel.playSong(item.song, insights.topSongs.map { it.song })
                                            }
                                        )
                                        val extraSongs = insights.topSongs.drop(3)
                                        if (extraSongs.isNotEmpty()) {
                                            RankedSongsListCard(
                                                songs = extraSongs,
                                                onSongClick = { item ->
                                                    viewModel.playSong(item.song, insights.topSongs.map { it.song })
                                                }
                                            )
                                        }
                                    }
                                }
                            }

                            // 7. Favorite Artists (Podium + ranked #4-#5)
                            if (insights.topArtists.isNotEmpty()) {
                                item(key = "top_artists_section") {
                                    Column(
                                        modifier = Modifier.padding(horizontal = adaptiveLayout.horizontalPadding),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        ActivitySectionHeader(
                                            title = "Favorite Artists",
                                            subtitle = "Artists you listened to most"
                                        )
                                        TopArtistsPodium(
                                            artists = insights.topArtists.take(3),
                                            onArtistClick = onArtistClick
                                        )
                                        val extraArtists = insights.topArtists.drop(3)
                                        if (extraArtists.isNotEmpty()) {
                                            RankedArtistsListCard(
                                                artists = extraArtists,
                                                onArtistClick = onArtistClick
                                            )
                                        }
                                    }
                                }
                            }

                            // 8. Most Played Albums (real album stats only)
                            if (insights.topAlbums.isNotEmpty()) {
                                item(key = "top_albums_section") {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        ActivitySectionHeader(
                                            title = "Most Played Albums",
                                            subtitle = "Albums leading your rotation",
                                            modifier = Modifier.padding(horizontal = adaptiveLayout.horizontalPadding)
                                        )
                                        TopAlbumsRail(
                                            albums = insights.topAlbums,
                                            horizontalPadding = adaptiveLayout.horizontalPadding,
                                            onAlbumClick = onAlbumClick
                                        )
                                    }
                                }
                            }

                            // 9. Listening History (recent session log)
                            if (insights.recentHistory.isNotEmpty()) {
                                item(key = "listening_history_section") {
                                    Column(
                                        modifier = Modifier.padding(horizontal = adaptiveLayout.horizontalPadding),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        ActivitySectionHeader(
                                            title = "Listening History",
                                            subtitle = "Recent playback sessions"
                                        )
                                        ListeningHistoryCard(
                                            entries = insights.recentHistory.take(6),
                                            onEntryClick = { entry ->
                                                viewModel.playSong(entry.song, insights.recentHistory.map { it.song })
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (topScrimAlpha > 0.01f) {
                    TopEdgeFadeScrim(
                        modifier = Modifier.align(Alignment.TopCenter),
                        height = 20.dp,
                        topAlpha = topScrimAlpha
                    )
                }
            }
        }
    }
}

@Composable
private fun ActivityAtmosphereBackdrop(
    ambientArtworkUri: Uri?,
    modifier: Modifier = Modifier
) {
    val palette = rememberArtworkPalette(ambientArtworkUri)
    val colors = ArcluneTheme.colors
    val tintTop = if (ambientArtworkUri != null) {
        palette.gradientTop.copy(alpha = 0.62f)
    } else {
        colors.deep.copy(alpha = 0.45f)
    }
    val glowColor = if (ambientArtworkUri != null) {
        palette.dominantColor.copy(alpha = 0.18f)
    } else {
        colors.accent.copy(alpha = 0.14f)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(300.dp)
            .background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.0f to tintTop,
                        0.55f to colors.atmosphere.copy(alpha = 0.18f),
                        1.0f to Color.Transparent
                    )
                )
            )
            .drawWithContent {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(glowColor, Color.Transparent),
                        center = Offset(size.width * 0.8f, size.height * 0.15f),
                        radius = size.maxDimension * 0.72f
                    )
                )
                drawContent()
            }
    )
}

@Composable
private fun ActivityPeriodSelector(
    selectedPeriod: ActivityPeriod,
    onPeriodSelect: (ActivityPeriod) -> Unit,
    horizontalPadding: Dp,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = horizontalPadding),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ActivityPeriod.entries.forEach { period ->
            val isSelected = period == selectedPeriod
            val interactionSource = remember { MutableInteractionSource() }
            Surface(
                modifier = Modifier
                    .defaultMinSize(minHeight = 44.dp)
                    .arclunePress(interactionSource = interactionSource, pressedScale = 0.96f)
                    .clip(RoundedCornerShape(22.dp))
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        role = Role.Tab,
                        onClick = {
                            ArcluneHaptics.click(haptic)
                            onPeriodSelect(period)
                        }
                    )
                    .semantics {
                        this.role = Role.Tab
                        this.selected = isSelected
                        this.contentDescription = period.title
                    },
                shape = RoundedCornerShape(22.dp),
                color = if (isSelected) ArcluneTheme.colors.accent else ArcluneTheme.colors.cardSurface.copy(alpha = 0.78f),
                border = BorderStroke(
                    1.dp,
                    if (isSelected) ArcluneTheme.colors.accentBright.copy(alpha = 0.6f)
                    else ArcluneTheme.colors.frostedBorder
                )
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = period.title,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontSize = 13.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = if (isSelected) Color.White else ArcluneTheme.colors.textSecondary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun ListeningOverviewHeroCard(
    period: ActivityPeriod,
    listeningTimeMs: Long,
    appUsageTimeMs: Long,
    totalTracksPlayed: Int,
    uniqueArtists: Int,
    uniqueAlbums: Int,
    ambientArtworkUri: Uri?,
    modifier: Modifier = Modifier
) {
    val colors = ArcluneTheme.colors
    val palette = rememberArtworkPalette(ambientArtworkUri)
    val shape = RoundedCornerShape(20.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        if (ambientArtworkUri != null) palette.gradientTop.copy(alpha = 0.68f)
                        else colors.deep.copy(alpha = 0.65f),
                        colors.cardSurface.copy(alpha = 0.94f)
                    )
                )
            )
            .border(1.dp, colors.accent.copy(alpha = 0.28f), shape)
            .padding(18.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Headphones,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "LISTENING TIME • ${period.title.uppercase()}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                letterSpacing = 1.2.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = colors.accent
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = ActivityPeriodUtils.formatDuration(listeningTimeMs),
                        style = MaterialTheme.typography.displayMedium.copy(
                            fontSize = 36.sp,
                            lineHeight = 40.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.6).sp
                        ),
                        color = colors.textPrimary
                    )
                    Text(
                        text = "Actual audio playback duration",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                }

                // Foreground app usage pill kept honestly distinct from audio playback time
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colors.elevatedSurface.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, colors.border.copy(alpha = 0.5f))
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.End
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.PhoneAndroid,
                                contentDescription = null,
                                tint = colors.textMuted,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = "App usage",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = colors.textMuted
                            )
                        }
                        Text(
                            text = ActivityPeriodUtils.formatDuration(appUsageTimeMs),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = colors.textPrimary
                        )
                    }
                }
            }

            HorizontalDivider(
                color = colors.border.copy(alpha = 0.45f),
                thickness = 0.5.dp
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                OverviewStatCell(
                    label = "Tracks played",
                    value = totalTracksPlayed.toString(),
                    modifier = Modifier.weight(1f)
                )
                OverviewStatCell(
                    label = "Artists",
                    value = uniqueArtists.toString(),
                    modifier = Modifier.weight(1f)
                )
                OverviewStatCell(
                    label = "Albums",
                    value = uniqueAlbums.toString(),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun OverviewStatCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.Start
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge.copy(
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            ),
            color = ArcluneTheme.colors.textPrimary
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = ArcluneTheme.colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun DailyListeningStripCard(
    points: List<DailyListeningPoint>,
    period: ActivityPeriod,
    modifier: Modifier = Modifier
) {
    val colors = ArcluneTheme.colors
    val maxMs = (points.maxOfOrNull { it.listenedMs } ?: 0L).coerceAtLeast(1L)
    val subtitle = if (period == ActivityPeriod.THIS_WEEK) "Minutes listened each day" else "Recent active days"

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardSurface.copy(alpha = 0.86f),
        border = BorderStroke(1.dp, colors.frostedBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Listening Rhythm",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = colors.textPrimary
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textMuted
                    )
                }
                Text(
                    text = "Peak ${ActivityPeriodUtils.formatDuration(maxMs)}",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.accent
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(82.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                points.forEach { point ->
                    val fraction = (point.listenedMs.toFloat() / maxMs.toFloat()).coerceIn(0f, 1f)
                    val isPeak = point.listenedMs == maxMs && point.listenedMs > 0L
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .semantics {
                                contentDescription = "${point.label}: ${ActivityPeriodUtils.formatDuration(point.listenedMs)}"
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Bottom
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentAlignment = Alignment.BottomCenter
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.68f)
                                    .fillMaxHeight(fraction.coerceAtLeast(if (point.listenedMs > 0L) 0.12f else 0.05f))
                                    .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 2.dp, bottomEnd = 2.dp))
                                    .background(
                                        when {
                                            isPeak -> Brush.verticalGradient(listOf(colors.accentBright, colors.accent))
                                            point.listenedMs > 0L -> Brush.verticalGradient(
                                                listOf(colors.accent.copy(alpha = 0.65f), colors.deep.copy(alpha = 0.8f))
                                            )
                                            else -> Brush.verticalGradient(
                                                listOf(colors.elevatedSurface, colors.elevatedSurface)
                                            )
                                        }
                                    )
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = point.label,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = if (isPeak) FontWeight.Bold else FontWeight.Normal
                            ),
                            color = if (isPeak) colors.textPrimary else colors.textMuted,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MostPlayedPlaylistHeroCard(
    playlist: TopPlaylistItem,
    periodLabel: String,
    collageUris: List<String>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ArcluneTheme.colors
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val collage = remember(collageUris) { collageUris.map(Uri::parse) }
    val coverUri = remember(playlist.coverPath, collage) {
        playlist.coverPath?.takeIf(String::isNotBlank)?.let(Uri::parse) ?: collage.firstOrNull()
    }
    val palette = rememberArtworkPalette(coverUri)
    val shape = RoundedCornerShape(18.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .arcluneDesktopHover(hoverScale = 1.01f)
            .arclunePress(interactionSource = interactionSource, pressedScale = 0.98f)
            .clip(shape)
            .background(
                Brush.horizontalGradient(
                    listOf(
                        palette.gradientTop.copy(alpha = 0.72f),
                        colors.cardSurface.copy(alpha = 0.95f)
                    )
                )
            )
            .border(1.dp, colors.accent.copy(alpha = 0.35f), shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = {
                    ArcluneHaptics.click(haptic)
                    onClick()
                }
            )
            .padding(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            PlaylistCoverArt(
                coverPath = playlist.coverPath,
                collageArtworks = collage,
                contentDescription = "${playlist.playlistName} cover",
                modifier = Modifier
                    .size(76.dp)
                    .clip(RoundedCornerShape(12.dp)),
                fallback = {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(colors.elevatedSurface),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.QueueMusic,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "#1 PLAYLIST • ${periodLabel.uppercase()}",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.sp,
                            letterSpacing = 1.1.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = colors.accent
                    )
                }
                Text(
                    text = playlist.playlistName,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val playsLabel = if (playlist.playCount == 1) "1 play" else "${playlist.playCount} plays"
                val listenedLabel = ActivityPeriodUtils.formatDuration(playlist.totalListenedMs)
                Text(
                    text = "$playsLabel • $listenedLabel listened",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = "Open ${playlist.playlistName}",
                tint = colors.accent,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun RankedPlaylistsCard(
    playlists: List<TopPlaylistItem>,
    playlistCoversById: Map<Long, List<String>>,
    onPlaylistClick: (TopPlaylistItem) -> Unit
) {
    val colors = ArcluneTheme.colors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = colors.cardSurface.copy(alpha = 0.80f),
        border = BorderStroke(1.dp, colors.frostedBorder)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            playlists.forEachIndexed { index, pl ->
                val collage = playlistCoversById[pl.playlistId].orEmpty().map(Uri::parse)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 56.dp)
                        .clickable(role = Role.Button) { onPlaylistClick(pl) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "#${pl.rank}",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = colors.textMuted,
                        modifier = Modifier.width(24.dp),
                        textAlign = TextAlign.Center
                    )
                    PlaylistCoverArt(
                        coverPath = pl.coverPath,
                        collageArtworks = collage,
                        contentDescription = null,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(8.dp)),
                        fallback = {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(colors.elevatedSurface),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.QueueMusic,
                                    contentDescription = null,
                                    tint = colors.accent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = pl.playlistName,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${if (pl.playCount == 1) "1 play" else "${pl.playCount} plays"} • ${ActivityPeriodUtils.formatDuration(pl.totalListenedMs)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textSecondary
                        )
                    }
                    Icon(
                        imageVector = Icons.Outlined.ChevronRight,
                        contentDescription = null,
                        tint = colors.textMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
                if (index < playlists.lastIndex) {
                    HorizontalDivider(
                        color = colors.border.copy(alpha = 0.35f),
                        thickness = 0.5.dp,
                        modifier = Modifier.padding(start = 48.dp, end = 12.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun RecentlyPlayedRail(
    songs: List<Song>,
    horizontalPadding: Dp,
    onSongClick: (Song) -> Unit
) {
    val colors = ArcluneTheme.colors
    val railState = rememberLazyListState()
    val haptic = LocalHapticFeedback.current
    LazyRow(
        state = railState,
        flingBehavior = rememberSnapFlingBehavior(lazyListState = railState),
        contentPadding = PaddingValues(horizontal = horizontalPadding),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(items = songs, key = { "activity_recent_${it.id.value}" }) { song ->
            val interactionSource = remember { MutableInteractionSource() }
            Column(
                modifier = Modifier
                    .width(126.dp)
                    .arcluneDesktopHover(hoverScale = 1.02f)
                    .arclunePress(interactionSource = interactionSource, pressedScale = 0.96f)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        role = Role.Button,
                        onClick = {
                            ArcluneHaptics.click(haptic)
                            onSongClick(song)
                        }
                    )
            ) {
                Box(
                    modifier = Modifier
                        .size(126.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.elevatedSurface)
                ) {
                    ArcluneArtwork(
                        artworkUri = song.artworkUri,
                        contentDescription = "${song.title} artwork",
                        modifier = Modifier.fillMaxSize(),
                        shape = RoundedCornerShape(12.dp),
                        targetSize = ARTWORK_CAROUSEL_SIZE_PX,
                        variant = ArtworkVariant.CAROUSEL
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp)
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.65f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PlayArrow,
                            contentDescription = "Play ${song.title}",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = song.artist,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun RankedSongsListCard(
    songs: List<TopSongItem>,
    onSongClick: (TopSongItem) -> Unit
) {
    val colors = ArcluneTheme.colors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = colors.cardSurface.copy(alpha = 0.80f),
        border = BorderStroke(1.dp, colors.frostedBorder)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            songs.forEachIndexed { index, item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 56.dp)
                        .clickable(role = Role.Button) { onSongClick(item) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "#${item.rank}",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = colors.textMuted,
                        modifier = Modifier.width(24.dp),
                        textAlign = TextAlign.Center
                    )
                    ArcluneArtwork(
                        artworkUri = item.song.artworkUri,
                        contentDescription = null,
                        modifier = Modifier.size(42.dp),
                        shape = RoundedCornerShape(8.dp),
                        targetSize = ARTWORK_THUMBNAIL_SIZE_PX
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.song.title,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = item.song.artist,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = if (item.playCount == 1) "1 play" else "${item.playCount} plays",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.accent
                    )
                }
                if (index < songs.lastIndex) {
                    HorizontalDivider(
                        color = colors.border.copy(alpha = 0.35f),
                        thickness = 0.5.dp,
                        modifier = Modifier.padding(start = 48.dp, end = 12.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun RankedArtistsListCard(
    artists: List<TopArtistItem>,
    onArtistClick: (TopArtistItem) -> Unit
) {
    val colors = ArcluneTheme.colors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = colors.cardSurface.copy(alpha = 0.80f),
        border = BorderStroke(1.dp, colors.frostedBorder)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            artists.forEachIndexed { index, artist ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 56.dp)
                        .clickable(role = Role.Button) { onArtistClick(artist) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "#${artist.rank}",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = colors.textMuted,
                        modifier = Modifier.width(24.dp),
                        textAlign = TextAlign.Center
                    )
                    if (!artist.artworkUri.isNullOrBlank()) {
                        ArcluneArtwork(
                            artworkUri = Uri.parse(artist.artworkUri),
                            contentDescription = null,
                            modifier = Modifier.size(40.dp),
                            shape = CircleShape,
                            targetSize = ARTWORK_THUMBNAIL_SIZE_PX
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(colors.elevatedSurface),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Person,
                                contentDescription = null,
                                tint = colors.accent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Text(
                        text = artist.artistName,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = if (artist.playCount == 1) "1 play" else "${artist.playCount} plays",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.textSecondary
                    )
                }
                if (index < artists.lastIndex) {
                    HorizontalDivider(
                        color = colors.border.copy(alpha = 0.35f),
                        thickness = 0.5.dp,
                        modifier = Modifier.padding(start = 48.dp, end = 12.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun TopAlbumsRail(
    albums: List<TopAlbumItem>,
    horizontalPadding: Dp,
    onAlbumClick: (TopAlbumItem) -> Unit
) {
    val colors = ArcluneTheme.colors
    val railState = rememberLazyListState()
    val haptic = LocalHapticFeedback.current
    LazyRow(
        state = railState,
        flingBehavior = rememberSnapFlingBehavior(lazyListState = railState),
        contentPadding = PaddingValues(horizontal = horizontalPadding),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(items = albums, key = { "top_alb_${it.rank}_${it.albumName}_${it.artistName}" }) { album ->
            val interactionSource = remember { MutableInteractionSource() }
            Column(
                modifier = Modifier
                    .width(134.dp)
                    .arcluneDesktopHover(hoverScale = 1.02f)
                    .arclunePress(interactionSource = interactionSource, pressedScale = 0.96f)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        role = Role.Button,
                        onClick = {
                            ArcluneHaptics.click(haptic)
                            onAlbumClick(album)
                        }
                    )
            ) {
                Box(
                    modifier = Modifier
                        .size(134.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.elevatedSurface),
                    contentAlignment = Alignment.Center
                ) {
                    if (!album.artworkUri.isNullOrBlank()) {
                        ArcluneArtwork(
                            artworkUri = Uri.parse(album.artworkUri),
                            contentDescription = "${album.albumName} artwork",
                            modifier = Modifier.fillMaxSize(),
                            shape = RoundedCornerShape(12.dp),
                            targetSize = ARTWORK_CAROUSEL_SIZE_PX
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.Album,
                            contentDescription = null,
                            tint = colors.accent.copy(alpha = 0.7f),
                            modifier = Modifier.size(34.dp)
                        )
                    }
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp),
                        shape = RoundedCornerShape(8.dp),
                        color = Color.Black.copy(alpha = 0.68f)
                    ) {
                        Text(
                            text = "#${album.rank}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = album.albumName,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${album.artistName} • ${if (album.playCount == 1) "1 play" else "${album.playCount} plays"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ListeningHistoryCard(
    entries: List<ListeningHistoryEntry>,
    onEntryClick: (ListeningHistoryEntry) -> Unit
) {
    val colors = ArcluneTheme.colors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardSurface.copy(alpha = 0.80f),
        border = BorderStroke(1.dp, colors.frostedBorder)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            entries.forEachIndexed { index, entry ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 56.dp)
                        .clickable(role = Role.Button) { onEntryClick(entry) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (entry.song.artworkUri != null) {
                        ArcluneArtwork(
                            artworkUri = entry.song.artworkUri,
                            contentDescription = null,
                            modifier = Modifier.size(40.dp),
                            shape = RoundedCornerShape(8.dp),
                            targetSize = ARTWORK_THUMBNAIL_SIZE_PX
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.elevatedSurface),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.MusicNote,
                                contentDescription = null,
                                tint = colors.textMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = entry.song.title,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val subtitle = buildString {
                            append(entry.song.artist)
                            if (entry.song.album.isNotBlank()) {
                                append(" • ")
                                append(entry.song.album)
                            }
                        }
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = ActivityPeriodUtils.formatRelativeTime(entry.playedAt),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = colors.textMuted
                        )
                        Text(
                            text = ActivityPeriodUtils.formatDuration(entry.listenedMs),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = colors.accent
                        )
                    }
                }
                if (index < entries.lastIndex) {
                    HorizontalDivider(
                        color = colors.border.copy(alpha = 0.35f),
                        thickness = 0.5.dp,
                        modifier = Modifier.padding(start = 64.dp, end = 12.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ActivitySectionHeader(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.1).sp
            ),
            color = ArcluneTheme.colors.textPrimary
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
            color = ArcluneTheme.colors.textSecondary
        )
    }
}

@Composable
private fun SectionEmptyCard(
    message: String,
    actionLabel: String,
    onActionClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = ArcluneTheme.colors.elevatedSurface.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, ArcluneTheme.colors.frostedBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                color = ArcluneTheme.colors.textSecondary,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedButton(
                onClick = {
                    ArcluneHaptics.click(haptic)
                    onActionClick()
                },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                border = BorderStroke(1.dp, ArcluneTheme.colors.accent.copy(alpha = 0.7f)),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = ArcluneTheme.colors.accent
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(text = actionLabel, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun WelcomeActivityEmptyState(
    onExploreClick: () -> Unit,
    onPlaylistsClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = ArcluneTheme.colors.cardSurface.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, ArcluneTheme.colors.frostedBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Outlined.BarChart,
                contentDescription = null,
                tint = ArcluneTheme.colors.accent,
                modifier = Modifier.size(52.dp)
            )

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = "Your Activity Insights",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = ArcluneTheme.colors.textPrimary,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "As you listen, ARCLUNE builds your listening timeline, tracks playback duration separately from foreground app time, and highlights your top songs, artists, albums, and playlists.",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                color = ArcluneTheme.colors.textSecondary,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(20.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = {
                        ArcluneHaptics.click(haptic)
                        onExploreClick()
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ArcluneTheme.colors.accent
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Explore,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = "Search Music", fontWeight = FontWeight.SemiBold)
                }

                OutlinedButton(
                    onClick = {
                        ArcluneHaptics.click(haptic)
                        onPlaylistsClick()
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    border = BorderStroke(1.dp, ArcluneTheme.colors.frostedBorder),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = ArcluneTheme.colors.textPrimary
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.QueueMusic,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = "Playlists", fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

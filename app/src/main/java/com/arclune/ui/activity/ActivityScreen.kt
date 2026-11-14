package com.arclune.ui.activity

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.QueueMusic
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arclune.core.util.ActivityPeriodUtils
import com.arclune.domain.model.ActivityPeriod
import com.arclune.ui.components.ArcluneHaptics
import com.arclune.ui.components.EmptyState
import com.arclune.ui.components.crimsonPress
import com.arclune.ui.theme.ArcluneTheme

/**
 * Activity (Listening Insights) Screen (Phase 6.5).
 *
 * Dedicated destination replacing the redundant Search navigation item.
 * Presents personal listening statistics, separate listening vs foreground usage time,
 * and podium-style listening rankings across customizable reporting periods.
 */
@Composable
fun ActivityScreen(
    viewModel: ActivityViewModel,
    onNavigateToDiscover: () -> Unit = {},
    onNavigateToPlaylists: () -> Unit = {},
    onPlaylistClick: (Long) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isReducedMotion = ArcluneTheme.isReducedMotion
    val adaptiveLayout = ArcluneTheme.adaptiveLayout

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
        containerColor = Color.Transparent
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(
                horizontal = adaptiveLayout.horizontalPadding,
                vertical = 16.dp
            ),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // Header Section
            item(key = "activity_header") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "ACTIVITY",
                        style = MaterialTheme.typography.labelSmall.copy(
                            letterSpacing = 2.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = ArcluneTheme.colors.accent
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Listening Insights",
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontWeight = FontWeight.Bold
                        ),
                        color = ArcluneTheme.colors.textPrimary
                    )
                    Spacer(modifier = Modifier.height(16.dp))

                    // Period Selector Tabs
                    ActivityPeriodSelector(
                        selectedPeriod = uiState.selectedPeriod,
                        onPeriodSelect = { viewModel.setPeriod(it) },
                        isReducedMotion = isReducedMotion
                    )
                }
            }

            // Core Metrics Cards: Listening Time vs Foreground App Usage
            item(key = "activity_metrics") {
                val listeningTimeStr = ActivityPeriodUtils.formatDuration(uiState.insights.listeningTimeMs)
                val appUsageStr = ActivityPeriodUtils.formatDuration(uiState.insights.appUsageTimeMs)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MetricOverviewCard(
                        title = "Listening Time",
                        value = listeningTimeStr,
                        subtitle = "Actual playback duration",
                        icon = Icons.Outlined.Headphones,
                        isAccent = true,
                        modifier = Modifier.weight(1f)
                    )

                    MetricOverviewCard(
                        title = "App Usage",
                        value = appUsageStr,
                        subtitle = "Active foreground time",
                        icon = Icons.Outlined.PhoneAndroid,
                        isAccent = false,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Content Section: Overall Empty State OR Podium Rankings
            if (!uiState.insights.hasAnyActivity) {
                item(key = "activity_empty") {
                    WelcomeActivityEmptyState(
                        onExploreClick = onNavigateToDiscover,
                        onPlaylistsClick = onNavigateToPlaylists
                    )
                }
            } else {
                // Top Songs Section
                item(key = "top_songs_section") {
                    PodiumSectionHeader(
                        title = "Top Songs",
                        subtitle = "Most played tracks during ${uiState.selectedPeriod.title.lowercase()}"
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    if (uiState.insights.topSongs.isNotEmpty()) {
                        TopSongsPodium(
                            songs = uiState.insights.topSongs,
                            onSongClick = { item -> viewModel.playSong(item.song) }
                        )
                    } else {
                        SectionEmptyCard(
                            message = "No songs played during this period.",
                            actionLabel = "Browse Discover",
                            onActionClick = onNavigateToDiscover
                        )
                    }
                }

                // Top Artists Section
                item(key = "top_artists_section") {
                    PodiumSectionHeader(
                        title = "Top Artists",
                        subtitle = "Artists you listened to most"
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    if (uiState.insights.topArtists.isNotEmpty()) {
                        TopArtistsPodium(
                            artists = uiState.insights.topArtists
                        )
                    } else {
                        SectionEmptyCard(
                            message = "No artist stats yet. Keep listening to reveal your favorites.",
                            actionLabel = "Discover Music",
                            onActionClick = onNavigateToDiscover
                        )
                    }
                }

                // Top Playlists Section
                item(key = "top_playlists_section") {
                    PodiumSectionHeader(
                        title = "Top Playlists",
                        subtitle = "Playlists with the most listening activity"
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    if (uiState.insights.topPlaylists.isNotEmpty()) {
                        TopPlaylistsPodium(
                            playlists = uiState.insights.topPlaylists,
                            onPlaylistClick = { onPlaylistClick(it.playlistId) }
                        )
                    } else {
                        SectionEmptyCard(
                            message = "Listen to songs from your playlists to see them ranked here.",
                            actionLabel = "View Playlists",
                            onActionClick = onNavigateToPlaylists
                        )
                    }
                }
            }

            // Bottom space for floating bottom navigation bar
            item(key = "activity_bottom_space") {
                Spacer(modifier = Modifier.height(72.dp))
            }
        }
    }
}

@Composable
private fun ActivityPeriodSelector(
    selectedPeriod: ActivityPeriod,
    onPeriodSelect: (ActivityPeriod) -> Unit,
    isReducedMotion: Boolean,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = ArcluneTheme.colors.cardSurface.copy(alpha = 0.9f),
        border = BorderStroke(1.dp, ArcluneTheme.colors.frostedBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            ActivityPeriod.entries.forEach { period ->
                val isSelected = period == selectedPeriod
                val interactionSource = remember { MutableInteractionSource() }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .crimsonPress(interactionSource = interactionSource, pressedScale = 0.96f)
                        .clip(RoundedCornerShape(20.dp))
                        .background(
                            if (isSelected) ArcluneTheme.colors.accent
                            else Color.Transparent
                        )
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
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = period.title,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 13.sp
                        ),
                        color = if (isSelected) Color.White else ArcluneTheme.colors.textMuted
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricOverviewCard(
    title: String,
    value: String,
    subtitle: String,
    icon: ImageVector,
    isAccent: Boolean,
    modifier: Modifier = Modifier
) {
    val accentColor = ArcluneTheme.colors.accent

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = ArcluneTheme.colors.cardSurface.copy(alpha = 0.85f),
        border = BorderStroke(
            1.dp,
            if (isAccent) accentColor.copy(alpha = 0.4f) else ArcluneTheme.colors.frostedBorder
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = if (isAccent) accentColor else ArcluneTheme.colors.textSecondary
                )
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (isAccent) accentColor else ArcluneTheme.colors.textMuted,
                    modifier = Modifier.size(18.dp)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 22.sp
                ),
                color = ArcluneTheme.colors.textPrimary
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                color = ArcluneTheme.colors.textMuted
            )
        }
    }
}

@Composable
private fun PodiumSectionHeader(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Bold
            ),
            color = ArcluneTheme.colors.textPrimary
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
            color = ArcluneTheme.colors.textMuted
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
        color = ArcluneTheme.colors.elevatedSurface.copy(alpha = 0.6f),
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
                color = ArcluneTheme.colors.textMuted,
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
                text = "As you listen to songs, Arclune tracks your listening time, active app usage, and ranks your top songs, artists, and playlists on interactive podiums.",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                color = ArcluneTheme.colors.textMuted,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(20.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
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
                    Text(text = "Discover Music", fontWeight = FontWeight.SemiBold)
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
                        imageVector = Icons.Outlined.QueueMusic,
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

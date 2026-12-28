package com.arclune.ui.activity

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import com.arclune.core.util.ActivityPeriodUtils
import com.arclune.domain.model.TopArtistItem
import com.arclune.domain.model.TopPlaylistItem
import com.arclune.domain.model.TopSongItem
import com.arclune.ui.components.ArcluneHaptics
import com.arclune.ui.components.arclunePress
import com.arclune.ui.theme.ArcluneTheme

/**
 * Podium-Style Listening Rankings Component (Phase 6.5).
 *
 * Visual hierarchy:
 * - 2nd place: Left column, medium height (64dp pedestal).
 * - 1st place: Center column, tallest (92dp pedestal), highlighted in Classic Crimson (#C2183A).
 * - 3rd place: Right column, shortest (42dp pedestal).
 *
 * Features:
 * - Rank badges (1, 2, 3) with glowing Crimson badge on Rank 1.
 * - Artwork thumbnail with fallback icons.
 * - Title and subtitle with strict truncation.
 * - Play count badge.
 * - Graceful partial data handling (1, 2, or 3 items) without fabricating fake entries.
 * - Minimum 48dp touch targets on interactive items.
 */
@Composable
private fun PodiumContainer(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = ArcluneTheme.colors.cardSurface.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, ArcluneTheme.colors.frostedBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 16.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.Center
        ) {
            content()
        }
    }
}

@Composable
fun TopSongsPodium(
    songs: List<TopSongItem>,
    onSongClick: (TopSongItem) -> Unit,
    modifier: Modifier = Modifier
) {
    if (songs.isEmpty()) return

    val rank1 = songs.firstOrNull { it.rank == 1 } ?: songs.getOrNull(0)
    val rank2 = songs.firstOrNull { it.rank == 2 } ?: songs.getOrNull(1)
    val rank3 = songs.firstOrNull { it.rank == 3 } ?: songs.getOrNull(2)

    PodiumContainer(modifier = modifier) {
        // 2nd Place (Left)
        PodiumStep(
            rank = 2,
            pedestalHeight = 64.dp,
            title = rank2?.song?.title,
            subtitle = rank2?.song?.artist,
            artworkUri = rank2?.song?.artworkUri?.toString(),
            defaultIcon = Icons.Outlined.MusicNote,
            playCount = rank2?.playCount,
            durationMs = rank2?.totalListenedMs,
            onClick = rank2?.let { { onSongClick(it) } },
            modifier = Modifier.weight(1f)
        )

        Spacer(modifier = Modifier.width(8.dp))

        // 1st Place (Center - Tallest & Crimson Highlight)
        PodiumStep(
            rank = 1,
            pedestalHeight = 92.dp,
            title = rank1?.song?.title,
            subtitle = rank1?.song?.artist,
            artworkUri = rank1?.song?.artworkUri?.toString(),
            defaultIcon = Icons.Outlined.MusicNote,
            playCount = rank1?.playCount,
            durationMs = rank1?.totalListenedMs,
            isFirstPlace = true,
            onClick = rank1?.let { { onSongClick(it) } },
            modifier = Modifier.weight(1.15f)
        )

        Spacer(modifier = Modifier.width(8.dp))

        // 3rd Place (Right - Shortest)
        PodiumStep(
            rank = 3,
            pedestalHeight = 44.dp,
            title = rank3?.song?.title,
            subtitle = rank3?.song?.artist,
            artworkUri = rank3?.song?.artworkUri?.toString(),
            defaultIcon = Icons.Outlined.MusicNote,
            playCount = rank3?.playCount,
            durationMs = rank3?.totalListenedMs,
            onClick = rank3?.let { { onSongClick(it) } },
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
fun TopArtistsPodium(
    artists: List<TopArtistItem>,
    onArtistClick: ((TopArtistItem) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    if (artists.isEmpty()) return

    val rank1 = artists.firstOrNull { it.rank == 1 } ?: artists.getOrNull(0)
    val rank2 = artists.firstOrNull { it.rank == 2 } ?: artists.getOrNull(1)
    val rank3 = artists.firstOrNull { it.rank == 3 } ?: artists.getOrNull(2)

    PodiumContainer(modifier = modifier) {
        // 2nd Place (Left)
        PodiumStep(
            rank = 2,
            pedestalHeight = 64.dp,
            title = rank2?.artistName,
            subtitle = rank2?.let { "${it.playCount} plays" },
            artworkUri = rank2?.artworkUri,
            defaultIcon = Icons.Outlined.Person,
            isCircularAvatar = true,
            playCount = rank2?.playCount,
            durationMs = rank2?.totalListenedMs,
            onClick = rank2?.let { onArtistClick?.let { click -> { click(it) } } },
            modifier = Modifier.weight(1f)
        )

        Spacer(modifier = Modifier.width(8.dp))

        // 1st Place (Center)
        PodiumStep(
            rank = 1,
            pedestalHeight = 92.dp,
            title = rank1?.artistName,
            subtitle = rank1?.let { "${it.playCount} plays" },
            artworkUri = rank1?.artworkUri,
            defaultIcon = Icons.Outlined.Person,
            isCircularAvatar = true,
            playCount = rank1?.playCount,
            durationMs = rank1?.totalListenedMs,
            isFirstPlace = true,
            onClick = rank1?.let { onArtistClick?.let { click -> { click(it) } } },
            modifier = Modifier.weight(1.15f)
        )

        Spacer(modifier = Modifier.width(8.dp))

        // 3rd Place (Right)
        PodiumStep(
            rank = 3,
            pedestalHeight = 44.dp,
            title = rank3?.artistName,
            subtitle = rank3?.let { "${it.playCount} plays" },
            artworkUri = rank3?.artworkUri,
            defaultIcon = Icons.Outlined.Person,
            isCircularAvatar = true,
            playCount = rank3?.playCount,
            durationMs = rank3?.totalListenedMs,
            onClick = rank3?.let { onArtistClick?.let { click -> { click(it) } } },
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
fun TopPlaylistsPodium(
    playlists: List<TopPlaylistItem>,
    onPlaylistClick: (TopPlaylistItem) -> Unit,
    modifier: Modifier = Modifier,
    playlistCoversById: Map<Long, List<String>> = emptyMap()
) {
    if (playlists.isEmpty()) return

    val rank1 = playlists.firstOrNull { it.rank == 1 } ?: playlists.getOrNull(0)
    val rank2 = playlists.firstOrNull { it.rank == 2 } ?: playlists.getOrNull(1)
    val rank3 = playlists.firstOrNull { it.rank == 3 } ?: playlists.getOrNull(2)

    PodiumContainer(modifier = modifier) {
        // 2nd Place (Left)
        PodiumStep(
            rank = 2,
            pedestalHeight = 64.dp,
            title = rank2?.playlistName,
            subtitle = rank2?.let { formatPlaylistSubtitle(it.playCount) },
            artworkUri = rank2?.coverPath ?: rank2?.let { playlistCoversById[it.playlistId]?.firstOrNull() },
            defaultIcon = Icons.AutoMirrored.Outlined.QueueMusic,
            playCount = rank2?.playCount,
            durationMs = rank2?.totalListenedMs,
            onClick = rank2?.let { { onPlaylistClick(it) } },
            modifier = Modifier.weight(1f)
        )

        Spacer(modifier = Modifier.width(8.dp))

        // 1st Place (Center)
        PodiumStep(
            rank = 1,
            pedestalHeight = 92.dp,
            title = rank1?.playlistName,
            subtitle = rank1?.let { formatPlaylistSubtitle(it.playCount) },
            artworkUri = rank1?.coverPath ?: rank1?.let { playlistCoversById[it.playlistId]?.firstOrNull() },
            defaultIcon = Icons.AutoMirrored.Outlined.QueueMusic,
            playCount = rank1?.playCount,
            durationMs = rank1?.totalListenedMs,
            isFirstPlace = true,
            onClick = rank1?.let { { onPlaylistClick(it) } },
            modifier = Modifier.weight(1.15f)
        )

        Spacer(modifier = Modifier.width(8.dp))

        // 3rd Place (Right)
        PodiumStep(
            rank = 3,
            pedestalHeight = 44.dp,
            title = rank3?.playlistName,
            subtitle = rank3?.let { formatPlaylistSubtitle(it.playCount) },
            artworkUri = rank3?.coverPath ?: rank3?.let { playlistCoversById[it.playlistId]?.firstOrNull() },
            defaultIcon = Icons.AutoMirrored.Outlined.QueueMusic,
            playCount = rank3?.playCount,
            durationMs = rank3?.totalListenedMs,
            onClick = rank3?.let { { onPlaylistClick(it) } },
            modifier = Modifier.weight(1f)
        )
    }
}

private fun formatPlaylistSubtitle(playCount: Int): String =
    if (playCount == 1) "1 play" else "$playCount plays"

@Composable
private fun PodiumStep(
    rank: Int,
    pedestalHeight: Dp,
    title: String?,
    subtitle: String?,
    artworkUri: String?,
    defaultIcon: ImageVector,
    modifier: Modifier = Modifier,
    isFirstPlace: Boolean = false,
    isCircularAvatar: Boolean = false,
    playCount: Int? = null,
    durationMs: Long? = null,
    onClick: (() -> Unit)? = null
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val accentColor = ArcluneTheme.colors.accent
    val hasContent = !title.isNullOrBlank()

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Bottom
    ) {
        if (hasContent) {
            // Interactive clickable top item container (48dp minimum touch target)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .then(
                        if (onClick != null) {
                            Modifier
                                .arclunePress(interactionSource = interactionSource, pressedScale = 0.96f)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(
                                    interactionSource = interactionSource,
                                    indication = null,
                                    role = Role.Button,
                                    onClick = {
                                        ArcluneHaptics.click(haptic)
                                        onClick()
                                    }
                                )
                                .semantics {
                                    this.contentDescription = "Rank $rank: $title by $subtitle"
                                }
                        } else Modifier
                    )
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Artwork / Avatar with Rank Badge overlay
                Box(
                    modifier = Modifier.size(if (isFirstPlace) 68.dp else 54.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val avatarShape = if (isCircularAvatar) CircleShape else RoundedCornerShape(10.dp)

                    Surface(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(avatarShape),
                        color = ArcluneTheme.colors.elevatedSurface,
                        border = BorderStroke(
                            width = if (isFirstPlace) 2.dp else 1.dp,
                            color = if (isFirstPlace) accentColor else ArcluneTheme.colors.frostedBorder
                        ),
                        shape = avatarShape
                    ) {
                        if (!artworkUri.isNullOrBlank()) {
                            SubcomposeAsyncImage(
                                model = artworkUri,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                                error = {
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = defaultIcon,
                                            contentDescription = null,
                                            tint = if (isFirstPlace) accentColor else ArcluneTheme.colors.textMuted,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                }
                            )
                        } else {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = defaultIcon,
                                    contentDescription = null,
                                    tint = if (isFirstPlace) accentColor else ArcluneTheme.colors.textMuted,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                    }

                    // Rank Badge
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(if (isFirstPlace) accentColor else ArcluneTheme.colors.secondaryBg)
                            .border(
                                1.dp,
                                if (isFirstPlace) Color.White.copy(alpha = 0.5f) else ArcluneTheme.colors.frostedBorder,
                                CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = rank.toString(),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = if (isFirstPlace) Color.White else ArcluneTheme.colors.textPrimary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Title
                Text(
                    text = title ?: "",
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = if (isFirstPlace) 13.sp else 12.sp,
                        fontWeight = if (isFirstPlace) FontWeight.Bold else FontWeight.SemiBold
                    ),
                    color = ArcluneTheme.colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )

                // Subtitle
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.sp),
                        color = ArcluneTheme.colors.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }

                // Play count pill
                if (playCount != null && playCount > 0) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                if (isFirstPlace) accentColor.copy(alpha = 0.2f)
                                else ArcluneTheme.colors.elevatedSurface
                            )
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "$playCount plays",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            color = if (isFirstPlace) accentColor else ArcluneTheme.colors.textSecondary
                        )
                    }
                }
            }
        } else {
            // Empty placeholder step (keeps layout balanced when 1 or 2 items exist)
            Box(
                modifier = Modifier
                    .size(if (isFirstPlace) 68.dp else 54.dp)
                    .padding(4.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "-",
                    style = MaterialTheme.typography.titleMedium,
                    color = ArcluneTheme.colors.textMuted.copy(alpha = 0.4f)
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Pedestal Column
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(pedestalHeight)
                .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))
                .background(
                    if (isFirstPlace) {
                        Brush.verticalGradient(
                            colors = listOf(
                                accentColor.copy(alpha = 0.35f),
                                accentColor.copy(alpha = 0.12f)
                            )
                        )
                    } else {
                        Brush.verticalGradient(
                            colors = listOf(
                                ArcluneTheme.colors.elevatedSurface,
                                ArcluneTheme.colors.cardSurface
                            )
                        )
                    }
                )
                .border(
                    width = 1.dp,
                    color = if (isFirstPlace) accentColor.copy(alpha = 0.6f) else ArcluneTheme.colors.frostedBorder,
                    shape = RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = when (rank) {
                    1 -> "1st"
                    2 -> "2nd"
                    else -> "3rd"
                },
                style = MaterialTheme.typography.titleSmall.copy(
                    fontSize = if (isFirstPlace) 14.sp else 12.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = if (isFirstPlace) accentColor else ArcluneTheme.colors.textMuted
            )
        }
    }
}

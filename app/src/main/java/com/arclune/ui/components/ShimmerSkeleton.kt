package com.arclune.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.arclune.ui.theme.ArcluneTheme

/**
 * P5-004: Contextual animated shimmer modifier.
 *
 * Applies a smooth diagonal linear gradient sweep across Graphite surfaces
 * with a period of 1200ms ([ArcluneTheme.motion.shimmerDurationMillis]).
 *
 * When [isReducedMotion] is true, returns a static subtle surface background
 * with zero continuous animations and zero per-frame recompositions, fully
 * conforming to P5-005 and Android Accessibility "Remove animations".
 */
@Composable
fun Modifier.crimsonShimmer(
    isReducedMotion: Boolean = ArcluneTheme.isReducedMotion,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(8.dp)
): Modifier {
    val baseColor = ArcluneTheme.colors.cardSurface
    val highlightColor = ArcluneTheme.colors.elevatedSurface.copy(alpha = 0.85f)

    return if (isReducedMotion) {
        this
            .clip(shape)
            .background(baseColor)
    } else {
        val transition = rememberInfiniteTransition(label = "CrimsonShimmerTransition")
        val translateAnimState = transition.animateFloat(
            initialValue = 0f,
            targetValue = 1200f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = ArcluneTheme.motion.shimmerDurationMillis,
                    easing = LinearEasing
                ),
                repeatMode = RepeatMode.Restart
            ),
            label = "CrimsonShimmerTranslate"
        )

        this
            .clip(shape)
            .drawBehind {
                val translate = translateAnimState.value
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(baseColor, highlightColor, baseColor),
                        start = Offset(translate - 400f, translate - 400f),
                        end = Offset(translate, translate)
                    )
                )
            }
    }
}

/**
 * Skeleton placeholder for a single SongItemRow.
 */
@Composable
fun SongRowSkeleton(
    modifier: Modifier = Modifier,
    isReducedMotion: Boolean = ArcluneTheme.isReducedMotion
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = ArcluneTheme.spacing.medium, vertical = ArcluneTheme.spacing.small),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ArcluneTheme.spacing.medium)
    ) {
        // Thumbnail
        Box(
            modifier = Modifier
                .size(48.dp)
                .crimsonShimmer(isReducedMotion = isReducedMotion, shape = RoundedCornerShape(8.dp))
        )

        // Title and Subtitle
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.65f)
                    .height(14.dp)
                    .crimsonShimmer(isReducedMotion = isReducedMotion, shape = RoundedCornerShape(4.dp))
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.4f)
                    .height(10.dp)
                    .crimsonShimmer(isReducedMotion = isReducedMotion, shape = RoundedCornerShape(4.dp))
            )
        }

        // Duration / Trailing
        Box(
            modifier = Modifier
                .width(28.dp)
                .height(10.dp)
                .crimsonShimmer(isReducedMotion = isReducedMotion, shape = RoundedCornerShape(4.dp))
        )
    }
}

/**
 * Vertical list of [SongRowSkeleton] items.
 */
@Composable
fun SongListSkeleton(
    count: Int = 6,
    modifier: Modifier = Modifier,
    isReducedMotion: Boolean = ArcluneTheme.isReducedMotion
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = "Loading songs" },
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        repeat(count) {
            SongRowSkeleton(isReducedMotion = isReducedMotion)
        }
    }
}

/**
 * Editorial card skeleton for albums, playlists, or discovery mood cards.
 */
@Composable
fun CardSkeleton(
    width: Dp = 140.dp,
    modifier: Modifier = Modifier,
    isReducedMotion: Boolean = ArcluneTheme.isReducedMotion
) {
    Column(
        modifier = modifier.width(width),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Artwork square
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .crimsonShimmer(isReducedMotion = isReducedMotion, shape = RoundedCornerShape(12.dp))
        )

        // Title line
        Box(
            modifier = Modifier
                .fillMaxWidth(0.85f)
                .height(12.dp)
                .crimsonShimmer(isReducedMotion = isReducedMotion, shape = RoundedCornerShape(4.dp))
        )

        // Subtitle line
        Box(
            modifier = Modifier
                .fillMaxWidth(0.55f)
                .height(10.dp)
                .crimsonShimmer(isReducedMotion = isReducedMotion, shape = RoundedCornerShape(4.dp))
        )
    }
}

/**
 * Horizontal shelf of [CardSkeleton] items.
 */
@Composable
fun ShelfSkeleton(
    count: Int = 4,
    cardWidth: Dp = 140.dp,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = ArcluneTheme.spacing.medium),
    isReducedMotion: Boolean = ArcluneTheme.isReducedMotion
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(count) {
            CardSkeleton(width = cardWidth, isReducedMotion = isReducedMotion)
        }
    }
}

/**
 * Editorial skeleton for HomeScreen: opening greeting + Jump Back In grid +
 * Featured Spotlight hero + horizontal shelf + track list.
 */
@Composable
fun HomeScreenSkeleton(
    modifier: Modifier = Modifier,
    isReducedMotion: Boolean = ArcluneTheme.isReducedMotion
) {
    val horizontalPadding = ArcluneTheme.adaptiveLayout.horizontalPadding
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .semantics { contentDescription = "Loading home feed" },
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // Greeting line skeleton
        Box(
            modifier = Modifier
                .padding(horizontal = horizontalPadding)
                .width(190.dp)
                .height(28.dp)
                .crimsonShimmer(isReducedMotion = isReducedMotion, shape = RoundedCornerShape(6.dp))
        )

        // Jump Back In 2x2 compact grid skeleton
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            repeat(2) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    repeat(2) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(60.dp)
                                .crimsonShimmer(
                                    isReducedMotion = isReducedMotion,
                                    shape = RoundedCornerShape(12.dp)
                                )
                        )
                    }
                }
            }
        }

        // Featured Spotlight hero skeleton
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPadding)
                .height(216.dp)
                .crimsonShimmer(isReducedMotion = isReducedMotion, shape = RoundedCornerShape(20.dp))
        )

        // Playlists / Albums shelf header + rail
        Box(
            modifier = Modifier
                .padding(horizontal = horizontalPadding)
                .width(140.dp)
                .height(18.dp)
                .crimsonShimmer(isReducedMotion = isReducedMotion, shape = RoundedCornerShape(4.dp))
        )
        ShelfSkeleton(
            count = 4,
            cardWidth = 144.dp,
            contentPadding = PaddingValues(horizontal = horizontalPadding),
            isReducedMotion = isReducedMotion
        )

        // Recently Added list skeleton
        Box(
            modifier = Modifier
                .padding(horizontal = horizontalPadding)
                .width(130.dp)
                .height(18.dp)
                .crimsonShimmer(isReducedMotion = isReducedMotion, shape = RoundedCornerShape(4.dp))
        )
        SongListSkeleton(count = 4, isReducedMotion = isReducedMotion)
    }
}

/**
 * Editorial skeleton for PlaylistDetailScreen: large artwork header + action row + song rows.
 */
@Composable
fun PlaylistDetailSkeleton(
    modifier: Modifier = Modifier,
    isReducedMotion: Boolean = ArcluneTheme.isReducedMotion
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(ArcluneTheme.spacing.medium)
            .semantics { contentDescription = "Loading playlist details" },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Large artwork header
        Box(
            modifier = Modifier
                .size(180.dp)
                .crimsonShimmer(isReducedMotion = isReducedMotion, shape = RoundedCornerShape(16.dp))
        )

        // Playlist Title
        Box(
            modifier = Modifier
                .width(160.dp)
                .height(20.dp)
                .crimsonShimmer(isReducedMotion = isReducedMotion, shape = RoundedCornerShape(4.dp))
        )

        // Stats subtitle
        Box(
            modifier = Modifier
                .width(100.dp)
                .height(12.dp)
                .crimsonShimmer(isReducedMotion = isReducedMotion, shape = RoundedCornerShape(4.dp))
        )

        // Action buttons (Play & Shuffle)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .crimsonShimmer(isReducedMotion = isReducedMotion, shape = RoundedCornerShape(22.dp))
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .crimsonShimmer(isReducedMotion = isReducedMotion, shape = RoundedCornerShape(22.dp))
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Songs
        SongListSkeleton(count = 5, isReducedMotion = isReducedMotion)
    }
}

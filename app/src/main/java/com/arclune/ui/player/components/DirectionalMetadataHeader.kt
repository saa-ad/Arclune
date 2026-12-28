package com.arclune.ui.player.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arclune.domain.model.Song
import com.arclune.ui.theme.ArcluneTheme

/**
 * Directional transition enumeration.
 */
enum class TransitionDirection {
    FORWARD,
    BACKWARD,
    NONE
}

/**
 * Animated track title and artist metadata header that slides coherently with track skip direction.
 *
 * Requirements:
 * - Next track: current metadata exits left, new enters from right.
 * - Previous track: current metadata exits right, new enters from left.
 * - Respects system reduced-motion preference (snaps immediately).
 * - Clickable artist dispatches to artist catalog view.
 */
@Composable
fun DirectionalMetadataHeader(
    song: Song,
    direction: TransitionDirection = TransitionDirection.NONE,
    onArtistClick: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isReducedMotion = ArcluneTheme.isReducedMotion
    val motion = ArcluneTheme.motion

    AnimatedContent(
        targetState = song,
        contentKey = { it.id.value },
        transitionSpec = {
            val slideSpec: FiniteAnimationSpec<IntOffset> = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = 340f
            )
            val fadeSpec: FiniteAnimationSpec<Float> = tween(durationMillis = 220, easing = FastOutSlowInEasing)

            val transform = if (isReducedMotion || direction == TransitionDirection.NONE) {
                EnterTransition.None togetherWith ExitTransition.None
            } else if (direction == TransitionDirection.FORWARD) {
                (slideInHorizontally(initialOffsetX = { it / 3 }, animationSpec = slideSpec) + fadeIn(animationSpec = fadeSpec)) togetherWith
                    (slideOutHorizontally(targetOffsetX = { -it / 3 }, animationSpec = slideSpec) + fadeOut(animationSpec = fadeSpec))
            } else {
                (slideInHorizontally(initialOffsetX = { -it / 3 }, animationSpec = slideSpec) + fadeIn(animationSpec = fadeSpec)) togetherWith
                    (slideOutHorizontally(targetOffsetX = { it / 3 }, animationSpec = slideSpec) + fadeOut(animationSpec = fadeSpec))
            }
            transform using SizeTransform(clip = false)
        },
        label = "directionalMetadataContent",
        modifier = modifier
    ) { currentSong ->
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = currentSong.title,
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.2.sp
                ),
                color = ArcluneTheme.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(3.dp))

            Text(
                text = currentSong.artist,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Normal,
                    letterSpacing = 0.1.sp
                ),
                color = ArcluneTheme.colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { onArtistClick(currentSong.artist) }
                )
            )
        }
    }
}

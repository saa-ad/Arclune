package com.arclune.ui.navigation

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Shape
import androidx.navigation.NavController
import com.arclune.ui.theme.ArcluneTheme

/**
 * CompositionLocal providing the root [SharedTransitionScope] across the
 * navigation graph for shared-element player expansions.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedTransitionScope = staticCompositionLocalOf<SharedTransitionScope?> { null }

/**
 * CompositionLocal providing the active destination [AnimatedVisibilityScope]
 * for coordinating shared transitions between the mini-player and full player.
 */
val LocalNavAnimatedVisibilityScope = staticCompositionLocalOf<AnimatedVisibilityScope?> { null }

/**
 * CompositionLocal providing the root [com.arclune.ui.player.PlayerSheetState] for controlling
 * player sheet expansion from anywhere in the composable tree.
 */
val LocalPlayerSheetState = staticCompositionLocalOf<com.arclune.ui.player.PlayerSheetState?> { null }

/**
 * Generates the stable shared-element key for the player artwork.
 * Returns null if the song id is null or blank, disabling the shared transition.
 */
fun playerArtworkSharedKey(songId: String?): String? {
    return if (songId.isNullOrBlank()) null else "player_artwork_$songId"
}

/**
 * Generates a stable shared-element key for collection (Album / Artist) artwork transitions
 * across Library, Search, Discover, Home, ArtistDetail, and AlbumDetail destinations.
 */
fun collectionArtworkSharedKey(kind: String, artworkKey: String?): String? {
    val cleanKind = kind.trim().lowercase()
    val cleanKey = artworkKey?.trim()
    return if (cleanKind.isBlank() || cleanKey.isNullOrBlank()) {
        null
    } else {
        "collection_${cleanKind}_${cleanKey.hashCode()}"
    }
}

/**
 * Shared-element modifier for collection artwork cards and detail heroes (M3).
 * No-ops gracefully when scopes are absent, key is null, or imagery differs.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.collectionSharedArtwork(
    kind: String,
    artworkKey: String?,
    shape: Shape,
    isReducedMotion: Boolean = ArcluneTheme.isReducedMotion
): Modifier {
    val sharedTransitionScope = LocalSharedTransitionScope.current
    val animatedVisibilityScope = LocalNavAnimatedVisibilityScope.current
    val key = collectionArtworkSharedKey(kind, artworkKey)
    if (sharedTransitionScope == null || animatedVisibilityScope == null || key == null) {
        return this
    }

    return with(sharedTransitionScope) {
        this@collectionSharedArtwork.then(
            Modifier.sharedElement(
                state = rememberSharedContentState(key = key),
                animatedVisibilityScope = animatedVisibilityScope,
                boundsTransform = { _, _ -> playerArtworkBoundsTransform(isReducedMotion) },
                clipInOverlayDuringTransition = OverlayClip(shape)
            )
        )
    }
}

/**
 * Generates the bounds transformation animation spec for player artwork expansion/collapse.
 * Snaps immediately with [tween(0)] when reduced motion is enabled; uses a medium-bouncy
 * spring spec during standard motion.
 */
fun playerArtworkBoundsTransform(isReducedMotion: Boolean): FiniteAnimationSpec<Rect> {
    return if (isReducedMotion) {
        tween(0)
    } else {
        spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        )
    }
}

/**
 * Continuous artwork shared-element modifier.
 *
 * Coordinates bounds, scale, and shape interpolation between the 42dp mini-player
 * artwork and the hero artwork presentation in the full player.
 *
 * When reduced motion is enabled, bounds transformations snap immediately
 * via [tween(0)], avoiding elaborate spring animations.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.playerSharedArtwork(
    songId: String?,
    shape: Shape,
    sharedTransitionScope: SharedTransitionScope? = LocalSharedTransitionScope.current,
    animatedVisibilityScope: AnimatedVisibilityScope? = LocalNavAnimatedVisibilityScope.current,
    isReducedMotion: Boolean = ArcluneTheme.isReducedMotion
): Modifier {
    val key = playerArtworkSharedKey(songId)
    if (sharedTransitionScope == null || animatedVisibilityScope == null || key == null) {
        return this
    }

    return with(sharedTransitionScope) {
        this@playerSharedArtwork.then(
            Modifier.sharedElement(
                state = rememberSharedContentState(key = key),
                animatedVisibilityScope = animatedVisibilityScope,
                boundsTransform = { _, _ -> playerArtworkBoundsTransform(isReducedMotion) },
                clipInOverlayDuringTransition = OverlayClip(shape)
            )
        )
    }
}

/**
 * Navigates from the mini-player to the full-player destination or expands the unified player sheet.
 * Guarded against repeated navigations when already on the player destination,
 * and enforces singleTop to prevent duplicate backstack entries.
 */
fun expandPlayer(
    navController: NavController,
    currentRoute: String? = navController.currentDestination?.route,
    sheetState: com.arclune.ui.player.PlayerSheetState? = null
) {
    if (sheetState != null) {
        sheetState.expand()
    } else if (currentRoute != Screen.Player.route) {
        navController.navigate(Screen.Player.route) {
            launchSingleTop = true
        }
    }
}

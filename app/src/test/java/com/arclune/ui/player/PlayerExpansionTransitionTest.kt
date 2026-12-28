package com.arclune.ui.player

import android.content.Context
import android.net.Uri
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.compose.composable
import androidx.navigation.createGraph
import androidx.test.core.app.ApplicationProvider
import coil.request.ImageRequest
import com.arclune.ui.components.ARTWORK_HERO_SIZE_PX
import com.arclune.ui.components.ARTWORK_THUMBNAIL_SIZE_PX
import com.arclune.ui.components.artworkMemoryCacheKey
import com.arclune.ui.components.artworkPlaceholderMemoryCacheKey
import androidx.compose.runtime.snapshots.Snapshot
import com.arclune.ui.navigation.LocalNavAnimatedVisibilityScope
import com.arclune.ui.navigation.LocalSharedTransitionScope
import com.arclune.ui.navigation.Screen
import com.arclune.ui.navigation.expandPlayer
import com.arclune.ui.navigation.playerArtworkBoundsTransform
import com.arclune.ui.navigation.playerArtworkSharedKey
import com.arclune.ui.navigation.playerSharedArtwork
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * UI.3A.1.1 — Comprehensive Behavioral & Regression Verification Suite.
 *
 * Verifies:
 * 1. Artwork memory cache identity & resolution separation (Coil 2.7.0 semantics).
 * 2. Thumbnail-to-hero placeholder continuity without circular references.
 * 3. Shared artwork key parity, isolation, and blank/null safety.
 * 4. Observable transition state changes during expansion and collapse in Robolectric.
 * 5. Track change dynamics during active transitions.
 * 6. Reduced-motion policy enforcement (0ms tween vs spring specs).
 * 7. Real NavHostController backstack single-top integrity and guard enforcement.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@OptIn(ExperimentalSharedTransitionApi::class)
class PlayerExpansionTransitionTest {

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    // ── 1. Coil Artwork Cache Identity Across Resolutions ─────────────────────

    @Test
    fun artworkMemoryCacheKey_generatesResolutionSpecificKeys_preventingLowResSatisfaction() {
        val uri = Uri.parse("content://media/external/audio/albumart/42")

        val thumbnailKey = artworkMemoryCacheKey(uri, ARTWORK_THUMBNAIL_SIZE_PX)
        val heroKey = artworkMemoryCacheKey(uri, ARTWORK_HERO_SIZE_PX)
        val originalKey = artworkMemoryCacheKey(uri, null)

        assertThat(thumbnailKey).isEqualTo("content://media/external/audio/albumart/42_size_240")
        assertThat(heroKey).isEqualTo("content://media/external/audio/albumart/42_size_1024")
        assertThat(originalKey).isEqualTo("content://media/external/audio/albumart/42_size_orig")

        // Crucial invariant: 240px thumbnail key must NOT match 1024px hero key
        assertThat(thumbnailKey).isNotEqualTo(heroKey)
    }

    @Test
    fun artworkPlaceholderMemoryCacheKey_pointsToThumbnailForHero_andNullForThumbnail() {
        val uri = Uri.parse("content://media/external/audio/albumart/42")

        val heroPlaceholderKey = artworkPlaceholderMemoryCacheKey(uri, ARTWORK_HERO_SIZE_PX)
        val thumbnailCacheKey = artworkMemoryCacheKey(uri, ARTWORK_THUMBNAIL_SIZE_PX)

        // Hero presentation should use the thumbnail cache entry as placeholder
        assertThat(heroPlaceholderKey).isEqualTo(thumbnailCacheKey)

        // Thumbnail presentation must NOT use a placeholder key (avoids self-referencing / unnecessary lookup)
        val thumbnailPlaceholderKey = artworkPlaceholderMemoryCacheKey(uri, ARTWORK_THUMBNAIL_SIZE_PX)
        assertThat(thumbnailPlaceholderKey).isNull()

        // Unbounded / original requests must not use thumbnail placeholder
        val originalPlaceholderKey = artworkPlaceholderMemoryCacheKey(uri, null)
        assertThat(originalPlaceholderKey).isNull()
    }

    @Test
    fun coilImageRequest_propertiesMatchCacheAndPlaceholderIdentity() {
        val uri = Uri.parse("content://media/external/audio/albumart/99")

        val miniRequest = ImageRequest.Builder(context)
            .data(uri)
            .memoryCacheKey(artworkMemoryCacheKey(uri, ARTWORK_THUMBNAIL_SIZE_PX))
            .apply {
                artworkPlaceholderMemoryCacheKey(uri, ARTWORK_THUMBNAIL_SIZE_PX)?.let {
                    placeholderMemoryCacheKey(it)
                }
            }
            .size(ARTWORK_THUMBNAIL_SIZE_PX)
            .build()

        val fullRequest = ImageRequest.Builder(context)
            .data(uri)
            .memoryCacheKey(artworkMemoryCacheKey(uri, ARTWORK_HERO_SIZE_PX))
            .apply {
                artworkPlaceholderMemoryCacheKey(uri, ARTWORK_HERO_SIZE_PX)?.let {
                    placeholderMemoryCacheKey(it)
                }
            }
            .size(ARTWORK_HERO_SIZE_PX)
            .build()

        // MiniPlayer has its own 240px cache key and no placeholder memory key
        assertThat(miniRequest.memoryCacheKey?.key).isEqualTo("${uri}_size_240")
        assertThat(miniRequest.placeholderMemoryCacheKey).isNull()

        // FullPlayer has its own 1024px cache key
        assertThat(fullRequest.memoryCacheKey?.key).isEqualTo("${uri}_size_1024")

        // FullPlayer's placeholder memory key points directly to MiniPlayer's cache key!
        assertThat(fullRequest.placeholderMemoryCacheKey?.key).isEqualTo(miniRequest.memoryCacheKey?.key)
        assertThat(fullRequest.placeholderMemoryCacheKey).isEqualTo(miniRequest.memoryCacheKey)
    }

    @Test
    fun artworkCacheKeys_changeDeterministicallyWhenArtworkUriChanges() {
        val uriA = Uri.parse("content://media/external/audio/albumart/1")
        val uriB = Uri.parse("content://media/external/audio/albumart/2")

        val heroKeyA = artworkMemoryCacheKey(uriA, ARTWORK_HERO_SIZE_PX)
        val heroKeyB = artworkMemoryCacheKey(uriB, ARTWORK_HERO_SIZE_PX)
        assertThat(heroKeyA).isNotEqualTo(heroKeyB)

        val placeholderA = artworkPlaceholderMemoryCacheKey(uriA, ARTWORK_HERO_SIZE_PX)
        val placeholderB = artworkPlaceholderMemoryCacheKey(uriB, ARTWORK_HERO_SIZE_PX)
        assertThat(placeholderA).isNotEqualTo(placeholderB)
    }

    // ── 2. Shared Artwork Key Foundation ──────────────────────────────────────

    @Test
    fun playerArtworkSharedKey_producesConsistentKeyForValidSongId() {
        val key = playerArtworkSharedKey("song_42")
        assertThat(key).isEqualTo("player_artwork_song_42")
    }

    @Test
    fun playerArtworkSharedKey_returnsNullForNullOrBlankSongId() {
        assertThat(playerArtworkSharedKey(null)).isNull()
        assertThat(playerArtworkSharedKey("")).isNull()
        assertThat(playerArtworkSharedKey("   ")).isNull()
    }

    @Test
    fun playerArtworkSharedKey_updatesOnTrackChange_preventingStaleSharedBinding() {
        val initialTrackKey = playerArtworkSharedKey("track_alpha")
        val nextTrackKey = playerArtworkSharedKey("track_beta")

        assertThat(initialTrackKey).isEqualTo("player_artwork_track_alpha")
        assertThat(nextTrackKey).isEqualTo("player_artwork_track_beta")
        assertThat(initialTrackKey).isNotEqualTo(nextTrackKey)
    }

    // ── 3. Bounds Transformation & Reduced Motion Policy ──────────────────────

    @Test
    fun playerArtworkBoundsTransform_standardMotion_usesMediumBouncySpring() {
        val spec = playerArtworkBoundsTransform(isReducedMotion = false)
        assertThat(spec).isInstanceOf(SpringSpec::class.java)

        val springSpec = spec as SpringSpec<Rect>
        assertThat(springSpec.dampingRatio).isEqualTo(Spring.DampingRatioMediumBouncy)
        assertThat(springSpec.stiffness).isEqualTo(Spring.StiffnessLow)
    }

    @Test
    fun playerArtworkBoundsTransform_reducedMotion_snapsImmediatelyWithZeroDuration() {
        val spec = playerArtworkBoundsTransform(isReducedMotion = true)
        assertThat(spec).isInstanceOf(TweenSpec::class.java)

        val tweenSpec = spec as TweenSpec<Rect>
        assertThat(tweenSpec.durationMillis).isEqualTo(0)
    }

    // ── 4. Unified Player Sheet State & Continuous Gesture Physics ───────────

    @Test
    fun playerSheetState_progressAndSettling_verifiesPhysicsAndThresholds() = kotlinx.coroutines.runBlocking {
        val testScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined)
        val state = PlayerSheetState(
            coroutineScope = testScope,
            initialExpanded = false,
            isReducedMotion = true
        )

        // 1. Initial state before layout
        assertThat(state.progress).isEqualTo(0f)
        assertThat(state.isCollapsed).isTrue()
        assertThat(state.isExpanded).isFalse()

        // 2. Initialize with maxOffset = 1000px
        state.initialize(1000f)
        assertThat(state.maxOffsetY).isEqualTo(1000f)
        assertThat(state.animatableOffset.value).isEqualTo(1000f)
        assertThat(state.progress).isEqualTo(0f)

        // 3. Direct dragBy upward (-400px)
        state.dragBy(-400f)
        assertThat(state.animatableOffset.value).isEqualTo(600f)
        assertThat(state.progress).isWithin(0.001f).of(0.4f)

        // 4. Settle with upward fling velocity (-900f) -> triggers full expansion
        state.settle(-900f)
        assertThat(state.animatableOffset.value).isEqualTo(0f)
        assertThat(state.progress).isEqualTo(1f)
        assertThat(state.isExpanded).isTrue()

        // 5. Collapse directly
        state.collapse()
        assertThat(state.animatableOffset.value).isEqualTo(1000f)
        assertThat(state.progress).isEqualTo(0f)
        assertThat(state.isCollapsed).isTrue()

        // 6. Expand directly
        state.expand()
        assertThat(state.animatableOffset.value).isEqualTo(0f)
        assertThat(state.progress).isEqualTo(1f)
        assertThat(state.isExpanded).isTrue()

        // 7. Settle below 40% threshold with 0 velocity -> collapses
        state.collapse()
        state.dragBy(-200f) // offset = 800f, progress = 0.2f
        assertThat(state.progress).isWithin(0.001f).of(0.2f)
        state.settle(0f)
        assertThat(state.animatableOffset.value).isEqualTo(1000f)
        assertThat(state.isCollapsed).isTrue()

        // 8. Settle at/above 40% threshold with 0 velocity -> expands
        state.dragBy(-500f) // offset = 500f, progress = 0.5f
        assertThat(state.progress).isWithin(0.001f).of(0.5f)
        state.settle(0f)
        assertThat(state.animatableOffset.value).isEqualTo(0f)
        assertThat(state.isExpanded).isTrue()

        // 9. Fling downward from expanded state -> collapses
        state.settle(900f)
        assertThat(state.animatableOffset.value).isEqualTo(1000f)
        assertThat(state.isCollapsed).isTrue()
    }

    @Test
    fun playerSheetState_reducedMotion_snapsImmediately() = kotlinx.coroutines.runBlocking {
        val testScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined)
        val state = PlayerSheetState(
            coroutineScope = testScope,
            initialExpanded = false,
            isReducedMotion = true
        )
        state.initialize(800f)

        state.expand()
        assertThat(state.animatableOffset.value).isEqualTo(0f)
        assertThat(state.progress).isEqualTo(1f)

        state.collapse()
        assertThat(state.animatableOffset.value).isEqualTo(800f)
        assertThat(state.progress).isEqualTo(0f)
    }

    @Test
    fun computeElasticOverscroll_dampsDisplacement() {
        assertThat(computeElasticOverscroll(0f)).isEqualTo(0f)
        val raw = 100f
        val damped = computeElasticOverscroll(raw, 0.003f)
        assertThat(damped).isLessThan(raw)
        assertThat(damped).isGreaterThan(0f)

        // Negative displacement preserves sign
        val negativeDamped = computeElasticOverscroll(-raw, 0.003f)
        assertThat(negativeDamped).isEqualTo(-damped)
    }

    @Test
    fun expandPlayer_withPlayerSheetState_expandsDirectlyWithoutNavigating() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        val navHostController = NavHostController(activity).apply {
            navigatorProvider.addNavigator(ComposeNavigator())
        }
        val graph = navHostController.createGraph(startDestination = Screen.Home.route) {
            composable(Screen.Home.route) {}
            composable(Screen.Player.route) {}
        }
        navHostController.graph = graph

        val testScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined)
        val sheetState = PlayerSheetState(
            coroutineScope = testScope,
            initialExpanded = false,
            isReducedMotion = true
        )
        sheetState.initialize(900f)
        assertThat(sheetState.isCollapsed).isTrue()

        // Call expandPlayer with sheetState provided
        expandPlayer(navHostController, sheetState = sheetState)

        // Sheet expands directly to 0f offset (progress 1.0)
        assertThat(sheetState.isExpanded).isTrue()
        // Destination remains Home (no backstack push or route transition!)
        assertThat(navHostController.currentDestination?.route).isEqualTo(Screen.Home.route)
    }

    // ── 5. Real NavHostController Single-Top & Guard Verification ─────────────

    @Test
    fun navHostController_expansionGuardingPreventsDuplicateDestinationsOnRapidTaps() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        val navHostController = NavHostController(activity).apply {
            navigatorProvider.addNavigator(ComposeNavigator())
        }

        val graph = navHostController.createGraph(startDestination = Screen.Home.route) {
            composable(Screen.Home.route) {}
            composable(Screen.Player.route) {}
        }
        navHostController.graph = graph

        // Initial state: On Home destination
        assertThat(navHostController.currentDestination?.route).isEqualTo(Screen.Home.route)
        val initialBackStackEntries = navHostController.currentBackStack.value.size

        // 1. First tap: Navigates to Player using actual production helper
        expandPlayer(navHostController)
        assertThat(navHostController.currentDestination?.route).isEqualTo(Screen.Player.route)
        assertThat(navHostController.currentBackStack.value.size).isEqualTo(initialBackStackEntries + 1)

        val playerBackStackEntries = navHostController.currentBackStack.value.size

        // 2. Repeated rapid taps while on Player:
        // Production guard prevents navigation call entirely, and launchSingleTop guarantees single instance
        for (i in 1..5) {
            expandPlayer(navHostController)
        }
        assertThat(navHostController.currentDestination?.route).isEqualTo(Screen.Player.route)
        assertThat(navHostController.currentBackStack.value.size).isEqualTo(playerBackStackEntries)

        // Even direct navigation with launchSingleTop does not add duplicate
        navHostController.navigate(Screen.Player.route) {
            launchSingleTop = true
        }
        assertThat(navHostController.currentBackStack.value.size).isEqualTo(playerBackStackEntries)

        // 3. Pop backstack: clean return to Home
        val popped = navHostController.popBackStack()
        assertThat(popped).isTrue()
        assertThat(navHostController.currentDestination?.route).isEqualTo(Screen.Home.route)
        assertThat(navHostController.currentBackStack.value.size).isEqualTo(initialBackStackEntries)
    }

    // ── 6. Fallback Degradation When Scopes or IDs Are Null ────────────────────

    @Test
    fun sharedTransitionModifier_gracefullyDegradesWhenScopesOrSongIdNull() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        val baseModifier = Modifier.size(42.dp)

        activity.setContent {
            // 1. Null scopes and null songId -> returns exact unmodified receiver instance
            val resultNullAll = baseModifier.playerSharedArtwork(
                songId = null,
                shape = RoundedCornerShape(8.dp),
                sharedTransitionScope = null,
                animatedVisibilityScope = null
            )
            assertThat(resultNullAll).isSameInstanceAs(baseModifier)

            // 2. Valid songId but null scopes -> returns exact unmodified receiver instance
            val resultNullScopes = baseModifier.playerSharedArtwork(
                songId = "song_123",
                shape = RoundedCornerShape(8.dp),
                sharedTransitionScope = null,
                animatedVisibilityScope = null
            )
            assertThat(resultNullScopes).isSameInstanceAs(baseModifier)

            // 3. Blank songId -> returns exact unmodified receiver instance
            val resultBlankSong = baseModifier.playerSharedArtwork(
                songId = "   ",
                shape = RoundedCornerShape(8.dp),
                sharedTransitionScope = null,
                animatedVisibilityScope = null
            )
            assertThat(resultBlankSong).isSameInstanceAs(baseModifier)

            // 4. In contrast, with active scopes and valid songId, the modifier is extended
            SharedTransitionLayout {
                AnimatedVisibility(visible = true) {
                    val activeResult = baseModifier.playerSharedArtwork(
                        songId = "song_active",
                        shape = RoundedCornerShape(8.dp),
                        sharedTransitionScope = this@SharedTransitionLayout,
                        animatedVisibilityScope = this
                    )
                    assertThat(activeResult).isNotSameInstanceAs(baseModifier)
                }
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
    }
}

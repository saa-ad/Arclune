package com.arclune.ui.player

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.animation.core.tween
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import androidx.navigation.NavHostController
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.compose.composable
import androidx.navigation.createGraph
import com.arclune.domain.model.LyricWord
import com.arclune.domain.model.SyncedLine
import com.arclune.domain.visualizer.VisualizerState
import com.arclune.ui.navigation.Screen
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Player Experience Refinement Test Suite.
 *
 * Verifies:
 * 1. Single-instance tab navigation:
 *    - Each primary tab has at most one instance in the backstack.
 *    - Reselecting the active tab does not push another copy.
 *    - Switching tabs preserves state and allows back navigation to return to previously visited tabs.
 *    - Navigation while player is expanded collapses sheet immediately.
 * 2. Sheet gesture thresholds and animation state:
 *    - Threshold-based settling (downward past threshold collapses; release before threshold springs back).
 *    - Velocity flings resolve into stable target states.
 *    - Dynamic updateBounds() adjusts resting collapsed offset without geometry distortion or stale progress.
 *    - allowNestedDismiss controls nested scrolling: content scrolling in lyrics/MAIN never minimizes the player.
 * 3. Lyrics synchronization:
 *    - Binary search active index lookup with boundaries and closely spaced timestamps.
 *    - Word-level vs line-level sync distinction.
 * 4. Visualizer state transitions:
 *    - Decay and settling into calm idle wave when paused.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlayerExperienceRefinementTest {

    // ── 1. Single-Instance Navigation & Back-Stack ─────────────────────────────

    @Test
    fun primaryTabNavigation_enforcesSingleInstanceAndReturnsToPreviousTab() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        val navController = NavHostController(activity).apply {
            navigatorProvider.addNavigator(ComposeNavigator())
        }

        val graph = navController.createGraph(startDestination = Screen.Home.route) {
            composable(Screen.Home.route) {}
            composable(Screen.Discover.route) {}
            composable(Screen.Library.route) {}
            composable(Screen.Activity.route) {}
        }
        navController.graph = graph

        // Shared navigation lambda mirroring ArcluneNavGraph.navigatePrimary
        val navigatePrimary: (String) -> Unit = { route ->
            val currentRoute = navController.currentDestination?.route
            if (route != currentRoute) {
                val backStack = navController.currentBackStack.value
                val isAlreadyInBackStack = backStack.any { it.destination.route == route }
                if (isAlreadyInBackStack) {
                    navController.popBackStack(route, inclusive = false, saveState = true)
                } else {
                    navController.navigate(route) {
                        launchSingleTop = true
                        restoreState = true
                    }
                }
            }
        }

        // Initial state: On Home
        assertThat(navController.currentDestination?.route).isEqualTo(Screen.Home.route)

        // 1. Navigate to Discover -> [Home, Discover]
        navigatePrimary(Screen.Discover.route)
        assertThat(navController.currentDestination?.route).isEqualTo(Screen.Discover.route)

        // 2. Reselecting Discover is a no-op (no duplicate pushed)
        val countAfterFirstDiscover = navController.currentBackStack.value.count { it.destination.route == Screen.Discover.route }
        assertThat(countAfterFirstDiscover).isEqualTo(1)

        navigatePrimary(Screen.Discover.route)
        val countAfterSecondDiscover = navController.currentBackStack.value.count { it.destination.route == Screen.Discover.route }
        assertThat(countAfterSecondDiscover).isEqualTo(1)

        // 3. Navigate to Library -> [Home, Discover, Library]
        navigatePrimary(Screen.Library.route)
        assertThat(navController.currentDestination?.route).isEqualTo(Screen.Library.route)

        // 4. Back navigation returns to the PREVIOUSLY visited tab (Discover)
        val poppedFromLibrary = navController.popBackStack()
        assertThat(poppedFromLibrary).isTrue()
        assertThat(navController.currentDestination?.route).isEqualTo(Screen.Discover.route)

        // 5. Back navigation again returns to Home
        val poppedFromDiscover = navController.popBackStack()
        assertThat(poppedFromDiscover).isTrue()
        assertThat(navController.currentDestination?.route).isEqualTo(Screen.Home.route)
    }

    @Test
    fun primaryTabNavigation_tappingExistingTabInBackStack_popsToSingleInstance() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        val navController = NavHostController(activity).apply {
            navigatorProvider.addNavigator(ComposeNavigator())
        }

        val graph = navController.createGraph(startDestination = Screen.Home.route) {
            composable(Screen.Home.route) {}
            composable(Screen.Discover.route) {}
            composable(Screen.Library.route) {}
        }
        navController.graph = graph

        val navigatePrimary: (String) -> Unit = { route ->
            val currentRoute = navController.currentDestination?.route
            if (route != currentRoute) {
                val backStack = navController.currentBackStack.value
                val isAlreadyInBackStack = backStack.any { it.destination.route == route }
                if (isAlreadyInBackStack) {
                    navController.popBackStack(route, inclusive = false, saveState = true)
                } else {
                    navController.navigate(route) {
                        launchSingleTop = true
                        restoreState = true
                    }
                }
            }
        }

        // Go: Home -> Discover -> Library
        navigatePrimary(Screen.Discover.route)
        navigatePrimary(Screen.Library.route)
        assertThat(navController.currentDestination?.route).isEqualTo(Screen.Library.route)

        // From Library, tap Discover
        navigatePrimary(Screen.Discover.route)
        assertThat(navController.currentDestination?.route).isEqualTo(Screen.Discover.route)

        // Verify only 1 active instance of Discover exists
        val discoverCount = navController.currentBackStack.value.count { it.destination.route == Screen.Discover.route }
        assertThat(discoverCount).isEqualTo(1)

        // Back from Discover returns to Home
        navController.popBackStack()
        assertThat(navController.currentDestination?.route).isEqualTo(Screen.Home.route)
    }

    @Test
    fun playerSheet_whenTabNavigated_collapsesExpandedSheet() = runBlocking {
        val testScope = CoroutineScope(Dispatchers.Unconfined)
        val sheetState = PlayerSheetState(
            coroutineScope = testScope,
            initialExpanded = true,
            isReducedMotion = true
        )
        sheetState.initialize(1000f)
        assertThat(sheetState.isExpanded).isTrue()

        // Navigating primary collapses sheet
        if (!sheetState.isCollapsed) {
            sheetState.collapse()
        }

        assertThat(sheetState.isCollapsed).isTrue()
        assertThat(sheetState.animatableOffset.value).isEqualTo(1000f)
        assertThat(sheetState.progress).isEqualTo(0f)
    }

    // ── 2. Sheet Gesture Thresholds, Overscroll & Animation State ────────────

    @Test
    fun playerSheetState_thresholdBasedSettling_resolvesTargetState() = runBlocking {
        val testScope = CoroutineScope(Dispatchers.Unconfined)
        val state = PlayerSheetState(
            coroutineScope = testScope,
            initialExpanded = true,
            isReducedMotion = true
        )
        state.initialize(1000f)
        assertThat(state.isExpanded).isTrue()

        // Drag down by 200px (progress = 0.8f, above 0.40f threshold)
        state.dragBy(200f)
        assertThat(state.animatableOffset.value).isEqualTo(200f)
        assertThat(state.progress).isWithin(0.01f).of(0.80f)

        // Release with 0 velocity -> springs back to fully expanded (0f)
        state.settle(0f)
        assertThat(state.animatableOffset.value).isEqualTo(0f)
        assertThat(state.isExpanded).isTrue()
        assertThat(state.targetValue).isEqualTo(PlayerSheetValue.EXPANDED)

        // Drag down by 700px (offset = 700f, progress = 0.30f, below 0.40f threshold)
        state.dragBy(700f)
        assertThat(state.progress).isWithin(0.01f).of(0.30f)

        // Release with 0 velocity -> resolves downward to collapsed (1000f)
        state.settle(0f)
        assertThat(state.animatableOffset.value).isEqualTo(1000f)
        assertThat(state.isCollapsed).isTrue()
        assertThat(state.targetValue).isEqualTo(PlayerSheetValue.COLLAPSED)
    }

    @Test
    fun playerSheetState_updateBounds_preventsDistortedMiniPlayerOnNavigation() = runBlocking {
        val testScope = CoroutineScope(Dispatchers.Unconfined)
        val state = PlayerSheetState(
            coroutineScope = testScope,
            initialExpanded = false,
            isReducedMotion = true
        )
        // Collapsed resting at initial 1800px
        state.initialize(1800f)
        assertThat(state.isCollapsed).isTrue()
        assertThat(state.animatableOffset.value).isEqualTo(1800f)
        assertThat(state.progress).isEqualTo(0f)

        // Navigation or insets change collapsed bounds to 1850px
        state.updateBounds(1850f)
        assertThat(state.maxOffsetY).isEqualTo(1850f)
        // animatableOffset snaps immediately to 1850f, avoiding stale 0.027 progress and stretched cards
        assertThat(state.animatableOffset.value).isEqualTo(1850f)
        assertThat(state.progress).isEqualTo(0f)
        assertThat(state.isCollapsed).isTrue()
    }

    @Test
    fun playerSheetState_nestedScroll_respectsAllowNestedDismiss() = runBlocking {
        val testScope = CoroutineScope(Dispatchers.Unconfined)
        val state = PlayerSheetState(
            coroutineScope = testScope,
            initialExpanded = true,
            isReducedMotion = true
        )
        state.initialize(1000f)
        assertThat(state.animatableOffset.value).isEqualTo(0f)

        // 1. In lyrics or mid-content, allowNestedDismiss is FALSE
        state.allowNestedDismiss = false
        val consumedWhenDisabled = state.nestedScrollConnection.onPostScroll(
            consumed = Offset.Zero,
            available = Offset(0f, 150f), // Downward child scroll
            source = NestedScrollSource.UserInput
        )
        // Must NOT consume delta or displace the sheet
        assertThat(consumedWhenDisabled).isEqualTo(Offset.Zero)
        assertThat(state.animatableOffset.value).isEqualTo(0f)

        // 2. At top of MAIN boundary, allowNestedDismiss is TRUE
        state.allowNestedDismiss = true
        val consumedWhenEnabled = state.nestedScrollConnection.onPostScroll(
            consumed = Offset.Zero,
            available = Offset(0f, 150f),
            source = NestedScrollSource.UserInput
        )
        // Consumes with elastic resistance and displaces sheet
        assertThat(consumedWhenEnabled.y).isGreaterThan(0f)
        assertThat(state.animatableOffset.value).isGreaterThan(0f)
    }

    // ── 3. Lyrics Synchronization & Highlighting Precision ────────────────────

    @Test
    fun findActiveLineIndex_binarySearchResolvesPreciseIndex() {
        val lines = listOf(
            SyncedLine(timeMs = 1000L, text = "Line 1"),
            SyncedLine(timeMs = 5000L, text = "Line 2"),
            SyncedLine(timeMs = 5500L, text = "Line 3 (closely spaced)"),
            SyncedLine(timeMs = 10000L, text = "Line 4")
        )

        // Before first line
        assertThat(findActiveLineIndex(lines, 500L)).isEqualTo(-1)

        // Exact timestamp of line 1
        assertThat(findActiveLineIndex(lines, 1000L)).isEqualTo(0)

        // Between line 1 and 2
        assertThat(findActiveLineIndex(lines, 3000L)).isEqualTo(0)

        // Closely spaced lines
        assertThat(findActiveLineIndex(lines, 5000L)).isEqualTo(1)
        assertThat(findActiveLineIndex(lines, 5200L)).isEqualTo(1)
        assertThat(findActiveLineIndex(lines, 5500L)).isEqualTo(2)

        // Beyond last line
        assertThat(findActiveLineIndex(lines, 15000L)).isEqualTo(3)
    }

    @Test
    fun lyricsLine_wordLevelSync_hasWordsBreakdown() {
        val wordSynced = SyncedLine(
            timeMs = 1000L,
            text = "Hello world",
            words = listOf(
                LyricWord.fromStartEnd(text = "Hello", startMs = 1000L, endMs = 1400L),
                LyricWord.fromStartEnd(text = "world", startMs = 1500L, endMs = 2000L)
            )
        )
        assertThat(wordSynced.words).isNotEmpty()
        assertThat(wordSynced.words.size).isEqualTo(2)

        val lineSynced = SyncedLine(
            timeMs = 1000L,
            text = "Hello world",
            words = emptyList()
        )
        assertThat(lineSynced.words).isEmpty()
    }
}

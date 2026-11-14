package com.arclune.ui.navigation

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Focused unit tests for [PrimarySwipePolicy].
 *
 * Covers the pure destination mapping and the gesture-classification
 * thresholds. The pointer-input detector itself is not unit tested (no
 * Compose gesture harness in this module); it delegates all decisions here.
 */
class PrimarySwipePolicyTest {

    // ── Destination mapping ─────────────────────────────────────────────

    @Test
    fun home_plusRight_goesToDiscover() {
        assertThat(
            PrimarySwipePolicy.adjacentRoute(Screen.Home.route, PrimarySwipeDirection.RIGHT)
        ).isEqualTo(Screen.Discover.route)
    }

    @Test
    fun discover_plusRight_goesToLibrary() {
        assertThat(
            PrimarySwipePolicy.adjacentRoute(Screen.Discover.route, PrimarySwipeDirection.RIGHT)
        ).isEqualTo(Screen.Library.route)
    }

    @Test
    fun discover_plusLeft_goesToHome() {
        assertThat(
            PrimarySwipePolicy.adjacentRoute(Screen.Discover.route, PrimarySwipeDirection.LEFT)
        ).isEqualTo(Screen.Home.route)
    }

    @Test
    fun library_plusLeft_goesToDiscover() {
        assertThat(
            PrimarySwipePolicy.adjacentRoute(Screen.Library.route, PrimarySwipeDirection.LEFT)
        ).isEqualTo(Screen.Discover.route)
    }

    @Test
    fun home_plusLeft_isBoundary_noDestination() {
        assertThat(
            PrimarySwipePolicy.adjacentRoute(Screen.Home.route, PrimarySwipeDirection.LEFT)
        ).isNull()
    }

    @Test
    fun library_plusRight_goesToActivity() {
        assertThat(
            PrimarySwipePolicy.adjacentRoute(Screen.Library.route, PrimarySwipeDirection.RIGHT)
        ).isEqualTo(Screen.Activity.route)
    }

    @Test
    fun activity_plusLeft_goesToLibrary() {
        assertThat(
            PrimarySwipePolicy.adjacentRoute(Screen.Activity.route, PrimarySwipeDirection.LEFT)
        ).isEqualTo(Screen.Library.route)
    }

    @Test
    fun activity_plusRight_isBoundary_noDestination() {
        assertThat(
            PrimarySwipePolicy.adjacentRoute(Screen.Activity.route, PrimarySwipeDirection.RIGHT)
        ).isNull()
    }

    @Test
    fun nonPrimaryRoutes_neverParticipate() {
        assertThat(
            PrimarySwipePolicy.adjacentRoute(Screen.Player.route, PrimarySwipeDirection.LEFT)
        ).isNull()
        assertThat(
            PrimarySwipePolicy.adjacentRoute(Screen.Player.route, PrimarySwipeDirection.RIGHT)
        ).isNull()
        assertThat(
            PrimarySwipePolicy.adjacentRoute(Screen.Search.route, PrimarySwipeDirection.RIGHT)
        ).isNull()
        assertThat(
            PrimarySwipePolicy.adjacentRoute(Screen.Settings.route, PrimarySwipeDirection.LEFT)
        ).isNull()
        assertThat(PrimarySwipePolicy.adjacentRoute(null, PrimarySwipeDirection.RIGHT)).isNull()
    }

    @Test
    fun mapping_isSymmetricalAndDeterministic() {
        // Forward then back returns to origin, repeatedly.
        repeat(3) {
            val forward = PrimarySwipePolicy.adjacentRoute(
                Screen.Home.route, PrimarySwipeDirection.RIGHT
            )
            assertThat(forward).isEqualTo(Screen.Discover.route)
            val back = PrimarySwipePolicy.adjacentRoute(
                forward, PrimarySwipeDirection.LEFT
            )
            assertThat(back).isEqualTo(Screen.Home.route)

            val fwd2 = PrimarySwipePolicy.adjacentRoute(
                Screen.Discover.route, PrimarySwipeDirection.RIGHT
            )
            assertThat(fwd2).isEqualTo(Screen.Library.route)
            val back2 = PrimarySwipePolicy.adjacentRoute(
                fwd2, PrimarySwipeDirection.LEFT
            )
            assertThat(back2).isEqualTo(Screen.Discover.route)
        }
        // No direct Home <-> Library jumps in either direction.
        assertThat(
            PrimarySwipePolicy.adjacentRoute(Screen.Home.route, PrimarySwipeDirection.LEFT)
        ).isNull()
        assertThat(
            PrimarySwipePolicy.adjacentRoute(Screen.Activity.route, PrimarySwipeDirection.RIGHT)
        ).isNull()
    }

    // ── Gesture classification ──────────────────────────────────────────

    @Test
    fun deliberateHorizontalSwipe_isRecognized() {
        // Spec example: dx = 300, dy = 30 may trigger navigation.
        assertThat(PrimarySwipePolicy.classify(300f, 30f))
            .isEqualTo(PrimarySwipeDirection.RIGHT)
        assertThat(PrimarySwipePolicy.classify(-300f, 30f))
            .isEqualTo(PrimarySwipeDirection.LEFT)
    }

    @Test
    fun mostlyVerticalGesture_remainsAScroll() {
        // Spec example: dx = 20, dy = 200 must remain a vertical scroll.
        assertThat(PrimarySwipePolicy.classify(20f, 200f)).isNull()
        assertThat(PrimarySwipePolicy.classify(30f, -400f)).isNull()
    }

    @Test
    fun smallHorizontalMovement_doesNotNavigate() {
        assertThat(PrimarySwipePolicy.classify(30f, 5f)).isNull()
        assertThat(PrimarySwipePolicy.classify(-40f, 2f)).isNull()
    }

    @Test
    fun balancedDiagonal_doesNotNavigate_verticalWinsTies() {
        assertThat(PrimarySwipePolicy.classify(100f, 100f)).isNull()
        assertThat(PrimarySwipePolicy.classify(120f, 60f)).isNull()
    }

    @Test
    fun thresholdBoundary_isExact() {
        // Exactly at the minimum with no vertical component navigates.
        assertThat(
            PrimarySwipePolicy.classify(PrimarySwipePolicy.MIN_DISPLACEMENT_DP, 0f)
        ).isEqualTo(PrimarySwipeDirection.RIGHT)
        // Just below never navigates.
        assertThat(
            PrimarySwipePolicy.classify(PrimarySwipePolicy.MIN_DISPLACEMENT_DP - 0.5f, 0f)
        ).isNull()
    }
}

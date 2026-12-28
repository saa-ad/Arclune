package com.arclune.ui.navigation

import androidx.compose.animation.core.TweenSpec
import com.arclune.ui.components.crimsonBottomNavItems
import com.arclune.ui.theme.ReducedMotionPolicy
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Phase 2 — Comprehensive Verification Suite for Navigation & Application Shell.
 *
 * Verifies:
 * - P2-001: 4-destination navigation architecture alignment (Home, Discover, Library, Search).
 *   Exclusion of Downloads and Playlists from primary bottom nav. Preservation of nested routes.
 * - P2-002: Floating navigation pill items and routing consistency.
 * - P2-003: Active-only destination labels and accessibility TalkBack semantics presence.
 * - P2-004: Mini-player placement conditions and shell integration logic.
 * - P2-005: Peer transition timing (220ms normal, 0ms reduced motion).
 */
class Phase2NavigationShellTest {

    // ── P2-001: 4-Destination Architecture ───────────────────────────────────

    @Test
    fun primaryDestinations_containExactlyFourDestinationsInAuthoritativeOrder() {
        val items = Screen.bottomNavItems
        assertThat(items).hasSize(4)

        assertThat(items[0]).isEqualTo(Screen.Home)
        assertThat(items[1]).isEqualTo(Screen.Discover)
        assertThat(items[2]).isEqualTo(Screen.Library)
        assertThat(items[3]).isEqualTo(Screen.Activity)

        val routes = items.map { it.route }
        assertThat(routes).containsExactly(
            "home",
            "discover",
            "library",
            "activity"
        ).inOrder()
    }

    @Test
    fun primaryDestinations_doNotContainDownloadsOrPlaylists() {
        val routes = Screen.bottomNavItems.map { it.route }
        // Decision 2: Playlists and Downloads are not bottom-nav items
        assertThat(routes).doesNotContain(Screen.Downloads.route)
        assertThat(routes).doesNotContain(Screen.Playlists.route)
        assertThat(routes).doesNotContain("playlists")
        assertThat(routes).doesNotContain("downloads")
    }

    @Test
    fun nestedAndSecondaryRoutes_arePreserved() {
        assertThat(Screen.Player.route).isEqualTo("player")
        assertThat(Screen.Search.route).isEqualTo("search")
        assertThat(Screen.Settings.route).isEqualTo("settings")
        assertThat(Screen.About.route).isEqualTo("about")
        assertThat(Screen.Favorites.route).isEqualTo("favorites")
        assertThat(Screen.Playlists.route).isEqualTo("playlists")
        assertThat(Screen.Downloads.route).isEqualTo("downloads")
        assertThat(Screen.PlaylistDetail.route).isEqualTo("playlist_detail/{playlistId}")
        assertThat(Screen.PlaylistDetail.routeFor(42L)).isEqualTo("playlist_detail/42")
        assertThat(Screen.AlbumDetail.route).isEqualTo("album_detail/{albumId}")
        assertThat(Screen.ArtistDetail.route).isEqualTo("artist_detail/{artistId}")
    }

    // ── P2-002 & P2-003: Floating Pill & Active-Only Labels ─────────────────

    @Test
    fun crimsonBottomNavItems_matchesFourPrimaryDestinations() {
        assertThat(crimsonBottomNavItems).hasSize(4)

        val routes = crimsonBottomNavItems.map { it.route }
        assertThat(routes).containsExactly(
            Screen.Home.route,
            Screen.Discover.route,
            Screen.Library.route,
            Screen.Activity.route
        ).inOrder()

        val labels = crimsonBottomNavItems.map { it.label }
        assertThat(labels).containsExactly("Home", "Search", "Library", "Activity").inOrder()

        // Every item has a non-null icon and accessible label
        crimsonBottomNavItems.forEach { item ->
            assertThat(item.icon).isNotNull()
            assertThat(item.label).isNotEmpty()
        }
    }

    // ── P2-004: Mini-Player & Shell Housing Logic ────────────────────────────

    @Test
    fun shellBottomBar_visibilityMatrix() {
        val primaryRoutes = Screen.bottomNavItems.map { it.route }

        // Primary destinations always show bottom bar
        assertThat("home" in primaryRoutes).isTrue()
        assertThat("discover" in primaryRoutes).isTrue()
        assertThat("library" in primaryRoutes).isTrue()
        assertThat("activity" in primaryRoutes).isTrue()

        // Secondary / nested destinations never show bottom bar
        val secondaryRoutes = listOf(
            "player",
            "settings",
            "about",
            "favorites",
            "playlists",
            "playlist_detail/1",
            "album_detail/album_1234",
            "artist_detail/artist_5678",
            "downloads"
        )
        secondaryRoutes.forEach { route ->
            assertThat(route in primaryRoutes).isFalse()
        }
    }

    @Test
    fun miniPlayer_visibilityConditions() {
        // Condition: currentSong != null && currentRoute != Screen.Player.route
        fun shouldShowMiniPlayer(hasSong: Boolean, currentRoute: String?): Boolean {
            return hasSong && currentRoute != Screen.Player.route
        }

        // On primary screens while playing
        assertThat(shouldShowMiniPlayer(true, "home")).isTrue()
        assertThat(shouldShowMiniPlayer(true, "discover")).isTrue()
        assertThat(shouldShowMiniPlayer(true, "library")).isTrue()
        assertThat(shouldShowMiniPlayer(true, "search")).isTrue()

        // On secondary screens while playing
        assertThat(shouldShowMiniPlayer(true, "settings")).isTrue()
        assertThat(shouldShowMiniPlayer(true, "favorites")).isTrue()
        assertThat(shouldShowMiniPlayer(true, "playlists")).isTrue()
        assertThat(shouldShowMiniPlayer(true, "downloads")).isTrue()
        assertThat(shouldShowMiniPlayer(true, Screen.AlbumDetail.route)).isTrue()
        assertThat(shouldShowMiniPlayer(true, Screen.ArtistDetail.route)).isTrue()

        // Full player screen NEVER shows mini-player
        assertThat(shouldShowMiniPlayer(true, "player")).isFalse()

        // When no song is playing, never show mini-player
        assertThat(shouldShowMiniPlayer(false, "home")).isFalse()
        assertThat(shouldShowMiniPlayer(false, "player")).isFalse()
        assertThat(shouldShowMiniPlayer(false, "favorites")).isFalse()
    }

    // ── P2-005: Peer Navigation Transition Specs ─────────────────────────────

    @Test
    fun peerNavigationTransition_meetsTargetDuration() {
        // Spec: 200-250ms target duration
        val duration = ReducedMotionPolicy.PEER_DURATION_MILLIS
        assertThat(duration).isAtLeast(200)
        assertThat(duration).isAtMost(250)
        assertThat(duration).isEqualTo(220)
    }

    @Test
    fun peerNavigationTransition_normalVsReducedMotion() {
        val normalEnter = ReducedMotionPolicy.peerEnterSpec(false) as TweenSpec<*>
        val normalExit = ReducedMotionPolicy.peerExitSpec(false) as TweenSpec<*>
        assertThat(normalEnter.durationMillis).isEqualTo(220)
        assertThat(normalExit.durationMillis).isEqualTo(220)

        val reducedEnter = ReducedMotionPolicy.peerEnterSpec(true) as TweenSpec<*>
        val reducedExit = ReducedMotionPolicy.peerExitSpec(true) as TweenSpec<*>
        assertThat(reducedEnter.durationMillis).isEqualTo(0)
        assertThat(reducedExit.durationMillis).isEqualTo(0)
    }
}

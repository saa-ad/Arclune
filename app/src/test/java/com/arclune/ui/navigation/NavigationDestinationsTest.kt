package com.arclune.ui.navigation

import com.arclune.ui.components.defaultAeroNavItems
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class NavigationDestinationsTest {

    @Test
    fun bottomNavItems_containsExactlyFourPrimaryDestinationsInOrder() {
        val routes = Screen.bottomNavItems.map { it.route }
        assertThat(routes).containsExactly(
            Screen.Home.route,
            Screen.Discover.route,
            Screen.Library.route,
            Screen.Activity.route
        ).inOrder()
        assertThat(routes).doesNotContain(Screen.Downloads.route)
        assertThat(routes).doesNotContain(Screen.Playlists.route)
    }

    @Test
    fun defaultAeroNavItems_containsExpectedRoutes() {
        val routes = defaultAeroNavItems.map { it.route }
        assertThat(routes).containsExactly(
            Screen.Home.route,
            Screen.Discover.route,
            Screen.Library.route,
            Screen.Downloads.route
        ).inOrder()
    }
}

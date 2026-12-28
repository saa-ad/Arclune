package com.arclune.ui.navigation

import kotlin.math.abs

/**
 * Horizontal swipe navigation policy for the three primary top-level
 * destinations: Home ↔ Discover ↔ Library.
 *
 * Pure, unit-testable mapping + gesture thresholds. The swipe is an INPUT
 * mechanism only: it resolves an adjacent destination, and navigation itself
 * reuses the existing NavController path (launchSingleTop + popUpTo with
 * saveState/restoreState), so the locked 500 ms peer fade and the Pass 6
 * reduced-motion policy apply unchanged.
 *
 * Direction convention (follows the feature spec): a RIGHT swipe is finger
 * movement toward +x and steps forward (Home → Discover → Library); a LEFT
 * swipe steps back. No wrap-around.
 */
enum class PrimarySwipeDirection {
    LEFT,
    RIGHT
}

object PrimarySwipePolicy {
    /**
     * Minimum horizontal displacement for a deliberate swipe, in dp.
     * Density-independent so the gesture feels identical on all screens.
     * Conservative: small drifts and tap jitter never navigate.
     */
    const val MIN_DISPLACEMENT_DP = 64f

    /**
     * Horizontal dominance ratio: |dx| must strictly exceed
     * |dy| × this ratio. Equality (or vertical dominance) stays a scroll —
     * vertical interactions always win ties.
     */
    const val DIRECTION_DOMINANCE_RATIO = 2f

    /** Logical destination order. Index adjacency defines legal moves. */
    val ORDERED_ROUTES: List<String> = listOf(
        Screen.Home.route,
        Screen.Discover.route,
        Screen.Library.route,
        Screen.Activity.route
    )

    /**
     * Classifies an accumulated gesture into a swipe direction, or null when
     * the gesture must NOT navigate (too small, or not clearly horizontal).
     */
    fun classify(totalDxDp: Float, totalDyDp: Float): PrimarySwipeDirection? {
        val ax = abs(totalDxDp)
        val ay = abs(totalDyDp)
        if (ax < MIN_DISPLACEMENT_DP) return null
        if (ax <= ay * DIRECTION_DOMINANCE_RATIO) return null
        return if (totalDxDp > 0f) PrimarySwipeDirection.RIGHT else PrimarySwipeDirection.LEFT
    }

    /**
     * Resolves the adjacent primary destination for [direction] from
     * [currentRoute], or null at boundaries / for non-primary routes
     * (Player, Search, Settings, … never participate).
     */
    fun adjacentRoute(
        currentRoute: String?,
        direction: PrimarySwipeDirection
    ): String? {
        val baseRoute = currentRoute?.substringBefore('?')
        val index = ORDERED_ROUTES.indexOf(baseRoute)
        if (index == -1) return null
        val target = when (direction) {
            PrimarySwipeDirection.RIGHT -> index + 1
            PrimarySwipeDirection.LEFT -> index - 1
        }
        return ORDERED_ROUTES.getOrNull(target)
    }
}

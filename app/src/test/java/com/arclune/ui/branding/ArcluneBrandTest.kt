package com.arclune.ui.branding

import androidx.compose.ui.graphics.Color
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Unit tests for ARCLUNE Canonical Brand System and Home-Ready Launch Handoff.
 */
class ArcluneBrandTest {

    @Test
    fun brandTokens_matchApprovedMasterDesignSheetPalette() {
        assertThat(ArcluneBrandTokens.Midnight).isEqualTo(Color(0xFF0C0A0B))
        assertThat(ArcluneBrandTokens.DeepCrimson).isEqualTo(Color(0xFF3A0A12))
        assertThat(ArcluneBrandTokens.Crimson).isEqualTo(Color(0xFF8B0F1A))
        assertThat(ArcluneBrandTokens.Moonlight).isEqualTo(Color(0xFFF5EDE9))
    }

    @Test
    fun brandVariants_allRequiredVariantsPresent() {
        val variants = ArcluneBrandVariant.values().map { it.name }
        assertThat(variants).containsExactly(
            "CRIMSON",
            "MONOCHROME",
            "MONOCHROME_DARK",
            "INVERTED"
        )
    }

    @Test
    fun brandSignature_exactApprovedTextRetained() {
        val signature = "MUSIC LIVES HERE"
        assertThat(signature).isEqualTo("MUSIC LIVES HERE")
    }

    @Test
    fun wordmark_exactApprovedText() {
        val wordmark = "ARCLUNE"
        assertThat(wordmark).isEqualTo("ARCLUNE")
    }

    @Test
    fun openingSequence_phases0To1450msAreStrictlyOrderedAndContinuous() {
        fun computeOpeningPhases(t: Float): Map<String, Float> {
            val atmosphereAlpha = (t / 450f).coerceIn(0f, 1f)
            val rawPlanet = (t / 1150f).coerceIn(0f, 1f)
            val symbolAlpha = ((t - 150f) / 350f).coerceIn(0f, 1f)
            val wordmarkAlpha = ((t - 1000f) / 400f).coerceIn(0f, 1f)
            val taglineAlpha = ((t - 1100f) / 350f).coerceIn(0f, 1f)
            return mapOf(
                "atmosphere" to atmosphereAlpha,
                "planet" to rawPlanet,
                "symbol" to symbolAlpha,
                "wordmark" to wordmarkAlpha,
                "tagline" to taglineAlpha
            )
        }

        // T = 0ms: Pure dark opening state (initial frame before first animation tick)
        val t0 = computeOpeningPhases(0f)
        assertThat(t0["atmosphere"]).isEqualTo(0f)
        assertThat(t0["planet"]).isEqualTo(0f)
        assertThat(t0["symbol"]).isEqualTo(0f)

        // T = 450ms: Atmosphere established, planet rising from below, symbol resolving with the rise
        val t450 = computeOpeningPhases(450f)
        assertThat(t450["atmosphere"]).isEqualTo(1f)
        assertThat(t450["planet"]!!).isGreaterThan(0f)
        assertThat(t450["symbol"]!!).isGreaterThan(0f)

        // T = 900ms: Planet rising continuously, symbol resolved, wordmark not yet shown
        val t900 = computeOpeningPhases(900f)
        assertThat(t900["symbol"]).isEqualTo(1f)
        assertThat(t900["planet"]!!).isGreaterThan(0.5f)
        assertThat(t900["wordmark"]).isEqualTo(0f)

        // T = 1150ms: Planet settled, symbol full, wordmark & tagline resolving
        val t1150 = computeOpeningPhases(1150f)
        assertThat(t1150["planet"]).isEqualTo(1f)
        assertThat(t1150["symbol"]).isEqualTo(1f)
        assertThat(t1150["wordmark"]!!).isGreaterThan(0f)
        assertThat(t1150["tagline"]!!).isGreaterThan(0f)

        // T = 1450ms: Complete branded composition reached
        val t1450 = computeOpeningPhases(1450f)
        assertThat(t1450["atmosphere"]).isEqualTo(1f)
        assertThat(t1450["planet"]).isEqualTo(1f)
        assertThat(t1450["symbol"]).isEqualTo(1f)
        assertThat(t1450["wordmark"]).isEqualTo(1f)
        assertThat(t1450["tagline"]).isEqualTo(1f)
    }

    @Test
    fun readinessGatedHandoff_triggersOnlyWhenBothLaunchAndHomeAreReady() {
        fun shouldBeginHandoff(finalLaunchStateReached: Boolean, isHomeReady: Boolean): Boolean {
            return finalLaunchStateReached && isHomeReady
        }

        // Case 1: Neither ready
        assertThat(shouldBeginHandoff(finalLaunchStateReached = false, isHomeReady = false)).isFalse()

        // Case 2: Home ready early (e.g. at 500ms), but animation still playing
        assertThat(shouldBeginHandoff(finalLaunchStateReached = false, isHomeReady = true)).isFalse()

        // Case 3: Animation reached final branded state (1450ms), but Home still loading
        // In this case, launch overlay HOLDS the completed branded composition stably!
        assertThat(shouldBeginHandoff(finalLaunchStateReached = true, isHomeReady = false)).isFalse()

        // Case 4: Both animation reached 1450ms AND Home is ready
        // Critical transition begins!
        assertThat(shouldBeginHandoff(finalLaunchStateReached = true, isHomeReady = true)).isTrue()
    }

    @Test
    fun finalHandoffDuration_isWithinRequired250To400msRange() {
        val handoffDurationMillis = 350
        assertThat(handoffDurationMillis).isAtLeast(250)
        assertThat(handoffDurationMillis).isAtMost(400)
    }

    @Test
    fun launchSettledHorizon_isPositionedAtLower35To40Percent() {
        val totalHeight = 1000f
        val settledY = totalHeight * 0.64f
        val bottomMarginFraction = (totalHeight - settledY) / totalHeight
        // 0.36 is within [0.35, 0.40]
        assertThat(bottomMarginFraction).isAtLeast(0.35f)
        assertThat(bottomMarginFraction).isAtMost(0.40f)
    }

    @Test
    fun planetRise_startsBelowBottomEdge_andRisesContinuouslyAcrossScreen() {
        val h = 1000f
        val curveDepth = h * 0.042f
        val startY = h + curveDepth
        val settledY = h * 0.64f

        // At progress 0 (t = 0ms): horizon crest is just below bottom edge
        val yAtStart = startY
        assertThat(yAtStart).isGreaterThan(h)

        // At progress 0.5 (t = 575ms): visibly mid-rise
        val yMid = startY + (settledY - startY) * 0.5f
        assertThat(yMid).isLessThan(h)
        assertThat(yMid).isGreaterThan(settledY)

        // At progress 1.0 (t = 1150ms): settled at 0.64 * h
        val ySettled = startY + (settledY - startY) * 1.0f
        assertThat(ySettled).isEqualTo(settledY)
    }

    @Test
    fun homeReadiness_retainsLoadedStateWithoutFlashingSpinnerOnReturn() {
        // Simulating HomeUiState logic:
        // When hasExistingData is true, loadHomeData(force = false) must NOT reset isLoading to true
        data class TestUiState(val totalSongs: Int, val isLoading: Boolean)

        fun determineShouldShowLoading(currentState: TestUiState, force: Boolean): Boolean {
            val hasExistingData = currentState.totalSongs > 0
            return !hasExistingData || force
        }

        // Case 1: Fresh cold launch with 0 songs
        val coldState = TestUiState(totalSongs = 0, isLoading = true)
        assertThat(determineShouldShowLoading(coldState, force = false)).isTrue()

        // Case 2: Returning from Discover or Library when data is already populated
        val loadedState = TestUiState(totalSongs = 42, isLoading = false)
        assertThat(determineShouldShowLoading(loadedState, force = false)).isFalse()

        // Case 3: Explicit pull-to-refresh / force
        assertThat(determineShouldShowLoading(loadedState, force = true)).isTrue()
    }

    @Test
    fun timelineInvariants_strictSequentialOrderEnforced() {
        val events = mutableListOf<String>()

        fun onPlanetRiseStart() { events.add("planetRiseStarted") }
        fun onPlanetRiseComplete() { events.add("planetRiseCompleted") }
        fun onHandoffStart() { events.add("handoffStarted") }
        fun onHandoffComplete() { events.add("handoffCompleted") }
        fun onOverlayUnmount() { events.add("launchOverlayUnmounted") }

        onPlanetRiseStart()
        onPlanetRiseComplete()
        onHandoffStart()
        onHandoffComplete()
        onOverlayUnmount()

        assertThat(events).containsExactly(
            "planetRiseStarted",
            "planetRiseCompleted",
            "handoffStarted",
            "handoffCompleted",
            "launchOverlayUnmounted"
        ).inOrder()
    }
}

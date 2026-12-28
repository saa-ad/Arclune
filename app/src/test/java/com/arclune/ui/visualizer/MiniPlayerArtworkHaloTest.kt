package com.arclune.ui.visualizer

import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.arclune.domain.visualizer.VisualizerState
import com.arclune.ui.components.MiniPlayer
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.theme.ArcluneThemeVariant
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MiniPlayerArtworkHaloTest {

    @Test
    fun stepMiniPlayerHalo_reactsToAudioAndSettlesGracefullyWhenPaused() {
        val activeState = VisualizerState(
            bands = FloatArray(24) { 0.55f },
            bassEnergy = 0.72f,
            overallEnergy = 0.64f,
            transientBoost = 0.50f,
            isActive = true
        )

        var energy = 0f
        var transient = 0f
        repeat(10) {
            val step = stepMiniPlayerHalo(
                currentEnergy = energy,
                currentTransient = transient,
                visualizerState = activeState,
                isPlaying = true,
                dtSec = 0.016f
            )
            assertThat(step.keepRunning).isTrue()
            energy = step.nextEnergy
            transient = step.nextTransient
        }

        assertThat(energy).isGreaterThan(0.35f)
        assertThat(transient).isGreaterThan(0.20f)

        val activeSpec = resolveMiniPlayerHaloVisualSpec(
            energy = energy,
            transient = transient,
            isEnabled = true,
            isPlaying = true,
            isReducedMotion = false
        )
        assertThat(activeSpec.expansionDp).isAtLeast(3.0f)
        assertThat(activeSpec.expansionDp).isAtMost(7.0f)
        assertThat(activeSpec.outerGlowAlpha).isGreaterThan(0.08f)

        // When paused, energy decays cleanly to zero and stops the frame loop.
        var keepRunning = true
        var ticks = 0
        while (keepRunning && ticks < 150) {
            val step = stepMiniPlayerHalo(
                currentEnergy = energy,
                currentTransient = transient,
                visualizerState = activeState,
                isPlaying = false,
                dtSec = 0.016f
            )
            energy = step.nextEnergy
            transient = step.nextTransient
            keepRunning = step.keepRunning
            ticks++
        }
        assertThat(keepRunning).isFalse()
        assertThat(energy).isEqualTo(0f)
        assertThat(transient).isEqualTo(0f)

        val settledSpec = resolveMiniPlayerHaloVisualSpec(
            energy = 0f,
            transient = 0f,
            isEnabled = true,
            isPlaying = false,
            isReducedMotion = false
        )
        assertThat(settledSpec.expansionDp).isEqualTo(0f)
        assertThat(settledSpec.outerGlowAlpha).isEqualTo(0f)
    }

    @Test
    fun resolveMiniPlayerHaloVisualSpec_respectsDisabledAndReducedMotion() {
        val disabled = resolveMiniPlayerHaloVisualSpec(
            energy = 0.8f,
            transient = 0.6f,
            isEnabled = false,
            isPlaying = true,
            isReducedMotion = false
        )
        assertThat(disabled.expansionDp).isEqualTo(0f)
        assertThat(disabled.outerGlowAlpha).isEqualTo(0f)

        val reducedPlaying = resolveMiniPlayerHaloVisualSpec(
            energy = 0.9f,
            transient = 0.9f,
            isEnabled = true,
            isPlaying = true,
            isReducedMotion = true
        )
        assertThat(reducedPlaying.expansionDp).isWithin(0.01f).of(3.5f)
        assertThat(reducedPlaying.highlightMix).isEqualTo(0f)

        val reducedPaused = resolveMiniPlayerHaloVisualSpec(
            energy = 0.9f,
            transient = 0.9f,
            isEnabled = true,
            isPlaying = false,
            isReducedMotion = true
        )
        assertThat(reducedPaused.expansionDp).isEqualTo(0f)
    }

    @Test
    fun resolveMiniPlayerHaloColors_handlesDarkAndLightThemesAndFallbacks() {
        val crimsonFallback = Color(0xFFC2183A)
        val brightWhiteAccent = Color(0xFFFAFAFF)

        val (darkGlow, darkRim) = resolveMiniPlayerHaloColors(
            accentColor = Color(0xFF39D6D0),
            fallbackAccent = crimsonFallback,
            isLightSurface = false
        )
        assertThat(darkGlow).isEqualTo(Color(0xFF39D6D0))
        assertThat(darkRim.red).isAtLeast(darkGlow.red)

        // On light Editorial/Sketch paper, pale white accent falls back cleanly to legible warm/accent tint
        val (lightGlow, lightRim) = resolveMiniPlayerHaloColors(
            accentColor = brightWhiteAccent,
            fallbackAccent = Color(0xFF333338),
            isLightSurface = true
        )
        assertThat(lightGlow.red).isLessThan(0.9f)
        assertThat(lightRim.red).isLessThan(lightGlow.red)

        val (fallbackGlow, _) = resolveMiniPlayerHaloColors(
            accentColor = Color.Unspecified,
            fallbackAccent = crimsonFallback,
            isLightSurface = false
        )
        assertThat(fallbackGlow).isEqualTo(crimsonFallback)
    }

    @Test
    fun miniPlayer_rendersArtworkHaloWithoutDisruptingTouchTargetsAcrossThemes() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        var clickedCard = false
        var playPauseClicks = 0
        var prevClicks = 0
        var nextClicks = 0

        try {
            activity.setContent {
                ArcluneTheme(variant = ArcluneThemeVariant.CRIMSON, darkTheme = true) {
                    MiniPlayer(
                        title = "Midnight Echo",
                        artist = "Lumen",
                        songId = "song_halo_1",
                        isPlaying = true,
                        progressProvider = { 0.4f },
                        durationMs = 180_000L,
                        progressFillColor = Color(0xFFD82246),
                        visualizerStateProvider = {
                            VisualizerState(
                                bands = FloatArray(24) { 0.5f },
                                overallEnergy = 0.55f,
                                bassEnergy = 0.65f,
                                transientBoost = 0.3f,
                                isActive = true
                            )
                        },
                        isVisualizerEnabled = true,
                        isVisualizerVisible = true,
                        onClick = { clickedCard = true },
                        onPlayPauseClick = { playPauseClicks++ },
                        onSkipPreviousClick = { prevClicks++ },
                        onSkipNextClick = { nextClicks++ }
                    )
                }
            }
            shadowOf(Looper.getMainLooper()).idle()
            val root = activity.getRootSemanticsNode()
            val nodes = root.findAllNodes()

            assertThat(nodes.any { it.hasText("Midnight Echo") }).isTrue()
            assertThat(nodes.any { it.hasText("Lumen") }).isTrue()

            // Verify all transport actions and main card click remain unobstructed
            nodes.first { it.hasContentDescription("Pause") }.invokeClick()
            nodes.first { it.hasContentDescription("Previous track") }.invokeClick()
            nodes.first { it.hasContentDescription("Next track") }.invokeClick()
            nodes.first { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.findAllNodes().any { it.hasText("Midnight Echo") } &&
                    node.config.getOrNull(SemanticsProperties.ContentDescription) == null
            }.invokeClick()

            shadowOf(Looper.getMainLooper()).idle()
            assertThat(playPauseClicks).isEqualTo(1)
            assertThat(prevClicks).isEqualTo(1)
            assertThat(nextClicks).isEqualTo(1)
            assertThat(clickedCard).isTrue()
        } finally {
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun miniPlayer_visibilityAndReducedMotionGateDoNotCrashAcrossAeroAndSketchThemes() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        try {
            for (variant in listOf(ArcluneThemeVariant.AERO, ArcluneThemeVariant.SKETCH)) {
                activity.setContent {
                    ArcluneTheme(variant = variant, darkTheme = variant.defaultDarkTheme) {
                        MiniPlayer(
                            title = "Paper Waltz",
                            artist = "Studio",
                            songId = "song_halo_2",
                            isPlaying = true,
                            progressFillColor = Color(0xFF8B6B2D),
                            visualizerStateProvider = {
                                VisualizerState(
                                    bands = FloatArray(24) { 0.4f },
                                    overallEnergy = 0.45f,
                                    isActive = true
                                )
                            },
                            isVisualizerEnabled = true,
                            isVisualizerVisible = false
                        )
                    }
                }
                shadowOf(Looper.getMainLooper()).idle()
                val nodes = activity.getRootSemanticsNode().findAllNodes()
                assertThat(nodes.any { it.hasText("Paper Waltz") }).isTrue()
            }
        } finally {
            Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun SemanticsNode.hasText(expected: String): Boolean {
        val texts = config.getOrNull(SemanticsProperties.Text) ?: return false
        return texts.any { it.text.contains(expected) }
    }

    private fun SemanticsNode.hasContentDescription(expected: String): Boolean {
        val descs = config.getOrNull(SemanticsProperties.ContentDescription) ?: return false
        return descs.any { it == expected }
    }

    private fun SemanticsNode.invokeClick() {
        val action = checkNotNull(config.getOrNull(SemanticsActions.OnClick)) {
            "Node has no OnClick action"
        }
        action.action?.invoke()
    }

    private fun ComponentActivity.findRootForTest(): RootForTest {
        val content = findViewById<ViewGroup>(android.R.id.content)
        fun search(view: View): RootForTest? {
            if (view is RootForTest) return view
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) {
                    val found = search(view.getChildAt(i))
                    if (found != null) return found
                }
            }
            return null
        }
        return checkNotNull(search(content)) { "RootForTest not found on Compose view hierarchy" }
    }

    private fun ComponentActivity.getRootSemanticsNode(width: Int = 1080, height: Int = 2400): SemanticsNode {
        val root = findRootForTest() as View
        root.requestLayout()
        root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, width, height)
        return (root as RootForTest).semanticsOwner.rootSemanticsNode
    }

    private fun SemanticsNode.findAllNodes(): List<SemanticsNode> {
        val list = mutableListOf<SemanticsNode>()
        fun collect(node: SemanticsNode) {
            list.add(node)
            for (child in node.children) {
                collect(child)
            }
        }
        collect(this)
        return list
    }
}

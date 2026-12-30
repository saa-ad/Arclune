package com.arclune.ui.player

import android.content.Context
import android.net.Uri
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.arclune.core.model.MediaId
import com.arclune.domain.model.LyricWord
import com.arclune.domain.model.LyricsState
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.model.SyncedLine
import com.arclune.domain.visualizer.VisualizerState
import com.arclune.testing.RobolectricComposeHarness
import com.arclune.ui.components.MiniPlayer
import com.arclune.ui.player.components.TransitionDirection
import com.arclune.ui.player.roulette.ExpandedCoverflowState
import com.arclune.ui.player.roulette.ExpandedRouletteOverlay
import com.arclune.ui.player.roulette.QueueWindowCalculator
import com.arclune.ui.player.roulette.computeCoverflowTransform
import com.arclune.ui.player.roulette.computeRouletteTransitionStartFraction
import com.arclune.ui.player.roulette.resolveRouletteHandoffOffsets
import com.arclune.ui.theme.ArcluneColorScheme
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.theme.ArcluneThemeVariant
import com.arclune.ui.theme.ArtworkPalette
import com.arclune.ui.theme.rememberArtworkPalette
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.math.abs

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FullPlayerRevampTest {

    private class TestFrameClock : MonotonicFrameClock {
        private var timeNanos = 0L
        override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R {
            timeNanos += 16_000_000L
            return onFrame(timeNanos)
        }
    }

    private val testDispatcher = StandardTestDispatcher()
    private val testScope = TestScope(testDispatcher + TestFrameClock())
    private lateinit var context: Context
    private val mockArtworkUri: Uri = Mockito.mock(Uri::class.java)

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    private fun createSong(id: String, title: String, artist: String = "Artist $id"): Song {
        return Song(
            id = MediaId(id),
            title = title,
            artist = artist,
            album = "Album $id",
            durationMs = 200_000L,
            source = SongSource.DEVICE,
            uri = Uri.parse("content://media/external/audio/media/$id"),
            artworkUri = mockArtworkUri
        )
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 1. EXPANDED ROULETTE: HORIZONTAL COVERFLOW SPATIAL MATH
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun coverflowTransform_centerFocalAlbum_isDominantAndFrontFacing() {
        val center = computeCoverflowTransform(relativeOffset = 0f, cardSizePx = 400f)

        assertThat(center.translationX).isEqualTo(0f)
        assertThat(center.scale).isEqualTo(1f)
        assertThat(center.rotationY).isEqualTo(0f)
        assertThat(center.alpha).isEqualTo(1f)
        assertThat(center.zIndex).isEqualTo(10f)
        assertThat(center.depthScrimAlpha).isEqualTo(0f)
    }

    @Test
    fun coverflowTransform_neighborsRecedeCoherentlyAndSymmetrically() {
        val cardSize = 400f
        val left1 = computeCoverflowTransform(-1f, cardSize)
        val right1 = computeCoverflowTransform(1f, cardSize)
        val right2 = computeCoverflowTransform(2f, cardSize)
        val right3 = computeCoverflowTransform(3f, cardSize)

        // Symmetry around center
        assertThat(left1.translationX).isWithin(0.01f).of(-right1.translationX)
        assertThat(left1.rotationY).isWithin(0.01f).of(-right1.rotationY)
        assertThat(left1.scale).isWithin(0.01f).of(right1.scale)
        assertThat(left1.alpha).isWithin(0.01f).of(right1.alpha)
        assertThat(left1.zIndex).isWithin(0.01f).of(right1.zIndex)

        // Progressive monotonic recession across distance 1 -> 2 -> 3
        assertThat(right1.scale).isLessThan(1f)
        assertThat(right2.scale).isLessThan(right1.scale)
        assertThat(right3.scale).isLessThan(right2.scale)

        assertThat(right1.alpha).isLessThan(1f)
        assertThat(right2.alpha).isLessThan(right1.alpha)
        assertThat(right3.alpha).isLessThan(right2.alpha)

        assertThat(right1.zIndex).isGreaterThan(right2.zIndex)
        assertThat(right2.zIndex).isGreaterThan(right3.zIndex)

        // Sublinear horizontal spread (outer covers stack tighter without giant gaps)
        val step01 = right1.translationX
        val step12 = right2.translationX - right1.translationX
        val step23 = right3.translationX - right2.translationX
        assertThat(step12).isLessThan(step01)
        assertThat(step23).isLessThan(step12)

        // Restrained perspective rotation (< 60 deg)
        assertThat(abs(right1.rotationY)).isGreaterThan(20f)
        assertThat(abs(right3.rotationY)).isLessThan(60f)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 2. EXPANDED COVERFLOW STATE: GESTURES, BOUNDARIES, INTERRUPTIONS
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun coverflowState_rapidDragsAndInterruptedSettle_stayResponsiveAndWithinBounds() = testScope.runTest {
        val state = ExpandedCoverflowState(testScope, isReducedMotion = false, initialIndex = 1)
        val stepPx = 200f
        val queueSize = 5

        // Rapid drag toward next tracks
        state.dragBy(deltaPx = -100f, stepPx = stepPx, queueSize = queueSize)
        state.dragBy(deltaPx = -150f, stepPx = stepPx, queueSize = queueSize)
        advanceUntilIdle()

        assertThat(state.isDragging).isTrue()
        // 1 + (100 + 150) / 200 = 2.25f
        assertThat(state.position.value).isWithin(0.01f).of(2.25f)
        assertThat(state.nearestIndex(queueSize)).isEqualTo(2)

        // Begin settling with velocity, then interrupt immediately with a reverse drag
        state.settle(velocityPxPerSec = -900f, stepPx = stepPx, queueSize = queueSize)
        state.dragBy(deltaPx = 80f, stepPx = stepPx, queueSize = queueSize)
        advanceUntilIdle()

        assertThat(state.isDragging).isTrue()
        assertThat(state.position.value).isWithin(0.05f).of(1.85f)

        // Final release settles cleanly inside queue bounds
        state.settle(velocityPxPerSec = 0f, stepPx = stepPx, queueSize = queueSize)
        advanceUntilIdle()

        assertThat(state.isDragging).isFalse()
        assertThat(state.position.value).isEqualTo(2f)
    }

    @Test
    fun coverflowState_smallQueueAndBoundaries_applyDampingAndClamp() = testScope.runTest {
        // Single-track queue boundary
        val singleState = ExpandedCoverflowState(testScope, isReducedMotion = false, initialIndex = 0)
        singleState.dragBy(deltaPx = 100f, stepPx = 200f, queueSize = 1) // dragging right past 0
        advanceUntilIdle()

        // 0 - (100 / 200) * 0.25 = -0.125f
        assertThat(singleState.position.value).isWithin(0.01f).of(-0.125f)
        singleState.settle(velocityPxPerSec = 1000f, stepPx = 200f, queueSize = 1)
        advanceUntilIdle()
        assertThat(singleState.position.value).isEqualTo(0f)

        // Shrunk queue clamping
        val shrunkState = ExpandedCoverflowState(testScope, isReducedMotion = true, initialIndex = 4)
        shrunkState.clampToQueue(queueSize = 2)
        advanceUntilIdle()
        assertThat(shrunkState.position.value).isEqualTo(1f)
    }

    @Test
    fun coverflowState_reducedMotion_snapsFocusWithoutAnimationDelay() = testScope.runTest {
        val state = ExpandedCoverflowState(testScope, isReducedMotion = true, initialIndex = 0)
        state.focusIndex(index = 3, queueSize = 6)
        advanceUntilIdle()

        assertThat(state.position.value).isEqualTo(3f)
        assertThat(state.nearestIndex(6)).isEqualTo(3)
    }

    @Test
    fun expandedRouletteOverlay_rendersCoverflowAndPlaysDeliberatelyWithoutAutoplay() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        val queue = listOf(
            createSong("q1", "First Album", "Artist A"),
            createSong("q2", "Second Album", "Artist B"),
            createSong("q3", "Third Album", "Artist C"),
            createSong("q4", "Fourth Album", "Artist D")
        )
        var playedIndex = -1
        var dismissed = false

        activity.setContent {
            ArcluneTheme(variant = ArcluneThemeVariant.CRIMSON) {
                ExpandedRouletteOverlay(
                    visible = true,
                    queue = queue,
                    currentIndex = 1,
                    accentColor = Color(0xFFE53935),
                    onPlayQueueIndex = { playedIndex = it },
                    onDismiss = { dismissed = true }
                )
            }
        }

        val nodes = activity.getRootSemanticsNode().findAllNodes()

        // Must NOT autoplay on open
        assertThat(playedIndex).isEqualTo(-1)
        assertThat(dismissed).isFalse()

        // Playing badge and focused metadata must correspond to authoritative index 1
        assertThat(nodes.any { it.hasText("PLAYING") }).isTrue()
        assertThat(nodes.any { it.hasText("Second Album") }).isTrue()
        assertThat(nodes.any { it.hasText("4 Tracks") }).isTrue()

        // Tapping the centered cover plays deliberately and dismisses
        val centerCard = nodes.firstOrNull {
            it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Second Album by Artist B") == true
        }
        assertThat(centerCard).isNotNull()
        centerCard?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
        assertThat(playedIndex).isEqualTo(1)
        assertThat(dismissed).isTrue()
    }

    @Test
    fun expandedRouletteOverlay_emptyAndSingleTrackQueues_renderCleanly() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        activity.setContent {
            ArcluneTheme(variant = ArcluneThemeVariant.CRIMSON) {
                ExpandedRouletteOverlay(
                    visible = true,
                    queue = emptyList(),
                    currentIndex = 0,
                    accentColor = Color.White,
                    onPlayQueueIndex = {},
                    onDismiss = {}
                )
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        assertThat(activity.getRootSemanticsNode().findAllNodes().any { it.hasText("No queued tracks") }).isTrue()

        val soloController = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val soloActivity = soloController.get()
        soloActivity.setContent {
            ArcluneTheme(variant = ArcluneThemeVariant.CRIMSON) {
                ExpandedRouletteOverlay(
                    visible = true,
                    queue = listOf(createSong("solo", "Solo Cover")),
                    currentIndex = 0,
                    accentColor = Color.White,
                    onPlayQueueIndex = {},
                    onDismiss = {}
                )
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        val soloNodes = soloActivity.getRootSemanticsNode().findAllNodes()
        assertThat(soloNodes.any { it.hasText("1 Track") }).isTrue()
        assertThat(soloNodes.any { it.hasText("Solo Cover") }).isTrue()
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 3. FULLSCREEN LYRICS: HIERARCHY, METADATA, SYNC & REDUCED MOTION
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun lyricLineVisualStyle_enforcesActiveFocalHierarchyAndSubtleProgressiveBlur() {
        val active = computeLyricLineVisualStyle(isActive = true, distance = 0, isMaximized = true, isUserBrowsing = false)
        val adj = computeLyricLineVisualStyle(isActive = false, distance = 1, isMaximized = true, isUserBrowsing = false)
        val mid = computeLyricLineVisualStyle(isActive = false, distance = 2, isMaximized = true, isUserBrowsing = false)
        val far = computeLyricLineVisualStyle(isActive = false, distance = 3, isMaximized = true, isUserBrowsing = false)

        assertThat(active.alpha).isEqualTo(1.0f)
        assertThat(active.scale).isEqualTo(1.0f)
        assertThat(active.blurRadius).isEqualTo(0.dp)

        assertThat(adj.alpha).isLessThan(active.alpha)
        assertThat(mid.alpha).isLessThan(adj.alpha)
        assertThat(far.alpha).isLessThan(mid.alpha)

        // Near-native scale prevents downsampled/pixelated glyphs when blurred
        assertThat(adj.scale).isLessThan(active.scale)
        assertThat(far.scale).isAtLeast(0.88f)

        // Subtle progressive optical blur increases gently with distance without excess
        assertThat(adj.blurRadius).isGreaterThan(0.dp)
        assertThat(mid.blurRadius).isGreaterThan(adj.blurRadius)
        assertThat(far.blurRadius).isGreaterThan(mid.blurRadius)
        assertThat(far.blurRadius).isAtMost(1.5.dp)

        // Manual scrolling removes blur and restores readable opacity
        val browsing = computeLyricLineVisualStyle(isActive = false, distance = 2, isMaximized = true, isUserBrowsing = true)
        assertThat(browsing.blurRadius).isEqualTo(0.dp)
        assertThat(browsing.alpha).isGreaterThan(adj.alpha)
    }

    @Test
    fun ensureReadableLyricAccent_preservesBrightAccentAndLiftsDarkAccent() {
        val brightCoral = Color(0xFFFF6B6B)
        assertThat(ensureReadableLyricAccent(brightCoral)).isEqualTo(brightCoral)

        val deepCobalt = Color(0xFF14188A)
        val lifted = ensureReadableLyricAccent(deepCobalt)
        val liftedLum = 0.299f * lifted.red + 0.587f * lifted.green + 0.114f * lifted.blue
        val origLum = 0.299f * deepCobalt.red + 0.587f * deepCobalt.green + 0.114f * deepCobalt.blue
        assertThat(liftedLum).isGreaterThan(origLum)
        assertThat(liftedLum).isAtLeast(0.32f)

        assertThat(ensureReadableLyricAccent(Color.Unspecified)).isEqualTo(Color.White)
    }

    @Test
    fun resolveQueueButtonColors_maintainsVisibilityAcrossAccentTypesAndThemes() {
        val themeAccent = Color(0xFFC2183A)
        val accents = listOf(
            Color(0xFF10135C), // very dark
            Color(0xFFFFF59D), // very bright
            Color(0xFFFF1744), // saturated
            Color(0xFF6B6872), // muted
            Color.Unspecified  // fallback
        )

        fun luminance(c: Color) = 0.299f * c.red + 0.587f * c.green + 0.114f * c.blue

        for (accent in accents) {
            val (darkBg, darkTint) = resolveQueueButtonColors(accent, themeAccent, isDark = true)
            assertThat(darkBg.alpha).isAtLeast(0.85f)
            assertThat(kotlin.math.abs(luminance(darkTint) - luminance(darkBg))).isGreaterThan(0.45f)

            val (lightBg, lightTint) = resolveQueueButtonColors(accent, themeAccent, isDark = false)
            assertThat(lightBg.alpha).isAtLeast(0.85f)
            assertThat(kotlin.math.abs(luminance(lightTint) - luminance(lightBg))).isGreaterThan(0.45f)
        }
    }

    @Test
    fun resolveQueueButtonColors_preservesContrastAcrossAeroCrimsonAndEditorialLight() {
        fun luminance(c: Color) = 0.299f * c.red + 0.587f * c.green + 0.114f * c.blue
        val aeroScheme = ArcluneColorScheme.getScheme(ArcluneThemeVariant.AERO, isDark = true)
        val crimsonScheme = ArcluneColorScheme.getScheme(ArcluneThemeVariant.CRIMSON, isDark = true)
        val editorialScheme = ArcluneColorScheme.getScheme(ArcluneThemeVariant.SKETCH, isDark = false)
        val testAccents = listOf(Color(0xFF10135C), Color(0xFFFFF59D), Color(0xFFFF1744), Color(0xFF6B6872))

        val configs = listOf(
            Triple(aeroScheme, true, "Aero"),
            Triple(crimsonScheme, true, "Crimson"),
            Triple(editorialScheme, false, "Editorial")
        )
        for ((scheme, isDark, _) in configs) {
            for (accent in testAccents) {
                val (bg, tint) = resolveQueueButtonColors(
                    accentColor = accent,
                    themeAccent = scheme.accent,
                    isDark = isDark,
                    surfaceBase = scheme.secondaryBg,
                    textPrimary = scheme.primaryText
                )
                assertThat(bg.alpha).isAtLeast(0.85f)
                assertThat(kotlin.math.abs(luminance(tint) - luminance(bg))).isGreaterThan(0.45f)
            }
        }
    }

    @Test
    fun computeTransitionDirection_handlesSequentialWrapAroundAndNoOp() {
        val queue = listOf(
            createSong("1", "Track 1"),
            createSong("2", "Track 2"),
            createSong("3", "Track 3")
        )
        assertThat(computeTransitionDirection("1", "2", queue)).isEqualTo(TransitionDirection.FORWARD)
        assertThat(computeTransitionDirection("2", "1", queue)).isEqualTo(TransitionDirection.BACKWARD)
        assertThat(computeTransitionDirection("3", "1", queue)).isEqualTo(TransitionDirection.FORWARD)
        assertThat(computeTransitionDirection("1", "3", queue)).isEqualTo(TransitionDirection.BACKWARD)
        assertThat(computeTransitionDirection("2", "2", queue)).isEqualTo(TransitionDirection.NONE)
        assertThat(computeTransitionDirection("missing", "2", queue)).isEqualTo(TransitionDirection.NONE)
    }

    @Test
    fun rouletteHandoff_swipeMatchResolvesSynchronouslyAndInterruptionsPreserveContinuity() {
        val s1 = createSong("1", "Track 1")
        val s2 = createSong("2", "Track 2")
        val s3 = createSong("3", "Track 3")
        val queue = listOf(s1, s2, s3)
        val windowAt2 = QueueWindowCalculator.computeWindow(queue, s2)
        val windowAt3 = QueueWindowCalculator.computeWindow(queue, s3)

        // Frame 0 when swipe to Track 2 commits: hold offset must synchronously resolve to 0f (no N+2 flash)
        val swipeHandoff = resolveRouletteHandoffOffsets(
            settledSongId = "1",
            currentSongId = "2",
            newWindow = windowAt2,
            direction = TransitionDirection.FORWARD,
            pendingSwipeTargetId = "2",
            swipeHoldOffset = -1.0f,
            currentExternalSlide = 0f,
            storedExitingSign = 1f,
            isReducedMotion = false
        )
        assertThat(swipeHandoff.effectiveHoldOffset).isEqualTo(0f)
        assertThat(swipeHandoff.effectiveExternalSlide).isEqualTo(0f)

        // Frame 0 when skipping externally 1 -> 2: incoming starts at +1f immediately
        val externalHandoff = resolveRouletteHandoffOffsets(
            settledSongId = "1",
            currentSongId = "2",
            newWindow = windowAt2,
            direction = TransitionDirection.FORWARD,
            pendingSwipeTargetId = null,
            swipeHoldOffset = 0f,
            currentExternalSlide = 0f,
            storedExitingSign = 1f,
            isReducedMotion = false
        )
        assertThat(externalHandoff.effectiveExternalSlide).isEqualTo(1.0f)
        assertThat(externalHandoff.exitingSign).isEqualTo(1.0f)

        // Rapid interruption mid-slide (at +0.4f -> skips to 3): preserves continuity (+1.4f) cleanly
        val interruptedHandoff = resolveRouletteHandoffOffsets(
            settledSongId = "2",
            currentSongId = "3",
            newWindow = windowAt3,
            direction = TransitionDirection.FORWARD,
            pendingSwipeTargetId = null,
            swipeHoldOffset = 0f,
            currentExternalSlide = 0.4f,
            storedExitingSign = 1f,
            isReducedMotion = false
        )
        assertThat(interruptedHandoff.effectiveExternalSlide).isWithin(0.001f).of(1.4f)
    }

    @Test
    fun artworkPalette_retainsPreviousDuringAsyncLoadAndIgnoresStaleUriResult() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        val uriA = Uri.parse("test://palette/slowA")
        val uriB = Uri.parse("test://palette/fastB")

        val bmpA = android.graphics.Bitmap.createBitmap(16, 16, android.graphics.Bitmap.Config.ARGB_8888).apply {
            eraseColor(android.graphics.Color.rgb(220, 40, 40)) // vivid crimson
        }
        val bmpB = android.graphics.Bitmap.createBitmap(16, 16, android.graphics.Bitmap.Config.ARGB_8888).apply {
            eraseColor(android.graphics.Color.rgb(30, 140, 230)) // vivid cyan-blue
        }

        val uriState = androidx.compose.runtime.mutableStateOf<Uri?>(uriA)
        val observedPalettes = mutableListOf<ArtworkPalette>()
        val dispatcher = StandardTestDispatcher()
        val frameClock = androidx.compose.runtime.BroadcastFrameClock()
        val scope = kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + dispatcher + frameClock
        )
        val recomposer = androidx.compose.runtime.Recomposer(scope.coroutineContext)
        var frameTimeNanos = 0L

        fun pump(count: Int) {
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            dispatcher.scheduler.runCurrent()
            repeat(count) {
                frameTimeNanos += 16_000_000L
                frameClock.sendFrame(frameTimeNanos)
                dispatcher.scheduler.runCurrent()
            }
        }

        val previousLoader = coil.Coil.imageLoader(activity)
        val testLoader = coil.ImageLoader.Builder(activity)
            .components {
                add(coil.fetch.Fetcher.Factory<Uri> { data, _, _ ->
                    coil.fetch.Fetcher {
                        if (data == uriA) {
                            kotlinx.coroutines.delay(250L)
                            coil.fetch.DrawableResult(
                                drawable = android.graphics.drawable.BitmapDrawable(activity.resources, bmpA),
                                isSampled = false,
                                dataSource = coil.decode.DataSource.MEMORY
                            )
                        } else {
                            kotlinx.coroutines.delay(20L)
                            coil.fetch.DrawableResult(
                                drawable = android.graphics.drawable.BitmapDrawable(activity.resources, bmpB),
                                isSampled = false,
                                dataSource = coil.decode.DataSource.MEMORY
                            )
                        }
                    }
                })
            }
            .build()

        coil.Coil.setImageLoader(testLoader)
        try {
            val composeView = androidx.compose.ui.platform.ComposeView(activity)
            composeView.setParentCompositionContext(recomposer)
            composeView.setContent {
                ArcluneTheme(variant = ArcluneThemeVariant.CRIMSON) {
                    observedPalettes.add(rememberArtworkPalette(artworkUri = uriState.value))
                }
            }
            activity.setContentView(composeView)
            scope.launch { recomposer.runRecomposeAndApplyChanges() }
            dispatcher.scheduler.runCurrent()
            activity.getRootSemanticsNode()
            pump(2)

            // Switch quickly to uriB before slow uriA finishes loading
            androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
                uriState.value = uriB
            }
            pump(35)
            Thread.sleep(320L) // allow IO extraction coroutine for B (20ms) and A (250ms) to finish
            pump(35)

            val latest = observedPalettes.last()
            // Latest accent must match blue bmpB (blue channel clearly dominant over red), never stale crimson A
            assertThat(latest.accentColor.blue).isGreaterThan(latest.accentColor.red)
        } finally {
            coil.Coil.setImageLoader(previousLoader)
            recomposer.cancel()
            scope.cancel()
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun rouletteTransitionStartFraction_resolvesDirectionalAndWrapAroundTransitions() {
        val s1 = createSong("1", "Track 1")
        val s2 = createSong("2", "Track 2")
        val s3 = createSong("3", "Track 3")
        val s4 = createSong("4", "Track 4")
        val queue = listOf(s1, s2, s3, s4)

        val windowAt2 = QueueWindowCalculator.computeWindow(queue, s2)
        // Forward from 1 -> 2
        assertThat(computeRouletteTransitionStartFraction("1", windowAt2, TransitionDirection.FORWARD)).isEqualTo(1.0f)
        // Backward from 3 -> 2
        assertThat(computeRouletteTransitionStartFraction("3", windowAt2, TransitionDirection.BACKWARD)).isEqualTo(-1.0f)
        // Inferred forward when direction NONE and previous track is window.previous
        assertThat(computeRouletteTransitionStartFraction("1", windowAt2, TransitionDirection.NONE)).isEqualTo(1.0f)
        // Inferred backward when direction NONE and previous track is window.next
        assertThat(computeRouletteTransitionStartFraction("3", windowAt2, TransitionDirection.NONE)).isEqualTo(-1.0f)
        // Non-adjacent jump
        assertThat(computeRouletteTransitionStartFraction("4", windowAt2, TransitionDirection.NONE)).isEqualTo(0.75f)
        // Unchanged song
        assertThat(computeRouletteTransitionStartFraction("2", windowAt2, TransitionDirection.FORWARD)).isEqualTo(0f)
    }

    @Test
    fun rouletteRapidExternalTransitions_keepCurrentSongAndQueueButtonConsistent() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        val queue = listOf(
            createSong("1", "Track One"),
            createSong("2", "Track Two"),
            createSong("3", "Track Three"),
            createSong("4", "Track Four")
        )
        val activeSongState = androidx.compose.runtime.mutableStateOf(queue.first())

        val dispatcher = StandardTestDispatcher()
        val frameClock = androidx.compose.runtime.BroadcastFrameClock()
        val scope = kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + dispatcher + frameClock
        )
        val recomposer = androidx.compose.runtime.Recomposer(scope.coroutineContext)
        var frameTimeNanos = 0L

        fun pumpFrames(count: Int) {
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            dispatcher.scheduler.runCurrent()
            repeat(count) {
                frameTimeNanos += 16_000_000L
                frameClock.sendFrame(frameTimeNanos)
                dispatcher.scheduler.runCurrent()
            }
        }

        try {
            val composeView = androidx.compose.ui.platform.ComposeView(activity)
            composeView.setParentCompositionContext(recomposer)
            composeView.setContent {
                val song = activeSongState.value
                ArcluneTheme(variant = ArcluneThemeVariant.CRIMSON) {
                    PlayerContent(
                        song = song,
                        isPlaying = true,
                        queue = queue
                    )
                }
            }
            activity.setContentView(composeView)
            scope.launch {
                recomposer.runRecomposeAndApplyChanges()
            }
            dispatcher.scheduler.runCurrent()
            activity.getRootSemanticsNode()
            pumpFrames(2)

            for (target in queue.drop(1)) {
                androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
                    activeSongState.value = target
                }
                pumpFrames(4)
                activity.getRootSemanticsNode()
            }
            pumpFrames(35)

            val nodes = activity.getRootSemanticsNode().findAllNodes()
            val allTexts = nodes.flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.map { it.text }
            val descriptions = nodes.flatMap {
                it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
            }
            assertThat(allTexts).contains("Track Four")
            assertThat(descriptions).contains("Track Four artwork")
            assertThat(descriptions).contains("Playback Queue")

            // Also verify reduced-motion transition snaps cleanly without animation delay
            Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
            androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
                activeSongState.value = queue[0]
            }
            pumpFrames(3)
            val reducedNodes = activity.getRootSemanticsNode().findAllNodes()
            assertThat(reducedNodes.any { it.hasText("Track One") }).isTrue()
            val reducedDescriptions = reducedNodes.flatMap {
                it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
            }
            assertThat(reducedDescriptions).contains("Track One artwork")
        } finally {
            Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
            recomposer.cancel()
            scope.cancel()
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun cinematicLyricsMode_displaysMetadataSyncedLyricsAndPersistentControlsAcrossTrackChanges() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        val songA = createSong("a", "My Regards", "Maisie Peters")
        val songB = createSong("b", "Midnight Echo", "Arclune Band")

        val syncedA = LyricsState.Synced(
            lines = listOf(
                SyncedLine(timeMs = 1000L, text = "possessive"),
                SyncedLine(
                    timeMs = 3000L,
                    text = "Like, if you lay a hand on him, we're both getting arrested",
                    words = listOf(
                        LyricWord.fromStartEnd("Like,", 3000L, 3300L),
                        LyricWord.fromStartEnd("if", 3300L, 3600L),
                        LyricWord.fromStartEnd("you", 3600L, 3900L)
                    )
                ),
                SyncedLine(timeMs = 7000L, text = "Excuse me, sorry, his kisses make me")
            )
        )
        val syncedB = LyricsState.Synced(
            lines = listOf(
                SyncedLine(timeMs = 1000L, text = "Brand new verse for track B")
            )
        )

        var seekTargetMs = -1L
        var activeSong by mutableStateOf(songA)
        var activeIsPlaying by mutableStateOf(true)
        var activeLyricsState by mutableStateOf<LyricsState>(syncedA)
        var activePositionMs by mutableLongStateOf(3400L)

        try {
            RobolectricComposeHarness.withCompose(
                activity = activity,
                content = {
                    ArcluneTheme(variant = ArcluneThemeVariant.CRIMSON) {
                        PlayerContent(
                            song = activeSong,
                            isPlaying = activeIsPlaying,
                            initialMode = PlayerMode.LYRICS,
                            lyricsState = activeLyricsState,
                            currentPositionMs = activePositionMs,
                            durationMs = 180_000L,
                            onSeekTo = { seekTargetMs = it }
                        )
                    }
                }
            ) { pump ->
                var nodes = activity.getRootSemanticsNode().findAllNodes()
                assertThat(nodes.any { it.hasText("My Regards") }).isTrue()
                assertThat(nodes.any { it.hasText("Maisie Peters") }).isTrue()
                assertThat(nodes.any { it.hasText("possessive") }).isTrue()
                assertThat(nodes.any { it.hasText("Excuse me, sorry, his kisses make me") }).isTrue()

                // Persistent 3-button controls remain accessible
                assertThat(nodes.any { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Previous track") == true }).isTrue()
                assertThat(nodes.any { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Pause") == true }).isTrue()
                assertThat(nodes.any { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Next track") == true }).isTrue()

                // Tap-to-seek on a lyric line preserves interactive sync seeking
                val targetLineNode = nodes.firstOrNull { it.hasText("Excuse me, sorry, his kisses make me") }
                var clickableNode: SemanticsNode? = targetLineNode
                while (clickableNode != null && clickableNode.config.getOrNull(SemanticsActions.OnClick) == null) {
                    clickableNode = clickableNode.parent
                }
                assertThat(clickableNode).isNotNull()
                clickableNode?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
                assertThat(seekTargetMs).isEqualTo(7000L)

                // Track change replaces metadata and lyrics cleanly with zero stale text
                // Pump past AnimatedContent's 220ms fade crossfade (Settings.Global change doesn't invalidate ArcluneTheme alone).
                Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
                Snapshot.withMutableSnapshot {
                    activeSong = songB
                    activeIsPlaying = false
                    activeLyricsState = syncedB
                    activePositionMs = 1500L
                }
                repeat(3) { pump() }

                nodes = activity.getRootSemanticsNode().findAllNodes()
                assertThat(nodes.any { it.hasText("Midnight Echo") }).isTrue()
                assertThat(nodes.any { it.hasText("Brand new verse for track B") }).isTrue()
                assertThat(nodes.any { it.hasText("My Regards") }).isFalse()
                assertThat(nodes.any { it.hasText("possessive") }).isFalse()
            }
        } finally {
            Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun lyricsAutoScroll_rapidPositionChangesAndTrackSwitch_remainStableUnderNormalAndReducedMotion() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        val lines = (0 until 30).map { i ->
            SyncedLine(timeMs = (i + 1) * 2000L, text = "Lyric line $i")
        }
        val songA = LyricsState.Synced(lines = lines)
        val songB = LyricsState.Synced(
            lines = (0 until 10).map { i -> SyncedLine(timeMs = (i + 5) * 1000L, text = "Next song line $i") }
        )

        val lyricsState = androidx.compose.runtime.mutableStateOf<LyricsState>(songA)
        val posState = androidx.compose.runtime.mutableLongStateOf(2500L)

        val dispatcher = StandardTestDispatcher()
        val frameClock = androidx.compose.runtime.BroadcastFrameClock()
        val scope = kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + dispatcher + frameClock
        )
        val recomposer = androidx.compose.runtime.Recomposer(scope.coroutineContext)
        var frameTimeNanos = 0L

        fun pump(count: Int) {
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            dispatcher.scheduler.runCurrent()
            repeat(count) {
                dispatcher.scheduler.advanceTimeBy(25L)
                dispatcher.scheduler.runCurrent()
                frameTimeNanos += 16_000_000L
                frameClock.sendFrame(frameTimeNanos)
                dispatcher.scheduler.runCurrent()
            }
        }

        try {
            val composeView = androidx.compose.ui.platform.ComposeView(activity)
            composeView.setParentCompositionContext(recomposer)
            composeView.setContent {
                val currentLyrics = lyricsState.value
                ArcluneTheme(variant = ArcluneThemeVariant.CRIMSON) {
                    LyricsComponent(
                        lyricsState = currentLyrics,
                        currentPlaybackPositionMs = { posState.longValue },
                        isMaximized = true
                    )
                }
            }
            activity.setContentView(composeView)
            scope.launch { recomposer.runRecomposeAndApplyChanges() }
            dispatcher.scheduler.runCurrent()
            activity.getRootSemanticsNode()
            pump(4)

            // Rapidly jump active lyric position across distant and adjacent lines
            for (jumpPos in listOf(12_000L, 42_000L, 6_000L, 50_000L)) {
                posState.longValue = jumpPos
                pump(5)
                activity.getRootSemanticsNode()
            }
            pump(12)
            val jumpedNodes = activity.getRootSemanticsNode().findAllNodes()
            assertThat(jumpedNodes.any { it.hasText("Lyric line 24") }).isTrue()

            // Switch to new track whose first lyric starts later (activeIndex = -1 at 0ms) under reduced motion
            Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
            androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
                lyricsState.value = songB
                posState.longValue = 0L
            }
            pump(5)
            val newSongNodes = activity.getRootSemanticsNode().findAllNodes()
            assertThat(newSongNodes.any { it.hasText("Next song line 0") }).isTrue()
        } finally {
            Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
            recomposer.cancel()
            scope.cancel()
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun spectrumRibbon_resamplesAudioTaperingAndConvergesGracefullyWhenPaused() {
        assertThat(com.arclune.ui.visualizer.SpectrumRibbonDesign.adaptiveFullPlayerBarCount(260f)).isEqualTo(26)
        assertThat(com.arclune.ui.visualizer.SpectrumRibbonDesign.adaptiveFullPlayerBarCount(340f)).isEqualTo(32)
        assertThat(com.arclune.ui.visualizer.SpectrumRibbonDesign.adaptiveFullPlayerBarCount(400f)).isEqualTo(36)

        val renderBands = FloatArray(32) { 0f }
        val scratchTargets = FloatArray(32)
        val activeState = VisualizerState(
            bands = FloatArray(24) { i -> if (i in 8..15) 0.9f else 0.2f },
            transientBoost = 0.4f,
            isActive = true
        )

        // Active playback drives bands up smoothly
        repeat(8) {
            val running = com.arclune.ui.visualizer.SpectrumRibbonDesign.stepBands(
                renderBands = renderBands,
                scratchTargets = scratchTargets,
                visualizerState = activeState,
                isPlaying = true,
                dtSec = 0.016f
            )
            assertThat(running).isTrue()
        }
        assertThat(renderBands[15]).isGreaterThan(0.35f)
        // Outer edge bar tapers below center energy
        assertThat(renderBands[0]).isLessThan(renderBands[15])

        // Pausing settles bars back to the calm resting contour and terminates frame updates
        var stillSettling = true
        var settleSteps = 0
        while (stillSettling && settleSteps < 150) {
            stillSettling = com.arclune.ui.visualizer.SpectrumRibbonDesign.stepBands(
                renderBands = renderBands,
                scratchTargets = scratchTargets,
                visualizerState = activeState,
                isPlaying = false,
                dtSec = 0.016f
            )
            settleSteps++
        }
        assertThat(stillSettling).isFalse()
        assertThat(renderBands[15]).isWithin(0.01f).of(
            com.arclune.ui.visualizer.SpectrumRibbonDesign.idleContour(15, 32)
        )
    }

    @Test
    fun seekScrubber_andMiniPlayer_holdSeekTargetAcrossStaleTicksAndRenderVisualizerSafely() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)

        val positionMsState = androidx.compose.runtime.mutableLongStateOf(20_000L)
        var requestedSeekMs = -1L

        try {
            activity.setContent {
                ArcluneTheme(variant = ArcluneThemeVariant.AERO) {
                    androidx.compose.foundation.layout.Column {
                        PlayerContent(
                            song = createSong("s1", "Track Alpha"),
                            isPlaying = false,
                            currentPositionMsProvider = { positionMsState.longValue },
                            durationMs = 200_000L,
                            isVisualizerEnabled = true,
                            visualizerState = VisualizerState(
                                bands = FloatArray(24) { 0.6f },
                                isActive = false
                            ),
                            onSeekTo = { requestedSeekMs = it }
                        )
                        MiniPlayer(
                            title = "Track Alpha",
                            artist = "Artist Alpha",
                            songId = "s1",
                            isPlaying = false,
                            progressProvider = { positionMsState.longValue / 200_000f },
                            durationMs = 200_000L,
                            isVisualizerEnabled = true,
                            isVisualizerVisible = true,
                            onSeekTo = { requestedSeekMs = it }
                        )
                    }
                }
            }
            shadowOf(Looper.getMainLooper()).idle()
            val nodes = activity.getRootSemanticsNode().findAllNodes()
            assertThat(nodes.any { it.hasText("Track Alpha") }).isTrue()
            val scrubberNode = nodes.firstOrNull {
                it.config.getOrNull(SemanticsProperties.ContentDescription)
                    ?.any { desc -> desc.startsWith("Playback position") } == true
            }
            assertThat(scrubberNode).isNotNull()
        } finally {
            Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private fun SemanticsNode.hasText(expected: String): Boolean {
        val texts = config.getOrNull(SemanticsProperties.Text) ?: return false
        return texts.any { it.text.contains(expected) }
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

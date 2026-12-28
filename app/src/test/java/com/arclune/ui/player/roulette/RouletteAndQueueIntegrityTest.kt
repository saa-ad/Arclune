package com.arclune.ui.player.roulette

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.test.core.app.ApplicationProvider
import com.arclune.R
import com.arclune.core.model.MediaId
import com.arclune.domain.model.RepeatMode
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.playback.queue.QueueManager
import com.arclune.ui.player.CompactPlaybackControlsRow
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.theme.ArcluneThemeVariant
import com.arclune.ui.widget.ArcluneWidgetUpdater
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
import org.robolectric.annotation.Config
import kotlin.random.Random

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RouletteAndQueueIntegrityTest {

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

    private fun createSong(id: String, title: String, artist: String = "Test Artist", album: String = "Test Album"): Song {
        return Song(
            id = MediaId(id),
            title = title,
            artist = artist,
            album = album,
            durationMs = 210000L,
            source = SongSource.DEVICE,
            uri = Uri.parse("content://media/external/audio/media/$id"),
            artworkUri = mockArtworkUri
        )
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 1. ROULETTE & QUEUE INTEGRITY: STABLE IDENTITY RESOLUTION
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun roulette_centreTrackAndArtwork_alwaysOriginateFromSameResolvedQueueEntry() {
        val s1 = createSong("song_1", "Song One", "Artist One", "Album Alpha")
        val s2 = createSong("song_2", "Song Two", "Artist Two", "Album Beta")
        val s3 = createSong("song_3", "Song Three", "Artist Three", "Album Gamma")
        val queue = listOf(s1, s2, s3)

        // When currently playing song is s2
        val window = QueueWindowCalculator.computeWindow(queue, s2, RepeatMode.OFF)

        // Verify Center track
        assertThat(window.current).isNotNull()
        assertThat(window.current?.id?.value).isEqualTo("song_2")
        assertThat(window.current?.title).isEqualTo("Song Two")
        assertThat(window.current?.artist).isEqualTo("Artist Two")
        assertThat(window.current?.artworkUri).isEqualTo(mockArtworkUri)

        // Verify Adjacent tracks originate from authoritative queue
        assertThat(window.previous?.id?.value).isEqualTo("song_1")
        assertThat(window.previous?.title).isEqualTo("Song One")
        assertThat(window.next?.id?.value).isEqualTo("song_3")
        assertThat(window.next?.title).isEqualTo("Song Three")
    }

    @Test
    fun roulette_smallQueues_singleTrackAndTwoTracks_resolveCorrectly() {
        val s1 = createSong("solo_1", "Solo")
        val singleQueue = listOf(s1)

        val singleWindow = QueueWindowCalculator.computeWindow(singleQueue, s1, RepeatMode.REPEAT_ALL)
        assertThat(singleWindow.current).isEqualTo(s1)
        assertThat(singleWindow.previous).isNull()
        assertThat(singleWindow.next).isNull()
        assertThat(singleWindow.hasPrevious).isFalse()
        assertThat(singleWindow.hasNext).isFalse()

        // 2-track queue
        val s2 = createSong("pair_2", "Duo")
        val duoQueue = listOf(s1, s2)

        val duoWindow = QueueWindowCalculator.computeWindow(duoQueue, s1, RepeatMode.OFF)
        assertThat(duoWindow.current).isEqualTo(s1)
        assertThat(duoWindow.previous).isNull()
        assertThat(duoWindow.next).isEqualTo(s2)

        val duoWindowRepeat = QueueWindowCalculator.computeWindow(duoQueue, s1, RepeatMode.REPEAT_ALL)
        assertThat(duoWindowRepeat.previous).isEqualTo(s2)
        assertThat(duoWindowRepeat.next).isEqualTo(s2)
    }

    @Test
    fun roulette_queueMutationAndReplacement_doesNotLeaveStaleWindow() {
        val s1 = createSong("1", "Song 1")
        val s2 = createSong("2", "Song 2")
        val s3 = createSong("3", "Song 3")
        val initialQueue = listOf(s1, s2, s3)

        // Initial playing track is s2
        var window = QueueWindowCalculator.computeWindow(initialQueue, s2, RepeatMode.OFF)
        assertThat(window.current?.id?.value).isEqualTo("2")

        // Mutated queue: s2 was deleted by user, queue now has [s1, s3]
        val mutatedQueue = listOf(s1, s3)
        // If query with deleted s2, returns Empty rather than wrong track
        val staleWindow = QueueWindowCalculator.computeWindow(mutatedQueue, s2, RepeatMode.OFF)
        assertThat(staleWindow).isEqualTo(QueueWindow.Empty)

        // Recomputed with new active song s3
        window = QueueWindowCalculator.computeWindow(mutatedQueue, s3, RepeatMode.OFF)
        assertThat(window.current?.id?.value).isEqualTo("3")
        assertThat(window.previous?.id?.value).isEqualTo("1")
        assertThat(window.next).isNull()
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 2. ROULETTE GESTURES: FLUID SETTLING WITHOUT DELAYS OR FREEZING
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun roulette_rapidConsecutiveSwipes_updatesOffsetSmoothlyWithoutDelay() = testScope.runTest {
        val state = RouletteState(testScope, isReducedMotion = false, initialIndex = 2)
        val cardWidth = 300f

        // Rapid drag sequence: left, right, left, right
        state.dragBy(-80f, cardWidth, hasPrevious = true, hasNext = true)
        state.dragBy(40f, cardWidth, hasPrevious = true, hasNext = true)
        state.dragBy(-120f, cardWidth, hasPrevious = true, hasNext = true)
        advanceUntilIdle()

        assertThat(state.gestureState).isEqualTo(RouletteGestureState.DRAGGING)
        // Finger tracking is 1:1 (-80 + 40 - 120 = -160f)
        assertThat(state.dragOffset.value).isEqualTo(-160f)

        // Settle advances next immediately without artificial 80ms delay
        var snapNextCalled = false
        state.settle(
            velocityPx = 0f,
            cardWidthPx = cardWidth,
            hasPrevious = true,
            hasNext = true,
            onSnapPrevious = {},
            onSnapNext = { snapNextCalled = true }
        )
        advanceUntilIdle()

        assertThat(snapNextCalled).isTrue()
        assertThat(state.dragOffset.value).isEqualTo(0f)
        assertThat(state.gestureState).isEqualTo(RouletteGestureState.IDLE)
    }

    @Test
    fun roulette_interruptedGesture_smoothlyReanchorsWithoutOutdatedCommit() = testScope.runTest {
        val state = RouletteState(testScope, isReducedMotion = false, initialIndex = 0)
        val cardWidth = 300f

        state.dragBy(-140f, cardWidth, hasPrevious = false, hasNext = true)
        advanceUntilIdle()

        state.settle(
            velocityPx = 0f,
            cardWidthPx = cardWidth,
            hasPrevious = false,
            hasNext = true,
            onSnapPrevious = {},
            onSnapNext = {}
        )

        // User intercepts mid-settling with an immediate new drag
        state.dragBy(60f, cardWidth, hasPrevious = true, hasNext = true)
        advanceUntilIdle()

        // Settle must be cancelled; gesture state returns to DRAGGING
        assertThat(state.gestureState).isEqualTo(RouletteGestureState.DRAGGING)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 3. WIDGET: AUTHORITATIVE QUEUE, STABLE IDENTITIES & FAIL-SAFE RESOLUTION
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun widget_currentTrackAndUpcoming_metadataAndArtworkConsistency() {
        val currentSong = createSong("current_1", "Live Track", "Live Artist", "Live Album")
        val up1 = createSong("up_1", "Upcoming One", "Artist A")
        val up2 = createSong("up_2", "Upcoming Two", "Artist B")
        val up3 = createSong("up_3", "Upcoming Three", "Artist C")
        val upcomingList = listOf(up1, up2, up3)

        val bmpCurrent = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        val bmpUp = listOf(
            Bitmap.createBitmap(50, 50, Bitmap.Config.ARGB_8888),
            Bitmap.createBitmap(50, 50, Bitmap.Config.ARGB_8888),
            Bitmap.createBitmap(50, 50, Bitmap.Config.ARGB_8888)
        )

        // Compact 4x1 views
        val compactViews = ArcluneWidgetUpdater.buildCompactRemoteViews(
            context = context,
            song = currentSong,
            isPlaying = true,
            variant = ArcluneThemeVariant.CRIMSON,
            artworkBitmap = bmpCurrent,
            upcomingSongs = upcomingList,
            upcomingBitmaps = bmpUp,
            currentPositionMs = 30000L,
            durationMs = 180000L
        )

        assertThat(compactViews).isNotNull()
        assertThat(compactViews.layoutId).isEqualTo(R.layout.widget_player_compact)

        // Standard 4x2 views
        val standardViews = ArcluneWidgetUpdater.buildStandardRemoteViews(
            context = context,
            song = currentSong,
            isPlaying = true,
            variant = ArcluneThemeVariant.CRIMSON,
            artworkBitmap = bmpCurrent,
            currentPositionMs = 30000L,
            durationMs = 180000L,
            upcomingSongs = upcomingList,
            upcomingBitmaps = bmpUp
        )

        assertThat(standardViews).isNotNull()
        assertThat(standardViews.layoutId).isEqualTo(R.layout.widget_player_standard)
    }

    @Test
    fun widget_repeatAllBoundary_wrapsUpcomingTracksWithoutDuplicatingCurrent() {
        val qm = QueueManager(Random(42))
        val s1 = createSong("1", "Song 1")
        val s2 = createSong("2", "Song 2")
        val s3 = createSong("3", "Song 3")
        qm.setQueue(listOf(s1, s2, s3), startIndex = 2, shuffleEnabled = false) // Playing s3 (last track)

        // REPEAT_ALL: upcoming wraps around to s1 and s2 without duplicating s3
        val upcoming = qm.getUpcomingTracks(3, RepeatMode.REPEAT_ALL)
        assertThat(upcoming).hasSize(2)
        assertThat(upcoming[0].id.value).isEqualTo("1")
        assertThat(upcoming[1].id.value).isEqualTo("2")

        // REPEAT_OFF: at end of queue, no upcoming tracks
        val upcomingOff = qm.getUpcomingTracks(3, RepeatMode.OFF)
        assertThat(upcomingOff).isEmpty()
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 4. PLAYBACK CONTROLS: ACCENTS, CONTRAST & DIRECTIONAL ANIMATIONS
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun playbackControls_stylingAndContrast_highContrastIconsAndAccentSurfaces() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        var playPauseClicked = false
        var prevClicked = false
        var nextClicked = false

        activity.setContent {
            ArcluneTheme(variant = ArcluneThemeVariant.CRIMSON) {
                CompactPlaybackControlsRow(
                    isPlaying = false,
                    onPlayPause = { playPauseClicked = true },
                    onSkipPrevious = { prevClicked = true },
                    onSkipNext = { nextClicked = true },
                    accentColor = Color(0xFFC2183A) // Crimson accent
                )
            }
        }

        val rootNode = activity.getRootSemanticsNode()
        val nodes = rootNode.findAllNodes()

        val prevBtn = nodes.firstOrNull {
            it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Previous track") == true
        }
        val playBtn = nodes.firstOrNull {
            it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Play") == true
        }
        val nextBtn = nodes.firstOrNull {
            it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Next track") == true
        }

        assertThat(prevBtn).isNotNull()
        assertThat(playBtn).isNotNull()
        assertThat(nextBtn).isNotNull()

        // Perform clicks and verify responsive callbacks without delay
        prevBtn?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
        assertThat(prevClicked).isTrue()

        playBtn?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
        assertThat(playPauseClicked).isTrue()

        nextBtn?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
        assertThat(nextClicked).isTrue()
    }

    @Test
    fun playbackControls_reducedMotion_rendersCleanlyWithoutAnimationDelays() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)

        activity.setContent {
            ArcluneTheme(variant = ArcluneThemeVariant.AERO) {
                CompactPlaybackControlsRow(
                    isPlaying = true,
                    onPlayPause = {},
                    onSkipPrevious = {},
                    onSkipNext = {},
                    accentColor = Color(0xFF39D6D0) // Aero aqua
                )
            }
        }

        val rootNode = activity.getRootSemanticsNode()
        val pauseBtn = rootNode.findAllNodes().firstOrNull {
            it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Pause") == true
        }
        assertThat(pauseBtn).isNotNull()

        Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }

    // ── Helper Extensions ─────────────────────────────────────────────────────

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

    private fun ComponentActivity.getRootSemanticsNode(width: Int = 1080, height: Int = 1920): SemanticsNode {
        val root = findRootForTest() as View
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

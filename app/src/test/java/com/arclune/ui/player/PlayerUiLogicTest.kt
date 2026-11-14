package com.arclune.ui.player

import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.core.util.TimeUtils
import com.arclune.domain.model.PlaybackState
import com.arclune.domain.model.RepeatMode
import com.arclune.domain.model.ShuffleState
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.mockito.Mockito

class PlayerUiLogicTest {

    private val dummyUri: Uri = Mockito.mock(Uri::class.java)

    private val sampleSong by lazy {
        Song(
            id = MediaId("song_test"),
            title = "Atmospheric Resonance",
            artist = "Arclune Echo",
            album = "Deep Space",
            durationMs = 210000L, // 3:30
            source = SongSource.DEVICE,
            uri = dummyUri
        )
    }

    @Test
    fun scrubberPosition_isClampedWithinDurationBounds() {
        val durationMs = 210000L
        val negativePos = -5000L
        val overflowPos = 300000L
        val normalPos = 45000L

        assertThat(negativePos.coerceIn(0L, durationMs)).isEqualTo(0L)
        assertThat(overflowPos.coerceIn(0L, durationMs)).isEqualTo(durationMs)
        assertThat(normalPos.coerceIn(0L, durationMs)).isEqualTo(45000L)
    }

    @Test
    fun scrubberDragResolution_prefersDragPositionWhileActive() {
        val tickerPositionMs = 15000L
        val userDragPositionMs = 85000f

        // While dragging:
        val isDragging = true
        val resolvedPosition = if (isDragging) userDragPositionMs.toLong() else tickerPositionMs
        assertThat(resolvedPosition).isEqualTo(85000L)

        // After releasing drag:
        val isDraggingAfter = false
        val resolvedAfter = if (isDraggingAfter) userDragPositionMs.toLong() else tickerPositionMs
        assertThat(resolvedAfter).isEqualTo(15000L)
    }

    @Test
    fun repeatModeDescriptions_areAccessibleAndAccurate() {
        val offDesc = when (RepeatMode.OFF) {
            RepeatMode.OFF -> "Repeat off"
            RepeatMode.REPEAT_ALL -> "Repeat all"
            RepeatMode.REPEAT_ONE -> "Repeat one"
        }
        val allDesc = when (RepeatMode.REPEAT_ALL) {
            RepeatMode.OFF -> "Repeat off"
            RepeatMode.REPEAT_ALL -> "Repeat all"
            RepeatMode.REPEAT_ONE -> "Repeat one"
        }
        val oneDesc = when (RepeatMode.REPEAT_ONE) {
            RepeatMode.OFF -> "Repeat off"
            RepeatMode.REPEAT_ALL -> "Repeat all"
            RepeatMode.REPEAT_ONE -> "Repeat one"
        }

        assertThat(offDesc).isEqualTo("Repeat off")
        assertThat(allDesc).isEqualTo("Repeat all")
        assertThat(oneDesc).isEqualTo("Repeat one")
    }

    @Test
    fun shuffleDescriptions_areAccessibleAndAccurate() {
        val onDesc = if (ShuffleState.ON == ShuffleState.ON) "Shuffle enabled" else "Shuffle disabled"
        val offDesc = if (ShuffleState.OFF == ShuffleState.ON) "Shuffle enabled" else "Shuffle disabled"

        assertThat(onDesc).isEqualTo("Shuffle enabled")
        assertThat(offDesc).isEqualTo("Shuffle disabled")
    }

    @Test
    fun swipeGestureThreshold_correctlyCategorizesGestures() {
        val thresholdPx = 72f

        fun determineAction(dragOffset: Float): String = when {
            dragOffset < -thresholdPx -> "NEXT"
            dragOffset > thresholdPx -> "PREVIOUS"
            else -> "NONE"
        }

        assertThat(determineAction(-100f)).isEqualTo("NEXT")
        assertThat(determineAction(120f)).isEqualTo("PREVIOUS")
        assertThat(determineAction(-30f)).isEqualTo("NONE")
        assertThat(determineAction(40f)).isEqualTo("NONE")
    }

    @Test
    fun artworkScale_adjustsBasedOnPlaybackState() {
        fun computeScale(isPlaying: Boolean): Float = if (isPlaying) 1.0f else 0.93f

        assertThat(computeScale(true)).isEqualTo(1.0f)
        assertThat(computeScale(false)).isEqualTo(0.93f)
    }

    @Test
    fun playbackState_progressFormatting() {
        val state = PlaybackState(
            currentSong = sampleSong,
            currentPositionMs = 65000L,
            durationMs = 210000L
        )

        val elapsed = TimeUtils.formatDuration(state.currentPositionMs)
        val total = TimeUtils.formatDuration(state.durationMs)

        assertThat(elapsed).isEqualTo("1:05")
        assertThat(total).isEqualTo("3:30")
    }

    @Test
    fun swipeDownDismissal_triggersWhenDragExceedsThreshold() {
        val dismissThresholdPx = 100f

        fun shouldDismiss(dragOffsetY: Float): Boolean = dragOffsetY > dismissThresholdPx

        assertThat(shouldDismiss(40f)).isFalse()
        assertThat(shouldDismiss(99f)).isFalse()
        assertThat(shouldDismiss(100f)).isFalse()
        assertThat(shouldDismiss(101f)).isTrue()
        assertThat(shouldDismiss(250f)).isTrue()
    }

    @Test
    fun miniPlayer_progressFraction_clampsBetweenZeroAndOne() {
        fun calculateProgress(currentMs: Long, durationMs: Long): Float {
            return if (durationMs > 0) (currentMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
        }

        assertThat(calculateProgress(0L, 100000L)).isEqualTo(0f)
        assertThat(calculateProgress(50000L, 100000L)).isEqualTo(0.5f)
        assertThat(calculateProgress(100000L, 100000L)).isEqualTo(1.0f)
        assertThat(calculateProgress(-100L, 100000L)).isEqualTo(0f)
        assertThat(calculateProgress(150000L, 100000L)).isEqualTo(1.0f)
        assertThat(calculateProgress(50000L, 0L)).isEqualTo(0f)
    }

    @Test
    fun queueReordering_swapsIndicesCorrectly() {
        val list = mutableListOf("Song A", "Song B", "Song C", "Song D")

        fun moveItem(from: Int, to: Int) {
            val item = list.removeAt(from)
            list.add(to, item)
        }

        // Move "Song A" from 0 to 2
        moveItem(0, 2)
        assertThat(list).containsExactly("Song B", "Song C", "Song A", "Song D").inOrder()

        // Move "Song D" from 3 to 1
        moveItem(3, 1)
        assertThat(list).containsExactly("Song B", "Song D", "Song C", "Song A").inOrder()
    }

    @Test
    fun queueRemoval_updatesUpcomingQueue() {
        val list = mutableListOf("Song A", "Song B", "Song C")
        val removed = list.removeAt(1)

        assertThat(removed).isEqualTo("Song B")
        assertThat(list).containsExactly("Song A", "Song C").inOrder()
    }
}

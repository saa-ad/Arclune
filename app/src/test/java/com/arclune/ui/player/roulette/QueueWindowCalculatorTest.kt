package com.arclune.ui.player.roulette

import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.domain.model.RepeatMode
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class QueueWindowCalculatorTest {

    private val dummyUri: Uri = Mockito.mock(Uri::class.java)

    private fun createSong(id: String, title: String): Song {
        return Song(
            id = MediaId(id),
            title = title,
            artist = "Test Artist",
            album = "Test Album",
            durationMs = 200000L,
            source = SongSource.DEVICE,
            uri = dummyUri
        )
    }

    @Test
    fun computeWindow_emptyQueue_returnsEmptyWindow() {
        val window = QueueWindowCalculator.computeWindow(
            queue = emptyList(),
            currentIndex = 0,
            repeatMode = RepeatMode.OFF
        )

        assertThat(window).isEqualTo(QueueWindow.Empty)
        assertThat(window.hasPrevious).isFalse()
        assertThat(window.hasNext).isFalse()
    }

    @Test
    fun computeWindow_singleTrackQueue_returnsOnlyCurrentTrack() {
        val song1 = createSong("1", "Solo Song")
        val queue = listOf(song1)

        val window = QueueWindowCalculator.computeWindow(
            queue = queue,
            currentIndex = 0,
            repeatMode = RepeatMode.REPEAT_ALL
        )

        assertThat(window.current).isEqualTo(song1)
        assertThat(window.previous).isNull()
        assertThat(window.next).isNull()
        assertThat(window.hasPrevious).isFalse()
        assertThat(window.hasNext).isFalse()
        assertThat(window.currentIndex).isEqualTo(0)
    }

    @Test
    fun computeWindow_startOfQueue_repeatOff_hasNoPrevious() {
        val s1 = createSong("1", "Song 1")
        val s2 = createSong("2", "Song 2")
        val s3 = createSong("3", "Song 3")
        val queue = listOf(s1, s2, s3)

        val window = QueueWindowCalculator.computeWindow(
            queue = queue,
            currentIndex = 0,
            repeatMode = RepeatMode.OFF
        )

        assertThat(window.current).isEqualTo(s1)
        assertThat(window.previous).isNull()
        assertThat(window.next).isEqualTo(s2)
        assertThat(window.hasPrevious).isFalse()
        assertThat(window.hasNext).isTrue()
        assertThat(window.nextIndex).isEqualTo(1)
    }

    @Test
    fun computeWindow_startOfQueue_repeatAll_loopsPreviousToLast() {
        val s1 = createSong("1", "Song 1")
        val s2 = createSong("2", "Song 2")
        val s3 = createSong("3", "Song 3")
        val queue = listOf(s1, s2, s3)

        val window = QueueWindowCalculator.computeWindow(
            queue = queue,
            currentIndex = 0,
            repeatMode = RepeatMode.REPEAT_ALL
        )

        assertThat(window.current).isEqualTo(s1)
        assertThat(window.previous).isEqualTo(s3)
        assertThat(window.next).isEqualTo(s2)
        assertThat(window.hasPrevious).isTrue()
        assertThat(window.hasNext).isTrue()
        assertThat(window.previousIndex).isEqualTo(2)
        assertThat(window.nextIndex).isEqualTo(1)
    }

    @Test
    fun computeWindow_endOfQueue_repeatOff_hasNoNext() {
        val s1 = createSong("1", "Song 1")
        val s2 = createSong("2", "Song 2")
        val s3 = createSong("3", "Song 3")
        val queue = listOf(s1, s2, s3)

        val window = QueueWindowCalculator.computeWindow(
            queue = queue,
            currentIndex = 2,
            repeatMode = RepeatMode.OFF
        )

        assertThat(window.current).isEqualTo(s3)
        assertThat(window.previous).isEqualTo(s2)
        assertThat(window.next).isNull()
        assertThat(window.hasPrevious).isTrue()
        assertThat(window.hasNext).isFalse()
        assertThat(window.previousIndex).isEqualTo(1)
    }

    @Test
    fun computeWindow_endOfQueue_repeatAll_loopsNextToFirst() {
        val s1 = createSong("1", "Song 1")
        val s2 = createSong("2", "Song 2")
        val s3 = createSong("3", "Song 3")
        val queue = listOf(s1, s2, s3)

        val window = QueueWindowCalculator.computeWindow(
            queue = queue,
            currentIndex = 2,
            repeatMode = RepeatMode.REPEAT_ALL
        )

        assertThat(window.current).isEqualTo(s3)
        assertThat(window.previous).isEqualTo(s2)
        assertThat(window.next).isEqualTo(s1)
        assertThat(window.hasPrevious).isTrue()
        assertThat(window.hasNext).isTrue()
        assertThat(window.nextIndex).isEqualTo(0)
    }

    @Test
    fun computeWindow_middleOfQueue_hasBothNeighbours() {
        val s1 = createSong("1", "Song 1")
        val s2 = createSong("2", "Song 2")
        val s3 = createSong("3", "Song 3")
        val queue = listOf(s1, s2, s3)

        val window = QueueWindowCalculator.computeWindow(
            queue = queue,
            currentIndex = 1,
            repeatMode = RepeatMode.OFF
        )

        assertThat(window.current).isEqualTo(s2)
        assertThat(window.previous).isEqualTo(s1)
        assertThat(window.next).isEqualTo(s3)
        assertThat(window.hasPrevious).isTrue()
        assertThat(window.hasNext).isTrue()
        assertThat(window.previousIndex).isEqualTo(0)
        assertThat(window.nextIndex).isEqualTo(2)
    }

    @Test
    fun computeWindow_fiveItemsQueue_computesFullSpatialWindow() {
        val s1 = createSong("1", "Song 1")
        val s2 = createSong("2", "Song 2")
        val s3 = createSong("3", "Song 3")
        val s4 = createSong("4", "Song 4")
        val s5 = createSong("5", "Song 5")
        val queue = listOf(s1, s2, s3, s4, s5)

        val window = QueueWindowCalculator.computeWindow(
            queue = queue,
            currentIndex = 2,
            repeatMode = RepeatMode.OFF
        )

        assertThat(window.farPrevious).isEqualTo(s1)
        assertThat(window.previous).isEqualTo(s2)
        assertThat(window.current).isEqualTo(s3)
        assertThat(window.next).isEqualTo(s4)
        assertThat(window.farNext).isEqualTo(s5)
        assertThat(window.hasFarPrevious).isTrue()
        assertThat(window.hasFarNext).isTrue()
    }

    @Test
    fun computeWindow_startOfFiveItemsQueue_repeatAll_wrapsSpatialWindow() {
        val s1 = createSong("1", "Song 1")
        val s2 = createSong("2", "Song 2")
        val s3 = createSong("3", "Song 3")
        val s4 = createSong("4", "Song 4")
        val s5 = createSong("5", "Song 5")
        val queue = listOf(s1, s2, s3, s4, s5)

        val window = QueueWindowCalculator.computeWindow(
            queue = queue,
            currentIndex = 0,
            repeatMode = RepeatMode.REPEAT_ALL
        )

        assertThat(window.farPrevious).isEqualTo(s4)
        assertThat(window.previous).isEqualTo(s5)
        assertThat(window.current).isEqualTo(s1)
        assertThat(window.next).isEqualTo(s2)
        assertThat(window.farNext).isEqualTo(s3)
    }

    @Test
    fun computeWindow_twoItemsQueue_repeatAll_doesNotDuplicateInFarSlots() {
        val s1 = createSong("1", "Song 1")
        val s2 = createSong("2", "Song 2")
        val queue = listOf(s1, s2)

        val window = QueueWindowCalculator.computeWindow(
            queue = queue,
            currentIndex = 0,
            repeatMode = RepeatMode.REPEAT_ALL
        )

        assertThat(window.current).isEqualTo(s1)
        assertThat(window.previous).isEqualTo(s2)
        assertThat(window.next).isEqualTo(s2)
        // For size 2, far slots should be null to avoid duplicating immediate neighbours
        assertThat(window.farPrevious).isNull()
        assertThat(window.farNext).isNull()
    }
}

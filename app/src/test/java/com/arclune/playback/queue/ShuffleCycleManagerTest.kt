package com.arclune.playback.queue

import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.domain.model.RepeatMode
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.random.Random

class ShuffleCycleManagerTest {

    private val dummyUri: Uri = org.mockito.Mockito.mock(Uri::class.java)

    private fun createSong(id: String, title: String = "Song $id"): Song {
        return Song(
            id = MediaId(id),
            title = title,
            artist = "Artist",
            album = "Album",
            durationMs = 180000L,
            source = SongSource.DEVICE,
            uri = dummyUri
        )
    }

    @Test
    fun everyTrackAppearsExactlyOncePerCycle() {
        val songs = listOf(
            createSong("1"),
            createSong("2"),
            createSong("3"),
            createSong("4"),
            createSong("5")
        )
        val manager = ShuffleCycleManager(Random(42))
        manager.setPlaylist(songs, startIndex = 0, shuffleEnabled = true)

        val cycle = manager.cycleList
        assertThat(cycle).hasSize(5)
        assertThat(cycle.map { it.id.value }.toSet()).containsExactly("1", "2", "3", "4", "5")
        assertThat(manager.currentSong?.id?.value).isEqualTo("1")

        val played = mutableListOf(manager.currentSong!!.id.value)
        repeat(songs.size - 1) {
            val next = manager.next()
            assertThat(next).isNotNull()
            played.add(next!!.id.value)
        }
        assertThat(played).hasSize(5)
        assertThat(played.toSet()).containsExactly("1", "2", "3", "4", "5")
    }

    @Test
    fun continuousPlaybackGeneratesNewCycleWithoutBoundaryRepetition() {
        val songs = listOf(
            createSong("A"),
            createSong("B"),
            createSong("C"),
            createSong("D")
        )
        val manager = ShuffleCycleManager(Random(1337))
        manager.setPlaylist(songs, startIndex = 0, shuffleEnabled = true)

        var lastOfPreviousCycle: String? = null

        repeat(20) {
            val cycleStartSong = manager.currentSong
            assertThat(cycleStartSong).isNotNull()

            if (lastOfPreviousCycle != null) {
                // Boundary repetition prevention
                assertThat(cycleStartSong!!.id.value).isNotEqualTo(lastOfPreviousCycle)
            }

            var current = cycleStartSong
            repeat(songs.size - 1) {
                current = manager.next()
                assertThat(current).isNotNull()
            }
            lastOfPreviousCycle = current!!.id.value

            // Advancing once more rolls into new cycle
            manager.next()
        }
    }

    @Test
    fun singleTrackPlaylistNeverEntersInfiniteLoop() {
        val songs = listOf(createSong("solo"))
        val manager = ShuffleCycleManager()
        manager.setPlaylist(songs, startIndex = 0, shuffleEnabled = true)

        assertThat(manager.currentSong?.id?.value).isEqualTo("solo")
        val next1 = manager.next()
        assertThat(next1?.id?.value).isEqualTo("solo")
        val next2 = manager.next()
        assertThat(next2?.id?.value).isEqualTo("solo")
    }

    @Test
    fun twoTrackPlaylistAlternatesAcrossCycleBoundary() {
        val songs = listOf(createSong("t1"), createSong("t2"))
        val manager = ShuffleCycleManager(Random(99))
        manager.setPlaylist(songs, startIndex = 0, shuffleEnabled = true)

        val first = manager.currentSong!!.id.value
        val second = manager.next()!!.id.value
        assertThat(setOf(first, second)).containsExactly("t1", "t2")

        // Next rolls over into new cycle; first of new cycle MUST NOT be 'second'
        val third = manager.next()!!.id.value
        assertThat(third).isEqualTo(first)
        val fourth = manager.next()!!.id.value
        assertThat(fourth).isEqualTo(second)
    }

    @Test
    fun emptyPlaylistSafe() {
        val manager = ShuffleCycleManager()
        manager.setPlaylist(emptyList(), shuffleEnabled = true)

        assertThat(manager.next()).isNull()
        assertThat(manager.previous()).isNull()
        assertThat(manager.currentSong).isNull()
        assertThat(manager.size).isEqualTo(0)
    }

    @Test
    fun enableAndDisableShufflePreservesState() {
        val songs = listOf(
            createSong("1"),
            createSong("2"),
            createSong("3"),
            createSong("4")
        )
        val manager = ShuffleCycleManager(Random(77))
        manager.setPlaylist(songs, startIndex = 2, shuffleEnabled = false)

        assertThat(manager.currentSong?.id?.value).isEqualTo("3")
        assertThat(manager.isEnabled).isFalse()

        // Enable shuffle
        manager.enableShuffle()
        assertThat(manager.isEnabled).isTrue()
        // Current song preserved
        assertThat(manager.currentSong?.id?.value).isEqualTo("3")

        // Disable shuffle
        manager.disableShuffle()
        assertThat(manager.isEnabled).isFalse()
        // Current song preserved
        assertThat(manager.currentSong?.id?.value).isEqualTo("3")
        assertThat(manager.currentIndex).isEqualTo(2)
    }

    @Test
    fun dynamicAddAndRemoveDuringCycle() {
        val songs = listOf(
            createSong("1"),
            createSong("2"),
            createSong("3")
        )
        val manager = ShuffleCycleManager(Random(101))
        manager.setPlaylist(songs, startIndex = 0, shuffleEnabled = true)

        assertThat(manager.size).isEqualTo(3)
        val newSong = createSong("4")
        manager.addSong(newSong)
        assertThat(manager.size).isEqualTo(4)
        assertThat(manager.originalList.map { it.id.value }).contains("4")
        assertThat(manager.cycleList.map { it.id.value }).contains("4")

        // Remove song at index 3
        manager.removeAt(3)
        assertThat(manager.size).isEqualTo(3)
    }
}

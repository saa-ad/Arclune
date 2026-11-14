package com.arclune.playback.queue

import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.domain.model.RepeatMode
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito

class QueueManagerTest {

    private lateinit var queueManager: QueueManager
    private val dummyUri: Uri = Mockito.mock(Uri::class.java)

    private fun createSong(id: String, title: String): Song {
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

    @Before
    fun setUp() {
        queueManager = QueueManager()
    }

    @Test
    fun setQueue_initializesQueueAndCurrentSong() {
        val songs = listOf(
            createSong("1", "Song 1"),
            createSong("2", "Song 2"),
            createSong("3", "Song 3")
        )

        queueManager.setQueue(songs, startIndex = 1)

        assertThat(queueManager.size).isEqualTo(3)
        assertThat(queueManager.currentSong?.title).isEqualTo("Song 2")
    }

    @Test
    fun getNextSong_withRepeatOff_returnsNextOrNullAtEnd() {
        val songs = listOf(
            createSong("1", "Song 1"),
            createSong("2", "Song 2")
        )
        queueManager.setQueue(songs, startIndex = 0)

        val next = queueManager.getNextSong(RepeatMode.OFF)
        assertThat(next?.title).isEqualTo("Song 2")

        queueManager.setCurrentIndex(1)
        val endNext = queueManager.getNextSong(RepeatMode.OFF)
        assertThat(endNext).isNull()
    }

    @Test
    fun getNextSong_withRepeatAll_wrapsToBeginningAtEnd() {
        val songs = listOf(
            createSong("1", "Song 1"),
            createSong("2", "Song 2")
        )
        queueManager.setQueue(songs, startIndex = 1)

        val next = queueManager.getNextSong(RepeatMode.REPEAT_ALL)
        assertThat(next?.title).isEqualTo("Song 1")
    }

    @Test
    fun getNextSong_withRepeatOne_returnsCurrentSong() {
        val songs = listOf(
            createSong("1", "Song 1"),
            createSong("2", "Song 2")
        )
        queueManager.setQueue(songs, startIndex = 0)

        val next = queueManager.getNextSong(RepeatMode.REPEAT_ONE)
        assertThat(next?.title).isEqualTo("Song 1")
    }

    @Test
    fun getPreviousSong_whenPositionGreaterThan3Seconds_replaysCurrentSong() {
        val songs = listOf(
            createSong("1", "Song 1"),
            createSong("2", "Song 2")
        )
        queueManager.setQueue(songs, startIndex = 1)

        val prev = queueManager.getPreviousSong(currentPositionMs = 5000L, RepeatMode.OFF)
        assertThat(prev?.title).isEqualTo("Song 2")
    }

    @Test
    fun getPreviousSong_whenPositionLessThan3Seconds_movesToPreviousSong() {
        val songs = listOf(
            createSong("1", "Song 1"),
            createSong("2", "Song 2")
        )
        queueManager.setQueue(songs, startIndex = 1)

        val prev = queueManager.getPreviousSong(currentPositionMs = 1000L, RepeatMode.OFF)
        assertThat(prev?.title).isEqualTo("Song 1")
    }

    @Test
    fun getPreviousSong_atStartWithRepeatAll_wrapsToLastSong() {
        val songs = listOf(
            createSong("1", "Song 1"),
            createSong("2", "Song 2")
        )
        queueManager.setQueue(songs, startIndex = 0)

        val prev = queueManager.getPreviousSong(currentPositionMs = 1000L, RepeatMode.REPEAT_ALL)
        assertThat(prev?.title).isEqualTo("Song 2")
    }

    @Test
    fun findSongIndexById_and_getSongByMediaId_workCorrectly() {
        val songs = listOf(
            createSong("alpha", "Song Alpha"),
            createSong("beta", "Song Beta")
        )
        queueManager.setQueue(songs, startIndex = 0)

        assertThat(queueManager.findSongIndexById("beta")).isEqualTo(1)
        assertThat(queueManager.findSongIndexById("gamma")).isEqualTo(-1)
        assertThat(queueManager.getSongByMediaId("alpha")?.title).isEqualTo("Song Alpha")
    }

    @Test
    fun removeAt_removesTrackAndUpdatesQueueFlow() {
        val songs = listOf(
            createSong("1", "Song 1"),
            createSong("2", "Song 2"),
            createSong("3", "Song 3")
        )
        queueManager.setQueue(songs, startIndex = 1)
        assertThat(queueManager.queueFlow.value).hasSize(3)

        val removed = queueManager.removeAt(0)
        assertThat(removed?.id?.value).isEqualTo("1")
        assertThat(queueManager.size).isEqualTo(2)
        assertThat(queueManager.queueFlow.value).hasSize(2)
        assertThat(queueManager.currentSong?.id?.value).isEqualTo("2")
    }

    @Test
    fun move_reordersTracksAndUpdatesQueueFlow() {
        val songs = listOf(
            createSong("1", "Song 1"),
            createSong("2", "Song 2"),
            createSong("3", "Song 3")
        )
        queueManager.setQueue(songs, startIndex = 0)

        val success = queueManager.move(0, 2)
        assertThat(success).isTrue()
        assertThat(queueManager.queueFlow.value.map { it.id.value }).containsExactly("2", "3", "1").inOrder()
        assertThat(queueManager.currentSong?.id?.value).isEqualTo("1")
    }
}

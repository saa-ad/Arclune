package com.arclune.playback.preload

import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.playback.SongResolver
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

@OptIn(ExperimentalCoroutinesApi::class)
class PreloadManagerTest {

    private val testDispatcher = StandardTestDispatcher()
    private val testScope = TestScope(testDispatcher)
    private val songResolver = mock(SongResolver::class.java)
    private val dummyUri: Uri = mock(Uri::class.java)
    private val resolvedUri: Uri = mock(Uri::class.java)

    private lateinit var preloadManager: PreloadManager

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

    @Before
    fun setUp() {
        preloadManager = PreloadManager(songResolver, testDispatcher)
    }

    @Test
    fun schedulePreloadResolvesNextThreeTracks() = testScope.runTest {
        val songs = listOf(
            createSong("1"),
            createSong("2"),
            createSong("3"),
            createSong("4"),
            createSong("5")
        )

        val resolved2 = songs[1].copy(uri = resolvedUri)
        val resolved3 = songs[2].copy(uri = resolvedUri)
        val resolved4 = songs[3].copy(uri = resolvedUri)

        `when`(songResolver.resolve(songs[1])).thenReturn(resolved2)
        `when`(songResolver.resolve(songs[2])).thenReturn(resolved3)
        `when`(songResolver.resolve(songs[3])).thenReturn(resolved4)

        preloadManager.schedulePreload(songs, currentIndex = 0)
        advanceUntilIdle()

        // Songs 2, 3, 4 should be preloaded
        assertThat(preloadManager.getResolved(songs[1]).uri).isEqualTo(resolvedUri)
        assertThat(preloadManager.getResolved(songs[2]).uri).isEqualTo(resolvedUri)
        assertThat(preloadManager.getResolved(songs[3]).uri).isEqualTo(resolvedUri)

        // Song 5 should not be preloaded (bounded to 3 tracks)
        assertThat(preloadManager.getResolved(songs[4]).uri).isEqualTo(dummyUri)
    }

    @Test
    fun boundedMemoryRetainsOnlyCurrentAndUpcomingTracks() = testScope.runTest {
        val songs = (1..6).map { createSong("$it") }
        for (song in songs) {
            `when`(songResolver.resolve(song)).thenReturn(song.copy(uri = resolvedUri))
        }

        // At index 0: preloads 2, 3, 4
        preloadManager.schedulePreload(songs, currentIndex = 0)
        advanceUntilIdle()

        assertThat(preloadManager.getResolved(songs[1]).uri).isEqualTo(resolvedUri)

        // Advance to index 2 (current = 3): preloads 4, 5, 6; prunes 2
        preloadManager.schedulePreload(songs, currentIndex = 2)
        advanceUntilIdle()

        assertThat(preloadManager.getResolved(songs[3]).uri).isEqualTo(resolvedUri)
        assertThat(preloadManager.getResolved(songs[4]).uri).isEqualTo(resolvedUri)
        assertThat(preloadManager.getResolved(songs[5]).uri).isEqualTo(resolvedUri)
        // Song 2 should have been pruned
        assertThat(preloadManager.getResolved(songs[1]).uri).isEqualTo(dummyUri)
    }

    @Test
    fun invalidateClearsAllCachedPreloads() = testScope.runTest {
        val songs = listOf(createSong("1"), createSong("2"))
        val resolved2 = songs[1].copy(uri = resolvedUri)
        `when`(songResolver.resolve(songs[1])).thenReturn(resolved2)

        preloadManager.schedulePreload(songs, currentIndex = 0)
        advanceUntilIdle()

        assertThat(preloadManager.getResolved(songs[1]).uri).isEqualTo(resolvedUri)

        preloadManager.invalidate()

        assertThat(preloadManager.getResolved(songs[1]).uri).isEqualTo(dummyUri)
    }

    @Test
    fun prioritizesNextTrackBeforeSubsequentTracks() = testScope.runTest {
        val songs = listOf(
            createSong("1"),
            createSong("2"),
            createSong("3"),
            createSong("4")
        )

        val resolutionOrder = mutableListOf<String>()
        `when`(songResolver.resolve(songs[1])).thenAnswer {
            resolutionOrder.add("2")
            songs[1].copy(uri = resolvedUri)
        }
        `when`(songResolver.resolve(songs[2])).thenAnswer {
            resolutionOrder.add("3")
            songs[2].copy(uri = resolvedUri)
        }
        `when`(songResolver.resolve(songs[3])).thenAnswer {
            resolutionOrder.add("4")
            songs[3].copy(uri = resolvedUri)
        }

        preloadManager.schedulePreload(songs, currentIndex = 0)
        advanceUntilIdle()

        // Track N+1 ("2") MUST be resolved first due to prioritization
        assertThat(resolutionOrder.first()).isEqualTo("2")
        assertThat(resolutionOrder).containsExactly("2", "3", "4")
    }
}

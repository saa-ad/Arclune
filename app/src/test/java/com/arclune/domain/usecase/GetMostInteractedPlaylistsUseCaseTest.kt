package com.arclune.domain.usecase

import com.arclune.data.db.HistoryDao
import com.arclune.data.db.HistoryEntity
import com.arclune.data.db.PlaylistDao
import com.arclune.data.db.PlaylistSongDao
import com.arclune.data.db.PlaylistSongEntity
import com.arclune.data.db.PlaylistWithCount
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.mockito.Mockito
import org.mockito.kotlin.any
import org.mockito.kotlin.whenever

/**
 * Most-interacted ranking derives from local playback history joined against
 * playlist membership: at most 3, ordered by play frequency, empty when no
 * real interaction exists. No analytics, no network, no schema change.
 */
class GetMostInteractedPlaylistsUseCaseTest {

    private fun row(id: Long, name: String, count: Int) = PlaylistWithCount(
        id = id,
        name = name,
        coverPath = null,
        createdAt = id * 1000L,
        updatedAt = id * 1000L,
        songCount = count
    )

    private fun member(playlistId: Long, songId: String, position: Int = 0) =
        PlaylistSongEntity(playlistId = playlistId, songId = songId, position = position)

    private fun play(songId: String, at: Long) =
        HistoryEntity(songId = songId, playedAt = at)

    private suspend fun useCase(
        playlists: List<PlaylistWithCount>,
        memberships: List<PlaylistSongEntity>,
        history: List<HistoryEntity>
    ): GetMostInteractedPlaylistsUseCase {
        val playlistDao = Mockito.mock(PlaylistDao::class.java)
        whenever(playlistDao.observePlaylistsWithCounts()).thenReturn(flowOf(playlists))
        val playlistSongDao = Mockito.mock(PlaylistSongDao::class.java)
        whenever(playlistSongDao.observeAll()).thenReturn(flowOf(memberships))
        val historyDao = Mockito.mock(HistoryDao::class.java)
        whenever(historyDao.observeRecentSongIds(any())).thenReturn(flowOf(history.map { it.songId }.distinct()))
        whenever(historyDao.getRecent(any())).thenReturn(history)
        return GetMostInteractedPlaylistsUseCase(playlistDao, playlistSongDao, historyDao)
    }

    @Test
    fun ranksByPlayFrequency_returnsAtMostThree() = runTest {
        val playlists = (1L..5L).map { row(it, "Mix $it", 2) }
        val memberships = (1L..5L).flatMap { id ->
            listOf(member(id, "song-$id-a"), member(id, "song-$id-b"))
        }
        // Play counts: 1->10, 2->7, 3->5, 4->3, 5->1 (mixed downloaded/streamed ids).
        val history = buildList {
            repeat(6) { add(play("song-1-a", it.toLong())) }
            repeat(4) { add(play("song-1-b", 100L + it)) }
            repeat(7) { add(play("song-2-a", 200L + it)) }
            repeat(5) { add(play("song-3-a", 300L + it)) }
            repeat(3) { add(play("song-4-a", 400L + it)) }
            add(play("song-5-a", 500L))
            add(play("stale-gone", 600L)) // history for non-member: ignored
        }

        val result = useCase(playlists, memberships, history)().first()

        assertThat(result.map { it.playlist.id }).containsExactly(1L, 2L, 3L).inOrder()
        assertThat(result.map { it.playCount }).containsExactly(10, 7, 5).inOrder()
    }

    @Test
    fun noHistory_returnsEmpty_noFakeContent() = runTest {
        val result = useCase(
            listOf(row(1L, "Mix", 2)),
            listOf(member(1L, "song-a")),
            emptyList()
        )().first()

        assertThat(result).isEmpty()
    }

    @Test
    fun historyOutsidePlaylists_returnsEmpty() = runTest {
        val result = useCase(
            listOf(row(1L, "Mix", 1)),
            listOf(member(1L, "song-a")),
            listOf(play("other-song", 1L))
        )().first()

        assertThat(result).isEmpty()
    }

    @Test
    fun noPlaylists_returnsEmpty() = runTest {
        val result = useCase(emptyList(), emptyList(), listOf(play("song-a", 1L)))().first()

        assertThat(result).isEmpty()
    }

    @Test
    fun singlePlaylist_reportsExactCount() = runTest {
        val result = useCase(
            listOf(row(9L, "Solo", 1)),
            listOf(member(9L, "download_3")),
            listOf(play("download_3", 1L), play("download_3", 2L))
        )().first()

        assertThat(result.map { it.playlist.id }).containsExactly(9L)
        assertThat(result.single().playCount).isEqualTo(2)
    }
}

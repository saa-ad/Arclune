package com.arclune.ui.playlists

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import com.arclune.core.model.MediaId
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.recommendation.PlaylistRecommendationEngine
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.usecase.AddSongToPlaylistUseCase
import com.arclune.domain.usecase.GetPlaylistSongsUseCase
import com.arclune.domain.usecase.GetSongsUseCase
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.domain.usecase.RemoveSongFromPlaylistUseCase
import com.arclune.domain.usecase.SetPlaylistCoverUseCase
import com.arclune.playback.PlaybackController
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

/**
 * Locks PlaylistDetail controls after the action-area restructuring:
 * Play All / Shuffle keep the previous queue behavior over the full hydrated
 * list (downloaded + streamed-only), and add/remove still delegate to the
 * repository. UI layout changed; behavior did not.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlaylistDetailControlsTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var viewModel: PlaylistDetailViewModel
    private lateinit var musicRepository: MusicRepository
    private lateinit var playbackController: PlaybackController

    private val downloadedSong = Song(
        id = MediaId("download_1"),
        title = "Local Song",
        artist = "Local Artist",
        album = "Local Album",
        durationMs = 190_000L,
        source = SongSource.ARCLUNE_DOWNLOAD,
        uri = Mockito.mock(Uri::class.java)
    )
    private val streamedSong = Song(
        id = MediaId("saved_2"),
        title = "Streamed Song",
        artist = "Stream Artist",
        album = "Stream Album",
        durationMs = 200_000L,
        source = SongSource.ARCLUNE_DOWNLOAD,
        uri = Mockito.mock(Uri::class.java),
        providerId = "testprovider",
        providerTrackId = "stream1"
    )
    private val mixed = listOf(downloadedSong, streamedSong)

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        musicRepository = Mockito.mock(MusicRepository::class.java)
        playbackController = Mockito.mock(PlaybackController::class.java)
        whenever(musicRepository.getPlaylists()).thenReturn(
            flowOf(listOf(Playlist(id = 7L, name = "Mix", songCount = 2)))
        )
        whenever(musicRepository.getSongs()).thenReturn(flowOf(mixed))
        whenever(musicRepository.getPlaylistSongs(7L)).thenReturn(MutableStateFlow(mixed))

        viewModel = PlaylistDetailViewModel(
            SavedStateHandle(mapOf("playlistId" to 7L)),
            GetPlaylistSongsUseCase(musicRepository),
            AddSongToPlaylistUseCase(musicRepository),
            RemoveSongFromPlaylistUseCase(musicRepository),
            PlaySongUseCase(playbackController),
            GetSongsUseCase(musicRepository),
            Mockito.mock(SetPlaylistCoverUseCase::class.java),
            playbackController,
            musicRepository,
            PlaylistRecommendationEngine()
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun playAll_playsFirstSongWithFullMixedQueue() = runTest(testDispatcher) {
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.songs).containsExactlyElementsIn(mixed).inOrder()

        viewModel.playAll()
        advanceUntilIdle()

        val captor = argumentCaptor<List<Song>>()
        val contextCaptor = argumentCaptor<com.arclune.domain.model.PlaybackContext>()
        verify(playbackController).playQueue(captor.capture(), eq(0), contextCaptor.capture())
        assertThat(captor.firstValue).containsExactlyElementsIn(mixed).inOrder()
        assertThat(contextCaptor.firstValue.playlistId).isEqualTo(7L)
        assertThat(contextCaptor.firstValue.type).isEqualTo(com.arclune.domain.model.PlaybackContextType.PLAYLIST)
    }

    @Test
    fun shufflePlay_enablesShuffleAndPlaysFullMixedQueue() = runTest(testDispatcher) {
        advanceUntilIdle()

        viewModel.shufflePlay()
        advanceUntilIdle()

        val captor = argumentCaptor<List<Song>>()
        val contextCaptor = argumentCaptor<com.arclune.domain.model.PlaybackContext>()
        verify(playbackController).playQueueShuffled(captor.capture(), any(), contextCaptor.capture())
        assertThat(captor.firstValue).containsExactlyElementsIn(mixed)
        assertThat(contextCaptor.firstValue.playlistId).isEqualTo(7L)
        assertThat(contextCaptor.firstValue.type).isEqualTo(com.arclune.domain.model.PlaybackContextType.PLAYLIST)
    }

    @Test
    fun addAndRemove_delegateToRepository() = runTest(testDispatcher) {
        advanceUntilIdle()

        viewModel.addSong(MediaId("saved_9"))
        advanceUntilIdle()
        verify(musicRepository).addSongToPlaylist(7L, MediaId("saved_9"))

        viewModel.removeSong(streamedSong.id)
        advanceUntilIdle()
        verify(musicRepository).removeSongFromPlaylist(7L, streamedSong.id)
    }
}

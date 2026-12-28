package com.arclune.ui.playlists

import androidx.lifecycle.SavedStateHandle
import com.arclune.core.model.MediaId
import com.arclune.data.sources.SavedProviderTrackDataSource
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.SongSource
import com.arclune.domain.provider.ProviderTrack
import com.arclune.domain.recommendation.PlaylistRecommendationEngine
import com.arclune.domain.recommendation.PlaylistRecommendationCandidateSource
import com.arclune.domain.recommendation.RecommendationCandidateBatch
import com.arclune.domain.recommendation.RecommendationCandidateRequest
import com.arclune.domain.recommendation.RecommendationTestData
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.usecase.AddProviderTrackToPlaylistUseCase
import com.arclune.domain.usecase.AddSongToPlaylistUseCase
import com.arclune.domain.usecase.GetPlaylistRecommendationCandidatesUseCase
import com.arclune.domain.usecase.GetPlaylistSongsUseCase
import com.arclune.domain.usecase.GetSongsUseCase
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.domain.usecase.RemoveSongFromPlaylistUseCase
import com.arclune.domain.usecase.SetPlaylistCoverUseCase
import com.arclune.domain.usecase.ToggleFavoriteUseCase
import com.arclune.playback.PlaybackController
import com.arclune.ui.downloads.SongDownloadHelper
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
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
class PlaylistRecommendationRemoteIntegrationTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    private val seedSong = RecommendationTestData.song(
        id = "seed_1",
        title = "Photograph",
        artist = "Ed Sheeran",
        album = "X",
        durationMs = 250_000L,
        genres = listOf("pop"),
        year = 2014
    )

    private val remoteSong = RecommendationTestData.song(
        id = "online:jiosaavn:remote-1",
        title = "Perfect",
        artist = "Ed Sheeran",
        album = "Divide",
        durationMs = 233_000L,
        genres = listOf("pop"),
        year = 2017,
        providerId = "jiosaavn",
        providerTrackId = "remote-1",
        source = SongSource.ARCLUNE_DOWNLOAD
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun remoteCandidatesAreMergedIntoPlaylistRecommendations_andSavedOnAdd() = runTest(testDispatcher) {
        val musicRepository = Mockito.mock(MusicRepository::class.java)
        val savedTrackDataSource = Mockito.mock(SavedProviderTrackDataSource::class.java)
        val playbackController = Mockito.mock(PlaybackController::class.java)

        whenever(musicRepository.getPlaylists()).thenReturn(
            flowOf(listOf(Playlist(id = 1L, name = "Road Trip", songCount = 1)))
        )
        whenever(musicRepository.getSongs()).thenReturn(flowOf(listOf(seedSong)))
        whenever(musicRepository.getPlaylistSongs(1L)).thenReturn(MutableStateFlow(listOf(seedSong)))
        var savedTrack: ProviderTrack? = null
        whenever(savedTrackDataSource.saveTrack(any())).thenAnswer { invocation ->
            savedTrack = invocation.getArgument(0)
            501L
        }

        val candidateSource = object : PlaylistRecommendationCandidateSource {
            override suspend fun retrieveCandidates(
                request: RecommendationCandidateRequest
            ): RecommendationCandidateBatch = RecommendationCandidateBatch(
                songs = listOf(remoteSong),
                queries = listOf("ed sheeran", "pop")
            )
        }
        val candidatesUseCase = GetPlaylistRecommendationCandidatesUseCase(candidateSource)
        val addProviderTrackToPlaylistUseCase = AddProviderTrackToPlaylistUseCase(
            savedTrackDataSource = savedTrackDataSource,
            musicRepository = musicRepository
        )

        val viewModel = PlaylistDetailViewModel(
            savedStateHandle = SavedStateHandle(mapOf("playlistId" to 1L)),
            getPlaylistSongsUseCase = GetPlaylistSongsUseCase(musicRepository),
            addSongToPlaylistUseCase = AddSongToPlaylistUseCase(musicRepository),
            removeSongFromPlaylistUseCase = RemoveSongFromPlaylistUseCase(musicRepository),
            playSongUseCase = PlaySongUseCase(playbackController),
            getSongsUseCase = GetSongsUseCase(musicRepository),
            setPlaylistCoverUseCase = Mockito.mock(SetPlaylistCoverUseCase::class.java),
            playbackController = playbackController,
            musicRepository = musicRepository,
            recommendationEngine = PlaylistRecommendationEngine(),
            toggleFavoriteUseCase = ToggleFavoriteUseCase(musicRepository),
            songDownloadHelper = Mockito.mock(SongDownloadHelper::class.java),
            getRecommendationCandidatesUseCase = candidatesUseCase,
            addProviderTrackToPlaylistUseCase = addProviderTrackToPlaylistUseCase
        )
        advanceUntilIdle()

        val recommendations = viewModel.uiState.value.recommendations
        assertThat(recommendations).hasSize(1)
        val recommended = recommendations.first()
        assertThat(recommended.song.id).isEqualTo(MediaId("online:jiosaavn:remote-1"))
        assertThat(recommended.song.providerId).isEqualTo("jiosaavn")
        assertThat(recommended.song.providerTrackId).isEqualTo("remote-1")
        assertThat(recommended.reason).contains("same artist")
        assertThat(viewModel.uiState.value.isRecommendationsLoading).isFalse()

        viewModel.addRecommendedSong(recommended.song)
        advanceUntilIdle()

        verify(savedTrackDataSource).saveTrack(any())
        assertThat(savedTrack).isNotNull()
        assertThat(savedTrack!!.providerId).isEqualTo("jiosaavn")
        assertThat(savedTrack!!.providerTrackId).isEqualTo("remote-1")
        assertThat(savedTrack!!.title).isEqualTo("Perfect")
        assertThat(savedTrack!!.artist).isEqualTo("Ed Sheeran")
        verify(musicRepository).addSongToPlaylist(1L, MediaId("saved_501"))
    }
}

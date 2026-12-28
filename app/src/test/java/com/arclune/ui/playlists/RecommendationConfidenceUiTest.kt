package com.arclune.ui.playlists

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import com.arclune.core.model.MediaId
import com.arclune.data.sources.SavedProviderTrackDataSource
import com.arclune.domain.model.LyricsState
import com.arclune.domain.model.PlaybackState
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.recommendation.PlaylistRecommendationEngine
import com.arclune.domain.recommendation.RecommendationConfidence
import com.arclune.domain.recommendation.ScoredRecommendation
import com.arclune.domain.repository.LyricsRepository
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.repository.SettingsRepository
import com.arclune.domain.usecase.AddSongToPlaylistUseCase
import com.arclune.domain.usecase.GetLyricsUseCase
import com.arclune.domain.usecase.GetPlaylistSongsUseCase
import com.arclune.domain.usecase.GetSongsUseCase
import com.arclune.domain.usecase.ObserveIsFavoriteUseCase
import com.arclune.domain.usecase.PersistStreamedSongUseCase
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.domain.usecase.RemoveSongFromPlaylistUseCase
import com.arclune.domain.usecase.SetPlaylistCoverUseCase
import com.arclune.domain.usecase.ToggleFavoriteUseCase
import com.arclune.domain.visualizer.VisualizerController
import com.arclune.domain.visualizer.VisualizerState
import com.arclune.playback.PlaybackController
import com.arclune.playback.queue.QueueManager
import com.arclune.ui.downloads.SongDownloadHelper
import com.arclune.ui.player.MainPlayerViewModel
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
class RecommendationConfidenceUiTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val dummyUri: Uri = Mockito.mock(Uri::class.java)

    private val seedSong = Song(
        id = MediaId("seed_1"),
        title = "Photograph",
        artist = "Ed Sheeran",
        album = "X",
        durationMs = 250_000L,
        source = SongSource.DEVICE,
        uri = dummyUri
    )

    private val highMatchSong = Song(
        id = MediaId("cand_high"),
        title = "Thinking Out Loud",
        artist = "Ed Sheeran",
        album = "X",
        durationMs = 260_000L,
        source = SongSource.DEVICE,
        uri = dummyUri
    )

    private val mediumMatchSong = Song(
        id = MediaId("cand_med"),
        title = "Shape of You",
        artist = "Ed Sheeran",
        album = "Divide",
        durationMs = 240_000L,
        source = SongSource.DEVICE,
        uri = dummyUri
    )

    private val lowMatchSong = Song(
        id = MediaId("cand_low"),
        title = "Blinding Lights",
        artist = "The Weeknd",
        album = "After Hours",
        durationMs = 110_000L,
        source = SongSource.DEVICE,
        uri = dummyUri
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
    fun recommendationConfidenceThresholds_matchSpecification() {
        assertThat(ScoredRecommendation.fromScore(seedSong, 0.50f).confidence)
            .isEqualTo(RecommendationConfidence.HIGH)
        assertThat(ScoredRecommendation.fromScore(seedSong, 0.25f).confidence)
            .isEqualTo(RecommendationConfidence.MEDIUM)
        assertThat(ScoredRecommendation.fromScore(seedSong, 0.24f).confidence)
            .isEqualTo(RecommendationConfidence.LOW)
    }

    @Test
    fun playlistDetailViewModel_preservesConfidenceAndReason_andKeepsPlaybackIntact() = runTest(testDispatcher) {
        val musicRepository = Mockito.mock(MusicRepository::class.java)
        val playbackController = Mockito.mock(PlaybackController::class.java)
        val library = listOf(seedSong, highMatchSong, mediumMatchSong, lowMatchSong)

        whenever(musicRepository.getPlaylists()).thenReturn(
            flowOf(listOf(Playlist(id = 1L, name = "Favorites Mix", songCount = 1)))
        )
        whenever(musicRepository.getSongs()).thenReturn(flowOf(library))
        whenever(musicRepository.getPlaylistSongs(1L)).thenReturn(MutableStateFlow(listOf(seedSong)))

        val viewModel = PlaylistDetailViewModel(
            SavedStateHandle(mapOf("playlistId" to 1L)),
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
        advanceUntilIdle()

        val recs = viewModel.uiState.value.recommendations
        assertThat(recs.map { it.song.id.value })
            .containsExactly("cand_high", "cand_med", "cand_low")
            .inOrder()

        val topRec = recs.first()
        assertThat(topRec.confidence).isEqualTo(RecommendationConfidence.HIGH)
        assertThat(topRec.reason).contains("same artist")
        assertThat(topRec.reason).contains("same album")

        // Existing playback & add behavior remains intact
        viewModel.playSong(topRec.song)
        verify(playbackController).play(topRec.song)

        viewModel.addRecommendedSong(topRec.song)
        advanceUntilIdle()
        verify(musicRepository).addSongToPlaylist(1L, topRec.song.id)
    }

    @Test
    fun mainPlayerViewModel_preservesScoredRecommendationsForSimilarSongs() = runTest(testDispatcher) {
        val musicRepository = Mockito.mock(MusicRepository::class.java)
        whenever(musicRepository.getSongs()).thenReturn(
            flowOf(listOf(seedSong, highMatchSong, lowMatchSong))
        )
        whenever(musicRepository.observeIsFavorite(org.mockito.kotlin.any())).thenReturn(flowOf(false))

        val playbackController = Mockito.mock(PlaybackController::class.java)
        whenever(playbackController.playbackState).thenReturn(
            MutableStateFlow(PlaybackState(currentSong = seedSong, isPlaying = true))
        )
        whenever(playbackController.queueFlow).thenReturn(MutableStateFlow(emptyList()))

        val visualizerController = object : VisualizerController {
            override val visualizerState = MutableStateFlow(VisualizerState())
            override fun attach(sessionId: Int) {}
            override fun setPlaying(isPlaying: Boolean) {}
            override fun release() {}
        }
        val lyricsRepo = object : LyricsRepository {
            override val lyricsState = MutableStateFlow<LyricsState>(LyricsState.Unavailable)
            override val lyricsOptions = flowOf(emptyList<com.arclune.domain.model.LyricsSourceOption>())
            override val activeLyricsProviderId = flowOf<String?>(null)
            override suspend fun getLyrics(song: Song) = emptyList<com.arclune.domain.model.LyricsLine>()
            override suspend fun getLyricsOffsetMs(songId: String) = 0L
            override suspend fun setLyricsOffsetMs(songId: String, offsetMs: Long) {}
        }
        val settingsRepo = object : SettingsRepository {
            override val isDarkTheme = MutableStateFlow(true)
            override val visualizerModeIndex = MutableStateFlow(0)
            override val visualizerSensitivity = MutableStateFlow(1.0f)
            override suspend fun setDarkTheme(isDark: Boolean) {}
            override suspend fun setVisualizerModeIndex(index: Int) {}
            override suspend fun setVisualizerSensitivity(sensitivity: Float) {}
        }

        val songDownloadHelper = Mockito.mock(SongDownloadHelper::class.java)
        whenever(songDownloadHelper.observeDownloads()).thenReturn(flowOf(emptyList()))

        val viewModel = MainPlayerViewModel(
            playbackController = playbackController,
            queueManager = QueueManager(),
            getLyricsUseCase = GetLyricsUseCase(lyricsRepo),
            visualizerController = visualizerController,
            persistStreamedSongUseCase = PersistStreamedSongUseCase(
                Mockito.mock(SavedProviderTrackDataSource::class.java),
                musicRepository
            ),
            toggleFavoriteUseCase = ToggleFavoriteUseCase(musicRepository),
            observeIsFavoriteUseCase = ObserveIsFavoriteUseCase(musicRepository),
            settingsRepository = settingsRepo,
            songDownloadHelper = songDownloadHelper,
            lyricsRepository = lyricsRepo,
            musicRepository = musicRepository,
            recommendationEngine = PlaylistRecommendationEngine()
        )

        val job = backgroundScope.launch(testDispatcher) {
            viewModel.similarSongs.collect()
        }
        advanceUntilIdle()

        val similar = viewModel.similarSongs.value
        assertThat(similar).hasSize(2)
        assertThat(similar.first().song.id).isEqualTo(highMatchSong.id)
        assertThat(similar.first().confidence).isEqualTo(RecommendationConfidence.HIGH)
        assertThat(similar.first().reason).contains("same artist")

        job.cancel()
    }
}

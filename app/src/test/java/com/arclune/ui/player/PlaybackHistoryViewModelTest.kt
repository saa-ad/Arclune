package com.arclune.ui.player

import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.domain.model.PlaybackState
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.repository.LyricsRepository
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.repository.SettingsRepository
import com.arclune.data.sources.SavedProviderTrackDataSource
import com.arclune.domain.usecase.GetLyricsUseCase
import com.arclune.domain.usecase.ObserveIsFavoriteUseCase
import com.arclune.domain.usecase.PersistStreamedSongUseCase
import com.arclune.domain.usecase.ToggleFavoriteUseCase
import com.arclune.domain.visualizer.VisualizerController
import com.arclune.domain.visualizer.VisualizerState
import com.arclune.playback.PlaybackController
import com.arclune.playback.queue.QueueManager
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito

@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackHistoryViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var fakeController: FakeController
    private lateinit var historyRepo: FakeHistoryRepo
    private lateinit var viewModel: MainPlayerViewModel
    private val dummyUri: Uri = Mockito.mock(Uri::class.java)

    private fun makeSong(id: String) = Song(MediaId(id), "Title $id", "Artist", "Album", 1000, SongSource.DEVICE, dummyUri)

    private class FakeController : PlaybackController {
        private val _state = MutableStateFlow(PlaybackState())
        override val playbackState: StateFlow<PlaybackState> = _state.asStateFlow()
        fun push(s: PlaybackState) { _state.value = s }
        override suspend fun play(song: Song) {}
        override suspend fun playQueue(songs: List<Song>, startIndex: Int) {}
        override fun pause() {}
        override fun resume() {}
        override fun seekTo(positionMs: Long) {}
        override fun skipNext() {}
        override fun skipPrevious() {}
        override fun toggleShuffle() {}
        override fun cycleRepeatMode() {}
    }

    private class FakeHistoryRepo : MusicRepository {
        val recorded = mutableListOf<String>()
        override fun getSongs() = flowOf(emptyList<com.arclune.domain.model.Song>())
        override fun getAlbums() = flowOf(emptyList<com.arclune.domain.model.Album>())
        override fun getArtists() = flowOf(emptyList<com.arclune.domain.model.Artist>())
        override fun getPlaylists() = flowOf(emptyList<com.arclune.domain.model.Playlist>())
        override fun getPlaylistsWithCounts() = flowOf(emptyList<com.arclune.domain.model.Playlist>())
        override fun getFavoriteSongIds() = flowOf(emptySet<MediaId>())
        override fun getRecentlyPlayedSongs() = flowOf(emptyList<com.arclune.domain.model.Song>())
        override fun searchSongs(query: String) = flowOf(emptyList<com.arclune.domain.model.Song>())
        override fun getPlaylistSongs(playlistId: Long) = flowOf(emptyList<com.arclune.domain.model.Song>())
        override suspend fun isFavorite(songId: MediaId) = false
        override fun observeIsFavorite(songId: MediaId) = flowOf(false)
        override suspend fun toggleFavorite(songId: MediaId) = false
        override suspend fun createPlaylist(name: String) = 0L
        override suspend fun renamePlaylist(playlistId: Long, newName: String) {}
        override suspend fun deletePlaylist(playlistId: Long) {}
        override suspend fun addSongToPlaylist(playlistId: Long, songId: MediaId) {}
        override suspend fun removeSongFromPlaylist(playlistId: Long, songId: MediaId) {}
        override suspend fun recordRecentlyPlayed(songId: MediaId) { recorded.add(songId.value) }
        override suspend fun clearHistory() {}
    }

    private fun fakeLyricsUseCase() = GetLyricsUseCase(object : LyricsRepository {
        override suspend fun getLyrics(song: Song) = emptyList<com.arclune.domain.model.LyricsLine>()
        override suspend fun getLyricsOffsetMs(songId: String) = 0L
        override suspend fun setLyricsOffsetMs(songId: String, offsetMs: Long) {}
    })

    private fun fakeVisualizer() = object : VisualizerController {
        private val _s = MutableStateFlow(VisualizerState())
        override val visualizerState = _s
        override fun attach(sessionId: Int) {}
        override fun setPlaying(isPlaying: Boolean) {}
        override fun release() {}
    }

    private fun fakeSettingsRepository() = object : SettingsRepository {
    private val _isDarkTheme = MutableStateFlow(true)
    private val _visualizerModeIndex = MutableStateFlow(0)
    private val _visualizerSensitivity = MutableStateFlow(1.0f)
    override val isDarkTheme: kotlinx.coroutines.flow.Flow<Boolean> = _isDarkTheme
    override val visualizerModeIndex: kotlinx.coroutines.flow.Flow<Int> = _visualizerModeIndex
    override val visualizerSensitivity: kotlinx.coroutines.flow.Flow<Float> = _visualizerSensitivity
    override suspend fun setDarkTheme(isDark: Boolean) { _isDarkTheme.value = isDark }
    override suspend fun setVisualizerModeIndex(index: Int) { _visualizerModeIndex.value = index }
    override suspend fun setVisualizerSensitivity(sensitivity: Float) { _visualizerSensitivity.value = sensitivity }
}

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        fakeController = FakeController()
        historyRepo = FakeHistoryRepo()
        viewModel = MainPlayerViewModel(
            fakeController,
            QueueManager(),
            fakeLyricsUseCase(),
            fakeVisualizer(),
            fakePersistStreamedSongUseCase(historyRepo),
            ToggleFavoriteUseCase(historyRepo),
            ObserveIsFavoriteUseCase(historyRepo),
            fakeSettingsRepository(),
            fakeSongDownloadHelper()
        )
    }

    @After
    fun tearDown() {
        androidx.lifecycle.ViewModelStore().apply {
            put("setup", viewModel)
            viewModelStore.clear()
            clear()
        }
        Dispatchers.resetMain()
    }

    @Test
    fun history_recordedOnSongStartPlaying() = runTest(testDispatcher) {
        val s1 = makeSong("1")
        fakeController.push(PlaybackState(currentSong = s1, isPlaying = true))
        advanceUntilIdle()
        assertThat(historyRepo.recorded).containsExactly("1")
    }

    @Test
    fun history_notRecordedWhenNotPlaying() = runTest(testDispatcher) {
        val s1 = makeSong("1")
        fakeController.push(PlaybackState(currentSong = s1, isPlaying = false))
        advanceUntilIdle()
        assertThat(historyRepo.recorded).isEmpty()
    }

    @Test
    fun history_notRecordedOnPositionTickerUpdates() = runTest(testDispatcher) {
        val s1 = makeSong("1")
        fakeController.push(PlaybackState(currentSong = s1, isPlaying = true))
        advanceUntilIdle()
        assertThat(historyRepo.recorded).hasSize(1)
        // Same song, different position -> should NOT record again
        fakeController.push(PlaybackState(currentSong = s1, isPlaying = true, currentPositionMs = 5000))
        advanceUntilIdle()
        fakeController.push(PlaybackState(currentSong = s1, isPlaying = true, currentPositionMs = 10000))
        advanceUntilIdle()
        assertThat(historyRepo.recorded).hasSize(1)
    }

    @Test
    fun history_repeatedPlaybackAfterDifferentSong() = runTest(testDispatcher) {
        val s1 = makeSong("1"); val s2 = makeSong("2")
        fakeController.push(PlaybackState(currentSong = s1, isPlaying = true))
        advanceUntilIdle()
        fakeController.push(PlaybackState(currentSong = s2, isPlaying = true))
        advanceUntilIdle()
        fakeController.push(PlaybackState(currentSong = s1, isPlaying = true))
        advanceUntilIdle()
        assertThat(historyRepo.recorded).containsExactly("1", "2", "1").inOrder()
    }

    @Test
    fun history_notRecordedForNullSong() = runTest(testDispatcher) {
        fakeController.push(PlaybackState(currentSong = null, isPlaying = true))
        advanceUntilIdle()
        assertThat(historyRepo.recorded).isEmpty()
    }

    @Test
    fun history_previewSong_neverRecorded() = runTest(testDispatcher) {
        val preview = Song(
            MediaId("preview:itunes:1"), "Title", "Artist", "Album", 30000L,
            SongSource.PREVIEW, dummyUri
        )
        fakeController.push(PlaybackState(currentSong = preview, isPlaying = true))
        advanceUntilIdle()
        assertThat(historyRepo.recorded).isEmpty()
    }

    /**
     * Isolated fixtures: the setUp ViewModel also observes [fakeController],
     * so streamed tests use a fresh controller + repo to assert exactly what
     * one playback observer records.
     */
    private val viewModelStore = androidx.lifecycle.ViewModelStore()
    private var vmCounter = 0

    private fun streamedViewModel(
        controller: FakeController,
        repo: FakeHistoryRepo,
        savedTracks: SavedProviderTrackDataSource
    ): MainPlayerViewModel = MainPlayerViewModel(
        controller,
        QueueManager(),
        fakeLyricsUseCase(),
        fakeVisualizer(),
        PersistStreamedSongUseCase(savedTracks, repo),
        ToggleFavoriteUseCase(repo),
        ObserveIsFavoriteUseCase(repo),
        fakeSettingsRepository(),
        fakeSongDownloadHelper()
    ).also { viewModelStore.put("streamed_${vmCounter++}", it) }

    private fun streamSong() = Song(
        MediaId("full:jamendo:j1"), "Jam Track", "Artist", "Album", 180000L,
        SongSource.ARCLUNE_DOWNLOAD, dummyUri,
        providerId = "jamendo", providerTrackId = "j1"
    )

    @Test
    fun history_streamedSong_persistsMetadataAndRecordsStableSavedId() = runTest(testDispatcher) {
        val controller = FakeController()
        val repo = FakeHistoryRepo()
        val savedTracks = Mockito.mock(SavedProviderTrackDataSource::class.java)
        wheneverSavedTrack(savedTracks, 42L)
        streamedViewModel(controller, repo, savedTracks)

        controller.push(PlaybackState(currentSong = streamSong(), isPlaying = true))
        advanceUntilIdle()

        // Metadata persisted once; history recorded under the stable id so
        // Recently Played / Artist / Album resolve like downloaded songs.
        assertThat(repo.recorded).containsExactly("saved_42")
        Mockito.verify(savedTracks).saveTrack(
            org.mockito.kotlin.argThat {
                providerId == "jamendo" && providerTrackId == "j1" && title == "Jam Track"
            }
        )
    }

    @Test
    fun history_replayedStream_recordsSameStableId() = runTest(testDispatcher) {
        val controller = FakeController()
        val repo = FakeHistoryRepo()
        val savedTracks = Mockito.mock(SavedProviderTrackDataSource::class.java)
        wheneverSavedTrack(savedTracks, 42L)
        streamedViewModel(controller, repo, savedTracks)

        val other = makeSong("9")
        controller.push(PlaybackState(currentSong = streamSong(), isPlaying = true))
        advanceUntilIdle()
        controller.push(PlaybackState(currentSong = other, isPlaying = true))
        advanceUntilIdle()
        controller.push(PlaybackState(currentSong = streamSong(), isPlaying = true))
        advanceUntilIdle()

        // Same stable id on replay — history GROUPs by id, so no duplicates.
        assertThat(repo.recorded).containsExactly("saved_42", "9", "saved_42").inOrder()
    }

    private suspend fun wheneverSavedTrack(
        savedTracks: SavedProviderTrackDataSource,
        id: Long
    ) {
        org.mockito.kotlin.whenever(
            savedTracks.saveTrack(org.mockito.kotlin.any())
        ).thenReturn(id)
    }
}

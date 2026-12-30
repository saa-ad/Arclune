package com.arclune.playback

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import com.arclune.core.model.MediaId
import com.arclune.domain.model.PlaybackContext
import com.arclune.domain.model.PlaybackContextType
import com.arclune.domain.model.PlaybackLifecycleState
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.recommendation.PlaylistRecommendationCandidateSource
import com.arclune.domain.recommendation.PlaylistRecommendationEngine
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.repository.SettingsRepository
import com.arclune.domain.usecase.GetPlaylistRecommendationCandidatesUseCase
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.playback.queue.QueueManager
import com.arclune.playback.queue.SingleSongQueuePopulator
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackSelectionAndContextTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val dummyUri: Uri = Uri.parse("content://media/external/audio/media/1")

    private lateinit var context: Context
    private lateinit var prefs: SharedPreferences
    private lateinit var editor: SharedPreferences.Editor
    private lateinit var queueManager: QueueManager
    private lateinit var controller: PlaybackControllerImpl
    private lateinit var mockMediaController: MediaController
    private var storedShuffle = false

    private fun song(id: String, title: String = "Title $id", artist: String = "Artist", genre: String? = "Synth") =
        Song(
            id = MediaId(id),
            title = title,
            artist = artist,
            album = "Album",
            durationMs = 200_000L,
            source = SongSource.DEVICE,
            uri = Uri.parse("content://media/external/audio/media/${id.hashCode().and(0xFFFF)}"),
            genre = genre
        )

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        storedShuffle = false
        context = Mockito.mock(Context::class.java)
        prefs = Mockito.mock(SharedPreferences::class.java)
        editor = Mockito.mock(SharedPreferences.Editor::class.java)
        whenever(context.getSharedPreferences(any(), any())).thenReturn(prefs)
        whenever(prefs.getBoolean(eq("shuffle_mode"), any())).thenAnswer { storedShuffle }
        whenever(prefs.getInt(any(), any())).thenReturn(0)
        whenever(prefs.edit()).thenReturn(editor)
        whenever(editor.putBoolean(eq("shuffle_mode"), any())).thenAnswer { inv ->
            storedShuffle = inv.getArgument(1)
            editor
        }
        whenever(editor.putInt(any(), any())).thenReturn(editor)
        whenever(editor.putString(any(), any())).thenReturn(editor)
        whenever(editor.apply()).then { }

        queueManager = QueueManager()
        controller = PlaybackControllerImpl(
            context,
            queueManager,
            AudioSessionBroadcaster(),
            emptyList(),
            testDispatcher,
            testDispatcher
        )
        mockMediaController = Mockito.mock(MediaController::class.java)
        whenever(mockMediaController.isConnected).thenReturn(true)
        whenever(mockMediaController.playWhenReady).thenReturn(true)
        whenever(mockMediaController.playbackState).thenReturn(Player.STATE_READY)

        val field = PlaybackControllerImpl::class.java.getDeclaredField("mediaController")
        field.isAccessible = true
        field.set(controller, mockMediaController)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun playerListener(): Player.Listener {
        val field = PlaybackControllerImpl::class.java.getDeclaredField("playerListener")
        field.isAccessible = true
        return field.get(controller) as Player.Listener
    }

    @Test
    fun selectingSongA_thenB_thenRapidC_playsExactSelectedSongsInOrder() = runTest(testDispatcher) {
        val a = song("a")
        val b = song("b")
        val c = song("c")
        val list = listOf(a, b, c)
        val useCase = PlaySongUseCase(controller)
        val plCtx = PlaybackContext.playlist(10L, "Focus")

        useCase(a, list, plCtx, selectedIndex = 0)
        assertThat(controller.playbackState.value.currentSong?.id).isEqualTo(a.id)
        assertThat(queueManager.currentIndex).isEqualTo(0)

        useCase(b, list, plCtx, selectedIndex = 1)
        assertThat(controller.playbackState.value.currentSong?.id).isEqualTo(b.id)
        assertThat(queueManager.currentIndex).isEqualTo(1)

        // Rapid selection of C immediately after B
        useCase(c, list, plCtx, selectedIndex = 2)
        assertThat(controller.playbackState.value.currentSong?.id).isEqualTo(c.id)
        assertThat(queueManager.currentIndex).isEqualTo(2)
        assertThat(controller.playbackState.value.playbackContext.playlistId).isEqualTo(10L)
        assertThat(controller.playbackState.value.playbackContext.type).isEqualTo(PlaybackContextType.PLAYLIST)
        assertThat(queueManager.queue.map { it.id.value }).containsExactly("a", "b", "c").inOrder()
    }

    @Test
    fun explicitPlaylistTrackTap_disablesStalePersistentShuffleForDeterministicOrder() = runTest(testDispatcher) {
        val a = song("a")
        val b = song("b")
        val c = song("c")
        // Simulate prior session leaving shuffle enabled
        storedShuffle = true
        queueManager.setShuffleModeEnabled(true)

        val plCtx = PlaybackContext.playlist(77L, "Ordered Mix")
        controller.playQueue(listOf(a, b, c), startIndex = 1, context = plCtx)

        assertThat(queueManager.isShuffleEnabled).isFalse()
        assertThat(queueManager.queue.map { it.id.value }).containsExactly("a", "b", "c").inOrder()
        assertThat(queueManager.currentIndex).isEqualTo(1)
        assertThat(controller.playbackState.value.currentSong?.id).isEqualTo(b.id)
    }

    @Test
    fun switchingPlaylistToAlbumToArtist_updatesProvenanceWithoutStaleState() = runTest(testDispatcher) {
        val a = song("a")
        val b = song("b")
        val x = song("x")
        val y = song("y")

        controller.playQueue(listOf(a, b), startIndex = 0, context = PlaybackContext.playlist(1L, "PL"))
        assertThat(controller.playbackState.value.playbackContext.playlistId).isEqualTo(1L)

        controller.playQueue(listOf(x, y), startIndex = 1, context = PlaybackContext.album("alb_9", "LP"))
        assertThat(controller.playbackState.value.playbackContext.type).isEqualTo(PlaybackContextType.ALBUM)
        assertThat(controller.playbackState.value.playbackContext.albumId).isEqualTo("alb_9")
        assertThat(controller.playbackState.value.playbackContext.playlistId).isNull()
        assertThat(controller.playbackState.value.currentSong?.id).isEqualTo(y.id)

        controller.playQueue(listOf(b, x), startIndex = 0, context = PlaybackContext.artist("art_4", "Artist"))
        assertThat(controller.playbackState.value.playbackContext.type).isEqualTo(PlaybackContextType.ARTIST)
        assertThat(controller.playbackState.value.playbackContext.artistId).isEqualTo("art_4")
        assertThat(controller.playbackState.value.playbackContext.albumId).isNull()
        assertThat(controller.playbackState.value.currentSong?.id).isEqualTo(b.id)
    }

    @Test
    fun explicitTargetError_reportsFailureInsteadOfSilentlySkippingToNextTrack() = runTest(testDispatcher) {
        val a = song("a")
        val b = song("b")
        whenever(mockMediaController.hasNextMediaItem()).thenReturn(true)

        controller.playQueue(listOf(a, b), startIndex = 0, context = PlaybackContext.playlist(5L, "PL"))
        playerListener().onPlayerError(
            PlaybackException("bad source", null, PlaybackException.ERROR_CODE_IO_UNSPECIFIED)
        )

        verify(mockMediaController, never()).seekToNextMediaItem()
        assertThat(controller.playbackState.value.lifecycleState).isEqualTo(PlaybackLifecycleState.FAILED)
    }

    @Test
    fun refreshPlaybackContextQueue_updatesOrderWithoutRestartingActiveSong() = runTest(testDispatcher) {
        val a = song("a")
        val b = song("b")
        val c = song("c")
        controller.playQueue(listOf(a, b, c), startIndex = 1, context = PlaybackContext.playlist(3L, "PL"))
        Mockito.clearInvocations(mockMediaController)

        // Move active song B from index 1 to index 0
        controller.refreshPlaybackContextQueue(playlistId = 3L, updatedSongs = listOf(b, c, a))

        assertThat(queueManager.queue.map { it.id.value }).containsExactly("b", "c", "a").inOrder()
        assertThat(queueManager.currentSong?.id).isEqualTo(b.id)
        assertThat(queueManager.currentIndex).isEqualTo(0)
        verify(mockMediaController, never()).setMediaItems(any<List<MediaItem>>(), any<Int>(), any<Long>())
    }

    @Test
    fun singleSongPlayback_appendsSimilarRecommendations_whileManualQueueBlocksIt() = runTest(testDispatcher) {
        val seed = song("seed", "Night Drive", "Synth Artist", genre = "Synth")
        val sim1 = song("s1", "Neon Drift", "Synth Artist", genre = "Synth")
        val musicRepo = Mockito.mock(MusicRepository::class.java)
        whenever(musicRepo.getSongs()).thenReturn(flowOf(listOf(seed, sim1)))
        whenever(musicRepo.getRecentlyPlayedSongs()).thenReturn(flowOf(emptyList()))
        val settingsRepo = object : SettingsRepository {
            override val themeMode: Flow<String> = MutableStateFlow("crimson")
            override val isDarkTheme: Flow<Boolean> = MutableStateFlow(true)
            override val isVisualizerEnabled: Flow<Boolean> = MutableStateFlow(true)
            override val visualizerModeIndex: Flow<Int> = MutableStateFlow(0)
            override val visualizerSensitivity: Flow<Float> = MutableStateFlow(1.0f)
            override val autoQueueSimilarEnabled: Flow<Boolean> = MutableStateFlow(true)
            override suspend fun setThemeMode(mode: String) {}
            override suspend fun setDarkTheme(isDark: Boolean) {}
            override suspend fun setVisualizerEnabled(enabled: Boolean) {}
            override suspend fun setVisualizerModeIndex(index: Int) {}
            override suspend fun setVisualizerSensitivity(sensitivity: Float) {}
            override suspend fun setAutoQueueSimilarEnabled(enabled: Boolean) {}
        }

        controller.singleSongQueuePopulator = SingleSongQueuePopulator(
            recommendationEngine = PlaylistRecommendationEngine(),
            getRecommendationCandidatesUseCase = GetPlaylistRecommendationCandidatesUseCase(
                PlaylistRecommendationCandidateSource.None
            ),
            musicRepository = musicRepo,
            settingsRepository = settingsRepo
        )

        controller.play(seed)
        assertThat(queueManager.queue.first().id).isEqualTo(seed.id)
        assertThat(queueManager.queue.map { it.id.value }).contains("s1")

        // Stale or mismatched generation/manual queue must ignore appended recommendations
        controller.playQueue(listOf(seed, sim1), startIndex = 0, context = PlaybackContext.playlist(9L, "PL"))
        val genBefore = controller.contextGeneration
        controller.appendRecommendationsIfContextMatches(
            expectedGeneration = genBefore,
            expectedSeedSongId = seed.id.value,
            recommendations = listOf(song("should_not_add", "Extra", "Synth Artist", genre = "Synth"))
        )
        assertThat(queueManager.queue.map { it.id.value }).doesNotContain("should_not_add")
    }
}

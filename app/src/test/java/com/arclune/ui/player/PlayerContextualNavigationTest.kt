package com.arclune.ui.player

import android.net.Uri
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import com.arclune.core.model.MediaId
import com.arclune.data.sources.LocalMusicSource
import com.arclune.domain.model.Album
import com.arclune.domain.model.Artist
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.Download
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.LyricsLine
import com.arclune.domain.model.LyricsState
import com.arclune.domain.model.PlaybackState
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.repository.DownloadRepository
import com.arclune.domain.repository.LyricsRepository
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.repository.SettingsRepository
import com.arclune.domain.usecase.EnqueueDownloadUseCase
import com.arclune.domain.usecase.GetLyricsUseCase
import com.arclune.domain.usecase.ObserveDownloadsUseCase
import com.arclune.domain.usecase.ObserveIsFavoriteUseCase
import com.arclune.domain.usecase.PersistStreamedSongUseCase
import com.arclune.domain.usecase.ToggleFavoriteUseCase
import com.arclune.domain.visualizer.VisualizerController
import com.arclune.domain.visualizer.VisualizerState
import com.arclune.playback.PlaybackController
import com.arclune.playback.queue.QueueManager
import com.arclune.ui.downloads.SongDownloadHelper
import com.arclune.ui.library.CollectionDetailSupport
import com.arclune.ui.navigation.Screen
import com.arclune.ui.theme.ArcluneTheme
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlayerContextualNavigationTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val dummyUri: Uri = Mockito.mock(Uri::class.java)

    private lateinit var fakePlayback: TrackingPlaybackController
    private lateinit var fakeMusicRepo: FakeMusicRepository

    private class TrackingPlaybackController : PlaybackController {
        val stateFlow = MutableStateFlow(PlaybackState())
        override val playbackState: StateFlow<PlaybackState> = stateFlow.asStateFlow()

        var playCalls = 0
        var playQueueCalls = 0
        var pauseCalls = 0
        var resumeCalls = 0
        var seekCalls = 0

        override suspend fun play(song: Song) { playCalls++ }
        override suspend fun playQueue(songs: List<Song>, startIndex: Int) { playQueueCalls++ }
        override fun pause() { pauseCalls++ }
        override fun resume() { resumeCalls++ }
        override fun seekTo(positionMs: Long) { seekCalls++ }
        override fun skipNext() {}
        override fun skipPrevious() {}
        override fun toggleShuffle() {}
        override fun setShuffleModeEnabled(enabled: Boolean) {}
        override fun cycleRepeatMode() {}
    }

    private class FakeMusicRepository : MusicRepository {
        val songsFlow = MutableStateFlow<List<Song>>(emptyList())
        override fun getSongs(): Flow<List<Song>> = songsFlow
        override fun getAlbums(): Flow<List<Album>> = songsFlow.map { LocalMusicSource.deriveAlbums(it) }
        override fun getArtists(): Flow<List<Artist>> = songsFlow.map { LocalMusicSource.deriveArtists(it) }
        override fun getPlaylists(): Flow<List<Playlist>> = emptyFlow()
        override fun getPlaylistsWithCounts(): Flow<List<Playlist>> = emptyFlow()
        override fun getFavoriteSongIds(): Flow<Set<MediaId>> = emptyFlow()
        override fun getRecentlyPlayedSongs(): Flow<List<Song>> = emptyFlow()
        override fun searchSongs(query: String): Flow<List<Song>> = emptyFlow()
        override fun getPlaylistSongs(playlistId: Long): Flow<List<Song>> = emptyFlow()
        override suspend fun isFavorite(songId: MediaId): Boolean = false
        override fun observeIsFavorite(songId: MediaId): Flow<Boolean> = flowOf(false)
        override suspend fun toggleFavorite(songId: MediaId): Boolean = true
        override suspend fun createPlaylist(name: String): Long = 1L
        override suspend fun renamePlaylist(playlistId: Long, newName: String) {}
        override suspend fun deletePlaylist(playlistId: Long) {}
        override suspend fun addSongToPlaylist(playlistId: Long, songId: MediaId) {}
        override suspend fun removeSongFromPlaylist(playlistId: Long, songId: MediaId) {}
        override suspend fun recordRecentlyPlayed(songId: MediaId) {}
        override suspend fun clearHistory() {}
    }

    private fun makeSong(
        id: String,
        title: String,
        artist: String,
        album: String,
        source: SongSource = SongSource.DEVICE,
        providerId: String? = null,
        providerTrackId: String? = null
    ): Song = Song(
        id = MediaId(id),
        title = title,
        artist = artist,
        album = album,
        durationMs = 200_000L,
        source = source,
        uri = dummyUri,
        providerId = providerId,
        providerTrackId = providerTrackId
    )

    private fun createPlayerViewModel(): MainPlayerViewModel {
        val fakeLyricsRepo = object : LyricsRepository {
            override val lyricsState: StateFlow<LyricsState> = MutableStateFlow(LyricsState.Unavailable)
            override suspend fun getLyrics(song: Song): List<LyricsLine> = emptyList()
            override suspend fun getLyricsOffsetMs(songId: String): Long = 0L
            override suspend fun setLyricsOffsetMs(songId: String, offsetMs: Long) {}
        }
        val fakeSettingsRepo = object : SettingsRepository {
            override val isDarkTheme = flowOf(true)
            override val isVisualizerEnabled = flowOf(false)
            override val visualizerModeIndex = flowOf(0)
            override val visualizerSensitivity = flowOf(1f)
            override suspend fun setDarkTheme(isDark: Boolean) {}
            override suspend fun setVisualizerModeIndex(index: Int) {}
            override suspend fun setVisualizerSensitivity(sensitivity: Float) {}
        }
        val fakeVisualizerController = object : VisualizerController {
            override val visualizerState: StateFlow<VisualizerState> = MutableStateFlow(VisualizerState())
            override fun attach(sessionId: Int) {}
            override fun setPlaying(isPlaying: Boolean) {}
            override fun release() {}
        }
        val fakeDownloadRepo = object : DownloadRepository {
            override fun observeDownloads(): Flow<List<Download>> = flowOf(emptyList())
            override fun observeDownload(id: Long): Flow<Download?> = flowOf(null)
            override suspend fun getDownloadCapability(item: DiscoveryItem): DownloadCapability =
                DownloadCapability.NotDownloadable
            override suspend fun enqueue(item: DiscoveryItem): Long = 0L
            override suspend fun pause(id: Long) {}
            override suspend fun cancel(id: Long) {}
            override suspend fun retry(id: Long) {}
            override suspend fun remove(id: Long) {}
            override suspend fun clearCompleted() {}
        }
        return MainPlayerViewModel(
            playbackController = fakePlayback,
            queueManager = QueueManager(),
            getLyricsUseCase = GetLyricsUseCase(fakeLyricsRepo),
            visualizerController = fakeVisualizerController,
            persistStreamedSongUseCase = Mockito.mock(PersistStreamedSongUseCase::class.java),
            toggleFavoriteUseCase = ToggleFavoriteUseCase(fakeMusicRepo),
            observeIsFavoriteUseCase = ObserveIsFavoriteUseCase(fakeMusicRepo),
            settingsRepository = fakeSettingsRepo,
            songDownloadHelper = SongDownloadHelper(
                ObserveDownloadsUseCase(fakeDownloadRepo),
                EnqueueDownloadUseCase(fakeDownloadRepo)
            ),
            lyricsRepository = fakeLyricsRepo,
            musicRepository = fakeMusicRepo
        ).also { viewModelStore.put("player_vm", it) }
    }

    private val viewModelStore = androidx.lifecycle.ViewModelStore()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        fakePlayback = TrackingPlaybackController()
        fakeMusicRepo = FakeMusicRepository()
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        Settings.Global.putFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f
        )
    }

    @After
    fun tearDown() {
        viewModelStore.clear()
        Dispatchers.resetMain()
    }

    @Test
    fun resolvePlayerCollectionTargets_distinguishesCanonicalLibraryTracksFromPreviewAndStreamOnly() {
        val queenHits = makeSong("q1", "Bohemian", "Queen", "Greatest Hits")
        val journeyHits = makeSong("j1", "Faithfully", "Journey", "Greatest Hits")
        val unknownArtistTrack = makeSong("u1", "Mystery", "Unknown Artist", "Bootleg")
        val previewTrack = makeSong("preview:itunes:10", "Snippet", "Queen", "Greatest Hits", source = SongSource.PREVIEW)
        val transientStreamOnly = makeSong(
            id = "full:jamendo:99",
            title = "Stream Only",
            artist = "Queen",
            album = "Greatest Hits",
            source = SongSource.ARCLUNE_DOWNLOAD,
            providerId = "jamendo",
            providerTrackId = "99"
        )
        val library = listOf(queenHits, journeyHits, unknownArtistTrack)

        val queenTargets = CollectionDetailSupport.resolvePlayerCollectionTargets(queenHits, library)
        val journeyTargets = CollectionDetailSupport.resolvePlayerCollectionTargets(journeyHits, library)
        assertThat(queenTargets.albumId).isEqualTo(LocalMusicSource.canonicalAlbumId(queenHits).value)
        assertThat(journeyTargets.albumId).isEqualTo(LocalMusicSource.canonicalAlbumId(journeyHits).value)
        assertThat(queenTargets.albumId).isNotEqualTo(journeyTargets.albumId)
        assertThat(queenTargets.artistId).isEqualTo(LocalMusicSource.canonicalArtistId("Queen").value)

        // Unknown artist falls back to null artistId while retaining canonical albumId
        val unknownTargets = CollectionDetailSupport.resolvePlayerCollectionTargets(unknownArtistTrack, library)
        assertThat(unknownTargets.albumId).isEqualTo(LocalMusicSource.canonicalAlbumId(unknownArtistTrack).value)
        assertThat(unknownTargets.artistId).isNull()

        // Preview and un-saved stream-only tracks do NOT resolve to detail collections
        val previewTargets = CollectionDetailSupport.resolvePlayerCollectionTargets(previewTrack, library)
        assertThat(previewTargets.albumId).isNull()
        assertThat(previewTargets.artistId).isNull()

        val streamTargets = CollectionDetailSupport.resolvePlayerCollectionTargets(transientStreamOnly, library)
        assertThat(streamTargets.albumId).isNull()
        assertThat(streamTargets.artistId).isNull()
    }

    @Test
    fun playerScreenClicks_routeLibrarySongsToDetail_previewToSearch_andKeepPlaybackUntouched() {
        val libSong = makeSong("lib_1", "Gunkali", "Kaavish", "Gunkali")
        val previewSong = makeSong("preview:itunes:7", "Preview Cut", "Transient Artist", "Transient Album", source = SongSource.PREVIEW)
        fakeMusicRepo.songsFlow.value = listOf(libSong)
        fakePlayback.stateFlow.value = PlaybackState(currentSong = libSong, isPlaying = true, durationMs = 200_000L)

        val vm = createPlayerViewModel()
        val navigatedRoutes = mutableListOf<String>()

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        val composeDispatcher = kotlinx.coroutines.test.StandardTestDispatcher()
        val frameClock = androidx.compose.runtime.BroadcastFrameClock()
        val composeScope = kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + composeDispatcher + frameClock
        )
        val recomposer = androidx.compose.runtime.Recomposer(composeScope.coroutineContext)
        var frameTimeNanos = 0L

        fun pumpUi(frames: Int = 5) {
            repeat(frames) {
                androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
                composeDispatcher.scheduler.runCurrent()
                frameTimeNanos += 16_000_000L
                frameClock.sendFrame(frameTimeNanos)
                composeDispatcher.scheduler.advanceTimeBy(16L)
                composeDispatcher.scheduler.runCurrent()
                shadowOf(Looper.getMainLooper()).runToEndOfTasks()
                shadowOf(Looper.getMainLooper()).idle()
            }
            activity.allNodes()
        }

        fun clickExact(text: String) {
            val target = checkNotNull(
                activity.allNodes().lastOrNull { node ->
                    node.config.getOrNull(SemanticsActions.OnClick) != null &&
                        node.findAllNodes().any { it.hasExactText(text) }
                }
            ) { "No clickable semantics node with exact text '$text'" }
            target.config[SemanticsActions.OnClick].action?.invoke()
            pumpUi()
        }

        fun clickText(text: String) {
            val target = checkNotNull(
                activity.allNodes().lastOrNull { node ->
                    node.config.getOrNull(SemanticsActions.OnClick) != null &&
                        node.findAllNodes().any { it.hasText(text) }
                }
            ) { "No clickable semantics node containing text '$text'" }
            target.config[SemanticsActions.OnClick].action?.invoke()
            pumpUi()
        }

        try {
            val composeView = androidx.compose.ui.platform.ComposeView(activity)
            composeView.setParentCompositionContext(recomposer)
            composeView.setContent {
                ArcluneTheme {
                    val currentSong by fakePlayback.stateFlow
                        .map { it.currentSong }
                        .collectAsStateWithLifecycle(initialValue = libSong)
                    val targets by vm.collectionNavigationTargets.collectAsStateWithLifecycle()

                    PlayerScreen(
                        viewModel = vm,
                        onArtistClick = { artistQuery ->
                            val resolved = vm.resolveArtistDetailId(currentSong)
                                ?: targets.takeIf { it.songId == currentSong?.id }?.artistId
                            navigatedRoutes.add(
                                if (!resolved.isNullOrBlank()) Screen.ArtistDetail.routeFor(resolved)
                                else Screen.Discover.routeFor(artistQuery)
                            )
                        },
                        onAlbumClick = { albumQuery ->
                            val resolved = vm.resolveAlbumDetailId(currentSong)
                                ?: targets.takeIf { it.songId == currentSong?.id }?.albumId
                            navigatedRoutes.add(
                                if (!resolved.isNullOrBlank()) Screen.AlbumDetail.routeFor(resolved)
                                else Screen.Discover.routeFor(albumQuery)
                            )
                        }
                    )
                }
            }
            activity.setContentView(composeView)
            composeScope.launch {
                recomposer.runRecomposeAndApplyChanges()
            }
            pumpUi()

            // Recomposition alone must never trigger navigation
            assertThat(navigatedRoutes).isEmpty()

            // Tapping artist in header navigates directly to ArtistDetail
            clickExact("Kaavish")
            assertThat(navigatedRoutes).containsExactly(
                Screen.ArtistDetail.routeFor(LocalMusicSource.canonicalArtistId("Kaavish").value)
            )

            // Playback position tick must not trigger duplicate navigation
            fakePlayback.stateFlow.value = fakePlayback.stateFlow.value.copy(currentPositionMs = 45_000L)
            pumpUi()
            assertThat(navigatedRoutes).hasSize(1)

            // Tapping "From the album" card navigates directly to AlbumDetail
            clickText("From the album")
            assertThat(navigatedRoutes).containsExactly(
                Screen.ArtistDetail.routeFor(LocalMusicSource.canonicalArtistId("Kaavish").value),
                Screen.AlbumDetail.routeFor(LocalMusicSource.canonicalAlbumId(libSong).value)
            ).inOrder()

            // Switch to preview track -> both artist and album fall back to Search
            navigatedRoutes.clear()
            fakePlayback.stateFlow.value = PlaybackState(currentSong = previewSong, isPlaying = true, durationMs = 30_000L)
            pumpUi()

            clickExact("Transient Artist")
            clickText("From the album")
            assertThat(navigatedRoutes).containsExactly(
                Screen.Discover.routeFor("Transient Artist"),
                Screen.Discover.routeFor("Transient Album")
            ).inOrder()

            // If library collection disappears between resolution and tap, callback safely falls back to Search
            navigatedRoutes.clear()
            fakePlayback.stateFlow.value = PlaybackState(currentSong = libSong, isPlaying = true, durationMs = 200_000L)
            pumpUi()
            fakeMusicRepo.songsFlow.value = emptyList()
            pumpUi()

            clickExact("Kaavish")
            assertThat(navigatedRoutes).containsExactly(Screen.Discover.routeFor("Kaavish"))

            // Navigation never restarts, pauses, resumes, or seeks playback
            assertThat(fakePlayback.playCalls).isEqualTo(0)
            assertThat(fakePlayback.playQueueCalls).isEqualTo(0)
            assertThat(fakePlayback.pauseCalls).isEqualTo(0)
            assertThat(fakePlayback.resumeCalls).isEqualTo(0)
            assertThat(fakePlayback.seekCalls).isEqualTo(0)
        } finally {
            recomposer.cancel()
            composeScope.cancel()
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun ComponentActivity.settleUi() {
        repeat(6) {
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(32))
            shadowOf(Looper.getMainLooper()).runToEndOfTasks()
            shadowOf(Looper.getMainLooper()).idle()
            allNodes()
        }
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(32))
        shadowOf(Looper.getMainLooper()).runToEndOfTasks()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun ComponentActivity.allNodes(width: Int = 1080, height: Int = 2400): List<SemanticsNode> {
        val content = findViewById<ViewGroup>(android.R.id.content)
        fun findRoot(v: View): RootForTest? {
            if (v is RootForTest) return v
            if (v is ViewGroup) {
                for (i in 0 until v.childCount) {
                    findRoot(v.getChildAt(i))?.let { return it }
                }
            }
            return null
        }
        val root = checkNotNull(findRoot(content)) as View
        root.requestLayout()
        root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, width, height)
        return (root as RootForTest).semanticsOwner.rootSemanticsNode.findAllNodes()
    }

    private fun SemanticsNode.findAllNodes(): List<SemanticsNode> {
        val list = mutableListOf<SemanticsNode>()
        fun collect(node: SemanticsNode) {
            list.add(node)
            for (c in node.children) collect(c)
        }
        collect(this)
        return list
    }

    private fun SemanticsNode.hasText(expected: String): Boolean {
        val texts = config.getOrNull(SemanticsProperties.Text) ?: return false
        return texts.any { it.text.contains(expected) }
    }

    private fun SemanticsNode.hasExactText(expected: String): Boolean {
        val texts = config.getOrNull(SemanticsProperties.Text) ?: return false
        return texts.any { it.text == expected }
    }

    private fun ComponentActivity.clickNodeWithText(text: String) {
        val target = checkNotNull(
            allNodes().lastOrNull { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.findAllNodes().any { it.hasText(text) }
            }
        ) { "No clickable semantics node containing text '$text'" }
        target.config[SemanticsActions.OnClick].action?.invoke()
        settleUi()
    }

    private fun ComponentActivity.clickNodeWithExactText(text: String) {
        val target = checkNotNull(
            allNodes().lastOrNull { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.findAllNodes().any { it.hasExactText(text) }
            }
        ) { "No clickable semantics node with exact text '$text'" }
        target.config[SemanticsActions.OnClick].action?.invoke()
        settleUi()
    }
}

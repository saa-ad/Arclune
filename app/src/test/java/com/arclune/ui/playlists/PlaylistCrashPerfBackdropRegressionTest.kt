package com.arclune.ui.playlists

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import com.arclune.core.common.Result
import com.arclune.core.model.MediaId
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.model.PlaybackContext
import com.arclune.domain.model.PlaybackLifecycleState
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.provider.DownloadInfo
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderTrack
import com.arclune.domain.recommendation.PlaylistRecommendationEngine
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.usecase.AddSongToPlaylistUseCase
import com.arclune.domain.usecase.GetPlaylistSongsUseCase
import com.arclune.domain.usecase.GetSongsUseCase
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.domain.usecase.RemoveSongFromPlaylistUseCase
import com.arclune.domain.usecase.SetPlaylistCoverUseCase
import com.arclune.playback.AudioSessionBroadcaster
import com.arclune.playback.PlaybackController
import com.arclune.playback.PlaybackControllerImpl
import com.arclune.playback.queue.QueueManager
import com.arclune.testing.RobolectricComposeHarness
import com.arclune.ui.library.CollectionAtmosphericBackdrop
import com.arclune.ui.library.CollectionDetailTopBar
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.theme.ArcluneThemeVariant
import com.arclune.ui.theme.ReducedMotionPolicy
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.whenever
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

/**
 * Regression tests specifically targeting:
 * 1. The Media3 wrong-thread crash when playing from a >25-song or unresolved playlist
 *    (`currentController()?.repeatMode` previously executed on `ioDispatcher`).
 * 2. Queue order, active index, duplicate IDs, failure/retry, and stale job cancellation.
 * 3. Playlist list key uniqueness / stability and hero backdrop / top bar rendering.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlaylistCrashPerfBackdropRegressionTest {

    private lateinit var mainThread: Thread
    private lateinit var mainExecutor: java.util.concurrent.ExecutorService
    private lateinit var ioExecutor: java.util.concurrent.ExecutorService
    private lateinit var mainDispatcher: kotlinx.coroutines.CoroutineDispatcher
    private lateinit var ioDispatcher: kotlinx.coroutines.CoroutineDispatcher
    private val wrongThreadError = AtomicReference<Throwable?>(null)

    private lateinit var context: Context
    private lateinit var prefs: SharedPreferences
    private lateinit var editor: SharedPreferences.Editor
    private var storedShuffle = false
    private var storedRepeat = Player.REPEAT_MODE_OFF

    @Before
    fun setUp() {
        wrongThreadError.set(null)
        storedShuffle = false
        storedRepeat = Player.REPEAT_MODE_OFF
        mainExecutor = Executors.newSingleThreadExecutor { r ->
            Thread(r, "arclune-test-main").also { mainThread = it }
        }
        ioExecutor = Executors.newFixedThreadPool(2) { r ->
            Thread(r, "arclune-test-io")
        }
        mainDispatcher = mainExecutor.asCoroutineDispatcher()
        ioDispatcher = ioExecutor.asCoroutineDispatcher()
        Dispatchers.setMain(mainDispatcher)

        context = Mockito.mock(Context::class.java)
        prefs = Mockito.mock(SharedPreferences::class.java)
        editor = Mockito.mock(SharedPreferences.Editor::class.java)
        whenever(context.getSharedPreferences(any(), any())).thenReturn(prefs)
        whenever(prefs.getBoolean(eq("shuffle_mode"), any())).thenAnswer { storedShuffle }
        whenever(prefs.getInt(eq("repeat_mode"), any())).thenAnswer { storedRepeat }
        whenever(prefs.edit()).thenReturn(editor)
        whenever(editor.putBoolean(eq("shuffle_mode"), any())).thenAnswer { inv ->
            storedShuffle = inv.getArgument(1)
            editor
        }
        whenever(editor.putInt(eq("repeat_mode"), any())).thenAnswer { inv ->
            storedRepeat = inv.getArgument(1)
            editor
        }
        whenever(editor.apply()).then { }
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        mainExecutor.shutdownNow()
        ioExecutor.shutdownNow()
    }

    private fun song(
        id: String,
        title: String = "Song $id",
        uri: Uri = Uri.parse("https://cdn.example.com/$id.mp4"),
        providerId: String? = null,
        providerTrackId: String? = null
    ) = Song(
        id = MediaId(id),
        title = title,
        artist = "Artist $id",
        album = "Album $id",
        durationMs = 180_000L,
        source = SongSource.ARCLUNE_DOWNLOAD,
        uri = uri,
        providerId = providerId,
        providerTrackId = providerTrackId
    )

    /**
     * Builds a MediaController mock that strictly mirrors Media3's `verifyApplicationThread()`
     * check: accessing player state from any thread other than [mainThread] records and throws
     * `IllegalStateException("Player is accessed on the wrong thread")`.
     */
    private fun createThreadCheckedMediaController(): MediaController {
        val items = mutableListOf<MediaItem>()
        var curIdx = 0
        var repeatMode = Player.REPEAT_MODE_OFF
        var shuffleEnabled = false
        var playing = false

        fun verifyMainThread(op: String) {
            val current = Thread.currentThread()
            if (current !== mainThread) {
                val err = IllegalStateException(
                    "Player is accessed on the wrong thread ($op). " +
                        "Current thread: '${current.name}', Expected thread: '${mainThread.name}'"
                )
                wrongThreadError.compareAndSet(null, err)
                throw err
            }
        }

        val mc = Mockito.mock(MediaController::class.java)
        whenever(mc.isConnected).thenReturn(true)
        whenever(mc.playbackState).thenAnswer { verifyMainThread("playbackState"); Player.STATE_READY }
        whenever(mc.isPlaying).thenAnswer { verifyMainThread("isPlaying"); playing }
        whenever(mc.playWhenReady).thenAnswer { verifyMainThread("playWhenReady"); playing }
        whenever(mc.currentPosition).thenAnswer { verifyMainThread("currentPosition"); 0L }
        whenever(mc.duration).thenAnswer { verifyMainThread("duration"); 180_000L }
        whenever(mc.repeatMode).thenAnswer { verifyMainThread("repeatMode"); repeatMode }
        Mockito.doAnswer { inv ->
            verifyMainThread("setRepeatMode")
            repeatMode = inv.getArgument(0)
            null
        }.whenever(mc).repeatMode = any()
        whenever(mc.shuffleModeEnabled).thenAnswer { verifyMainThread("shuffleModeEnabled"); shuffleEnabled }
        Mockito.doAnswer { inv ->
            verifyMainThread("setShuffleModeEnabled")
            shuffleEnabled = inv.getArgument(0)
            null
        }.whenever(mc).shuffleModeEnabled = any()
        whenever(mc.mediaItemCount).thenAnswer { verifyMainThread("mediaItemCount"); items.size }
        whenever(mc.currentMediaItemIndex).thenAnswer { verifyMainThread("currentMediaItemIndex"); curIdx }
        whenever(mc.currentMediaItem).thenAnswer {
            verifyMainThread("currentMediaItem")
            items.getOrNull(curIdx)
        }
        whenever(mc.getMediaItemAt(any())).thenAnswer { inv ->
            verifyMainThread("getMediaItemAt")
            items[inv.getArgument(0)]
        }
        whenever(mc.setMediaItem(any<MediaItem>(), any<Long>())).thenAnswer {
            verifyMainThread("setMediaItem")
            items.clear()
            items.add(it.getArgument(0))
            curIdx = 0
            null
        }
        whenever(mc.setMediaItems(any<List<MediaItem>>(), any<Int>(), any<Long>())).thenAnswer {
            verifyMainThread("setMediaItems")
            items.clear()
            items.addAll(it.getArgument(0))
            curIdx = (it.getArgument<Int>(1)).coerceIn(0, (items.size - 1).coerceAtLeast(0))
            null
        }
        whenever(mc.addMediaItems(any<Int>(), any<List<MediaItem>>())).thenAnswer {
            verifyMainThread("addMediaItems(idx)")
            val idx = it.getArgument<Int>(0)
            val add = it.getArgument<List<MediaItem>>(1)
            items.addAll(idx, add)
            if (curIdx >= idx) curIdx += add.size
            null
        }
        whenever(mc.addMediaItems(any<List<MediaItem>>())).thenAnswer {
            verifyMainThread("addMediaItems")
            items.addAll(it.getArgument(0))
            null
        }
        whenever(mc.removeMediaItems(any<Int>(), any<Int>())).thenAnswer {
            verifyMainThread("removeMediaItems")
            val from = it.getArgument<Int>(0)
            val to = it.getArgument<Int>(1)
            if (from < to && from in items.indices && to <= items.size) {
                items.subList(from, to).clear()
                curIdx = when {
                    items.isEmpty() -> 0
                    curIdx >= to -> curIdx - (to - from)
                    curIdx >= from -> from.coerceAtMost(items.lastIndex)
                    else -> curIdx
                }
            }
            null
        }
        whenever(mc.prepare()).thenAnswer { verifyMainThread("prepare"); null }
        whenever(mc.play()).thenAnswer { verifyMainThread("play"); playing = true; null }
        whenever(mc.pause()).thenAnswer { verifyMainThread("pause"); playing = false; null }
        whenever(mc.seekTo(any<Int>(), any<Long>())).thenAnswer {
            verifyMainThread("seekTo")
            curIdx = (it.getArgument<Int>(0)).coerceIn(0, (items.size - 1).coerceAtLeast(0))
            null
        }
        return mc
    }

    private fun attachController(controller: PlaybackControllerImpl, mc: MediaController) {
        val field = PlaybackControllerImpl::class.java.getDeclaredField("mediaController")
        field.isAccessible = true
        field.set(controller, mc)
    }

    private suspend fun awaitQueueResolutionJob(controller: PlaybackControllerImpl) {
        val field = PlaybackControllerImpl::class.java.getDeclaredField("queueResolutionJob")
        field.isAccessible = true
        val job = field.get(controller) as? kotlinx.coroutines.Job
        if (job != null) {
            kotlinx.coroutines.withTimeout(10_000L) { job.join() }
        }
    }

    @Test(timeout = 20_000L)
    fun large95SongPlaylist_nonFirstTrack_neverTouchesMediaControllerOffMainThread() = runBlocking(mainDispatcher) {
        val queueManager = QueueManager()
        val controller = PlaybackControllerImpl(context, queueManager, AudioSessionBroadcaster(), emptyList(), mainDispatcher, ioDispatcher)
        val mc = createThreadCheckedMediaController()
        attachController(controller, mc)

        val playlist = (0 until 95).map { idx -> song("s$idx", "Track $idx") }
        val targetIndex = 37
        val targetSong = playlist[targetIndex]

        val useCase = PlaySongUseCase(controller)
        useCase(targetSong, playlist, PlaybackContext.playlist(95L, "Big 95"), selectedIndex = targetIndex)
        awaitQueueResolutionJob(controller)

        assertThat(wrongThreadError.get()).isNull()
        assertThat(controller.playbackState.value.currentSong?.id).isEqualTo(targetSong.id)
        assertThat(queueManager.currentIndex).isEqualTo(targetIndex)
        assertThat(queueManager.queue.map { it.id.value }).isEqualTo(playlist.map { it.id.value })
    }

    @Test(timeout = 20_000L)
    fun unresolvedPlaylistTracks_resolveSafelyOffMain_andFailureIsRecoverable() = runBlocking(mainDispatcher) {
        var shouldFail = true
        val provider = object : MusicProvider {
            override val providerId = "ytm"
            override val providerName = "YTM"
            override suspend fun search(query: String, limit: Int) = Result.Success(emptyList<ProviderTrack>())
            override suspend fun getTrack(providerTrackId: String): Result<ProviderTrack?> {
                return if (shouldFail && providerTrackId == "t1") {
                    Result.Error(RuntimeException("Temporary network error"))
                } else {
                    Result.Success(
                        ProviderTrack(
                            providerId = "ytm",
                            providerTrackId = providerTrackId,
                            title = "Track $providerTrackId",
                            artist = "Artist",
                            streamUri = "https://cdn.example.com/$providerTrackId.mp4"
                        )
                    )
                }
            }
            override suspend fun getPlaybackCapability(track: ProviderTrack) =
                PlaybackCapability.FullPlayback("https://cdn.example.com/${track.providerTrackId}.mp4")
            override suspend fun getDownloadCapability(track: ProviderTrack) = DownloadCapability.NotDownloadable
            override suspend fun getStreamUrl(track: ProviderTrack) =
                Result.Success<String?>("https://cdn.example.com/${track.providerTrackId}.mp4")
            override suspend fun getDownloadInfo(track: ProviderTrack) = Result.Success<DownloadInfo?>(null)
        }

        val queueManager = QueueManager()
        val controller = PlaybackControllerImpl(context, queueManager, AudioSessionBroadcaster(), listOf(provider), mainDispatcher, ioDispatcher)
        val mc = createThreadCheckedMediaController()
        attachController(controller, mc)

        val tracks = listOf(
            song("saved_0", "Zero", uri = Uri.EMPTY, providerId = "ytm", providerTrackId = "t0"),
            song("saved_1", "One", uri = Uri.EMPTY, providerId = "ytm", providerTrackId = "t1"),
            song("saved_2", "Two", uri = Uri.EMPTY, providerId = "ytm", providerTrackId = "t2")
        )

        // 1. Failing target track enters recoverable FAILED state instead of crashing or skipping.
        controller.playQueue(tracks, startIndex = 1, context = PlaybackContext.playlist(42L, "Imported"))
        assertThat(controller.playbackState.value.lifecycleState).isEqualTo(PlaybackLifecycleState.FAILED)
        assertThat(controller.playbackState.value.error?.retryable).isTrue()
        assertThat(controller.playbackState.value.currentSong?.id?.value).isEqualTo("saved_1")
        assertThat(wrongThreadError.get()).isNull()

        // 2. Retrying after transient failure resolves exact song and prepares neighbors off main thread.
        shouldFail = false
        controller.retryFailedPlayback()
        val activeJobField = PlaybackControllerImpl::class.java.getDeclaredField("activeRequestJob")
        activeJobField.isAccessible = true
        (activeJobField.get(controller) as? kotlinx.coroutines.Job)?.let {
            kotlinx.coroutines.withTimeout(10_000L) { it.join() }
        }
        awaitQueueResolutionJob(controller)

        assertThat(wrongThreadError.get()).isNull()
        assertThat(controller.playbackState.value.currentSong?.id?.value).isEqualTo("saved_1")
        assertThat(controller.playbackState.value.lifecycleState).isNotEqualTo(PlaybackLifecycleState.FAILED)
        assertThat(queueManager.currentIndex).isEqualTo(1)
    }

    @Test(timeout = 20_000L)
    fun rapidRepeatedSelections_cancelStaleJobs_andEmptyQueueIsNoOp() = runBlocking(mainDispatcher) {
        val gate = CompletableDeferred<Unit>()
        val slowProvider = object : MusicProvider {
            override val providerId = "ytm"
            override val providerName = "YTM"
            override suspend fun search(query: String, limit: Int) = Result.Success(emptyList<ProviderTrack>())
            override suspend fun getTrack(providerTrackId: String): Result<ProviderTrack?> {
                if (providerTrackId == "slow") gate.await()
                return Result.Success(
                    ProviderTrack(
                        providerId = "ytm",
                        providerTrackId = providerTrackId,
                        title = "Track $providerTrackId",
                        artist = "Artist",
                        streamUri = "https://cdn.example.com/$providerTrackId.mp4"
                    )
                )
            }
            override suspend fun getPlaybackCapability(track: ProviderTrack) =
                PlaybackCapability.FullPlayback("https://cdn.example.com/${track.providerTrackId}.mp4")
            override suspend fun getDownloadCapability(track: ProviderTrack) = DownloadCapability.NotDownloadable
            override suspend fun getStreamUrl(track: ProviderTrack) =
                Result.Success<String?>("https://cdn.example.com/${track.providerTrackId}.mp4")
            override suspend fun getDownloadInfo(track: ProviderTrack) = Result.Success<DownloadInfo?>(null)
        }

        val queueManager = QueueManager()
        val controller = PlaybackControllerImpl(context, queueManager, AudioSessionBroadcaster(), listOf(slowProvider), mainDispatcher, ioDispatcher)
        val mc = createThreadCheckedMediaController()
        attachController(controller, mc)

        // Empty queue is a safe no-op
        controller.playQueue(emptyList(), startIndex = 0, context = PlaybackContext.playlist(1L, "Empty"))
        assertThat(controller.playbackState.value.currentSong).isNull()

        val playlist = (0 until 40).map { idx ->
            if (idx == 5) song("s5", "Slow 5", uri = Uri.EMPTY, providerId = "ytm", providerTrackId = "slow")
            else song("s$idx", "Track $idx")
        }

        // Fire slow request at index 5, then immediately select index 12
        val slowJob = launch { controller.playQueue(playlist, startIndex = 5, context = PlaybackContext.playlist(9L, "Mix")) }
        kotlinx.coroutines.yield()
        controller.playQueue(playlist, startIndex = 12, context = PlaybackContext.playlist(9L, "Mix"))
        gate.complete(Unit)
        slowJob.join()
        awaitQueueResolutionJob(controller)

        assertThat(wrongThreadError.get()).isNull()
        assertThat(controller.playbackState.value.currentSong?.id?.value).isEqualTo("s12")
        assertThat(queueManager.currentIndex).isEqualTo(12)
        assertThat(queueManager.queue.map { it.id.value }).isEqualTo(playlist.map { it.id.value })
    }

    @Test(timeout = 20_000L)
    fun duplicateSongIds_keysAreUnique_andActiveIndexIsPreservedDuringSync() = runBlocking(mainDispatcher) {
        val dup = song("dup_id", "Repeated")
        val other = song("other_id", "Other")
        val list = listOf(dup, other, dup, other, dup)

        val rowKeys = buildPlaylistTrackKeys(list)
        assertThat(rowKeys).hasSize(5)
        assertThat(rowKeys.toSet()).hasSize(5)
        assertThat(rowKeys.all { it.startsWith("pl_song:") }).isTrue()
        assertThat(rowKeys[0]).isEqualTo("pl_song:dup_id")
        assertThat(rowKeys[2]).isEqualTo("pl_song:dup_id#1")
        assertThat(rowKeys[4]).isEqualTo("pl_song:dup_id#2")

        val recKeys = buildRecommendationKeys(list)
        assertThat(recKeys.toSet()).hasSize(5)

        val queueManager = QueueManager()
        val controller = PlaybackControllerImpl(context, queueManager, AudioSessionBroadcaster(), emptyList(), mainDispatcher, ioDispatcher)
        val mc = createThreadCheckedMediaController()
        attachController(controller, mc)

        controller.playQueue(list, startIndex = 2, context = PlaybackContext.playlist(3L, "Dups"))
        assertThat(queueManager.currentIndex).isEqualTo(2)
        controller.syncControllerQueueAroundActiveItem(mc)
        assertThat(queueManager.currentIndex).isEqualTo(2)
        assertThat(wrongThreadError.get()).isNull()
    }

    @Test
    fun playlistDetailScreen_95SongsWithDuplicates_rendersAndTopBarBackdropBlendCleanly() {
        val playlist = Playlist(id = 95L, name = "Roadtrip 95", songCount = 95)
        val songs = (0 until 95).map { idx ->
            val id = if (idx == 10) "s1" else "s$idx"
            song(id, "Track $idx", uri = Uri.parse("file:///music/$idx.mp3"))
        }

        val musicRepo = Mockito.mock(MusicRepository::class.java)
        val playbackController = Mockito.mock(PlaybackController::class.java)
        whenever(musicRepo.getPlaylists()).thenReturn(flowOf(listOf(playlist)))
        whenever(musicRepo.getSongs()).thenReturn(flowOf(songs))
        whenever(musicRepo.getPlaylistSongs(95L)).thenReturn(MutableStateFlow(songs))
        whenever(musicRepo.getFavoriteSongIds()).thenReturn(MutableStateFlow(emptySet()))

        val vm = PlaylistDetailViewModel(
            savedStateHandle = SavedStateHandle(mapOf("playlistId" to 95L)),
            getPlaylistSongsUseCase = GetPlaylistSongsUseCase(musicRepo),
            addSongToPlaylistUseCase = AddSongToPlaylistUseCase(musicRepo),
            removeSongFromPlaylistUseCase = RemoveSongFromPlaylistUseCase(musicRepo),
            playSongUseCase = PlaySongUseCase(playbackController),
            getSongsUseCase = GetSongsUseCase(musicRepo),
            setPlaylistCoverUseCase = Mockito.mock(SetPlaylistCoverUseCase::class.java),
            playbackController = playbackController,
            musicRepository = musicRepo,
            recommendationEngine = PlaylistRecommendationEngine()
        )

        val actController = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = actController.get()
        var motion by mutableStateOf(
            ReducedMotionPolicy.resolveHeroCollapseMotion(0, 0f, 600f, isReducedMotion = false)
        )

        try {
            RobolectricComposeHarness.withCompose(
                activity = activity,
                widthPx = 1080,
                heightPx = 2400,
                content = {
                    ArcluneTheme(variant = ArcluneThemeVariant.CRIMSON) {
                        androidx.compose.foundation.layout.Box {
                            CollectionAtmosphericBackdrop(
                                topColor = Color(0xFF401018),
                                accentColor = Color(0xFFB52B3B),
                                height = 380.dp,
                                artworkUri = null,
                                blendIntoParentBackdrop = true,
                                collapseMotionProvider = { motion }
                            )
                            PlaylistDetailScreen(
                                viewModel = vm,
                                currentPlayingSongId = null,
                                isPlaying = false
                            )
                            CollectionDetailTopBar(
                                title = "Roadtrip 95",
                                showTitle = motion.showStickyBar,
                                collapseMotionProvider = { motion },
                                onBack = {}
                            )
                        }
                    }
                }
            ) { pump ->
                repeat(3) { pump() }
                assertThat(activity.findAllTexts().any { it == "Roadtrip 95" }).isTrue()
                Snapshot.withMutableSnapshot {
                    motion = ReducedMotionPolicy.resolveHeroCollapseMotion(1, 0f, 600f, isReducedMotion = false)
                }
                repeat(2) { pump() }
                assertThat(activity.findAllTexts().any { it == "Roadtrip 95" }).isTrue()
            }
        } finally {
            actController.pause().stop().destroy()
        }
    }

    private fun ComponentActivity.findAllTexts(): List<String> {
        val content = findViewById<android.view.ViewGroup>(android.R.id.content)
        fun findRoot(view: android.view.View): androidx.compose.ui.node.RootForTest? {
            if (view is androidx.compose.ui.node.RootForTest) return view
            if (view is android.view.ViewGroup) {
                for (i in 0 until view.childCount) {
                    val found = findRoot(view.getChildAt(i))
                    if (found != null) return found
                }
            }
            return null
        }
        val root = checkNotNull(findRoot(content))
        val out = mutableListOf<String>()
        fun collect(node: SemanticsNode) {
            node.config.getOrNull(SemanticsProperties.Text)?.forEach { out.add(it.text) }
            node.children.forEach(::collect)
        }
        collect(root.semanticsOwner.rootSemanticsNode)
        return out
    }
}

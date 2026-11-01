package com.arclune.playback

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.domain.model.PlaybackState
import com.arclune.domain.model.Song
import com.arclune.domain.provider.MusicProvider
import com.arclune.playback.mapper.PlaybackStateMapper
import com.arclune.playback.mapper.SongMediaItemMapper
import com.arclune.playback.queue.QueueManager
import com.arclune.playback.service.ArclunePlaybackService
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private const val TAG = "PlaybackController"

/** Consecutive-error budget before auto-advance gives up on a poison queue. */
private const val MAX_CONSECUTIVE_ERROR_SKIPS = 3

@UnstableApi
@Singleton
class PlaybackControllerImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val queueManager: QueueManager,
    private val audioSessionBroadcaster: AudioSessionBroadcaster,
    providers: List<@JvmSuppressWildcards MusicProvider>,
    @Dispatcher(ArcluneDispatchers.Main) private val mainDispatcher: CoroutineDispatcher,
    @Dispatcher(ArcluneDispatchers.IO) private val ioDispatcher: CoroutineDispatcher
) : PlaybackController {

    private val songResolver = SongResolver(providers, ioDispatcher)
    private val scope = CoroutineScope(SupervisorJob() + mainDispatcher)
    private val _playbackState = MutableStateFlow(PlaybackState())
    override val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()

    private var mediaController: MediaController? = null
    private val controllerMutex = Mutex()
    private val prefs = context.getSharedPreferences("arclune_playback_prefs", Context.MODE_PRIVATE)
    private var progressTickerJob: Job? = null
    private var currentAudioSessionId: Int = 0
    // Phase 1.2: consecutive playback errors driving the bounded auto-advance.
    // Main-confined (player callbacks arrive on the application looper).
    private var consecutivePlaybackErrors = 0
    // Phase 1.2: serializes concurrent playQueue calls so overlapping play
    // requests apply in call order (newest wins) instead of racing.
    private val playQueueMutex = Mutex()

    /**
     * Phase 1.2: session-death signal. The framework invokes this when the
     * service side goes away; the cached controller is then stale forever, so
     * drop it here instead of letting every later command fail on it.
     */
    private val controllerListener = object : MediaController.Listener {
        override fun onDisconnected(controller: MediaController) {
            scope.launch { invalidateController() }
        }
    }

    init {
        // Subscribe to the in-process AudioSessionBroadcaster which receives the
        // real ExoPlayer audio session ID from the service. This is necessary
        // because MediaController does NOT forward onAudioSessionIdChanged across
        // the IPC boundary (known Media3 limitation).
        // Track whether we've seen a valid session from the broadcaster to avoid
        // treating the initial 0 emission as a session end.
        var hasSeenValidSession = false
        scope.launch {
            audioSessionBroadcaster.audioSessionId.collect { sessionId ->
                if (sessionId != 0) {
                    hasSeenValidSession = true
                    if (sessionId != currentAudioSessionId) {
                        currentAudioSessionId = sessionId
                        _playbackState.update { it.copy(audioSessionId = sessionId) }
                    }
                } else if (hasSeenValidSession && currentAudioSessionId != 0) {
                    // Only reset if we've previously seen a valid session and now get 0
                    currentAudioSessionId = 0
                    _playbackState.update { it.copy(audioSessionId = 0) }
                }
            }
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            updateStateFromPlayer(player)

            if (events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION)) {
                val mediaId = player.currentMediaItem?.mediaId
                val matchedSong = mediaId?.let { queueManager.getSongByMediaId(it) }
                if (mediaId != null) {
                    val index = queueManager.findSongIndexById(mediaId)
                    if (index >= 0) {
                        queueManager.setCurrentIndex(index)
                    }
                }
                // A transition means playback is progressing: the error streak ends.
                consecutivePlaybackErrors = 0
                _playbackState.update { it.copy(currentSong = matchedSong ?: queueManager.currentSong) }
            }

            if (events.contains(Player.EVENT_IS_PLAYING_CHANGED)) {
                if (player.isPlaying) {
                    startProgressTicker(player)
                } else {
                    stopProgressTicker()
                }
            }

            if (events.contains(Player.EVENT_AUDIO_SESSION_ID)) {
                // Fallback for providers that only dispatch via onEvents
                // Actual ID will also arrive via onAudioSessionIdChanged
            }
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            // Keep this as a secondary fallback; the primary path is AudioSessionBroadcaster.
            // This fires only if MediaController ever propagates it (not guaranteed via IPC).
            val sanitized = if (audioSessionId != android.media.AudioManager.ERROR) audioSessionId else 0
            if (sanitized == currentAudioSessionId) return
            currentAudioSessionId = sanitized
            _playbackState.update { it.copy(audioSessionId = sanitized) }
        }

        override fun onPlayerError(error: PlaybackException) {
            consecutivePlaybackErrors++
            _playbackState.update {
                it.copy(
                    isPlaying = false,
                    isBuffering = false
                )
            }
            // Phase 1.2: bound the auto-advance. A poison queue (offline box of
            // dead URLs) used to loop seek/prepare/play at error rate forever.
            if (consecutivePlaybackErrors > MAX_CONSECUTIVE_ERROR_SKIPS) {
                android.util.Log.w(TAG, "Too many consecutive playback errors; stopping auto-advance")
                return
            }
            try {
                val controller = mediaController
                if (controller?.hasNextMediaItem() == true) {
                    controller.seekToNextMediaItem()
                    controller.prepare()
                    controller.play()
                }
            } catch (e: Exception) {
                // Recovery IPCs on a dead controller throw on the callback
                // thread. Invalidate so the next command reconnects cleanly.
                android.util.Log.w(TAG, "Error recovery on unavailable controller; invalidating", e)
                scope.launch { invalidateController() }
            }
        }
    }

    private suspend fun getController(): MediaController {
        val controller = controllerMutex.withLock {
            mediaController?.let { return@withLock it }

            suspendCancellableCoroutine { continuation ->
                val sessionToken = SessionToken(
                    context,
                    ComponentName(context, ArclunePlaybackService::class.java)
                )
                val controllerFuture = MediaController.Builder(context, sessionToken)
                    .setListener(controllerListener)
                    .buildAsync()
                continuation.invokeOnCancellation { controllerFuture.cancel(false) }
                controllerFuture.addListener(
                    {
                        try {
                            val fresh = controllerFuture.get()
                            if (!continuation.isActive) {
                                // Superseded while connecting (caller cancelled):
                                // release the orphan so it never becomes a stale
                                // cached reference.
                                try {
                                    fresh.release()
                                } catch (_: Exception) {
                                }
                                return@addListener
                            }
                            mediaController = fresh
                            fresh.addListener(playerListener)
                            val persistentShuffle = prefs.getBoolean("shuffle_mode", false)
                            fresh.shuffleModeEnabled = persistentShuffle
                            // Phase 1.2: repeat, like shuffle, survives service
                            // recreation instead of silently resetting to OFF.
                            fresh.repeatMode =
                                prefs.getInt("repeat_mode", Player.REPEAT_MODE_OFF)
                            updateStateFromPlayer(fresh)
                            continuation.resume(fresh)
                        } catch (e: Exception) {
                            if (continuation.isActive) continuation.resumeWithException(e)
                        }
                    },
                    ContextCompat.getMainExecutor(context)
                )
            }
        }
        // Fresh connection only: re-feed a surviving in-process queue when the
        // new player came up empty (service recreation inside a live process).
        restoreQueueIfNeeded(controller)
        return controller
    }

    /**
     * Phase 1.2: drops a dead controller reference. The next command rebuilds
     * via [getController] (binding restarts the service when needed), so the
     * UI can never wedge permanently on a dead session.
     */
    private suspend fun invalidateController() {
        val stale = controllerMutex.withLock {
            val current = mediaController
            mediaController = null
            current
        }
        if (stale != null) {
            try {
                stale.removeListener(playerListener)
            } catch (_: Exception) {
            }
            try {
                stale.release()
            } catch (_: Exception) {
            }
        }
    }

    private suspend fun currentController(): MediaController? =
        controllerMutex.withLock { mediaController }

    /**
     * Phase 1.2 restore trigger: the app process (and its queue) survived but
     * the player is a fresh empty instance — exactly the service-recreation
     * shape. Pure predicate, unit-tested.
     */
    internal fun shouldRestorePlaybackQueue(mediaItemCount: Int): Boolean =
        queueManager.size > 0 && mediaItemCount == 0

    private suspend fun restoreQueueIfNeeded(controller: MediaController) {
        if (!shouldRestorePlaybackQueue(controller.mediaItemCount)) return
        try {
            val songs = queueManager.queue
            if (songs.isEmpty()) return
            val currentId = _playbackState.value.currentSong?.id?.value
            val startIndex = (currentId?.let { queueManager.findSongIndexById(it) }
                ?.takeIf { it >= 0 } ?: 0).coerceIn(0, songs.lastIndex)
            val savedPosition = _playbackState.value.currentPositionMs.coerceAtLeast(0L)
            val mediaItems = withContext(ioDispatcher) {
                songs.map { SongMediaItemMapper.toMediaItem(it) }
            }
            // Re-check: a concurrent play may have populated the player first.
            if (!shouldRestorePlaybackQueue(controller.mediaItemCount)) return
            queueManager.setCurrentIndex(startIndex)
            controller.setMediaItems(mediaItems, startIndex, savedPosition)
            controller.prepare()
            consecutivePlaybackErrors = 0
            // Restored paused at the last known position: honest state, and no
            // audio starts without an explicit user action after a service death.
            _playbackState.update { it.copy(isPlaying = false, currentPositionMs = savedPosition) }
            android.util.Log.d(TAG, "Restored ${songs.size} queue items at index $startIndex after service recreation")
        } catch (e: Exception) {
            android.util.Log.w(TAG, "Queue restore failed; invalidating controller", e)
            invalidateController()
        }
    }

    private fun updateStateFromPlayer(player: Player) {
        val currentSong = queueManager.currentSong
        val base = PlaybackStateMapper.map(player, currentSong)
        _playbackState.value = base.copy(audioSessionId = currentAudioSessionId)
    }

    private fun startProgressTicker(player: Player) {
        progressTickerJob?.cancel()
        progressTickerJob = scope.launch {
            while (isActive && player.isPlaying) {
                _playbackState.update {
                    it.copy(
                        currentPositionMs = player.currentPosition.coerceAtLeast(0L),
                        durationMs = if (player.duration > 0) player.duration else it.durationMs
                    )
                }
                delay(50L)
            }
        }
    }

    private fun stopProgressTicker() {
        progressTickerJob?.cancel()
        progressTickerJob = null
    }

    override suspend fun play(song: Song) {
        playQueue(listOf(song), 0)
    }

    override suspend fun playQueue(songs: List<Song>, startIndex: Int) {
        if (songs.isEmpty()) return
        // Phase 1.2: serialize overlapping play requests so rapid taps apply
        // in call order (newest wins) instead of interleaving queue/prepare.
        playQueueMutex.withLock {
            // Resolve any saved provider tracks to get playable URIs
            val resolvedSongs = songResolver.resolveQueue(songs)
            val playableSongs = resolvedSongs.filter { it.uri != android.net.Uri.EMPTY }
            if (playableSongs.isEmpty()) {
                android.util.Log.w(TAG, "No playable songs in queue (all have empty URIs)")
                return
            }
            val targetSong = resolvedSongs[startIndex.coerceIn(0, resolvedSongs.lastIndex)]
            val safeStartIndex = playableSongs.indexOfFirst { it.id == targetSong.id }.takeIf { it >= 0 } ?: 0

            // Phase 1.1: MediaItem mapping allocates a Bundle + extras per item.
            // For large queues that is 50-150ms of CPU — build it off Main and
            // enter the Main block only for the controller IPC sequence.
            val mediaItems = withContext(ioDispatcher) {
                playableSongs.map { SongMediaItemMapper.toMediaItem(it) }
            }
            withContext(mainDispatcher) {
                val controller = getController()
                queueManager.setQueue(playableSongs, safeStartIndex)

                controller.setMediaItems(mediaItems, safeStartIndex, 0L)
                controller.prepare()
                controller.play()
                consecutivePlaybackErrors = 0

                _playbackState.update {
                    it.copy(
                        currentSong = playableSongs[safeStartIndex],
                        isPlaying = true
                    )
                }
            }
        }
    }

    override fun pause() {
        scope.launch {
            try {
                currentController()?.pause()
            } catch (e: Exception) {
                // Dead binder on a stale controller must never crash playback
                // commands; drop the reference so the next one reconnects.
                android.util.Log.w(TAG, "pause: controller unavailable, invalidating", e)
                invalidateController()
            }
        }
    }

    override fun resume() {
        scope.launch {
            try {
                currentController()?.play()
            } catch (e: Exception) {
                android.util.Log.w(TAG, "resume: controller unavailable, invalidating", e)
                invalidateController()
            }
        }
    }

    override fun seekTo(positionMs: Long) {
        scope.launch {
            try {
                val controller = currentController() ?: return@launch
                controller.seekTo(positionMs.coerceAtLeast(0L))
                _playbackState.update { it.copy(currentPositionMs = positionMs) }
            } catch (e: Exception) {
                android.util.Log.w(TAG, "seekTo: controller unavailable, invalidating", e)
                invalidateController()
            }
        }
    }

    override fun skipNext() {
        scope.launch {
            try {
                val controller = currentController() ?: return@launch
                if (controller.hasNextMediaItem()) {
                    controller.seekToNextMediaItem()
                } else if (controller.shuffleModeEnabled && controller.mediaItemCount > 1) {
                    // When shuffle mode is enabled and at end of queue, pick a random next track
                    val currentIndex = controller.currentMediaItemIndex
                    val nextRandomIndex = (0 until controller.mediaItemCount).filter { it != currentIndex }.randomOrNull()
                        ?: (0 until controller.mediaItemCount).random()
                    controller.seekTo(nextRandomIndex, 0L)
                } else if (controller.repeatMode == Player.REPEAT_MODE_ALL && controller.mediaItemCount > 0) {
                    controller.seekTo(0, 0L)
                }
            } catch (e: Exception) {
                android.util.Log.w(TAG, "skipNext: controller unavailable, invalidating", e)
                invalidateController()
            }
        }
    }

    override fun skipPrevious() {
        scope.launch {
            try {
                val controller = currentController() ?: return@launch
                if (controller.currentPosition > 3000L) {
                    controller.seekTo(0L)
                } else if (controller.hasPreviousMediaItem()) {
                    controller.seekToPreviousMediaItem()
                } else {
                    controller.seekTo(0L)
                }
            } catch (e: Exception) {
                android.util.Log.w(TAG, "skipPrevious: controller unavailable, invalidating", e)
                invalidateController()
            }
        }
    }

    // Phase 1.1: getController() throws when the service connection fails
    // (cold start race, dead service). These fire-and-forget launches run on
    // a SupervisorJob scope, so a throw here used to crash the process on a
    // routine Shuffle tap. Swallow-and-log: playback state simply stays put.
    override fun toggleShuffle() {
        scope.launch {
            try {
                val controller = mediaController ?: getController()
                val newShuffle = !controller.shuffleModeEnabled
                controller.shuffleModeEnabled = newShuffle
                prefs.edit().putBoolean("shuffle_mode", newShuffle).apply()
                updateStateFromPlayer(controller)
            } catch (e: Exception) {
                android.util.Log.w(TAG, "toggleShuffle: controller unavailable", e)
                invalidateController()
            }
        }
    }

    override fun setShuffleModeEnabled(enabled: Boolean) {
        scope.launch {
            try {
                val controller = mediaController ?: getController()
                controller.shuffleModeEnabled = enabled
                prefs.edit().putBoolean("shuffle_mode", enabled).apply()
                updateStateFromPlayer(controller)
            } catch (e: Exception) {
                android.util.Log.w(TAG, "setShuffleModeEnabled: controller unavailable", e)
                invalidateController()
            }
        }
    }

    override fun cycleRepeatMode() {
        scope.launch {
            try {
                val controller = currentController() ?: return@launch
                val nextMode = when (controller.repeatMode) {
                    Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                    Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                    Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_OFF
                    else -> Player.REPEAT_MODE_OFF
                }
                controller.repeatMode = nextMode
                // Phase 1.2: persist like shuffle so recreation restores it.
                prefs.edit().putInt("repeat_mode", nextMode).apply()
                updateStateFromPlayer(controller)
            } catch (e: Exception) {
                android.util.Log.w(TAG, "cycleRepeatMode: controller unavailable, invalidating", e)
                invalidateController()
            }
        }
    }
}

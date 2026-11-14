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
import com.arclune.data.db.PlaybackSessionEntity
import com.arclune.domain.model.PlaybackState
import com.arclune.domain.model.RepeatMode
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.repository.ActivityStatsRepository
import com.arclune.playback.mapper.PlaybackStateMapper
import com.arclune.playback.mapper.SongMediaItemMapper
import com.arclune.playback.queue.QueueManager
import com.arclune.playback.service.ArclunePlaybackService
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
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
private const val TRACE_TAG = "ARCLUNE_PLAYBACK_TRACE"

/** Consecutive-error budget before auto-advance gives up on a poison queue. */
private const val MAX_CONSECUTIVE_ERROR_SKIPS = 3

@UnstableApi
@Singleton
class PlaybackControllerImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val queueManager: QueueManager,
    private val audioSessionBroadcaster: AudioSessionBroadcaster,
    providers: List<@JvmSuppressWildcards MusicProvider>,
    private val activityStatsRepository: ActivityStatsRepository,
    @Dispatcher(ArcluneDispatchers.Main) private val mainDispatcher: CoroutineDispatcher,
    @Dispatcher(ArcluneDispatchers.IO) private val ioDispatcher: CoroutineDispatcher
) : PlaybackController {

    // Backward-compatible secondary constructor for unit tests
    constructor(
        context: Context,
        queueManager: QueueManager,
        audioSessionBroadcaster: AudioSessionBroadcaster,
        providers: List<MusicProvider>,
        mainDispatcher: CoroutineDispatcher,
        ioDispatcher: CoroutineDispatcher
    ) : this(
        context = context,
        queueManager = queueManager,
        audioSessionBroadcaster = audioSessionBroadcaster,
        providers = providers,
        activityStatsRepository = object : ActivityStatsRepository {
            override fun observeInsights(period: com.arclune.domain.model.ActivityPeriod) =
                kotlinx.coroutines.flow.emptyFlow<com.arclune.domain.model.ListeningInsights>()
            override suspend fun recordPlaybackSession(session: PlaybackSessionEntity): Long = 0L
            override suspend fun recordAppUsageSession(session: com.arclune.data.db.AppUsageSessionEntity): Long = 0L
        },
        mainDispatcher = mainDispatcher,
        ioDispatcher = ioDispatcher
    )

    private val songResolver = SongResolver(providers, ioDispatcher)
    private val preloadManager = com.arclune.playback.preload.PreloadManager(songResolver, ioDispatcher)
    private val scope = CoroutineScope(SupervisorJob() + mainDispatcher)
    private val _playbackState = MutableStateFlow(PlaybackState())
    override val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()
    override val queueFlow: StateFlow<List<Song>> = queueManager.queueFlow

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
    private var queueResolutionJob: Job? = null
    private val activePlayRequestId = java.util.concurrent.atomic.AtomicLong(0L)

    // Listening session tracking & persistent statistics (Phase 6.5)
    private var currentPlaylistId: Long? = null
    private var activeSessionSong: Song? = null
    private var activeSessionPlaylistId: Long? = null
    private var activeSessionStartTime: Long = 0L
    private var activeSessionListenedMs: Long = 0L
    private var lastPlayTimestamp: Long = 0L
    private var activeSessionRecordId: Long? = null
    private var lastFlushTimeMs: Long = 0L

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

        // Phase 10B: Pre-warm MediaController connection so IPC binder is ready before first user tap
        scope.launch {
            try {
                getController()
            } catch (_: Exception) {
            }
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            updateStateFromPlayer(player)

            if (events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION)) {
                // Transitioning tracks: flush existing session if any
                val now = System.currentTimeMillis()
                if (lastPlayTimestamp > 0L) {
                    activeSessionListenedMs += (now - lastPlayTimestamp)
                    lastPlayTimestamp = if (player.isPlaying) now else 0L
                }
                flushActivePlaybackSession(final = true)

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
                val newSong = matchedSong ?: queueManager.currentSong
                _playbackState.update { it.copy(currentSong = newSong) }
                android.util.Log.i(TRACE_TAG, "TRACK_TRANSITION mediaId=$mediaId title=\"${newSong?.title}\"")

                // Schedule preload for subsequent tracks
                preloadManager.schedulePreload(queueManager.queue, queueManager.currentIndex)

                // Initialize new playback session
                activeSessionSong = newSong
                activeSessionPlaylistId = currentPlaylistId
                activeSessionStartTime = now
                activeSessionListenedMs = 0L
                activeSessionRecordId = null
                lastFlushTimeMs = now
                if (player.isPlaying) {
                    lastPlayTimestamp = now
                }
            }

            if (events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED)) {
                when (player.playbackState) {
                    Player.STATE_BUFFERING -> android.util.Log.i(TRACE_TAG, "PLAYER_BUFFERING")
                    Player.STATE_READY -> android.util.Log.i(TRACE_TAG, "PLAYER_READY isPlaying=${player.isPlaying}")
                    Player.STATE_ENDED -> {
                        android.util.Log.i(TRACE_TAG, "PLAYER_ENDED")
                        if (player.shuffleModeEnabled || queueManager.isShuffleEnabled || player.repeatMode != Player.REPEAT_MODE_OFF) {
                            skipNext()
                        }
                    }
                }
            }

            if (events.contains(Player.EVENT_IS_PLAYING_CHANGED)) {
                android.util.Log.i(TRACE_TAG, "ACTUAL_PLAYING=${player.isPlaying} position=${player.currentPosition}ms")
                val now = System.currentTimeMillis()
                if (player.isPlaying) {
                    lastPlayTimestamp = now
                    if (activeSessionSong == null) {
                        activeSessionSong = queueManager.currentSong
                        activeSessionPlaylistId = currentPlaylistId
                        activeSessionStartTime = now
                        activeSessionListenedMs = 0L
                        activeSessionRecordId = null
                        lastFlushTimeMs = now
                    }
                    startProgressTicker(player)
                } else {
                    if (lastPlayTimestamp > 0L) {
                        activeSessionListenedMs += (now - lastPlayTimestamp)
                        lastPlayTimestamp = 0L
                    }
                    stopProgressTicker()
                    flushActivePlaybackSession(final = false)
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
                            queueManager.setShuffleModeEnabled(persistentShuffle)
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
        val now = System.currentTimeMillis()
        if (lastPlayTimestamp > 0L) {
            activeSessionListenedMs += (now - lastPlayTimestamp)
            lastPlayTimestamp = 0L
        }
        flushActivePlaybackSession(final = false)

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
                val now = System.currentTimeMillis()
                if (lastPlayTimestamp > 0L) {
                    val delta = now - lastPlayTimestamp
                    activeSessionListenedMs += delta
                }
                lastPlayTimestamp = now

                // Periodic flush every 5 seconds
                if (now - lastFlushTimeMs >= 5000L) {
                    lastFlushTimeMs = now
                    flushActivePlaybackSession(final = false)
                }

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

    private fun flushActivePlaybackSession(final: Boolean = false) {
        val song = activeSessionSong ?: return
        if (song.source == SongSource.PREVIEW) {
            if (final) {
                activeSessionSong = null
                activeSessionRecordId = null
                activeSessionListenedMs = 0L
            }
            return
        }

        val listened = activeSessionListenedMs
        // Do not record transient skips less than 1 second
        if (listened < 1000L) {
            if (final) {
                activeSessionSong = null
                activeSessionRecordId = null
                activeSessionListenedMs = 0L
            }
            return
        }

        val duration = if (song.durationMs > 0) song.durationMs else _playbackState.value.durationMs
        val isQualifying = if (duration in 1..29_999L) {
            listened >= (duration * 0.8).toLong()
        } else {
            listened >= 30_000L
        }

        val sessionEntity = PlaybackSessionEntity(
            id = activeSessionRecordId ?: 0L,
            songId = song.id.value,
            title = song.title,
            artist = song.artist,
            album = song.album,
            artworkUri = song.artworkUri?.toString(),
            playlistId = activeSessionPlaylistId,
            playedAt = activeSessionStartTime,
            durationMs = duration,
            listenedMs = listened,
            isQualifyingPlay = isQualifying
        )

        scope.launch(ioDispatcher) {
            try {
                val recordId = activityStatsRepository.recordPlaybackSession(sessionEntity)
                if (activeSessionRecordId == null && recordId > 0L) {
                    activeSessionRecordId = recordId
                }
            } catch (e: Exception) {
                android.util.Log.w(TAG, "Error recording playback session", e)
            }
        }

        if (final) {
            activeSessionSong = null
            activeSessionRecordId = null
            activeSessionListenedMs = 0L
        }
    }

    override suspend fun play(song: Song) {
        playQueue(listOf(song), 0, null)
    }

    override suspend fun playQueue(songs: List<Song>, startIndex: Int) {
        playQueue(songs, startIndex, null)
    }

    override suspend fun playQueue(songs: List<Song>, startIndex: Int, playlistId: Long?) {
        if (songs.isEmpty()) return
        currentPlaylistId = playlistId
        activeSessionPlaylistId = playlistId

        val requestId = activePlayRequestId.incrementAndGet()
        queueResolutionJob?.cancel()

        val safeIndex = startIndex.coerceIn(0, songs.lastIndex)
        val targetSong = songs[safeIndex]
        val t0 = System.currentTimeMillis()
        android.util.Log.i(TRACE_TAG, "[$requestId] REQUEST_CREATED songId=${targetSong.id.value} title=\"${targetSong.title}\" safeIndex=$safeIndex totalQueue=${songs.size}")

        // Check if target was pre-resolved
        val preloadedTarget = preloadManager.getResolved(targetSong)

        // Phase 10B/10D: Target-first playback resolution.
        // Resolve ONLY the target song immediately off Main thread so audio starts in <350ms.
        android.util.Log.i(TRACE_TAG, "[$requestId] RESOLVER_STARTED target=\"${targetSong.title}\"")
        val resolverT0 = System.currentTimeMillis()
        val resolvedTarget = if (preloadedTarget.uri != android.net.Uri.EMPTY) {
            preloadedTarget
        } else {
            withContext(ioDispatcher) {
                try {
                    songResolver.resolve(targetSong)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    targetSong
                }
            }
        }
        android.util.Log.i(TRACE_TAG, "[$requestId] RESOLVER_COMPLETED in ${System.currentTimeMillis() - resolverT0}ms uri=${resolvedTarget.uri}")

        // Stale check: if another tap superseded this while resolving target, abort.
        if (requestId != activePlayRequestId.get()) return

        if (resolvedTarget.uri == android.net.Uri.EMPTY) {
            android.util.Log.w(TAG, "Target song has empty URI and cannot be played: ${targetSong.id}")
            return
        }

        val queueSongs = songs.toMutableList()
        queueSongs[safeIndex] = resolvedTarget

        // Check if all songs are already playable (e.g. local storage or pre-downloaded)
        val allPlayable = queueSongs.all { it.uri != android.net.Uri.EMPTY && !it.isSavedProviderTrack }

        val targetMediaItem = withContext(ioDispatcher) {
            SongMediaItemMapper.toMediaItem(resolvedTarget)
        }

        playQueueMutex.withLock {
            if (requestId != activePlayRequestId.get()) return@withLock

            withContext(mainDispatcher) {
                val controller = getController()
                android.util.Log.i(TRACE_TAG, "[$requestId] CONTROLLER_ACQUIRED in ${System.currentTimeMillis() - t0}ms")
                val persistentShuffle = prefs.getBoolean("shuffle_mode", false)
                queueManager.setQueue(queueSongs, safeIndex, persistentShuffle)

                if (allPlayable && queueSongs.size <= 25) {
                    val allMediaItems = withContext(ioDispatcher) {
                        queueSongs.map { SongMediaItemMapper.toMediaItem(it) }
                    }
                    controller.setMediaItems(allMediaItems, safeIndex, 0L)
                } else {
                    // Fast path: pass target item immediately to start playback right now
                    controller.setMediaItem(targetMediaItem, 0L)
                }

                controller.prepare()
                controller.play()
                consecutivePlaybackErrors = 0

                _playbackState.update {
                    it.copy(
                        currentSong = resolvedTarget,
                        isPlaying = true
                    )
                }

                android.util.Log.i(TRACE_TAG, "[$requestId] MEDIA_ITEM_SUBMITTED & PLAYING totalElapsed=${System.currentTimeMillis() - t0}ms")

                val now = System.currentTimeMillis()
                activeSessionSong = resolvedTarget
                activeSessionPlaylistId = playlistId
                activeSessionStartTime = now
                activeSessionListenedMs = 0L
                activeSessionRecordId = null
                lastPlayTimestamp = now
                lastFlushTimeMs = now

                // Start bounded 3-track ahead preloading
                preloadManager.schedulePreload(queueManager.queue, queueManager.currentIndex)
            }
        }

        // Background queue resolution: if other songs need stream resolution or queue is large,
        // resolve and populate them asynchronously without holding any lock or blocking playback.
        if ((!allPlayable || queueSongs.size > 25) && queueSongs.size > 1) {
            queueResolutionJob = scope.launch(ioDispatcher) {
                // Priority order: next song (safeIndex + 1), then previous (safeIndex - 1), then remainder
                val indicesToResolve = mutableListOf<Int>()
                if (safeIndex + 1 < queueSongs.size) indicesToResolve.add(safeIndex + 1)
                if (safeIndex - 1 >= 0) indicesToResolve.add(safeIndex - 1)
                for (i in queueSongs.indices) {
                    if (i != safeIndex && !indicesToResolve.contains(i)) {
                        indicesToResolve.add(i)
                    }
                }

                for (idx in indicesToResolve) {
                    if (!isActive || requestId != activePlayRequestId.get()) break
                    val rawSong = queueSongs[idx]
                    val preloaded = preloadManager.getResolved(rawSong)
                    if (preloaded.uri != android.net.Uri.EMPTY) {
                        queueSongs[idx] = preloaded
                    } else if (rawSong.uri == android.net.Uri.EMPTY || rawSong.isSavedProviderTrack) {
                        val resolved = try {
                            songResolver.resolve(rawSong)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            rawSong
                        }
                        if (!isActive || requestId != activePlayRequestId.get()) break
                        queueSongs[idx] = resolved
                    }
                }

                if (!isActive || requestId != activePlayRequestId.get()) return@launch

                val playableQueue = queueSongs.filter { it.uri != android.net.Uri.EMPTY }
                val resolvedMediaItems = playableQueue.map { SongMediaItemMapper.toMediaItem(it) }
                val newSafeIndex = playableQueue.indexOfFirst { it.id == resolvedTarget.id }.takeIf { it >= 0 } ?: 0

                withContext(mainDispatcher) {
                    if (!isActive || requestId != activePlayRequestId.get()) return@withContext
                    val controller = currentController() ?: return@withContext
                    val persistentShuffle = prefs.getBoolean("shuffle_mode", false)
                    queueManager.setQueue(playableQueue, newSafeIndex, persistentShuffle)
                    // Phase 10D fix: preserve current playing item and position
                    val currentPos = controller.currentPosition.coerceAtLeast(0L)
                    controller.setMediaItems(resolvedMediaItems, newSafeIndex, currentPos)
                    android.util.Log.i(TRACE_TAG, "[$requestId] QUEUE_RESOLVED items=${resolvedMediaItems.size} index=$newSafeIndex pos=${currentPos}ms")
                    preloadManager.schedulePreload(playableQueue, newSafeIndex)
                }
            }
        }
    }

    override fun setPlaylistAttribution(playlistId: Long?) {
        currentPlaylistId = playlistId
        activeSessionPlaylistId = playlistId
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
                val isShuffle = controller.shuffleModeEnabled || queueManager.isShuffleEnabled
                if (isShuffle) {
                    val repeatMode = when (controller.repeatMode) {
                        Player.REPEAT_MODE_ONE -> RepeatMode.REPEAT_ONE
                        Player.REPEAT_MODE_ALL -> RepeatMode.REPEAT_ALL
                        else -> RepeatMode.OFF
                    }
                    val nextSong = queueManager.getNextSong(repeatMode)
                    if (nextSong != null) {
                        val targetIndex = (0 until controller.mediaItemCount).firstOrNull { i ->
                            controller.getMediaItemAt(i).mediaId == nextSong.id.value
                        }
                        if (targetIndex != null) {
                            controller.seekTo(targetIndex, 0L)
                            controller.play()
                        } else {
                            val preloaded = preloadManager.getResolved(nextSong)
                            val resolvedNext = if (preloaded.uri != android.net.Uri.EMPTY) {
                                preloaded
                            } else {
                                withContext(ioDispatcher) {
                                    try {
                                        songResolver.resolve(nextSong)
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (_: Exception) {
                                        nextSong
                                    }
                                }
                            }
                            if (resolvedNext.uri != android.net.Uri.EMPTY) {
                                val mediaItem = withContext(ioDispatcher) { SongMediaItemMapper.toMediaItem(resolvedNext) }
                                controller.addMediaItem(mediaItem)
                                controller.seekTo(controller.mediaItemCount - 1, 0L)
                                controller.play()
                            } else if (controller.hasNextMediaItem()) {
                                controller.seekToNextMediaItem()
                            }
                        }
                        _playbackState.update { it.copy(currentSong = nextSong) }
                        preloadManager.schedulePreload(queueManager.queue, queueManager.currentIndex)
                        return@launch
                    }
                }
                if (controller.hasNextMediaItem()) {
                    controller.seekToNextMediaItem()
                } else if (controller.repeatMode == Player.REPEAT_MODE_ALL && controller.mediaItemCount > 0) {
                    controller.seekTo(0, 0L)
                }
                preloadManager.schedulePreload(queueManager.queue, queueManager.currentIndex)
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
                    return@launch
                }
                val isShuffle = controller.shuffleModeEnabled || queueManager.isShuffleEnabled
                if (isShuffle) {
                    val repeatMode = when (controller.repeatMode) {
                        Player.REPEAT_MODE_ONE -> RepeatMode.REPEAT_ONE
                        Player.REPEAT_MODE_ALL -> RepeatMode.REPEAT_ALL
                        else -> RepeatMode.OFF
                    }
                    val prevSong = queueManager.getPreviousSong(controller.currentPosition, repeatMode)
                    if (prevSong != null) {
                        val targetIndex = (0 until controller.mediaItemCount).firstOrNull { i ->
                            controller.getMediaItemAt(i).mediaId == prevSong.id.value
                        }
                        if (targetIndex != null) {
                            controller.seekTo(targetIndex, 0L)
                            controller.play()
                        } else {
                            val resolvedPrev = withContext(ioDispatcher) {
                                try {
                                    songResolver.resolve(prevSong)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                    prevSong
                                }
                            }
                            if (resolvedPrev.uri != android.net.Uri.EMPTY) {
                                val mediaItem = withContext(ioDispatcher) { SongMediaItemMapper.toMediaItem(resolvedPrev) }
                                controller.addMediaItem(0, mediaItem)
                                controller.seekTo(0, 0L)
                                controller.play()
                            } else if (controller.hasPreviousMediaItem()) {
                                controller.seekToPreviousMediaItem()
                            } else {
                                controller.seekTo(0L)
                            }
                        }
                        _playbackState.update { it.copy(currentSong = prevSong) }
                        return@launch
                    }
                }
                if (controller.hasPreviousMediaItem()) {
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
                queueManager.setShuffleModeEnabled(newShuffle)
                prefs.edit().putBoolean("shuffle_mode", newShuffle).apply()
                updateStateFromPlayer(controller)
                preloadManager.schedulePreload(queueManager.queue, queueManager.currentIndex)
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
                queueManager.setShuffleModeEnabled(enabled)
                prefs.edit().putBoolean("shuffle_mode", enabled).apply()
                updateStateFromPlayer(controller)
                preloadManager.schedulePreload(queueManager.queue, queueManager.currentIndex)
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

    override fun playQueueIndex(index: Int) {
        scope.launch {
            try {
                val controller = currentController() ?: return@launch
                if (index in 0 until controller.mediaItemCount) {
                    queueManager.setCurrentIndex(index)
                    controller.seekToDefaultPosition(index)
                    controller.play()
                    updateStateFromPlayer(controller)
                    preloadManager.schedulePreload(queueManager.queue, index)
                }
            } catch (e: Exception) {
                android.util.Log.w(TAG, "playQueueIndex: controller unavailable", e)
                invalidateController()
            }
        }
    }

    override fun removeQueueItem(index: Int) {
        scope.launch {
            try {
                val controller = currentController()
                if (controller != null && index in 0 until controller.mediaItemCount) {
                    controller.removeMediaItem(index)
                }
                queueManager.removeAt(index)
                preloadManager.schedulePreload(queueManager.queue, queueManager.currentIndex)
            } catch (e: Exception) {
                android.util.Log.w(TAG, "removeQueueItem: error", e)
            }
        }
    }

    override fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        scope.launch {
            try {
                val controller = currentController()
                if (controller != null && fromIndex in 0 until controller.mediaItemCount && toIndex in 0 until controller.mediaItemCount) {
                    controller.moveMediaItem(fromIndex, toIndex)
                }
                queueManager.move(fromIndex, toIndex)
                preloadManager.schedulePreload(queueManager.queue, queueManager.currentIndex)
            } catch (e: Exception) {
                android.util.Log.w(TAG, "moveQueueItem: error", e)
            }
        }
    }

    override fun clearQueue() {
        val now = System.currentTimeMillis()
        if (lastPlayTimestamp > 0L) {
            activeSessionListenedMs += (now - lastPlayTimestamp)
            lastPlayTimestamp = 0L
        }
        flushActivePlaybackSession(final = true)
        preloadManager.invalidate()

        scope.launch {
            try {
                val controller = currentController()
                controller?.clearMediaItems()
                queueManager.clear()
                _playbackState.update { it.copy(currentSong = null, isPlaying = false) }
            } catch (e: Exception) {
                android.util.Log.w(TAG, "clearQueue: error", e)
            }
        }
    }
}

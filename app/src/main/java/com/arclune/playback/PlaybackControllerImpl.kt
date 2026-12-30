package com.arclune.playback

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import coil.Coil
import coil.memory.MemoryCache
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.arclune.ui.components.ARTWORK_CAROUSEL_SIZE_PX
import com.arclune.ui.components.ARTWORK_THUMBNAIL_SIZE_PX
import com.arclune.ui.components.artworkMemoryCacheKey
import java.io.ByteArrayOutputStream
import androidx.core.content.ContextCompat
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.core.util.SeekPositionReconciler
import com.arclune.data.db.PlaybackSessionEntity
import com.arclune.domain.model.PlaybackContext
import com.arclune.domain.model.PlaybackContextType
import com.arclune.domain.model.PlaybackError
import com.arclune.domain.model.PlaybackFailureCategory
import com.arclune.domain.model.PlaybackLifecycleState
import com.arclune.domain.model.PlaybackState
import com.arclune.domain.model.RepeatMode
import com.arclune.domain.model.ShuffleState
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.repository.ActivityStatsRepository
import com.arclune.playback.mapper.PlaybackStateMapper
import com.arclune.playback.mapper.SongMediaItemMapper
import com.arclune.playback.queue.QueueManager
import com.arclune.playback.queue.SingleSongQueuePopulator
import com.arclune.playback.service.ArclunePlaybackService
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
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
private const val TRACE_TAG = "ARCLUNE_PLAYBACK_TRACE"

/** Consecutive-error budget before auto-advance gives up on a poison queue. */
private const val MAX_CONSECUTIVE_ERROR_SKIPS = 3

@UnstableApi
@Singleton
class PlaybackControllerImpl internal constructor(
    private val context: Context,
    private val queueManager: QueueManager,
    private val audioSessionBroadcaster: AudioSessionBroadcaster,
    providers: List<@JvmSuppressWildcards MusicProvider>,
    private val activityStatsRepository: ActivityStatsRepository,
    private val mainDispatcher: CoroutineDispatcher,
    private val ioDispatcher: CoroutineDispatcher,
    internal var singleSongQueuePopulator: SingleSongQueuePopulator?,
    private val streamCacheManager: com.arclune.playback.cache.PlaybackStreamCacheManager? = null,
    @Suppress("UNUSED_PARAMETER") marker: Unit
) : PlaybackController {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        queueManager: QueueManager,
        audioSessionBroadcaster: AudioSessionBroadcaster,
        providers: List<@JvmSuppressWildcards MusicProvider>,
        activityStatsRepository: ActivityStatsRepository,
        singleSongQueuePopulator: SingleSongQueuePopulator,
        streamCacheManager: com.arclune.playback.cache.PlaybackStreamCacheManager,
        @Dispatcher(ArcluneDispatchers.Main) mainDispatcher: CoroutineDispatcher,
        @Dispatcher(ArcluneDispatchers.IO) ioDispatcher: CoroutineDispatcher
    ) : this(
        context = context,
        queueManager = queueManager,
        audioSessionBroadcaster = audioSessionBroadcaster,
        providers = providers,
        activityStatsRepository = activityStatsRepository,
        mainDispatcher = mainDispatcher,
        ioDispatcher = ioDispatcher,
        singleSongQueuePopulator = singleSongQueuePopulator as SingleSongQueuePopulator?,
        streamCacheManager = streamCacheManager,
        marker = Unit
    )

    // Backward-compatible constructors for unit tests
    constructor(
        context: Context,
        queueManager: QueueManager,
        audioSessionBroadcaster: AudioSessionBroadcaster,
        providers: List<MusicProvider>,
        activityStatsRepository: ActivityStatsRepository,
        mainDispatcher: CoroutineDispatcher,
        ioDispatcher: CoroutineDispatcher
    ) : this(
        context = context,
        queueManager = queueManager,
        audioSessionBroadcaster = audioSessionBroadcaster,
        providers = providers,
        activityStatsRepository = activityStatsRepository,
        mainDispatcher = mainDispatcher,
        ioDispatcher = ioDispatcher,
        singleSongQueuePopulator = null,
        marker = Unit
    )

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
        ioDispatcher = ioDispatcher,
        singleSongQueuePopulator = null,
        marker = Unit
    )

    private val songResolver = SongResolver(providers, ioDispatcher)
    private val preloadManager = if (streamCacheManager != null) {
        com.arclune.playback.preload.PreloadManager(songResolver, ioDispatcher, context, streamCacheManager)
    } else {
        com.arclune.playback.preload.PreloadManager(songResolver, ioDispatcher, context)
    }
    private val scope = CoroutineScope(SupervisorJob() + mainDispatcher)
    private val _playbackState = MutableStateFlow(PlaybackState())
    override val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()
    private val _playbackContext = MutableStateFlow(PlaybackContext.None)
    override val playbackContextFlow: StateFlow<PlaybackContext> = _playbackContext.asStateFlow()
    override val queueFlow: StateFlow<List<Song>> = queueManager.queueFlow

    private var mediaController: MediaController? = null
    private val controllerMutex = Mutex()
    private val prefs = context.getSharedPreferences("arclune_playback_prefs", Context.MODE_PRIVATE)
    private var progressTickerJob: Job? = null
    private val sessionFlushLock = Any()
    private var sessionFlushJob: Job? = null
    private var currentAudioSessionId: Int = 0
    // Phase 1.2: consecutive playback errors driving the bounded auto-advance.
    // Main-confined (player callbacks arrive on the application looper).
    private var consecutivePlaybackErrors = 0
    private var explicitTargetAwaitingReady = false
    private var lastStreamRefreshMediaId: String? = null
    // Phase 1.2 / 2F.1: serializes concurrent playback commits so overlapping
    // requests apply in call order (newest wins) instead of racing.
    private val playQueueMutex = Mutex()
    private val requestLock = Any()
    private var activeRequestJob: Job? = null
    private var queueResolutionJob: Job? = null
    private var recommendationJob: Job? = null
    private var artworkEnrichmentJob: Job? = null
    private val activePlayRequestId = java.util.concurrent.atomic.AtomicLong(0L)
    private val contextGenerationCounter = java.util.concurrent.atomic.AtomicLong(0L)
    override val contextGeneration: Long
        get() = contextGenerationCounter.get()
    internal var seekReconciler = SeekPositionReconciler()

    // Test-overridable hooks for verifying non-blocking artwork decoupling without real Coil/network IO.
    internal var cachedArtworkBytesProvider: (Uri?) -> ByteArray? = ::resolveCachedArtworkBytes
    internal var asyncArtworkBytesLoader: suspend (Uri?) -> ByteArray? = ::resolveArtworkBytes

    private data class RecordedPlayRequest(
        val songs: List<Song>,
        val startIndex: Int,
        val context: PlaybackContext,
        val shuffleOverride: Boolean? = null
    )
    @Volatile private var lastPlayRequest: RecordedPlayRequest? = null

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
        private var lastDiscontinuityWasSeek = false

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int
        ) {
            if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                lastDiscontinuityWasSeek = true
            }
        }

        override fun onEvents(player: Player, events: Player.Events) {
            val snapshot = _playbackState.value
            val isResolvingPending =
                snapshot.lifecycleState == PlaybackLifecycleState.RESOLVING
            val isPreparingMismatch =
                snapshot.lifecycleState == PlaybackLifecycleState.PREPARING &&
                    snapshot.pendingSong != null &&
                    player.currentMediaItem?.mediaId != snapshot.pendingSong.id.value
            val ignoreStaleTransition = isResolvingPending || isPreparingMismatch
            if (events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION) && !ignoreStaleTransition) {
                seekReconciler.clear()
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
                val newSong = matchedSong ?: queueManager.currentSong
                android.util.Log.i(TRACE_TAG, "TRACK_TRANSITION mediaId=$mediaId title=\"${newSong?.title}\"")

                // Schedule preload for subsequent tracks respecting repeat mode
                preloadManager.schedulePreload(
                    queueManager.queue,
                    queueManager.currentIndex,
                    player.repeatMode.toDomainRepeatMode()
                )

                // Flush the outgoing track before replacing activeSessionSong so final
                // seconds and qualifying-play status are never dropped on track transitions.
                if (activeSessionSong != null) {
                    if (lastPlayTimestamp > 0L) {
                        activeSessionListenedMs += (now - lastPlayTimestamp).coerceAtLeast(0L)
                        lastPlayTimestamp = 0L
                    }
                    flushActivePlaybackSession(final = true)
                }

                // Initialize new playback session
                activeSessionSong = newSong
                activeSessionPlaylistId = currentPlaylistId
                activeSessionStartTime = now
                activeSessionListenedMs = 0L
                activeSessionRecordId = null
                lastFlushTimeMs = now
                if (player.isPlaying) {
                    val activeId = player.currentMediaItem?.mediaId
                    if (activeId != null && activeId != lastStreamRefreshMediaId) {
                        lastStreamRefreshMediaId = null
                    }
                    lastPlayTimestamp = now
                }
            }

            val isSeekDiscontinuity = events.contains(Player.EVENT_POSITION_DISCONTINUITY) && lastDiscontinuityWasSeek
            lastDiscontinuityWasSeek = false
            updateStateFromPlayer(player, isSeekDiscontinuity = isSeekDiscontinuity)

            if (events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED)) {
                when (player.playbackState) {
                    Player.STATE_BUFFERING -> android.util.Log.i(TRACE_TAG, "PLAYER_BUFFERING")
                    Player.STATE_READY -> {
                        if (!ignoreStaleTransition) {
                            explicitTargetAwaitingReady = false
                            // Reset error streak only once a track genuinely becomes READY,
                            // never on EVENT_MEDIA_ITEM_TRANSITION (which defeated max skip bounds).
                            consecutivePlaybackErrors = 0
                        }
                        android.util.Log.i(TRACE_TAG, "PLAYER_READY isPlaying=${player.isPlaying}")
                    }
                    Player.STATE_ENDED -> {
                        android.util.Log.i(TRACE_TAG, "PLAYER_ENDED")
                        if (!ignoreStaleTransition) {
                            val shuffleCycleHasMore = (player.shuffleModeEnabled || queueManager.isShuffleEnabled) &&
                                queueManager.size > 1 &&
                                queueManager.currentIndex < queueManager.size - 1
                            if (player.repeatMode != Player.REPEAT_MODE_OFF || shuffleCycleHasMore) {
                                skipNext()
                            }
                        }
                    }
                }
            }

            if (events.contains(Player.EVENT_IS_PLAYING_CHANGED)) {
                android.util.Log.i(TRACE_TAG, "ACTUAL_PLAYING=${player.isPlaying} position=${player.currentPosition}ms")
                val now = System.currentTimeMillis()
                if (player.isPlaying) {
                    val activeId = player.currentMediaItem?.mediaId
                    if (activeId != null && activeId != lastStreamRefreshMediaId) {
                        lastStreamRefreshMediaId = null
                    }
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
            val currentState = _playbackState.value
            val activeMediaId = mediaController?.currentMediaItem?.mediaId
            val isPreparingMismatch =
                currentState.lifecycleState == PlaybackLifecycleState.PREPARING &&
                    currentState.pendingSong != null &&
                    activeMediaId != null &&
                    activeMediaId != currentState.pendingSong.id.value
            if (currentState.lifecycleState == PlaybackLifecycleState.RESOLVING || isPreparingMismatch) {
                // Error belongs to an already-superseded outgoing item; preserve the new selection.
                _playbackState.update { it.copy(isPlayerCurrentlyPlaying = false) }
                return
            }

            consecutivePlaybackErrors++
            val failedSong = currentState.currentSong
                ?: currentState.activePlayerSong
                ?: queueManager.currentSong

            val httpResponseCode = extractHttpStatusCode(error)
            val controller = mediaController
            if ((httpResponseCode == 403 || httpResponseCode == 410 || httpResponseCode == 416) &&
                failedSong != null &&
                controller != null &&
                lastStreamRefreshMediaId != failedSong.id.value
            ) {
                lastStreamRefreshMediaId = failedSong.id.value
                val resumePositionMs = currentState.currentPositionMs.coerceAtLeast(0L)
                preloadManager.invalidate(failedSong.id.value)
                songResolver.invalidateStreamCaches(failedSong)
                val refreshRequestId = acceptNewRequest(cancelActiveJob = true)
                publishPreparingState(refreshRequestId, failedSong)
                val refreshJob = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
                    val resolution = try {
                        withContext(ioDispatcher) {
                            if (!isCurrentRequest(refreshRequestId)) {
                                throw CancellationException("Superseded before stream refresh")
                            }
                            songResolver.resolveDetailed(failedSong.copy(uri = Uri.EMPTY))
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        SongResolutionResult.Failure(PlaybackFailureCategory.RESOLVER_ERROR, retryable = true)
                    }
                    if (!isCurrentRequest(refreshRequestId)) return@launch
                    when (resolution) {
                        is SongResolutionResult.Success -> {
                            val refreshedSong = resolution.song
                            try {
                                playQueueMutex.withLock {
                                    if (!isCurrentRequest(refreshRequestId)) return@withLock
                                    withContext(mainDispatcher) {
                                        if (!isCurrentRequest(refreshRequestId)) return@withContext
                                        val curIdx = controller.currentMediaItemIndex
                                        val refreshedItem = SongMediaItemMapper.toMediaItem(refreshedSong)
                                        if (curIdx in 0 until controller.mediaItemCount &&
                                            controller.currentMediaItem?.mediaId == failedSong.id.value
                                        ) {
                                            controller.replaceMediaItem(curIdx, refreshedItem)
                                            controller.seekTo(curIdx, resumePositionMs)
                                            controller.prepare()
                                            controller.play()
                                        } else {
                                            // Avoid wiping the whole queue with setMediaItem if index drifted.
                                            val matchIdx = (0 until controller.mediaItemCount).firstOrNull { i ->
                                                controller.getMediaItemAt(i).mediaId == failedSong.id.value
                                            }
                                            if (matchIdx != null) {
                                                controller.replaceMediaItem(matchIdx, refreshedItem)
                                                controller.seekTo(matchIdx, resumePositionMs)
                                                controller.prepare()
                                                controller.play()
                                            }
                                        }
                                    }
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                android.util.Log.w(TAG, "Stream refresh playback commit failed", e)
                                publishFailureState(
                                    requestId = refreshRequestId,
                                    failedSong = failedSong,
                                    category = PlaybackFailureCategory.PLAYER_ERROR,
                                    retryable = true
                                )
                            }
                        }
                        is SongResolutionResult.Failure -> {
                            publishFailureState(
                                requestId = refreshRequestId,
                                failedSong = failedSong,
                                category = resolution.category,
                                retryable = resolution.retryable
                            )
                        }
                    }
                }
                synchronized(requestLock) {
                    if (isCurrentRequest(refreshRequestId)) {
                        activeRequestJob = refreshJob
                    }
                }
                refreshJob.start()
                return
            }

            // Never silently hijack an explicit user track selection by auto-skipping to
            // a neighboring song before the selected track has even become ready.
            if (explicitTargetAwaitingReady) {
                explicitTargetAwaitingReady = false
                publishFailureState(
                    requestId = currentState.activeRequestId,
                    failedSong = failedSong,
                    category = PlaybackFailureCategory.PLAYER_ERROR,
                    retryable = true
                )
                return
            }

            // Phase 1.2: bound the auto-advance. A poison queue (offline box of
            // dead URLs) used to loop seek/prepare/play at error rate forever.
            if (consecutivePlaybackErrors <= MAX_CONSECUTIVE_ERROR_SKIPS &&
                controller?.hasNextMediaItem() == true
            ) {
                val curIdx = controller.currentMediaItemIndex
                val nextIdx = (curIdx + 1).takeIf { it in 0 until controller.mediaItemCount }
                val nextMediaId = try {
                    nextIdx?.let { controller.getMediaItemAt(it).mediaId }
                } catch (_: Exception) {
                    null
                }
                val nextSong = nextMediaId?.let { queueManager.getSongByMediaId(it) }
                val skipRequestId = acceptNewRequest(cancelActiveJob = true)
                if (nextSong != null) {
                    queueManager.setCurrentSongById(nextSong.id.value)
                    _playbackState.update {
                        it.copy(
                            currentSong = nextSong,
                            pendingSong = nextSong,
                            isPlaying = false,
                            isBuffering = false,
                            currentPositionMs = 0L,
                            durationMs = nextSong.durationMs.coerceAtLeast(0L),
                            lifecycleState = PlaybackLifecycleState.PREPARING,
                            isPlayerCurrentlyPlaying = false,
                            activeRequestId = skipRequestId,
                            error = null
                        )
                    }
                } else {
                    _playbackState.update {
                        it.copy(
                            pendingSong = it.pendingSong ?: it.currentSong,
                            isPlaying = false,
                            isBuffering = false,
                            lifecycleState = PlaybackLifecycleState.PREPARING,
                            isPlayerCurrentlyPlaying = false,
                            activeRequestId = skipRequestId,
                            error = null
                        )
                    }
                }
                try {
                    controller.seekToNextMediaItem()
                    controller.prepare()
                    controller.play()
                    return
                } catch (e: Exception) {
                    // Recovery IPCs on a dead controller throw on the callback
                    // thread. Invalidate so the next command reconnects cleanly.
                    android.util.Log.w(TAG, "Error recovery on unavailable controller; invalidating", e)
                    scope.launch { invalidateController() }
                    publishFailureState(
                        requestId = skipRequestId,
                        failedSong = nextSong ?: failedSong,
                        category = PlaybackFailureCategory.CONTROLLER_UNAVAILABLE,
                        retryable = true
                    )
                    return
                }
            }

            if (consecutivePlaybackErrors > MAX_CONSECUTIVE_ERROR_SKIPS) {
                android.util.Log.w(TAG, "Too many consecutive playback errors; stopping auto-advance")
            }
            publishFailureState(
                requestId = currentState.activeRequestId,
                failedSong = failedSong,
                category = PlaybackFailureCategory.PLAYER_ERROR,
                retryable = true
            )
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
                            // QueueManager owns the authoritative shuffle ordering; keep ExoPlayer
                            // shuffle disabled so it never runs a competing second shuffle order.
                            fresh.shuffleModeEnabled = false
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
        val preLifecycle = _playbackState.value.lifecycleState
        if (preLifecycle == PlaybackLifecycleState.RESOLVING ||
            preLifecycle == PlaybackLifecycleState.PREPARING
        ) {
            return
        }
        try {
            val playableSongs = queueManager.queue.filter { it.uri != Uri.EMPTY }
            if (playableSongs.isEmpty()) return
            val currentId = _playbackState.value.currentSong?.id?.value
            val startIndex = (currentId?.let { id ->
                playableSongs.indexOfFirst { it.id.value == id }
            }?.takeIf { it >= 0 } ?: 0).coerceIn(0, playableSongs.lastIndex)
            val savedPosition = _playbackState.value.currentPositionMs.coerceAtLeast(0L)
            val mediaItems = withContext(ioDispatcher) {
                playableSongs.map { SongMediaItemMapper.toMediaItem(it) }
            }
            // Re-check: a concurrent play may have populated the player first or started resolving.
            val latestLifecycle = _playbackState.value.lifecycleState
            if (!shouldRestorePlaybackQueue(controller.mediaItemCount) ||
                latestLifecycle == PlaybackLifecycleState.RESOLVING ||
                latestLifecycle == PlaybackLifecycleState.PREPARING
            ) {
                return
            }
            val currentSong = playableSongs[startIndex]
            queueManager.setCurrentSongById(currentSong.id.value)
            controller.setMediaItems(mediaItems, startIndex, savedPosition)
            controller.prepare()
            consecutivePlaybackErrors = 0
            // Restored paused at the last known position: honest state, and no
            // audio starts without an explicit user action after a service death.
            _playbackState.update {
                it.copy(
                    currentSong = currentSong,
                    isPlaying = false,
                    isBuffering = false,
                    currentPositionMs = savedPosition,
                    durationMs = currentSong.durationMs.coerceAtLeast(0L),
                    lifecycleState = PlaybackLifecycleState.READY,
                    pendingSong = null,
                    confirmedMediaId = currentSong.id.value,
                    activePlayerSong = currentSong,
                    isPlayerCurrentlyPlaying = false,
                    error = null,
                    playbackContext = _playbackContext.value
                )
            }
            android.util.Log.d(TAG, "Restored ${playableSongs.size} queue items at index $startIndex after service recreation")
        } catch (e: Exception) {
            android.util.Log.w(TAG, "Queue restore failed; invalidating controller", e)
            invalidateController()
        }
    }

    private fun updateStateFromPlayer(player: Player, isSeekDiscontinuity: Boolean = false) {
        val currentState = _playbackState.value
        val playerMediaId = player.currentMediaItem?.mediaId
        val matchedPlayerSong = playerMediaId?.let { queueManager.getSongByMediaId(it) }

        val pending = currentState.pendingSong
        val isPendingMismatch = pending != null && (
            currentState.lifecycleState == PlaybackLifecycleState.RESOLVING ||
                playerMediaId != pending.id.value
            )
        if (isPendingMismatch) {
            val repeatMode = when (player.repeatMode) {
                Player.REPEAT_MODE_ALL -> RepeatMode.REPEAT_ALL
                Player.REPEAT_MODE_ONE -> RepeatMode.REPEAT_ONE
                else -> RepeatMode.OFF
            }
            val shuffleState = if (queueManager.isShuffleEnabled) {
                com.arclune.domain.model.ShuffleState.ON
            } else {
                com.arclune.domain.model.ShuffleState.OFF
            }
            _playbackState.update { state ->
                if (state.activeRequestId != currentState.activeRequestId) return@update state
                state.copy(
                    repeatMode = repeatMode,
                    shuffleState = shuffleState,
                    audioSessionId = currentAudioSessionId,
                    confirmedMediaId = playerMediaId ?: state.confirmedMediaId,
                    activePlayerSong = matchedPlayerSong ?: state.activePlayerSong,
                    isPlayerCurrentlyPlaying = player.isPlaying
                )
            }
            return
        }

        if (currentState.lifecycleState == PlaybackLifecycleState.FAILED &&
            (playerMediaId == null ||
                playerMediaId == currentState.confirmedMediaId ||
                playerMediaId == currentState.currentSong?.id?.value)
        ) {
            val failedTargetId = currentState.error?.failedSong?.id?.value
            val isRecoveredFailedTarget = failedTargetId != null &&
                playerMediaId == failedTargetId &&
                (player.isPlaying || player.playbackState == Player.STATE_BUFFERING)
            if (!isRecoveredFailedTarget) {
                return
            }
        }

        if (playerMediaId != null && queueManager.currentSong?.id?.value != playerMediaId) {
            val index = queueManager.findSongIndexById(playerMediaId)
            if (index >= 0) {
                queueManager.setCurrentIndex(index)
            }
        }
        val activeSong = matchedPlayerSong ?: queueManager.currentSong
        val base = PlaybackStateMapper.map(
            player = player,
            currentSong = activeSong,
            shuffleEnabledOverride = queueManager.isShuffleEnabled
        )
        val resolvedLifecycle = when {
            currentState.lifecycleState == PlaybackLifecycleState.PREPARING &&
                !base.isPlaying &&
                !base.isBuffering &&
                player.playbackState != Player.STATE_READY &&
                player.playbackState != Player.STATE_ENDED -> PlaybackLifecycleState.PREPARING
            else -> base.lifecycleState
        }
        val resolvedPending = if (resolvedLifecycle == PlaybackLifecycleState.PREPARING) {
            currentState.pendingSong ?: activeSong
        } else {
            null
        }
        val reconciledPos = seekReconciler.resolvePosition(
            reportedPositionMs = base.currentPositionMs,
            songId = activeSong?.id?.value,
            isSeekDiscontinuity = isSeekDiscontinuity
        )
        val preservedError = if (
            currentState.error != null &&
            playerMediaId != currentState.error.failedSong?.id?.value &&
            !player.isPlaying
        ) {
            currentState.error
        } else {
            null
        }
        _playbackState.value = base.copy(
            currentPositionMs = reconciledPos,
            audioSessionId = currentAudioSessionId,
            lifecycleState = resolvedLifecycle,
            pendingSong = resolvedPending,
            activeRequestId = currentState.activeRequestId,
            error = preservedError,
            playbackContext = _playbackContext.value
        )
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

                val currentState = _playbackState.value
                val playerMediaId = player.currentMediaItem?.mediaId
                val canPublishPosition =
                    currentState.lifecycleState == PlaybackLifecycleState.PLAYING &&
                        playerMediaId == currentState.currentSong?.id?.value
                if (canPublishPosition) {
                    val reconciledPos = seekReconciler.resolvePosition(
                        reportedPositionMs = player.currentPosition,
                        songId = currentState.currentSong?.id?.value
                    )
                    _playbackState.update { state ->
                        if (state.lifecycleState != PlaybackLifecycleState.PLAYING ||
                            player.currentMediaItem?.mediaId != state.currentSong?.id?.value
                        ) {
                            return@update state
                        }
                        state.copy(
                            currentPositionMs = reconciledPos,
                            durationMs = if (player.duration > 0) player.duration else state.durationMs
                        )
                    }
                }
                delay(100L)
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

        synchronized(sessionFlushLock) {
            if (!final && sessionFlushJob?.isActive == true) {
                return
            }
            if (final) {
                sessionFlushJob?.cancel()
            }
            sessionFlushJob = scope.launch(ioDispatcher) {
                try {
                    val recordId = activityStatsRepository.recordPlaybackSession(sessionEntity)
                    if (activeSessionRecordId == null &&
                        recordId > 0L &&
                        activeSessionSong?.id?.value == sessionEntity.songId
                    ) {
                        activeSessionRecordId = recordId
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    android.util.Log.w(TAG, "Error recording playback session", e)
                }
            }
        }

        if (final) {
            activeSessionSong = null
            activeSessionRecordId = null
            activeSessionListenedMs = 0L
        }
    }

    private fun isCurrentRequest(requestId: Long): Boolean =
        requestId != 0L && requestId == activePlayRequestId.get()

    private fun acceptNewRequest(cancelActiveJob: Boolean = true): Long = synchronized(requestLock) {
        val id = activePlayRequestId.incrementAndGet()
        if (cancelActiveJob) {
            activeRequestJob?.cancel()
            activeRequestJob = null
        }
        queueResolutionJob?.cancel()
        queueResolutionJob = null
        recommendationJob?.cancel()
        recommendationJob = null
        artworkEnrichmentJob?.cancel()
        artworkEnrichmentJob = null
        id
    }

    private fun publishResolvingState(
        requestId: Long,
        targetSong: Song,
        context: PlaybackContext = _playbackContext.value
    ) {
        val controller = mediaController
        val prev = _playbackState.value
        val playerMediaId = try {
            controller?.currentMediaItem?.mediaId
        } catch (_: Exception) {
            prev.confirmedMediaId
        }
        val playerIsPlaying = try {
            controller?.isPlaying == true
        } catch (_: Exception) {
            prev.isPlayerCurrentlyPlaying
        }
        val outgoingSong = playerMediaId?.let { queueManager.getSongByMediaId(it) }
            ?: prev.activePlayerSong
            ?: prev.currentSong.takeIf {
                prev.lifecycleState != PlaybackLifecycleState.RESOLVING &&
                    prev.lifecycleState != PlaybackLifecycleState.FAILED
            }

        _playbackState.update { state ->
            if (!isCurrentRequest(requestId)) return@update state
            state.copy(
                currentSong = targetSong,
                isPlaying = false,
                currentPositionMs = 0L,
                durationMs = targetSong.durationMs.coerceAtLeast(0L),
                isBuffering = false,
                lifecycleState = PlaybackLifecycleState.RESOLVING,
                pendingSong = targetSong,
                confirmedMediaId = playerMediaId ?: state.confirmedMediaId,
                activePlayerSong = outgoingSong,
                isPlayerCurrentlyPlaying = playerIsPlaying,
                activeRequestId = requestId,
                error = null,
                playbackContext = context
            )
        }
    }

    private fun publishPreparingState(
        requestId: Long,
        targetSong: Song,
        context: PlaybackContext = _playbackContext.value
    ) {
        _playbackState.update { state ->
            if (!isCurrentRequest(requestId)) return@update state
            state.copy(
                currentSong = targetSong,
                isPlaying = false,
                currentPositionMs = 0L,
                durationMs = targetSong.durationMs.coerceAtLeast(0L),
                isBuffering = false,
                lifecycleState = PlaybackLifecycleState.PREPARING,
                pendingSong = targetSong,
                activeRequestId = requestId,
                error = null,
                playbackContext = context
            )
        }
    }

    private fun syncPlayerStateIfConfirmed(
        controller: MediaController,
        requestId: Long,
        targetSong: Song
    ) {
        if (!isCurrentRequest(requestId)) return
        val mediaId = controller.currentMediaItem?.mediaId
        if (mediaId != targetSong.id.value) return
        val isBuffering = controller.playbackState == Player.STATE_BUFFERING
        val isPlaying = controller.isPlaying && !isBuffering
        val playerState = controller.playbackState
        val resolvedLifecycle = when {
            isBuffering -> PlaybackLifecycleState.BUFFERING
            isPlaying -> PlaybackLifecycleState.PLAYING
            playerState == Player.STATE_READY || playerState == Player.STATE_ENDED ->
                PlaybackLifecycleState.READY
            else -> return
        }
        val duration = if (controller.duration > 0L) {
            controller.duration
        } else {
            targetSong.durationMs.coerceAtLeast(0L)
        }
        _playbackState.update { state ->
            if (!isCurrentRequest(requestId)) return@update state
            state.copy(
                currentSong = targetSong,
                isPlaying = isPlaying,
                isBuffering = isBuffering,
                currentPositionMs = controller.currentPosition.coerceAtLeast(0L),
                durationMs = duration,
                lifecycleState = resolvedLifecycle,
                pendingSong = null,
                confirmedMediaId = mediaId,
                activePlayerSong = targetSong,
                isPlayerCurrentlyPlaying = isPlaying,
                error = null
            )
        }
    }

    private fun publishFailureState(
        requestId: Long,
        failedSong: Song?,
        category: PlaybackFailureCategory,
        retryable: Boolean
    ) {
        val message = userMessageForFailure(category)
        _playbackState.update { state ->
            if (requestId != 0L && state.activeRequestId != 0L && requestId != activePlayRequestId.get()) {
                return@update state
            }
            state.copy(
                currentSong = failedSong ?: state.currentSong,
                isPlaying = false,
                isBuffering = false,
                currentPositionMs = 0L,
                lifecycleState = PlaybackLifecycleState.FAILED,
                pendingSong = null,
                activeRequestId = if (requestId != 0L) requestId else state.activeRequestId,
                error = PlaybackError(
                    category = category,
                    userMessage = message,
                    failedSong = failedSong,
                    retryable = retryable,
                    requestId = requestId
                )
            )
        }
    }

    private fun userMessageForFailure(category: PlaybackFailureCategory): String = when (category) {
        PlaybackFailureCategory.UNAVAILABLE_SOURCE ->
            "This track isn't available to play right now."
        PlaybackFailureCategory.UNSUPPORTED_OR_PREVIEW_ONLY ->
            "Full playback isn't available for this track."
        PlaybackFailureCategory.RESOLVER_ERROR ->
            "Couldn't load the audio stream. Check your connection and try again."
        PlaybackFailureCategory.CONTROLLER_UNAVAILABLE ->
            "Playback service didn't respond. Tap to retry."
        PlaybackFailureCategory.PLAYER_ERROR ->
            "Couldn't play this track. Tap to retry."
    }

    private suspend fun resolveTargetSongForPlayback(
        requestId: Long,
        targetSong: Song
    ): SongResolutionResult {
        val preloaded = preloadManager.getResolved(targetSong)
        if (preloaded.uri != Uri.EMPTY) {
            if (!targetSong.isPreviewOnly && preloaded.isPreviewOnly) {
                return SongResolutionResult.Failure(
                    category = PlaybackFailureCategory.UNSUPPORTED_OR_PREVIEW_ONLY,
                    retryable = false
                )
            }
            return SongResolutionResult.Success(preloaded)
        }
        val inFlight = preloadManager.awaitInFlightIfAny(targetSong.id.value)
        if (inFlight != null && inFlight.uri != Uri.EMPTY) {
            if (!targetSong.isPreviewOnly && inFlight.isPreviewOnly) {
                return SongResolutionResult.Failure(
                    category = PlaybackFailureCategory.UNSUPPORTED_OR_PREVIEW_ONLY,
                    retryable = false
                )
            }
            return SongResolutionResult.Success(inFlight)
        }
        return withContext(ioDispatcher) {
            if (!isCurrentRequest(requestId)) {
                throw CancellationException("Superseded before resolution")
            }
            songResolver.resolveDetailed(targetSong)
        }
    }

    private fun scheduleAsyncArtworkWarmup(
        requestId: Long,
        artworkUri: Uri?,
        hasCachedBytes: Boolean
    ) {
        if (hasCachedBytes || artworkUri == null || artworkUri == Uri.EMPTY) return
        artworkEnrichmentJob?.cancel()
        artworkEnrichmentJob = scope.launch(ioDispatcher) {
            if (!isCurrentRequest(requestId)) return@launch
            try {
                asyncArtworkBytesLoader(artworkUri)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    private suspend fun acquireControllerForRequest(
        requestId: Long,
        targetSong: Song?
    ): MediaController? {
        return try {
            getController()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w(TAG, "Playback controller unavailable for request=$requestId", e)
            invalidateController()
            if (isCurrentRequest(requestId)) {
                publishFailureState(
                    requestId = requestId,
                    failedSong = targetSong,
                    category = PlaybackFailureCategory.CONTROLLER_UNAVAILABLE,
                    retryable = true
                )
            }
            null
        }
    }

    override suspend fun play(song: Song) {
        play(song, PlaybackContext.single(song.title))
    }

    override suspend fun play(song: Song, context: PlaybackContext) {
        val effectiveContext = if (context.type == PlaybackContextType.NONE) {
            PlaybackContext.single(song.title)
        } else {
            context
        }
        playQueueInternal(
            songs = listOf(song),
            startIndex = 0,
            context = effectiveContext,
            shuffleOverride = null
        )
    }

    override suspend fun playQueue(songs: List<Song>, startIndex: Int) {
        playQueue(songs, startIndex, playlistId = null)
    }

    override suspend fun playQueue(songs: List<Song>, startIndex: Int, playlistId: Long?) {
        val inferredContext = when {
            playlistId != null -> PlaybackContext.playlist(playlistId)
            songs.size == 1 -> PlaybackContext.single(songs.first().title)
            else -> PlaybackContext.None
        }
        playQueueInternal(songs, startIndex, inferredContext, shuffleOverride = null)
    }

    override suspend fun playQueue(songs: List<Song>, startIndex: Int, context: PlaybackContext) {
        playQueueInternal(songs, startIndex, context, shuffleOverride = null)
    }

    override suspend fun playQueueShuffled(
        songs: List<Song>,
        startIndex: Int,
        context: PlaybackContext
    ) {
        playQueueInternal(songs, startIndex, context, shuffleOverride = true)
    }

    private suspend fun playQueueInternal(
        songs: List<Song>,
        startIndex: Int,
        context: PlaybackContext,
        shuffleOverride: Boolean?
    ) {
        if (songs.isEmpty()) return
        val safeIndex = startIndex.coerceIn(0, songs.lastIndex)
        val (requestId, job) = enqueuePlayQueueRequest(songs, safeIndex, context, shuffleOverride)
        job.start()
        try {
            job.join()
        } catch (e: CancellationException) {
            // Propagate only if the caller itself was cancelled; superseded requests return quietly.
            if (isCurrentRequest(requestId)) {
                throw e
            }
        }
    }

    private fun enqueuePlayQueueRequest(
        songs: List<Song>,
        safeIndex: Int,
        context: PlaybackContext,
        shuffleOverride: Boolean?
    ): Pair<Long, Job> {
        val targetSong = songs[safeIndex]
        return synchronized(requestLock) {
            val id = activePlayRequestId.incrementAndGet()
            contextGenerationCounter.incrementAndGet()
            activeRequestJob?.cancel()
            queueResolutionJob?.cancel()
            queueResolutionJob = null
            recommendationJob?.cancel()
            recommendationJob = null
            artworkEnrichmentJob?.cancel()
            artworkEnrichmentJob = null
            explicitTargetAwaitingReady = context.isContextualCollection
            _playbackContext.value = context
            currentPlaylistId = context.playlistId
            activeSessionPlaylistId = context.playlistId
            lastPlayRequest = RecordedPlayRequest(songs.toList(), safeIndex, context, shuffleOverride)
            publishResolvingState(id, targetSong, context)
            val launched = scope.launch(start = CoroutineStart.LAZY) {
                executePlayQueueRequest(id, songs, safeIndex, context, shuffleOverride, targetSong)
            }
            activeRequestJob = launched
            id to launched
        }
    }

    private suspend fun executePlayQueueRequest(
        requestId: Long,
        songs: List<Song>,
        safeIndex: Int,
        context: PlaybackContext,
        shuffleOverride: Boolean?,
        targetSong: Song
    ) {
        val playlistId = context.playlistId
        val generationAtLaunch = contextGenerationCounter.get()
        val t0 = System.currentTimeMillis()
        android.util.Log.i(TRACE_TAG, "[$requestId] REQUEST_CREATED songId=${targetSong.id.value} title=\"${targetSong.title}\" safeIndex=$safeIndex totalQueue=${songs.size} context=${context.type}")
        android.util.Log.i(TRACE_TAG, "[$requestId] RESOLVER_STARTED target=\"${targetSong.title}\"")
        val resolverT0 = System.currentTimeMillis()

        val resolution = try {
            resolveTargetSongForPlayback(requestId, targetSong)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            SongResolutionResult.Failure(
                category = PlaybackFailureCategory.RESOLVER_ERROR,
                retryable = true
            )
        }

        if (!isCurrentRequest(requestId)) return

        val resolvedTarget = when (resolution) {
            is SongResolutionResult.Success -> resolution.song
            is SongResolutionResult.Failure -> {
                playQueueMutex.withLock {
                    if (!isCurrentRequest(requestId)) return@withLock
                    explicitTargetAwaitingReady = false
                    publishFailureState(
                        requestId = requestId,
                        failedSong = targetSong,
                        category = resolution.category,
                        retryable = resolution.retryable
                    )
                }
                return
            }
        }

        android.util.Log.i(TRACE_TAG, "[$requestId] RESOLVER_COMPLETED in ${System.currentTimeMillis() - resolverT0}ms uri=${resolvedTarget.uri}")

        if (resolvedTarget.uri == Uri.EMPTY || (!targetSong.isPreviewOnly && resolvedTarget.isPreviewOnly)) {
            val category = if (!targetSong.isPreviewOnly && resolvedTarget.isPreviewOnly) {
                PlaybackFailureCategory.UNSUPPORTED_OR_PREVIEW_ONLY
            } else {
                PlaybackFailureCategory.UNAVAILABLE_SOURCE
            }
            playQueueMutex.withLock {
                if (!isCurrentRequest(requestId)) return@withLock
                explicitTargetAwaitingReady = false
                publishFailureState(
                    requestId = requestId,
                    failedSong = targetSong,
                    category = category,
                    retryable = false
                )
            }
            return
        }

        val queueSongs = songs.toMutableList()
        queueSongs[safeIndex] = resolvedTarget

        // Never submit Uri.EMPTY items as MediaItems.
        val allPlayable = queueSongs.all {
            it.uri != Uri.EMPTY && !it.isSavedProviderTrack && (!it.isPreviewOnly || it.id == resolvedTarget.id)
        }

        val targetMediaItem: androidx.media3.common.MediaItem
        val hasCachedArtwork: Boolean
        withContext(ioDispatcher) {
            val cachedArtworkBytes = cachedArtworkBytesProvider(resolvedTarget.artworkUri)
            hasCachedArtwork = cachedArtworkBytes != null
            targetMediaItem = SongMediaItemMapper.toMediaItem(resolvedTarget, cachedArtworkBytes)
        }

        var committed = false
        var activeRepeatMode = RepeatMode.OFF
        playQueueMutex.withLock {
            if (!isCurrentRequest(requestId)) return@withLock

            withContext(mainDispatcher) {
                if (!isCurrentRequest(requestId)) return@withContext
                val controller = acquireControllerForRequest(requestId, resolvedTarget)
                    ?: return@withContext
                if (!isCurrentRequest(requestId)) return@withContext

                android.util.Log.i(TRACE_TAG, "[$requestId] CONTROLLER_ACQUIRED in ${System.currentTimeMillis() - t0}ms")
                val effectiveShuffle = when {
                    shuffleOverride != null -> {
                        prefs.edit().putBoolean("shuffle_mode", shuffleOverride).apply()
                        shuffleOverride
                    }
                    context.isContextualCollection -> false
                    songs.size == 1 -> false
                    else -> prefs.getBoolean("shuffle_mode", false)
                }
                if (context.isContextualCollection && shuffleOverride == null && prefs.getBoolean("shuffle_mode", false)) {
                    prefs.edit().putBoolean("shuffle_mode", false).apply()
                }
                queueManager.setQueue(queueSongs, safeIndex, effectiveShuffle)
                val authoritativeQueue = queueManager.queue
                val authoritativeIndex = queueManager.currentIndex
                    .coerceIn(0, (authoritativeQueue.size - 1).coerceAtLeast(0))

                controller.shuffleModeEnabled = false
                // Capture repeat mode on Main while controller is guaranteed thread-safe;
                // background queueResolutionJob must never touch MediaController off Main.
                activeRepeatMode = controller.repeatMode.toDomainRepeatMode()
                // Publish PREPARING *before* mutating controller items so Media3's immediate
                // transition event updates session tracking instead of being dropped as stale.
                consecutivePlaybackErrors = 0
                seekReconciler.clear()
                publishPreparingState(requestId, resolvedTarget, context)

                if (allPlayable && queueSongs.size <= 25) {
                    val playableQueue = authoritativeQueue.filter { it.uri != Uri.EMPTY }
                    val safePlayableIndex = playableQueue.indexOfFirst { it.id == resolvedTarget.id }
                        .takeIf { idx -> idx == authoritativeIndex || playableQueue.size != authoritativeQueue.size }
                        ?: authoritativeIndex.coerceIn(0, (playableQueue.size - 1).coerceAtLeast(0))
                    val allMediaItems = withContext(ioDispatcher) {
                        playableQueue.mapIndexed { idx, item ->
                            if (idx == safePlayableIndex && item.id == resolvedTarget.id) targetMediaItem
                            else SongMediaItemMapper.toMediaItem(item)
                        }
                    }
                    if (!isCurrentRequest(requestId)) return@withContext
                    if (allMediaItems.isNotEmpty()) {
                        controller.setMediaItems(allMediaItems, safePlayableIndex, 0L)
                    } else {
                        controller.setMediaItem(targetMediaItem, 0L)
                    }
                } else {
                    controller.setMediaItem(targetMediaItem, 0L)
                }

                controller.prepare()
                controller.play()
                syncPlayerStateIfConfirmed(controller, requestId, resolvedTarget)
                committed = true

                android.util.Log.i(TRACE_TAG, "[$requestId] MEDIA_ITEM_SUBMITTED & PREPARING totalElapsed=${System.currentTimeMillis() - t0}ms")

                val now = System.currentTimeMillis()
                activeSessionSong = resolvedTarget
                activeSessionPlaylistId = playlistId
                activeSessionStartTime = now
                activeSessionListenedMs = 0L
                activeSessionRecordId = null
                lastPlayTimestamp = if (controller.isPlaying) now else 0L
                lastFlushTimeMs = now

                preloadManager.schedulePreload(
                    queueManager.queue,
                    queueManager.currentIndex,
                    activeRepeatMode
                )
                scheduleAsyncArtworkWarmup(requestId, resolvedTarget.artworkUri, hasCachedArtwork)
            }
        }

        if (!committed || !isCurrentRequest(requestId)) return

        // Phase B: asynchronously populate genuinely similar tracks for isolated single-song playback.
        if (context.allowsAutoRecommendations &&
            songs.size == 1 &&
            !resolvedTarget.isPreviewOnly &&
            singleSongQueuePopulator != null
        ) {
            scheduleSingleSongRecommendations(
                expectedGeneration = generationAtLaunch,
                seedSong = resolvedTarget
            )
        }

        if ((!allPlayable || queueSongs.size > 25) && queueSongs.size > 1) {
            // Bounded adjacent-track preparation in REAL active queue order (respecting shuffle & repeat).
            // Never eagerly resolves all 90+ remaining tracks in a large playlist on play.
            val capturedRepeatMode = activeRepeatMode
            queueResolutionJob = scope.launch(ioDispatcher) {
                try {
                    val activeQueue = queueManager.queue
                    val activeIdx = queueManager.currentIndex
                        .takeIf { it in activeQueue.indices }
                        ?: activeQueue.indexOfFirst { it.id.value == resolvedTarget.id.value }
                    if (activeIdx !in activeQueue.indices) return@launch

                    val neighborIndices = buildList {
                        if (capturedRepeatMode != RepeatMode.REPEAT_ONE) {
                            val nextIdx = when {
                                activeIdx + 1 < activeQueue.size -> activeIdx + 1
                                capturedRepeatMode == RepeatMode.REPEAT_ALL && activeQueue.size > 1 -> 0
                                else -> -1
                            }
                            if (nextIdx in activeQueue.indices && nextIdx != activeIdx) add(nextIdx)

                            val prevIdx = when {
                                activeIdx - 1 >= 0 -> activeIdx - 1
                                capturedRepeatMode == RepeatMode.REPEAT_ALL && activeQueue.size > 1 -> activeQueue.lastIndex
                                else -> -1
                            }
                            if (prevIdx in activeQueue.indices && prevIdx != activeIdx && prevIdx !in this) add(prevIdx)

                            val followingIdx = when {
                                activeIdx + 2 < activeQueue.size -> activeIdx + 2
                                capturedRepeatMode == RepeatMode.REPEAT_ALL && activeQueue.size > 2 ->
                                    (activeIdx + 2) % activeQueue.size
                                else -> -1
                            }
                            if (followingIdx in activeQueue.indices && followingIdx != activeIdx && followingIdx !in this) {
                                add(followingIdx)
                            }
                        }
                    }

                    val resolvedUpdates = mutableListOf<Song>()
                    for (idx in neighborIndices) {
                        if (!isActive || !isCurrentRequest(requestId)) break
                        val rawSong = activeQueue[idx]
                        try {
                            val preloaded = preloadManager.getResolved(rawSong)
                            if (preloaded.uri != Uri.EMPTY && (rawSong.isPreviewOnly || !preloaded.isPreviewOnly)) {
                                resolvedUpdates.add(preloaded)
                                continue
                            }
                            if (rawSong.uri == Uri.EMPTY || rawSong.isSavedProviderTrack) {
                                val resolved = preloadManager.getOrResolve(rawSong)
                                if (resolved.uri != Uri.EMPTY && (rawSong.isPreviewOnly || !resolved.isPreviewOnly)) {
                                    resolvedUpdates.add(resolved)
                                }
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            android.util.Log.w(TAG, "Adjacent preload failed for index=$idx song=${rawSong.id.value}", e)
                        }
                    }
                    if (!isActive || !isCurrentRequest(requestId)) return@launch

                    playQueueMutex.withLock {
                        if (!isActive || !isCurrentRequest(requestId)) return@withLock
                        withContext(mainDispatcher) {
                            if (!isActive || !isCurrentRequest(requestId)) return@withContext
                            val controller = currentController() ?: return@withContext
                            if (resolvedUpdates.isNotEmpty()) {
                                queueManager.updateResolvedSongsInPlace(resolvedUpdates)
                            }
                            syncControllerQueueAroundActiveItem(controller)
                            android.util.Log.i(TRACE_TAG, "[$requestId] ADJACENT_QUEUE_PREPARED resolved=${resolvedUpdates.size} total=${queueManager.size} index=${queueManager.currentIndex}")
                            preloadManager.schedulePreload(
                                queueManager.queue,
                                queueManager.currentIndex,
                                controller.repeatMode.toDomainRepeatMode()
                            )
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    android.util.Log.w(TAG, "[$requestId] Adjacent queue preparation failed gracefully", e)
                }
            }
        }
    }

    private fun scheduleSingleSongRecommendations(
        expectedGeneration: Long,
        seedSong: Song
    ) {
        val populator = singleSongQueuePopulator ?: return
        recommendationJob?.cancel()
        recommendationJob = scope.launch(ioDispatcher) {
            try {
                val similar = populator.populateSimilarTracks(seedSong)
                if (similar.isEmpty() || !isActive) return@launch
                withContext(mainDispatcher) {
                    appendRecommendationsIfContextMatches(
                        expectedGeneration = expectedGeneration,
                        expectedSeedSongId = seedSong.id.value,
                        recommendations = similar
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w(TAG, "Single-song recommendation population failed gracefully", e)
            }
        }
    }

    override fun appendRecommendationsIfContextMatches(
        expectedGeneration: Long,
        expectedSeedSongId: String,
        recommendations: List<Song>
    ): Boolean {
        if (recommendations.isEmpty()) return false
        if (contextGenerationCounter.get() != expectedGeneration) return false
        val currentContext = _playbackContext.value
        if (!currentContext.allowsAutoRecommendations) return false
        val activeSong = _playbackState.value.currentSong ?: queueManager.currentSong ?: return false
        if (activeSong.id.value != expectedSeedSongId) return false

        val added = queueManager.appendUniqueSongs(recommendations)
        if (added.isEmpty()) return false

        val updatedContext = currentContext.copy(type = PlaybackContextType.SINGLE_RECOMMENDATIONS)
        _playbackContext.value = updatedContext
        _playbackState.update { it.copy(playbackContext = updatedContext) }

        val controller = mediaController
        if (controller != null) {
            val playableItems = added
                .filter { it.uri != Uri.EMPTY && !it.isPreviewOnly }
                .map { SongMediaItemMapper.toMediaItem(it) }
            if (playableItems.isNotEmpty()) {
                try {
                    controller.addMediaItems(playableItems)
                } catch (e: Exception) {
                    android.util.Log.w(TAG, "appendRecommendations: failed syncing controller items", e)
                }
            }
        }
        preloadManager.schedulePreload(queueManager.queue, queueManager.currentIndex)
        return true
    }

    override suspend fun replaceActiveSongPreservingPosition(
        expectedSongId: String,
        replacement: Song,
        positionMs: Long,
        resumePlayback: Boolean
    ): Boolean {
        if (replacement.uri == Uri.EMPTY) return false
        val activeSong = _playbackState.value.currentSong ?: queueManager.currentSong ?: return false
        if (activeSong.id.value != expectedSongId) return false

        val safePositionMs = positionMs.coerceAtLeast(0L)
        return playQueueMutex.withLock {
            val latestSong = _playbackState.value.currentSong ?: queueManager.currentSong ?: return@withLock false
            if (latestSong.id.value != expectedSongId) return@withLock false

            val preservedContext = _playbackContext.value
            val preservedPlaylistId = currentPlaylistId
            val mediaItem = withContext(ioDispatcher) {
                val cachedBytes = cachedArtworkBytesProvider(replacement.artworkUri)
                SongMediaItemMapper.toMediaItem(replacement, cachedBytes)
            }
            withContext(mainDispatcher) {
                val currentAfterIo = _playbackState.value.currentSong ?: queueManager.currentSong ?: return@withContext false
                if (currentAfterIo.id.value != expectedSongId) return@withContext false

                val controller = acquireControllerForRequest(activePlayRequestId.get(), replacement)
                    ?: return@withContext false
                val replaced = queueManager.replaceSongByMediaId(expectedSongId, replacement)
                if (!replaced) {
                    queueManager.setQueue(listOf(replacement), 0, shuffleEnabled = false)
                }
                val ctrlIdx = (0 until controller.mediaItemCount).firstOrNull { i ->
                    controller.getMediaItemAt(i).mediaId == expectedSongId
                }
                val newRequestId = activePlayRequestId.incrementAndGet()
                currentPlaylistId = preservedPlaylistId
                activeSessionPlaylistId = preservedPlaylistId
                _playbackContext.value = preservedContext
                explicitTargetAwaitingReady = true
                seekReconciler.clear()
                publishPreparingState(newRequestId, replacement, preservedContext)

                if (ctrlIdx != null) {
                    controller.replaceMediaItem(ctrlIdx, mediaItem)
                    controller.seekTo(ctrlIdx, safePositionMs)
                } else {
                    controller.setMediaItem(mediaItem, safePositionMs)
                }
                controller.prepare()
                if (resumePlayback) {
                    controller.play()
                }
                syncPlayerStateIfConfirmed(controller, newRequestId, replacement)
                _playbackState.update {
                    it.copy(
                        currentSong = replacement,
                        currentPositionMs = safePositionMs,
                        durationMs = replacement.durationMs.coerceAtLeast(it.durationMs),
                        playbackContext = preservedContext
                    )
                }
                lastPlayRequest = RecordedPlayRequest(
                    songs = queueManager.queue.toList(),
                    startIndex = queueManager.currentIndex.coerceAtLeast(0),
                    context = preservedContext,
                    shuffleOverride = if (queueManager.isShuffleEnabled) true else null
                )
                preloadManager.schedulePreload(queueManager.queue, queueManager.currentIndex)
                true
            }
        }
    }

    override suspend fun refreshPlaybackContextQueue(playlistId: Long, updatedSongs: List<Song>) {
        if (updatedSongs.isEmpty()) return
        val ctx = _playbackContext.value
        if (ctx.type != PlaybackContextType.PLAYLIST || ctx.playlistId != playlistId) return
        withContext(mainDispatcher) {
            val activeMediaId = mediaController?.currentMediaItem?.mediaId
                ?: _playbackState.value.currentSong?.id?.value
            val updated = queueManager.replaceOrderPreservingActive(updatedSongs, activeMediaId)
            if (updated) {
                val controller = mediaController
                if (controller != null && activeMediaId != null) {
                    syncControllerQueueAroundActiveItem(controller)
                }
                preloadManager.schedulePreload(queueManager.queue, queueManager.currentIndex)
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
                val state = _playbackState.value
                val controller = currentController()
                if (state.lifecycleState == PlaybackLifecycleState.FAILED ||
                    controller == null ||
                    controller.currentMediaItem == null
                ) {
                    val last = lastPlayRequest
                    if (last != null) {
                        playQueueInternal(last.songs, last.startIndex, last.context, last.shuffleOverride)
                        return@launch
                    }
                    if (state.lifecycleState == PlaybackLifecycleState.FAILED && controller != null) {
                        val targetSong = state.error?.failedSong ?: state.currentSong
                        if (targetSong != null) {
                            publishPreparingState(state.activeRequestId, targetSong)
                        }
                        controller.prepare()
                        controller.play()
                        return@launch
                    }
                }
                if (controller != null) {
                    when (controller.playbackState) {
                        Player.STATE_IDLE -> controller.prepare()
                        Player.STATE_ENDED -> controller.seekTo(0L)
                    }
                    controller.play()
                }
            } catch (e: Exception) {
                android.util.Log.w(TAG, "resume: controller unavailable, invalidating", e)
                invalidateController()
            }
        }
    }

    override fun seekTo(positionMs: Long) {
        val currentState = _playbackState.value
        val duration = currentState.durationMs
        val clamped = if (duration > 0L) positionMs.coerceIn(0L, duration) else positionMs.coerceAtLeast(0L)
        seekReconciler.beginSeek(
            targetMs = clamped,
            preSeekPosMs = currentState.currentPositionMs,
            songId = currentState.currentSong?.id?.value
        )
        _playbackState.update { it.copy(currentPositionMs = clamped) }
        scope.launch {
            try {
                val controller = currentController() ?: return@launch
                controller.seekTo(clamped)
            } catch (e: Exception) {
                android.util.Log.w(TAG, "seekTo: controller unavailable, invalidating", e)
                invalidateController()
            }
        }
    }

    private suspend fun resolveAndSubmitSingleQueueSong(
        controller: MediaController,
        requestId: Long,
        candidateSong: Song,
        insertAtStart: Boolean
    ) {
        lastPlayRequest = RecordedPlayRequest(
            songs = queueManager.queue.ifEmpty { listOf(candidateSong) },
            startIndex = queueManager.findSongIndexById(candidateSong.id.value).coerceAtLeast(0),
            context = _playbackContext.value
        )
        publishResolvingState(requestId, candidateSong)
        val resolution = try {
            resolveTargetSongForPlayback(requestId, candidateSong)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            SongResolutionResult.Failure(
                category = PlaybackFailureCategory.RESOLVER_ERROR,
                retryable = true
            )
        }
        if (!isCurrentRequest(requestId)) return

        val resolvedSong = when (resolution) {
            is SongResolutionResult.Success -> resolution.song
            is SongResolutionResult.Failure -> {
                playQueueMutex.withLock {
                    if (!isCurrentRequest(requestId)) return@withLock
                    publishFailureState(
                        requestId = requestId,
                        failedSong = candidateSong,
                        category = resolution.category,
                        retryable = resolution.retryable
                    )
                }
                return
            }
        }

        if (resolvedSong.uri == Uri.EMPTY || (!candidateSong.isPreviewOnly && resolvedSong.isPreviewOnly)) {
            playQueueMutex.withLock {
                if (!isCurrentRequest(requestId)) return@withLock
                publishFailureState(
                    requestId = requestId,
                    failedSong = candidateSong,
                    category = if (!candidateSong.isPreviewOnly && resolvedSong.isPreviewOnly) {
                        PlaybackFailureCategory.UNSUPPORTED_OR_PREVIEW_ONLY
                    } else {
                        PlaybackFailureCategory.UNAVAILABLE_SOURCE
                    },
                    retryable = false
                )
            }
            return
        }

        val mediaItem: androidx.media3.common.MediaItem
        val hasCachedArtwork: Boolean
        withContext(ioDispatcher) {
            val cachedArtworkBytes = cachedArtworkBytesProvider(resolvedSong.artworkUri)
            hasCachedArtwork = cachedArtworkBytes != null
            mediaItem = SongMediaItemMapper.toMediaItem(resolvedSong, cachedArtworkBytes)
        }
        playQueueMutex.withLock {
            if (!isCurrentRequest(requestId)) return@withLock
            withContext(mainDispatcher) {
                if (!isCurrentRequest(requestId)) return@withContext
                val insertIndex = if (insertAtStart) 0 else controller.mediaItemCount
                controller.addMediaItem(insertIndex, mediaItem)
                publishPreparingState(requestId, resolvedSong)
                controller.seekTo(insertIndex, 0L)
                controller.prepare()
                controller.play()
                syncPlayerStateIfConfirmed(controller, requestId, resolvedSong)
                preloadManager.schedulePreload(queueManager.queue, queueManager.currentIndex)
                scheduleAsyncArtworkWarmup(requestId, resolvedSong.artworkUri, hasCachedArtwork)
            }
        }
    }

    override fun skipNext() {
        val (requestId, job) = synchronized(requestLock) {
            val id = activePlayRequestId.incrementAndGet()
            activeRequestJob?.cancel()
            queueResolutionJob?.cancel()
            queueResolutionJob = null
            artworkEnrichmentJob?.cancel()
            artworkEnrichmentJob = null
            val launched = scope.launch(start = CoroutineStart.LAZY) {
                executeSkipNext(id)
            }
            activeRequestJob = launched
            id to launched
        }
        job.start()
    }

    private suspend fun executeSkipNext(requestId: Long) {
        seekReconciler.clear()
        val fallbackSong = _playbackState.value.currentSong ?: queueManager.currentSong
        try {
            val controller = currentController() ?: run {
                if (queueManager.size <= 0) return
                acquireControllerForRequest(requestId, fallbackSong) ?: return
            }
            if (!isCurrentRequest(requestId)) return

            val isShuffle = controller.shuffleModeEnabled || queueManager.isShuffleEnabled
            if (isShuffle) {
                val activeMediaId = controller.currentMediaItem?.mediaId
                if (activeMediaId != null && queueManager.currentSong?.id?.value != activeMediaId) {
                    queueManager.setCurrentSongById(activeMediaId)
                }
                val repeatMode = when (controller.repeatMode) {
                    Player.REPEAT_MODE_ONE -> RepeatMode.REPEAT_ONE
                    Player.REPEAT_MODE_ALL -> RepeatMode.REPEAT_ALL
                    else -> RepeatMode.OFF
                }
                val prevIndex = queueManager.currentIndex
                val nextSong = queueManager.getNextSong(repeatMode)
                if (nextSong != null) {
                    val targetIndex = (0 until controller.mediaItemCount).firstOrNull { i ->
                        controller.getMediaItemAt(i).mediaId == nextSong.id.value
                    }
                    if (targetIndex != null) {
                        playQueueMutex.withLock {
                            if (!isCurrentRequest(requestId)) return@withLock
                            publishPreparingState(requestId, nextSong)
                            controller.seekTo(targetIndex, 0L)
                            controller.play()
                            if (queueManager.currentIndex == 0 && prevIndex >= queueManager.size - 1 && queueManager.size > 1) {
                                syncControllerQueueAroundActiveItem(controller)
                            }
                            syncPlayerStateIfConfirmed(controller, requestId, nextSong)
                            preloadManager.schedulePreload(queueManager.queue, queueManager.currentIndex)
                        }
                    } else {
                        resolveAndSubmitSingleQueueSong(controller, requestId, nextSong, insertAtStart = false)
                    }
                    return
                }
            }
            if (controller.hasNextMediaItem()) {
                val curCtrlIdx = controller.currentMediaItemIndex
                val nextCtrlIdx = when {
                    curCtrlIdx >= 0 && curCtrlIdx + 1 < controller.mediaItemCount -> curCtrlIdx + 1
                    controller.repeatMode == Player.REPEAT_MODE_ALL && controller.mediaItemCount > 0 -> 0
                    else -> -1
                }
                val targetSong = if (nextCtrlIdx in 0 until controller.mediaItemCount) {
                    queueManager.getSongByMediaId(controller.getMediaItemAt(nextCtrlIdx).mediaId)
                } else null
                playQueueMutex.withLock {
                    if (!isCurrentRequest(requestId)) return@withLock
                    if (targetSong != null) {
                        queueManager.setCurrentSongById(targetSong.id.value)
                        publishPreparingState(requestId, targetSong)
                    }
                    controller.seekToNextMediaItem()
                    if (targetSong != null) {
                        syncPlayerStateIfConfirmed(controller, requestId, targetSong)
                    }
                    preloadManager.schedulePreload(queueManager.queue, queueManager.currentIndex)
                }
            } else if (controller.repeatMode == Player.REPEAT_MODE_ALL && controller.mediaItemCount > 0 && queueManager.size <= 1) {
                controller.seekTo(0, 0L)
                preloadManager.schedulePreload(queueManager.queue, queueManager.currentIndex)
            } else {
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
                        playQueueMutex.withLock {
                            if (!isCurrentRequest(requestId)) return@withLock
                            publishPreparingState(requestId, nextSong)
                            controller.seekTo(targetIndex, 0L)
                            controller.play()
                            syncPlayerStateIfConfirmed(controller, requestId, nextSong)
                            preloadManager.schedulePreload(queueManager.queue, queueManager.currentIndex)
                        }
                    } else {
                        resolveAndSubmitSingleQueueSong(controller, requestId, nextSong, insertAtStart = false)
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w(TAG, "skipNext: controller unavailable, invalidating", e)
            invalidateController()
            if (isCurrentRequest(requestId)) {
                publishFailureState(
                    requestId = requestId,
                    failedSong = fallbackSong,
                    category = PlaybackFailureCategory.CONTROLLER_UNAVAILABLE,
                    retryable = true
                )
            }
        }
    }

    override fun skipPrevious() {
        val currentState = _playbackState.value
        val existingController = mediaController
        val isSettledTrack = currentState.lifecycleState != PlaybackLifecycleState.RESOLVING &&
            currentState.pendingSong == null
        if (isSettledTrack && existingController != null) {
            try {
                if (existingController.currentPosition > 3000L) {
                    existingController.seekTo(0L)
                    seekReconciler.beginSeek(
                        targetMs = 0L,
                        preSeekPosMs = existingController.currentPosition,
                        songId = currentState.currentSong?.id?.value
                    )
                    _playbackState.update { it.copy(currentPositionMs = 0L, error = null) }
                    return
                }
            } catch (_: Exception) {
                // Fall through to coordinated request handling below.
            }
        }

        val (requestId, job) = synchronized(requestLock) {
            val id = activePlayRequestId.incrementAndGet()
            activeRequestJob?.cancel()
            queueResolutionJob?.cancel()
            queueResolutionJob = null
            artworkEnrichmentJob?.cancel()
            artworkEnrichmentJob = null
            val launched = scope.launch(start = CoroutineStart.LAZY) {
                executeSkipPrevious(id)
            }
            activeRequestJob = launched
            id to launched
        }
        job.start()
    }

    private suspend fun executeSkipPrevious(requestId: Long) {
        val fallbackSong = _playbackState.value.currentSong ?: queueManager.currentSong
        try {
            val controller = currentController() ?: run {
                if (queueManager.size <= 0) return
                acquireControllerForRequest(requestId, fallbackSong) ?: return
            }
            if (!isCurrentRequest(requestId)) return

            if (controller.currentPosition > 3000L && _playbackState.value.pendingSong == null) {
                controller.seekTo(0L)
                seekReconciler.beginSeek(
                    targetMs = 0L,
                    preSeekPosMs = controller.currentPosition,
                    songId = _playbackState.value.currentSong?.id?.value
                )
                _playbackState.update { it.copy(currentPositionMs = 0L) }
                return
            }
            seekReconciler.clear()
            val isShuffle = controller.shuffleModeEnabled || queueManager.isShuffleEnabled
            if (isShuffle) {
                val activeMediaId = controller.currentMediaItem?.mediaId
                if (activeMediaId != null && queueManager.currentSong?.id?.value != activeMediaId) {
                    queueManager.setCurrentSongById(activeMediaId)
                }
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
                        playQueueMutex.withLock {
                            if (!isCurrentRequest(requestId)) return@withLock
                            publishPreparingState(requestId, prevSong)
                            controller.seekTo(targetIndex, 0L)
                            controller.play()
                            syncPlayerStateIfConfirmed(controller, requestId, prevSong)
                            preloadManager.schedulePreload(queueManager.queue, queueManager.currentIndex)
                        }
                    } else {
                        resolveAndSubmitSingleQueueSong(controller, requestId, prevSong, insertAtStart = true)
                    }
                    return
                }
            }
            if (controller.hasPreviousMediaItem()) {
                val curCtrlIdx = controller.currentMediaItemIndex
                val prevCtrlIdx = when {
                    curCtrlIdx > 0 && curCtrlIdx - 1 < controller.mediaItemCount -> curCtrlIdx - 1
                    controller.repeatMode == Player.REPEAT_MODE_ALL && controller.mediaItemCount > 0 -> controller.mediaItemCount - 1
                    else -> -1
                }
                val targetSong = if (prevCtrlIdx in 0 until controller.mediaItemCount) {
                    queueManager.getSongByMediaId(controller.getMediaItemAt(prevCtrlIdx).mediaId)
                } else null
                playQueueMutex.withLock {
                    if (!isCurrentRequest(requestId)) return@withLock
                    if (targetSong != null) {
                        queueManager.setCurrentSongById(targetSong.id.value)
                        publishPreparingState(requestId, targetSong)
                    }
                    controller.seekToPreviousMediaItem()
                    if (targetSong != null) {
                        syncPlayerStateIfConfirmed(controller, requestId, targetSong)
                    }
                    preloadManager.schedulePreload(queueManager.queue, queueManager.currentIndex)
                }
            } else {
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
                        playQueueMutex.withLock {
                            if (!isCurrentRequest(requestId)) return@withLock
                            publishPreparingState(requestId, prevSong)
                            controller.seekTo(targetIndex, 0L)
                            controller.play()
                            syncPlayerStateIfConfirmed(controller, requestId, prevSong)
                            preloadManager.schedulePreload(queueManager.queue, queueManager.currentIndex)
                        }
                    } else {
                        resolveAndSubmitSingleQueueSong(controller, requestId, prevSong, insertAtStart = true)
                    }
                } else {
                    controller.seekTo(0L)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w(TAG, "skipPrevious: controller unavailable, invalidating", e)
            invalidateController()
            if (isCurrentRequest(requestId)) {
                publishFailureState(
                    requestId = requestId,
                    failedSong = fallbackSong,
                    category = PlaybackFailureCategory.CONTROLLER_UNAVAILABLE,
                    retryable = true
                )
            }
        }
    }

    // Phase 1.1: getController() throws when the service connection fails
    // (cold start race, dead service). These fire-and-forget launches run on
    // a SupervisorJob scope, so a throw here used to crash the process on a
    // routine Shuffle tap. Swallow-and-log: playback state simply stays put.
    override fun toggleShuffle() {
        applyShuffleMode(!queueManager.isShuffleEnabled)
    }

    override fun setShuffleModeEnabled(enabled: Boolean) {
        applyShuffleMode(enabled)
    }

    private fun applyShuffleMode(enabled: Boolean) {
        scope.launch {
            try {
                // Cancel any background neighbor resolution so it cannot race with shuffle toggle.
                synchronized(requestLock) {
                    queueResolutionJob?.cancel()
                    queueResolutionJob = null
                }
                val controller = mediaController ?: getController()
                val activeMediaId = controller.currentMediaItem?.mediaId
                if (activeMediaId != null) {
                    queueManager.setCurrentSongById(activeMediaId)
                }
                // QueueManager owns shuffle order; keep ExoPlayer shuffle disabled
                // so toggling shuffle never triggers a competing internal shuffle order
                // or reloads/resets the currently playing media item.
                controller.shuffleModeEnabled = false
                queueManager.setShuffleModeEnabled(enabled)
                prefs.edit().putBoolean("shuffle_mode", enabled).apply()
                syncControllerQueueAroundActiveItem(controller)
                updateStateFromPlayer(controller)
                preloadManager.schedulePreload(
                    queueManager.queue,
                    queueManager.currentIndex,
                    controller.repeatMode.toDomainRepeatMode()
                )
            } catch (e: Exception) {
                android.util.Log.w(TAG, "applyShuffleMode: controller unavailable", e)
                invalidateController()
            }
        }
    }

    /**
     * Synchronizes [controller]'s media items around the currently playing item to match
     * [QueueManager.queue] without ever replacing, re-preparing, or seeking the active item.
     */
    internal fun syncControllerQueueAroundActiveItem(controller: MediaController) {
        val authoritativeQueue = queueManager.queue
        if (authoritativeQueue.isEmpty()) return
        val count = controller.mediaItemCount
        val curCtrlIdx = controller.currentMediaItemIndex
        val curMediaId = controller.currentMediaItem?.mediaId ?: return
        if (count <= 0 || curCtrlIdx !in 0 until count) return

        val currentIdx = queueManager.currentIndex
        val targetIdx = if (currentIdx in authoritativeQueue.indices &&
            authoritativeQueue[currentIdx].id.value == curMediaId
        ) {
            currentIdx
        } else {
            authoritativeQueue.indexOfFirst { it.id.value == curMediaId }
        }
        if (targetIdx < 0) return
        queueManager.setCurrentIndex(targetIdx)

        val beforeSongs = authoritativeQueue.subList(0, targetIdx)
            .map { raw ->
                val resolved = preloadManager.getResolved(raw)
                if (!raw.isPreviewOnly && resolved.isPreviewOnly) raw else resolved
            }
            .filter { it.uri != android.net.Uri.EMPTY }
        val afterSongs = authoritativeQueue.subList(targetIdx + 1, authoritativeQueue.size)
            .map { raw ->
                val resolved = preloadManager.getResolved(raw)
                if (!raw.isPreviewOnly && resolved.isPreviewOnly) raw else resolved
            }
            .filter { it.uri != android.net.Uri.EMPTY }

        // Avoid tearing down and rebuilding ExoPlayer's timeline when media IDs already match.
        val desiredIds = buildList(beforeSongs.size + 1 + afterSongs.size) {
            beforeSongs.forEach { add(it.id.value) }
            add(curMediaId)
            afterSongs.forEach { add(it.id.value) }
        }
        val existingMatches = count == desiredIds.size && desiredIds.indices.all { i ->
            try {
                controller.getMediaItemAt(i).mediaId == desiredIds[i]
            } catch (_: Exception) {
                false
            }
        }
        if (existingMatches) return

        val beforeItems = beforeSongs.map { SongMediaItemMapper.toMediaItem(it) }
        val afterItems = afterSongs.map { SongMediaItemMapper.toMediaItem(it) }

        if (curCtrlIdx > 0) {
            controller.removeMediaItems(0, curCtrlIdx)
        }
        val updatedCount = controller.mediaItemCount
        if (updatedCount > 1) {
            controller.removeMediaItems(1, updatedCount)
        }

        if (beforeItems.isNotEmpty()) {
            controller.addMediaItems(0, beforeItems)
        }
        if (afterItems.isNotEmpty()) {
            controller.addMediaItems(afterItems)
        }
    }

    private fun Int.toDomainRepeatMode(): RepeatMode = when (this) {
        Player.REPEAT_MODE_ALL -> RepeatMode.REPEAT_ALL
        Player.REPEAT_MODE_ONE -> RepeatMode.REPEAT_ONE
        else -> RepeatMode.OFF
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
                preloadManager.schedulePreload(
                    queueManager.queue,
                    queueManager.currentIndex,
                    nextMode.toDomainRepeatMode()
                )
            } catch (e: Exception) {
                android.util.Log.w(TAG, "cycleRepeatMode: controller unavailable, invalidating", e)
                invalidateController()
            }
        }
    }

    override fun playQueueIndex(index: Int) {
        val currentQueue = queueManager.queue
        val targetSong = currentQueue.getOrNull(index) ?: return

        val (requestId, job) = synchronized(requestLock) {
            val id = activePlayRequestId.incrementAndGet()
            activeRequestJob?.cancel()
            queueResolutionJob?.cancel()
            queueResolutionJob = null
            artworkEnrichmentJob?.cancel()
            artworkEnrichmentJob = null

            val controllerSnapshot = mediaController
            val activeMediaId = try {
                controllerSnapshot?.currentMediaItem?.mediaId
            } catch (_: Exception) {
                null
            }
            val needsImmediateResolving =
                activeMediaId != targetSong.id.value ||
                    _playbackState.value.lifecycleState == PlaybackLifecycleState.RESOLVING ||
                    _playbackState.value.lifecycleState == PlaybackLifecycleState.FAILED

            if (needsImmediateResolving) {
                lastPlayRequest = RecordedPlayRequest(currentQueue.toList(), index, _playbackContext.value)
                // Only emit RESOLVING immediately when we don't already have the item loaded in controller
                val targetAlreadyLoaded = try {
                    controllerSnapshot != null && (0 until controllerSnapshot.mediaItemCount).any { i ->
                        controllerSnapshot.getMediaItemAt(i).mediaId == targetSong.id.value
                    }
                } catch (_: Exception) {
                    false
                }
                if (!targetAlreadyLoaded) {
                    publishResolvingState(id, targetSong)
                }
            }

            val launched = scope.launch(start = CoroutineStart.LAZY) {
                executePlayQueueIndex(id, currentQueue, index, targetSong)
            }
            activeRequestJob = launched
            id to launched
        }
        job.start()
    }

    private suspend fun executePlayQueueIndex(
        requestId: Long,
        snapshotQueue: List<Song>,
        index: Int,
        targetSong: Song
    ) {
        try {
            val currentQueue = queueManager.queue.ifEmpty { snapshotQueue }
            val resolvedTargetSong = currentQueue.getOrNull(index) ?: targetSong
            val controller = currentController() ?: run {
                executePlayQueueRequest(requestId, currentQueue, index, _playbackContext.value, null, resolvedTargetSong)
                return
            }
            if (!isCurrentRequest(requestId)) return

            val activeMediaId = controller.currentMediaItem?.mediaId
            val targetInController = (0 until controller.mediaItemCount).firstOrNull { i ->
                controller.getMediaItemAt(i).mediaId == resolvedTargetSong.id.value
            }
            if (activeMediaId == resolvedTargetSong.id.value && targetInController == controller.currentMediaItemIndex) {
                // Already the active playing/paused media item: preserve its playback position.
                queueManager.setCurrentIndex(index)
                if (!controller.isPlaying) {
                    controller.play()
                }
                updateStateFromPlayer(controller)
                preloadManager.schedulePreload(queueManager.queue, index)
            } else if (targetInController != null) {
                playQueueMutex.withLock {
                    if (!isCurrentRequest(requestId)) return@withLock
                    seekReconciler.clear()
                    queueManager.setCurrentIndex(index)
                    publishPreparingState(requestId, resolvedTargetSong)
                    controller.seekTo(targetInController, 0L)
                    controller.play()
                    syncPlayerStateIfConfirmed(controller, requestId, resolvedTargetSong)
                    preloadManager.schedulePreload(queueManager.queue, index)
                }
            } else if (index in currentQueue.indices) {
                publishResolvingState(requestId, resolvedTargetSong)
                executePlayQueueRequest(requestId, currentQueue, index, _playbackContext.value, null, resolvedTargetSong)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w(TAG, "playQueueIndex: controller unavailable", e)
            invalidateController()
            if (isCurrentRequest(requestId)) {
                publishFailureState(
                    requestId = requestId,
                    failedSong = targetSong,
                    category = PlaybackFailureCategory.CONTROLLER_UNAVAILABLE,
                    retryable = true
                )
            }
        }
    }

    override fun scheduleArtworkPreload(queue: List<Song>, index: Int) {
        preloadManager.scheduleArtworkPreload(queue, index)
    }

    private fun resolveCachedArtworkBytes(artworkUri: Uri?): ByteArray? {
        if (artworkUri == null || artworkUri == Uri.EMPTY) return null
        return try {
            val memoryCache = Coil.imageLoader(context).memoryCache ?: return null
            val bitmap = memoryCache[MemoryCache.Key(artworkMemoryCacheKey(artworkUri, ARTWORK_THUMBNAIL_SIZE_PX))]?.bitmap
                ?: memoryCache[MemoryCache.Key(artworkMemoryCacheKey(artworkUri, ARTWORK_CAROUSEL_SIZE_PX))]?.bitmap
                ?: memoryCache[MemoryCache.Key(artworkUri.toString())]?.bitmap
                ?: return null
            val stream = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.PNG, 90, stream)
            stream.toByteArray()
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun resolveArtworkBytes(artworkUri: Uri?): ByteArray? {
        if (artworkUri == null || artworkUri == Uri.EMPTY) return null
        return withContext(ioDispatcher) {
            try {
                val request = ImageRequest.Builder(context)
                    .data(artworkUri)
                    .size(ARTWORK_THUMBNAIL_SIZE_PX, ARTWORK_THUMBNAIL_SIZE_PX)
                    .allowHardware(false)
                    .build()
                val result = Coil.imageLoader(context).execute(request)
                if (result is SuccessResult) {
                    val bitmap = (result.drawable as? BitmapDrawable)?.bitmap
                    if (bitmap != null) {
                        val stream = ByteArrayOutputStream()
                        bitmap.compress(Bitmap.CompressFormat.PNG, 90, stream)
                        stream.toByteArray()
                    } else null
                } else null
            } catch (_: Exception) {
                null
            }
        }
    }

    private fun markQueueUserModified() {
        recommendationJob?.cancel()
        recommendationJob = null
        contextGenerationCounter.incrementAndGet()
        _playbackContext.update { current ->
            val updatedType = if (
                current.type == PlaybackContextType.SINGLE ||
                current.type == PlaybackContextType.SINGLE_RECOMMENDATIONS
            ) {
                PlaybackContextType.MANUAL_QUEUE
            } else {
                current.type
            }
            current.copy(type = updatedType, isUserModifiedQueue = true)
        }
        _playbackState.update { it.copy(playbackContext = _playbackContext.value) }
    }

    override fun removeQueueItem(index: Int) {
        markQueueUserModified()
        scope.launch {
            try {
                val targetSong = queueManager.queue.getOrNull(index)
                val controller = currentController()
                if (controller != null && targetSong != null) {
                    val ctrlIndex = (0 until controller.mediaItemCount).firstOrNull { i ->
                        controller.getMediaItemAt(i).mediaId == targetSong.id.value
                    }
                    if (ctrlIndex != null) {
                        controller.removeMediaItem(ctrlIndex)
                    }
                }
                queueManager.removeAt(index)
                preloadManager.schedulePreload(queueManager.queue, queueManager.currentIndex)
            } catch (e: Exception) {
                android.util.Log.w(TAG, "removeQueueItem: error", e)
            }
        }
    }

    override fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        markQueueUserModified()
        scope.launch {
            try {
                val movedSong = queueManager.queue.getOrNull(fromIndex)
                val moved = queueManager.move(fromIndex, toIndex)
                if (!moved) return@launch
                val controller = currentController()
                if (controller != null && movedSong != null) {
                    // Build a single ID->index map instead of 3 separate O(N) IPC loops.
                    val ctrlCount = controller.mediaItemCount
                    val idToCtrl = HashMap<String, Int>(ctrlCount)
                    for (i in 0 until ctrlCount) {
                        val id = controller.getMediaItemAt(i).mediaId
                        idToCtrl.putIfAbsent(id, i)
                    }
                    val fromCtrl = idToCtrl[movedSong.id.value]
                    if (fromCtrl != null) {
                        val newQueue = queueManager.queue
                        val newIdx = newQueue.indexOfFirst { it.id.value == movedSong.id.value }
                        val nextNeighborId = newQueue.getOrNull(newIdx + 1)?.id?.value
                        val prevNeighborId = newQueue.getOrNull(newIdx - 1)?.id?.value
                        val toCtrl = when {
                            nextNeighborId != null -> {
                                val neighborIdx = idToCtrl[nextNeighborId]
                                if (neighborIdx != null) {
                                    if (fromCtrl < neighborIdx) (neighborIdx - 1).coerceAtLeast(0) else neighborIdx
                                } else toIndex.coerceIn(0, (ctrlCount - 1).coerceAtLeast(0))
                            }
                            prevNeighborId != null -> {
                                val neighborIdx = idToCtrl[prevNeighborId]
                                if (neighborIdx != null) {
                                    if (fromCtrl > neighborIdx) (neighborIdx + 1).coerceAtMost(ctrlCount - 1) else neighborIdx
                                } else toIndex.coerceIn(0, (ctrlCount - 1).coerceAtLeast(0))
                            }
                            else -> toIndex.coerceIn(0, (ctrlCount - 1).coerceAtLeast(0))
                        }
                        if (fromCtrl != toCtrl) {
                            controller.moveMediaItem(fromCtrl, toCtrl)
                        }
                    }
                }
                preloadManager.schedulePreload(
                    queueManager.queue,
                    queueManager.currentIndex,
                    controller?.repeatMode?.toDomainRepeatMode() ?: RepeatMode.OFF
                )
            } catch (e: Exception) {
                android.util.Log.w(TAG, "moveQueueItem: error", e)
            }
        }
    }

    override fun clearQueue() {
        acceptNewRequest()
        contextGenerationCounter.incrementAndGet()
        _playbackContext.value = PlaybackContext.None
        explicitTargetAwaitingReady = false
        lastPlayRequest = null
        val now = System.currentTimeMillis()
        if (lastPlayTimestamp > 0L) {
            activeSessionListenedMs += (now - lastPlayTimestamp)
            lastPlayTimestamp = 0L
        }
        flushActivePlaybackSession(final = true)
        preloadManager.invalidate()
        seekReconciler.clear()

        scope.launch {
            try {
                val controller = currentController()
                controller?.clearMediaItems()
                queueManager.clear()
                _playbackState.update {
                    it.copy(
                        currentSong = null,
                        isPlaying = false,
                        isBuffering = false,
                        currentPositionMs = 0L,
                        durationMs = 0L,
                        lifecycleState = PlaybackLifecycleState.IDLE,
                        pendingSong = null,
                        confirmedMediaId = null,
                        activePlayerSong = null,
                        isPlayerCurrentlyPlaying = false,
                        error = null,
                        playbackContext = PlaybackContext.None
                    )
                }
            } catch (e: Exception) {
                android.util.Log.w(TAG, "clearQueue: error", e)
            }
        }
    }

    override fun retryFailedPlayback() {
        val currentError = _playbackState.value.error
        if (currentError != null && !currentError.retryable) return
        val snapshot = lastPlayRequest
        val failedSong = currentError?.failedSong ?: _playbackState.value.currentSong
        when {
            snapshot != null -> {
                val (_, job) = enqueuePlayQueueRequest(snapshot.songs, snapshot.startIndex, snapshot.context, snapshot.shuffleOverride)
                job.start()
            }
            failedSong != null -> {
                val (_, job) = enqueuePlayQueueRequest(listOf(failedSong), 0, PlaybackContext.single(failedSong.title), null)
                job.start()
            }
        }
    }

    private fun extractHttpStatusCode(error: Throwable): Int? {
        var cause: Throwable? = error
        while (cause != null) {
            if (cause is androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException) {
                return cause.responseCode
            }
            cause = cause.cause
        }
        return null
    }

    override fun beginExternalResolution(song: Song) {
        beginExternalResolutionWithToken(song)
    }

    override fun beginExternalResolutionWithToken(song: Song): Long {
        val requestId = acceptNewRequest(cancelActiveJob = true)
        lastStreamRefreshMediaId = null
        publishResolvingState(requestId, song)
        return requestId
    }

    override fun failExternalResolution(
        song: Song,
        category: PlaybackFailureCategory,
        retryable: Boolean
    ) {
        val currentState = _playbackState.value
        if (currentState.lifecycleState == PlaybackLifecycleState.RESOLVING &&
            currentState.currentSong?.id == song.id
        ) {
            publishFailureState(
                requestId = currentState.activeRequestId,
                failedSong = song,
                category = category,
                retryable = retryable
            )
        }
    }

    override fun failExternalResolution(
        requestId: Long,
        song: Song,
        category: PlaybackFailureCategory,
        retryable: Boolean
    ) {
        if (requestId == 0L) {
            failExternalResolution(song, category, retryable)
            return
        }
        if (!isCurrentRequest(requestId)) return
        val currentState = _playbackState.value
        if (currentState.lifecycleState == PlaybackLifecycleState.RESOLVING) {
            publishFailureState(
                requestId = requestId,
                failedSong = song,
                category = category,
                retryable = retryable
            )
        }
    }

    override fun clearError() {
        _playbackState.update { state ->
            if (state.error == null && state.lifecycleState != PlaybackLifecycleState.FAILED) {
                state
            } else {
                val fallbackSong = state.activePlayerSong ?: state.currentSong
                val fallbackLifecycle = when {
                    state.isPlayerCurrentlyPlaying -> PlaybackLifecycleState.PLAYING
                    fallbackSong != null && state.confirmedMediaId != null -> PlaybackLifecycleState.READY
                    else -> PlaybackLifecycleState.IDLE
                }
                state.copy(
                    currentSong = if (fallbackLifecycle == PlaybackLifecycleState.IDLE) null else fallbackSong,
                    isPlaying = state.isPlayerCurrentlyPlaying,
                    lifecycleState = fallbackLifecycle,
                    error = null
                )
            }
        }
    }
}

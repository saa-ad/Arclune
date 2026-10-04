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
            _playbackState.update {
                it.copy(
                    isPlaying = false,
                    isBuffering = false
                )
            }
            if (mediaController?.hasNextMediaItem() == true) {
                mediaController?.seekToNextMediaItem()
                mediaController?.prepare()
                mediaController?.play()
            }
        }
    }

    private suspend fun getController(): MediaController = controllerMutex.withLock {
        mediaController?.let { return it }

        suspendCancellableCoroutine { continuation ->
            val sessionToken = SessionToken(
                context,
                ComponentName(context, ArclunePlaybackService::class.java)
            )
            val controllerFuture = MediaController.Builder(context, sessionToken).buildAsync()
            controllerFuture.addListener(
                {
                    try {
                        val controller = controllerFuture.get()
                        mediaController = controller
                        controller.addListener(playerListener)
                        val persistentShuffle = prefs.getBoolean("shuffle_mode", false)
                        controller.shuffleModeEnabled = persistentShuffle
                        updateStateFromPlayer(controller)
                        continuation.resume(controller)
                    } catch (e: Exception) {
                        continuation.resumeWithException(e)
                    }
                },
                ContextCompat.getMainExecutor(context)
            )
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
        // Resolve any saved provider tracks to get playable URIs
        val resolvedSongs = songResolver.resolveQueue(songs)
        // Phase 1.1: MediaItem mapping allocates a Bundle + extras per item.
        // For large queues that is 50-150ms of CPU — build it off Main and
        // enter the Main block only for the controller IPC sequence.
        val mediaItems = withContext(ioDispatcher) {
            resolvedSongs.map { SongMediaItemMapper.toMediaItem(it) }
        }
        withContext(mainDispatcher) {
            val controller = getController()
            val safeStartIndex = startIndex.coerceIn(0, resolvedSongs.lastIndex)
            queueManager.setQueue(resolvedSongs, safeStartIndex)

            controller.setMediaItems(mediaItems, safeStartIndex, 0L)
            controller.prepare()
            controller.play()

            _playbackState.update {
                it.copy(
                    currentSong = resolvedSongs[safeStartIndex],
                    isPlaying = true
                )
            }
        }
    }

    override fun pause() {
        scope.launch {
            mediaController?.pause()
        }
    }

    override fun resume() {
        scope.launch {
            mediaController?.play()
        }
    }

    override fun seekTo(positionMs: Long) {
        scope.launch {
            val controller = mediaController ?: return@launch
            controller.seekTo(positionMs.coerceAtLeast(0L))
            _playbackState.update { it.copy(currentPositionMs = positionMs) }
        }
    }

    override fun skipNext() {
        scope.launch {
            val controller = mediaController ?: return@launch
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
        }
    }

    override fun skipPrevious() {
        scope.launch {
            val controller = mediaController ?: return@launch
            if (controller.currentPosition > 3000L) {
                controller.seekTo(0L)
            } else if (controller.hasPreviousMediaItem()) {
                controller.seekToPreviousMediaItem()
            } else {
                controller.seekTo(0L)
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
                android.util.Log.w("PlaybackController", "toggleShuffle: controller unavailable", e)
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
                android.util.Log.w("PlaybackController", "setShuffleModeEnabled: controller unavailable", e)
            }
        }
    }

    override fun cycleRepeatMode() {
        scope.launch {
            val controller = mediaController ?: return@launch
            val nextMode = when (controller.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_OFF
                else -> Player.REPEAT_MODE_OFF
            }
            controller.repeatMode = nextMode
            updateStateFromPlayer(controller)
        }
    }
}

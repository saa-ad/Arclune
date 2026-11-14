package com.arclune.playback.service

import android.app.PendingIntent
import android.content.Intent
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.arclune.MainActivity
import com.arclune.playback.AudioSessionBroadcaster
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val TAG = "ArclunePlaybackService"

@AndroidEntryPoint
@UnstableApi
class ArclunePlaybackService : MediaSessionService() {

    @Inject lateinit var audioSessionBroadcaster: AudioSessionBroadcaster
    @Inject lateinit var visualizerController: com.arclune.domain.visualizer.VisualizerController
    @Inject lateinit var settingsRepository: com.arclune.domain.repository.SettingsRepository

    private var player: ExoPlayer? = null
    private var mediaSession: MediaSession? = null

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var sessionMonitorJob: Job? = null
    @Volatile private var configuredCrossfadeMs: Int = 0

    /**
     * Primary audio session listener via Player.Listener.
     */
    private val audioSessionListener = object : Player.Listener {
        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            Log.d(TAG, "Player.Listener.onAudioSessionIdChanged → $audioSessionId")
            if (audioSessionId != 0 && audioSessionId != C.AUDIO_SESSION_ID_UNSET) {
                audioSessionBroadcaster.onSessionId(audioSessionId)
                stopSessionIdMonitor()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            Log.d(TAG, "onPlaybackStateChanged → $playbackState")
            checkAndUpdateSessionId("onPlaybackStateChanged($playbackState)")
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            Log.d(TAG, "onIsPlayingChanged → $isPlaying")
            checkAndUpdateSessionId("onIsPlayingChanged($isPlaying)")
            visualizerController.setPlaying(isPlaying)
            if (isPlaying) {
                startSessionIdMonitor()
            } else {
                stopSessionIdMonitor()
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            Log.d(TAG, "onMediaItemTransition → reason=$reason")
            checkAndUpdateSessionId("onMediaItemTransition")
            visualizerController.onTrackChanged()

            // Non-overlapping gapless playback: maintain full volume steadily across transitions
            val activePlayer = player
            if (activePlayer != null) {
                activePlayer.volume = 1.0f
            }
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int
        ) {
            // Seeks must discard stale PCM history so the spectrogram/waveform
            // never display pre-seek audio as though it belongs to the new position.
            if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                visualizerController.onSeek()
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            logPlaybackFailure("audioSessionListener", error)
        }
    }

    /**
     * Dedicated error listener logging playback failures with HTTP code and error details to ARCLUNE_PLAYBACK.
     */
    private val playbackErrorListener = object : Player.Listener {
        override fun onPlayerError(error: PlaybackException) {
            logPlaybackFailure("Player.Listener", error)
        }
    }

    /**
     * Low-level AnalyticsListener for direct AudioSink audioSessionId dispatch.
     * MediaCodecAudioRenderer dispatches directly to AnalyticsCollector.
     */
    private val analyticsListener = object : AnalyticsListener {
        override fun onAudioSessionIdChanged(
            eventTime: AnalyticsListener.EventTime,
            audioSessionId: Int
        ) {
            Log.d(TAG, "AnalyticsListener.onAudioSessionIdChanged → $audioSessionId")
            if (audioSessionId != 0 && audioSessionId != C.AUDIO_SESSION_ID_UNSET) {
                audioSessionBroadcaster.onSessionId(audioSessionId)
                stopSessionIdMonitor()
            }
        }

        override fun onPlayerError(
            eventTime: AnalyticsListener.EventTime,
            error: PlaybackException
        ) {
            logPlaybackFailure("AnalyticsListener", error)
        }
    }

    private fun logPlaybackFailure(source: String, error: PlaybackException) {
        var httpResponseCode: Int? = null
        var cause: Throwable? = error.cause
        while (cause != null) {
            if (cause is HttpDataSource.InvalidResponseCodeException) {
                httpResponseCode = cause.responseCode
                break
            }
            cause = cause.cause
        }
        Log.e(
            "ARCLUNE_PLAYBACK",
            "Playback failed ($source): exceptionType=${error.javaClass.name}, errorCode=${error.errorCode} (${error.errorCodeName}), httpResponseCode=$httpResponseCode, message=${error.message}",
            error
        )
    }

    override fun onCreate() {
        super.onCreate()
        Log.d(TAG, "onCreate")

        val audioAttributes = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .setUsage(C.USAGE_MEDIA)
            .build()

        // Media sources require standard Desktop Chrome User-Agent to prevent HTTP 403 Forbidden.
        // ccMixter's content server blocks hotlinked requests without a Referer.
        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent("Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
            .setDefaultRequestProperties(mapOf("Referer" to "https://ccmixter.org/"))
        val mediaSourceFactory =
            DefaultMediaSourceFactory(DefaultDataSource.Factory(this, httpFactory))

        // Configure AudioSink with TeeAudioProcessor for direct decoded PCM analysis
        val audioSinkBuilder = androidx.media3.exoplayer.audio.DefaultAudioSink.Builder(this)
        visualizerController.audioBufferSink?.let { sink ->
            audioSinkBuilder.setAudioProcessors(arrayOf(androidx.media3.exoplayer.audio.TeeAudioProcessor(sink)))
        }
        val audioSink = audioSinkBuilder.build()

        val renderersFactory = object : androidx.media3.exoplayer.DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: android.content.Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): androidx.media3.exoplayer.audio.AudioSink {
                return audioSink
            }
        }

        val exoPlayer = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
        // Phase 1.2: hold a partial wake lock during playback so the CPU
        // cannot sleep mid-track when the screen is off (foreground service
        // alone does not guarantee this on all devices). Released with the
        // player; no UX or API-surface change.
        exoPlayer.setWakeMode(C.WAKE_MODE_LOCAL)

        exoPlayer.addListener(audioSessionListener)
        exoPlayer.addListener(playbackErrorListener)
        exoPlayer.addAnalyticsListener(analyticsListener)

        val initialSessionId = exoPlayer.audioSessionId
        Log.d(TAG, "Initial audioSessionId after build → $initialSessionId")
        if (initialSessionId != 0 && initialSessionId != C.AUDIO_SESSION_ID_UNSET) {
            audioSessionBroadcaster.onSessionId(initialSessionId)
        }

        player = exoPlayer

        val sessionActivityPendingIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        mediaSession = MediaSession.Builder(this, exoPlayer)
            .setSessionActivity(sessionActivityPendingIntent)
            .setCallback(MediaSessionCallback())
            .build()

        serviceScope.launch {
            try {
                settingsRepository.crossfadeDurationMs.collect { duration ->
                    configuredCrossfadeMs = duration
                }
            } catch (_: Exception) {}
        }
    }

    private fun checkAndUpdateSessionId(source: String) {
        val currentId = player?.audioSessionId ?: 0
        Log.d(TAG, "checkAndUpdateSessionId ($source) → $currentId")
        if (currentId != 0 && currentId != C.AUDIO_SESSION_ID_UNSET) {
            audioSessionBroadcaster.onSessionId(currentId)
            stopSessionIdMonitor()
        }
    }

    /**
     * Lifecycle-safe fallback monitor: if audio session ID is still 0 when playback
     * begins, checks player.audioSessionId every 100ms for up to 3 seconds until available.
     */
    private fun startSessionIdMonitor() {
        if (audioSessionBroadcaster.audioSessionId.value != 0) return
        sessionMonitorJob?.cancel()
        sessionMonitorJob = serviceScope.launch {
            var attempts = 0
            while (isActive && attempts < 30) {
                val currentId = player?.audioSessionId ?: 0
                if (currentId != 0 && currentId != C.AUDIO_SESSION_ID_UNSET) {
                    Log.d(TAG, "Session ID monitor resolved ID → $currentId (attempt $attempts)")
                    audioSessionBroadcaster.onSessionId(currentId)
                    break
                }
                delay(100L)
                attempts++
            }
        }
    }

    private fun stopSessionIdMonitor() {
        sessionMonitorJob?.cancel()
        sessionMonitorJob = null
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Recents swipe-away pauses playback (position/queue/session preserved).
        // Plain backgrounding (Home/app switch) never reaches this callback,
        // so background playback is unaffected. Idle/empty player: stop service.
        if (TaskRemovalPlaybackPolicy.onTaskRemoved(mediaSession?.player) ==
            TaskRemovalAction.StopService
        ) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        Log.d(TAG, "onDestroy")
        visualizerController.release()
        stopSessionIdMonitor()
        serviceScope.cancel()
        try {
            player?.removeListener(playbackErrorListener)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to remove playback error listener", e)
        }
        try {
            player?.removeListener(audioSessionListener)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to remove audio session listener", e)
        }
        try {
            player?.removeAnalyticsListener(analyticsListener)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to remove analytics listener", e)
        }
        // Phase 1.2: release independently. The old `mediaSession?.run{}`
        // shape skipped the player release entirely when the session was
        // null (partial init failure), leaking ExoPlayer past service death.
        // Order preserved (player, then session); each guarded so one
        // failing release cannot block the other.
        val sessionToRelease = mediaSession
        mediaSession = null
        val playerToRelease = player
        player = null
        try {
            playerToRelease?.release()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to release player", e)
        }
        try {
            sessionToRelease?.release()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to release media session", e)
        }
        audioSessionBroadcaster.onSessionId(0)
        super.onDestroy()
    }

    private class MediaSessionCallback : MediaSession.Callback {
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>
        ): ListenableFuture<List<MediaItem>> {
            return Futures.immediateFuture(mediaItems)
        }
    }
}

/**
 * What [ArclunePlaybackService.onTaskRemoved] decided for the player.
 */
internal enum class TaskRemovalAction {
    /** Active playback was paused; position, queue and session are kept. */
    Paused,

    /** Nothing to pause (idle/empty); the service may stop itself. */
    StopService
}

/**
 * Recents-dismiss playback policy, extracted for unit testing.
 *
 * The framework invokes `Service.onTaskRemoved` only when the app task is
 * explicitly removed from Recents — never for Home/app-switch/lock — so
 * pausing here cannot affect normal background playback.
 *
 * The operation is a single lightweight `pause()` (position preserved by
 * player contract; no queue/metadata/history/file changes, no Main-thread
 * or blocking work). Cancellation/state-restore are owned by the player.
 */
internal object TaskRemovalPlaybackPolicy {
    fun onTaskRemoved(player: Player?): TaskRemovalAction {
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            return TaskRemovalAction.StopService
        }
        player.pause()
        return TaskRemovalAction.Paused
    }
}

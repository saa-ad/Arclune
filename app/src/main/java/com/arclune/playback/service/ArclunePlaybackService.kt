package com.arclune.playback.service

import android.app.PendingIntent
import android.content.Intent
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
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

    private var player: ExoPlayer? = null
    private var mediaSession: MediaSession? = null

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var sessionMonitorJob: Job? = null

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
    }

    override fun onCreate() {
        super.onCreate()
        Log.d(TAG, "onCreate")

        val audioAttributes = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .setUsage(C.USAGE_MEDIA)
            .build()

        // ccMixter's content server blocks hotlinked requests without a Referer.
        // A single default property is enough — other hosts ignore an extra header.
        val httpFactory = DefaultHttpDataSource.Factory()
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

        exoPlayer.addListener(audioSessionListener)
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
        val activePlayer = mediaSession?.player
        if (activePlayer == null || !activePlayer.playWhenReady || activePlayer.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        Log.d(TAG, "onDestroy")
        visualizerController.release()
        stopSessionIdMonitor()
        serviceScope.cancel()
        player?.removeListener(audioSessionListener)
        player?.removeAnalyticsListener(analyticsListener)
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        player = null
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

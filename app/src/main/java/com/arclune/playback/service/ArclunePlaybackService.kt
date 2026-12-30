/*
 * Copyright (C) 2026 Arclune Contributors
 * Media3 ResolvingDataSource, OkHttpDataSource, CacheDataSource, chunked subrange,
 * and 403/410 cache invalidation adapted from BeatWave v6.1.1 & vivi-music (GPL-3.0).
 * Licensed under the GNU General Public License v3.0 (GPL-3.0).
 */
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
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.mp3.Mp3Extractor
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.arclune.MainActivity
import com.arclune.domain.model.RepeatMode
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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

private const val TAG = "ArclunePlaybackService"

@AndroidEntryPoint
@UnstableApi
class ArclunePlaybackService : MediaSessionService() {

    @Inject lateinit var audioSessionBroadcaster: AudioSessionBroadcaster
    @Inject lateinit var visualizerController: com.arclune.domain.visualizer.VisualizerController
    @Inject lateinit var settingsRepository: com.arclune.domain.repository.SettingsRepository
    @Inject lateinit var queueManager: com.arclune.playback.queue.QueueManager
    @Inject lateinit var ytmStreamResolver: com.arclune.data.discovery.ytm.YouTubeMusicStreamResolver
    @Inject lateinit var streamCacheManager: com.arclune.playback.cache.PlaybackStreamCacheManager

    private var player: ExoPlayer? = null
    private var mediaSession: MediaSession? = null
    private var playbackCache: SimpleCache? = null
    private var cacheDatabaseProvider: StandaloneDatabaseProvider? = null
    private var mediaOkHttpClient: okhttp3.OkHttpClient? = null

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var sessionMonitorJob: Job? = null
    private var widgetRefreshJob: Job? = null
    private var crossfadeJob: Job? = null
    @Volatile private var isVisualizerEnabledPref: Boolean = true
    @Volatile private var crossfadeDurationMsPref: Int = 0
    @Volatile private var fadeOutStartedForMediaId: String? = null

    private fun cancelCrossfadeAndRestoreVolume() {
        crossfadeJob?.cancel()
        crossfadeJob = null
        fadeOutStartedForMediaId = null
        player?.let { if (it.volume != 1.0f) it.volume = 1.0f }
    }

    /**
     * Lightweight single-engine audio fade transition driven by `crossfadeDurationMs`.
     * Preserves AGENTS.md single-ExoPlayer invariant (zero second player, zero duplicated audio,
     * zero queue mutation). Immediately cancels and restores 1.0f volume on pause, seek, manual
     * skip, error, or destroy.
     */
    private fun startFadeInIfAppropriate() {
        val activePlayer = player ?: return
        val fadeInMs = (crossfadeDurationMsPref / 2).coerceIn(0, 800)
        if (fadeInMs <= 0) {
            cancelCrossfadeAndRestoreVolume()
            return
        }
        crossfadeJob?.cancel()
        fadeOutStartedForMediaId = null
        crossfadeJob = serviceScope.launch {
            val steps = 12
            val stepDelay = (fadeInMs / steps).toLong().coerceAtLeast(16L)
            activePlayer.volume = 0.08f
            for (i in 1..steps) {
                if (!isActive || !activePlayer.isPlaying) {
                    activePlayer.volume = 1.0f
                    return@launch
                }
                activePlayer.volume = (0.08f + (0.92f * i / steps)).coerceIn(0f, 1.0f)
                delay(stepDelay)
            }
            activePlayer.volume = 1.0f
        }
    }

    private fun scheduleOutgoingFadeMonitor() {
        val activePlayer = player ?: return
        val fadeOutMs = (crossfadeDurationMsPref / 2).coerceIn(0, 1200)
        if (fadeOutMs <= 0 || !activePlayer.isPlaying) return
        if (crossfadeJob?.isActive == true) return
        crossfadeJob = serviceScope.launch {
            while (isActive && activePlayer.isPlaying) {
                val duration = activePlayer.duration
                val position = activePlayer.currentPosition
                val mediaId = activePlayer.currentMediaItem?.mediaId
                val canFadeOut = fadeOutMs > 0 &&
                    activePlayer.hasNextMediaItem() &&
                    activePlayer.repeatMode != Player.REPEAT_MODE_ONE &&
                    duration > fadeOutMs * 4L &&
                    position > 0L &&
                    mediaId != null &&
                    fadeOutStartedForMediaId != mediaId
                if (canFadeOut) {
                    val remaining = duration - position
                    if (remaining <= fadeOutMs) {
                        fadeOutStartedForMediaId = mediaId
                        val steps = 12
                        val stepDelay = (remaining / steps).coerceAtLeast(16L)
                        for (i in 1..steps) {
                            if (!isActive || !activePlayer.isPlaying || activePlayer.currentMediaItem?.mediaId != mediaId) {
                                activePlayer.volume = 1.0f
                                return@launch
                            }
                            activePlayer.volume = (1.0f - (0.92f * i / steps)).coerceIn(0.08f, 1.0f)
                            delay(stepDelay)
                        }
                        return@launch
                    }
                    delay(((remaining - fadeOutMs) / 2L).coerceIn(100L, 1_000L))
                } else {
                    delay(400L)
                }
            }
            activePlayer.volume = 1.0f
        }
    }

    private fun updateWidgets() {
        val mediaId = player?.currentMediaItem?.mediaId
        if (mediaId != null) {
            val index = queueManager.findSongIndexById(mediaId)
            if (index >= 0 && index != queueManager.currentIndex) {
                queueManager.setCurrentIndex(index)
            }
        }
        val currentSong = mediaId?.let { queueManager.getSongByMediaId(it) } ?: queueManager.currentSong
        val isPlaying = player?.isPlaying ?: false
        val positionMs = player?.currentPosition ?: 0L
        val durationMs = player?.duration?.takeIf { it > 0 } ?: (currentSong?.durationMs ?: 0L)
        val repeatMode = when (player?.repeatMode) {
            Player.REPEAT_MODE_ALL -> RepeatMode.REPEAT_ALL
            Player.REPEAT_MODE_ONE -> RepeatMode.REPEAT_ONE
            else -> RepeatMode.OFF
        }
        val upcoming = queueManager.getUpcomingTracks(3, repeatMode)
        com.arclune.ui.widget.ArcluneWidgetUpdater.updateAllWidgets(
            this,
            currentSong,
            isPlaying,
            positionMs,
            durationMs,
            upcoming
        )
    }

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
            updateWidgets()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            Log.d(TAG, "onIsPlayingChanged → $isPlaying")
            checkAndUpdateSessionId("onIsPlayingChanged($isPlaying)")
            visualizerController.setPlaying(isPlaying)
            updateWidgets()
            scheduleWidgetPcmFollowUp(isPlaying)
            if (isPlaying) {
                startSessionIdMonitor()
                scheduleOutgoingFadeMonitor()
            } else {
                stopSessionIdMonitor()
                cancelCrossfadeAndRestoreVolume()
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            Log.d(TAG, "onMediaItemTransition → reason=$reason")
            checkAndUpdateSessionId("onMediaItemTransition")
            visualizerController.onTrackChanged()
            updateWidgets()
            if (player?.isPlaying == true) {
                scheduleWidgetPcmFollowUp(true)
            }

            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && crossfadeDurationMsPref > 0) {
                startFadeInIfAppropriate()
            } else {
                cancelCrossfadeAndRestoreVolume()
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
                cancelCrossfadeAndRestoreVolume()
                visualizerController.onSeek()
                updateWidgets()
                if (player?.isPlaying == true) {
                    scheduleWidgetPcmFollowUp(true)
                    scheduleOutgoingFadeMonitor()
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            cancelCrossfadeAndRestoreVolume()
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
        if (httpResponseCode == 403 || httpResponseCode == 410 || httpResponseCode == 416) {
            val activeUri = player?.currentMediaItem?.localConfiguration?.uri
            val videoId = ytmStreamResolver.parseVideoId(activeUri)
            if (videoId != null) {
                Log.w(TAG, "Invalidating expired/forbidden YTM stream for videoId=$videoId (HTTP $httpResponseCode)")
                ytmStreamResolver.invalidate(videoId)
                runCatching { playbackCache?.removeResource("ytm:$videoId") }
            }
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

        // BeatWave/Media3 DataSource pipeline: OkHttpDataSource -> SimpleCache (100 MB) -> ResolvingDataSource
        // with 10 MB chunked subranges for YouTube Music streams and isolated cache separation from downloads.
        val mediaOkHttpClient = okhttp3.OkHttpClient.Builder()
            .connectionPool(okhttp3.ConnectionPool(10, 5, java.util.concurrent.TimeUnit.MINUTES))
            .protocols(listOf(okhttp3.Protocol.HTTP_2, okhttp3.Protocol.HTTP_1_1))
            .retryOnConnectionFailure(true)
            .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
            .build().also { mediaOkHttpClient = it }
        val okHttpFactory = OkHttpDataSource.Factory(mediaOkHttpClient)
            .setUserAgent("Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0")
        val dbProvider = StandaloneDatabaseProvider(this).also { cacheDatabaseProvider = it }
        val streamCacheDir = java.io.File(cacheDir, "playback_stream_cache")
        val streamCache = SimpleCache(
            streamCacheDir,
            LeastRecentlyUsedCacheEvictor(PLAYBACK_STREAM_CACHE_BYTES),
            dbProvider
        ).also { playbackCache = it }
        val upstreamDefaultFactory = DefaultDataSource.Factory(this, okHttpFactory)
        val cacheFactory = CacheDataSource.Factory()
            .setCache(streamCache)
            .setUpstreamDataSourceFactory(upstreamDefaultFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        streamCacheManager.attach(streamCache, cacheFactory)
        streamCacheManager.attachYtmPrefetchResolver { uri ->
            val videoId = ytmStreamResolver.parseVideoId(uri) ?: return@attachYtmPrefetchResolver null
            val resolved = ytmStreamResolver.resolveBlocking(videoId) ?: return@attachYtmPrefetchResolver null
            com.arclune.playback.cache.PlaybackStreamCacheManager.ResolvedStreamTarget(
                uri = android.net.Uri.parse(resolved.url),
                cacheKey = "ytm:$videoId",
                headers = mapOf("User-Agent" to resolved.userAgent)
            )
        }
        val resolvingFactory = ResolvingDataSource.Factory(cacheFactory) { dataSpec ->
            val scheme = dataSpec.uri.scheme?.lowercase()
            if (scheme == "file" || scheme == "content") {
                return@Factory dataSpec
            }
            val ytmVideoId = ytmStreamResolver.parseVideoId(dataSpec.uri)
            if (ytmVideoId != null) {
                val resolved = ytmStreamResolver.resolveBlocking(ytmVideoId)
                    ?: throw java.io.IOException("Unable to resolve YouTube Music audio stream for $ytmVideoId")
                val headers = dataSpec.httpRequestHeaders.toMutableMap()
                headers["User-Agent"] = resolved.userAgent
                headers.remove("Referer")
                headers.remove("Cookie")
                return@Factory dataSpec.buildUpon()
                    .setUri(android.net.Uri.parse(resolved.url))
                    .setKey("ytm:$ytmVideoId")
                    .setHttpRequestHeaders(headers)
                    .build()
                    .subrange(dataSpec.uriPositionOffset, YTM_CHUNK_LENGTH)
            }
            val host = dataSpec.uri.host?.lowercase().orEmpty()
            if (host == "ccmixter.org" || host.endsWith(".ccmixter.org")) {
                val headers = dataSpec.httpRequestHeaders.toMutableMap()
                headers.putIfAbsent("Referer", "https://ccmixter.org/")
                dataSpec.buildUpon().setHttpRequestHeaders(headers).build()
            } else {
                dataSpec
            }
        }
        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
            .setMp3ExtractorFlags(Mp3Extractor.FLAG_ENABLE_INDEX_SEEKING)
        val mediaSourceFactory = DefaultMediaSourceFactory(resolvingFactory, extractorsFactory)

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
        exoPlayer.addAnalyticsListener(analyticsListener)

        val initialSessionId = exoPlayer.audioSessionId
        Log.d(TAG, "Initial audioSessionId after build → $initialSessionId")
        if (initialSessionId != 0 && initialSessionId != C.AUDIO_SESSION_ID_UNSET) {
            audioSessionBroadcaster.onSessionId(initialSessionId)
        }

        player = exoPlayer

        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            val channel = android.app.NotificationChannel(
                com.arclune.core.common.Constants.PLAYBACK_NOTIFICATION_CHANNEL_ID,
                "Playback",
                android.app.NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Arclune playback controls"
                setShowBadge(false)
            }
            val notificationManager = getSystemService(android.app.NotificationManager::class.java)
            notificationManager?.createNotificationChannel(channel)
        }

        val sessionActivityPendingIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                action = com.arclune.ui.player.PlayerExpansionHub.ACTION_EXPAND_PLAYER
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        mediaSession = MediaSession.Builder(this, exoPlayer)
            .setSessionActivity(sessionActivityPendingIntent)
            .setCallback(MediaSessionCallback())
            .build()

        serviceScope.launch {
            try {
                queueManager.queueFlow.collect {
                    updateWidgets()
                }
            } catch (_: Exception) {}
        }

        serviceScope.launch {
            try {
                settingsRepository.isVisualizerEnabled
                    .distinctUntilChanged()
                    .collect { enabled ->
                        val changed = isVisualizerEnabledPref != enabled
                        isVisualizerEnabledPref = enabled
                        if (changed) {
                            updateWidgets()
                            if (enabled && player?.isPlaying == true) {
                                scheduleWidgetPcmFollowUp(true)
                            }
                        }
                    }
            } catch (_: Exception) {}
        }

        serviceScope.launch {
            try {
                settingsRepository.themeMode
                    .distinctUntilChanged()
                    .drop(1)
                    .collect {
                        updateWidgets()
                    }
            } catch (_: Exception) {}
        }

        serviceScope.launch {
            try {
                settingsRepository.crossfadeDurationMs
                    .distinctUntilChanged()
                    .collect { durationMs ->
                        crossfadeDurationMsPref = durationMs.coerceIn(0, 5000)
                        if (crossfadeDurationMsPref == 0) {
                            cancelCrossfadeAndRestoreVolume()
                        } else if (player?.isPlaying == true) {
                            scheduleOutgoingFadeMonitor()
                        }
                    }
            } catch (_: Exception) {}
        }
    }

    /**
     * Captures the first genuine post-transition PCM visualizer snapshot for home-screen widgets
     * (since initial play/transition callbacks fire before ExoPlayer processes an audible buffer)
     * and performs coarse interactive-only updates so RemoteViews stay current without polling overhead.
     */
    private fun scheduleWidgetPcmFollowUp(isPlayingNow: Boolean) {
        widgetRefreshJob?.cancel()
        if (!isPlayingNow) {
            widgetRefreshJob = null
            return
        }
        widgetRefreshJob = serviceScope.launch {
            if (!com.arclune.ui.widget.ArcluneWidgetUpdater.hasActiveWidgets(this@ArclunePlaybackService)) {
                return@launch
            }
            if (isVisualizerEnabledPref) {
                val firstSignal = withTimeoutOrNull(900L) {
                    visualizerController.visualizerState.firstOrNull { state ->
                        state.isActive &&
                            com.arclune.ui.visualizer.SpectrumRibbonDesign.hasMeaningfulSignal(state.bands)
                    }
                }
                if (firstSignal != null && player?.isPlaying == true) {
                    delay(60L)
                    updateWidgets()
                }
            }
            val powerManager = getSystemService(android.os.PowerManager::class.java)
            while (isActive && player?.isPlaying == true) {
                delay(4_000L)
                if (!com.arclune.ui.widget.ArcluneWidgetUpdater.hasActiveWidgets(this@ArclunePlaybackService)) {
                    break
                }
                if (powerManager?.isInteractive != false) {
                    updateWidgets()
                }
            }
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
        cancelCrossfadeAndRestoreVolume()
        streamCacheManager.detachYtmPrefetchResolver()
        widgetRefreshJob?.cancel()
        widgetRefreshJob = null
        visualizerController.release()
        stopSessionIdMonitor()
        serviceScope.cancel()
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
        try {
            playbackCache?.let { streamCacheManager.detach(it) }
            playbackCache?.release()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to release playback stream cache", e)
        } finally {
            playbackCache = null
            cacheDatabaseProvider = null
        }
        mediaOkHttpClient?.let { client ->
            runCatching { client.connectionPool.evictAll() }
            runCatching { client.dispatcher.executorService.shutdown() }
        }
        mediaOkHttpClient = null
        audioSessionBroadcaster.onSessionId(0)
        super.onDestroy()
    }

    private companion object {
        const val PLAYBACK_STREAM_CACHE_BYTES = 100L * 1024L * 1024L
        const val YTM_CHUNK_LENGTH = 10L * 1024L * 1024L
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

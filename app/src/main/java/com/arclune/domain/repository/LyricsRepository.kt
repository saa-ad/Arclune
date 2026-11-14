package com.arclune.domain.repository

import com.arclune.domain.model.LyricsLine
import com.arclune.domain.model.LyricsSourceOption
import com.arclune.domain.model.LyricsState
import com.arclune.domain.model.Song
import com.arclune.domain.provider.ProviderTrack
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

interface LyricsRepository {
    /**
     * Exposes the current resolved lyrics state as a reactive [Flow] for
     * Jetpack Compose and Media3 playback observation.
     */
    val lyricsState: Flow<LyricsState>
        get() = emptyFlow()

    /**
     * Automatically resolves plain or synchronized lyrics universally using
     * generic metadata (trackId, title, artist, durationMs) via the waterfall
     * resolution strategy and caches the result locally in Room.
     */
    suspend fun resolveLyrics(
        trackId: String,
        title: String,
        artist: String,
        durationMs: Long,
        // Phase 1.4: genuine provider identity for exact-ID lookups. Lets
        // ID-based providers refuse foreign ids instead of querying blindly.
        provider: String? = null
    ): LyricsState = LyricsState.Unavailable

    /**
     * Backward-compatible overload accepting [ProviderTrack].
     */
    suspend fun resolveLyrics(track: ProviderTrack): LyricsState =
        resolveLyrics(
            trackId = track.providerTrackId,
            title = track.title,
            artist = track.artist,
            durationMs = track.durationMs,
            provider = track.providerId
        )

    /**
     * Retrieves parsed lyrics for a local/device [song].
     */
    suspend fun getLyrics(song: Song): List<LyricsLine>

    suspend fun getLyricsOffsetMs(songId: String): Long
    suspend fun setLyricsOffsetMs(songId: String, offsetMs: Long)

    fun clearLyrics() {}

    /**
     * Validated, usable lyrics sources for the current/last resolution.
     * Exactly what Choose lyrics lists — one source of truth with the ranker.
     */
    val lyricsOptions: Flow<List<LyricsSourceOption>>
        get() = emptyFlow()

    /** Provider id of the currently active lyrics source, if known. */
    val activeLyricsProviderId: Flow<String?>
        get() = emptyFlow()

    /**
     * Manual provider override. Applies the already-validated candidate for
     * [providerId] immediately (persisting the preference); falls back to
     * automatic ranking when that provider has no usable candidate, and never
     * persists an invalid preference.
     */
    suspend fun chooseLyricsProvider(
        trackId: String,
        title: String,
        artist: String,
        durationMs: Long,
        providerId: String,
        // Phase 1.4: the song's music-provider identity (distinct from the
        // chosen lyrics [providerId]), for exact-ID provider gating.
        provider: String? = null
    ): LyricsState = LyricsState.Unavailable

    /**
     * Force-refreshes lyrics for a track, bypassing cache, deleting Room entity and local sidecars,
     * and immediately querying the network waterfall.
     */
    suspend fun forceRefreshLyrics(
        trackId: String,
        title: String = "",
        artist: String = "",
        durationMs: Long = 0L,
        filePath: String? = null,
        // Phase 1.4: genuine provider identity for exact-ID lookups.
        provider: String? = null
    ): LyricsState = LyricsState.Unavailable

    suspend fun forceRefreshLyrics(providerTrackId: String): LyricsState =
        forceRefreshLyrics(
            trackId = providerTrackId,
            title = "",
            artist = "",
            durationMs = 0L
        )

    suspend fun forceRefreshLyrics(song: Song): LyricsState =
        forceRefreshLyrics(
            trackId = song.providerTrackId ?: song.id.value,
            title = song.title,
            artist = song.artist,
            durationMs = song.durationMs,
            filePath = song.uri.path,
            provider = song.providerId
        )
}

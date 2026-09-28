package com.arclune.domain.repository

import com.arclune.domain.model.LyricsLine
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
        durationMs: Long
    ): LyricsState = LyricsState.Unavailable

    /**
     * Backward-compatible overload accepting [ProviderTrack].
     */
    suspend fun resolveLyrics(track: ProviderTrack): LyricsState =
        resolveLyrics(
            trackId = track.providerTrackId,
            title = track.title,
            artist = track.artist,
            durationMs = track.durationMs
        )

    /**
     * Retrieves parsed lyrics for a local/device [song].
     */
    suspend fun getLyrics(song: Song): List<LyricsLine>

    suspend fun getLyricsOffsetMs(songId: String): Long
    suspend fun setLyricsOffsetMs(songId: String, offsetMs: Long)

    /**
     * Force-refreshes lyrics for a track, bypassing cache, deleting Room entity and local sidecars,
     * and immediately querying the network waterfall.
     */
    suspend fun forceRefreshLyrics(
        trackId: String,
        title: String = "",
        artist: String = "",
        durationMs: Long = 0L,
        filePath: String? = null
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
            filePath = song.uri.path
        )
}

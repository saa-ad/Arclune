package com.arclune.playback

import android.net.Uri
import com.arclune.domain.model.Song
import com.arclune.domain.provider.MusicProvider
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/**
 * Resolves playable URIs for songs that don't have a direct URI.
 * Currently handles saved provider tracks (source = ARCLUNE_DOWNLOAD, providerId != null).
 * Instantiated directly by [PlaybackControllerImpl]; not part of the Hilt graph.
 */
class SongResolver(
    private val providers: List<@JvmSuppressWildcards MusicProvider>,
    private val ioDispatcher: CoroutineDispatcher
) {

    /**
     * Resolves a [Song] to a playable [Song] with a valid URI.
     * For local device songs and completed downloads, returns the song as-is.
     * For saved provider tracks, resolves the stream URL from the provider.
     */
    suspend fun resolve(song: Song): Song {
        return when {
            !song.isSavedProviderTrack -> song
            song.uri != Uri.EMPTY && song.uri.toString().isNotBlank() -> song
            else -> resolveSavedProviderTrack(song)
        }
    }

    /**
     * Resolves a queue of songs, handling any saved provider tracks.
     */
    suspend fun resolveQueue(songs: List<Song>): List<Song> {
        return songs.map { resolve(it) }
    }

    private suspend fun resolveSavedProviderTrack(song: Song): Song {
        val providerId = song.providerId ?: return song
        val providerTrackId = song.providerTrackId ?: return song

        val provider = providers.find { it.providerId == providerId } ?: return song

        // Get the track from the provider to resolve the stream URL
        val trackResult = withContext(ioDispatcher) {
            provider.getTrack(providerTrackId)
        }

        return when (trackResult) {
            is com.arclune.core.common.Result.Success -> {
                trackResult.data?.let { providerTrack ->
                    val capability = provider.getPlaybackCapability(providerTrack)
                    val streamUrl = when (capability) {
                        is com.arclune.domain.model.PlaybackCapability.FullPlayback -> capability.streamUrl
                        is com.arclune.domain.model.PlaybackCapability.PreviewOnly -> capability.previewUrl
                        else -> null
                    }
                    streamUrl?.let { url ->
                        song.copy(uri = Uri.parse(url))
                    } ?: song
                } ?: song
            }
            is com.arclune.core.common.Result.Error -> song
            else -> song
        }
    }
}
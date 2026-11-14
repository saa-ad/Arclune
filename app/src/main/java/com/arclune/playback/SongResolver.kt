package com.arclune.playback

import android.net.Uri
import com.arclune.domain.model.Song
import com.arclune.domain.provider.MusicProvider
import kotlinx.coroutines.CancellationException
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
     *
     * LOCAL FILE FALLBACK: a downloaded track whose `file://` URI no longer exists
     * on disk (deleted/corrupted outside ARCLUNE) falls back to provider streaming
     * when the stable provider identity is present — the queue item is preserved
     * and playback continues instead of failing on a dead file. When the provider
     * cannot supply a stream (offline/unsupported), the original song is returned
     * so the existing ExoPlayer error/offline path handles it gracefully.
     */
    suspend fun resolve(song: Song): Song {
        val needsProviderResolution = song.isSavedProviderTrack ||
            (song.providerId != null && song.providerTrackId != null && !song.hasLocalFileReference &&
                (song.uri == Uri.EMPTY || (!song.providerId.equals("itunes", ignoreCase = true) && song.uri.toString().contains("itunes.apple.com"))))
        if (needsProviderResolution) return resolveSavedProviderTrack(song)
        if (song.hasLocalFileReference && song.providerId != null && song.providerTrackId != null) {
            val fileMissing = withContext(ioDispatcher) {
                try {
                    song.uri.scheme == "file" && (song.uri.path == null || !java.io.File(song.uri.path!!).exists())
                } catch (_: Exception) {
                    false
                }
            }
            if (fileMissing) {
                val streamed = resolveSavedProviderTrack(song)
                if (streamed.uri != Uri.EMPTY && streamed.uri != song.uri) return streamed
            }
        }
        return song
    }

    /** True when [Song.uri] is a `file://` reference (a claimed local download). */
    private val Song.hasLocalFileReference: Boolean
        get() = try {
            uri != Uri.EMPTY && uri.scheme == "file"
        } catch (_: Exception) {
            false
        }

    /**
     * Resolves a queue of songs, handling any saved provider tracks.
     *
     * Phase 1.5: per-item isolation — one throwing provider must never fail
     * the entire queue. A failed item falls back to its original song so the
     * existing ExoPlayer error path handles it gracefully.
     */
    suspend fun resolveQueue(songs: List<Song>): List<Song> {
        return songs.map { song ->
            try {
                resolve(song)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                song
            }
        }
    }

    private suspend fun resolveSavedProviderTrack(song: Song): Song {
        val providerId = song.providerId ?: return song
        val providerTrackId = song.providerTrackId ?: return song

        val provider = providers.find {
            it.providerId.equals(providerId, ignoreCase = true) ||
            (it.providerId.equals("internet_archive", ignoreCase = true) &&
                (providerId.equals("archiveorg", ignoreCase = true) || providerId.equals("archive", ignoreCase = true))) ||
            (it.providerId.equals("netease", ignoreCase = true) && providerId.equals("163", ignoreCase = true))
        } ?: return song

        // Get the track from the provider to resolve the stream URL.
        // A throwing provider (network, malformed response, timeout) must
        // fall back to the original song, never fail the queue.
        val trackResult = try {
            withContext(ioDispatcher) {
                provider.getTrack(providerTrackId)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return song
        }

        return when (trackResult) {
            is com.arclune.core.common.Result.Success -> {
                trackResult.data?.let { providerTrack ->
                    val capability = try {
                        provider.getPlaybackCapability(providerTrack)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        return song
                    }
                    val streamUrl = when (capability) {
                        is com.arclune.domain.model.PlaybackCapability.FullPlayback -> capability.streamUrl
                        is com.arclune.domain.model.PlaybackCapability.PreviewOnly -> capability.previewUrl
                        else -> {
                            providerTrack.streamUri
                                ?: providerTrack.extra["streamUri"]
                                ?: providerTrack.extra["streamUrl"]
                                ?: providerTrack.extra["audioUrl"]
                        }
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
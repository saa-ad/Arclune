package com.arclune.playback

import android.net.Uri
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.model.PlaybackFailureCategory
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.playback.RecordingIdentityMatcher
import com.arclune.domain.playback.toRecordingIdentity
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderFormatter
import com.arclune.domain.provider.StreamResolutionResult
import com.arclune.domain.provider.TypedStreamResolutionCapable
import com.arclune.domain.search.RecordingVariantClassifier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/**
 * Structured outcome of resolving a single [Song] for playback initiation.
 */
sealed interface SongResolutionResult {
    data class Success(val song: Song) : SongResolutionResult
    data class Failure(
        val category: PlaybackFailureCategory,
        val retryable: Boolean
    ) : SongResolutionResult
}

/**
 * Resolves playable URIs for songs that don't have a direct URI.
 * Currently handles saved provider tracks (source = ARCLUNE_DOWNLOAD, providerId != null).
 * Instantiated directly by [PlaybackControllerImpl]; not part of the Hilt graph.
 */
class SongResolver(
    private val providers: List<@JvmSuppressWildcards MusicProvider>,
    private val ioDispatcher: CoroutineDispatcher
) {
    private val identityMatcher = RecordingIdentityMatcher()

    private sealed interface InternalResolution {
        data class Full(val song: Song) : InternalResolution
        data class PreviewOnlyFallback(val song: Song) : InternalResolution
        data class Failed(
            val category: PlaybackFailureCategory,
            val retryable: Boolean
        ) : InternalResolution
    }

    fun invalidateStreamCaches(song: Song) {
        val pid = song.providerId?.let { ProviderFormatter.canonicalProviderId(it) } ?: return
        val trackId = song.providerTrackId?.takeIf { it.isNotBlank() } ?: return
        when (pid) {
            "ytm" -> (findProvider(providers, "ytm") as? com.arclune.data.discovery.ytm.YouTubeMusicProvider)
                ?.invalidateStream(trackId)
            "netease" -> (findProvider(providers, "netease") as? com.arclune.data.discovery.netease.NetEaseMusicProvider)
                ?.invalidateTrack(trackId)
        }
    }

    /**
     * Resolves a [Song] for direct playback initiation, distinguishing valid full/explicit-preview
     * tracks from unavailable sources, preview-only downgrades, and provider failures.
     */
    suspend fun resolveDetailed(song: Song): SongResolutionResult {
        if (song.isPreviewOnly) {
            return if (song.uri != Uri.EMPTY) {
                SongResolutionResult.Success(song)
            } else {
                SongResolutionResult.Failure(
                    category = PlaybackFailureCategory.UNAVAILABLE_SOURCE,
                    retryable = false
                )
            }
        }
        return when (val outcome = resolveInternal(song)) {
            is InternalResolution.Full -> {
                val resolved = outcome.song
                when {
                    resolved.uri == Uri.EMPTY -> SongResolutionResult.Failure(
                        category = PlaybackFailureCategory.UNAVAILABLE_SOURCE,
                        retryable = false
                    )
                    resolved.isPreviewOnly -> SongResolutionResult.Failure(
                        category = PlaybackFailureCategory.UNSUPPORTED_OR_PREVIEW_ONLY,
                        retryable = false
                    )
                    else -> SongResolutionResult.Success(resolved)
                }
            }
            is InternalResolution.PreviewOnlyFallback -> SongResolutionResult.Failure(
                category = PlaybackFailureCategory.UNSUPPORTED_OR_PREVIEW_ONLY,
                retryable = false
            )
            is InternalResolution.Failed -> SongResolutionResult.Failure(
                category = outcome.category,
                retryable = outcome.retryable
            )
        }
    }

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
        if (song.isPreviewOnly) return song
        return when (val outcome = resolveInternal(song)) {
            is InternalResolution.Full -> outcome.song
            is InternalResolution.PreviewOnlyFallback -> outcome.song
            is InternalResolution.Failed -> song
        }
    }

    private suspend fun resolveInternal(song: Song): InternalResolution {
        val rawUri = try {
            song.uri.toString()
        } catch (_: Exception) {
            ""
        }
        val isUnwantedItunesPreviewUrl =
            rawUri.contains("itunes.apple.com", ignoreCase = true)
        val needsProviderResolution = song.isSavedProviderTrack ||
            (song.providerId != null && song.providerTrackId != null && !song.hasLocalFileReference &&
                (song.uri == Uri.EMPTY || isUnwantedItunesPreviewUrl))
        if (needsProviderResolution) return resolveSavedProviderTrackInternal(song)

        if (song.hasLocalFileReference && song.providerId != null && song.providerTrackId != null) {
            val fileMissingOrEmpty = withContext(ioDispatcher) {
                try {
                    if (song.uri.scheme != "file") {
                        false
                    } else {
                        val path = song.uri.path
                        if (path.isNullOrBlank()) true else {
                            val file = java.io.File(path)
                            !file.exists() || !file.isFile || file.length() <= 0L
                        }
                    }
                } catch (_: Exception) {
                    false
                }
            }
            if (fileMissingOrEmpty) {
                return when (val streamed = resolveSavedProviderTrackInternal(song)) {
                    is InternalResolution.Full -> {
                        if (streamed.song.uri != Uri.EMPTY && streamed.song.uri != song.uri) {
                            streamed
                        } else {
                            InternalResolution.Failed(
                                category = PlaybackFailureCategory.UNAVAILABLE_SOURCE,
                                retryable = true
                            )
                        }
                    }
                    is InternalResolution.PreviewOnlyFallback -> streamed
                    is InternalResolution.Failed -> streamed
                }
            }
        }
        if (song.uri == Uri.EMPTY) {
            return InternalResolution.Failed(
                category = PlaybackFailureCategory.UNAVAILABLE_SOURCE,
                retryable = false
            )
        }
        if (isUnwantedItunesPreviewUrl) {
            return InternalResolution.Failed(
                category = PlaybackFailureCategory.UNSUPPORTED_OR_PREVIEW_ONLY,
                retryable = false
            )
        }
        return InternalResolution.Full(song)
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

    private suspend fun resolveSavedProviderTrackInternal(song: Song): InternalResolution {
        val providerId = song.providerId ?: return InternalResolution.Failed(
            PlaybackFailureCategory.UNAVAILABLE_SOURCE,
            retryable = false
        )
        val providerTrackId = song.providerTrackId ?: return InternalResolution.Failed(
            PlaybackFailureCategory.UNAVAILABLE_SOURCE,
            retryable = false
        )

        val provider = findProvider(providers, providerId) ?: return InternalResolution.Failed(
            PlaybackFailureCategory.UNAVAILABLE_SOURCE,
            retryable = false
        )

        val currentScheme = try {
            song.uri.scheme?.lowercase()
        } catch (_: Exception) {
            null
        }
        val currentUriStr = try {
            song.uri.toString()
        } catch (_: Exception) {
            ""
        }
        if (song.id.value.startsWith("full:") &&
            song.uri != Uri.EMPTY &&
            (currentScheme == "http" || currentScheme == "https") &&
            !currentUriStr.contains("itunes.apple.com", ignoreCase = true)
        ) {
            return InternalResolution.Full(song)
        }

        // Fast path for typed stream providers (e.g., YTM/NetEase): resolve stream capability
        // directly from existing Song metadata first instead of forcing an extra getTrack HTTP call.
        if (provider is TypedStreamResolutionCapable) {
            val fastTrack = com.arclune.domain.provider.ProviderTrack(
                providerId = providerId,
                providerTrackId = providerTrackId,
                title = song.title,
                artist = song.artist,
                album = song.album,
                durationMs = song.durationMs,
                isrc = song.isrc
            )
            val fastOutcome = resolveCapabilityWithRetry(provider, fastTrack)
            val mappedFast = mapResolutionOutcome(song, fastTrack, fastOutcome, getTrackFailed = false)
            if (mappedFast is InternalResolution.Full) {
                return mappedFast
            }
            if (mappedFast is InternalResolution.Failed && !mappedFast.retryable &&
                fastOutcome is StreamResolutionResult.Unavailable
            ) {
                // Fall through to getTrack / cross-provider fallback below.
            }
            if (fastOutcome is StreamResolutionResult.PreviewOnly ||
                fastOutcome is StreamResolutionResult.RetryableError
            ) {
                // Try cross-provider full-track fallback before returning preview/error.
                val fallback = tryCrossProviderFallback(song, excludedProviderId = providerId)
                if (fallback != null) return fallback
                return mappedFast
            }
        }

        // Get the track from the provider to resolve the stream URL with a bounded timeout.
        var getTrackFailed = false
        val trackResult = try {
            withTimeout(PROVIDER_RESOLUTION_TIMEOUT_MS) {
                withContext(ioDispatcher) {
                    provider.getTrack(providerTrackId)
                }
            }
        } catch (e: TimeoutCancellationException) {
            getTrackFailed = true
            com.arclune.core.common.Result.Error(e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            getTrackFailed = true
            com.arclune.core.common.Result.Error(e)
        }

        val resolvedTrackFromGet = when (trackResult) {
            is com.arclune.core.common.Result.Success -> trackResult.data
            is com.arclune.core.common.Result.Error -> {
                getTrackFailed = true
                null
            }
            else -> null
        }

        val providerTrack = resolvedTrackFromGet ?: run {
            tryCrossProviderFallback(song, excludedProviderId = providerId)?.let { return it }
            return InternalResolution.Failed(
                if (getTrackFailed) PlaybackFailureCategory.RESOLVER_ERROR else PlaybackFailureCategory.UNAVAILABLE_SOURCE,
                retryable = true
            )
        }

        val resolutionOutcome = resolveCapabilityWithRetry(provider, providerTrack)
        val primaryResult = mapResolutionOutcome(song, providerTrack, resolutionOutcome, getTrackFailed)
        if (primaryResult is InternalResolution.Full) return primaryResult

        // When the original matched provider (e.g., for an imported Spotify track) fails or is
        // unavailable, attempt a strict confidence-gated fallback across alternate providers.
        tryCrossProviderFallback(song, excludedProviderId = providerId)?.let { return it }
        return primaryResult
    }

    private suspend fun resolveCapabilityWithRetry(
        provider: MusicProvider,
        providerTrack: com.arclune.domain.provider.ProviderTrack
    ): StreamResolutionResult {
        var attempt = 0
        var lastOutcome: StreamResolutionResult = StreamResolutionResult.Unavailable
        while (attempt < 2) {
            attempt++
            lastOutcome = try {
                withTimeout(PROVIDER_RESOLUTION_TIMEOUT_MS) {
                    if (provider is TypedStreamResolutionCapable) {
                        provider.resolvePlaybackCapability(providerTrack)
                    } else {
                        when (val cap = provider.getPlaybackCapability(providerTrack)) {
                            is PlaybackCapability.FullPlayback -> StreamResolutionResult.Success(cap)
                            is PlaybackCapability.PreviewOnly -> StreamResolutionResult.PreviewOnly(cap)
                            PlaybackCapability.NotPlayable -> StreamResolutionResult.Unavailable
                        }
                    }
                }
            } catch (e: TimeoutCancellationException) {
                StreamResolutionResult.RetryableError("Timeout")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                StreamResolutionResult.RetryableError(e.message ?: "Resolver error")
            }
            if (lastOutcome !is StreamResolutionResult.RetryableError || attempt >= 2) {
                return lastOutcome
            }
            delay(250L)
        }
        return lastOutcome
    }

    private fun mapResolutionOutcome(
        song: Song,
        providerTrack: com.arclune.domain.provider.ProviderTrack,
        resolutionOutcome: StreamResolutionResult,
        getTrackFailed: Boolean
    ): InternalResolution = when (resolutionOutcome) {
        is StreamResolutionResult.Success -> {
            val streamUrl = resolutionOutcome.capability.streamUrl.trim()
            if (streamUrl.isBlank()) {
                InternalResolution.Failed(
                    PlaybackFailureCategory.UNAVAILABLE_SOURCE,
                    retryable = true
                )
            } else {
                InternalResolution.Full(
                    song.copy(
                        source = if (song.source == SongSource.PREVIEW) SongSource.ARCLUNE_DOWNLOAD else song.source,
                        uri = Uri.parse(streamUrl)
                    )
                )
            }
        }
        is StreamResolutionResult.PreviewOnly -> {
            val previewUrl = resolutionOutcome.capability.previewUrl.trim()
            if (previewUrl.isBlank()) {
                InternalResolution.Failed(
                    PlaybackFailureCategory.UNSUPPORTED_OR_PREVIEW_ONLY,
                    retryable = false
                )
            } else {
                InternalResolution.PreviewOnlyFallback(
                    song.copy(
                        source = SongSource.PREVIEW,
                        uri = Uri.parse(previewUrl)
                    )
                )
            }
        }
        is StreamResolutionResult.RetryableError -> {
            InternalResolution.Failed(
                PlaybackFailureCategory.RESOLVER_ERROR,
                retryable = true
            )
        }
        StreamResolutionResult.Unavailable -> {
            val fallbackStream = (providerTrack.streamUri
                ?: providerTrack.extra["streamUri"]
                ?: providerTrack.extra["streamUrl"]
                ?: providerTrack.extra["audioUrl"])
                ?.trim()
                ?.takeIf { it.isNotBlank() }
            when {
                fallbackStream == null && getTrackFailed -> InternalResolution.Failed(
                    PlaybackFailureCategory.RESOLVER_ERROR,
                    retryable = true
                )
                fallbackStream == null -> InternalResolution.Failed(
                    PlaybackFailureCategory.UNSUPPORTED_OR_PREVIEW_ONLY,
                    retryable = false
                )
                fallbackStream.contains("itunes.apple.com", ignoreCase = true) ->
                    InternalResolution.PreviewOnlyFallback(
                        song.copy(
                            source = SongSource.PREVIEW,
                            uri = Uri.parse(fallbackStream)
                        )
                    )
                else -> InternalResolution.Full(song.copy(uri = Uri.parse(fallbackStream)))
            }
        }
    }

    private suspend fun tryCrossProviderFallback(
        song: Song,
        excludedProviderId: String
    ): InternalResolution.Full? {
        if (song.title.isBlank() || song.artist.isBlank() ||
            song.artist.equals("Unknown Artist", ignoreCase = true)
        ) {
            return null
        }
        val canonicalExcluded = ProviderFormatter.canonicalProviderId(excludedProviderId)
            .ifBlank { excludedProviderId.trim().lowercase() }
        val alternates = providers.filter { candidate ->
            val pid = ProviderFormatter.canonicalProviderId(candidate.providerId)
                .ifBlank { candidate.providerId.trim().lowercase() }
            pid != canonicalExcluded && pid != "itunes" && pid != "local"
        }
        if (alternates.isEmpty()) return null

        val identity = song.toRecordingIdentity()
        val (cleanTitle, _) = RecordingVariantClassifier.extractTitleAndFeaturedArtists(song.title)
        val query = listOf(
            cleanTitle.ifBlank { song.title }.replace('\u00A0', ' ').trim(),
            song.artist.replace('\u00A0', ' ').substringBefore(',').trim()
        ).filter { it.isNotBlank() }.joinToString(" ")
        if (query.isBlank()) return null

        for (altProvider in alternates) {
            val searchResult = try {
                withTimeout(FALLBACK_SEARCH_TIMEOUT_MS) {
                    withContext(ioDispatcher) {
                        altProvider.search(query, limit = 6)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                continue
            }
            val candidates = (searchResult as? com.arclune.core.common.Result.Success)?.data.orEmpty()
            val bestMatch = candidates
                .mapNotNull { track ->
                    val eval = identityMatcher.evaluate(identity, track)
                    if (eval.isAccepted) track to eval.confidence else null
                }
                .maxByOrNull { it.second }
                ?.first ?: continue

            val outcome = resolveCapabilityWithRetry(altProvider, bestMatch)
            if (outcome is StreamResolutionResult.Success) {
                val streamUrl = outcome.capability.streamUrl.trim()
                if (streamUrl.isNotBlank()) {
                    return InternalResolution.Full(
                        song.copy(
                            source = if (song.source == SongSource.PREVIEW) SongSource.ARCLUNE_DOWNLOAD else song.source,
                            uri = Uri.parse(streamUrl)
                        )
                    )
                }
            }
        }
        return null
    }

    companion object {
        private const val PROVIDER_RESOLUTION_TIMEOUT_MS = 12_000L
        private const val FALLBACK_SEARCH_TIMEOUT_MS = 6_000L

        fun findProvider(providers: List<MusicProvider>, providerId: String?): MusicProvider? {
            val id = providerId?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            return providers.find {
                ProviderFormatter.isSameProvider(it.providerId, id)
            }
        }

        /**
         * Returns true when [song] is backed by a genuine full-track playback source
         * (resolved local/stream URI, or awaiting resolution via a registered [MusicProvider]).
         * Preview-only tracks and empty-URI tracks without a valid resolver path return false.
         */
        fun hasFullPlaybackPath(providers: List<MusicProvider>?, song: Song): Boolean {
            if (song.isPreviewOnly) return false
            val rawUri = try {
                song.uri.toString()
            } catch (_: Exception) {
                ""
            }
            val canonicalPid = ProviderFormatter.canonicalProviderId(song.providerId)
            val isItunes = canonicalPid == "itunes"
            if (song.uri != Uri.EMPTY && rawUri.isNotBlank()) {
                // Standalone iTunes preview URLs are 30s previews, not full-song playback.
                if (isItunes && rawUri.contains("itunes.apple.com", ignoreCase = true)) {
                    return false
                }
                return true
            }
            val pid = song.providerId?.trim()?.takeIf { it.isNotEmpty() } ?: return false
            val ptid = song.providerTrackId?.trim()?.takeIf { it.isNotEmpty() } ?: return false
            if (ptid.isEmpty()) return false
            return if (providers != null) {
                findProvider(providers, pid) != null
            } else {
                !isItunes
            }
        }
    }
}
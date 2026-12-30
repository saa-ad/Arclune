package com.arclune.playback.resolution

import android.net.Uri
import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.core.common.Result
import com.arclune.core.model.MediaId
import com.arclune.core.util.TimeUtils
import com.arclune.domain.catalog.canonical.CatalogProvenance
import com.arclune.domain.catalog.canonical.FieldProvenance
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.model.PlaybackState
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.playback.MatchEvaluation
import com.arclune.domain.playback.PlaybackResolutionOutcome
import com.arclune.domain.playback.PlaybackResolutionState
import com.arclune.domain.playback.RecordingIdentity
import com.arclune.domain.playback.RecordingIdentityMatcher
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderFormatter
import com.arclune.domain.provider.ProviderTrack
import com.arclune.domain.provider.StreamResolutionResult
import com.arclune.domain.provider.TypedStreamResolutionCapable
import com.arclune.playback.PlaybackController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Unified, metadata-locked full-track resolution pipeline.
 *
 * Searches eligible playback providers concurrently, evaluates candidates with
 * [RecordingIdentityMatcher], verifies lazy stream availability only on high-ranking
 * candidates, and constructs playable [Song] instances whose displayed metadata
 * remains strictly locked to the selected [RecordingIdentity].
 */
@Singleton
class PlaybackResolutionCoordinator @Inject constructor(
    private val providers: List<@JvmSuppressWildcards MusicProvider>,
    private val matcher: RecordingIdentityMatcher,
    private val cache: PlaybackResolutionCache,
    @Dispatcher(ArcluneDispatchers.IO) private val ioDispatcher: CoroutineDispatcher
) {
    constructor(providers: List<MusicProvider>) : this(
        providers = providers,
        matcher = RecordingIdentityMatcher(),
        cache = PlaybackResolutionCache(),
        ioDispatcher = Dispatchers.IO
    )

    internal var uriParser: (String) -> Uri = { Uri.parse(it) }

    // Dedicated coordinator-owned scope so navigating away from Search/Album/Artist
    // never silently kills an active lookup and wedges state in Searching/MatchingCandidate.
    private val coordinatorScope = CoroutineScope(SupervisorJob() + ioDispatcher)

    private val _resolutionState = MutableStateFlow<PlaybackResolutionState>(
        PlaybackResolutionState.Waiting()
    )
    val resolutionState: StateFlow<PlaybackResolutionState> = _resolutionState.asStateFlow()

    private val activeGeneration = AtomicLong(0L)
    private var activeJob: Job? = null

    fun startResolution(
        identity: RecordingIdentity,
        scope: CoroutineScope? = null,
        forceRefresh: Boolean = false,
        preserveCleanMisses: Boolean = false
    ) {
        val currentState = _resolutionState.value
        val currentTarget = currentState.target
        val isSameTarget = currentTarget?.stableKey == identity.stableKey
        val jobStillRunning = activeJob?.isActive == true
        val alreadyResolvedForTarget = isSameTarget && (
            currentState is PlaybackResolutionState.FullVersionFound ||
                currentState is PlaybackResolutionState.PlaybackReady
            )
        val alreadySearchingForTarget = isSameTarget && jobStillRunning && (
            currentState is PlaybackResolutionState.Waiting ||
                currentState is PlaybackResolutionState.Searching ||
                currentState is PlaybackResolutionState.MatchingCandidate
            )
        if (!forceRefresh && (alreadyResolvedForTarget || alreadySearchingForTarget)) {
            return
        }

        val gen = activeGeneration.incrementAndGet()
        activeJob?.cancel()
        _resolutionState.value = PlaybackResolutionState.Waiting(identity)

        val launchScope = coordinatorScope
        activeJob = launchScope.launch {
            try {
                if (!isCurrentGeneration(gen)) return@launch

                if (!forceRefresh) {
                    cache.getResolved(identity)?.let { (cachedSong, confidence) ->
                        if (isCurrentGeneration(gen)) {
                            _resolutionState.value = PlaybackResolutionState.FullVersionFound(
                                target = identity,
                                resolvedSong = cachedSong,
                                confidence = confidence
                            )
                        }
                        return@launch
                    }
                } else {
                    if (preserveCleanMisses) {
                        cache.invalidateResolved(identity)
                    } else {
                        cache.invalidate(identity)
                    }
                }

                val eligibleProviders = eligiblePlaybackProviders()
                if (eligibleProviders.isEmpty()) {
                    if (isCurrentGeneration(gen)) {
                        _resolutionState.value = PlaybackResolutionState.NotFound(
                            target = identity,
                            providersChecked = 0,
                            previewAvailable = !identity.previewUrl.isNullOrBlank()
                        )
                    }
                    return@launch
                }

                if (isCurrentGeneration(gen)) {
                    _resolutionState.value = PlaybackResolutionState.Searching(
                        target = identity,
                        checkedProviders = 0,
                        totalProviders = eligibleProviders.size
                    )
                }

                val outcome = resolveInternal(
                    identity = identity,
                    forceRefresh = forceRefresh,
                    preserveCleanMisses = preserveCleanMisses,
                    onProgress = { checked, total ->
                        if (isCurrentGeneration(gen)) {
                            _resolutionState.update { state ->
                                if (state is PlaybackResolutionState.Searching && state.target.stableKey == identity.stableKey) {
                                    state.copy(checkedProviders = checked, totalProviders = total)
                                } else state
                            }
                        }
                    },
                    onMatching = { count ->
                        if (isCurrentGeneration(gen)) {
                            _resolutionState.value = PlaybackResolutionState.MatchingCandidate(
                                target = identity,
                                candidateCount = count
                            )
                        }
                    }
                )

                if (!isCurrentGeneration(gen)) return@launch

                _resolutionState.value = when (outcome) {
                    is PlaybackResolutionOutcome.Resolved -> PlaybackResolutionState.FullVersionFound(
                        target = identity,
                        resolvedSong = outcome.song,
                        confidence = outcome.confidence
                    )
                    is PlaybackResolutionOutcome.FailedRetryable -> PlaybackResolutionState.Retry(
                        target = identity,
                        message = outcome.reason,
                        failedProviderCount = outcome.failedProviders.size
                    )
                    is PlaybackResolutionOutcome.NotFound -> PlaybackResolutionState.NotFound(
                        target = identity,
                        providersChecked = outcome.providersChecked,
                        previewAvailable = !identity.previewUrl.isNullOrBlank()
                    )
                }
            } catch (e: CancellationException) {
                if (isCurrentGeneration(gen)) {
                    _resolutionState.value = PlaybackResolutionState.Waiting()
                }
                throw e
            } catch (_: Exception) {
                if (isCurrentGeneration(gen)) {
                    _resolutionState.value = PlaybackResolutionState.Retry(
                        target = identity,
                        message = "Couldn't complete full-version lookup. Tap Retry.",
                        failedProviderCount = 0
                    )
                }
            }
        }
    }

    fun retry(scope: CoroutineScope? = null, playbackController: PlaybackController? = null) {
        val currentTarget = _resolutionState.value.target ?: return
        // Smart retry preserves clean-miss skip cache; transient validation errors are not recorded as clean misses.
        startResolution(
            identity = currentTarget,
            scope = scope,
            forceRefresh = true,
            preserveCleanMisses = true
        )
    }

    fun playResolved(
        playbackController: PlaybackController,
        scope: CoroutineScope,
        queueContext: List<Song> = emptyList()
    ) {
        val state = _resolutionState.value
        val found = state as? PlaybackResolutionState.FullVersionFound ?: return
        val gen = activeGeneration.get()
        @Suppress("USELESS_CAST")
        val playbackSnapshot = (playbackController.playbackState as StateFlow<PlaybackState>?)?.value
        val activeSong = playbackSnapshot?.currentSong
        val activeMatchesTarget = activeSong != null && matchesIdentity(activeSong, found.target)
        val preservedPositionMs = if (activeMatchesTarget) playbackSnapshot?.currentPositionMs?.coerceAtLeast(0L) ?: 0L else 0L
        val preservedContext = playbackSnapshot?.playbackContext ?: com.arclune.domain.model.PlaybackContext.None

        scope.launch {
            if (!isCurrentGeneration(gen)) return@launch

            // Guard against applying a stale resolved track on top of a different song.
            @Suppress("USELESS_CAST")
            val currentAtCommit = (playbackController.playbackState as StateFlow<PlaybackState>?)?.value?.currentSong
            if (activeSong != null && currentAtCommit != null && currentAtCommit.id != activeSong.id) {
                return@launch
            }
            // If another unrelated song is currently active, do not hijack playback with this banner's result.
            if (activeSong != null && !activeMatchesTarget) {
                return@launch
            }

            if (activeSong != null && activeMatchesTarget) {
                val upgradedInPlace = playbackController.replaceActiveSongPreservingPosition(
                    expectedSongId = activeSong.id.value,
                    replacement = found.resolvedSong,
                    positionMs = preservedPositionMs,
                    resumePlayback = true
                )
                if (upgradedInPlace) {
                    _resolutionState.update { current ->
                        if (isCurrentGeneration(gen) &&
                            current is PlaybackResolutionState.FullVersionFound &&
                            current.target.stableKey == found.target.stableKey
                        ) {
                            PlaybackResolutionState.PlaybackReady(
                                target = found.target,
                                resolvedSong = found.resolvedSong
                            )
                        } else current
                    }
                    return@launch
                }
            }

            if (queueContext.isNotEmpty()) {
                val matchIndex = queueContext.indexOfFirst { item ->
                    matchesIdentity(item, found.target) || item.id == found.resolvedSong.id
                }
                if (matchIndex >= 0) {
                    val updatedQueue = queueContext.toMutableList().apply {
                        this[matchIndex] = found.resolvedSong
                    }
                    if (preservedContext.type != com.arclune.domain.model.PlaybackContextType.NONE) {
                        playbackController.playQueue(updatedQueue, matchIndex, preservedContext)
                    } else {
                        playbackController.playQueue(updatedQueue, matchIndex)
                    }
                } else {
                    // Never substitute index 0 of an unrelated queue on mismatch!
                    playbackController.play(found.resolvedSong)
                }
            } else {
                playbackController.play(found.resolvedSong)
            }
            _resolutionState.update { current ->
                if (isCurrentGeneration(gen) &&
                    current is PlaybackResolutionState.FullVersionFound &&
                    current.target.stableKey == found.target.stableKey
                ) {
                    PlaybackResolutionState.PlaybackReady(
                        target = found.target,
                        resolvedSong = found.resolvedSong
                    )
                } else current
            }
        }
    }

    internal fun matchesIdentity(song: Song, identity: RecordingIdentity): Boolean {
        val targetPid = ProviderFormatter.canonicalProviderId(identity.metadataProviderId)
        val songMetaPid = ProviderFormatter.canonicalProviderId(song.effectiveMetadataProviderId)
        val songPlayPid = ProviderFormatter.canonicalProviderId(song.providerId)
        val metaTrackMatch = targetPid.isNotBlank() &&
            identity.metadataTrackId.isNotBlank() &&
            ((songMetaPid == targetPid && song.effectiveMetadataTrackId == identity.metadataTrackId) ||
                (songPlayPid == targetPid && song.providerTrackId == identity.metadataTrackId))
        if (metaTrackMatch) return true
        return song.title.equals(identity.title, ignoreCase = true) &&
            song.artist.equals(identity.mainArtist, ignoreCase = true)
    }

    fun dismiss() {
        activeGeneration.incrementAndGet()
        activeJob?.cancel()
        activeJob = null
        _resolutionState.value = PlaybackResolutionState.Waiting()
    }

    fun invalidate(identity: RecordingIdentity) {
        cache.invalidate(identity)
    }

    /**
     * Direct suspending resolution used by queue builders (Album/Artist Play, Discover Play,
     * pre-fetching) without touching or clobbering an unrelated interactive banner state.
     */
    suspend fun resolveForPlayback(
        identity: RecordingIdentity,
        forceRefresh: Boolean = false
    ): PlaybackResolutionOutcome {
        if (!forceRefresh) {
            cache.getResolved(identity)?.let { (song, confidence) ->
                return PlaybackResolutionOutcome.Resolved(song, confidence)
            }
        } else {
            cache.invalidate(identity)
        }
        return resolveInternal(
            identity = identity,
            forceRefresh = forceRefresh,
            onProgress = { _, _ -> },
            onMatching = { _ -> }
        )
    }

    private suspend fun resolveInternal(
        identity: RecordingIdentity,
        forceRefresh: Boolean,
        preserveCleanMisses: Boolean = false,
        onProgress: (checked: Int, total: Int) -> Unit,
        onMatching: (candidateCount: Int) -> Unit
    ): PlaybackResolutionOutcome = withContext(ioDispatcher) {
        // 1. Direct provider verification when selected item itself comes from an eligible full-track provider.
        val directPid = ProviderFormatter.canonicalProviderId(identity.metadataProviderId)
        val directProvider = if (directPid != "itunes" && directPid != "local") {
            providers.find { ProviderFormatter.isSameProvider(it.providerId, directPid) }
        } else null

        android.util.Log.i(
            "ARCLUNE_PLAYBACK_TRACE",
            "Coordinator resolveInternal started provider=$directPid trackId=${identity.metadataTrackId} title=\"${identity.title}\""
        )
        var directProviderFailed = false
        if (directProvider != null && identity.metadataTrackId.isNotBlank()) {
            try {
                val trackResult = withTimeoutOrNull(PROVIDER_TRACK_TIMEOUT_MS) {
                    directProvider.getTrack(identity.metadataTrackId)
                }
                val hydratedTrack = when (trackResult) {
                    is Result.Success -> trackResult.data
                    is Result.Error, null -> {
                        directProviderFailed = true
                        null
                    }
                    is Result.Loading -> null
                }
                val candidateTrack = hydratedTrack ?: if (directProvider is TypedStreamResolutionCapable) {
                    ProviderTrack(
                        providerId = directPid,
                        providerTrackId = identity.metadataTrackId,
                        title = identity.title,
                        artist = identity.mainArtist,
                        album = identity.albumTitle,
                        artworkUrl = identity.artworkUrl,
                        durationMs = identity.durationMs
                    )
                } else null
                if (candidateTrack != null) {
                    val resolvedUrl = resolveStreamCapability(directProvider, candidateTrack)
                    android.util.Log.i(
                        "ARCLUNE_PLAYBACK_TRACE",
                        "Coordinator directProvider=$directPid trackId=${identity.metadataTrackId} resolved=${!resolvedUrl.isNullOrBlank()}"
                    )
                    if (!resolvedUrl.isNullOrBlank()) {
                        val song = buildMetadataLockedSong(
                            identity = identity,
                            playbackProviderId = directPid,
                            playbackTrack = candidateTrack,
                            streamUrl = resolvedUrl
                        )
                        cache.putResolved(identity, song, confidence = 1.0)
                        return@withContext PlaybackResolutionOutcome.Resolved(song, confidence = 1.0)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                directProviderFailed = true
                // Fall through to cross-provider resolution cleanly
            }
        }

        // 2. Concurrent cross-provider search.
        val allEligible = eligiblePlaybackProviders()
        if (allEligible.isEmpty()) {
            return@withContext PlaybackResolutionOutcome.NotFound(providersChecked = 0)
        }

        val skipProviders = if (forceRefresh && !preserveCleanMisses) emptySet() else cache.getProvidersToSkipOnRetry(identity)
        val providersToQuery = allEligible.filterNot { provider ->
            canonicalIdOf(provider) in skipProviders
        }.ifEmpty { allEligible }
        android.util.Log.i(
            "ARCLUNE_PLAYBACK_TRACE",
            "Coordinator crossProvider providers=${providersToQuery.map { canonicalIdOf(it) }}"
        )

        val query = buildSearchQuery(identity)
        val searchSemaphore = Semaphore(MAX_CONCURRENT_PROVIDER_SEARCHES)
        var completedCount = 0
        val countLock = Any()

        data class ProviderSearchReport(
            val provider: MusicProvider,
            val canonicalId: String,
            val tracks: List<ProviderTrack>,
            val failed: Boolean
        )

        val reports = coroutineScope {
            providersToQuery.map { provider ->
                async {
                    val canonicalId = canonicalIdOf(provider)
                    val report = searchSemaphore.withPermit {
                        try {
                            val result = withTimeoutOrNull(PROVIDER_SEARCH_TIMEOUT_MS) {
                                provider.search(query, PER_PROVIDER_SEARCH_LIMIT)
                            }
                            when (result) {
                                is Result.Success -> ProviderSearchReport(
                                    provider = provider,
                                    canonicalId = canonicalId,
                                    tracks = result.data,
                                    failed = false
                                )
                                is Result.Error, null -> ProviderSearchReport(
                                    provider = provider,
                                    canonicalId = canonicalId,
                                    tracks = emptyList(),
                                    failed = true
                                )
                                is Result.Loading -> ProviderSearchReport(
                                    provider = provider,
                                    canonicalId = canonicalId,
                                    tracks = emptyList(),
                                    failed = false
                                )
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            ProviderSearchReport(
                                provider = provider,
                                canonicalId = canonicalId,
                                tracks = emptyList(),
                                failed = true
                            )
                        }
                    }
                    val currentCompleted = synchronized(countLock) {
                        completedCount++
                        completedCount
                    }
                    onProgress(currentCompleted, providersToQuery.size)
                    report
                }
            }.awaitAll()
        }

        val rawCandidates = reports.flatMap { report ->
            report.tracks.map { track -> report.provider to track }
        }
        onMatching(rawCandidates.size)

        data class RankedCandidate(
            val provider: MusicProvider,
            val canonicalPid: String,
            val track: ProviderTrack,
            val evaluation: MatchEvaluation,
            val rankScore: Double
        )

        // 3. Multi-signal identity scoring and variant filtering BEFORE lazy stream fetches.
        val accepted = rawCandidates
            .mapNotNull { (provider, track) ->
                val evaluation = matcher.evaluate(identity, track)
                if (!evaluation.isAccepted) {
                    android.util.Log.d(
                        "ARCLUNE_PLAYBACK_TRACE",
                        "Coordinator rejected provider=${canonicalIdOf(provider)} trackId=${track.providerTrackId} verdict=${evaluation.verdict} confidence=${evaluation.confidence}"
                    )
                    return@mapNotNull null
                }
                val pid = canonicalIdOf(provider)
                val readinessBonus = when {
                    !track.streamUri.isNullOrBlank() -> 0.08
                    pid == "ytm" || pid == "audius" || pid == "jiosaavn" -> 0.05
                    else -> 0.0
                }
                val providerReliability = PROVIDER_RELIABILITY_TIER[pid] ?: 0.0
                RankedCandidate(
                    provider = provider,
                    canonicalPid = pid,
                    track = track,
                    evaluation = evaluation,
                    rankScore = evaluation.confidence + readinessBonus + providerReliability
                )
            }
            .distinctBy { "${it.canonicalPid}:${it.track.providerTrackId}" }
            .sortedByDescending { it.rankScore }

        // 4. Verify stream availability lazily across diverse providers so one provider's
        //    unavailability (e.g. multiple YTM uploads) never starves fallback providers.
        val verificationCandidates = buildList {
            val perProviderCount = mutableMapOf<String, Int>()
            for (candidate in accepted) {
                val count = perProviderCount[candidate.canonicalPid] ?: 0
                if (count < MAX_CANDIDATES_PER_PROVIDER) {
                    add(candidate)
                    perProviderCount[candidate.canonicalPid] = count + 1
                    if (size >= MAX_CANDIDATE_VERIFICATIONS) break
                }
            }
        }

        var verificationNetworkFailure = directProviderFailed
        val verificationFailedProviders = mutableSetOf<String>().apply {
            if (directProviderFailed && directPid.isNotBlank()) add(directPid)
        }
        // Bounded concurrent verification (2 at a time) while honoring candidate rank order.
        val verificationSemaphore = kotlinx.coroutines.sync.Semaphore(2)
        val verificationResults = kotlinx.coroutines.coroutineScope {
            verificationCandidates.mapIndexed { rankIdx, candidate ->
                async {
                    verificationSemaphore.withPermit {
                        val stream = try {
                            resolveStreamCapability(candidate.provider, candidate.track)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            synchronized(verificationFailedProviders) {
                                verificationNetworkFailure = true
                                verificationFailedProviders.add(candidate.canonicalPid)
                            }
                            null
                        }
                        Triple(rankIdx, candidate, stream)
                    }
                }
            }.awaitAll()
        }
        val winning = verificationResults
            .filter { !it.third.isNullOrBlank() }
            .minByOrNull { it.first }
        if (winning != null) {
            val candidate = winning.second
            val resolvedStream = winning.third!!
            val resolvedSong = buildMetadataLockedSong(
                identity = identity,
                playbackProviderId = candidate.canonicalPid,
                playbackTrack = candidate.track,
                streamUrl = resolvedStream
            )
            cache.putResolved(identity, resolvedSong, confidence = candidate.evaluation.confidence)
            return@withContext PlaybackResolutionOutcome.Resolved(
                song = resolvedSong,
                confidence = candidate.evaluation.confidence
            )
        }

        val failedProviders = (reports.filter { it.failed }.map { it.canonicalId } + verificationFailedProviders).toSet()
        val cleanMissProviders = (reports.filterNot { it.failed }.map { it.canonicalId } + skipProviders - verificationFailedProviders).toSet()
        cache.recordAttemptSummary(
            identity = identity,
            cleanMissProviders = cleanMissProviders,
            failedProviders = failedProviders
        )

        return@withContext if (failedProviders.isNotEmpty() || verificationNetworkFailure) {
            val allFailed = failedProviders.size == providersToQuery.size && accepted.isEmpty()
            PlaybackResolutionOutcome.FailedRetryable(
                reason = if (allFailed) {
                    "Couldn't reach music sources. Tap Retry."
                } else {
                    "Some sources timed out. Tap Retry to check again."
                },
                failedProviders = failedProviders
            )
        } else {
            PlaybackResolutionOutcome.NotFound(providersChecked = allEligible.size)
        }
    }

    private suspend fun resolveStreamCapability(
        provider: MusicProvider,
        track: ProviderTrack
    ): String? {
        val pid = canonicalIdOf(provider)
        val initialOutcome = withTimeoutOrNull(PROVIDER_TRACK_TIMEOUT_MS) {
            if (provider is TypedStreamResolutionCapable) {
                provider.resolvePlaybackCapability(track)
            } else {
                when (val cap = provider.getPlaybackCapability(track)) {
                    is PlaybackCapability.FullPlayback -> StreamResolutionResult.Success(cap)
                    is PlaybackCapability.PreviewOnly -> StreamResolutionResult.PreviewOnly(cap)
                    PlaybackCapability.NotPlayable -> StreamResolutionResult.Unavailable
                }
            }
        } ?: throw java.io.IOException("Timed out resolving playback capability for $pid")

        when (initialOutcome) {
            is StreamResolutionResult.Success -> {
                val url = initialOutcome.capability.streamUrl
                if (url.isNotBlank() && !url.contains("itunes.apple.com", ignoreCase = true)) {
                    return url
                }
            }
            is StreamResolutionResult.RetryableError -> {
                throw java.io.IOException(initialOutcome.reason ?: "Retryable stream error for $pid")
            }
            is StreamResolutionResult.PreviewOnly, StreamResolutionResult.Unavailable -> Unit
        }
        if (pid == "netease" && track.extra["fee"] != null && track.extra["fee"] != "0") {
            return null
        }

        val hydrated = when (val fullResult = withTimeoutOrNull(PROVIDER_TRACK_TIMEOUT_MS) {
            provider.getTrack(track.providerTrackId)
        }) {
            is Result.Success -> fullResult.data
            is Result.Error -> throw fullResult.exception
            is Result.Loading, null -> throw java.io.IOException("Timed out fetching track details for $pid")
        } ?: return null

        val capOutcome = withTimeoutOrNull(PROVIDER_TRACK_TIMEOUT_MS) {
            if (provider is TypedStreamResolutionCapable) {
                provider.resolvePlaybackCapability(hydrated)
            } else {
                when (val cap = provider.getPlaybackCapability(hydrated)) {
                    is PlaybackCapability.FullPlayback -> StreamResolutionResult.Success(cap)
                    is PlaybackCapability.PreviewOnly -> StreamResolutionResult.PreviewOnly(cap)
                    PlaybackCapability.NotPlayable -> StreamResolutionResult.Unavailable
                }
            }
        } ?: throw java.io.IOException("Timed out resolving hydrated playback capability for $pid")

        return when (capOutcome) {
            is StreamResolutionResult.Success -> capOutcome.capability.streamUrl
                .takeIf { it.isNotBlank() && !it.contains("itunes.apple.com", ignoreCase = true) }
            is StreamResolutionResult.RetryableError ->
                throw java.io.IOException(capOutcome.reason ?: "Retryable hydrated stream error for $pid")
            is StreamResolutionResult.PreviewOnly, StreamResolutionResult.Unavailable -> null
        }
    }

    /**
     * Constructs a playable [Song] whose visible title, artist, album, artwork, and metadata provenance
     * remain locked to [identity], while the audio transport points solely to [playbackProviderId].
     */
    internal fun buildMetadataLockedSong(
        identity: RecordingIdentity,
        playbackProviderId: String,
        playbackTrack: ProviderTrack,
        streamUrl: String
    ): Song {
        val cleanMetaPid = ProviderFormatter.canonicalProviderId(identity.metadataProviderId)
            .ifBlank { identity.metadataProviderId }
        val cleanPlayPid = ProviderFormatter.canonicalProviderId(playbackProviderId)
            .ifBlank { playbackProviderId }
        val duration = identity.durationMs.takeIf { it > 0L }
            ?: TimeUtils.normalizeDurationMs(playbackTrack.durationMs).coerceAtLeast(0L)
        val artUri = identity.artworkUrl?.takeIf { it.isNotBlank() }?.let(uriParser)
            ?: playbackTrack.artworkUrl?.takeIf { it.isNotBlank() }?.let(uriParser)
        val artworkSourcePid = if (!identity.artworkUrl.isNullOrBlank()) cleanMetaPid else cleanPlayPid

        return Song(
            id = MediaId("full:$cleanPlayPid:${playbackTrack.providerTrackId}"),
            title = identity.title,
            artist = identity.mainArtist,
            album = identity.albumTitle.orEmpty(),
            durationMs = duration,
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = uriParser(streamUrl),
            artworkUri = artUri,
            trackNumber = identity.trackNumber,
            year = identity.releaseYear,
            providerId = cleanPlayPid,
            providerTrackId = playbackTrack.providerTrackId,
            discNumber = identity.discNumber,
            genre = identity.genres.firstOrNull(),
            language = identity.language,
            providerAlbumId = playbackTrack.providerAlbumId ?: identity.metadataAlbumId,
            providerArtistId = playbackTrack.providerArtistId ?: identity.metadataArtistId,
            genres = identity.genres,
            metadataProviderId = cleanMetaPid,
            metadataTrackId = identity.metadataTrackId,
            metadataAlbumId = identity.metadataAlbumId,
            metadataArtistId = identity.metadataArtistId,
            metadataProvenance = CatalogProvenance(
                metadataProviderId = cleanMetaPid,
                metadataTrackId = identity.metadataTrackId,
                metadataAlbumId = identity.metadataAlbumId,
                metadataArtistId = identity.metadataArtistId,
                playbackProviderId = cleanPlayPid,
                playbackTrackId = playbackTrack.providerTrackId,
                fieldProvenance = FieldProvenance(
                    titleProviderId = cleanMetaPid,
                    artistProviderId = cleanMetaPid,
                    albumProviderId = cleanMetaPid,
                    artworkProviderId = artworkSourcePid,
                    durationProviderId = if (identity.durationMs > 0L) cleanMetaPid else cleanPlayPid,
                    collectionIdsProviderId = cleanMetaPid
                ),
                alternateProviders = setOf(cleanPlayPid)
            ),
            isrc = identity.isrc ?: playbackTrack.isrc
        )
    }

    private fun buildSearchQuery(identity: RecordingIdentity): String {
        val artist = identity.mainArtist
            .takeIf { it.isNotBlank() && !it.equals("Unknown Artist", ignoreCase = true) }
            .orEmpty()
        return listOf(identity.title.trim(), artist.trim())
            .filter { it.isNotBlank() }
            .joinToString(" ")
    }

    private fun eligiblePlaybackProviders(): List<MusicProvider> =
        providers.filter { provider ->
            val pid = canonicalIdOf(provider)
            pid != "itunes" && pid != "local" && pid != "openverse"
        }

    private fun canonicalIdOf(provider: MusicProvider): String =
        ProviderFormatter.canonicalProviderId(provider.providerId)
            .ifBlank { provider.providerId.trim().lowercase() }

    private fun isCurrentGeneration(gen: Long): Boolean = activeGeneration.get() == gen
}

private const val MAX_CONCURRENT_PROVIDER_SEARCHES = 4
private const val PER_PROVIDER_SEARCH_LIMIT = 10
private const val MAX_CANDIDATES_PER_PROVIDER = 2
private const val MAX_CANDIDATE_VERIFICATIONS = 6
private const val PROVIDER_SEARCH_TIMEOUT_MS = 5_000L
private const val PROVIDER_TRACK_TIMEOUT_MS = 6_000L

private val PROVIDER_RELIABILITY_TIER = mapOf(
    "ytm" to 0.06,
    "jiosaavn" to 0.05,
    "audius" to 0.04,
    "netease" to 0.02,
    "kugou" to 0.01,
    "musopen" to 0.01,
    "ccmixter" to 0.01
)

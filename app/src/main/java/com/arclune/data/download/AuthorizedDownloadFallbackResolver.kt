package com.arclune.data.download

import com.arclune.core.common.Result
import com.arclune.core.util.TimeUtils
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.playback.MatchEvaluation
import com.arclune.domain.playback.RecordingIdentity
import com.arclune.domain.playback.RecordingIdentityMatcher
import com.arclune.domain.playback.toRecordingIdentity
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderFormatter
import com.arclune.domain.provider.ProviderTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

enum class FallbackFailureReason {
    NO_ALTERNATE_PROVIDERS,
    NO_ACCURATE_MATCH,
    NO_DOWNLOADABLE_ALTERNATE,
    ALL_ALTERNATES_FAILED,
    RATE_LIMITED
}

sealed interface FallbackResolutionOutcome {
    data class Found(
        val capability: DownloadCapability.Downloadable,
        val sourceProvider: String,
        val sourceTrackId: String,
        val confidence: Double,
        val isrcMatched: Boolean,
        val searchedProviders: List<String>
    ) : FallbackResolutionOutcome

    data class NoMatch(
        val reason: FallbackFailureReason,
        val searchedProviders: List<String>,
        val matchedCandidateCount: Int = 0,
        val rateLimitedProviders: List<String> = emptyList(),
        val userMessage: String
    ) : FallbackResolutionOutcome
}

/**
 * Authorized multi-provider download fallback resolver.
 *
 * When a track's primary provider cannot supply a downloadable source, searches
 * eligible downloadable providers with bounded concurrency, evaluates recording
 * identity conservatively via [RecordingIdentityMatcher], and verifies download
 * capability only on accepted matches — never downloading audio files to compare
 * candidates and never circumventing access restrictions.
 */
class AuthorizedDownloadFallbackResolver(
    private val providers: List<MusicProvider>,
    private val matcher: RecordingIdentityMatcher = RecordingIdentityMatcher(),
    private val searchTimeoutMs: Long = DEFAULT_PROVIDER_SEARCH_TIMEOUT_MS,
    private val capabilityTimeoutMs: Long = DEFAULT_CAPABILITY_TIMEOUT_MS
) {

    private data class RankedCandidate(
        val provider: MusicProvider,
        val canonicalProviderId: String,
        val track: ProviderTrack,
        val evaluation: MatchEvaluation,
        val isAlternateHint: Boolean,
        val providerPriority: Int
    )

    private val keyLocks = ConcurrentHashMap<String, Mutex>()

    suspend fun findDownloadableFallback(
        item: DiscoveryItem,
        failedProviderId: String,
        onStatusUpdate: ((String) -> Unit)? = null
    ): FallbackResolutionOutcome {
        val canonicalFailed = ProviderFormatter.canonicalProviderId(failedProviderId)
            .ifBlank { failedProviderId.trim().lowercase() }
        val lockKey = "$canonicalFailed:${item.providerItemId}"
        val mutex = keyLocks.computeIfAbsent(lockKey) { Mutex() }

        return try {
            mutex.withLock {
                resolveLocked(item, canonicalFailed, onStatusUpdate)
            }
        } finally {
            // Best-effort cleanup when uncontended to avoid unbounded map growth.
            if (!mutex.isLocked) {
                keyLocks.remove(lockKey, mutex)
            }
        }
    }

    private suspend fun resolveLocked(
        item: DiscoveryItem,
        canonicalFailed: String,
        onStatusUpdate: ((String) -> Unit)?
    ): FallbackResolutionOutcome {
        val alternateHints = parseAlternateProviders(item.extra["alternateProviders"], canonicalFailed)
        val eligibleProviders = orderEligibleProviders(canonicalFailed, alternateHints)
        if (eligibleProviders.isEmpty()) {
            return FallbackResolutionOutcome.NoMatch(
                reason = FallbackFailureReason.NO_ALTERNATE_PROVIDERS,
                searchedProviders = emptyList(),
                userMessage = "Original provider unavailable. No eligible alternate providers are available."
            )
        }

        val identity = item.toRecordingIdentity()
        val query = buildSearchQuery(identity)
        if (query.isBlank()) {
            return FallbackResolutionOutcome.NoMatch(
                reason = FallbackFailureReason.NO_ACCURATE_MATCH,
                searchedProviders = emptyList(),
                userMessage = "Original provider unavailable. Not enough track metadata to match alternates."
            )
        }

        onStatusUpdate?.invoke("Original source unavailable — searching alternate providers…")

        val searchedIds = eligibleProviders.map { canonicalIdOf(it) }
        val priorityIndex = searchedIds.withIndex().associate { (idx, pid) -> pid to idx }
        val semaphore = Semaphore(MAX_CONCURRENT_SEARCHES)
        val failedProviders = java.util.Collections.synchronizedList(mutableListOf<String>())
        val rateLimitedProviders = java.util.Collections.synchronizedList(mutableListOf<String>())

        val acceptedCandidates = coroutineScope {
            eligibleProviders.map { provider ->
                async {
                    semaphore.withPermit {
                        val pid = canonicalIdOf(provider)
                        val searchResult = try {
                            withTimeoutOrNull(searchTimeoutMs) {
                                provider.search(query, PER_PROVIDER_SEARCH_LIMIT)
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            if (isRateLimitError(e)) {
                                rateLimitedProviders.add(pid)
                            } else {
                                failedProviders.add(pid)
                            }
                            return@withPermit emptyList()
                        }

                        when (searchResult) {
                            is Result.Success -> {
                                val tracks = searchResult.data.take(PER_PROVIDER_SEARCH_LIMIT)
                                val candidates = mutableListOf<RankedCandidate>()
                                for (track in tracks) {
                                    if (!isCandidateEligibleForDownload(pid, track)) continue
                                    val evaluation = evaluateForDownload(identity, track)
                                    if (evaluation.isAccepted) {
                                        candidates.add(
                                            RankedCandidate(
                                                provider = provider,
                                                canonicalProviderId = pid,
                                                track = track,
                                                evaluation = evaluation,
                                                isAlternateHint = pid in alternateHints,
                                                providerPriority = priorityIndex[pid] ?: Int.MAX_VALUE
                                            )
                                        )
                                    }
                                }
                                candidates
                            }
                            is Result.Error -> {
                                if (isRateLimitError(searchResult.exception)) {
                                    rateLimitedProviders.add(pid)
                                } else {
                                    failedProviders.add(pid)
                                }
                                emptyList()
                            }
                            null, is Result.Loading -> {
                                failedProviders.add(pid)
                                emptyList()
                            }
                        }
                    }
                }
            }.awaitAll().flatten()
        }

        if (acceptedCandidates.isEmpty()) {
            val totalFailed = failedProviders.size + rateLimitedProviders.size
            return when {
                rateLimitedProviders.isNotEmpty() && totalFailed == eligibleProviders.size ->
                    FallbackResolutionOutcome.NoMatch(
                        reason = FallbackFailureReason.RATE_LIMITED,
                        searchedProviders = searchedIds,
                        rateLimitedProviders = rateLimitedProviders.toList(),
                        userMessage = "Original provider unavailable. Alternate providers are temporarily rate-limited. Please try again shortly."
                    )
                failedProviders.size == eligibleProviders.size ->
                    FallbackResolutionOutcome.NoMatch(
                        reason = FallbackFailureReason.ALL_ALTERNATES_FAILED,
                        searchedProviders = searchedIds,
                        userMessage = "Original provider unavailable. Could not reach alternate providers."
                    )
                rateLimitedProviders.isNotEmpty() ->
                    FallbackResolutionOutcome.NoMatch(
                        reason = FallbackFailureReason.RATE_LIMITED,
                        searchedProviders = searchedIds,
                        rateLimitedProviders = rateLimitedProviders.toList(),
                        userMessage = "Original provider unavailable. No match found and some alternates were rate-limited."
                    )
                else ->
                    FallbackResolutionOutcome.NoMatch(
                        reason = FallbackFailureReason.NO_ACCURATE_MATCH,
                        searchedProviders = searchedIds,
                        userMessage = "Original provider unavailable. No matching recording was found on alternate providers."
                    )
            }
        }

        val sorted = acceptedCandidates.sortedWith(
            compareByDescending<RankedCandidate> { it.evaluation.isrcMatched }
                .thenByDescending { it.isAlternateHint }
                .thenByDescending { it.evaluation.confidence }
                .thenBy { it.providerPriority }
                .thenBy { it.track.providerTrackId }
        )

        val toVerify = sorted.take(MAX_CAPABILITY_CHECKS)
        for (candidate in toVerify) {
            val capability = try {
                withTimeoutOrNull(capabilityTimeoutMs) {
                    candidate.provider.getDownloadCapability(candidate.track)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isRateLimitError(e)) {
                    rateLimitedProviders.add(candidate.canonicalProviderId)
                }
                null
            }

            if (capability is DownloadCapability.Downloadable && capability.sourceUrl.isNotBlank()) {
                val safeFileName = buildCanonicalFileName(item, capability.fileName)
                val decorated = capability.copy(
                    fileName = safeFileName,
                    sourceProvider = candidate.canonicalProviderId,
                    sourceTrackId = candidate.track.providerTrackId,
                    matchConfidence = candidate.evaluation.confidence,
                    isFallback = true
                )
                return FallbackResolutionOutcome.Found(
                    capability = decorated,
                    sourceProvider = candidate.canonicalProviderId,
                    sourceTrackId = candidate.track.providerTrackId,
                    confidence = candidate.evaluation.confidence,
                    isrcMatched = candidate.evaluation.isrcMatched,
                    searchedProviders = searchedIds
                )
            }
        }

        return FallbackResolutionOutcome.NoMatch(
            reason = FallbackFailureReason.NO_DOWNLOADABLE_ALTERNATE,
            searchedProviders = searchedIds,
            matchedCandidateCount = acceptedCandidates.size,
            rateLimitedProviders = rateLimitedProviders.toList(),
            userMessage = "Matching recording found on alternate providers, but no downloadable source is available."
        )
    }

    internal fun evaluateForDownload(
        identity: RecordingIdentity,
        candidate: ProviderTrack
    ): MatchEvaluation {
        val base = matcher.evaluate(identity, candidate)
        if (!base.isAccepted) return base

        if (!base.isrcMatched) {
            // Stricter confidence floor for permanent offline downloads than transient playback.
            if (base.confidence < DOWNLOAD_CONFIDENCE_THRESHOLD) {
                return base.copy(verdict = com.arclune.domain.playback.MatchVerdict.REJECTED_LOW_CONFIDENCE)
            }

            val reqDurMs = TimeUtils.normalizeDurationMs(identity.durationMs)
            val candDurMs = TimeUtils.normalizeDurationMs(candidate.durationMs)
            if (reqDurMs > 0L && candDurMs > 0L) {
                val delta = abs(reqDurMs - candDurMs)
                val minDur = minOf(reqDurMs, candDurMs).toDouble()
                val maxDur = maxOf(reqDurMs, candDurMs).toDouble()
                val ratio = if (minDur > 0.0) maxDur / minDur else Double.MAX_VALUE
                if (delta > DOWNLOAD_MAX_DURATION_DELTA_MS || ratio > DOWNLOAD_MAX_DURATION_RATIO) {
                    return base.copy(
                        verdict = com.arclune.domain.playback.MatchVerdict.REJECTED_DURATION_MISMATCH,
                        durationDeltaMs = delta
                    )
                }
            }
        }
        return base
    }

    private fun isCandidateEligibleForDownload(canonicalPid: String, track: ProviderTrack): Boolean {
        if (canonicalPid in EXCLUDED_PROVIDERS) return false
        if (canonicalPid == "netease") {
            if (track.extra["isFreeTrial"] == "true") return false
            val fee = track.extra["fee"]?.toIntOrNull()
            if (fee != null && fee != 0) return false
        }
        if (canonicalPid == "audius") {
            val downloadable = track.extra["isDownloadable"]?.toBooleanStrictOrNull()
            if (downloadable == false) return false
        }
        return true
    }

    private fun parseAlternateProviders(raw: String?, failedCanonicalId: String): Set<String> {
        if (raw.isNullOrBlank()) return emptySet()
        return raw.split(",")
            .map { ProviderFormatter.canonicalProviderId(it.trim()) }
            .filter { it.isNotBlank() && it != failedCanonicalId && it !in EXCLUDED_PROVIDERS }
            .toCollection(linkedSetOf())
    }

    private fun orderEligibleProviders(
        failedCanonicalId: String,
        alternateHints: Set<String>
    ): List<MusicProvider> {
        val seen = mutableSetOf<String>()
        val valid = providers.mapNotNull { provider ->
            val pid = canonicalIdOf(provider)
            if (pid.isBlank() || pid == failedCanonicalId || pid in EXCLUDED_PROVIDERS || !seen.add(pid)) {
                null
            } else {
                pid to provider
            }
        }

        val hinted = alternateHints.mapNotNull { hint ->
            valid.firstOrNull { (pid, _) -> pid == hint }?.second
        }
        val hintedIds = hinted.map { canonicalIdOf(it) }.toSet()

        val remaining = valid
            .filter { (pid, _) -> pid !in hintedIds }
            .sortedWith(
                compareBy<Pair<String, MusicProvider>>(
                    { (pid, _) ->
                        val idx = DEFAULT_PROVIDER_PRIORITY.indexOf(pid)
                        if (idx >= 0) idx else Int.MAX_VALUE
                    },
                    { (pid, _) -> pid }
                )
            )
            .map { it.second }

        return hinted + remaining
    }

    private fun buildSearchQuery(identity: RecordingIdentity): String {
        val artist = identity.mainArtist
            .takeIf { it.isNotBlank() && !it.equals("Unknown Artist", ignoreCase = true) }
            .orEmpty()
        return listOf(identity.title.trim(), artist.trim())
            .filter { it.isNotBlank() }
            .joinToString(" ")
    }

    private fun buildCanonicalFileName(item: DiscoveryItem, sourceFileName: String): String {
        val ext = sourceFileName.substringAfterLast('.', "mp3")
            .lowercase()
            .takeIf { it.isNotBlank() && it.length <= 5 }
            ?: "mp3"
        val artist = item.artist.trim().ifBlank { "Unknown Artist" }
        val title = item.title.trim().ifBlank { item.providerItemId }
        return "$artist - $title.$ext"
    }

    private fun canonicalIdOf(provider: MusicProvider): String {
        val raw: String? = try {
            provider.providerId
        } catch (_: Exception) {
            null
        }
        if (raw.isNullOrBlank()) return ""
        return ProviderFormatter.canonicalProviderId(raw)
            .ifBlank { raw.trim().lowercase() }
    }

    private fun isRateLimitError(error: Throwable?): Boolean {
        val msg = error?.message?.lowercase().orEmpty()
        return msg.contains("429") || msg.contains("rate limit") || msg.contains("too many requests")
    }

    companion object {
        const val DOWNLOAD_CONFIDENCE_THRESHOLD = 0.72
        const val DOWNLOAD_MAX_DURATION_DELTA_MS = 25_000L
        const val DOWNLOAD_MAX_DURATION_RATIO = 1.20
        private const val MAX_CONCURRENT_SEARCHES = 3
        private const val PER_PROVIDER_SEARCH_LIMIT = 8
        private const val MAX_CAPABILITY_CHECKS = 5
        private const val DEFAULT_PROVIDER_SEARCH_TIMEOUT_MS = 6_000L
        private const val DEFAULT_CAPABILITY_TIMEOUT_MS = 6_000L

        private val EXCLUDED_PROVIDERS = setOf("itunes", "mp3pm", "local")

        private val DEFAULT_PROVIDER_PRIORITY = listOf(
            "jiosaavn",
            "audius",
            "ytm",
            "netease",
            "kugou",
            "ccmixter",
            "musopen",
            "internet_archive",
            "openverse"
        )
    }
}

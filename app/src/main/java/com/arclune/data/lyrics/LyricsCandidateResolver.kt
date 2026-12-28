package com.arclune.data.lyrics

import com.arclune.domain.model.LyricsState
import com.arclune.domain.model.SyncedLine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Source-agnostic candidate-based lyrics resolution.
 *
 * Local/bundled candidates (marked [LyricsCandidate.isLocalAuthoritative]) are
 * evaluated first and win immediately when usable, so a known-good synchronized
 * local set is never overwritten by an inferior network candidate.
 *
 * Remote providers resolve in bounded structured concurrency: per-provider
 * timeouts, isolated failures (empty list), global cancellation propagation,
 * and no UI-thread blocking (caller dispatches to IO).
 */
class LyricsCandidateResolver(
    private val remoteProviders: List<LyricsProvider> = emptyList(),
    private val localProviders: List<LyricsProvider> = emptyList(),
    private val perProviderTimeoutMs: Long = 4_000L
) {
    private val parser = EnhancedLrcParser()

    suspend fun resolve(
        metadata: LyricsTrackMetadata,
        localCandidates: List<LyricsCandidate> = emptyList(),
        onProviderProgress: ((String) -> Unit)? = null
    ): ResolveResult {
        // 1. Local authoritative fast path (bundled/reference/sidecar/Room winners
        //    supplied by the caller as already-parsed candidates).
        val localScored = scoreAll(localCandidates, metadata)
        val localWinner = localScored
            .filter { it.candidate.isLocalAuthoritative && it.validation.isUsable }
            .let { LyricsCandidateRanker.rank(it) }
        if (localWinner != null) {
            return ResolveResult(localWinner, localScored + emptyList(), isLocalWin = true)
        }

        // 2. Parallel remote discovery with transient retry and sequential reporting.
        val remoteCandidates = discoverParallel(metadata, onProviderProgress)
        val all = localScored + scoreAll(remoteCandidates, metadata)
        val winner = LyricsCandidateRanker.rank(all)
        return ResolveResult(winner, all, isLocalWin = false)
    }

    suspend fun discoverParallel(
        metadata: LyricsTrackMetadata,
        onProviderProgress: ((String) -> Unit)? = null
    ): List<LyricsCandidate> {
        if (remoteProviders.isEmpty()) return emptyList()
        return coroutineScope {
            val foundSyncedWinner = java.util.concurrent.atomic.AtomicBoolean(false)
            val jobs = remoteProviders.map { provider ->
                async {
                    onProviderProgress?.invoke(provider.id)
                    var candidates = emptyList<LyricsCandidate>()
                    // Bounded retry: 1 initial attempt + 1 retry for transient failures unless
                    // another provider has already returned a synchronized lyric candidate.
                    for (attempt in 0..1) {
                        if (attempt == 1 && foundSyncedWinner.get()) break
                        try {
                            val res = withTimeoutOrNull(perProviderTimeoutMs) {
                                provider.search(metadata)
                            }
                            if (res != null) {
                                candidates = res
                                if (res.any {
                                        (it.format == LyricsCandidateFormat.SYNCED_WORD ||
                                            it.format == LyricsCandidateFormat.SYNCED_LINE) &&
                                            it.rawLyrics.isNotBlank()
                                    }
                                ) {
                                    foundSyncedWinner.set(true)
                                }
                                break
                            }
                            if (attempt == 0 && !foundSyncedWinner.get()) {
                                kotlinx.coroutines.delay(300L)
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            if (attempt == 0 && !foundSyncedWinner.get()) {
                                kotlinx.coroutines.delay(300L)
                            }
                        }
                    }
                    candidates
                }
            }
            val out = mutableListOf<LyricsCandidate>()
            for (j in jobs) {
                try {
                    out.addAll(j.await())
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Isolated: one provider never aborts the global resolution.
                }
            }
            out.toList()
        }
    }

    fun scoreAll(
        candidates: List<LyricsCandidate>,
        metadata: LyricsTrackMetadata
    ): List<LyricsCandidateRanker.ScoredCandidate> {
        return candidates.mapNotNull { c ->
            try {
                val parsed = parseCandidate(c)
                val validation = LyricsCandidateValidator.validate(
                    candidate = c,
                    metadata = metadata,
                    actualDurationMs = metadata.durationMs,
                    parsedLines = parsed.takeIf { c.format.isSynced }
                )
                LyricsCandidateRanker.ScoredCandidate(
                    candidate = c,
                    validation = validation,
                    parsedLines = parsed,
                    score = LyricsCandidateRanker.score(c, validation, parsed, metadata)
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
    }

    fun parseCandidate(candidate: LyricsCandidate): List<SyncedLine> {
        if (!candidate.format.isSynced) return emptyList()
        if (candidate.rawLyrics.isBlank()) return emptyList()
        return try {
            parser.parse(candidate.rawLyrics)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    data class ResolveResult(
        val winner: LyricsCandidateRanker.ScoredCandidate?,
        val allScored: List<LyricsCandidateRanker.ScoredCandidate>,
        val isLocalWin: Boolean
    )

    fun toLyricsState(
        winner: LyricsCandidateRanker.ScoredCandidate?,
        savedOffsetMs: Long = 0L
    ): LyricsState {
        if (winner == null || !winner.validation.isUsable) return LyricsState.Unavailable
        val c = winner.candidate
        return if (c.format.isSynced && winner.parsedLines.isNotEmpty()) {
            LyricsState.Synced(lines = winner.parsedLines, offsetMs = savedOffsetMs)
        } else if (c.rawLyrics.isNotBlank()) {
            LyricsState.Plain(c.rawLyrics.trim())
        } else {
            LyricsState.Unavailable
        }
    }
}

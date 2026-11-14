package com.arclune.data.lyrics

/**
 * Pluggable lyrics provider contract for the candidate-based pipeline.
 *
 * Implementations must be independently callable, must never throw for
 * ordinary misses (return emptyList), and must rethrow
 * [kotlinx.coroutines.CancellationException] without converting it to a miss.
 */
interface LyricsProvider {
    val id: String

    suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate>
}

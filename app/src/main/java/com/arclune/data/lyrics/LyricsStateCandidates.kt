package com.arclune.data.lyrics

import com.arclune.domain.model.LyricsState

/**
 * Shared LyricsState -> LyricsCandidate bridging so every legacy provider can
 * participate in the candidate pipeline without changing its existing API.
 */
fun LyricsState.toCandidates(
    providerId: String,
    title: String,
    artist: String,
    album: String? = null,
    durationMs: Long = 0L,
    providerTrackId: String? = null,
    providerConfidence: Float = 0.5f
): List<LyricsCandidate> {
    return when (this) {
        is LyricsState.Synced -> {
            if (lines.isEmpty()) return emptyList()
            val hasWords = lines.any { it.words.isNotEmpty() }
            val raw = try {
                EnhancedLrcSerializer.serialize(lines)
            } catch (_: Exception) {
                lines.joinToString("\n") { "[00:00.00] ${it.text}" }
            }
            listOf(
                LyricsCandidate(
                    providerId = providerId,
                    providerTrackId = providerTrackId,
                    title = title,
                    artist = artist,
                    album = album,
                    durationMs = durationMs,
                    rawLyrics = raw,
                    format = if (hasWords) LyricsCandidateFormat.SYNCED_WORD
                    else LyricsCandidateFormat.SYNCED_LINE,
                    providerConfidence = providerConfidence
                )
            )
        }
        is LyricsState.Plain -> {
            if (text.isBlank()) return emptyList()
            listOf(
                LyricsCandidate(
                    providerId = providerId,
                    providerTrackId = providerTrackId,
                    title = title,
                    artist = artist,
                    album = album,
                    durationMs = durationMs,
                    rawLyrics = text.trim(),
                    format = LyricsCandidateFormat.PLAIN,
                    providerConfidence = providerConfidence
                )
            )
        }
        is LyricsState.Unavailable,
        is LyricsState.NotFound,
        is LyricsState.Searching,
        is LyricsState.TryingAnotherSource,
        is LyricsState.TemporarilyUnavailable -> emptyList()
    }
}

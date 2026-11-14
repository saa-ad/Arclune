package com.arclune.data.lyrics

/**
 * Provider-agnostic lyrics candidate. No provider-specific response models
 * may leak past this point into validation/ranking.
 */
data class LyricsCandidate(
    val providerId: String,
    val providerTrackId: String? = null,
    val title: String = "",
    val artist: String = "",
    val album: String? = null,
    val durationMs: Long = 0L,
    /** Raw lyric payload: LRC text, Enhanced LRC, YRC, or plain text. */
    val rawLyrics: String = "",
    val format: LyricsCandidateFormat = LyricsCandidateFormat.UNKNOWN,
    val sourceUrl: String? = null,
    /** True for bundled/reference/local authoritative candidates. */
    val isLocalAuthoritative: Boolean = false,
    /** Provider self-reported confidence in [0..1], defaults to neutral. */
    val providerConfidence: Float = 0.5f,
    val diagnostics: Map<String, String> = emptyMap()
)

enum class LyricsCandidateFormat {
    SYNCED_WORD,
    SYNCED_LINE,
    SYNCED_UNKNOWN,
    PLAIN,
    UNKNOWN;

    val isSynced: Boolean
        get() = this == SYNCED_WORD || this == SYNCED_LINE || this == SYNCED_UNKNOWN
}

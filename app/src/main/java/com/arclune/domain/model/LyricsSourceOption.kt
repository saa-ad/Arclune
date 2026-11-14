package com.arclune.domain.model

/**
 * One validated, usable lyrics source for the current track, as produced by
 * the candidate pipeline. The chooser lists exactly these — never the full
 * provider registry, never HTTP-success-but-empty providers.
 */
data class LyricsSourceOption(
    /** Stable provider id (e.g. "lrclib", "qq", "jiosaavn"). */
    val providerId: String,
    /** Human-readable name (e.g. "QQ Music"). */
    val displayName: String,
    val isSynced: Boolean,
    val isWordSynced: Boolean
) {
    val secondaryLabel: String
        get() = when {
            isWordSynced -> "Word synchronized"
            isSynced -> "Synchronized"
            else -> "Plain lyrics"
        }
}

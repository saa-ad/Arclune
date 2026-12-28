package com.arclune.ui.player

/**
 * Two connected content modes of the unified Arclune full-player experience:
 * - [MAIN]: Primary vertical music experience with hero artwork, metadata, seek scrubber,
 *   3-button controls, lyrics preview, artist info, album context, similar track recommendations,
 *   credits, and sticky playback header.
 * - [LYRICS]: Dedicated synchronized lyrics experience with TTML syllable karaoke glow,
 *   auto-follow, manual offset calibration, and tap-to-seek.
 *
 * (Queue is accessed separately through dedicated contextual actions and sheets).
 */
enum class PlayerMode(val displayName: String) {
    MAIN("Main"),
    LYRICS("Lyrics");

    companion object {
        /** Backwards-compatibility alias for tests and historical references */
        val COVER: PlayerMode get() = MAIN
    }
}

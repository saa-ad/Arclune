package com.arclune.domain.visualizer

import kotlinx.coroutines.flow.StateFlow

/**
 * Platform abstraction for the real-time FFT visualizer.
 *
 * UI layer (ViewModel/Compose) depends only on this interface.
 * Android-specific resources (android.media.audiofx.Visualizer) stay in the
 * data layer implementation.
 */
interface VisualizerController {
    val visualizerState: StateFlow<VisualizerState>

    /**
     * Attach to a new audio session. 0 / ERROR means no active session.
     * Implementations must release any previous Visualizer.
     */
    fun attach(sessionId: Int)

    /**
     * Notify playing state changes. When paused, visualizer should settle
     * gracefully and avoid indefinite processing.
     */
    fun setPlaying(isPlaying: Boolean)

    /** Release all resources. Safe to call multiple times. */
    fun release()
}

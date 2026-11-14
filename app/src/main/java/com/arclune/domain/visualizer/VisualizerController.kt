package com.arclune.domain.visualizer

import kotlinx.coroutines.flow.StateFlow

/**
 * Real-time audio visualizer controller.
 *
 * UI layer (ViewModel/Compose) depends only on this interface.
 * Decoded PCM analysis runs via Media3's TeeAudioProcessor pipeline.
 */
interface VisualizerController {
    val visualizerState: StateFlow<VisualizerState>

    /**
     * AudioBufferSink adapter for Media3 TeeAudioProcessor integration.
     */
    val audioBufferSink: androidx.media3.exoplayer.audio.TeeAudioProcessor.AudioBufferSink? get() = null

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

    /**
     * Clear stale FFT buffers on track change to prevent old track energy from lingering.
     * Must also clear waveform ring, transient state, and bump the frame sequence so
     * spectrogram renderers drop pre-change history.
     */
    fun onTrackChanged() {}

    /**
     * Clear short-term analysis state on seek (same guarantees as [onTrackChanged]
     * but without toggling active flags). Spectrogram renderers must discard
     * columns from before the seek to avoid misleading history.
     */
    fun onSeek() {}

    /**
     * Set FFT sensitivity scaling factor (default 1.0f).
     */
    fun setSensitivity(sensitivity: Float) {}
}

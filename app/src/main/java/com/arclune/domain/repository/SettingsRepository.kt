package com.arclune.domain.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

interface SettingsRepository {
    /**
     * Authoritative persisted Arclune theme selection.
     * Stores an [ArcluneThemeVariant] id ("crimson" | "midnight" | "sketch").
     * Legacy SYSTEM / DARK / LIGHT values migrate to "crimson" (see impl).
     */
    val themeMode: Flow<String> get() = flowOf("crimson")
    val isDarkTheme: Flow<Boolean>
    val isVisualizerEnabled: Flow<Boolean> get() = flowOf(true)
    val visualizerModeIndex: Flow<Int>
    val visualizerSensitivity: Flow<Float>
    val hasCompletedOnboarding: Flow<Boolean> get() = flowOf(false)
    val crossfadeDurationMs: Flow<Int> get() = flowOf(2000)
    /** User preference for automatically queuing similar songs on isolated single-song playback. */
    val autoQueueSimilarEnabled: Flow<Boolean> get() = flowOf(true)
    /** Optional in-app reduced motion toggle (OR'd with system animator duration scale). */
    val reducedMotionEnabled: Flow<Boolean> get() = flowOf(false)
    /** Persisted IDs of curated playlists that the user has deleted/dismissed. */
    val dismissedCuratedPlaylistIds: Flow<Set<String>> get() = flowOf(emptySet())

    fun isCompletedOnboardingSync(): Boolean = false
    fun isReducedMotionEnabledSync(): Boolean = false

    suspend fun setThemeMode(mode: String) {}
    suspend fun setDarkTheme(isDark: Boolean)
    suspend fun setVisualizerEnabled(enabled: Boolean) {}
    suspend fun setVisualizerModeIndex(index: Int)
    suspend fun setVisualizerSensitivity(sensitivity: Float)
    suspend fun setCompletedOnboarding(completed: Boolean) {}
    suspend fun setCrossfadeDurationMs(durationMs: Int) {}
    suspend fun setAutoQueueSimilarEnabled(enabled: Boolean) {}
    suspend fun setReducedMotionEnabled(enabled: Boolean) {}
    suspend fun dismissCuratedPlaylist(curatedId: String) {}
}

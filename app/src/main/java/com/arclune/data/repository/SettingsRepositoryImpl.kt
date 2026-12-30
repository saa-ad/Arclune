package com.arclune.data.repository

import android.content.Context
import android.content.SharedPreferences
import com.arclune.domain.repository.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

@Singleton
class SettingsRepositoryImpl @Inject constructor(
    @ApplicationContext context: Context
) : SettingsRepository {

    private val sharedPrefs: SharedPreferences = context.getSharedPreferences("arclune_settings", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_SCHEMA = "visualizer_mode_schema_version"
        private const val KEY_INDEX = "visualizer_mode_index"
        private const val SCHEMA_V2 = 2

        /**
         * One-time V1→V2 migration, safe to call on every launch.
         * V1: 0=SPECTRUM, 1=CIRCULAR×, 2=ARC×, 3=WAVEFORM, 4=PARTICLES×.
         * V2: 0=SPECTRUM, 1=WAVEFORM, 2=SPECTROGRAM, 3=LANDSCAPE, 4=HALO.
         * Obsolete selections collapse to SPECTRUM_BARS (0); WAVEFORM (3→1)
         * preserves intent. Result is always a valid V2 index.
         */
        fun readMigratedVisualizerIndex(prefs: SharedPreferences): Int {
            val stored = try {
                prefs.getInt(KEY_INDEX, 0)
            } catch (_: Exception) {
                0
            }
            val schema = try {
                prefs.getInt(KEY_SCHEMA, 1)
            } catch (_: Exception) {
                1
            }
            if (schema >= SCHEMA_V2) return stored.coerceIn(0, 4)
            val migrated = when (stored) {
                0 -> 0 // SPECTRUM_BARS preserved
                3 -> 1 // WAVEFORM 3→1 preserves intent
                else -> 0 // 1,2,4 obsolete + out-of-range → default
            }
            try {
                prefs.edit().putInt(KEY_INDEX, migrated).putInt(KEY_SCHEMA, SCHEMA_V2).apply()
            } catch (_: Exception) { }
            return migrated
        }
    }

    /**
     * Canonical Arclune theme id: "crimson" (Premium Crimson, dark-first).
     * Controlled migration: legacy "aero" | "midnight" | "sketch" safely map to "crimson".
     */
    private fun normalizeThemeMode(raw: String?): String {
        return when (raw?.trim()?.lowercase()) {
            "crimson" -> "crimson"
            "aero", "midnight", "sketch" -> "crimson"
            else -> "crimson"
        }
    }

    private fun isDarkForTheme(normalized: String): Boolean {
        return true
    }

    private val _themeMode = MutableStateFlow(normalizeThemeMode(sharedPrefs.getString("theme_mode", "crimson")))
    private val _isDarkTheme = MutableStateFlow(
        sharedPrefs.getBoolean("is_dark_theme", true)
    )
    private val _isVisualizerEnabled = MutableStateFlow(sharedPrefs.getBoolean("is_visualizer_enabled", true))
    private val _visualizerModeIndex = MutableStateFlow(readMigratedVisualizerIndex(sharedPrefs))
    private val _visualizerSensitivity = MutableStateFlow(sharedPrefs.getFloat("visualizer_sensitivity", 1.0f))
    private val _hasCompletedOnboarding = MutableStateFlow(
        sharedPrefs.getBoolean("has_completed_onboarding", false)
    )
    private val _crossfadeDurationMs = MutableStateFlow(sharedPrefs.getInt("crossfade_duration_ms", 2000))
    private val _autoQueueSimilarEnabled = MutableStateFlow(
        sharedPrefs.getBoolean("auto_queue_similar_enabled", true)
    )
    private val _reducedMotionEnabled = MutableStateFlow(
        sharedPrefs.getBoolean("reduced_motion_enabled", false)
    )
    private val _dismissedCuratedPlaylistIds = MutableStateFlow(
        sharedPrefs.getStringSet("dismissed_curated_playlists", emptySet())?.toSet().orEmpty()
    )

    override val themeMode: Flow<String> = _themeMode

    override val isDarkTheme: Flow<Boolean> = _isDarkTheme

    override val isVisualizerEnabled: Flow<Boolean> = _isVisualizerEnabled

    override val visualizerModeIndex: Flow<Int> = _visualizerModeIndex

    override val visualizerSensitivity: Flow<Float> = _visualizerSensitivity

    override val hasCompletedOnboarding: Flow<Boolean> = _hasCompletedOnboarding

    override val crossfadeDurationMs: Flow<Int> = _crossfadeDurationMs

    override val autoQueueSimilarEnabled: Flow<Boolean> = _autoQueueSimilarEnabled

    override val reducedMotionEnabled: Flow<Boolean> = _reducedMotionEnabled

    override val dismissedCuratedPlaylistIds: Flow<Set<String>> = _dismissedCuratedPlaylistIds

    override fun isCompletedOnboardingSync(): Boolean {
        return sharedPrefs.getBoolean("has_completed_onboarding", false)
    }

    override fun isReducedMotionEnabledSync(): Boolean {
        return sharedPrefs.getBoolean("reduced_motion_enabled", false)
    }

    override suspend fun setThemeMode(mode: String) {
        val normalized = normalizeThemeMode(mode)
        sharedPrefs.edit().putString("theme_mode", normalized).apply()
        _themeMode.value = normalized
        setDarkTheme(isDarkForTheme(normalized))
    }

    override suspend fun setDarkTheme(isDark: Boolean) {
        // Premium Crimson Dark-first is the only supported theme; keep dark mode locked.
        sharedPrefs.edit().putBoolean("is_dark_theme", true).apply()
        _isDarkTheme.value = true
    }

    override suspend fun setVisualizerEnabled(enabled: Boolean) {
        sharedPrefs.edit().putBoolean("is_visualizer_enabled", enabled).apply()
        _isVisualizerEnabled.value = enabled
    }

    override suspend fun setVisualizerModeIndex(index: Int) {
        sharedPrefs.edit().putInt("visualizer_mode_index", index.coerceIn(0, 4)).apply()
        _visualizerModeIndex.value = index.coerceIn(0, 4)
    }

    override suspend fun setVisualizerSensitivity(sensitivity: Float) {
        sharedPrefs.edit().putFloat("visualizer_sensitivity", sensitivity.coerceIn(0.1f, 2.0f)).apply()
        _visualizerSensitivity.value = sensitivity.coerceIn(0.1f, 2.0f)
    }

    override suspend fun setCompletedOnboarding(completed: Boolean) {
        sharedPrefs.edit().putBoolean("has_completed_onboarding", completed).apply()
        _hasCompletedOnboarding.value = completed
    }

    override suspend fun setCrossfadeDurationMs(durationMs: Int) {
        val clamped = durationMs.coerceIn(0, 10000)
        sharedPrefs.edit().putInt("crossfade_duration_ms", clamped).apply()
        _crossfadeDurationMs.value = clamped
    }

    override suspend fun setAutoQueueSimilarEnabled(enabled: Boolean) {
        sharedPrefs.edit().putBoolean("auto_queue_similar_enabled", enabled).apply()
        _autoQueueSimilarEnabled.value = enabled
    }

    override suspend fun setReducedMotionEnabled(enabled: Boolean) {
        sharedPrefs.edit().putBoolean("reduced_motion_enabled", enabled).apply()
        _reducedMotionEnabled.value = enabled
    }

    override suspend fun dismissCuratedPlaylist(curatedId: String) {
        val clean = curatedId.trim()
        if (clean.isBlank()) return
        val updated = _dismissedCuratedPlaylistIds.value + clean
        sharedPrefs.edit().putStringSet("dismissed_curated_playlists", HashSet(updated)).apply()
        _dismissedCuratedPlaylistIds.value = updated
    }
}
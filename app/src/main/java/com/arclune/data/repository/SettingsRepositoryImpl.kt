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

    /**
     * Canonical Arclune theme ids: "crimson" | "midnight" | "sketch".
     * Legacy SYSTEM / DARK / LIGHT values migrate deterministically to "crimson".
     */
    private fun normalizeThemeMode(raw: String?): String {
        return when (raw?.trim()?.lowercase()) {
            "crimson" -> "crimson"
            "midnight" -> "midnight"
            "sketch" -> "sketch"
            else -> "crimson"
        }
    }

    private fun isDarkForTheme(normalized: String): Boolean {
        return when (normalized) {
            "sketch" -> false
            else -> true
        }
    }

    private val _themeMode = MutableStateFlow(normalizeThemeMode(sharedPrefs.getString("theme_mode", "crimson")))
    private val _isDarkTheme = MutableStateFlow(
        // Brightness is derived from the Arclune variant, not the system setting.
        isDarkForTheme(normalizeThemeMode(sharedPrefs.getString("theme_mode", "crimson")))
    )
    private val _isVisualizerEnabled = MutableStateFlow(sharedPrefs.getBoolean("is_visualizer_enabled", true))
    private val _visualizerModeIndex = MutableStateFlow(sharedPrefs.getInt("visualizer_mode_index", 0))
    private val _visualizerSensitivity = MutableStateFlow(sharedPrefs.getFloat("visualizer_sensitivity", 1.0f))

    override val themeMode: Flow<String> = _themeMode

    override val isDarkTheme: Flow<Boolean> = _isDarkTheme

    override val isVisualizerEnabled: Flow<Boolean> = _isVisualizerEnabled

    override val visualizerModeIndex: Flow<Int> = _visualizerModeIndex

    override val visualizerSensitivity: Flow<Float> = _visualizerSensitivity

    override suspend fun setThemeMode(mode: String) {
        val normalized = normalizeThemeMode(mode)
        sharedPrefs.edit().putString("theme_mode", normalized).apply()
        _themeMode.value = normalized
        setDarkTheme(isDarkForTheme(normalized))
    }

    override suspend fun setDarkTheme(isDark: Boolean) {
        sharedPrefs.edit().putBoolean("is_dark_theme", isDark).apply()
        _isDarkTheme.value = isDark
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
}
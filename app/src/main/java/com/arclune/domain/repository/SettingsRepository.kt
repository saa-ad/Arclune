package com.arclune.domain.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

interface SettingsRepository {
    val themeMode: Flow<String> get() = flowOf("SYSTEM")
    val isDarkTheme: Flow<Boolean>
    val isVisualizerEnabled: Flow<Boolean> get() = flowOf(true)
    val visualizerModeIndex: Flow<Int>
    val visualizerSensitivity: Flow<Float>

    suspend fun setThemeMode(mode: String) {}
    suspend fun setDarkTheme(isDark: Boolean)
    suspend fun setVisualizerEnabled(enabled: Boolean) {}
    suspend fun setVisualizerModeIndex(index: Int)
    suspend fun setVisualizerSensitivity(sensitivity: Float)
}

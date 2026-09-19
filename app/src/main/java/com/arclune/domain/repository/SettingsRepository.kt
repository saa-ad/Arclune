package com.arclune.domain.repository

import kotlinx.coroutines.flow.Flow

interface SettingsRepository {
    val isDarkTheme: Flow<Boolean>
    val visualizerModeIndex: Flow<Int>
    val visualizerSensitivity: Flow<Float>

    suspend fun setDarkTheme(isDark: Boolean)
    suspend fun setVisualizerModeIndex(index: Int)
    suspend fun setVisualizerSensitivity(sensitivity: Float)
}

package com.arclune.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arclune.domain.repository.SettingsRepository
import com.arclune.domain.visualizer.VisualizerMode
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SettingsUiState(
    val isDarkTheme: Boolean = true,
    val visualizerMode: VisualizerMode = VisualizerMode.ARC_SPECTRUM,
    val visualizerSensitivity: Float = 1.0f,
    val appVersion: String = "1.0.0-alpha"
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            settingsRepository.visualizerModeIndex
                .collect { index ->
                    _uiState.value = _uiState.value.copy(visualizerMode = VisualizerMode.fromIndex(index))
                }
        }
        viewModelScope.launch {
            settingsRepository.visualizerSensitivity
                .collect { sensitivity ->
                    _uiState.value = _uiState.value.copy(visualizerSensitivity = sensitivity)
                }
        }
        viewModelScope.launch {
            settingsRepository.isDarkTheme
                .collect { isDark ->
                    _uiState.value = _uiState.value.copy(isDarkTheme = isDark)
                }
        }
    }

    fun setVisualizerMode(mode: VisualizerMode) {
        viewModelScope.launch {
            settingsRepository.setVisualizerModeIndex(mode.index)
        }
    }

    fun setVisualizerSensitivity(sensitivity: Float) {
        viewModelScope.launch {
            settingsRepository.setVisualizerSensitivity(sensitivity)
        }
    }

    fun setDarkTheme(isDark: Boolean) {
        viewModelScope.launch {
            settingsRepository.setDarkTheme(isDark)
        }
    }
}

package com.arclune.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arclune.domain.repository.SettingsRepository
import com.arclune.domain.visualizer.VisualizerMode
import com.arclune.ui.theme.ArcluneThemeVariant
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SettingsUiState(
    val themeVariant: ArcluneThemeVariant = ArcluneThemeVariant.CRIMSON,
    val isDarkTheme: Boolean = true,
    val isVisualizerEnabled: Boolean = true,
    val visualizerMode: VisualizerMode = VisualizerMode.SPECTRUM_BARS,
    val visualizerSensitivity: Float = 1.0f,
    val appVersion: String = "2.0.0",
    val buildNumber: String = "2",
    val developer: String = "0.omni_man.0",
    val designer: String = "Saaaaad",
    val downloadPath: String = "Internal Storage/Android/data/com.arclune/files/downloads"
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            settingsRepository.themeMode
                .collect { mode ->
                    _uiState.value = _uiState.value.copy(themeVariant = ArcluneThemeVariant.fromPersisted(mode))
                }
        }
        viewModelScope.launch {
            settingsRepository.isVisualizerEnabled
                .collect { enabled ->
                    _uiState.value = _uiState.value.copy(isVisualizerEnabled = enabled)
                }
        }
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

    fun setThemeVariant(variant: ArcluneThemeVariant) {
        viewModelScope.launch {
            settingsRepository.setThemeMode(variant.id)
        }
    }

    /** Kept for compatibility; normalizes legacy values to a variant id. */
    fun setThemeMode(mode: String) {
        viewModelScope.launch {
            settingsRepository.setThemeMode(ArcluneThemeVariant.fromPersisted(mode).id)
        }
    }

    fun setVisualizerEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setVisualizerEnabled(enabled)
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

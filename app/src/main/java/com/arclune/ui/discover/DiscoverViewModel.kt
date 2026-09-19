package com.arclune.ui.discover

import androidx.lifecycle.ViewModel
import com.arclune.domain.model.DiscoverResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject

data class DiscoverUiState(
    val query: String = "",
    val results: List<DiscoverResult> = emptyList(),
    val isLoading: Boolean = false
)

@HiltViewModel
class DiscoverViewModel @Inject constructor() : ViewModel() {

    private val _uiState = MutableStateFlow(DiscoverUiState())
    val uiState: StateFlow<DiscoverUiState> = _uiState.asStateFlow()
}

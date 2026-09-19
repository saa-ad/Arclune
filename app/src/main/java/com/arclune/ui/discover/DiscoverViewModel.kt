package com.arclune.ui.discover

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arclune.core.common.Result
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.usecase.SearchDiscoveryUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException
import javax.inject.Inject

data class DiscoverUiState(
    val query: String = "",
    val items: List<DiscoveryItem> = emptyList(),
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val isOffline: Boolean = false,
    val hasSearched: Boolean = false
) {
    val isInitial: Boolean get() = !hasSearched && !isLoading && errorMessage == null
    val isEmpty: Boolean get() = hasSearched && !isLoading && items.isEmpty() && errorMessage == null
    val isSuccess: Boolean get() = hasSearched && !isLoading && items.isNotEmpty() && errorMessage == null
}

@HiltViewModel
class DiscoverViewModel @Inject constructor(
    private val searchDiscoveryUseCase: SearchDiscoveryUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(DiscoverUiState())
    val uiState: StateFlow<DiscoverUiState> = _uiState.asStateFlow()

    private var searchJob: Job? = null
    private var currentQuery: String = ""

    fun onQueryChange(newQuery: String) {
        _uiState.update { it.copy(query = newQuery, errorMessage = null, isOffline = false) }
        // Do not auto-search on every keystroke; UI will call search() on IME action
    }

    fun search(query: String = _uiState.value.query) {
        val trimmed = query.trim()
        currentQuery = trimmed

        // Cancel obsolete search
        searchJob?.cancel()

        if (trimmed.isBlank()) {
            _uiState.update {
                it.copy(
                    query = query,
                    isLoading = false,
                    items = emptyList(),
                    errorMessage = null,
                    isOffline = false,
                    hasSearched = false
                )
            }
            return
        }

        searchJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    query = query,
                    isLoading = true,
                    errorMessage = null,
                    isOffline = false,
                    hasSearched = true
                )
            }

            val result = try {
                searchDiscoveryUseCase(trimmed)
            } catch (e: Exception) {
                // Should not happen as use case handles, but keep
                Result.Error(e)
            }

            // Prevent stale result overwrite: only apply if query still matches current
            if (trimmed != currentQuery) return@launch

            when (result) {
                is Result.Success -> {
                    val items = result.data
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            items = items,
                            errorMessage = null,
                            isOffline = false
                        )
                    }
                }
                is Result.Error -> {
                    val isOffline = result.exception is IOException
                    val msg = when {
                        isOffline -> "No internet connection. Local library remains available."
                        result.message?.contains("timeout", ignoreCase = true) == true -> "Request timed out. Please try again."
                        result.exception.message?.isNotBlank() == true -> result.exception.message
                        else -> "Something went wrong. Please try again."
                    }
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            items = emptyList(),
                            errorMessage = msg,
                            isOffline = isOffline
                        )
                    }
                }
                is Result.Loading -> Unit // not used
            }
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        currentQuery = ""
        _uiState.update { DiscoverUiState(query = "") }
    }

    fun retry() {
        search(currentQuery)
    }
}

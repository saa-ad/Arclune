package com.arclune.ui.downloads

import androidx.lifecycle.ViewModel
import com.arclune.domain.model.DownloadState
import com.arclune.domain.model.Song
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject

data class DownloadUiState(
    val downloadedSongs: List<Song> = emptyList(),
    val activeDownloads: List<DownloadState> = emptyList(),
    val totalStorageBytes: Long = 0L
)

@HiltViewModel
class DownloadsViewModel @Inject constructor() : ViewModel() {

    private val _uiState = MutableStateFlow(DownloadUiState())
    val uiState: StateFlow<DownloadUiState> = _uiState.asStateFlow()
}

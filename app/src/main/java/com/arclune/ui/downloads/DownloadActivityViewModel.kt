package com.arclune.ui.downloads

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arclune.domain.usecase.CancelDownloadUseCase
import com.arclune.domain.usecase.ObserveDownloadsUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Shared nav-graph-scoped ViewModel powering the compact persistent
 * [DownloadActivityBanner]. Driven solely by the canonical Room downloads flow
 * with distinct summary mapping so byte-level ticks never churn the whole app shell.
 */
@HiltViewModel
class DownloadActivityViewModel @Inject constructor(
    observeDownloadsUseCase: ObserveDownloadsUseCase,
    private val cancelDownloadUseCase: CancelDownloadUseCase
) : ViewModel() {

    val summary: StateFlow<DownloadActivitySummary?> = observeDownloadsUseCase()
        .map { downloads -> computeDownloadActivitySummary(downloads) }
        .distinctUntilChanged { old, new ->
            old?.primaryDownload?.id == new?.primaryDownload?.id &&
                old?.activeCount == new?.activeCount &&
                old?.label == new?.label &&
                old?.progressFraction == new?.progressFraction &&
                old?.isPausedOnly == new?.isPausedOnly
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun cancelDownload(id: Long) {
        viewModelScope.launch {
            try {
                cancelDownloadUseCase(id)
            } catch (_: Exception) {}
        }
    }
}

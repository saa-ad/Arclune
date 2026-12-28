package com.arclune.ui.downloads

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arclune.data.download.DownloadedMediaDataSource
import com.arclune.domain.model.Download
import com.arclune.domain.usecase.CancelDownloadUseCase
import com.arclune.domain.usecase.ObserveDownloadsUseCase
import com.arclune.domain.usecase.PauseDownloadUseCase
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.domain.usecase.RemoveDownloadUseCase
import com.arclune.domain.usecase.RetryDownloadUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class DownloadUiState(
    val downloads: List<Download> = emptyList(),
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val errorMessage: String? = null
)

@HiltViewModel
class DownloadsViewModel @Inject constructor(
    private val observeDownloadsUseCase: ObserveDownloadsUseCase,
    private val pauseDownloadUseCase: PauseDownloadUseCase,
    private val cancelDownloadUseCase: CancelDownloadUseCase,
    private val retryDownloadUseCase: RetryDownloadUseCase,
    private val removeDownloadUseCase: RemoveDownloadUseCase,
    private val downloadedMediaDataSource: DownloadedMediaDataSource,
    private val playSongUseCase: PlaySongUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(DownloadUiState())
    val uiState: StateFlow<DownloadUiState> = _uiState.asStateFlow()
    private var observeJob: kotlinx.coroutines.Job? = null

    init {
        observeDownloads()
    }

    fun refresh() {
        if (_uiState.value.isRefreshing) return
        _uiState.update { it.copy(isRefreshing = true, errorMessage = null) }
        observeDownloads()
    }

    private fun observeDownloads() {
        observeJob?.cancel()
        observeJob = viewModelScope.launch {
            observeDownloadsUseCase()
                .catch { e -> _uiState.update { it.copy(isLoading = false, isRefreshing = false, errorMessage = e.message) } }
                // Progress callbacks can fire per byte written: normalize the
                // volatile counters this screen never displays, then drop
                // emissions with no visible change so progress ticks don't
                // recompose every row (and re-probe artwork files) at I/O rate.
                .map { list -> list.map { it.withoutVolatileProgress() } }
                .distinctUntilChanged()
                .collect { list ->
                    _uiState.update { it.copy(isLoading = false, isRefreshing = false, downloads = list, errorMessage = null) }
                }
        }
    }

    fun cancel(id: Long) {
        viewModelScope.launch {
            try { cancelDownloadUseCase(id) } catch (_: Exception) {}
        }
    }

    fun pause(id: Long) {
        viewModelScope.launch {
            try { pauseDownloadUseCase(id) } catch (_: Exception) {}
        }
    }

    fun retry(id: Long) {
        viewModelScope.launch {
            try { retryDownloadUseCase(id) } catch (_: Exception) {}
        }
    }

    fun remove(id: Long) {
        viewModelScope.launch {
            try { removeDownloadUseCase(id) } catch (_: Exception) {}
        }
    }

/**
 * Plays a completed downloaded song through the existing playback architecture.
     *
     * Resolves the download record to a [com.arclune.domain.model.Song] via
     * [DownloadedMediaDataSource], then delegates to [PlaySongUseCase] which feeds
     * the Song into the existing [com.arclune.playback.PlaybackController] →
     * MediaController → ArclunePlaybackService → ExoPlayer chain.
     *
     * Only COMPLETED downloads with a valid file on disk are resolved; all other
     * statuses are silently ignored (the UI guards against calling this for
     * non-completed items).
     *
     * The queue is set to all currently valid completed downloads so that
     * next/previous navigation works within the download collection.
     */
    fun playDownload(downloadId: Long) {
        viewModelScope.launch {
            try {
                val allDownloaded = downloadedMediaDataSource.getDownloadedSongs()
                if (allDownloaded.isEmpty()) return@launch
                val targetId = DownloadedMediaDataSource.songIdForDownload(downloadId)
                val targetSong = allDownloaded.firstOrNull { it.id == targetId } ?: return@launch
                playSongUseCase(targetSong, allDownloaded)
            } catch (_: Exception) {}
        }
    }
}

/**
 * Strips per-byte volatile counters for UI diffing. The downloads screen
 * renders integer percent + status only; byte counts and write timestamps
 * must not invalidate the list on every I/O callback.
 */
internal fun Download.withoutVolatileProgress(): Download =
    copy(downloadedBytes = 0L, totalBytes = null, updatedAt = 0L)

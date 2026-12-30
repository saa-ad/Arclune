package com.arclune.ui.downloads

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arclune.data.download.DownloadedMediaDataSource
import com.arclune.domain.model.Download
import com.arclune.domain.model.DownloadStatus
import com.arclune.domain.usecase.CancelDownloadUseCase
import com.arclune.domain.usecase.ObserveDownloadsUseCase
import com.arclune.domain.usecase.PauseDownloadUseCase
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.domain.usecase.RemoveDownloadUseCase
import com.arclune.domain.usecase.RetryDownloadUseCase
import com.arclune.playback.cache.PlaybackStreamCacheManager
import com.arclune.ui.components.UserFriendlyErrorFormatter
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

enum class DownloadsFilter(val label: String) {
    ALL("All"),
    DOWNLOADED("Offline"),
    ACTIVE("Active"),
    QUEUED("Queued"),
    FAILED("Failed")
}

data class DownloadUiState(
    val downloads: List<Download> = emptyList(),
    val selectedFilter: DownloadsFilter = DownloadsFilter.ALL,
    val totalDownloadedBytes: Long = 0L,
    val streamCacheBytes: Long = 0L,
    val downloadedCount: Int = 0,
    val activeCount: Int = 0,
    val queuedCount: Int = 0,
    val failedCount: Int = 0,
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val errorMessage: String? = null
) {
    val visibleDownloads: List<Download>
        get() = when (selectedFilter) {
            DownloadsFilter.ALL -> downloads
            DownloadsFilter.DOWNLOADED -> downloads.filter { it.status == DownloadStatus.COMPLETED }
            DownloadsFilter.ACTIVE -> downloads.filter {
                it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.PAUSED
            }
            DownloadsFilter.QUEUED -> downloads.filter { it.status == DownloadStatus.QUEUED }
            DownloadsFilter.FAILED -> downloads.filter {
                it.status == DownloadStatus.FAILED || it.status == DownloadStatus.CANCELLED
            }
        }
}

@HiltViewModel
class DownloadsViewModel internal constructor(
    private val observeDownloadsUseCase: ObserveDownloadsUseCase,
    private val pauseDownloadUseCase: PauseDownloadUseCase,
    private val cancelDownloadUseCase: CancelDownloadUseCase,
    private val retryDownloadUseCase: RetryDownloadUseCase,
    private val removeDownloadUseCase: RemoveDownloadUseCase,
    private val downloadedMediaDataSource: DownloadedMediaDataSource,
    private val playSongUseCase: PlaySongUseCase,
    private val appContext: Context?,
    private val streamCacheManager: PlaybackStreamCacheManager?,
    @Suppress("UNUSED_PARAMETER") marker: Unit
) : ViewModel() {

    @Inject
    constructor(
        observeDownloadsUseCase: ObserveDownloadsUseCase,
        pauseDownloadUseCase: PauseDownloadUseCase,
        cancelDownloadUseCase: CancelDownloadUseCase,
        retryDownloadUseCase: RetryDownloadUseCase,
        removeDownloadUseCase: RemoveDownloadUseCase,
        downloadedMediaDataSource: DownloadedMediaDataSource,
        playSongUseCase: PlaySongUseCase,
        @ApplicationContext context: Context,
        streamCacheManager: PlaybackStreamCacheManager
    ) : this(
        observeDownloadsUseCase = observeDownloadsUseCase,
        pauseDownloadUseCase = pauseDownloadUseCase,
        cancelDownloadUseCase = cancelDownloadUseCase,
        retryDownloadUseCase = retryDownloadUseCase,
        removeDownloadUseCase = removeDownloadUseCase,
        downloadedMediaDataSource = downloadedMediaDataSource,
        playSongUseCase = playSongUseCase,
        appContext = context,
        streamCacheManager = streamCacheManager,
        marker = Unit
    )

    // Backward-compatible constructor for existing unit tests
    constructor(
        observeDownloadsUseCase: ObserveDownloadsUseCase,
        pauseDownloadUseCase: PauseDownloadUseCase,
        cancelDownloadUseCase: CancelDownloadUseCase,
        retryDownloadUseCase: RetryDownloadUseCase,
        removeDownloadUseCase: RemoveDownloadUseCase,
        downloadedMediaDataSource: DownloadedMediaDataSource,
        playSongUseCase: PlaySongUseCase
    ) : this(
        observeDownloadsUseCase = observeDownloadsUseCase,
        pauseDownloadUseCase = pauseDownloadUseCase,
        cancelDownloadUseCase = cancelDownloadUseCase,
        retryDownloadUseCase = retryDownloadUseCase,
        removeDownloadUseCase = removeDownloadUseCase,
        downloadedMediaDataSource = downloadedMediaDataSource,
        playSongUseCase = playSongUseCase,
        appContext = null,
        streamCacheManager = null,
        marker = Unit
    )

    private val _uiState = MutableStateFlow(DownloadUiState())
    val uiState: StateFlow<DownloadUiState> = _uiState.asStateFlow()
    private var observeJob: kotlinx.coroutines.Job? = null

    init {
        observeDownloads()
        refreshStorageTotals()
    }

    fun selectFilter(filter: DownloadsFilter) {
        _uiState.update { it.copy(selectedFilter = filter) }
    }

    fun refresh() {
        if (_uiState.value.isRefreshing) return
        _uiState.update { it.copy(isRefreshing = true, errorMessage = null) }
        observeDownloads()
        refreshStorageTotals()
    }

    private fun refreshStorageTotals() {
        val ctx = appContext ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val downloadsDir = File(ctx.filesDir, "downloads")
            val dlBytes = PlaybackStreamCacheManager.directorySizeBytes(downloadsDir)
            val cacheBytes = streamCacheManager?.getStreamCacheBytes()
                ?: PlaybackStreamCacheManager.directorySizeBytes(
                    File(ctx.cacheDir, PlaybackStreamCacheManager.CACHE_DIR_NAME)
                )
            _uiState.update {
                it.copy(
                    totalDownloadedBytes = dlBytes,
                    streamCacheBytes = cacheBytes
                )
            }
        }
    }

    private fun observeDownloads() {
        observeJob?.cancel()
        observeJob = viewModelScope.launch {
            observeDownloadsUseCase()
                .catch { e ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isRefreshing = false,
                            errorMessage = UserFriendlyErrorFormatter.format(
                                e,
                                "Unable to load downloads right now."
                            )
                        )
                    }
                }
                // Bucket active byte ticks to 64 KB so UI shows accurate sizes
                // without recomposing on every buffer read.
                .map { list -> list.map { it.coalescedForUi() } }
                .distinctUntilChanged()
                .collect { list ->
                    val completedSum = list
                        .filter { it.status == DownloadStatus.COMPLETED }
                        .sumOf { it.downloadedBytes.coerceAtLeast(0L) }
                    _uiState.update { prev ->
                        prev.copy(
                            isLoading = false,
                            isRefreshing = false,
                            downloads = list,
                            totalDownloadedBytes = if (appContext == null) completedSum else maxOf(prev.totalDownloadedBytes, completedSum),
                            downloadedCount = list.count { it.status == DownloadStatus.COMPLETED },
                            activeCount = list.count {
                                it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.PAUSED
                            },
                            queuedCount = list.count { it.status == DownloadStatus.QUEUED },
                            failedCount = list.count {
                                it.status == DownloadStatus.FAILED || it.status == DownloadStatus.CANCELLED
                            },
                            errorMessage = null
                        )
                    }
                    refreshStorageTotals()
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
            try {
                removeDownloadUseCase(id)
                refreshStorageTotals()
            } catch (_: Exception) {}
        }
    }

    /**
     * Plays a completed downloaded song through the existing playback architecture.
     *
     * Resolves the download record to a [com.arclune.domain.model.Song] via
     * [DownloadedMediaDataSource], then delegates to [PlaySongUseCase].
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
 * Coalesces per-byte active download progress ticks to 64 KB buckets while
 * preserving real completed, paused, and failed sizes for trustworthy storage UI.
 */
internal fun Download.coalescedForUi(): Download {
    val sanitizedError = errorMessage?.let {
        UserFriendlyErrorFormatter.sanitizeRawMessage(it, "Download interrupted. Tap Retry.")
    }
    return if (status == DownloadStatus.DOWNLOADING) {
        val bucketBytes = (downloadedBytes / 65_536L) * 65_536L
        copy(downloadedBytes = bucketBytes, updatedAt = 0L, errorMessage = sanitizedError)
    } else {
        copy(updatedAt = 0L, errorMessage = sanitizedError)
    }
}

/**
 * Legacy helper retained for compatibility tests verifying volatile tick suppression.
 */
internal fun Download.withoutVolatileProgress(): Download =
    copy(downloadedBytes = 0L, totalBytes = null, updatedAt = 0L)

package com.arclune.ui.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arclune.BuildConfig
import com.arclune.data.db.SearchHistoryDao
import com.arclune.domain.repository.BookmarksRepository
import com.arclune.domain.repository.DownloadRepository
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.repository.SettingsRepository
import com.arclune.domain.visualizer.VisualizerMode
import com.arclune.ui.theme.ArcluneThemeVariant
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

data class SettingsUiState(
    val themeVariant: ArcluneThemeVariant = ArcluneThemeVariant.CRIMSON,
    val isDarkTheme: Boolean = true,
    val isVisualizerEnabled: Boolean = true,
    val visualizerMode: VisualizerMode = VisualizerMode.SPECTRUM_BARS,
    val visualizerSensitivity: Float = 1.0f,
    val autoQueueSimilarEnabled: Boolean = true,
    val reducedMotionEnabled: Boolean = false,
    val appVersion: String = BuildConfig.VERSION_NAME,
    val buildNumber: String = BuildConfig.VERSION_CODE.toString(),
    val applicationId: String = BuildConfig.APPLICATION_ID,
    val databaseSchemaVersion: Int = 14,
    val developer: String = "0.omni_man.0",
    val designer: String = "Saaaaad",
    val downloadPath: String = "Internal storage/${BuildConfig.APPLICATION_ID}/files/downloads",
    val streamCacheBytes: Long = 0L,
    val downloadedBytes: Long = 0L,
    val libraryTrackCount: Int = 0,
    val playlistCount: Int = 0,
    val bookmarkCount: Int = 0,
    val downloadCount: Int = 0,
    val statusMessage: String? = null
)

@HiltViewModel
class SettingsViewModel internal constructor(
    private val settingsRepository: SettingsRepository,
    private val appContext: Context?,
    private val musicRepository: MusicRepository?,
    private val downloadRepository: DownloadRepository?,
    private val bookmarksRepository: BookmarksRepository?,
    private val searchHistoryDao: SearchHistoryDao?,
    private val streamCacheManager: com.arclune.playback.cache.PlaybackStreamCacheManager?,
    @Suppress("UNUSED_PARAMETER") marker: Unit
) : ViewModel() {

    @Inject
    constructor(
        settingsRepository: SettingsRepository,
        @ApplicationContext context: Context,
        musicRepository: MusicRepository,
        downloadRepository: DownloadRepository,
        bookmarksRepository: BookmarksRepository,
        searchHistoryDao: SearchHistoryDao,
        streamCacheManager: com.arclune.playback.cache.PlaybackStreamCacheManager
    ) : this(
        settingsRepository = settingsRepository,
        appContext = context,
        musicRepository = musicRepository,
        downloadRepository = downloadRepository,
        bookmarksRepository = bookmarksRepository,
        searchHistoryDao = searchHistoryDao,
        streamCacheManager = streamCacheManager,
        marker = Unit
    )

    // Backward-compatible constructor for existing unit tests
    constructor(
        settingsRepository: SettingsRepository
    ) : this(
        settingsRepository = settingsRepository,
        appContext = null,
        musicRepository = null,
        downloadRepository = null,
        bookmarksRepository = null,
        searchHistoryDao = null,
        streamCacheManager = null,
        marker = Unit
    )

    private val _uiState = MutableStateFlow(
        SettingsUiState(
            downloadPath = resolveDownloadPathLabel(appContext)
        )
    )
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            settingsRepository.themeMode.collect { mode ->
                _uiState.update { it.copy(themeVariant = ArcluneThemeVariant.fromPersisted(mode)) }
            }
        }
        viewModelScope.launch {
            settingsRepository.isVisualizerEnabled.collect { enabled ->
                _uiState.update { it.copy(isVisualizerEnabled = enabled) }
            }
        }
        viewModelScope.launch {
            settingsRepository.visualizerModeIndex.collect { index ->
                _uiState.update { it.copy(visualizerMode = VisualizerMode.fromIndex(index)) }
            }
        }
        viewModelScope.launch {
            settingsRepository.visualizerSensitivity.collect { sensitivity ->
                _uiState.update { it.copy(visualizerSensitivity = sensitivity) }
            }
        }
        viewModelScope.launch {
            settingsRepository.isDarkTheme.collect { isDark ->
                _uiState.update { it.copy(isDarkTheme = isDark) }
            }
        }
        viewModelScope.launch {
            settingsRepository.autoQueueSimilarEnabled.collect { enabled ->
                _uiState.update { it.copy(autoQueueSimilarEnabled = enabled) }
            }
        }
        viewModelScope.launch {
            settingsRepository.reducedMotionEnabled.collect { enabled ->
                _uiState.update { it.copy(reducedMotionEnabled = enabled) }
            }
        }
        observeCountsAndStorage()
    }

    private fun observeCountsAndStorage() {
        musicRepository?.let { repo ->
            viewModelScope.launch {
                repo.getSongs().catch { }.collect { songs ->
                    _uiState.update { it.copy(libraryTrackCount = songs.size) }
                }
            }
            viewModelScope.launch {
                repo.getPlaylists().catch { }.collect { playlists ->
                    _uiState.update { it.copy(playlistCount = playlists.size) }
                }
            }
        }
        bookmarksRepository?.let { repo ->
            viewModelScope.launch {
                repo.observeCounts().catch { }.collect { counts ->
                    _uiState.update { it.copy(bookmarkCount = counts.all) }
                }
            }
        }
        downloadRepository?.let { repo ->
            viewModelScope.launch {
                repo.observeDownloads().catch { }.collect { downloads ->
                    _uiState.update { it.copy(downloadCount = downloads.size) }
                    refreshStorageMetrics()
                }
            }
        }
        refreshStorageMetrics()
    }

    fun refreshStorageMetrics() {
        val ctx = appContext ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val cacheBytes = streamCacheManager?.getStreamCacheBytes()
                ?: directorySizeBytes(File(ctx.cacheDir, "playback_stream_cache"))
            // Actual offline downloads live in internal storage (filesDir/downloads),
            // matching DownloadRepositoryImpl and DownloadWorker.
            val downloadsDir = File(ctx.filesDir, "downloads")
            val dlBytes = directorySizeBytes(downloadsDir)
            _uiState.update {
                it.copy(
                    streamCacheBytes = cacheBytes,
                    downloadedBytes = dlBytes,
                    downloadPath = resolveDownloadPathLabel(ctx)
                )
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

    fun setAutoQueueSimilarEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setAutoQueueSimilarEnabled(enabled)
        }
    }

    fun setReducedMotionEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setReducedMotionEnabled(enabled)
        }
    }

    fun clearPlaybackStreamCache() {
        val ctx = appContext ?: return
        viewModelScope.launch {
            val clearedBytes = streamCacheManager?.clearStreamCache()
                ?: withContext(Dispatchers.IO) {
                    val dir = File(ctx.cacheDir, "playback_stream_cache")
                    val before = directorySizeBytes(dir)
                    runCatching { dir.listFiles()?.forEach { it.deleteRecursively() } }
                    before
                }
            refreshStorageMetrics()
            _uiState.update {
                it.copy(
                    statusMessage = if (clearedBytes > 0L) {
                        "Cleared ${formatStorageBytes(clearedBytes)} of playback cache."
                    } else {
                        "Playback cache is already empty."
                    }
                )
            }
        }
    }

    fun clearSearchHistory() {
        val dao = searchHistoryDao ?: return
        viewModelScope.launch {
            runCatching { dao.clearAll() }
                .onSuccess {
                    _uiState.update { it.copy(statusMessage = "Search history cleared.") }
                }
                .onFailure {
                    _uiState.update { it.copy(statusMessage = "Couldn't clear search history.") }
                }
        }
    }

    fun clearListeningHistory() {
        val repo = musicRepository ?: return
        viewModelScope.launch {
            runCatching { repo.clearHistory() }
                .onSuccess {
                    _uiState.update { it.copy(statusMessage = "Listening history cleared.") }
                }
                .onFailure {
                    _uiState.update { it.copy(statusMessage = "Couldn't clear listening history.") }
                }
        }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    companion object {
        internal fun resolveDownloadPathLabel(context: Context?): String {
            val dir = context?.filesDir?.let { File(it, "downloads") }
            return dir?.absolutePath ?: "Internal storage/${BuildConfig.APPLICATION_ID}/files/downloads"
        }

        internal fun directorySizeBytes(dir: File): Long {
            if (!dir.exists()) return 0L
            return runCatching {
                dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
            }.getOrDefault(0L)
        }

        internal fun formatStorageBytes(bytes: Long): String = when {
            bytes <= 0L -> "0 B"
            bytes < 1024L -> "$bytes B"
            bytes < 1024L * 1024L -> String.format(java.util.Locale.US, "%.1f KB", bytes / 1024.0)
            bytes < 1024L * 1024L * 1024L -> String.format(java.util.Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
            else -> String.format(java.util.Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
        }
    }
}

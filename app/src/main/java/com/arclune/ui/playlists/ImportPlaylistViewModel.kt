package com.arclune.ui.playlists

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arclune.data.importer.PlaylistImportService
import com.arclune.domain.importer.ImportMatchStatus
import com.arclune.domain.importer.ImportedTrackMatch
import com.arclune.domain.importer.PlaylistImportParseResult
import com.arclune.domain.importer.PlaylistImportResult
import com.arclune.domain.importer.PlaylistImportReview
import com.arclune.domain.model.Song
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class ImportInputMode(val label: String) {
    URL("Playlist URL"),
    TRACKLIST("Paste Tracklist")
}

data class ImportPlaylistUiState(
    val inputMode: ImportInputMode = ImportInputMode.URL,
    val rawInput: String = "",
    val playlistTitleOverride: String = "",
    val isParsing: Boolean = false,
    val isMatching: Boolean = false,
    val isCommitting: Boolean = false,
    val matchedCount: Int = 0,
    val totalToMatch: Int = 0,
    val errorMessage: String? = null,
    val review: PlaylistImportReview? = null,
    val result: PlaylistImportResult? = null
)

@HiltViewModel
class ImportPlaylistViewModel @Inject constructor(
    private val importService: PlaylistImportService
) : ViewModel() {

    private val _uiState = MutableStateFlow(ImportPlaylistUiState())
    val uiState: StateFlow<ImportPlaylistUiState> = _uiState.asStateFlow()

    private var activeJob: Job? = null

    fun selectMode(mode: ImportInputMode) {
        _uiState.update { it.copy(inputMode = mode, errorMessage = null) }
    }

    fun updateInput(text: String) {
        _uiState.update { it.copy(rawInput = text, errorMessage = null) }
    }

    fun updateTitleOverride(title: String) {
        _uiState.update { it.copy(playlistTitleOverride = title) }
    }

    fun startImportPreview() {
        val state = _uiState.value
        val trimmed = state.rawInput.trim()
        if (trimmed.isBlank()) {
            _uiState.update {
                it.copy(
                    errorMessage = if (state.inputMode == ImportInputMode.URL) {
                        "Paste a public Spotify or Apple Music playlist URL."
                    } else {
                        "Paste one track per line (e.g. \"Artist - Title\")."
                    }
                )
            }
            return
        }

        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isParsing = true,
                    isMatching = false,
                    errorMessage = null,
                    review = null,
                    result = null,
                    matchedCount = 0,
                    totalToMatch = 0
                )
            }

            try {
                when (val parsed = importService.parseInput(trimmed, state.playlistTitleOverride)) {
                    is PlaylistImportParseResult.Success -> {
                        val draft = parsed.draft
                        _uiState.update {
                            it.copy(
                                isParsing = false,
                                isMatching = draft.tracks.isNotEmpty(),
                                playlistTitleOverride = state.playlistTitleOverride.ifBlank { draft.title },
                                totalToMatch = draft.tracks.size
                            )
                        }
                        if (draft.tracks.isEmpty()) {
                            _uiState.update {
                                it.copy(
                                    isMatching = false,
                                    review = PlaylistImportReview(draft = draft, matches = emptyList())
                                )
                            }
                            return@launch
                        }
                        val review = importService.parseAndMatch(draft) { done, total ->
                            _uiState.update {
                                it.copy(matchedCount = done, totalToMatch = total)
                            }
                        }
                        _uiState.update {
                            it.copy(
                                isMatching = false,
                                review = review
                            )
                        }
                    }
                    is PlaylistImportParseResult.InvalidInput -> {
                        _uiState.update { it.copy(isParsing = false, errorMessage = parsed.message) }
                    }
                    is PlaylistImportParseResult.UnsupportedOrRestricted -> {
                        _uiState.update { it.copy(isParsing = false, errorMessage = parsed.message) }
                    }
                    is PlaylistImportParseResult.NetworkError -> {
                        _uiState.update { it.copy(isParsing = false, errorMessage = parsed.message) }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        isParsing = false,
                        isMatching = false,
                        errorMessage = "Something went wrong while preparing the import. Please try again."
                    )
                }
            }
        }
    }

    fun toggleTrackIncluded(index: Int) {
        _uiState.update { state ->
            val review = state.review ?: return@update state
            val match = review.matches.getOrNull(index) ?: return@update state
            if (match.matchedSong == null) return@update state
            val updated = review.matches.toMutableList().apply {
                this[index] = match.copy(includeInImport = !match.includeInImport)
            }
            state.copy(review = review.copy(matches = updated))
        }
    }

    fun chooseCandidate(index: Int, song: Song) {
        _uiState.update { state ->
            val review = state.review ?: return@update state
            val match = review.matches.getOrNull(index) ?: return@update state
            val updatedStatus = when {
                song.isPreviewOnly -> ImportMatchStatus.PREVIEW_ONLY
                song.source == com.arclune.domain.model.SongSource.DEVICE || song.isDownloaded ->
                    ImportMatchStatus.MATCHED_LOCAL
                else -> ImportMatchStatus.MATCHED_FULL
            }
            val updated = review.matches.toMutableList().apply {
                this[index] = match.copy(
                    status = updatedStatus,
                    matchedSong = song,
                    includeInImport = true,
                    note = null
                )
            }
            state.copy(review = review.copy(matches = updated))
        }
    }

    fun commitImport() {
        val state = _uiState.value
        val review = state.review ?: return
        val selectedCount = review.summary.selectedToImport
        if (selectedCount <= 0) {
            _uiState.update { it.copy(errorMessage = "Select at least one matched track to import.") }
            return
        }
        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            _uiState.update { it.copy(isCommitting = true, errorMessage = null) }
            try {
                val finalTitle = state.playlistTitleOverride.trim().ifBlank { review.draft.title }
                val res = importService.commitImport(finalTitle, review.matches)
                _uiState.update { it.copy(isCommitting = false, result = res) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        isCommitting = false,
                        errorMessage = "Failed to save imported playlist. Please try again."
                    )
                }
            }
        }
    }

    fun reset() {
        activeJob?.cancel()
        _uiState.value = ImportPlaylistUiState()
    }
}

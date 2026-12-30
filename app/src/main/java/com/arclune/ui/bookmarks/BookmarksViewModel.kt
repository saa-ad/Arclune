package com.arclune.ui.bookmarks

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arclune.domain.model.BookmarkCounts
import com.arclune.domain.model.BookmarkFilter
import com.arclune.domain.model.BookmarkItem
import com.arclune.domain.model.BookmarkKeyResolver
import com.arclune.domain.model.BookmarkSort
import com.arclune.domain.model.BookmarkType
import com.arclune.domain.model.Song
import com.arclune.domain.repository.BookmarksRepository
import com.arclune.domain.usecase.PlaySongUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class BookmarksUiState(
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val allItems: List<BookmarkItem> = emptyList(),
    val visibleItems: List<BookmarkItem> = emptyList(),
    val counts: BookmarkCounts = BookmarkCounts(),
    val selectedFilter: BookmarkFilter = BookmarkFilter.ALL,
    val selectedSort: BookmarkSort = BookmarkSort.RECENTLY_BOOKMARKED,
    val collageArtworks: List<Uri> = emptyList(),
    val heroArtworkUri: Uri? = null,
    val error: String? = null
)

@HiltViewModel
class BookmarksViewModel @Inject constructor(
    private val bookmarksRepository: BookmarksRepository,
    private val playSongUseCase: PlaySongUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(BookmarksUiState())
    val uiState: StateFlow<BookmarksUiState> = _uiState.asStateFlow()
    private var observeJob: kotlinx.coroutines.Job? = null

    init {
        observeBookmarks()
    }

    private fun observeBookmarks() {
        observeJob?.cancel()
        observeJob = viewModelScope.launch {
            bookmarksRepository.observeBookmarks()
                .catch {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isRefreshing = false,
                            error = "Unable to load bookmarks right now. Pull to retry."
                        )
                    }
                }
                .collect { items ->
                    val unique = items.distinctBy { it.bookmarkKey }
                    val counts = BookmarkKeyResolver.computeCounts(unique)
                    val artworks = unique
                        .mapNotNull { it.artworkUrl?.takeIf(String::isNotBlank) }
                        .distinct()
                        .take(4)
                        .mapNotNull { raw ->
                            try {
                                Uri.parse(raw)
                            } catch (_: Throwable) {
                                null
                            }
                        }
                    _uiState.update { current ->
                        current.copy(
                            isLoading = false,
                            isRefreshing = false,
                            allItems = unique,
                            visibleItems = BookmarkKeyResolver.applyFilterAndSort(
                                items = unique,
                                filter = current.selectedFilter,
                                sort = current.selectedSort
                            ),
                            counts = counts,
                            collageArtworks = artworks,
                            heroArtworkUri = artworks.firstOrNull(),
                            error = null
                        )
                    }
                }
        }
    }

    fun selectFilter(filter: BookmarkFilter) {
        _uiState.update { current ->
            current.copy(
                selectedFilter = filter,
                visibleItems = BookmarkKeyResolver.applyFilterAndSort(
                    items = current.allItems,
                    filter = filter,
                    sort = current.selectedSort
                )
            )
        }
    }

    fun selectSort(sort: BookmarkSort) {
        _uiState.update { current ->
            current.copy(
                selectedSort = sort,
                visibleItems = BookmarkKeyResolver.applyFilterAndSort(
                    items = current.allItems,
                    filter = current.selectedFilter,
                    sort = sort
                )
            )
        }
    }

    fun refresh() {
        if (_uiState.value.isRefreshing) return
        _uiState.update { it.copy(isRefreshing = true, error = null) }
        observeBookmarks()
    }

    fun removeBookmark(item: BookmarkItem) {
        viewModelScope.launch {
            try {
                bookmarksRepository.removeBookmark(item.bookmarkKey)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {}
        }
    }

    fun playSongBookmark(item: BookmarkItem) {
        val song = item.hydratedSong ?: return
        val songQueue: List<Song> = _uiState.value.visibleItems
            .filter { it.type == BookmarkType.SONG }
            .mapNotNull { it.hydratedSong }
            .ifEmpty { listOf(song) }
        viewModelScope.launch {
            try {
                playSongUseCase(song, songQueue)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {}
        }
    }

    fun playAllSongs() {
        val songs = _uiState.value.allItems
            .filter { it.type == BookmarkType.SONG }
            .mapNotNull { it.hydratedSong }
        val first = songs.firstOrNull() ?: return
        viewModelScope.launch {
            try {
                playSongUseCase(first, songs)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {}
        }
    }
}

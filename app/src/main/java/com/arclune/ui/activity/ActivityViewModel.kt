package com.arclune.ui.activity

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arclune.domain.model.ActivityPeriod
import com.arclune.domain.model.ListeningInsights
import com.arclune.domain.model.Song
import com.arclune.domain.model.TopAlbumItem
import com.arclune.domain.model.TopArtistItem
import com.arclune.domain.repository.ActivityStatsRepository
import com.arclune.domain.repository.CatalogRepository
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.ui.library.CatalogCollectionRoute
import com.arclune.ui.library.CollectionDetailSupport
import com.arclune.ui.library.CollectionNavigationOutcome
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ActivityUiState(
    val selectedPeriod: ActivityPeriod = ActivityPeriod.THIS_WEEK,
    val insights: ListeningInsights = ListeningInsights(),
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ActivityViewModel private constructor(
    private val activityStatsRepository: ActivityStatsRepository,
    private val playSongUseCase: PlaySongUseCase,
    musicRepository: MusicRepository?,
    private val catalogRepository: CatalogRepository?,
    @Suppress("UNUSED_PARAMETER") marker: Unit
) : ViewModel() {

    @Inject
    constructor(
        activityStatsRepository: ActivityStatsRepository,
        playSongUseCase: PlaySongUseCase,
        musicRepository: MusicRepository,
        catalogRepository: CatalogRepository
    ) : this(
        activityStatsRepository = activityStatsRepository,
        playSongUseCase = playSongUseCase,
        musicRepository = musicRepository,
        catalogRepository = catalogRepository,
        marker = Unit
    )

    constructor(
        activityStatsRepository: ActivityStatsRepository,
        playSongUseCase: PlaySongUseCase
    ) : this(
        activityStatsRepository = activityStatsRepository,
        playSongUseCase = playSongUseCase,
        musicRepository = null,
        catalogRepository = null,
        marker = Unit
    )

    private val _selectedPeriod = MutableStateFlow(ActivityPeriod.THIS_WEEK)
    val selectedPeriod: StateFlow<ActivityPeriod> = _selectedPeriod.asStateFlow()

    private val _refreshTick = MutableStateFlow(0L)
    private val _isRefreshing = MutableStateFlow(false)

    private val librarySongs: StateFlow<List<Song>> =
        (musicRepository?.getSongs() ?: flowOf(emptyList()))
            .catch { emit(emptyList()) }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.Eagerly,
                initialValue = emptyList()
            )

    val uiState: StateFlow<ActivityUiState> = combine(
        _selectedPeriod,
        _refreshTick
    ) { period, _ -> period }
        .flatMapLatest { period ->
            activityStatsRepository.observeInsights(period)
                .onEach { _isRefreshing.value = false }
                .catch {
                    _isRefreshing.value = false
                    emit(ListeningInsights())
                }
                .combine(_isRefreshing) { insights, refreshing ->
                    ActivityUiState(
                        selectedPeriod = period,
                        insights = insights,
                        isLoading = false,
                        isRefreshing = refreshing
                    )
                }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = ActivityUiState()
        )

    fun setPeriod(period: ActivityPeriod) {
        _selectedPeriod.value = period
    }

    fun refresh() {
        _isRefreshing.value = true
        _refreshTick.value += 1L
    }

    fun playSong(song: Song, queue: List<Song> = emptyList()) {
        val effectiveQueue = if (queue.isNotEmpty()) {
            queue
        } else {
            uiState.value.insights.topSongs.map { it.song }.ifEmpty { listOf(song) }
        }
        viewModelScope.launch {
            playSongUseCase(song, effectiveQueue)
        }
    }

    fun resolveArtistDetailId(topArtist: TopArtistItem): String? {
        val outcome = CollectionDetailSupport.resolveArtistDestinationForName(
            artistName = topArtist.artistName,
            librarySongs = librarySongs.value,
            isArtistProviderSupported = { providerId ->
                catalogRepository?.supportsArtistDetail(providerId)
                    ?: CatalogCollectionRoute.isKnownArtistDetailSupported(providerId)
            }
        )
        return (outcome as? CollectionNavigationOutcome.ArtistDetail)?.routeId
    }

    fun resolveAlbumDetailId(topAlbum: TopAlbumItem): String? {
        val matchingSong = librarySongs.value.firstOrNull { song ->
            song.album.equals(topAlbum.albumName, ignoreCase = true) &&
                (topAlbum.artistName.isBlank() || song.artist.equals(topAlbum.artistName, ignoreCase = true))
        } ?: return null
        return CollectionDetailSupport.resolvePlayerCollectionTargets(
            song = matchingSong,
            librarySongs = librarySongs.value,
            isAlbumProviderSupported = { providerId ->
                catalogRepository?.supportsAlbumDetail(providerId)
                    ?: CatalogCollectionRoute.isKnownAlbumDetailSupported(providerId)
            }
        ).albumId
    }
}

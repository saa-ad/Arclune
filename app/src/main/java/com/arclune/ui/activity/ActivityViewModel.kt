package com.arclune.ui.activity

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arclune.domain.model.ActivityPeriod
import com.arclune.domain.model.ListeningInsights
import com.arclune.domain.model.Song
import com.arclune.domain.repository.ActivityStatsRepository
import com.arclune.domain.usecase.PlaySongUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ActivityUiState(
    val selectedPeriod: ActivityPeriod = ActivityPeriod.THIS_WEEK,
    val insights: ListeningInsights = ListeningInsights(),
    val isLoading: Boolean = false
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ActivityViewModel @Inject constructor(
    private val activityStatsRepository: ActivityStatsRepository,
    private val playSongUseCase: PlaySongUseCase
) : ViewModel() {

    private val _selectedPeriod = MutableStateFlow(ActivityPeriod.THIS_WEEK)
    val selectedPeriod: StateFlow<ActivityPeriod> = _selectedPeriod.asStateFlow()

    val uiState: StateFlow<ActivityUiState> = _selectedPeriod
        .flatMapLatest { period ->
            activityStatsRepository.observeInsights(period)
                .combine(MutableStateFlow(period)) { insights, currentPeriod ->
                    ActivityUiState(
                        selectedPeriod = currentPeriod,
                        insights = insights,
                        isLoading = false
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

    fun playSong(song: Song) {
        val allSongs = uiState.value.insights.topSongs.map { it.song }
        viewModelScope.launch {
            playSongUseCase(song, if (allSongs.isNotEmpty()) allSongs else listOf(song))
        }
    }
}

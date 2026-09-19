package com.arclune.ui.home

import com.arclune.domain.model.Song

data class HomeUiState(
    val isLoading: Boolean = false,
    val greeting: String = "ARCLUNE",
    val recentlyPlayed: List<Song> = emptyList(),
    val favorites: List<Song> = emptyList()
)

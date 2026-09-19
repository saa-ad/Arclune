package com.arclune.ui.player

import androidx.lifecycle.ViewModel
import com.arclune.playback.PlaybackController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class MainPlayerViewModel @Inject constructor(
    val playbackController: PlaybackController
) : ViewModel()

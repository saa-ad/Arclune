package com.arclune.ui.player

import androidx.lifecycle.ViewModel
import com.arclune.playback.PlaybackController
import com.arclune.playback.queue.QueueManager
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class MainPlayerViewModel @Inject constructor(
    val playbackController: PlaybackController,
    private val queueManager: QueueManager
) : ViewModel() {

    fun getQueuePositionInfo(): String? {
        val current = playbackController.playbackState.value.currentSong ?: return null
        val total = queueManager.size
        if (total <= 0) return null
        val index = queueManager.findSongIndexById(current.id.value)
        return if (index >= 0) "TRACK ${index + 1} OF $total" else null
    }
}

package com.arclune.ui.player

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Event hub for triggering player sheet expansion from system notifications,
 * home-screen widgets, and external intents.
 */
object PlayerExpansionHub {
    const val ACTION_EXPAND_PLAYER = "com.arclune.ACTION_EXPAND_PLAYER"

    private val _expandEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val expandEvents = _expandEvents.asSharedFlow()

    fun requestExpand() {
        _expandEvents.tryEmit(Unit)
    }
}

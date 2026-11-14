package com.arclune.ui.navigation

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity

/**
 * Shell-level horizontal swipe detector for Home ↔ Discover ↔ Library.
 *
 * Observational only: it NEVER consumes pointer events, so vertical
 * LazyColumn scrolling, horizontal LazyRow carousels, sliders, switches,
 * buttons, and artwork gestures keep everything they claim. Only movement
 * left unconsumed by children is accumulated; gestures claimed by a child
 * (e.g. a horizontal carousel drag) contribute ~zero and can never trigger
 * navigation. Dialogs/sheets render in separate windows and never reach
 * this detector at all.
 *
 * A navigation callback fires once per completed gesture (finger lift) when
 * [PrimarySwipePolicy.classify] yields a direction. Set [enabled] only for
 * the three primary routes — Player, Search, Settings, and all other
 * destinations must never install the detector.
 */
@Composable
fun PrimarySwipeContainer(
    enabled: Boolean,
    onSwipe: (PrimarySwipeDirection) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val density = LocalDensity.current
    // Latest callback without restarting in-flight gesture tracking on
    // every recomposition (e.g. MiniPlayer appearing mid-swipe).
    val latestOnSwipe by rememberUpdatedState(onSwipe)
    Box(
        modifier = modifier.pointerInput(enabled) {
            if (!enabled) return@pointerInput
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val pointerId = down.id
                var dxPx = 0f
                var dyPx = 0f
                var gestureDone = false
                while (!gestureDone) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == pointerId }
                    if (change == null) {
                        gestureDone = true
                    } else {
                        // Unconsumed movement only: any child that claimed the
                        // drag (vertical scroll, horizontal carousel, slider,
                        // switch) marks the change consumed, and it is skipped
                        // here — children win every conflict. This detector
                        // itself never consumes, so it can never steal.
                        // (isConsumed is the non-deprecated 1.7 consumption
                        // check; the down press contributes ~zero delta, so
                        // move events reflect position claims in practice.)
                        if (!change.isConsumed) {
                            val delta = change.positionChange()
                            dxPx += delta.x
                            dyPx += delta.y
                        }
                        if (!change.pressed || event.changes.all { !it.pressed }) {
                            gestureDone = true
                        }
                    }
                }
                with(density) {
                    PrimarySwipePolicy.classify(
                        totalDxDp = dxPx.toDp().value,
                        totalDyDp = dyPx.toDp().value
                    )?.let { direction -> latestOnSwipe(direction) }
                }
            }
        },
        content = content
    )
}

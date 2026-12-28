package com.arclune.ui.player.roulette

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import com.arclune.domain.model.Song
import com.arclune.ui.components.ARTWORK_CAROUSEL_SIZE_PX
import com.arclune.ui.components.ArcluneArtwork
import com.arclune.ui.navigation.playerSharedArtwork
import com.arclune.ui.player.components.TransitionDirection
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.theme.ArcluneThemeVariant
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Computes the starting relative slide fraction when the active song changes externally
 * (Next/Previous buttons, Queue sheet, Expanded Roulette, or automatic track advance).
 *
 * Positive values slide the incoming cover in from the right; negative values slide in from the left.
 */
internal fun computeRouletteTransitionStartFraction(
    previousSongId: String?,
    newWindow: QueueWindow,
    direction: TransitionDirection
): Float {
    val newId = newWindow.current?.id?.value
    if (previousSongId == null || newId == null || previousSongId == newId) return 0f
    return when (direction) {
        TransitionDirection.FORWARD -> 1.0f
        TransitionDirection.BACKWARD -> -1.0f
        TransitionDirection.NONE -> when (previousSongId) {
            newWindow.previous?.id?.value -> 1.0f
            newWindow.next?.id?.value -> -1.0f
            else -> 0.75f
        }
    }
}

internal data class RouletteHandoffOffsets(
    val effectiveExternalSlide: Float,
    val effectiveHoldOffset: Float,
    val exitingSign: Float
)

/**
 * Resolves synchronous Frame-0 offsets for Coverflow transitions so:
 * 1. Swipe/commit arrivals swap silently (`0f` hold) on the very first composition of the new song
 *    instead of flashing `N+2` (`next`) into center for 1+ frames before `LaunchedEffect` runs.
 * 2. External skips begin at `startFraction` (`±1f`) on Frame 0 rather than snapping `current`
 *    at `0f` before jumping out and sliding in.
 * 3. Rapid consecutive skips in the same direction preserve partial residual progress cleanly.
 */
internal fun resolveRouletteHandoffOffsets(
    settledSongId: String?,
    currentSongId: String?,
    newWindow: QueueWindow,
    direction: TransitionDirection,
    pendingSwipeTargetId: String?,
    swipeHoldOffset: Float,
    currentExternalSlide: Float,
    storedExitingSign: Float,
    isReducedMotion: Boolean
): RouletteHandoffOffsets {
    val isTrackHandoffPending = currentSongId != null && settledSongId != null && currentSongId != settledSongId
    val isSwipeHandoffMatch = pendingSwipeTargetId != null && pendingSwipeTargetId == currentSongId
    val effectiveHoldOffset = if (isSwipeHandoffMatch) 0f else swipeHoldOffset

    if (!isTrackHandoffPending || isSwipeHandoffMatch || isReducedMotion) {
        return RouletteHandoffOffsets(
            effectiveExternalSlide = if (isTrackHandoffPending) 0f else currentExternalSlide,
            effectiveHoldOffset = effectiveHoldOffset,
            exitingSign = storedExitingSign
        )
    }

    val baseStart = computeRouletteTransitionStartFraction(
        previousSongId = settledSongId,
        newWindow = newWindow,
        direction = direction
    )
    val startFraction = when {
        baseStart > 0f && currentExternalSlide > 0.01f -> (baseStart + currentExternalSlide).coerceAtMost(1.5f)
        baseStart < 0f && currentExternalSlide < -0.01f -> (baseStart + currentExternalSlide).coerceAtLeast(-1.5f)
        else -> baseStart
    }
    return RouletteHandoffOffsets(
        effectiveExternalSlide = startFraction,
        effectiveHoldOffset = effectiveHoldOffset,
        exitingSign = if (startFraction >= 0f) 1f else -1f
    )
}

private data class RouletteSlot(
    val key: String,
    val song: Song,
    val position: Float,
    val isCurrent: Boolean
)

/**
 * 3D Curved Artwork Roulette (Coverflow-inspired spatial carousel).
 *
 * Requirements:
 * - Visible cards rendered with depth, rotation, and smooth perspective.
 * - Active center cover is dominant, sharp, and visually prioritized.
 * - Smooth, fluid 3D Coverflow transition both on manual swipes and on external track changes
 *   (playback buttons, queue selection, or automatic track advance), without double-snap flashes.
 * - Decoupled browsing: swipe gestures and taps update local selection without touching audio playback
 *   until settled; animation never delays or alters authoritative playback/queue state.
 * - Fast, preloaded 512px artwork caching for stutter-free gestures.
 * - Long pressing the center cover triggers the expanded full-queue carousel.
 * - Respects system reduced motion preference.
 */
@Composable
fun ArtworkRoulette3D(
    queueWindow: QueueWindow,
    rouletteState: RouletteState,
    isPlaying: Boolean,
    queueSize: Int = Int.MAX_VALUE,
    transitionDirection: TransitionDirection = TransitionDirection.NONE,
    onCommitSelection: (Int) -> Unit = {},
    onSkipNext: () -> Unit = {},
    onSkipPrevious: () -> Unit = {},
    onLongPress: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val coroutineScope = rememberCoroutineScope()
    val isReducedMotion = ArcluneTheme.isReducedMotion
    val isSketch = ArcluneTheme.config.variant == ArcluneThemeVariant.SKETCH
    val heroShape = RoundedCornerShape(20.dp)

    // Breathing scale response when playing vs paused
    val breathingScale by animateFloatAsState(
        targetValue = if (isPlaying) 1.0f else 0.94f,
        animationSpec = if (isReducedMotion) tween(0) else ArcluneTheme.motion.springArtwork,
        label = "rouletteBreathingScale"
    )

    // Visual transition tracking for smooth song changes without touching RouletteState or QueueManager
    val externalSlideOffset = remember { Animatable(0f) }
    var settledSong by remember { mutableStateOf(queueWindow.current) }
    var exitingSong by remember { mutableStateOf<Song?>(null) }
    var exitingDirectionSign by remember { mutableFloatStateOf(1f) }
    var pendingSwipeTargetId by remember { mutableStateOf<String?>(null) }
    var swipeHoldOffset by remember { mutableFloatStateOf(0f) }

    val transitionSpring = remember {
        spring<Float>(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = 280f
        )
    }

    // Safety release only if a swipe/tap skip was rejected by player/controller after IPC.
    // Extended from 1500ms so slower provider resolutions don't snap cover B back to A mid-flight.
    LaunchedEffect(pendingSwipeTargetId) {
        if (pendingSwipeTargetId != null) {
            delay(5000L)
            pendingSwipeTargetId = null
            swipeHoldOffset = 0f
        }
    }

    val currentSongId = queueWindow.current?.id?.value
    val settledId = settledSong?.id?.value
    val isTrackHandoffPending = currentSongId != null && settledId != null && currentSongId != settledId
    val isSwipeHandoffMatch = pendingSwipeTargetId != null && pendingSwipeTargetId == currentSongId

    // Resolve Frame-0 offsets synchronously in composition via resolveRouletteHandoffOffsets
    // so there is never a 1-frame flash of N+2 or an un-offset jump at center before LaunchedEffect runs.
    val handoffOffsets = resolveRouletteHandoffOffsets(
        settledSongId = settledId,
        currentSongId = currentSongId,
        newWindow = queueWindow,
        direction = transitionDirection,
        pendingSwipeTargetId = pendingSwipeTargetId,
        swipeHoldOffset = swipeHoldOffset,
        currentExternalSlide = externalSlideOffset.value,
        storedExitingSign = exitingDirectionSign,
        isReducedMotion = isReducedMotion
    )
    val effectiveExternalSlide = handoffOffsets.effectiveExternalSlide
    val effectiveHoldOffset = handoffOffsets.effectiveHoldOffset
    val effectiveExitingSong = if (isTrackHandoffPending && !isSwipeHandoffMatch && !isReducedMotion) {
        settledSong
    } else {
        exitingSong
    }
    val effectiveExitingSign = handoffOffsets.exitingSign

    // Animate smooth Coverflow arrival when the active playing track changes externally
    LaunchedEffect(currentSongId, queueWindow.current?.artworkUri) {
        val prevSong = settledSong
        val prevId = prevSong?.id?.value
        if (currentSongId == null || prevId == null || currentSongId == prevId) {
            settledSong = queueWindow.current
            return@LaunchedEffect
        }

        val matchedSwipe = pendingSwipeTargetId == currentSongId
        if (matchedSwipe || isReducedMotion) {
            pendingSwipeTargetId = null
            swipeHoldOffset = 0f
            exitingSong = null
            externalSlideOffset.snapTo(0f)
            settledSong = queueWindow.current
            if (!matchedSwipe && rouletteState.gestureState == RouletteGestureState.IDLE && rouletteState.dragOffset.value != 0f) {
                rouletteState.resetOffset()
            }
            return@LaunchedEffect
        }

        val resolved = resolveRouletteHandoffOffsets(
            settledSongId = prevId,
            currentSongId = currentSongId,
            newWindow = queueWindow,
            direction = transitionDirection,
            pendingSwipeTargetId = pendingSwipeTargetId,
            swipeHoldOffset = swipeHoldOffset,
            currentExternalSlide = externalSlideOffset.value,
            storedExitingSign = exitingDirectionSign,
            isReducedMotion = isReducedMotion
        )
        val startFraction = resolved.effectiveExternalSlide

        pendingSwipeTargetId = null
        swipeHoldOffset = 0f
        exitingSong = prevSong
        exitingDirectionSign = resolved.exitingSign
        externalSlideOffset.snapTo(startFraction)
        settledSong = queueWindow.current
        if (rouletteState.gestureState == RouletteGestureState.IDLE && rouletteState.dragOffset.value != 0f) {
            rouletteState.resetOffset()
        }
        externalSlideOffset.animateTo(
            targetValue = 0f,
            animationSpec = transitionSpring
        )
        exitingSong = null
    }

    val commitHandler: (Int) -> Unit = { targetIndex ->
        onCommitSelection(targetIndex)
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        val availableWidth = maxWidth
        // Responsive card sizing: occupies ~82% of width, capped at 370dp to fit screen vertically
        val cardSize = min(availableWidth * 0.82f, 370.dp)
        val cardWidthPx = with(density) { cardSize.toPx() }

        val dragOffsetPx = rouletteState.dragOffset.value
        val dragFraction = (dragOffsetPx / cardWidthPx).coerceIn(-1.5f, 1.5f)
        val fraction = (dragFraction + effectiveExternalSlide + effectiveHoldOffset).coerceIn(-1.5f, 1.5f)

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(cardSize + 16.dp)
                .pointerInput(queueWindow.hasPrevious, queueWindow.hasNext, queueSize, queueWindow.previous?.id?.value, queueWindow.next?.id?.value) {
                    val velocityTracker = VelocityTracker()
                    val touchSlop = viewConfiguration.touchSlop
                    val longPressTimeout = viewConfiguration.longPressTimeoutMillis

                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        velocityTracker.resetTracking()
                        velocityTracker.addPosition(down.uptimeMillis, down.position)

                        val downPos = down.position
                        val containerWidth = size.width.toFloat()
                        val centerX = containerWidth / 2f
                        val halfCard = cardWidthPx / 2f

                        var isDrag = false
                        var isLongPressTriggered = false
                        var totalDragDx = 0f
                        var lastX = downPos.x

                        while (true) {
                            val change = if (!isDrag && !isLongPressTriggered) {
                                val elapsed = android.os.SystemClock.uptimeMillis() - down.uptimeMillis
                                val remaining = (longPressTimeout - elapsed).coerceAtLeast(1L)
                                val event = withTimeoutOrNull(remaining) {
                                    awaitPointerEvent()
                                }
                                if (event == null) {
                                    val isCenter = abs(downPos.x - centerX) <= halfCard * 0.75f
                                    if (isCenter) {
                                        isLongPressTriggered = true
                                        onLongPress()
                                    }
                                    continue
                                }
                                event.changes.firstOrNull { it.id == down.id }
                            } else {
                                val event = awaitPointerEvent()
                                event.changes.firstOrNull { it.id == down.id }
                            } ?: break

                            if (!change.pressed) {
                                if (isDrag) {
                                    change.consume()
                                    val velocity = velocityTracker.calculateVelocity().x
                                    rouletteState.settle(
                                        velocityPx = velocity,
                                        cardWidthPx = cardWidthPx,
                                        hasPrevious = queueWindow.hasPrevious,
                                        hasNext = queueWindow.hasNext,
                                        onSnapPrevious = {
                                            pendingSwipeTargetId = queueWindow.previous?.id?.value
                                            swipeHoldOffset = 1f
                                            onSkipPrevious()
                                        },
                                        onSnapNext = {
                                            pendingSwipeTargetId = queueWindow.next?.id?.value
                                            swipeHoldOffset = -1f
                                            onSkipNext()
                                        }
                                    )
                                } else if (!isLongPressTriggered) {
                                    val tapX = change.position.x
                                    val leftPeekBoundary = centerX - halfCard * 0.45f
                                    val rightPeekBoundary = centerX + halfCard * 0.45f
                                    if (tapX < leftPeekBoundary && queueWindow.hasPrevious) {
                                        change.consume()
                                        pendingSwipeTargetId = null
                                        swipeHoldOffset = 0f
                                        onSkipPrevious()
                                    } else if (tapX > rightPeekBoundary && queueWindow.hasNext) {
                                        change.consume()
                                        pendingSwipeTargetId = null
                                        swipeHoldOffset = 0f
                                        onSkipNext()
                                    }
                                }
                                break
                            }

                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                            val dx = change.position.x - lastX
                            val dy = change.position.y - downPos.y
                            lastX = change.position.x
                            totalDragDx += dx

                            if (!isDrag && !isLongPressTriggered) {
                                if (abs(totalDragDx) > touchSlop && abs(totalDragDx) > abs(dy)) {
                                    isDrag = true
                                    change.consume()
                                    // Immediately yield any active external transition to user drag
                                    pendingSwipeTargetId = null
                                    swipeHoldOffset = 0f
                                    exitingSong = null
                                    settledSong = queueWindow.current
                                    coroutineScope.launch { externalSlideOffset.snapTo(0f) }
                                    rouletteState.dragBy(
                                        deltaPx = totalDragDx,
                                        cardWidthPx = cardWidthPx,
                                        hasPrevious = queueWindow.hasPrevious,
                                        hasNext = queueWindow.hasNext
                                    )
                                }
                            } else if (isDrag) {
                                change.consume()
                                rouletteState.dragBy(
                                    deltaPx = dx,
                                    cardWidthPx = cardWidthPx,
                                    hasPrevious = queueWindow.hasPrevious,
                                    hasNext = queueWindow.hasNext
                                )
                            }
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            // Collect visible spatial slots sorted back-to-front by distance from center.
            // Keys are anchored to stable song identity (rather than slot role prefixes like next_/cur_/prev_)
            // so advancing artwork reuses its existing CoverCard/SubcomposeAsyncImage without reload/crossfade flashes.
            val keyOccurrences = mutableMapOf<String, Int>()
            fun nextSlotKey(songId: String): String {
                val count = keyOccurrences[songId] ?: 0
                keyOccurrences[songId] = count + 1
                return if (count == 0) songId else "${songId}#$count"
            }

            val slots = buildList {
                queueWindow.farPrevious?.let { add(RouletteSlot(nextSlotKey(it.id.value), it, -2f + fraction, isCurrent = false)) }
                queueWindow.farNext?.let { add(RouletteSlot(nextSlotKey(it.id.value), it, 2f + fraction, isCurrent = false)) }
                queueWindow.previous?.let { add(RouletteSlot(nextSlotKey(it.id.value), it, -1f + fraction, isCurrent = false)) }
                queueWindow.next?.let { add(RouletteSlot(nextSlotKey(it.id.value), it, 1f + fraction, isCurrent = false)) }
                val activeExiting = effectiveExitingSong
                if (activeExiting != null) {
                    val windowIds = setOfNotNull(
                        queueWindow.farPrevious?.id?.value,
                        queueWindow.previous?.id?.value,
                        queueWindow.current?.id?.value,
                        queueWindow.next?.id?.value,
                        queueWindow.farNext?.id?.value
                    )
                    if (activeExiting.id.value !in windowIds) {
                        val exitPos = if (effectiveExitingSign >= 0f) {
                            effectiveExternalSlide - 1f
                        } else {
                            effectiveExternalSlide + 1f
                        }
                        add(RouletteSlot(nextSlotKey(activeExiting.id.value), activeExiting, exitPos, isCurrent = false))
                    }
                }
                queueWindow.current?.let { add(RouletteSlot(nextSlotKey(it.id.value), it, fraction, isCurrent = true)) }
            }.sortedByDescending { abs(it.position) }

            for (slot in slots) {
                val isCurrentSlot = slot.isCurrent
                val p = slot.position
                val song = slot.song
                key(slot.key) {
                    val offsetPx = (p * cardWidthPx * 0.74f).roundToInt()
                    val rotY = (-p * 32f).coerceIn(-45f, 45f)
                    val closeness = (1f - abs(p)).coerceIn(0f, 1f)
                    val baseScale = lerp(0.80f, 1.0f, closeness)
                    val finalScale = if (isCurrentSlot) baseScale * breathingScale else baseScale
                    val alpha = if (abs(p) > 1.35f) {
                        lerp(0.48f, 0f, ((abs(p) - 1.35f) / 0.65f).coerceIn(0f, 1f))
                    } else {
                        lerp(0.48f, 1.0f, closeness)
                    }
                    val zIndexVal = (2f - abs(p)).coerceAtLeast(0f) + if (isCurrentSlot) 0.1f else 0f

                    if (alpha > 0.01f) {
                        CoverCard(
                            song = song,
                            shape = heroShape,
                            isCenter = isCurrentSlot,
                            isSketch = isSketch,
                            modifier = Modifier
                                .size(cardSize)
                                .offset { IntOffset(offsetPx, 0) }
                                .zIndex(zIndexVal)
                                .graphicsLayer {
                                    this.rotationY = rotY
                                    this.scaleX = finalScale
                                    this.scaleY = finalScale
                                    this.alpha = alpha
                                    this.cameraDistance = 16f * density.density
                                }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
@Composable
private fun CoverCard(
    song: Song,
    shape: androidx.compose.ui.graphics.Shape,
    isCenter: Boolean,
    isSketch: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .semantics {
                contentDescription = "${song.title} artwork"
            }
            .shadow(
                elevation = if (isCenter && !isSketch) 24.dp else if (!isSketch) 8.dp else 0.dp,
                shape = shape,
                clip = false
            )
            .clip(shape)
            .then(
                if (isSketch) Modifier
                else Modifier.border(
                    BorderStroke(1.dp, Color.White.copy(alpha = if (isCenter) 0.15f else 0.08f)),
                    shape = shape
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        ArcluneArtwork(
            artworkUri = song.artworkUri,
            contentDescription = "${song.title} artwork",
            shape = shape,
            iconSize = if (isCenter) 72.dp else 48.dp,
            targetSize = ARTWORK_CAROUSEL_SIZE_PX,
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (isCenter) {
                        Modifier.playerSharedArtwork(
                            songId = song.id.value,
                            shape = shape
                        )
                    } else Modifier
                )
        )
    }
}

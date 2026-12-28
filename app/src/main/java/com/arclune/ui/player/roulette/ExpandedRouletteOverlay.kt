package com.arclune.ui.player.roulette

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.calculateTargetValue
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import coil.size.Scale
import com.arclune.domain.model.Song
import com.arclune.ui.components.ARTWORK_BACKGROUND_SIZE_PX
import com.arclune.ui.components.ARTWORK_CAROUSEL_SIZE_PX
import com.arclune.ui.components.ArcluneArtwork
import com.arclune.ui.components.artworkMemoryCacheKey
import com.arclune.ui.components.artworkPlaceholderMemoryCacheKey
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.theme.ArcluneThemeVariant
import com.arclune.ui.theme.rememberArtworkPalette
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sign

/**
 * Spatial transformation parameters for a single cover in the horizontal Coverflow.
 */
internal data class CoverflowCardTransform(
    val translationX: Float,
    val scale: Float,
    val rotationY: Float,
    val alpha: Float,
    val zIndex: Float,
    val depthScrimAlpha: Float
)

/**
 * Computes coherent, continuous 3D Coverflow spatial transforms driven by [relativeOffset]
 * (in track-index units from the focal center: negative = left, 0 = center, positive = right).
 *
 * Produces:
 * - Dominant, front-facing focal cover at 0.
 * - Sublinear horizontal compression so adjacent covers (±1) peek substantially while outer
 *   covers (±2, ±3) stack closer together with restrained perspective tilt and progressive fade.
 */
internal fun computeCoverflowTransform(
    relativeOffset: Float,
    cardSizePx: Float
): CoverflowCardTransform {
    val distance = abs(relativeOffset)
    val dir = sign(relativeOffset)

    // Logarithmic horizontal spread: leaves room around the dominant center cover while
    // smoothly compressing outer neighbors toward the edges without giant gaps.
    val stepUnit = cardSizePx * 0.54f
    val translationX = dir * stepUnit * (ln(1f + 1.55f * distance) / ln(2.55f))

    // Smooth monotonic scale recession from 1.0 (center) -> ~0.735 (±1) -> ~0.581 (±2) -> ~0.481 (±3)
    val scale = (1f / (1f + 0.36f * distance)).coerceAtLeast(0.42f)

    // Restrained inward-facing Y-axis perspective tilt (0° at center, saturating below 58°)
    val rotationY = if (distance < 0.0001f) 0f else -dir * 58f * (1f - exp(-0.85f * distance))

    // Progressive visibility falloff beyond 3 neighbors so edge entries never pop abruptly
    val alpha = (1f - (distance / 3.8f).pow(1.65f)).coerceIn(0f, 1f)

    // Strict back-to-front Z priority centered at focal position
    val zIndex = (10f - distance).coerceAtLeast(0f)

    // Subtle depth darkening on receding covers to amplify dimensional layering
    val depthScrimAlpha = (0.30f * (1f - exp(-0.75f * distance))).coerceIn(0f, 0.32f)

    return CoverflowCardTransform(
        translationX = translationX,
        scale = scale,
        rotationY = rotationY,
        alpha = alpha,
        zIndex = zIndex,
        depthScrimAlpha = depthScrimAlpha
    )
}

/**
 * Coordinator for the horizontal spatial Coverflow gesture and settling physics.
 *
 * - Operates purely on visual browsing [position] without ever triggering autoplay.
 * - Cancels active settling immediately when the user touches or drags again.
 * - Respects [isReducedMotion] with instant snaps.
 */
@Stable
internal class ExpandedCoverflowState(
    private val coroutineScope: CoroutineScope,
    val isReducedMotion: Boolean,
    initialIndex: Int = 0
) {
    val position: Animatable<Float, AnimationVector1D> = Animatable(initialIndex.coerceAtLeast(0).toFloat())
    var isDragging: Boolean by mutableStateOf(false)
        internal set

    private var activeJob: Job? = null
    private val settleSpring = spring<Float>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow
    )
    private val flingDecay = exponentialDecay<Float>(frictionMultiplier = 1.65f)

    fun nearestIndex(queueSize: Int): Int {
        if (queueSize <= 0) return 0
        return position.value.roundToInt().coerceIn(0, queueSize - 1)
    }

    fun cancelActiveMotion() {
        activeJob?.cancel()
    }

    fun dragBy(deltaPx: Float, stepPx: Float, queueSize: Int) {
        if (queueSize <= 0 || stepPx <= 0f) return
        activeJob?.cancel()
        isDragging = true
        val maxIdx = (queueSize - 1).toFloat()
        val rawDelta = -deltaPx / stepPx
        coroutineScope.launch {
            val current = position.value
            val dampedDelta = when {
                current <= 0f && rawDelta < 0f -> rawDelta * 0.25f
                current >= maxIdx && rawDelta > 0f -> rawDelta * 0.25f
                else -> rawDelta
            }
            val next = (current + dampedDelta).coerceIn(-0.38f, maxIdx + 0.38f)
            position.snapTo(next)
        }
    }

    fun settle(velocityPxPerSec: Float, stepPx: Float, queueSize: Int) {
        if (queueSize <= 0 || stepPx <= 0f) {
            isDragging = false
            return
        }
        activeJob?.cancel()
        isDragging = false
        val maxIdx = (queueSize - 1).coerceAtLeast(0)
        val velocityIndexPerSec = -velocityPxPerSec / stepPx

        activeJob = coroutineScope.launch {
            val currentPos = position.value
            val targetIdx = if (abs(velocityPxPerSec) > 320f) {
                val projected = flingDecay.calculateTargetValue(currentPos, velocityIndexPerSec)
                val rounded = projected.roundToInt().coerceIn(0, maxIdx)
                // Ensure a deliberate flick always advances at least 1 item when within bounds
                if (rounded == currentPos.roundToInt()) {
                    val stepDir = if (velocityIndexPerSec > 0f) 1 else -1
                    (currentPos.roundToInt() + stepDir).coerceIn(0, maxIdx)
                } else {
                    rounded
                }
            } else {
                currentPos.roundToInt().coerceIn(0, maxIdx)
            }

            if (isReducedMotion) {
                position.snapTo(targetIdx.toFloat())
            } else {
                position.animateTo(
                    targetValue = targetIdx.toFloat(),
                    initialVelocity = velocityIndexPerSec.coerceIn(-12f, 12f),
                    animationSpec = settleSpring
                )
            }
        }
    }

    fun focusIndex(index: Int, queueSize: Int) {
        if (queueSize <= 0) return
        val target = index.coerceIn(0, queueSize - 1).toFloat()
        activeJob?.cancel()
        isDragging = false
        activeJob = coroutineScope.launch {
            if (isReducedMotion) {
                position.snapTo(target)
            } else {
                position.animateTo(targetValue = target, animationSpec = settleSpring)
            }
        }
    }

    fun snapToIndex(index: Int, queueSize: Int) {
        if (queueSize <= 0) return
        val target = index.coerceIn(0, queueSize - 1).toFloat()
        activeJob?.cancel()
        isDragging = false
        activeJob = coroutineScope.launch {
            position.snapTo(target)
        }
    }

    fun clampToQueue(queueSize: Int) {
        if (queueSize <= 0) return
        val maxIdx = (queueSize - 1).toFloat()
        if (position.value > maxIdx || position.value < 0f) {
            activeJob?.cancel()
            coroutineScope.launch {
                position.snapTo(position.value.coerceIn(0f, maxIdx))
            }
        }
    }
}

/**
 * Expanded Full-Queue Spatial Album Coverflow (Left Reference-Driven Redesign).
 *
 * Requirements preserved & upgraded:
 * - Triggered by long-pressing the active artwork in the normal player.
 * - Renders a horizontal, perspective-driven 3D Coverflow with dominant center album
 *   and progressively receding neighbors on both sides.
 * - Browsing NEVER triggers playback automatically.
 * - Current playing track is clearly distinguished ("PLAYING" badge & accent border).
 * - Tapping a side album glides it into focal center; tapping the focused album or
 *   "Play Track" plays that track deliberately and dismisses.
 * - Safe under rapid gestures, interruptions, small queues, and reduced motion.
 */
@Composable
fun ExpandedRouletteOverlay(
    visible: Boolean,
    queue: List<Song>,
    currentIndex: Int,
    accentColor: Color,
    onPlayQueueIndex: (Int) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onScheduleArtworkPreload: (List<Song>, Int) -> Unit = { _, _ -> }
) {
    val isReducedMotion = ArcluneTheme.isReducedMotion

    AnimatedVisibility(
        visible = visible,
        enter = if (isReducedMotion) EnterTransition.None
        else fadeIn(tween(220)) + scaleIn(initialScale = 0.96f, animationSpec = tween(220)),
        exit = if (isReducedMotion) ExitTransition.None
        else fadeOut(tween(180)) + scaleOut(targetScale = 0.96f, animationSpec = tween(180)),
        modifier = modifier
    ) {
        ExpandedRouletteOverlayContent(
            visible = visible,
            queue = queue,
            currentIndex = currentIndex,
            accentColor = accentColor,
            onPlayQueueIndex = onPlayQueueIndex,
            onDismiss = onDismiss,
            onScheduleArtworkPreload = onScheduleArtworkPreload
        )
    }
}

@Composable
private fun ExpandedRouletteOverlayContent(
    visible: Boolean,
    queue: List<Song>,
    currentIndex: Int,
    accentColor: Color,
    onPlayQueueIndex: (Int) -> Unit,
    onDismiss: () -> Unit,
    onScheduleArtworkPreload: (List<Song>, Int) -> Unit
) {
    BackHandler(enabled = visible) {
        onDismiss()
    }

    val isReducedMotion = ArcluneTheme.isReducedMotion
    val isSketch = ArcluneTheme.config.variant == ArcluneThemeVariant.SKETCH
    val density = LocalDensity.current
    val coroutineScope = rememberCoroutineScope()

    val safeInitialIndex = currentIndex.coerceIn(0, (queue.size - 1).coerceAtLeast(0))
    val coverflowState = remember(isReducedMotion) {
        ExpandedCoverflowState(
            coroutineScope = coroutineScope,
            isReducedMotion = isReducedMotion,
            initialIndex = safeInitialIndex
        )
    }

    // Sync to authoritative playing index when opened or when external track advances,
    // without overriding the user's manual browsing while dragging or inspecting.
    var lastSyncedTrackIndex by remember { mutableIntStateOf(-1) }
    LaunchedEffect(visible, currentIndex, queue.size) {
        if (!visible) {
            lastSyncedTrackIndex = -1
            return@LaunchedEffect
        }
        if (queue.isEmpty()) {
            lastSyncedTrackIndex = -1
            return@LaunchedEffect
        }
        coverflowState.clampToQueue(queue.size)
        if (currentIndex in queue.indices && lastSyncedTrackIndex != currentIndex) {
            val isInitialOpen = lastSyncedTrackIndex == -1
            lastSyncedTrackIndex = currentIndex
            if (!coverflowState.isDragging) {
                if (isInitialOpen || isReducedMotion) {
                    coverflowState.snapToIndex(currentIndex, queue.size)
                } else {
                    coverflowState.focusIndex(currentIndex, queue.size)
                }
            }
        }
    }

    val focusedIndex by remember(queue.size) {
        derivedStateOf { coverflowState.nearestIndex(queue.size) }
    }
    val focusedSong = queue.getOrNull(focusedIndex)
    val focusedPalette = rememberArtworkPalette(artworkUri = focusedSong?.artworkUri)
    val effectiveAccent = if (focusedSong != null) focusedPalette.accentColor else accentColor

    // Prefetch carousel-sized (512px) artwork around the user's browsing focal point (artwork only, never audio)
    LaunchedEffect(focusedIndex, queue) {
        if (queue.isNotEmpty() && focusedIndex in queue.indices) {
            onScheduleArtworkPreload(queue, focusedIndex)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0A0D))
    ) {
        // Atmospheric Coverflow backdrop tinted by focused album artwork
        ExpandedCoverflowBackdrop(
            artworkUri = focusedSong?.artworkUri,
            dominantColor = focusedPalette.dominantColor,
            gradientTop = focusedPalette.gradientTop,
            isReducedMotion = isReducedMotion
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // ── TOP BAR: Queue Title & Close Action ───────────────────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "PLAYBACK QUEUE",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.2.sp
                        ),
                        color = effectiveAccent
                    )
                    val countText = when {
                        queue.isEmpty() -> "Queue Empty"
                        queue.size == 1 -> "1 Track"
                        else -> "${queue.size} Tracks"
                    }
                    Text(
                        text = countText,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.65f)
                    )
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.12f))
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close queue carousel",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // ── HORIZONTAL SPATIAL COVERFLOW STAGE ────────────────────────────
            if (queue.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No queued tracks",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.65f)
                    )
                }
            } else {
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    val cardSize = min(min(maxWidth * 0.50f, maxHeight * 0.58f), 228.dp)
                    val cardSizePx = with(density) { cardSize.toPx() }.coerceAtLeast(1f)
                    val dragStepPx = (cardSizePx * 0.56f).coerceAtLeast(1f)

                    val currentPos = coverflowState.position.value
                    val startIdx = (floor(currentPos).toInt() - 3).coerceAtLeast(0)
                    val endIdx = (ceil(currentPos).toInt() + 3).coerceAtMost(queue.lastIndex)

                    // Sort back-to-front by descending distance from focal position
                    val visibleIndices = remember(startIdx, endIdx, currentPos) {
                        (startIdx..endIdx).sortedByDescending { idx -> abs(idx - currentPos) }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(queue.size, dragStepPx) {
                                val velocityTracker = VelocityTracker()
                                val touchSlop = viewConfiguration.touchSlop

                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    coverflowState.cancelActiveMotion()
                                    velocityTracker.resetTracking()
                                    velocityTracker.addPosition(down.uptimeMillis, down.position)

                                    var isHorizontalDrag = false
                                    var totalDx = 0f
                                    var totalDy = 0f
                                    var lastX = down.position.x

                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break

                                        if (!change.pressed) {
                                            if (isHorizontalDrag) {
                                                change.consume()
                                                val velocityX = velocityTracker.calculateVelocity().x
                                                coverflowState.settle(
                                                    velocityPxPerSec = velocityX,
                                                    stepPx = dragStepPx,
                                                    queueSize = queue.size
                                                )
                                            }
                                            break
                                        }

                                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                                        val dx = change.position.x - lastX
                                        val dy = change.position.y - down.position.y
                                        lastX = change.position.x
                                        totalDx += dx
                                        totalDy = dy

                                        if (!isHorizontalDrag) {
                                            if (abs(totalDx) > touchSlop && abs(totalDx) > abs(totalDy)) {
                                                isHorizontalDrag = true
                                                change.consume()
                                                coverflowState.dragBy(
                                                    deltaPx = totalDx,
                                                    stepPx = dragStepPx,
                                                    queueSize = queue.size
                                                )
                                            }
                                        } else {
                                            change.consume()
                                            coverflowState.dragBy(
                                                deltaPx = dx,
                                                stepPx = dragStepPx,
                                                queueSize = queue.size
                                            )
                                        }
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        for (index in visibleIndices) {
                            val song = queue[index]
                            key("${song.id.value}_$index") {
                                val relOffset = index - currentPos
                                val transform = computeCoverflowTransform(
                                    relativeOffset = relOffset,
                                    cardSizePx = cardSizePx
                                )
                                if (transform.alpha > 0.01f) {
                                    val isPlayingTrack = index == currentIndex
                                    val isFocusedCenter = abs(relOffset) < 0.35f
                                    val cardShape = RoundedCornerShape(22.dp)

                                    Box(
                                        modifier = Modifier
                                            .size(cardSize)
                                            .aspectRatio(1f)
                                            .zIndex(transform.zIndex)
                                            .graphicsLayer {
                                                translationX = transform.translationX
                                                scaleX = transform.scale
                                                scaleY = transform.scale
                                                rotationY = transform.rotationY
                                                alpha = transform.alpha
                                                cameraDistance = 14f * density.density
                                            }
                                            .shadow(
                                                elevation = when {
                                                    isSketch -> 0.dp
                                                    isFocusedCenter -> 26.dp
                                                    else -> 10.dp
                                                },
                                                shape = cardShape,
                                                clip = false
                                            )
                                            .clip(cardShape)
                                            .then(
                                                when {
                                                    isPlayingTrack -> Modifier.border(
                                                        BorderStroke(2.dp, effectiveAccent),
                                                        shape = cardShape
                                                    )
                                                    isFocusedCenter -> Modifier.border(
                                                        BorderStroke(1.2.dp, Color.White.copy(alpha = 0.24f)),
                                                        shape = cardShape
                                                    )
                                                    else -> Modifier.border(
                                                        BorderStroke(1.dp, Color.White.copy(alpha = 0.10f)),
                                                        shape = cardShape
                                                    )
                                                }
                                            )
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null,
                                                onClick = {
                                                    if (isFocusedCenter) {
                                                        onPlayQueueIndex(index)
                                                        onDismiss()
                                                    } else {
                                                        coverflowState.focusIndex(index, queue.size)
                                                    }
                                                }
                                            )
                                            .semantics {
                                                contentDescription = "${song.title} by ${song.artist}"
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        ArcluneArtwork(
                                            artworkUri = song.artworkUri,
                                            contentDescription = "${song.title} artwork",
                                            shape = cardShape,
                                            iconSize = if (isFocusedCenter) 64.dp else 44.dp,
                                            targetSize = ARTWORK_CAROUSEL_SIZE_PX,
                                            modifier = Modifier.fillMaxSize()
                                        )

                                        // Subtle depth vignette on receding cards
                                        if (transform.depthScrimAlpha > 0.01f) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .background(Color.Black.copy(alpha = transform.depthScrimAlpha))
                                            )
                                        }

                                        // Playing Indicator Badge on the authoritative playing track
                                        if (isPlayingTrack) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(10.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(effectiveAccent)
                                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                                            ) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Icon(
                                                        imageVector = Icons.Default.GraphicEq,
                                                        contentDescription = null,
                                                        tint = Color.White,
                                                        modifier = Modifier.size(12.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text(
                                                        text = "PLAYING",
                                                        style = MaterialTheme.typography.labelSmall.copy(
                                                            fontSize = 9.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            letterSpacing = 0.5.sp
                                                        ),
                                                        color = Color.White
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // ── FOCUSED TRACK METADATA & DELIBERATE PLAY ACTION ───────────
                if (focusedSong != null) {
                    val isCurrentPlaying = focusedIndex == currentIndex
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        AnimatedContent(
                            targetState = focusedSong,
                            transitionSpec = {
                                if (isReducedMotion) {
                                    EnterTransition.None togetherWith ExitTransition.None
                                } else {
                                    fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                                }
                            },
                            label = "expandedCoverflowMetadata"
                        ) { targetSong ->
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = targetSong.title,
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 20.sp
                                    ),
                                    color = if (isCurrentPlaying) effectiveAccent else Color.White,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )

                                Spacer(modifier = Modifier.height(4.dp))

                                Text(
                                    text = targetSong.artist,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                                    color = Color.White.copy(alpha = 0.72f),
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        if (!isCurrentPlaying) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(22.dp))
                                    .background(Color.White.copy(alpha = 0.14f))
                                    .border(
                                        BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                                        RoundedCornerShape(22.dp)
                                    )
                                    .clickable {
                                        onPlayQueueIndex(focusedIndex)
                                        onDismiss()
                                    }
                                    .padding(horizontal = 18.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = "Play this track",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Play Track",
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        letterSpacing = 0.3.sp
                                    ),
                                    color = Color.White
                                )
                            }
                        } else {
                            Text(
                                text = "Track ${focusedIndex + 1} of ${queue.size}",
                                style = MaterialTheme.typography.labelMedium,
                                color = effectiveAccent.copy(alpha = 0.88f)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun ExpandedCoverflowBackdrop(
    artworkUri: android.net.Uri?,
    dominantColor: Color,
    gradientTop: Color,
    isReducedMotion: Boolean
) {
    Box(modifier = Modifier.fillMaxSize()) {
        if (artworkUri != null) {
            androidx.compose.animation.Crossfade(
                targetState = artworkUri,
                animationSpec = if (isReducedMotion) tween(0) else tween(360),
                label = "coverflowBackdropCrossfade"
            ) { uri ->
                val context = LocalContext.current
                val bgKey = remember(uri) { artworkMemoryCacheKey(uri, ARTWORK_BACKGROUND_SIZE_PX) }
                val placeholderKey = remember(uri) { artworkPlaceholderMemoryCacheKey(uri, ARTWORK_BACKGROUND_SIZE_PX) }
                val request = remember(uri, isReducedMotion) {
                    ImageRequest.Builder(context)
                        .data(uri)
                        .memoryCacheKey(bgKey)
                        .apply {
                            if (placeholderKey != null) {
                                placeholderMemoryCacheKey(placeholderKey)
                            }
                        }
                        .size(ARTWORK_BACKGROUND_SIZE_PX, ARTWORK_BACKGROUND_SIZE_PX)
                        .scale(Scale.FILL)
                        .crossfade(if (isReducedMotion) 0 else 250)
                        .build()
                }
                SubcomposeAsyncImage(
                    model = request,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .blur(34.dp)
                        .graphicsLayer { alpha = 0.45f }
                )
            }
        }

        // Warm atmospheric glow inspired by the left reference canvas
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            dominantColor.copy(alpha = 0.34f),
                            gradientTop.copy(alpha = 0.24f),
                            Color(0xFF0A0A0D).copy(alpha = 0.88f)
                        ),
                        radius = 1200f
                    )
                )
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.00f to Color.Black.copy(alpha = 0.55f),
                            0.45f to Color.Transparent,
                            0.85f to Color(0xFF0A0A0D).copy(alpha = 0.72f),
                            1.00f to Color(0xFF0A0A0D).copy(alpha = 0.94f)
                        )
                    )
                )
        )
    }
}

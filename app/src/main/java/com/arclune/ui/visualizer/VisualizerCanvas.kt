package com.arclune.ui.visualizer

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.arclune.domain.visualizer.VisualizerMode
import com.arclune.domain.visualizer.VisualizerState
import com.arclune.ui.theme.ArcluneTheme
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * ARCLUNE Visualizer — Five rendering modes using the same FFT band data.
 *
 * Modes (matching Design Sheet):
 * 1. SPECTRUM_BARS — Vertical bars with gradient (existing default)
 * 2. CIRCULAR_SPECTRUM — Radial bars around a center point
 * 3. ARC_SPECTRUM — Arced bars along a curved path
 * 4. WAVEFORM — Connected line waveform from bands
 * 5. MINIMAL_PARTICLES — Ambient particles driven by band energy
 *
 * All modes reuse [VisualizerState] bands/isActive. No new audio capture.
 * Reduced-motion friendly: modes are stateless per-frame; reduced-motion
 * accessibility preference is respected by using idle easing when enabled.
 */
@Composable
fun VisualizerCanvas(
    visualizerStateProvider: () -> VisualizerState,
    isPlaying: Boolean,
    mode: VisualizerMode = VisualizerMode.SPECTRUM_BARS,
    modifier: Modifier = Modifier
) {
    val accent = ArcluneTheme.colors.accent
    val deepTwilight = ArcluneTheme.colors.deepTwilight
    val muted = ArcluneTheme.colors.textMuted.copy(alpha = 0.22f)
    val primaryBg = ArcluneTheme.colors.primaryBg

    // Read reduced-motion state in composable context
    val reducedMotion = ArcluneTheme.isReducedMotion

    val renderBands = remember { FloatArray(VisualizerState.DEFAULT_BANDS) { 0f } }
    val targetBands = remember { FloatArray(VisualizerState.DEFAULT_BANDS) { 0f } }
    var frameTick by remember { mutableLongStateOf(0L) }

    LaunchedEffect(isPlaying) {
        if (!isPlaying) {
            // Decay smoothly to zero then stop ticking
            var decaying = true
            while (isActive && decaying) {
                withFrameNanos { frameTime ->
                    var anyNonZero = false
                    for (i in renderBands.indices) {
                        renderBands[i] = renderBands[i] * 0.78f
                        if (renderBands[i] > 0.005f) {
                            anyNonZero = true
                        } else {
                            renderBands[i] = 0f
                        }
                    }
                    frameTick = frameTime
                    decaying = anyNonZero
                }
            }
            return@LaunchedEffect
        }

        var lastFrameNanos = 0L
        while (isActive && isPlaying) {
            withFrameNanos { frameNanos ->
                val dt = if (lastFrameNanos == 0L) 16_000_000L else (frameNanos - lastFrameNanos).coerceIn(4_000_000L, 50_000_000L)
                lastFrameNanos = frameNanos

                val state = visualizerStateProvider()
                val stateActive = state.isActive
                val srcBands = state.bands

                if (stateActive && srcBands.isNotEmpty()) {
                    val len = minOf(srcBands.size, targetBands.size)
                    System.arraycopy(srcBands, 0, targetBands, 0, len)
                } else {
                    targetBands.fill(0f)
                }

                val dtSec = dt / 1_000_000_000f
                val attackAlpha = (1f - kotlin.math.exp(-dtSec / 0.045f)).coerceIn(0f, 1f)
                val decayAlpha = (1f - kotlin.math.exp(-dtSec / 0.20f)).coerceIn(0f, 1f)

                for (i in renderBands.indices) {
                    val target = targetBands[i]
                    val current = renderBands[i]
                    if (target > current) {
                        renderBands[i] = current + (target - current) * attackAlpha
                    } else {
                        renderBands[i] = current + (target - current) * decayAlpha
                    }
                }

                frameTick = frameNanos
            }
        }
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(38.dp)
    ) {
        val tick = frameTick // draw phase invalidation dependency
        val state = visualizerStateProvider()
        val isActive = state.isActive && isPlaying
        val bands = renderBands
        if (bands.isEmpty()) return@Canvas

        // Mode-specific drawing functions defined first
        fun drawSpectrumBars() {
            val barCount = bands.size
            val totalGapRatio = 0.28f
            val barWidth = size.width / barCount * (1f - totalGapRatio)
            val gap = size.width / barCount * totalGapRatio
            val centerY = size.height / 2f
            val maxHalf = (size.height - 4.dp.toPx()) / 2f
            val minHalf = 1.2.dp.toPx()

            for (i in 0 until barCount) {
                val amp = bands[i].coerceIn(0f, 1f)
                val eased = if (isActive && !reducedMotion) {
                    sqrt(amp.toDouble()).toFloat() * 0.92f + amp * 0.08f
                } else {
                    amp * 0.35f
                }
                val halfH = (minHalf + eased * (maxHalf - minHalf)).coerceAtLeast(minHalf)

                val x = i * (barWidth + gap) + gap / 2f
                val top = centerY - halfH
                val height = halfH * 2f

                val alpha = if (isActive) 0.72f + eased * 0.28f else 0.35f
                val brush = Brush.verticalGradient(
                    colors = listOf(
                        accent.copy(alpha = alpha),
                        deepTwilight.copy(alpha = alpha * 0.92f)
                    ),
                    startY = top,
                    endY = top + height
                )

                val corner = (barWidth / 2f).coerceAtMost(3.dp.toPx())
                drawRoundRect(
                    brush = brush,
                    topLeft = Offset(x, top),
                    size = Size(barWidth.coerceAtLeast(1.5f), height),
                    cornerRadius = CornerRadius(corner, corner)
                )

                if (isActive && eased > 0.45f) {
                    drawRoundRect(
                        color = muted,
                        topLeft = Offset(x, centerY - 0.5f),
                        size = Size(barWidth, 1f),
                        cornerRadius = CornerRadius(1f, 1f)
                    )
                }
            }
        }

        fun drawCircularSpectrum() {
            val barCount = bands.size
            val centerX = size.width / 2f
            val centerY = size.height / 2f
            val radius = min(size.width, size.height) / 2f - 6.dp.toPx()
            val innerRadius = radius * 0.35f
            val angleStep = (2 * PI) / barCount

            for (i in 0 until barCount) {
                val amp = bands[i].coerceIn(0f, 1f)
                val eased = if (isActive && !reducedMotion) {
                    sqrt(amp.toDouble()).toFloat() * 0.85f + amp * 0.15f
                } else {
                    amp * 0.25f
                }

                val angle = i * angleStep - PI / 2 // Start from top
                val outerR = innerRadius + eased * (radius - innerRadius)
                val x1 = (centerX + innerRadius * cos(angle)).toFloat()
                val y1 = (centerY + innerRadius * sin(angle)).toFloat()
                val x2 = (centerX + outerR * cos(angle)).toFloat()
                val y2 = (centerY + outerR * sin(angle)).toFloat()

                val alpha = if (isActive) 0.65f + eased * 0.35f else 0.3f
                val color = if (eased > 0.5f) accent.copy(alpha = alpha) else deepTwilight.copy(alpha = alpha * 0.8f)

                drawLine(
                    color = color,
                    start = Offset(x1, y1),
                    end = Offset(x2, y2),
                    strokeWidth = max(2f, (size.width / barCount * 0.7f).coerceAtLeast(2f)),
                    cap = StrokeCap.Round
                )

                // Center glow when active
                if (isActive && i == barCount / 2 && eased > 0.3f) {
                    drawCircle(
                        color = accent.copy(alpha = 0.15f + eased * 0.1f),
                        center = Offset(centerX, centerY),
                        radius = innerRadius * 0.6f
                    )
                }
            }
        }

        fun drawArcSpectrum() {
            val barCount = bands.size
            val centerX = size.width / 2f
            val centerY = size.height * 0.85f // Lower center for arc
            val maxRadius = min(size.width, size.height) * 0.7f
            val minRadius = maxRadius * 0.25f
            val arcAngle = (PI * 0.85f).toFloat() // ~153 degrees
            val angleStep = if (barCount > 1) arcAngle / (barCount - 1) else 0f

            for (i in 0 until barCount) {
                val amp = bands[i].coerceIn(0f, 1f)
                val eased = if (isActive && !reducedMotion) {
                    sqrt(amp.toDouble()).toFloat() * 0.9f + amp * 0.1f
                } else {
                    amp * 0.3f
                }

                val angle = -arcAngle / 2f + i * angleStep // Centered arc
                val radius = minRadius + eased * (maxRadius - minRadius)
                val x = (centerX + radius * cos(angle)).toFloat()
                val y = (centerY + radius * sin(angle)).toFloat()

                // Draw arc segment as thick line from inner to outer
                val innerR = minRadius * 0.6f
                val xInner = (centerX + innerR * cos(angle)).toFloat()
                val yInner = (centerY + innerR * sin(angle)).toFloat()

                val alpha = if (isActive) 0.7f + eased * 0.3f else 0.35f
                val color = Brush.horizontalGradient(
                    colors = listOf(
                        deepTwilight.copy(alpha = alpha * 0.7f),
                        accent.copy(alpha = alpha)
                    ),
                    startX = xInner,
                    endX = x
                )

                val strokeW = max(2.5f, (arcAngle * maxRadius / barCount * 0.9f).coerceAtLeast(2.5f))
                drawLine(
                    brush = color,
                    start = Offset(xInner, yInner),
                    end = Offset(x, y),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Round
                )
            }

            // Subtle base arc
            if (isActive) {
                val path = Path().apply {
                    moveTo(
                        (centerX + minRadius * 0.6f * cos(-arcAngle / 2f)).toFloat(),
                        (centerY + minRadius * 0.6f * sin(-arcAngle / 2f)).toFloat()
                    )
                    for (i in 0..barCount) {
                        val a = -arcAngle / 2f + i * angleStep
                        lineTo(
                            (centerX + minRadius * 0.6f * cos(a)).toFloat(),
                            (centerY + minRadius * 0.6f * sin(a)).toFloat()
                        )
                    }
                }
                drawPath(
                    path = path,
                    color = muted.copy(alpha = 0.15f),
                    style = Stroke(2.dp.toPx(), cap = StrokeCap.Round)
                )
            }
        }

        fun drawWaveform() {
            val barCount = bands.size
            val centerY = size.height / 2f
            val maxAmp = size.height * 0.42f

            // Create smooth path through band points
            val path = Path()
            val mirrorPath = Path()

            // Top half
            path.moveTo(0f, centerY)
            mirrorPath.moveTo(0f, centerY)

            for (i in 0 until barCount) {
                val amp = bands[i].coerceIn(0f, 1f)
                val eased = if (isActive && !reducedMotion) {
                    sqrt(amp.toDouble()).toFloat() * 0.88f + amp * 0.12f
                } else {
                    amp * 0.28f
                }
                val x = if (barCount > 1) (i / (barCount - 1).toFloat()) * size.width else size.width / 2f
                val yOffset = eased * maxAmp

                path.lineTo(x, centerY - yOffset)
                mirrorPath.lineTo(x, centerY + yOffset)
            }

            path.lineTo(size.width, centerY)
            mirrorPath.lineTo(size.width, centerY)
            path.close()
            mirrorPath.close()

            // Fill with gradient
            val fillAlpha = if (isActive) 0.35f else 0.12f
            drawPath(
                path = path,
                color = accent.copy(alpha = fillAlpha),
                style = Fill
            )
            drawPath(
                path = mirrorPath,
                color = deepTwilight.copy(alpha = fillAlpha * 0.7f),
                style = Fill
            )

            // Stroke outline
            val strokeAlpha = if (isActive) 0.8f else 0.4f
            drawPath(
                path = path,
                color = accent.copy(alpha = strokeAlpha),
                style = Stroke(1.5.dp.toPx())
            )
            drawPath(
                path = mirrorPath,
                color = deepTwilight.copy(alpha = strokeAlpha * 0.7f),
                style = Stroke(1.5.dp.toPx())
            )

            // Center line when idle
            if (!isActive) {
                drawLine(
                    color = muted,
                    start = Offset(0f, centerY),
                    end = Offset(size.width, centerY),
                    strokeWidth = 0.5.dp.toPx()
                )
            }
        }

        fun drawMinimalParticles() {
            val barCount = bands.size
            val particleCount = min(barCount * 2, 48)
            val centerX = size.width / 2f
            val centerY = size.height / 2f
            val maxRadius = min(size.width, size.height) * 0.4f

            // Calculate overall energy from bands
            var totalEnergy = 0f
            for (amp in bands) totalEnergy += amp
            val avgEnergy = (totalEnergy / barCount).coerceIn(0f, 1f)
            val easedEnergy = if (isActive && !reducedMotion) sqrt(avgEnergy.toDouble()).toFloat() else avgEnergy * 0.3f

            // Deterministic pseudo-random based on band data (no new allocations per frame)
            // We use band values as seeds for particle positions
            for (p in 0 until particleCount) {
                // Use band data to seed particle properties deterministically
                val bandIdx = p % barCount
                val amp = bands[bandIdx].coerceIn(0f, 1f)
                val seed = (amp * 1000).toInt() + p * 73 + bandIdx * 17

                // Pseudo-random angle and radius from seed
                val angle = ((seed * 137) % 1000) / 1000f * 2 * PI
                val baseRadius = maxRadius * 0.15f + (maxRadius * 0.85f) * (((seed * 211) % 1000) / 1000f)
                val radius = baseRadius * (0.3f + easedEnergy * 0.7f)

                val x = (centerX + radius * cos(angle)).toFloat()
                val y = (centerY + radius * sin(angle)).toFloat()

                // Particle size based on energy and band amplitude
                val particleSize = (1.5f + easedEnergy * 3.5f + amp * 2f).coerceIn(1f, 6f).dp.toPx()
                val particleAlpha = (0.25f + easedEnergy * 0.5f + amp * 0.25f).coerceIn(0.1f, 1f)

                val color = if (amp > 0.6f) accent.copy(alpha = particleAlpha) else deepTwilight.copy(alpha = particleAlpha * 0.7f)

                drawCircle(
                    color = color,
                    center = Offset(x, y),
                    radius = particleSize
                )
            }

            // Central pulse when active (suppressed in reduced motion)
            if (isActive && !reducedMotion && easedEnergy > 0.2f) {
                val pulseRadius = (8f + easedEnergy * 20f).dp.toPx()
                val pulseAlpha = (0.1f + easedEnergy * 0.2f).coerceIn(0.05f, 0.3f)
                drawCircle(
                    color = accent.copy(alpha = pulseAlpha),
                    center = Offset(centerX, centerY),
                    radius = pulseRadius
                )
            }
        }

        // Dispatch to selected mode
        when (mode) {
            VisualizerMode.SPECTRUM_BARS -> drawSpectrumBars()
            VisualizerMode.CIRCULAR_SPECTRUM -> drawCircularSpectrum()
            VisualizerMode.ARC_SPECTRUM -> drawArcSpectrum()
            VisualizerMode.WAVEFORM -> drawWaveform()
            VisualizerMode.MINIMAL_PARTICLES -> drawMinimalParticles()
        }
    }
}

/**
 * Backward-compatible overload accepting raw bands and active flag.
 */
@Composable
fun VisualizerCanvas(
    bands: FloatArray,
    isActive: Boolean,
    mode: VisualizerMode = VisualizerMode.SPECTRUM_BARS,
    modifier: Modifier = Modifier
) {
    VisualizerCanvas(
        visualizerStateProvider = { VisualizerState(bands = bands, isActive = isActive) },
        isPlaying = isActive,
        mode = mode,
        modifier = modifier
    )
}
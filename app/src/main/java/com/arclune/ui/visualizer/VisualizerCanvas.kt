package com.arclune.ui.visualizer

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import com.arclune.data.visualizer.FftProcessor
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

/** Terrain resample resolution for FREQUENCY_LANDSCAPE (matches scratch size). */
private const val LANDSCAPE_POINTS = 64

/**
 * ARCLUNE Visualizer V2 — five renderers over one shared analysis snapshot.
 *
 * 1. SPECTRUM_BARS — 24 log-band bars, per-band energy (not global amplitude).
 * 2. WAVEFORM — genuine recent PCM shape (128 samples, oldest→newest).
 * 3. SPECTROGRAM — scrolling time→frequency energy history (bounded 64 cols).
 * 4. FREQUENCY_LANDSCAPE — spectral terrain profile (bass = broad, treble = fine).
 * 5. AUDIO_HALO — compact radial spectrum (full artwork surround lives in
 *    [AudioHaloBox]; this strip fallback keeps settings previews meaningful).
 *
 * All modes consume [VisualizerState] from the shared PCM/FFT pipeline.
 * Render rate (display vsync) is independent of analysis rate (~60 Hz max):
 * this loop interpolates bands with a fast attack (≈25 ms) / release (≈120 ms)
 * so transients surface in 1–2 frames without the V1 double-smoothing trail.
 * Reduced-motion disables easing/pulse decoration but preserves data shape.
 */
@Composable
fun VisualizerCanvas(
    visualizerStateProvider: () -> VisualizerState,
    isPlaying: Boolean,
    mode: VisualizerMode = VisualizerMode.SPECTRUM_BARS,
    accentColor: Color? = null,
    modifier: Modifier = Modifier
) {
    val accent = accentColor ?: ArcluneTheme.colors.accent
    val deepTwilight = ArcluneTheme.colors.deepTwilight
    val muted = ArcluneTheme.colors.textMuted.copy(alpha = 0.22f)
    // Semantic visualizer ramp (theme-owned; no hardcoded palette).
    val vizLow = ArcluneTheme.colors.visualizerLow
    val vizMid = ArcluneTheme.colors.visualizerMid
    val vizHigh = ArcluneTheme.colors.visualizerHigh
    val vizPeak = ArcluneTheme.colors.visualizerPeak

    val reducedMotion = ArcluneTheme.isReducedMotion

    val renderBands = remember { FloatArray(VisualizerState.DEFAULT_BANDS) { 0f } }
    val targetBands = remember { FloatArray(VisualizerState.DEFAULT_BANDS) { 0f } }
    val renderWaveform = remember { FloatArray(VisualizerState.WAVEFORM_SIZE) { 0f } }
    // Bounded spectrogram history owned by the renderer (oldest→newest).
    val specHistory = remember { ArrayDeque<FloatArray>(FftProcessor.SPECTROGRAM_MAX_COLUMNS + 1) }
    val lastSeq = remember { longArrayOf(-1L) }
    // Reused draw scratch: rewound every frame, never reallocated, so the
    // 60–120 Hz draw loop creates no Path/FloatArray garbage. Visual output
    // is identical (same points, same paints, same order).
    val wavePath = remember { Path() }
    val waveFillPath = remember { Path() }
    val ridgePath = remember { Path() }
    val ridgeFillPath = remember { Path() }
    val peakScratchPath = remember { Path() }
    val terrainScratch = remember { FloatArray(LANDSCAPE_POINTS) }
    var frameTick by remember { mutableLongStateOf(0L) }

    LaunchedEffect(isPlaying, mode) {
        if (!isPlaying) {
            var decaying = true
            while (isActive && decaying) {
                withFrameNanos { frameTime ->
                    var anyNonZero = false
                    for (i in renderBands.indices) {
                        renderBands[i] = renderBands[i] * 0.78f
                        if (renderBands[i] > 0.005f) anyNonZero = true else renderBands[i] = 0f
                    }
                    for (i in renderWaveform.indices) {
                        renderWaveform[i] = renderWaveform[i] * 0.78f
                        if (kotlin.math.abs(renderWaveform[i]) > 0.004f) anyNonZero = true
                        else renderWaveform[i] = 0f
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
                val dt = if (lastFrameNanos == 0L) 16_000_000L
                else (frameNanos - lastFrameNanos).coerceIn(4_000_000L, 50_000_000L)
                lastFrameNanos = frameNanos

                val state = visualizerStateProvider()
                val srcBands = state.bands

                if (state.isActive && srcBands.isNotEmpty()) {
                    val len = minOf(srcBands.size, targetBands.size)
                    System.arraycopy(srcBands, 0, targetBands, 0, len)
                    // Waveform: direct copy preserves genuine signal shape (no EMA).
                    val wlen = minOf(state.waveform.size, renderWaveform.size)
                    System.arraycopy(state.waveform, 0, renderWaveform, 0, wlen)
                } else {
                    targetBands.fill(0f)
                    renderWaveform.fill(0f)
                }

                // Fast attack / moderate release — transients in ~25 ms, no 200 ms trail.
                val dtSec = dt / 1_000_000_000f
                val attackAlpha = (1f - kotlin.math.exp(-dtSec / 0.025f)).coerceIn(0f, 1f)
                val releaseAlpha = (1f - kotlin.math.exp(-dtSec / 0.12f)).coerceIn(0f, 1f)
                for (i in renderBands.indices) {
                    val target = targetBands[i]
                    val current = renderBands[i]
                    renderBands[i] = if (target > current) {
                        current + (target - current) * attackAlpha
                    } else {
                        current + (target - current) * releaseAlpha
                    }
                }

                // Spectrogram: exactly one column per new analysis frame, bounded.
                if (mode == VisualizerMode.SPECTROGRAM) {
                    if (state.frameSeq == 0L) {
                        if (specHistory.isNotEmpty()) specHistory.clear()
                        lastSeq[0] = 0L
                    } else if (state.frameSeq != lastSeq[0] && state.isActive) {
                        lastSeq[0] = state.frameSeq
                        specHistory.addLast(targetBands.clone())
                        while (specHistory.size > FftProcessor.SPECTROGRAM_MAX_COLUMNS) {
                            specHistory.removeFirst()
                        }
                    }
                }

                frameTick = frameNanos
            }
        }
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(if (mode == VisualizerMode.SPECTROGRAM) 96.dp else 56.dp)
    ) {
        @Suppress("UNUSED_EXPRESSION")
        frameTick // draw-phase invalidation dependency
        val state = visualizerStateProvider()
        val active = state.isActive && isPlaying
        val bands = renderBands
        if (bands.isEmpty()) return@Canvas

        fun easedBand(i: Int): Float {
            val amp = bands[i].coerceIn(0f, 1f)
            return if (active && !reducedMotion) {
                sqrt(amp.toDouble()).toFloat() * 0.92f + amp * 0.08f
            } else {
                amp * 0.35f
            }
        }

        fun drawSpectrumBars() {
            val barCount = bands.size
            val totalGapRatio = 0.28f
            val barWidth = size.width / barCount * (1f - totalGapRatio)
            val gap = size.width / barCount * totalGapRatio
            val centerY = size.height / 2f
            val maxHalf = (size.height - 4.dp.toPx()) / 2f
            val minHalf = 1.2.dp.toPx()

            for (i in 0 until barCount) {
                val eased = easedBand(i)
                val halfH = (minHalf + eased * (maxHalf - minHalf)).coerceAtLeast(minHalf)
                val x = i * (barWidth + gap) + gap / 2f
                val top = centerY - halfH
                val height = halfH * 2f
                val alpha = if (active) 0.80f + eased * 0.20f else 0.40f
                // Crimson ramp: bright crest → mid body (peak bars read clearly).
                val topColor = if (eased > 0.75f) vizPeak.copy(alpha = alpha) else vizHigh.copy(alpha = alpha)
                val brush = Brush.verticalGradient(
                    colors = listOf(
                        topColor,
                        vizMid.copy(alpha = alpha * 0.95f)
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
                if (active && eased > 0.45f) {
                    drawRoundRect(
                        color = muted,
                        topLeft = Offset(x, centerY - 0.5f),
                        size = Size(barWidth, 1f),
                        cornerRadius = CornerRadius(1f, 1f)
                    )
                }
            }
        }

        fun drawWaveform() {
            // Genuine PCM: oldest→newest across width, zero-centered.
            // Display gain 1.6× (visual only; DSP ring untouched) so normal
            // musical content reads clearly while silence stays silent.
            val n = renderWaveform.size
            if (n < 2) return
            val centerY = size.height / 2f
            val maxAmp = size.height * 0.46f
            val path = wavePath.apply { rewind() }
            for (i in 0 until n) {
                val x = i.toFloat() / (n - 1).toFloat() * size.width
                val sample = (renderWaveform[i] * 1.6f).coerceIn(-1f, 1f)
                val y = centerY - sample * maxAmp
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            // Soft fill under the line for legibility (restrained, not neon).
            val fillPath = waveFillPath.apply {
                rewind()
                addPath(path)
                lineTo(size.width, centerY)
                lineTo(0f, centerY)
                close()
            }
            drawPath(
                path = fillPath,
                color = vizMid.copy(alpha = if (active) 0.28f else 0.10f),
                style = Fill
            )
            drawPath(
                path = path,
                color = vizHigh.copy(alpha = if (active) 1f else 0.5f),
                style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
            )
            drawLine(
                color = muted.copy(alpha = 0.5f),
                start = Offset(0f, centerY),
                end = Offset(size.width, centerY),
                strokeWidth = 0.6.dp.toPx()
            )
        }

        fun drawSpectrogram() {
            val cols = specHistory.size
            val bandCount = bands.size
            if (cols == 0) {
                // Idle: visible dark-wine bed (never pure black) so the strip reads.
                drawRect(color = vizLow.copy(alpha = 0.55f))
                return
            }
            val colW = size.width / FftProcessor.SPECTROGRAM_MAX_COLUMNS
            // Newest at right: index 0 = oldest. Newest column gets a small
            // presence lift so time direction reads without glow.
            for (c in 0 until cols) {
                val col = specHistory[c]
                val isNewest = c == cols - 1
                val presenceLift = if (isNewest && active) 0.14f else 0f
                val x = size.width - (cols - c).toFloat() * colW
                val binH = size.height / bandCount
                for (b in 0 until bandCount) {
                    // Y: low freq at bottom (b=0 bottom) for musical readability.
                    val v = col.getOrElse(b) { 0f }.coerceIn(0f, 1f)
                    val y = size.height - (b + 1).toFloat() * binH
                    // Theme ramp: dark wine → crimson → bright → rose peak.
                    val color = when {
                        !active -> vizLow.copy(alpha = 0.45f + v * 0.20f)
                        v < 0.02f -> vizLow.copy(alpha = 0.60f)
                        v < 0.35f -> vizMid.copy(alpha = (0.55f + v * 1.1f + presenceLift).coerceAtMost(1f))
                        v < 0.7f -> vizHigh.copy(alpha = (0.60f + v * 0.5f + presenceLift).coerceAtMost(1f))
                        else -> vizPeak.copy(alpha = (0.70f + v * 0.3f + presenceLift).coerceAtMost(1f))
                    }
                    drawRect(
                        color = color,
                        topLeft = Offset(x, y),
                        size = Size(colW + 0.5f, binH + 0.5f)
                    )
                }
            }
            // "Now" edge marker — peak color, marks time direction.
            drawRect(
                color = vizPeak.copy(alpha = 0.85f),
                topLeft = Offset(size.width - 1.5f, 0f),
                size = Size(1.5f, size.height)
            )
        }

        fun drawFrequencyLandscape() {
            val bandCount = bands.size
            // Resample bands to a smooth 64-point terrain profile.
            val points = LANDSCAPE_POINTS
            val terrain = terrainScratch
            for (p in 0 until points) {
                val f = p.toFloat() / (points - 1).toFloat() * (bandCount - 1).toFloat()
                val lo = f.toInt().coerceIn(0, bandCount - 1)
                val hi = (lo + 1).coerceIn(0, bandCount - 1)
                val frac = f - lo
                val v = bands[lo] * (1f - frac) + bands[hi] * frac
                terrain[p] = if (active && !reducedMotion) {
                    sqrt(v.toDouble()).toFloat()
                } else {
                    v * 0.4f
                }.coerceIn(0f, 1f)
            }
            val baseY = size.height * 0.92f
            val maxH = size.height * 0.84f
            val ridge = ridgePath.apply { rewind() }
            val fill = ridgeFillPath.apply { rewind() }
            for (p in 0 until points) {
                val x = p.toFloat() / (points - 1).toFloat() * size.width
                // Bass (left) naturally broader via log bands; treble adds fine ripple.
                val y = baseY - terrain[p] * maxH
                if (p == 0) {
                    ridge.moveTo(x, y)
                    fill.moveTo(x, baseY)
                    fill.lineTo(x, y)
                } else {
                    ridge.lineTo(x, y)
                    fill.lineTo(x, y)
                }
            }
            fill.lineTo(size.width, baseY)
            fill.close()
            // Visible but restrained: mid→low translucent so shape reads on black.
            val fillBrush = Brush.verticalGradient(
                colors = listOf(
                    vizMid.copy(alpha = if (active) 0.58f else 0.20f),
                    vizLow.copy(alpha = if (active) 0.50f else 0.18f)
                ),
                startY = 0f,
                endY = baseY
            )
            drawPath(path = fill, brush = fillBrush, style = Fill)
            // Bright ridge + rose crest where terrain truly peaks.
            drawPath(
                path = ridge,
                color = vizHigh.copy(alpha = if (active) 1f else 0.55f),
                style = Stroke(width = 2.0.dp.toPx(), cap = StrokeCap.Round)
            )
            var peakStarted = false
            val peakPath = peakScratchPath.apply { rewind() }
            for (p in 0 until points) {
                if (terrain[p] > 0.70f) {
                    val x = p.toFloat() / (points - 1).toFloat() * size.width
                    val y = baseY - terrain[p] * maxH
                    if (!peakStarted) {
                        peakPath.moveTo(x, y)
                        peakStarted = true
                    } else {
                        peakPath.lineTo(x, y)
                    }
                } else {
                    peakStarted = false
                }
            }
            if (peakStarted || terrain.any { it > 0.70f }) {
                drawPath(
                    path = peakPath,
                    color = vizPeak.copy(alpha = if (active) 0.95f else 0.4f),
                    style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round)
                )
            }
            // Horizon baseline: dark wine anchor.
            drawLine(
                color = vizLow.copy(alpha = 0.9f),
                start = Offset(0f, baseY),
                end = Offset(size.width, baseY),
                strokeWidth = 1.0.dp.toPx()
            )
        }

        fun drawCompactHalo() {
            // Strip fallback for AUDIO_HALO: continuous mini-aura in the same
            // silhouette language as the artwork surround (no segmented bars).
            val inset = 5.dp.toPx()
            val rrLeft = inset
            val rrTop = inset
            val rrW = (size.width - inset * 2f).coerceAtLeast(1f)
            val rrH = (size.height - inset * 2f).coerceAtLeast(1f)
            val rrR = 10.dp.toPx().coerceAtMost(min(rrW, rrH) / 2f)
            var overall = 0f
            for (i in bands.indices) overall += bands[i].coerceIn(0f, 1f)
            overall /= bands.size.coerceAtLeast(1).toFloat()
            val glowAlpha = if (!active) 0.06f else (0.06f + overall * 0.20f).coerceAtMost(0.26f)
            drawRoundRect(
                color = vizMid.copy(alpha = glowAlpha),
                topLeft = Offset(rrLeft - 3.dp.toPx(), rrTop - 3.dp.toPx()),
                size = Size(rrW + 6.dp.toPx(), rrH + 6.dp.toPx()),
                cornerRadius = CornerRadius(rrR + 3.dp.toPx(), rrR + 3.dp.toPx()),
                style = Stroke(width = 5.dp.toPx())
            )
            drawRoundRect(
                color = vizMid.copy(alpha = if (active) 0.55f else 0.30f),
                topLeft = Offset(rrLeft, rrTop),
                size = Size(rrW, rrH),
                cornerRadius = CornerRadius(rrR, rrR),
                style = Stroke(width = 1.2.dp.toPx())
            )
            // Continuous breathing contour: smooth interpolation of the bands
            // around the perimeter (bass low, mids sides, highs top).
            val straightW = (rrW - 2f * rrR).coerceAtLeast(0f)
            val straightH = (rrH - 2f * rrR).coerceAtLeast(0f)
            val arcLen = (PI.toFloat() / 2f) * rrR
            val perimeter = (2f * straightW + 2f * straightH + 4f * arcLen).coerceAtLeast(1f)
            val cx = rrLeft + rrW / 2f
            val cy = rrTop + rrH / 2f
            fun pointAt(d: Float): Offset {
                var dist = ((d % perimeter) + perimeter) % perimeter
                if (dist < straightW) return Offset(rrLeft + rrR + dist, rrTop + rrH)
                dist -= straightW
                if (dist < arcLen) {
                    val a = (PI.toFloat() / 2f) * (1f - dist / arcLen.coerceAtLeast(1e-6f))
                    return Offset(rrLeft + rrW - rrR + rrR * cos(a), rrTop + rrH - rrR + rrR * sin(a))
                }
                dist -= arcLen
                if (dist < straightH) return Offset(rrLeft + rrW, rrTop + rrH - rrR - dist)
                dist -= straightH
                if (dist < arcLen) {
                    val a = -(PI.toFloat() / 2f) * (dist / arcLen.coerceAtLeast(1e-6f))
                    return Offset(rrLeft + rrW - rrR + rrR * cos(a), rrTop + rrR + rrR * sin(a))
                }
                dist -= arcLen
                if (dist < straightW) return Offset(rrLeft + rrW - rrR - dist, rrTop)
                dist -= straightW
                if (dist < arcLen) {
                    val a = -(PI.toFloat() / 2f) - (PI.toFloat() / 2f) * (dist / arcLen.coerceAtLeast(1e-6f))
                    return Offset(rrLeft + rrR + rrR * cos(a), rrTop + rrR + rrR * sin(a))
                }
                dist -= arcLen
                if (dist < straightH) return Offset(rrLeft, rrTop + rrR + dist)
                dist -= straightH
                val a = PI.toFloat() - (PI.toFloat() / 2f) * (dist / arcLen.coerceAtLeast(1e-6f))
                return Offset(rrLeft + rrR + rrR * cos(a), rrTop + rrH - rrR + rrR * sin(a))
            }
            val samples = 48
            val maxOut = 7.dp.toPx()
            val contour = Path()
            for (k in 0..samples) {
                val t = k.toFloat() / samples.toFloat()
                val fpos = (t * (bands.size - 1)).coerceIn(0f, (bands.size - 1).toFloat())
                val lo = fpos.toInt().coerceIn(0, bands.size - 1)
                val hi = (lo + 1).coerceIn(0, bands.size - 1)
                val frac = fpos - lo
                val v = bands[lo] * (1f - frac) + bands[hi] * frac
                val eased = if (active && !reducedMotion) sqrt(v.toDouble()).toFloat() else v * 0.35f
                val d = t * perimeter
                val p = pointAt(d)
                val dx = p.x - cx
                val dy = p.y - cy
                val len = sqrt(dx * dx + dy * dy).coerceAtLeast(1e-6f)
                val q = Offset(p.x + dx / len * eased * maxOut, p.y + dy / len * eased * maxOut)
                if (k == 0) contour.moveTo(q.x, q.y) else contour.lineTo(q.x, q.y)
            }
            contour.close()
            drawPath(
                path = contour,
                color = vizHigh.copy(alpha = if (active) 0.85f else 0.35f),
                style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
            )
        }

        when (mode) {
            VisualizerMode.SPECTRUM_BARS -> drawSpectrumBars()
            VisualizerMode.WAVEFORM -> drawWaveform()
            VisualizerMode.SPECTROGRAM -> drawSpectrogram()
            VisualizerMode.FREQUENCY_LANDSCAPE -> drawFrequencyLandscape()
            VisualizerMode.AUDIO_HALO -> drawCompactHalo()
        }
    }
}

/**
 * Backward-compatible overload accepting raw bands and active flag.
 * Waveform defaults to silence; energies derive from bands.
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

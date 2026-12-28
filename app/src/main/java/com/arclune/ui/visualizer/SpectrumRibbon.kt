package com.arclune.ui.visualizer

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.arclune.domain.visualizer.VisualizerState
import com.arclune.ui.theme.ArcluneTheme
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

/**
 * Shared Arclune Spectrum Design System across Full Player, MiniPlayer, and Home-Screen Widget.
 *
 * Visual language:
 * - capsule-ended vertical spectrum bars with natural frequency interpolation and outer-edge tapering
 * - played vs. unplayed tint progression anchored cleanly to the active song's artwork accent
 * - restrained idle resting contour when paused (converging smoothly and halting idle frame loops)
 * - genuine audio reactivity sourced exclusively from [VisualizerState] on Full Player & MiniPlayer,
 *   and discrete event-updated simplified snapshots on RemoteViews widgets.
 */
object SpectrumRibbonDesign {

    /**
     * Computes adaptive Full Player bar count based on available horizontal width in dp.
     */
    fun adaptiveFullPlayerBarCount(widthDp: Float): Int = when {
        widthDp < 280f -> 26
        widthDp < 360f -> 32
        widthDp < 460f -> 36
        else -> 42
    }

    /**
     * Returns true only when [bands] carries genuine non-zero audio energy above noise floor.
     * Prevents RemoteViews widgets from rendering a fabricated spectrum when PCM is silent or cleared.
     */
    fun hasMeaningfulSignal(bands: FloatArray?, threshold: Float = 0.012f): Boolean {
        if (bands == null || bands.isEmpty()) return false
        for (value in bands) {
            if (value > threshold) return true
        }
        return false
    }

    /**
     * Produces a natural resting harmonic silhouette when audio is paused or under reduced motion.
     */
    fun idleContour(barIndex: Int, barCount: Int): Float {
        if (barCount <= 1) return 0.14f
        val norm = barIndex.toFloat() / (barCount - 1).toFloat()
        val arch = sin(norm * PI).toFloat().coerceIn(0f, 1f)
        val ripple = 0.5f + 0.5f * sin(norm * PI * 3.0).toFloat()
        return (0.07f + 0.11f * arch + 0.05f * arch * ripple).coerceIn(0.05f, 0.28f)
    }

    /**
     * Smoothly linearly resamples the 24 log-spaced FFT bands across [outTargets] with a refined
     * arch taper so outer bars frame the scrubber gently instead of forming flat walls.
     */
    fun sampleAudioBands(
        sourceBands: FloatArray,
        outTargets: FloatArray,
        transientBoost: Float = 0f,
        barCount: Int = outTargets.size
    ) {
        val count = barCount.coerceIn(0, outTargets.size)
        if (count == 0) return
        if (sourceBands.isEmpty()) {
            for (i in 0 until count) {
                outTargets[i] = idleContour(i, count)
            }
            return
        }

        val srcLast = sourceBands.lastIndex
        val denom = (count - 1).coerceAtLeast(1).toFloat()
        val boost = 1f + transientBoost.coerceIn(0f, 1f) * 0.14f

        for (i in 0 until count) {
            val norm = i.toFloat() / denom
            // Soft arch weighting keeps center-band energy readable while tapering edges gracefully
            val edgeEnvelope = 0.42f + 0.58f * sin(norm * PI).toFloat().coerceIn(0f, 1f)
            val srcPos = norm * srcLast.toFloat()
            val idx0 = srcPos.toInt().coerceIn(0, srcLast)
            val idx1 = (idx0 + 1).coerceAtMost(srcLast)
            val frac = (srcPos - idx0).coerceIn(0f, 1f)
            val interpolated = sourceBands[idx0] + (sourceBands[idx1] - sourceBands[idx0]) * frac
            val idleFloor = idleContour(i, count) * 0.65f
            outTargets[i] = (idleFloor + interpolated * edgeEnvelope * boost).coerceIn(0.06f, 1.0f)
        }
    }

    /**
     * Advances a pre-allocated [renderBands] buffer one display frame toward active audio targets
     * or settles smoothly toward the static idle contour. Returns `true` if the animation loop
     * should keep advancing frames (when actively playing or still settling when paused).
     */
    fun stepBands(
        renderBands: FloatArray,
        scratchTargets: FloatArray,
        visualizerState: VisualizerState,
        isPlaying: Boolean,
        dtSec: Float,
        barCount: Int = renderBands.size
    ): Boolean {
        val count = barCount.coerceIn(0, minOf(renderBands.size, scratchTargets.size))
        if (count == 0) return false
        val activeAudio = isPlaying && visualizerState.isActive && visualizerState.bands.isNotEmpty()
        if (activeAudio) {
            sampleAudioBands(visualizerState.bands, scratchTargets, visualizerState.transientBoost, count)
            val attackAlpha = (1f - exp(-dtSec / 0.028f)).coerceIn(0f, 1f)
            val releaseAlpha = (1f - exp(-dtSec / 0.140f)).coerceIn(0f, 1f)
            for (i in 0 until count) {
                val target = scratchTargets[i]
                val current = renderBands[i]
                val alpha = if (target > current) attackAlpha else releaseAlpha
                renderBands[i] = current + (target - current) * alpha
            }
            return true
        } else {
            val settleAlpha = (1f - exp(-dtSec / 0.160f)).coerceIn(0f, 1f)
            var stillSettling = false
            for (i in 0 until count) {
                val idleTarget = idleContour(i, count)
                val current = renderBands[i]
                val diff = idleTarget - current
                if (abs(diff) <= 0.004f) {
                    renderBands[i] = idleTarget
                } else {
                    renderBands[i] = current + diff * settleAlpha
                    stillSettling = true
                }
            }
            return stillSettling
        }
    }

    /**
     * Resolves clean, restrained bar color without neon bloom: played/active bars blend subtly
     * toward white highlight with amplitude, while unplayed bars stay softly recessed.
     */
    fun barColor(
        isPlayed: Boolean,
        magnitude: Float,
        accentColor: Color,
        unplayedColor: Color
    ): Color {
        if (!isPlayed) {
            val subtleAlpha = (unplayedColor.alpha * (0.75f + magnitude * 0.45f)).coerceIn(0.14f, 0.36f)
            return unplayedColor.copy(alpha = subtleAlpha)
        }
        val tipTint = lerp(accentColor, Color.White, (magnitude * 0.24f).coerceIn(0f, 0.24f))
        val alpha = (0.58f + magnitude * 0.34f).coerceIn(0.55f, 0.92f)
        return tipTint.copy(alpha = alpha)
    }

    /**
     * Renders the symmetrical dual-spectrum ribbon surrounding the Full Player scrubber track.
     * Separated cleanly from the central seek track by [trackGapPx] above and below so the
     * scrub rail and thumb always stay crisp and visually dominant.
     */
    fun DrawScope.drawDualSpectrumAroundTrack(
        renderBands: FloatArray,
        barCount: Int = renderBands.size,
        isReducedMotion: Boolean = false,
        thumbX: Float,
        centerY: Float,
        accentColor: Color,
        unplayedColor: Color,
        trackGapPx: Float,
        maxWingHeightPx: Float
    ) {
        val count = barCount.coerceIn(0, renderBands.size)
        if (count <= 0 || size.width <= 0f) return

        val slotWidth = size.width / count.toFloat()
        val barWidth = (slotWidth * 0.46f).coerceIn(1.8.dp.toPx(), 3.6.dp.toPx())
        val minTipHeight = 1.6.dp.toPx()
        val upperBaseY = centerY - trackGapPx
        val lowerBaseY = centerY + trackGapPx

        for (i in 0 until count) {
            val mag = if (isReducedMotion) {
                idleContour(i, count)
            } else {
                renderBands[i].coerceIn(0.05f, 1f)
            }
            val upperHeight = (mag * maxWingHeightPx).coerceIn(minTipHeight, maxWingHeightPx)
            val lowerHeight = (upperHeight * 0.88f).coerceAtLeast(minTipHeight)
            val barX = i * slotWidth + slotWidth * 0.5f
            val isPlayed = barX <= thumbX
            val color = barColor(
                isPlayed = isPlayed,
                magnitude = mag,
                accentColor = accentColor,
                unplayedColor = unplayedColor
            )

            // Upper wing above track
            drawLine(
                color = color,
                start = Offset(barX, upperBaseY),
                end = Offset(barX, upperBaseY - upperHeight),
                strokeWidth = barWidth,
                cap = StrokeCap.Round
            )
            // Symmetrical lower reflection wing below track
            drawLine(
                color = color.copy(alpha = color.alpha * 0.82f),
                start = Offset(barX, lowerBaseY),
                end = Offset(barX, lowerBaseY + lowerHeight),
                strokeWidth = barWidth,
                cap = StrokeCap.Round
            )
        }
    }

    /**
     * Renders a compact software bitmap of the shared spectrum contour for Home-Screen AppWidget
     * RemoteViews. Intended solely for discrete playback-state updates (never periodic/live FPS).
     */
    fun renderWidgetSpectrumBitmap(
        widthPx: Int,
        heightPx: Int,
        barCount: Int,
        bands: FloatArray?,
        isPlaying: Boolean,
        progressFraction: Float,
        accentArgb: Int,
        unplayedArgb: Int
    ): Bitmap {
        val safeW = widthPx.coerceAtLeast(32)
        val safeH = heightPx.coerceAtLeast(8)
        val bitmap = Bitmap.createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }

        val count = barCount.coerceAtLeast(8)
        val sampled = FloatArray(count)
        val hasAudio = isPlaying && hasMeaningfulSignal(bands)
        if (hasAudio) {
            sampleAudioBands(bands!!, sampled, transientBoost = 0f)
        } else {
            // Do not fabricate peaks/waves when paused or without genuine PCM data: flat restrained baseline.
            sampled.fill(0.08f)
        }

        val slotW = safeW.toFloat() / count.toFloat()
        val barW = (slotW * 0.48f).coerceIn(2f, slotW * 0.65f)
        val radius = barW / 2f
        val centerY = safeH / 2f
        val maxHalf = (safeH * 0.44f).coerceAtLeast(2f)
        val minHalf = (safeH * 0.10f).coerceAtLeast(1.2f)
        val rect = RectF()
        val accentCompose = Color(accentArgb)
        val unplayedCompose = Color(unplayedArgb)
        val effectiveProgress = progressFraction.coerceIn(0f, 1f)
        val thumbX = effectiveProgress * safeW.toFloat()
        // At track start (progress ~0), avoid washing the entire strip into dim unplayed grey.
        val treatAllActiveAsTinted = hasAudio && effectiveProgress <= 0.02f
        val upcomingContourTint = lerp(unplayedCompose, accentCompose, 0.35f)

        for (i in 0 until count) {
            val mag = sampled[i].coerceIn(0.06f, 1f)
            val halfH = if (hasAudio) {
                (mag * maxHalf).coerceIn(minHalf, maxHalf)
            } else {
                minHalf
            }
            val cx = i * slotW + slotW * 0.5f
            val isPlayed = hasAudio && (treatAllActiveAsTinted || cx <= thumbX)
            val resolvedUnplayed = if (hasAudio) upcomingContourTint else unplayedCompose
            paint.color = barColor(
                isPlayed = isPlayed,
                magnitude = mag,
                accentColor = accentCompose,
                unplayedColor = resolvedUnplayed
            ).toArgb()
            rect.set(cx - barW / 2f, centerY - halfH, cx + barW / 2f, centerY + halfH)
            canvas.drawRoundRect(rect, radius, radius, paint)
        }

        return bitmap
    }
}

/**
 * Compact audio-reactive spectrum indicator designed specifically for the MiniPlayer row.
 * Uses the shared [SpectrumRibbonDesign] curve and accent language with restrained amplitude
 * and automatic frame-loop shutdown whenever hidden, paused (after settling), or under reduced motion.
 */
@Composable
fun CompactMiniPlayerSpectrum(
    visualizerStateProvider: () -> VisualizerState,
    isPlaying: Boolean,
    isVisible: Boolean,
    isEnabled: Boolean,
    accentColor: Color,
    barCount: Int = 12,
    width: Dp = 38.dp,
    height: Dp = 20.dp,
    modifier: Modifier = Modifier
) {
    if (!isEnabled) return

    val isReducedMotion = ArcluneTheme.isReducedMotion
    val unplayedBase = ArcluneTheme.colors.textMuted.copy(alpha = 0.28f)
    val renderBands = remember(barCount) {
        FloatArray(barCount) { idx -> SpectrumRibbonDesign.idleContour(idx, barCount) }
    }
    val scratchTargets = remember(barCount) { FloatArray(barCount) }
    var frameTick by remember { mutableLongStateOf(0L) }

    LaunchedEffect(isPlaying, isVisible, isReducedMotion, barCount) {
        if (!isVisible) return@LaunchedEffect
        if (isReducedMotion) {
            for (i in 0 until barCount) {
                renderBands[i] = SpectrumRibbonDesign.idleContour(i, barCount)
            }
            frameTick = frameTick + 1L
            return@LaunchedEffect
        }

        var lastNs = 0L
        var keepRunning = true
        while (isActive && keepRunning) {
            withFrameNanos { frameNanos ->
                val dt = if (lastNs == 0L) 16_000_000L
                else (frameNanos - lastNs).coerceIn(4_000_000L, 50_000_000L)
                lastNs = frameNanos
                keepRunning = SpectrumRibbonDesign.stepBands(
                    renderBands = renderBands,
                    scratchTargets = scratchTargets,
                    visualizerState = visualizerStateProvider(),
                    isPlaying = isPlaying,
                    dtSec = dt / 1_000_000_000f
                )
                frameTick = frameNanos
            }
        }
    }

    Canvas(
        modifier = modifier
            .width(width)
            .height(height)
    ) {
        val _tick = frameTick
        val slotW = size.width / barCount.toFloat()
        val barW = (slotW * 0.46f).coerceIn(1.5.dp.toPx(), 2.6.dp.toPx())
        val centerY = size.height / 2f
        val maxHalf = (size.height * 0.42f)
        val minHalf = 1.6.dp.toPx()

        for (i in 0 until barCount) {
            val mag = if (isReducedMotion) {
                SpectrumRibbonDesign.idleContour(i, barCount)
            } else {
                renderBands[i].coerceIn(0.06f, 1f)
            }
            // Restrain MiniPlayer amplitude gently so it breathes subtly while browsing
            val scaledMag = (mag * 0.85f).coerceIn(0.06f, 0.88f)
            val halfH = (scaledMag * maxHalf).coerceIn(minHalf, maxHalf)
            val x = i * slotW + slotW * 0.5f
            val color = SpectrumRibbonDesign.barColor(
                isPlayed = true,
                magnitude = scaledMag,
                accentColor = accentColor,
                unplayedColor = unplayedBase
            )
            drawLine(
                color = color,
                start = Offset(x, centerY - halfH),
                end = Offset(x, centerY + halfH),
                strokeWidth = barW,
                cap = StrokeCap.Round
            )
        }
    }
}

package com.arclune.ui.visualizer

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.arclune.domain.visualizer.VisualizerState
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.theme.ArcluneThemeVariant
import kotlinx.coroutines.isActive
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * Result of advancing the MiniPlayer artwork halo state by one frame.
 */
data class MiniPlayerHaloStep(
    val nextEnergy: Float,
    val nextTransient: Float,
    val keepRunning: Boolean
)

/**
 * Pure visual parameters computed from audio state for [MiniPlayerArtworkHalo].
 * Expansion stays restrained in 3.0–6.5dp so the artwork remains dominant and unclipped.
 */
data class MiniPlayerHaloVisualSpec(
    val expansionDp: Float,
    val outerGlowAlpha: Float,
    val innerGlowAlpha: Float,
    val rimAlpha: Float,
    val highlightMix: Float
)

/**
 * Advances smoothed energy and transient values toward shared [VisualizerState] audio levels,
 * settling smoothly to zero when playback pauses or signal stops.
 */
fun stepMiniPlayerHalo(
    currentEnergy: Float,
    currentTransient: Float,
    visualizerState: VisualizerState,
    isPlaying: Boolean,
    dtSec: Float
): MiniPlayerHaloStep {
    val safeDt = dtSec.coerceIn(0.001f, 0.050f)
    val hasActiveAudio = isPlaying &&
        visualizerState.isActive &&
        (visualizerState.overallEnergy > 0.004f ||
            visualizerState.bassEnergy > 0.004f ||
            visualizerState.transientBoost > 0.004f ||
            SpectrumRibbonDesign.hasMeaningfulSignal(visualizerState.bands, threshold = 0.004f))

    if (hasActiveAudio) {
        val rawCombined = (visualizerState.overallEnergy * 0.62f + visualizerState.bassEnergy * 0.38f)
            .coerceIn(0f, 1f)
        val curvedEnergy = sqrt(rawCombined.toDouble()).toFloat().coerceIn(0f, 1f)
        val targetTransient = visualizerState.transientBoost.coerceIn(0f, 1f)

        val atk = (1f - exp(-safeDt / 0.038f)).coerceIn(0f, 1f)
        val rel = (1f - exp(-safeDt / 0.175f)).coerceIn(0f, 1f)
        val tAtk = (1f - exp(-safeDt / 0.028f)).coerceIn(0f, 1f)
        val tRel = (1f - exp(-safeDt / 0.150f)).coerceIn(0f, 1f)

        val nextEnergy = currentEnergy + (curvedEnergy - currentEnergy) *
            if (curvedEnergy > currentEnergy) atk else rel
        val nextTransient = currentTransient + (targetTransient - currentTransient) *
            if (targetTransient > currentTransient) tAtk else tRel

        return MiniPlayerHaloStep(
            nextEnergy = nextEnergy.coerceIn(0f, 1f),
            nextTransient = nextTransient.coerceIn(0f, 1f),
            keepRunning = true
        )
    }

    if (isPlaying) {
        // Playing with silent buffer / track start transition: decay smoothly toward zero,
        // keeping loop alive while active playback can emit new buffers at any moment.
        val silentRel = (1f - exp(-safeDt / 0.180f)).coerceIn(0f, 1f)
        val nextEnergy = (currentEnergy * (1f - silentRel)).let { if (it <= 0.004f) 0f else it }
        val nextTransient = (currentTransient * (1f - silentRel)).let { if (it <= 0.004f) 0f else it }
        return MiniPlayerHaloStep(
            nextEnergy = nextEnergy,
            nextTransient = nextTransient,
            keepRunning = true
        )
    }

    // Paused / stopped: settle gracefully and stop the vsync loop once converged.
    val pauseRel = (1f - exp(-safeDt / 0.135f)).coerceIn(0f, 1f)
    val nextEnergy = (currentEnergy * (1f - pauseRel)).let { if (it <= 0.004f) 0f else it }
    val nextTransient = (currentTransient * (1f - pauseRel)).let { if (it <= 0.004f) 0f else it }
    return MiniPlayerHaloStep(
        nextEnergy = nextEnergy,
        nextTransient = nextTransient,
        keepRunning = nextEnergy > 0f || nextTransient > 0f
    )
}

/**
 * Maps current halo scalars + lifecycle/accessibility gates to restrained outward expansion and alpha.
 */
fun resolveMiniPlayerHaloVisualSpec(
    energy: Float,
    transient: Float,
    isEnabled: Boolean,
    isPlaying: Boolean,
    isReducedMotion: Boolean
): MiniPlayerHaloVisualSpec {
    if (!isEnabled) {
        return MiniPlayerHaloVisualSpec(0f, 0f, 0f, 0f, 0f)
    }
    if (isReducedMotion) {
        return if (isPlaying) {
            MiniPlayerHaloVisualSpec(
                expansionDp = 3.5f,
                outerGlowAlpha = 0.14f,
                innerGlowAlpha = 0.20f,
                rimAlpha = 0.26f,
                highlightMix = 0f
            )
        } else {
            MiniPlayerHaloVisualSpec(0f, 0f, 0f, 0f, 0f)
        }
    }

    val clampedEnergy = energy.coerceIn(0f, 1f)
    val clampedTransient = transient.coerceIn(0f, 1f)
    val settled = !isPlaying && clampedEnergy <= 0.004f && clampedTransient <= 0.004f
    if (settled) {
        return MiniPlayerHaloVisualSpec(0f, 0f, 0f, 0f, 0f)
    }

    val intensity = (clampedEnergy * 0.78f + clampedTransient * 0.22f).coerceIn(0f, 1f)
    val activityFloor = if (isPlaying) 1f else (intensity / 0.18f).coerceIn(0f, 1f)
    val expansionDp = (3.0f + intensity * 2.5f).coerceIn(3.0f, 5.5f)
    val outerGlowAlpha = ((0.06f + clampedEnergy * 0.14f + clampedTransient * 0.05f) * activityFloor)
        .coerceIn(0f, 0.25f)
    val innerGlowAlpha = ((0.11f + clampedEnergy * 0.18f + clampedTransient * 0.07f) * activityFloor)
        .coerceIn(0f, 0.36f)
    val rimAlpha = ((0.16f + clampedEnergy * 0.22f + clampedTransient * 0.10f) * activityFloor)
        .coerceIn(0f, 0.44f)
    val highlightMix = (intensity * 0.20f).coerceIn(0f, 0.20f)

    return MiniPlayerHaloVisualSpec(
        expansionDp = expansionDp,
        outerGlowAlpha = outerGlowAlpha,
        innerGlowAlpha = innerGlowAlpha,
        rimAlpha = rimAlpha,
        highlightMix = highlightMix
    )
}

/**
 * Resolves harmonious halo colors from the active song's artwork accent while ensuring contrast
 * across Crimson (dark graphite), Frutiger Aero, and Editorial Modern / Sketch (light paper).
 */
fun resolveMiniPlayerHaloColors(
    accentColor: Color,
    fallbackAccent: Color,
    isLightSurface: Boolean
): Pair<Color, Color> {
    val base = if (accentColor == Color.Unspecified || accentColor.alpha <= 0.01f) {
        fallbackAccent
    } else {
        accentColor
    }
    if (!isLightSurface) {
        return base to lerp(base, Color.White, 0.16f)
    }
    // Light paper / glass surfaces wash out ultra-bright whites or pale pastels: anchor toward ink/fallback.
    val lum = base.luminance()
    val anchoredGlow = if (lum > 0.65f) lerp(base, fallbackAccent, 0.55f) else base
    val anchoredRim = lerp(anchoredGlow, Color(0xFF1A1815), 0.28f)
    return anchoredGlow to anchoredRim
}

/**
 * Subtle audio-reactive artwork halo for the MiniPlayer.
 *
 * Wraps the album artwork cleanly without displacing metadata or transport controls, reading
 * shared [VisualizerState] frames directly inside [Canvas] draw invalidation so composition does
 * not re-run per frame. Halts its frame loop automatically whenever hidden, paused & settled,
 * disabled, or under reduced motion.
 */
@Composable
fun MiniPlayerArtworkHalo(
    visualizerStateProvider: () -> VisualizerState,
    isPlaying: Boolean,
    isVisible: Boolean,
    isEnabled: Boolean,
    accentColor: Color,
    cornerRadius: Dp = 8.dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val isReducedMotion = ArcluneTheme.isReducedMotion
    val isLightSurface = !ArcluneTheme.config.darkTheme ||
        ArcluneTheme.config.variant == ArcluneThemeVariant.SKETCH
    val fallbackAccent = ArcluneTheme.colors.accent

    val (glowBase, rimBase) = remember(accentColor, fallbackAccent, isLightSurface) {
        resolveMiniPlayerHaloColors(
            accentColor = accentColor,
            fallbackAccent = fallbackAccent,
            isLightSurface = isLightSurface
        )
    }

    // Reused scalar state array avoids per-frame allocations inside the vsync loop.
    val smoothedState = remember { FloatArray(2) }
    var frameTick by remember { mutableLongStateOf(0L) }

    LaunchedEffect(isPlaying, isVisible, isEnabled, isReducedMotion) {
        if (!isEnabled || !isVisible) {
            smoothedState[0] = 0f
            smoothedState[1] = 0f
            return@LaunchedEffect
        }
        if (isReducedMotion) {
            smoothedState[0] = if (isPlaying) 0.25f else 0f
            smoothedState[1] = 0f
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
                val step = stepMiniPlayerHalo(
                    currentEnergy = smoothedState[0],
                    currentTransient = smoothedState[1],
                    visualizerState = visualizerStateProvider(),
                    isPlaying = isPlaying,
                    dtSec = dt / 1_000_000_000f
                )
                smoothedState[0] = step.nextEnergy
                smoothedState[1] = step.nextTransient
                keepRunning = step.keepRunning
                frameTick = frameNanos
            }
        }
    }

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        if (isEnabled && isVisible) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                @Suppress("UNUSED_EXPRESSION")
                frameTick

                val spec = resolveMiniPlayerHaloVisualSpec(
                    energy = smoothedState[0],
                    transient = smoothedState[1],
                    isEnabled = isEnabled,
                    isPlaying = isPlaying,
                    isReducedMotion = isReducedMotion
                )
                if (spec.expansionDp <= 0f || (spec.outerGlowAlpha <= 0f && spec.rimAlpha <= 0f)) {
                    return@Canvas
                }

                val outerOutset = spec.expansionDp.dp.toPx()
                val innerOutset = (outerOutset * 0.55f).coerceAtLeast(1.5.dp.toPx())
                val baseCornerPx = cornerRadius.toPx()

                val dynamicGlow = if (spec.highlightMix > 0f && !isLightSurface) {
                    lerp(glowBase, Color.White, spec.highlightMix)
                } else {
                    glowBase
                }

                // 1. Soft outer atmospheric feather (reaches 3.0–6.5dp outward cleanly)
                drawRoundRect(
                    color = dynamicGlow.copy(alpha = spec.outerGlowAlpha),
                    topLeft = Offset(-outerOutset, -outerOutset),
                    size = Size(size.width + outerOutset * 2f, size.height + outerOutset * 2f),
                    cornerRadius = CornerRadius(baseCornerPx + outerOutset, baseCornerPx + outerOutset)
                )

                // 2. Closer mid-intensity bloom hugging artwork corners
                drawRoundRect(
                    color = dynamicGlow.copy(alpha = spec.innerGlowAlpha),
                    topLeft = Offset(-innerOutset, -innerOutset),
                    size = Size(size.width + innerOutset * 2f, size.height + innerOutset * 2f),
                    cornerRadius = CornerRadius(baseCornerPx + innerOutset, baseCornerPx + innerOutset)
                )

                // 3. Delicate luminance perimeter anchor around the cover edge
                val rimOutset = 1.0.dp.toPx()
                drawRoundRect(
                    color = rimBase.copy(alpha = spec.rimAlpha),
                    topLeft = Offset(-rimOutset, -rimOutset),
                    size = Size(size.width + rimOutset * 2f, size.height + rimOutset * 2f),
                    cornerRadius = CornerRadius(baseCornerPx + rimOutset, baseCornerPx + rimOutset),
                    style = Stroke(width = 1.1.dp.toPx())
                )
            }
        }
        content()
    }
}

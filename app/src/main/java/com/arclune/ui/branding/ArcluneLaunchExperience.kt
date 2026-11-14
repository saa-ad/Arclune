package com.arclune.ui.branding

import android.util.Log
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arclune.ui.theme.ArcluneTheme
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * ARCLUNE — Sequential Cinematic Launch Experience and Home-Ready Handoff.
 *
 * State Machine Sequence:
 * PHASE A — Planetary Rise (0–1150ms): Planet visibly and continuously rises from below bottom edge to settled horizon; brand resolves with planetary motion
 * PHASE B — Final Planetary Frame (1150–1450ms): Wordmark and tagline resolve into complete planetary brand lockup
 * PHASE C — Hold for Home Readiness (at 1450ms): If Home is still loading, holds final planetary frame stably
 * PHASE D — Complete Bottom-to-Top Home Handoff (350ms): Crimson atmosphere expands upward revealing ready Home
 * PHASE E — Completed: Overlay unmounts ONLY when handoffProgress reaches 1f
 *
 * The overlay carries planetary branding only (symbol, wordmark, tagline).
 * No tip text belongs in this cinematic: the Android starting window owns
 * the static branded mark shown before Compose starts.
 *
 * Invariants:
 * - Runs EXACTLY ONCE per cold launch (persisted via rememberSaveable)
 * - planetRiseStarted happens before planetRiseCompleted
 * - planetRiseCompleted happens before handoffStarted
 * - handoffStarted happens before handoffCompleted
 * - handoffCompleted happens before launchOverlayUnmounted
 * - isHomeReady only gates Phase C -> Phase D and never alters Phase A or Phase B
 */
@Composable
fun ArcluneLaunchExperience(
    modifier: Modifier = Modifier,
    isReducedMotion: Boolean = ArcluneTheme.isReducedMotion,
    isHomeReady: Boolean = true,
    onLaunchComplete: () -> Unit = {},
    content: @Composable () -> Unit
) {
    // True once the entire handoff is complete and overlay is discarded.
    // Use rememberSaveable so it persists across recompositions, avoiding repeated restarts.
    var isLaunchCompleted by rememberSaveable { mutableStateOf(false) }

    // If launch already completed, render content directly
    if (isLaunchCompleted) {
        content()
        return
    }

    // Safely capture dynamic parameter updates inside the long-lived coroutine scope
    val currentIsHomeReady by rememberUpdatedState(isHomeReady)

    // Monotonic launch timeline [0f..1450f]
    val launchTimeline = remember { Animatable(if (isReducedMotion) 1450f else 0f) }

    // Final handoff transition progress [0f..1f]
    val handoffAnim = remember { Animatable(0f) }

    // Reused draw scratch: rewound every frame, never reallocated during the
    // one-shot cinematic. Geometry output is identical (same points rebuilt
    // from the same animated horizon each draw).
    val planetPath = remember { Path() }
    val rimPath = remember { Path() }

    // Sequential cinematic execution — runs once per cold launch
    LaunchedEffect(Unit) {
        if (isLaunchCompleted) return@LaunchedEffect

        if (isReducedMotion) {
            launchTimeline.snapTo(1450f)

            // Wait for Home readiness if necessary
            if (!currentIsHomeReady) {
                withTimeoutOrNull(2000) {
                    snapshotFlow { currentIsHomeReady }
                        .filter { it }
                        .first()
                }
            }

            // Reduced motion handoff (instant snap)
            handoffAnim.snapTo(1f)
            isLaunchCompleted = true
            onLaunchComplete()
            return@LaunchedEffect
        }

        // NORMAL MOTION:
        // Continuous, unblocked cinematic timeline: 0 to 1450ms
        // Planet rises immediately -> Brand resolves with planetary motion -> Complete brand resolves
        Log.d("ArcluneLaunch", "Starting 1450ms cinematic opening")
        launchTimeline.animateTo(
            targetValue = 1450f,
            animationSpec = tween(durationMillis = 1450, easing = LinearEasing)
        )
        Log.d("ArcluneLaunch", "Cinematic 1450ms complete. isHomeReady=$currentIsHomeReady")

        // PHASE C: Wait for Home Readiness if necessary
        // Holds final complete planetary composition calmly if Home is not ready
        if (!currentIsHomeReady) {
            Log.d("ArcluneLaunch", "Holding final planetary frame until Home is ready")
            withTimeoutOrNull(3000) {
                snapshotFlow { currentIsHomeReady }
                    .filter { it }
                    .first()
            }
        }

        // PHASE D: Complete Bottom -> Top Home Handoff (full 350ms duration)
        Log.d("ArcluneLaunch", "Starting 350ms bottom-to-top atmospheric handoff")
        handoffAnim.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 350, easing = FastOutSlowInEasing)
        )

        // PHASE E: Completed
        // Overlay unmounts ONLY when handoffProgress reaches 1f
        Log.d("ArcluneLaunch", "Handoff complete (100%). Launch overlay unmounted.")
        isLaunchCompleted = true
        onLaunchComplete()
    }

    val t = launchTimeline.value

    // Continuous motion and appearance curves derived from the monotonic timeline
    val planetEasing = remember { CubicBezierEasing(0.22f, 0.05f, 0.20f, 1.0f) }
    val rawPlanetProgress = (t / 1150f).coerceIn(0f, 1f)
    val planetProgress = if (isReducedMotion) 1f else planetEasing.transform(rawPlanetProgress)

    val handoffProgress = handoffAnim.value
    val easedHandoff = FastOutSlowInEasing.transform(handoffProgress)

    Box(modifier = modifier.fillMaxSize()) {
        // LAYER 1: Home content underneath.
        // Rendered/composed unconditionally from t=0 so all states, ViewModel data,
        // and layouts are pre-composed and ready before exposure.
        Box(modifier = Modifier.fillMaxSize()) {
            content()
        }

        // LAYER 2: Launch overlay above Home.
        // Controls visual exposure; stays fully rendered until handoff reaches 1f.
        if (!isLaunchCompleted) {
            val atmosphereAlpha = (t / 450f).coerceIn(0f, 1f)

            // Brand resolution alphas:
            // Symbol resolves during the planetary rise (150–500ms)
            // as part of the planetary composition, never as a standalone logo phase
            val symbolAlpha = ((t - 150f) / 350f).coerceIn(0f, 1f)
            val wordmarkAlpha = ((t - 1000f) / 400f).coerceIn(0f, 1f)
            val taglineAlpha = ((t - 1100f) / 350f).coerceIn(0f, 1f)

            // Brand dissolves as handoff progresses
            val brandContainerAlpha = (1f - easedHandoff).coerceIn(0f, 1f)

            // Overlay layer container
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        // Absorb touch events during launch so background is not interacted with prematurely
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent()
                            }
                        }
                    }
                    .graphicsLayer {
                        // Dissolve overlay container smoothly into underlying matching Home atmosphere
                        alpha = (1f - (easedHandoff * 0.95f)).coerceIn(0f, 1f)
                    }
            ) {
                // A. Cinematic Planetary Environment Canvas
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height

                    // Background foundation
                    drawRect(color = ArcluneBrandTokens.Midnight)

                    // Convex curvature depth for planetary horizon
                    val curveDepth = h * 0.042f

                    // Calculate horizon Y:
                    // Starts just below bottom edge (h + curveDepth), visibly rises from the bottom,
                    // and settles at lower ~36% (0.64 * h) per approved specifications
                    val startY = h + curveDepth
                    val settledY = h * 0.64f
                    val currentHorizonY = startY + (settledY - startY) * planetProgress

                    // 1. Atmospheric crimson glow
                    // Radiates from the horizon curve upwards.
                    // Expands upward (BOTTOM -> TOP) during handoff.
                    val bloomCenterY = currentHorizonY - (h * 0.15f * easedHandoff)
                    val bloomRadius = (w * 0.95f) + (w * 0.6f * easedHandoff)
                    val bloomAlpha = atmosphereAlpha * (1f - (0.45f * easedHandoff))

                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                ArcluneBrandTokens.Crimson.copy(alpha = 0.46f * bloomAlpha),
                                ArcluneBrandTokens.DeepCrimson.copy(alpha = 0.28f * bloomAlpha),
                                Color.Transparent
                            ),
                            center = Offset(w / 2f, bloomCenterY),
                            radius = bloomRadius
                        )
                    )

                    // 2. Upward gradient sweep during handoff (BOTTOM -> TOP)
                    if (easedHandoff > 0.01f) {
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    ArcluneBrandTokens.DeepCrimson.copy(alpha = 0.32f * easedHandoff),
                                    ArcluneBrandTokens.Crimson.copy(alpha = 0.20f * easedHandoff)
                                ),
                                startY = 0f,
                                endY = h
                            )
                        )
                    }

                    // 3. Planetary Silhouette
                    // Dark body below the curved horizon line.
                    val planetAlpha = (1f - easedHandoff).coerceIn(0f, 1f)
                    if (planetAlpha > 0.01f && currentHorizonY < h + curveDepth) {
                        planetPath.rewind()
                        planetPath.apply {
                            moveTo(0f, currentHorizonY + curveDepth)
                            quadraticTo(w / 2f, currentHorizonY, w, currentHorizonY + curveDepth)
                            lineTo(w, h)
                            lineTo(0f, h)
                            close()
                        }
                        drawPath(
                            path = planetPath,
                            color = ArcluneBrandTokens.Midnight.copy(alpha = planetAlpha),
                            style = Fill
                        )

                        // 4. Luminous Crimson Horizon Rim
                        rimPath.rewind()
                        rimPath.apply {
                            moveTo(0f, currentHorizonY + curveDepth)
                            quadraticTo(w / 2f, currentHorizonY, w, currentHorizonY + curveDepth)
                        }
                        val rimBrush = Brush.horizontalGradient(
                            colors = listOf(
                                ArcluneBrandTokens.DeepCrimson.copy(alpha = 0.15f * planetAlpha),
                                ArcluneBrandTokens.Crimson.copy(alpha = 0.75f * planetAlpha),
                                ArcluneBrandTokens.LuminousCrimson.copy(alpha = 0.95f * planetAlpha),
                                ArcluneBrandTokens.CrimsonHighlight.copy(alpha = 1.0f * planetAlpha),
                                ArcluneBrandTokens.LuminousCrimson.copy(alpha = 0.95f * planetAlpha),
                                ArcluneBrandTokens.Crimson.copy(alpha = 0.75f * planetAlpha),
                                ArcluneBrandTokens.DeepCrimson.copy(alpha = 0.15f * planetAlpha)
                            ),
                            startX = 0f,
                            endX = w
                        )
                        drawPath(
                            path = rimPath,
                            brush = rimBrush,
                            style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)
                        )

                        // 5. Horizon Center Flare
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    ArcluneBrandTokens.Moonlight.copy(alpha = 0.85f * planetAlpha),
                                    ArcluneBrandTokens.CrimsonHighlight.copy(alpha = 0.65f * planetAlpha),
                                    ArcluneBrandTokens.Crimson.copy(alpha = 0.35f * planetAlpha),
                                    Color.Transparent
                                ),
                                center = Offset(w / 2f, currentHorizonY),
                                radius = (w * 0.28f)
                            ),
                            center = Offset(w / 2f, currentHorizonY),
                            radius = (w * 0.28f)
                        )
                    }
                }

                // B. Brand Identity Composition
                if (brandContainerAlpha > 0.01f && symbolAlpha > 0.01f) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = brandContainerAlpha },
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Spacer(modifier = Modifier.weight(0.28f))

                        Box(
                            modifier = Modifier.graphicsLayer { alpha = symbolAlpha },
                            contentAlignment = Alignment.Center
                        ) {
                            ArcluneSymbol(
                                size = 88.dp,
                                variant = ArcluneBrandVariant.CRIMSON
                            )
                        }

                        Spacer(modifier = Modifier.height(18.dp))

                        Box(
                            modifier = Modifier.graphicsLayer { alpha = wordmarkAlpha },
                            contentAlignment = Alignment.Center
                        ) {
                            ArcluneWordmark(
                                fontSize = 24.sp,
                                letterSpacing = 8.sp,
                                color = ArcluneBrandTokens.Moonlight
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Box(
                            modifier = Modifier.graphicsLayer { alpha = taglineAlpha },
                            contentAlignment = Alignment.Center
                        ) {
                            ArcluneTagline(
                                fontSize = 11.sp,
                                letterSpacing = 4.sp,
                                color = ArcluneBrandTokens.CrimsonHighlight
                            )
                        }

                        Spacer(modifier = Modifier.weight(0.42f))
                    }
                }
            }
        }
    }
}

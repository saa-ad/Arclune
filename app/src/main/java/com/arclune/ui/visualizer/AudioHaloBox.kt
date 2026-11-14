package com.arclune.ui.visualizer

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.arclune.domain.visualizer.VisualizerState
import com.arclune.ui.theme.ArcluneTheme
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Audio Aura — continuous atmospheric audio field surrounding the curved-square
 * album artwork.
 *
 * Replaces the segmented Audio Halo (24 individual perimeter bars). The artwork
 * stays dominant; the aura reads as one breathing contour, not an equalizer.
 *
 * Three layers, all driven by the existing shared PCM/FFT snapshot
 * ([VisualizerState.bands]/energies/transient). No new audio processing, no
 * second FFT, no coroutine per frame, no wall-clock polling:
 *
 * LAYER 1 — ATMOSPHERIC GLOW: soft rounded-square glow whose intensity follows
 *   overall energy (near-invisible when quiet, subtle crimson/wine normally,
 *   stronger but controlled when loud).
 * LAYER 2 — CONTINUOUS CONTOUR: one smooth rounded-square contour deformed by
 *   spatially interpolated FFT bands (no 24-segment boundaries). Bass breathes
 *   along the lower contour, mids broaden the sides, highs sharpen the
 *   upper contour/corners.
 * LAYER 3 — PEAK HIGHLIGHT: a single short-lived smooth highlight at the
 *   strongest band's contour position, in the Peak token color. Never the
 *   whole halo.
 *
 * Performance: reuses the existing vsync smoothing loop, remembered buffers
 * (bands, single rewound [Path], sample arrays) — no per-frame allocations in
 * the draw path beyond the Canvas draw calls themselves.
 *
 * @param visualizerStateProvider shared analysis snapshot provider.
 * @param isPlaying playback gate; aura settles when paused.
 * @param artworkCornerRadius must match the displayed artwork corners (20.dp).
 * @param artworkPadding inset of the artwork inside this box; aura lives outside it.
 * @param content the artwork to surround (drawn on top, unobscured).
 */
@Composable
fun AudioHaloBox(
    visualizerStateProvider: () -> VisualizerState,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    artworkCornerRadius: Dp = 20.dp,
    artworkPadding: Dp = 20.dp,
    content: @Composable () -> Unit
) {
    val reducedMotion = ArcluneTheme.isReducedMotion
    val vizLow = ArcluneTheme.colors.visualizerLow
    val vizMid = ArcluneTheme.colors.visualizerMid
    val vizHigh = ArcluneTheme.colors.visualizerHigh
    val vizPeak = ArcluneTheme.colors.visualizerPeak

    // Existing data flow, unchanged: smoothed bands + transient, vsync-driven.
    val renderBands = remember { FloatArray(VisualizerState.DEFAULT_BANDS) { 0f } }
    val targetBands = remember { FloatArray(VisualizerState.DEFAULT_BANDS) { 0f } }
    val renderTransient = remember { floatArrayOf(0f) }
    // Audio-derived motion memory (same snapshot, slower time constants):
    // bassLag = heavy low-end follower, peakT = travelling highlight position.
    val bassLag = remember { floatArrayOf(0f) }
    val prevTransient = remember { floatArrayOf(0f) }
    val peakT = remember { floatArrayOf(0.5f) }
    // Precomputed, reused draw buffers (no per-frame allocation).
    val contourPath = remember { Path() }
    val contourPts = remember { FloatArray((AURA_SAMPLES + 1) * 2) }
    val peakPts = remember { FloatArray((AURA_PEAK_SAMPLES + 1) * 2) }
    var frameTick by remember { mutableLongStateOf(0L) }

    LaunchedEffect(isPlaying) {
        if (!isPlaying) {
            var decaying = true
            while (isActive && decaying) {
                withFrameNanos { t ->
                    var nz = false
                    for (i in renderBands.indices) {
                        renderBands[i] *= 0.80f
                        if (renderBands[i] > 0.005f) nz = true else renderBands[i] = 0f
                    }
                    renderTransient[0] *= 0.80f
                    frameTick = t
                    decaying = nz
                }
            }
            return@LaunchedEffect
        }
        var lastNs = 0L
        while (isActive && isPlaying) {
            withFrameNanos { ns ->
                val dt = if (lastNs == 0L) 16_000_000L
                else (ns - lastNs).coerceIn(4_000_000L, 50_000_000L)
                lastNs = ns
                val s = visualizerStateProvider()
                if (s.isActive && s.bands.isNotEmpty()) {
                    System.arraycopy(s.bands, 0, targetBands, 0, minOf(s.bands.size, targetBands.size))
                    renderTransient[0] = s.transientBoost
                } else {
                    targetBands.fill(0f)
                    renderTransient[0] *= 0.9f
                }
                val dtSec = dt / 1_000_000_000f
                val atk = (1f - kotlin.math.exp(-dtSec / 0.030f)).coerceIn(0f, 1f)
                val rel = (1f - kotlin.math.exp(-dtSec / 0.14f)).coerceIn(0f, 1f)
                for (i in renderBands.indices) {
                    val t = targetBands[i]
                    val c = renderBands[i]
                    renderBands[i] = if (t > c) c + (t - c) * atk else c + (t - c) * rel
                }
                // Heavy low-end follower: slower attack/release than the main
                // bands so bass motion feels weightier than mid/high motion.
                // Derived from the same smoothed bass data — no new pipeline.
                var bSum = 0f
                for (i in 0 until minOf(5, renderBands.size)) bSum += renderBands[i]
                val bTarget = bSum / 5f.coerceAtLeast(1f)
                val bAtk = (1f - kotlin.math.exp(-dtSec / 0.060f)).coerceIn(0f, 1f)
                val bRel = (1f - kotlin.math.exp(-dtSec / 0.45f)).coerceIn(0f, 1f)
                val bCur = bassLag[0]
                bassLag[0] = if (bTarget > bCur) bCur + (bTarget - bCur) * bAtk
                else bCur + (bTarget - bCur) * bRel
                frameTick = ns
            }
        }
    }

    Box(modifier = modifier) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            @Suppress("UNUSED_EXPRESSION")
            frameTick
            val state = visualizerStateProvider()
            val active = state.isActive && isPlaying
            val n = renderBands.size
            if (n == 0) return@Canvas

            val padPx = artworkPadding.toPx()
            val artSide = min(size.width, size.height) - padPx * 2f
            if (artSide <= 0f) return@Canvas
            val artLeft = (size.width - artSide) / 2f
            val artTop = (size.height - artSide) / 2f

            val gapPx = 10.dp.toPx()
            val hl = artLeft - gapPx
            val ht = artTop - gapPx
            val hs = artSide + gapPx * 2f
            val hRadius = artworkCornerRadius.toPx() + gapPx
            if (hs <= 0f) return@Canvas

            // Band-region energies from the existing 24 bands (no new DSP).
            var bass = 0f
            for (i in 0 until min(5, n)) bass += renderBands[i].coerceIn(0f, 1f)
            bass /= 5f.coerceAtLeast(1f)
            var mid = 0f
            val midEnd = min(14, n)
            for (i in 5 until midEnd) mid += renderBands[i].coerceIn(0f, 1f)
            mid /= (midEnd - 5).coerceAtLeast(1).toFloat()
            var treb = 0f
            for (i in 14 until n) treb += renderBands[i].coerceIn(0f, 1f)
            treb /= (n - 14).coerceAtLeast(1).toFloat()
            var overall = 0f
            for (i in 0 until n) overall += renderBands[i].coerceIn(0f, 1f)
            overall /= n.toFloat()
            val energy = if (active && !reducedMotion) sqrt(overall.toDouble()).toFloat() else overall * 0.35f

            // Onset velocity from the existing transient detector: positive
            // only on rising onsets (beats), so the aura surges on hits and
            // recovers smoothly — never random, never decorative.
            val transient = renderTransient[0].coerceIn(0f, 1f)
            val transientVel = if (active && !reducedMotion) {
                (transient - prevTransient[0]).coerceIn(0f, 1f)
            } else 0f
            prevTransient[0] = if (active) transient else 0f

            val surge = if (reducedMotion) 0f
            else transient * 10.dp.toPx() + transientVel * 14.dp.toPx()
            val maxOut = 13.dp.toPx() + surge
            val lowLag = bassLag[0].coerceIn(0f, 1f)

            val rr = RoundedRectPerimeter(hl, ht, hs, hs, hRadius)
            val center = Offset(size.width / 2f, size.height / 2f)
            val perimeter = rr.perimeter.coerceAtLeast(1e-6f)

            // ── LAYER 1: atmospheric glow (restrained, energy-following). ──
            // Two nested soft strokes; quiet ≈ invisible, loud = controlled wine.
            // A breath of the beat transient rides the glow so hits bloom.
            val glowAlpha = if (!active) 0.05f
            else (0.05f + energy * 0.20f + transient * 0.05f).coerceAtMost(0.30f)
            drawRoundRect(
                color = vizMid.copy(alpha = glowAlpha),
                topLeft = Offset(hl - 5.dp.toPx(), ht - 5.dp.toPx()),
                size = Size(hs + 10.dp.toPx(), hs + 10.dp.toPx()),
                cornerRadius = CornerRadius(hRadius + 5.dp.toPx(), hRadius + 5.dp.toPx()),
                style = Stroke(width = 7.dp.toPx())
            )
            drawRoundRect(
                color = vizLow.copy(alpha = (glowAlpha * 0.8f).coerceAtMost(0.22f)),
                topLeft = Offset(hl - 9.dp.toPx(), ht - 9.dp.toPx()),
                size = Size(hs + 18.dp.toPx(), hs + 18.dp.toPx()),
                cornerRadius = CornerRadius(hRadius + 9.dp.toPx(), hRadius + 9.dp.toPx()),
                style = Stroke(width = 9.dp.toPx())
            )
            // Structural hairline anchor (wine, never glow).
            drawRoundRect(
                color = vizMid.copy(alpha = if (active) 0.45f else 0.28f),
                topLeft = Offset(hl, ht),
                size = Size(hs, hs),
                cornerRadius = CornerRadius(hRadius, hRadius),
                style = Stroke(width = 1.2.dp.toPx())
            )

            // ── LAYER 2: continuous contour (one breathing path, no segments). ──
            // Spatially interpolated bands: sample the 24 bands as a smooth
            // function of perimeter position so no segment boundaries appear.
            // Fast bass attacks the lower contour; the heavy lag follower keeps
            // it moving weightily after the hit. Mids broaden the sides, highs
            // add finer ripple upstairs.
            for (k in 0..AURA_SAMPLES) {
                val t = k.toFloat() / AURA_SAMPLES.toFloat()
                val d = t * perimeter
                val base = rr.pointAt(d)
                val deform = auraDeformAt(
                    t = t,
                    bands = renderBands,
                    bass = bass,
                    bassLag = lowLag,
                    mid = mid,
                    treb = treb,
                    active = active,
                    reducedMotion = reducedMotion
                )
                val reach = deform * maxOut
                val out = (base - center).normalizedOutward()
                contourPts[k * 2] = base.x + out.x * reach
                contourPts[k * 2 + 1] = base.y + out.y * reach
            }
            contourPath.rewind()
            contourPath.moveTo(contourPts[0], contourPts[1])
            for (k in 1..AURA_SAMPLES) {
                contourPath.lineTo(contourPts[k * 2], contourPts[k * 2 + 1])
            }
            contourPath.close()
            val contourAlpha = if (active) (0.55f + energy * 0.35f).coerceAtMost(0.9f) else 0.30f
            drawPath(
                path = contourPath,
                color = vizHigh.copy(alpha = contourAlpha * 0.85f),
                style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round)
            )
            // Inner echo of the same contour: depth without segmentation.
            drawPath(
                path = contourPath,
                color = vizMid.copy(alpha = contourAlpha * 0.35f),
                style = Stroke(width = 4.5.dp.toPx(), cap = StrokeCap.Round)
            )

            // ── LAYER 3: sparse peak highlight (Peak token, localized). ──
            // The highlight TRAVELS: its contour position eases toward the
            // current strongest band every frame, so it glides with the music
            // instead of teleporting. Position target and visibility both come
            // from the FFT snapshot + transient — no decorative animation.
            if (active && !reducedMotion) {
                var peakIdx = 0
                var peakVal = renderBands[0].coerceIn(0f, 1f)
                for (i in 1 until n) {
                    val v = renderBands[i].coerceIn(0f, 1f)
                    if (v > peakVal) {
                        peakVal = v
                        peakIdx = i
                    }
                }
                val tTarget = (peakIdx + 0.5f) / n.toFloat()
                // Wrap-aware ease: shortest path around the loop.
                var delta = (tTarget - peakT[0]) % 1f
                if (delta > 0.5f) delta -= 1f
                if (delta < -0.5f) delta += 1f
                peakT[0] = ((peakT[0] + delta * 0.22f) % 1f + 1f) % 1f
                // Sparse: only meaningful peaks earn the brightest color.
                if (peakVal > 0.50f && transient > 0.06f) {
                    val tPeak = peakT[0]
                    val span = 0.035f // short arc along the contour
                    for (k in 0..AURA_PEAK_SAMPLES) {
                        val t = (tPeak - span + 2f * span * k.toFloat() / AURA_PEAK_SAMPLES.toFloat())
                            .let { ((it % 1f) + 1f) % 1f }
                        val d = t * perimeter
                        val base = rr.pointAt(d)
                        val deform = auraDeformAt(
                            t = t,
                            bands = renderBands,
                            bass = bass,
                            bassLag = lowLag,
                            mid = mid,
                            treb = treb,
                            active = true,
                            reducedMotion = false
                        )
                        val out = (base - center).normalizedOutward()
                        // Highlight rides slightly outside the contour.
                        val lift = deform * maxOut + 1.5.dp.toPx() * transient
                        peakPts[k * 2] = base.x + out.x * lift
                        peakPts[k * 2 + 1] = base.y + out.y * lift
                    }
                    // Tapered ends: draw as one smooth short path, fading alpha
                    // approximated by two passes (bright core, soft halo).
                    val peakPath = contourPath
                    peakPath.rewind()
                    peakPath.moveTo(peakPts[0], peakPts[1])
                    for (k in 1..AURA_PEAK_SAMPLES) {
                        peakPath.lineTo(peakPts[k * 2], peakPts[k * 2 + 1])
                    }
                    val peakAlpha = (0.35f + peakVal * 0.45f + transient * 0.2f).coerceAtMost(1f)
                    drawPath(
                        path = peakPath,
                        color = vizPeak.copy(alpha = peakAlpha * 0.35f),
                        style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round)
                    )
                    drawPath(
                        path = peakPath,
                        color = vizPeak.copy(alpha = peakAlpha),
                        style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }
        }
        // Artwork on top, inset exactly by [artworkPadding] so the aura
        // stays visible and geometry always matches.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(artworkPadding),
            contentAlignment = androidx.compose.ui.Alignment.Center
        ) {
            content()
        }
    }
}

private const val AURA_SAMPLES = 72
private const val AURA_PEAK_SAMPLES = 10

/**
 * Smooth deformation amount in [0..1] at perimeter position [t] in [0..1).
 *
 * Perimeter order (clockwise from bottom edge): bottom → right → top → left.
 * Fast bass attacks the lower contour while [bassLag] (the heavy follower)
 * sustains weightier motion; mids broaden the sides; highs sharpen the
 * top/corners with extra fine ripple. Detail comes from linearly interpolated
 * adjacent FFT bands so the 24 discrete bins never show as boundaries.
 */
private fun auraDeformAt(
    t: Float,
    bands: FloatArray,
    bass: Float,
    bassLag: Float,
    mid: Float,
    treb: Float,
    active: Boolean,
    reducedMotion: Boolean
): Float {
    if (!active || reducedMotion) return 0.06f
    // Region weights with smooth cosine crossfades.
    // t in [0,1): bottom ~[0,.22), right ~[.22,.5), top ~[.5,.72), left ~[.72,1).
    val bottomW = smoothBand(t, 0.0f, 0.22f)
    val rightW = smoothBand(t, 0.22f, 0.5f)
    val topW = smoothBand(t, 0.5f, 0.72f)
    val leftW = 1f - (bottomW + rightW + topW).coerceIn(0f, 1f)
    // Lower contour: instant attack blended with the heavy lag follower.
    // Sides: broad mid response. Top: sharper high response + extra ripple.
    var v = bottomW * (bass * 0.60f + bassLag * 0.75f) +
        (rightW + leftW) * (mid * 0.95f) +
        topW * (treb * 1.10f)
    // Fine continuous detail from interpolated bands; highs ripple more.
    val fpos = (t * bands.size).coerceIn(0f, (bands.size - 1.999f).coerceAtLeast(0f))
    val lo = fpos.toInt().coerceIn(0, bands.size - 1)
    val hi = (lo + 1).coerceIn(0, bands.size - 1)
    val frac = (fpos - lo).coerceIn(0f, 1f)
    val detail = bands[lo] * (1f - frac) + bands[hi] * frac
    v = v * 0.70f + detail.coerceIn(0f, 1f) * (0.22f + topW * 0.22f)
    // Gentle sqrt ease so quiet passages stay restrained, loud passages bloom.
    return sqrt(v.coerceIn(0f, 1f).toDouble()).toFloat().coerceIn(0f, 1f)
}

/** Smooth 0..1 bump over [start,end): cosine bell peaking mid-segment. */
private fun smoothBand(t: Float, start: Float, end: Float): Float {
    if (end <= start) return 0f
    if (t < start || t >= end) return 0f
    val u = ((t - start) / (end - start)).coerceIn(0f, 1f)
    return (0.5f - 0.5f * cos(2f * PI.toFloat() * u)).coerceIn(0f, 1f) * 0.35f + smoothstep(u) * 0.65f
}

private fun smoothstep(u: Float): Float {
    val x = u.coerceIn(0f, 1f)
    return x * x * (3f - 2f * x)
}

private fun Offset.normalizedOutward(): Offset {
    val len = sqrt(x * x + y * y)
    return if (len > 1e-6f) Offset(x / len, y / len) else Offset(0f, -1f)
}

/**
 * Rounded-rectangle perimeter walker (allocation-free point queries).
 * Clockwise order starting at the bottom edge: bottom → bottom-right arc →
 * right → top-right arc → top → top-left arc → left → bottom-left arc.
 */
private class RoundedRectPerimeter(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
    radius: Float
) {
    private val r: Float = radius.coerceIn(0f, min(width, height) / 2f)
    private val right = left + width
    private val bottom = top + height
    private val straightW = (width - 2f * r).coerceAtLeast(0f)
    private val straightH = (height - 2f * r).coerceAtLeast(0f)
    private val arcLen = (PI.toFloat() / 2f) * r
    val perimeter: Float = 2f * straightW + 2f * straightH + 4f * arcLen

    /** Point on the perimeter at arclength [d] (wraps). */
    fun pointAt(d: Float): Offset {
        var dist = ((d % perimeter) + perimeter) % perimeter
        // 1. Bottom edge: (L+r, B) → (R-r, B)
        if (dist < straightW) return Offset(left + r + dist, bottom)
        dist -= straightW
        // 2. Bottom-right arc: center (R-r, B-r), 90° → 0°
        if (dist < arcLen) {
            val a = (PI.toFloat() / 2f) * (1f - dist / arcLen) // π/2 → 0
            return Offset(right - r + r * cos(a), bottom - r + r * sin(a))
        }
        dist -= arcLen
        // 3. Right edge: (R, B-r) → (R, T+r)
        if (dist < straightH) return Offset(right, bottom - r - dist)
        dist -= straightH
        // 4. Top-right arc: center (R-r, T+r), 0° → -90°
        if (dist < arcLen) {
            val a = -(PI.toFloat() / 2f) * (dist / arcLen)
            return Offset(right - r + r * cos(a), top + r + r * sin(a))
        }
        dist -= arcLen
        // 5. Top edge: (R-r, T) → (L+r, T)
        if (dist < straightW) return Offset(right - r - dist, top)
        dist -= straightW
        // 6. Top-left arc: center (L+r, T+r), -90° → -180°
        if (dist < arcLen) {
            val a = -(PI.toFloat() / 2f) - (PI.toFloat() / 2f) * (dist / arcLen)
            return Offset(left + r + r * cos(a), top + r + r * sin(a))
        }
        dist -= arcLen
        // 7. Left edge: (L, T+r) → (L, B-r)
        if (dist < straightH) return Offset(left, top + r + dist)
        dist -= straightH
        // 8. Bottom-left arc: center (L+r, B-r), 180° → 90°
        val a = PI.toFloat() - (PI.toFloat() / 2f) * (dist / arcLen.coerceAtLeast(1e-6f))
        return Offset(left + r + r * cos(a), bottom - r + r * sin(a))
    }
}

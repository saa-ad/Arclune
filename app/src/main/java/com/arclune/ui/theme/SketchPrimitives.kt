package com.arclune.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas as DrawCanvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.min
import kotlin.random.Random

// ----------------------------------------------------------------------
// Paper texture overlay (Sketch direction)
//
// Performance contract: the grain tile is generated ONCE (seeded, tiny)
// and tiled from GPU cache. Ruling lines carry no allocations. The
// drawWithCache block rebuilds only when size, color, or intensity change —
// never per frame, never per scroll invalidation. Previously this issued
// ~100k+ drawRect calls with a fresh Random on every draw pass.
// ----------------------------------------------------------------------
private const val PAPER_TILE_PX = 192
private const val PAPER_TILE_STEP_PX = 7
private const val PAPER_TILE_SEED = 42

@Composable
private fun rememberPaperGrainTile(
    color: Color,
    intensity: Float
): ImageBitmap = remember(color, intensity) {
    ImageBitmap(PAPER_TILE_PX, PAPER_TILE_PX).also { bitmap ->
        val paint = Paint()
        DrawCanvas(bitmap).apply {
            val random = Random(PAPER_TILE_SEED)
            var y = 0f
            while (y < PAPER_TILE_PX) {
                var x = 0f
                while (x < PAPER_TILE_PX) {
                    val alpha = (random.nextFloat() - 0.5f) * 2f * intensity
                    if (alpha > 0f) {
                        paint.color = color.copy(alpha = alpha)
                        drawCircle(Offset(x, y), 1.1f, paint)
                    }
                    x += PAPER_TILE_STEP_PX
                }
                y += PAPER_TILE_STEP_PX
            }
        }
    }
}

@Composable
fun PaperTextureOverlay(
    modifier: Modifier = Modifier,
    intensity: Float = 0.04f,
    color: Color = ArcluneTheme.colors.paperLine
) {
    val tile = rememberPaperGrainTile(color, intensity)
    val rulingColor = color.copy(alpha = intensity * 0.6f)
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val tileSize = PAPER_TILE_PX.toFloat()
                onDrawBehind {
                    var ty = 0f
                    while (ty < size.height) {
                        var tx = 0f
                        while (tx < size.width) {
                            drawImage(tile, topLeft = Offset(tx, ty))
                            tx += tileSize
                        }
                        ty += tileSize
                    }

                    // Faint horizontal paper ruling
                    var lineY = 0f
                    while (lineY < size.height) {
                        drawLine(
                            color = rulingColor,
                            start = Offset(0f, lineY),
                            end = Offset(size.width, lineY),
                            strokeWidth = 0.5f
                        )
                        lineY += 24f
                    }
                }
            },
        contentAlignment = Alignment.Center,
        content = {}
    )
}

// ----------------------------------------------------------------------
// Torn paper edges (Sketch direction)
// ----------------------------------------------------------------------
enum class TornEdge { TOP, BOTTOM, LEFT, RIGHT }

@Immutable
class TornPaperShapeEdge(
    private val edge: TornEdge,
    private val tearCount: Int = 3,
    private val tearHeight: Float = 8f
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val path = Path()
        val w = size.width
        val h = size.height
        val tw = tearHeight

        when (edge) {
            TornEdge.BOTTOM -> {
                path.moveTo(0f, 0f)
                path.lineTo(w, 0f)
                path.lineTo(w, h)
                var x = w
                val tearWidth = w / tearCount.toFloat()
                for (i in 0 until tearCount) {
                    val nextX = x - tearWidth
                    val midX = (x + nextX) / 2f
                    val depth = if (i % 2 == 0) tw else tw * 0.6f
                    path.quadraticBezierTo(midX, h + depth, nextX, h)
                    x = nextX
                }
                path.lineTo(0f, h)
                path.close()
            }
            TornEdge.TOP -> {
                path.moveTo(0f, h)
                path.lineTo(w, h)
                path.lineTo(w, 0f)
                var x = w
                val tearWidth = w / tearCount.toFloat()
                for (i in 0 until tearCount) {
                    val nextX = x - tearWidth
                    val midX = (x + nextX) / 2f
                    val depth = if (i % 2 == 0) tw else tw * 0.6f
                    path.quadraticBezierTo(midX, -depth, nextX, 0f)
                    x = nextX
                }
                path.lineTo(0f, 0f)
                path.close()
            }
            TornEdge.LEFT -> {
                path.moveTo(w, 0f)
                path.lineTo(w, h)
                path.lineTo(0f, h)
                var y = h
                val tearHeightEach = h / tearCount.toFloat()
                for (i in 0 until tearCount) {
                    val nextY = y - tearHeightEach
                    val midY = (y + nextY) / 2f
                    val depth = if (i % 2 == 0) tw else tw * 0.6f
                    path.quadraticBezierTo(-depth, midY, 0f, nextY)
                    y = nextY
                }
                path.lineTo(0f, 0f)
                path.close()
            }
            TornEdge.RIGHT -> {
                path.moveTo(0f, 0f)
                path.lineTo(0f, h)
                path.lineTo(w, h)
                var y = h
                val tearHeightEach = h / tearCount.toFloat()
                for (i in 0 until tearCount) {
                    val nextY = y - tearHeightEach
                    val midY = (y + nextY) / 2f
                    val depth = if (i % 2 == 0) tw else tw * 0.6f
                    path.quadraticBezierTo(w + depth, midY, w, nextY)
                    y = nextY
                }
                path.lineTo(w, 0f)
                path.close()
            }
        }
        return Outline.Generic(path)
    }
}

/** Pure clip modifier for torn edges (no theme reads, safe in any scope). */
fun Modifier.tornPaperEdge(
    edge: TornEdge = TornEdge.BOTTOM,
    tearCount: Int = 3,
    tearHeight: Float = 8f
): Modifier = clip(TornPaperShapeEdge(edge, tearCount, tearHeight))

/**
 * Torn-paper edge as a Modifier (theme-aware background version).
 * Kept for call-site compatibility: `Modifier.then(TornPaperEdge(edge = ...))`.
 */
@Composable
fun TornPaperEdge(
    modifier: Modifier = Modifier,
    edge: TornEdge = TornEdge.BOTTOM,
    tearCount: Int = 3,
    tearHeight: Float = 8f,
    color: Color = ArcluneTheme.colors.primaryBg
): Modifier = modifier
    .tornPaperEdge(edge, tearCount, tearHeight)
    .background(color)

// ----------------------------------------------------------------------
// Sketched outline stroke (Sketch direction)
//
// The wobbled path and corner effect are built once per size inside
// drawWithCache; every draw pass only replays the cached stroke.
// ----------------------------------------------------------------------
/**
 * Hand-drawn rounded-rect geometry shared by sketch outlines. Pure function
 * of size: same inputs always produce the same path.
 */
fun wobbledRectPath(
    width: Float,
    height: Float,
    wobble: Float,
    inset: Float = 0f
): Path = Path().apply {
    val r = 12f
    val l = inset
    val t = inset
    val rr = width - inset
    val bb = height - inset
    moveTo(r + l, t)
    lineTo(rr - r, t)
    quadraticBezierTo(rr + wobble, t, rr, r + t)
    lineTo(rr, bb - r)
    quadraticBezierTo(rr, bb + wobble, rr - r, bb)
    lineTo(r + l, bb)
    quadraticBezierTo(l - wobble, bb, l, bb - r)
    lineTo(l, r + t)
    quadraticBezierTo(l, t - wobble, r + l, t)
    close()
}

@Composable
fun SketchStroke(
    modifier: Modifier = Modifier,
    color: Color = ArcluneTheme.colors.ink,
    strokeWidth: Float = 1.5f,
    roughness: Float = 0.3f
): Modifier = modifier.drawWithCache {
    val path = wobbledRectPath(size.width, size.height, roughness * 4f)
    val effect = PathEffect.cornerPathEffect(2f)
    val style = Stroke(
        width = strokeWidth,
        cap = StrokeCap.Round,
        join = StrokeJoin.Round,
        pathEffect = effect
    )
    onDrawBehind {
        drawPath(path = path, color = color, style = style)
    }
}

// ----------------------------------------------------------------------
// Hand-drawn underline (Sketch direction)
//
// DEPRECATED: replaced by the approved PencilUnderline raster — see
// SketchPencilUnderline (lyrics active line) and SketchGraphiteDivider
// (section separation) in SketchAssets.kt. Kept for API compatibility.
// ----------------------------------------------------------------------
@Deprecated(
    message = "Use SketchPencilUnderline or SketchGraphiteDivider (approved rasters).",
    level = DeprecationLevel.WARNING
)
@Composable
fun HandDrawnUnderline(
    modifier: Modifier = Modifier,
    color: Color = ArcluneTheme.colors.accent,
    thickness: Float = 2f,
    wobble: Float = 3f
): Modifier = modifier.drawWithCache {
    val w = size.width
    val y = size.height - 2f
    val segments = 6
    val segWidth = w / segments.toFloat()
    val path = Path().apply {
        for (i in 0..segments) {
            val x = i.toFloat() * segWidth
            val offset = if (i % 2 == 0) wobble else -wobble * 0.5f
            if (i == 0) moveTo(x, y + offset) else lineTo(x, y + offset)
        }
    }
    val style = Stroke(width = thickness, cap = StrokeCap.Round, join = StrokeJoin.Round)
    onDrawBehind {
        drawPath(path = path, color = color, style = style)
    }
}

// ----------------------------------------------------------------------
// Layered paper card background (Sketch direction)
//
// Static by design: flat paper fill, deterministic tilt, and a cached ink
// outline. The old per-draw seeded noise grid is gone (grain now comes
// from the single screen-level PaperTextureOverlay tile), and the live
// blur shadow is replaced by the ink outline — blur shadows on dozens of
// scrolling cards re-rasterized every frame, while a hand-drawn card wants
// an ink edge, not a glow.
// ----------------------------------------------------------------------
@Composable
fun PaperCardBackground(
    modifier: Modifier = Modifier,
    elevation: Int = 1,
    paperColor: Color = ArcluneTheme.colors.elevatedSurface,
    shadowColor: Color = Color.Black.copy(alpha = 0.1f)
): Modifier {
    val isSketch = ArcluneTheme.isSketch()
    val ink = ArcluneTheme.colors.ink
    // Deterministic subtle tilt so stacked paper feels organic but stable
    val tilt = (Random(7).nextFloat() - 0.5f) * 1.5f

    return modifier
        .background(paperColor)
        .graphicsLayer {
            if (isSketch && elevation > 0) {
                rotationZ = tilt
            }
            // No shadowElevation: blur shadows are the dominant list-scroll
            // cost and read as glow, not ink. shadowColor stays in signature
            // for API stability.
        }
        .then(
            if (isSketch) {
                Modifier.drawWithCache {
                    val path = wobbledRectPath(size.width, size.height, 1.2f, inset = 1f)
                    val style = Stroke(width = 1.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    onDrawBehind {
                        drawPath(path = path, color = ink, style = style)
                    }
                }
            } else {
                Modifier
            }
        )
}

// ----------------------------------------------------------------------
// Tape strip decoration (Sketch direction)
//
// DEPRECATED: replaced by the approved TapeAsset raster — see
// SketchTapeStrip in SketchAssets.kt. Kept for API compatibility.
// ----------------------------------------------------------------------
@Deprecated(
    message = "Use SketchTapeStrip (approved raster).",
    level = DeprecationLevel.WARNING
)
@Composable
fun TapeStrip(
    modifier: Modifier = Modifier,
    width: Dp = 60.dp,
    angle: Float = -3f,
    color: Color = Color.White.copy(alpha = 0.7f)
) {
    Box(
        modifier = modifier
            .graphicsLayer { rotationZ = angle }
            .size(width, 24.dp)
            .drawWithCache {
                val w = size.width
                val strip = Path().apply {
                    moveTo(0f, 4f)
                    lineTo(w, 0f)
                    lineTo(w, 20f)
                    lineTo(0f, 24f)
                    close()
                }
                val outline = Stroke(width = 0.5f, cap = StrokeCap.Round)
                onDrawBehind {
                    drawPath(path = strip, color = color, style = outline)
                    // Tape fibre lines
                    for (i in 0..3) {
                        val y = 4f + i.toFloat() * 5f
                        drawLine(
                            color = color.copy(alpha = 0.3f),
                            start = Offset(0f, y),
                            end = Offset(w, y - 4f),
                            strokeWidth = 0.3f
                        )
                    }
                }
            }
    )
}

// ----------------------------------------------------------------------
// Torn-paper artwork frame (Sketch direction)
//
// Paper sheet with an irregular torn opening; album artwork mounted
// underneath shows through the hole. The tear geometry is a fixed,
// hand-tuned harmonic blob — deterministic, shared by every frame, and
// built once per size inside drawWithCache. Per-draw work is three static
// path replays (paper sheet, torn-lip shading, ink lip), no allocations,
// no Random, no blur.
//
// Visual hierarchy: hero/large artwork gets the full torn opening;
// dense rows keep the lighter graphite frame (SketchStroke).
//
// DEPRECATED: replaced by the approved torn-paper rasters — see
// SketchPlayerHeroFrame (Full Player) and SketchAlbumHeroFrame (Discover /
// playlist detail) in SketchAssets.kt. The deterministic tornHoleRadii
// geometry below stays as the pinned unit-test contract. Kept for API
// compatibility.
// ----------------------------------------------------------------------
private const val TORN_HOLE_STEPS = 72

/**
 * Deterministic torn-opening radii. Pure float math (no Android types), so
 * the shape contract is unit-testable. Returns [steps] multipliers in
 * roughly 0.68..1.32; same inputs always give the same opening.
 */
internal fun tornHoleRadii(steps: Int = TORN_HOLE_STEPS): FloatArray =
    FloatArray(steps) { i ->
        val theta = (i.toFloat() / steps.toFloat()) * (2f * Math.PI.toFloat())
        1f + 0.16f * kotlin.math.sin(3f * theta + 1.1f) +
            0.11f * kotlin.math.sin(5f * theta + 4.2f) +
            0.07f * kotlin.math.sin(8f * theta + 2.3f)
    }

private fun tornHolePath(width: Float, height: Float, insetPx: Float): Path {
    val cx = width * 0.5f
    val cy = height * 0.52f
    val baseRadius = (min(width, height) / 2f - insetPx).coerceAtLeast(1f)
    val radii = tornHoleRadii()
    return Path().apply {
        for (i in radii.indices) {
            val theta = (i.toFloat() / radii.size.toFloat()) * (2f * Math.PI.toFloat())
            val r = baseRadius * radii[i]
            val x = cx + r * kotlin.math.cos(theta)
            val y = cy + r * kotlin.math.sin(theta)
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }
}

@Deprecated(
    message = "Use SketchPlayerHeroFrame or SketchAlbumHeroFrame (approved rasters).",
    level = DeprecationLevel.WARNING
)
@Composable
fun SketchTornFrame(
    modifier: Modifier = Modifier,
    paperColor: Color = ArcluneTheme.colors.elevatedSurface,
    tearShade: Color = ArcluneTheme.colors.ink,
    holeInset: Dp = 18.dp,
    content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit
) {
    Box(modifier = modifier) {
        content()
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val hole = tornHolePath(size.width, size.height, holeInset.toPx())
                    val sheet = Path().apply {
                        addRect(
                            androidx.compose.ui.geometry.Rect(
                                Offset.Zero,
                                size
                            )
                        )
                        addPath(hole)
                        fillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
                    }
                    val lipShade = Stroke(width = 9f)
                    val lipInk = Stroke(width = 1.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    onDrawBehind {
                        drawPath(path = sheet, color = paperColor)
                        drawPath(path = hole, color = tearShade.copy(alpha = 0.26f), style = lipShade)
                        drawPath(path = hole, color = tearShade.copy(alpha = 0.55f), style = lipInk)
                    }
                }
        )
    }
}

// ----------------------------------------------------------------------
// Ink splash decoration (Sketch direction)
// ----------------------------------------------------------------------
@Composable
fun InkSplash(
    modifier: Modifier = Modifier,
    color: Color = ArcluneTheme.colors.accent.copy(alpha = 0.15f),
    splashSize: Dp = 80.dp
) {
    Canvas(
        modifier = modifier.size(splashSize),
        onDraw = {
            val random = Random(23)
            val centerX = size.width / 2f
            val centerY = size.height / 2f
            val maxRadius = min(size.width, size.height) / 2f

            for (i in 0..5) {
                val radius = maxRadius * (0.3f + random.nextFloat() * 0.5f)
                val offsetX = (random.nextFloat() - 0.5f) * maxRadius * 0.4f
                val offsetY = (random.nextFloat() - 0.5f) * maxRadius * 0.4f
                val alpha = color.alpha * (0.1f + random.nextFloat() * 0.15f)

                drawCircle(
                    color = color.copy(alpha = alpha),
                    center = Offset(centerX + offsetX, centerY + offsetY),
                    radius = radius
                )
            }
        }
    )
}

// ----------------------------------------------------------------------
// Atmospheric mesh backgrounds (Crimson / Midnight directions)
// ----------------------------------------------------------------------
@Composable
fun AtmosphericMeshBackground(
    modifier: Modifier = Modifier,
    colors: List<Color> = listOf(
        ArcluneTheme.colors.deep.copy(alpha = 0.4f),
        ArcluneTheme.colors.accent.copy(alpha = 0.15f),
        Color.Transparent
    ),
    centerOffset: Offset = Offset(0.5f, 0.3f),
    radiusFraction: Float = 0.9f
): Modifier = modifier.drawBehind {
    val center = Offset(size.width * centerOffset.x, size.height * centerOffset.y)
    val radius = size.width * radiusFraction

    drawRect(
        brush = Brush.radialGradient(
            colors = colors,
            center = center,
            radius = radius
        )
    )
}

// ----------------------------------------------------------------------
// Radial glow behind player artwork
// ----------------------------------------------------------------------
@Composable
fun ArtworkGlow(
    modifier: Modifier = Modifier,
    glowColor: Color = ArcluneTheme.colors.glow,
    intensity: Float = 0.35f
): Modifier = modifier.drawBehind {
    val center = Offset(size.width / 2f, size.height * 0.35f)
    val radius = size.width * 0.85f

    drawRect(
        brush = Brush.radialGradient(
            colors = listOf(
                glowColor.copy(alpha = intensity),
                glowColor.copy(alpha = intensity * 0.3f),
                Color.Transparent
            ),
            center = center,
            radius = radius
        )
    )
}

// ----------------------------------------------------------------------
// Vignette overlay for text contrast
// ----------------------------------------------------------------------
@Composable
fun VignetteOverlay(
    modifier: Modifier = Modifier,
    startAlpha: Float = 0f,
    midAlpha: Float = 0.45f,
    endAlpha: Float = 1f,
    baseColor: Color = ArcluneTheme.colors.primaryBg
): Modifier = modifier.drawBehind {
    drawRect(
        brush = Brush.verticalGradient(
            0.0f to baseColor.copy(alpha = startAlpha),
            0.45f to baseColor.copy(alpha = midAlpha),
            0.80f to baseColor.copy(alpha = (midAlpha * 2f).coerceAtMost(1f)),
            1.0f to baseColor.copy(alpha = endAlpha)
        )
    )
}

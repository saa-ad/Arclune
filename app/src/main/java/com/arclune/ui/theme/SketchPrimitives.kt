package com.arclune.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.min
import kotlin.random.Random

// ----------------------------------------------------------------------
// Paper texture overlay (Sketch direction)
// ----------------------------------------------------------------------
@Composable
fun PaperTextureOverlay(
    modifier: Modifier = Modifier,
    intensity: Float = 0.04f,
    color: Color = ArcluneTheme.colors.paperLine
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                val width = size.width
                val height = size.height
                val random = Random(42)
                val step = 4f

                var y = 0f
                while (y < height) {
                    var x = 0f
                    while (x < width) {
                        val alpha = (random.nextFloat() - 0.5f) * 2f * intensity
                        if (alpha > 0f) {
                            drawRect(
                                color = color.copy(alpha = alpha),
                                topLeft = Offset(x, y),
                                size = Size(step, step)
                            )
                        }
                        x += step
                    }
                    y += step
                }

                // Faint horizontal paper ruling
                var lineY = 0f
                while (lineY < height) {
                    drawLine(
                        color = color.copy(alpha = intensity * 0.6f),
                        start = Offset(0f, lineY),
                        end = Offset(width, lineY),
                        strokeWidth = 0.5f
                    )
                    lineY += 24f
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
// ----------------------------------------------------------------------
@Composable
fun SketchStroke(
    modifier: Modifier = Modifier,
    color: Color = ArcluneTheme.colors.ink,
    strokeWidth: Float = 1.5f,
    roughness: Float = 0.3f
): Modifier = modifier.drawBehind {
    val path = Path()
    val w = size.width
    val h = size.height
    val r = 12f

    // Rounded rect with slight wobble for a hand-drawn feel
    val wobble = roughness * 4f
    path.moveTo(r, 0f)
    path.lineTo(w - r, 0f)
    path.quadraticBezierTo(w + wobble, 0f, w, r)
    path.lineTo(w, h - r)
    path.quadraticBezierTo(w, h + wobble, w - r, h)
    path.lineTo(r, h)
    path.quadraticBezierTo(-wobble, h, 0f, h - r)
    path.lineTo(0f, r)
    path.quadraticBezierTo(0f, -wobble, r, 0f)
    path.close()

    drawPath(
        path = path,
        color = color,
        style = Stroke(
            width = strokeWidth,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
            pathEffect = PathEffect.cornerPathEffect(2f)
        )
    )
}

// ----------------------------------------------------------------------
// Hand-drawn underline (Sketch direction)
// ----------------------------------------------------------------------
@Composable
fun HandDrawnUnderline(
    modifier: Modifier = Modifier,
    color: Color = ArcluneTheme.colors.accent,
    thickness: Float = 2f,
    wobble: Float = 3f
): Modifier = modifier.drawBehind {
    val path = Path()
    val w = size.width
    val y = size.height - 2f
    val segments = 6
    val segWidth = w / segments.toFloat()
    for (i in 0..segments) {
        val x = i.toFloat() * segWidth
        val offset = if (i % 2 == 0) wobble else -wobble * 0.5f
        if (i == 0) path.moveTo(x, y + offset) else path.lineTo(x, y + offset)
    }
    drawPath(
        path = path,
        color = color,
        style = Stroke(
            width = thickness,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
    )
}

// ----------------------------------------------------------------------
// Layered paper card background (Sketch direction)
// ----------------------------------------------------------------------
@Composable
fun PaperCardBackground(
    modifier: Modifier = Modifier,
    elevation: Int = 1,
    paperColor: Color = ArcluneTheme.colors.elevatedSurface,
    shadowColor: Color = Color.Black.copy(alpha = 0.1f)
): Modifier {
    val isSketch = ArcluneTheme.isSketch()
    val paperLineColor = ArcluneTheme.colors.paperLine
    val density = LocalDensity.current
    val shadowPx = with(density) { elevation.dp.toPx() }
    // Deterministic subtle tilt so stacked paper feels organic but stable
    val tilt = (Random(7).nextFloat() - 0.5f) * 1.5f

    return modifier
        .background(paperColor)
        .graphicsLayer {
            if (isSketch && elevation > 0) {
                rotationZ = tilt
            }
            shadowElevation = shadowPx
            // shadowColor is intentionally unused: GraphicsLayerScope.ambientShadowColor/
            // spotShadowColor follow the theme surface; kept in signature for API stability.
        }
        .drawBehind {
            if (isSketch) {
                val random = Random(11)
                val w = size.width
                val h = size.height
                var y = 0f
                while (y < h) {
                    var x = 0f
                    while (x < w) {
                        val alpha = (random.nextFloat() - 0.5f) * 0.06f
                        if (alpha > 0f) {
                            drawRect(
                                color = paperLineColor.copy(alpha = alpha),
                                topLeft = Offset(x, y),
                                size = Size(8f, 8f)
                            )
                        }
                        x += 8f
                    }
                    y += 8f
                }
            }
        }
}

// ----------------------------------------------------------------------
// Tape strip decoration (Sketch direction)
// ----------------------------------------------------------------------
@Composable
fun TapeStrip(
    modifier: Modifier = Modifier,
    width: Dp = 60.dp,
    angle: Float = -3f,
    color: Color = Color.White.copy(alpha = 0.7f)
) {
    Canvas(
        modifier = modifier
            .graphicsLayer { rotationZ = angle }
            .size(width, 24.dp),
        onDraw = {
            val w = size.width
            val path = Path().apply {
                moveTo(0f, 4f)
                lineTo(w, 0f)
                lineTo(w, 20f)
                lineTo(0f, 24f)
                close()
            }
            drawPath(
                path = path,
                color = color,
                style = Stroke(
                    width = 0.5f,
                    cap = StrokeCap.Round
                )
            )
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
    )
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

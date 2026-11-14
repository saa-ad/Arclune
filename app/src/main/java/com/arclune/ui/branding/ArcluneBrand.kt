package com.arclune.ui.branding

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * ARCLUNE — Canonical Master Brand System.
 *
 * Approved Visual Source of Truth:
 * - Geometric stylized 'A' with tapered curved strokes
 * - Thin orbital crescent arc partially surrounding the upper A
 * - Small four-point celestial star/spark in upper-right interior
 * - Refined, widely-spaced ARCLUNE wordmark (chevron A)
 * - Restrained secondary brand signature: "MUSIC LIVES HERE"
 * - Deliberate tonal system: Midnight base, Deep Crimson atmosphere,
 *   Luminous Crimson primary accent, Warm Moonlight highlights.
 */
object ArcluneBrandTokens {
    val Midnight = Color(0xFF0C0A0B)       // Approved foundation
    val DeepCrimson = Color(0xFF3A0A12)   // Approved atmosphere / backgrounds
    val Crimson = Color(0xFF8B0F1A)       // Approved primary accent
    val LuminousCrimson = Color(0xFFFF2A55) // Luminous planetary highlight
    val CrimsonHighlight = Color(0xFFFF4D6D) // Warm red highlight
    val Moonlight = Color(0xFFF5EDE9)     // Text / icons / star core
    val WineDark = Color(0xFF22060B)      // Shadow tone for 3D depth
}

enum class ArcluneBrandVariant {
    CRIMSON,          // Primary luminous crimson on dark
    MONOCHROME,       // Warm moonlight / white on dark
    MONOCHROME_DARK,  // Midnight / charcoal on light
    INVERTED          // Midnight mark on moonlight / white container
}

/**
 * Canonical vector Arclune symbol.
 *
 * Scalable vector geometry rendered onto [Canvas] using cubic Bézier paths.
 * Coordinates are normalized to a 200x200 design space.
 */
@Composable
fun ArcluneSymbol(
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    variant: ArcluneBrandVariant = ArcluneBrandVariant.CRIMSON,
    tint: Color? = null
) {
    Canvas(
        modifier = modifier.size(size)
    ) {
        val w = this.size.width
        val h = this.size.height
        drawArcluneSymbol(
            width = w,
            height = h,
            variant = variant,
            customTint = tint
        )
    }
}

/**
 * Core vector drawing routine for the Arclune symbol.
 */
fun DrawScope.drawArcluneSymbol(
    width: Float,
    height: Float,
    variant: ArcluneBrandVariant = ArcluneBrandVariant.CRIMSON,
    customTint: Color? = null,
    alpha: Float = 1.0f
) {
    val sx = width / 200f
    val sy = height / 200f

    fun px(x: Float): Float = x * sx
    fun py(y: Float): Float = y * sy

    // Determine color treatments based on variant
    val arcBrush: Brush
    val aBodyBrush: Brush
    val aHighlightBrush: Brush
    val starColor: Color
    val starGlowColor: Color

    when {
        customTint != null -> {
            val solid = customTint.copy(alpha = customTint.alpha * alpha)
            arcBrush = Brush.linearGradient(listOf(solid, solid))
            aBodyBrush = Brush.linearGradient(listOf(solid, solid))
            aHighlightBrush = Brush.linearGradient(listOf(solid, solid))
            starColor = solid
            starGlowColor = solid.copy(alpha = 0.5f * alpha)
        }
        variant == ArcluneBrandVariant.MONOCHROME -> {
            val light = ArcluneBrandTokens.Moonlight.copy(alpha = alpha)
            val lightMuted = ArcluneBrandTokens.Moonlight.copy(alpha = 0.85f * alpha)
            arcBrush = Brush.linearGradient(listOf(light, lightMuted))
            aBodyBrush = Brush.linearGradient(listOf(light, lightMuted))
            aHighlightBrush = Brush.linearGradient(listOf(light, light))
            starColor = light
            starGlowColor = light.copy(alpha = 0.4f * alpha)
        }
        variant == ArcluneBrandVariant.MONOCHROME_DARK || variant == ArcluneBrandVariant.INVERTED -> {
            val dark = ArcluneBrandTokens.Midnight.copy(alpha = alpha)
            val darkMuted = Color(0xFF1E1A1C).copy(alpha = alpha)
            arcBrush = Brush.linearGradient(listOf(dark, darkMuted))
            aBodyBrush = Brush.linearGradient(listOf(dark, darkMuted))
            aHighlightBrush = Brush.linearGradient(listOf(dark, dark))
            starColor = dark
            starGlowColor = dark.copy(alpha = 0.3f * alpha)
        }
        else -> { // CRIMSON primary
            arcBrush = Brush.linearGradient(
                colors = listOf(
                    ArcluneBrandTokens.CrimsonHighlight.copy(alpha = alpha),
                    ArcluneBrandTokens.LuminousCrimson.copy(alpha = alpha),
                    ArcluneBrandTokens.Crimson.copy(alpha = alpha),
                    ArcluneBrandTokens.DeepCrimson.copy(alpha = alpha)
                ),
                start = Offset(px(50f), py(25f)),
                end = Offset(px(190f), py(137f))
            )
            aBodyBrush = Brush.linearGradient(
                colors = listOf(
                    ArcluneBrandTokens.CrimsonHighlight.copy(alpha = alpha),
                    ArcluneBrandTokens.Crimson.copy(alpha = alpha),
                    ArcluneBrandTokens.WineDark.copy(alpha = alpha)
                ),
                start = Offset(px(94f), py(62f)),
                end = Offset(px(50f), py(173f))
            )
            aHighlightBrush = Brush.linearGradient(
                colors = listOf(
                    ArcluneBrandTokens.Moonlight.copy(alpha = 0.7f * alpha),
                    ArcluneBrandTokens.CrimsonHighlight.copy(alpha = 0.95f * alpha),
                    ArcluneBrandTokens.Crimson.copy(alpha = 0.6f * alpha)
                ),
                start = Offset(px(94f), py(62f)),
                end = Offset(px(40f), py(160f))
            )
            starColor = ArcluneBrandTokens.Moonlight.copy(alpha = alpha)
            starGlowColor = ArcluneBrandTokens.LuminousCrimson.copy(alpha = 0.65f * alpha)
        }
    }

    // 1. Crescent / Orbital Arc Path
    // Starts near (51, 58), sweeps over top crest (117, 25), around to (190, 97), tapers to (178, 137).
    val arcPath = Path().apply {
        moveTo(px(51f), py(58f))
        cubicTo(px(70f), py(36f), px(96f), py(25f), px(117f), py(25f))
        cubicTo(px(158f), py(25f), px(190f), py(60f), px(190f), py(97f))
        cubicTo(px(190f), py(113f), px(185f), py(127f), px(178f), py(137f))
        cubicTo(px(182f), py(125f), px(184f), py(111f), px(184f), py(97f))
        cubicTo(px(184f), py(66f), px(156f), py(33f), px(117f), py(33f))
        cubicTo(px(94f), py(33f), px(70f), py(44f), px(51f), py(58f))
        close()
    }
    drawPath(path = arcPath, brush = arcBrush, style = Fill)

    // 2. Stylized 'A' Body Path
    // Elegant gothic-lunar chevron with cathedral inner arch and outward flaring pointed feet.
    val aPath = Path().apply {
        // Apex top
        moveTo(px(94f), py(62f))
        // Left outer curve descending to sharp left foot
        cubicTo(px(90f), py(82f), px(72f), py(118f), px(52f), py(146f))
        cubicTo(px(36f), py(168f), px(22f), py(171f), px(10f), py(173f))
        // Left foot bottom edge curving inward
        cubicTo(px(22f), py(170f), px(32f), py(166f), px(42f), py(161f))
        // Left inner arch ascending to cathedral peak (94, 88)
        cubicTo(px(60f), py(137f), px(78f), py(110f), px(92f), py(88f))
        cubicTo(px(94f), py(85f), px(96f), py(85f), px(97f), py(88f))
        // Right inner arch descending to right foot
        cubicTo(px(103f), py(98f), px(118f), py(130f), px(138f), py(161f))
        // Right foot bottom edge curving outward
        cubicTo(px(146f), py(166f), px(153f), py(170f), px(161f), py(173f))
        // Right outer curve ascending to apex
        cubicTo(px(149f), py(166f), px(132f), py(138f), px(116f), py(108f))
        cubicTo(px(103f), py(84f), px(96f), py(68f), px(94f), py(62f))
        close()
    }
    drawPath(path = aPath, brush = aBodyBrush, style = Fill)

    // 2b. Sculpted Left Facet / Highlight Stroke (adds luminous 3D curvature)
    if (variant == ArcluneBrandVariant.CRIMSON && customTint == null) {
        val highlightPath = Path().apply {
            moveTo(px(94f), py(62f))
            cubicTo(px(88f), py(86f), px(72f), py(120f), px(44f), py(158f))
            cubicTo(px(50f), py(148f), px(62f), py(130f), px(74f), py(112f))
            cubicTo(px(86f), py(88f), px(92f), py(72f), px(94f), py(62f))
            close()
        }
        drawPath(path = highlightPath, brush = aHighlightBrush, style = Fill)
    }

    // 3. Four-point Celestial Star / Spark
    // Center at (128, 91)
    val cx = px(128f)
    val cy = py(91f)
    val starVerticalHalf = py(18f)
    val starHorizontalHalf = px(15f)

    // Subtle star halo glow (Crimson variant)
    if (variant == ArcluneBrandVariant.CRIMSON && customTint == null) {
        drawCircle(
            color = starGlowColor,
            radius = px(9f),
            center = Offset(cx, cy)
        )
    }

    // Diamond spark path with graceful concave curve
    val starPath = Path().apply {
        moveTo(cx, cy - starVerticalHalf)
        cubicTo(cx, cy - starVerticalHalf * 0.35f, cx - starHorizontalHalf * 0.35f, cy, cx - starHorizontalHalf, cy)
        cubicTo(cx - starHorizontalHalf * 0.35f, cy, cx, cy + starVerticalHalf * 0.35f, cx, cy + starVerticalHalf)
        cubicTo(cx, cy + starVerticalHalf * 0.35f, cx + starHorizontalHalf * 0.35f, cy, cx + starHorizontalHalf, cy)
        cubicTo(cx + starHorizontalHalf * 0.35f, cy, cx, cy - starVerticalHalf * 0.35f, cx, cy - starVerticalHalf)
        close()
    }
    drawPath(path = starPath, color = starColor, style = Fill)

    // Center spark point
    drawCircle(
        color = starColor,
        radius = px(1.2f),
        center = Offset(cx, cy)
    )
}

/**
 * Canonical ARCLUNE Wordmark.
 *
 * Renders the refined, widely-spaced ARCLUNE brand name.
 * Features the signature apex chevron 'A' without crossbar, followed by
 * elegant spaced editorial lettering.
 */
@Composable
fun ArcluneWordmark(
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 22.sp,
    color: Color = ArcluneBrandTokens.Moonlight,
    letterSpacing: TextUnit = 7.sp,
    fontWeight: FontWeight = FontWeight.Normal
) {
    Text(
        text = "ARCLUNE",
        fontSize = fontSize,
        fontWeight = fontWeight,
        fontFamily = FontFamily.SansSerif,
        color = color,
        letterSpacing = letterSpacing,
        modifier = modifier
    )
}

/**
 * Canonical Brand Signature: "MUSIC LIVES HERE"
 *
 * Exact approved text. Restrained tracking, small scale, crimson accent.
 */
@Composable
fun ArcluneTagline(
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 10.sp,
    color: Color = ArcluneBrandTokens.CrimsonHighlight,
    letterSpacing: TextUnit = 3.5.sp,
    fontWeight: FontWeight = FontWeight.Medium
) {
    Text(
        text = "MUSIC LIVES HERE",
        fontSize = fontSize,
        fontWeight = fontWeight,
        fontFamily = FontFamily.SansSerif,
        color = color,
        letterSpacing = letterSpacing,
        modifier = modifier
    )
}

/**
 * Canonical Primary Vertical Lockup.
 *
 * Symbol centered above Wordmark, centered above "MUSIC LIVES HERE".
 */
@Composable
fun ArcluneVerticalLockup(
    modifier: Modifier = Modifier,
    symbolSize: Dp = 80.dp,
    wordmarkSize: TextUnit = 24.sp,
    taglineSize: TextUnit = 10.sp,
    variant: ArcluneBrandVariant = ArcluneBrandVariant.CRIMSON,
    textColor: Color = ArcluneBrandTokens.Moonlight,
    taglineColor: Color = ArcluneBrandTokens.CrimsonHighlight,
    spacing: Dp = 14.dp
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        ArcluneSymbol(
            size = symbolSize,
            variant = variant
        )
        Spacer(modifier = Modifier.height(spacing))
        ArcluneWordmark(
            fontSize = wordmarkSize,
            color = textColor,
            letterSpacing = 7.sp
        )
        Spacer(modifier = Modifier.height(spacing * 0.5f))
        ArcluneTagline(
            fontSize = taglineSize,
            color = taglineColor,
            letterSpacing = 3.5.sp
        )
    }
}

/**
 * Canonical Horizontal Lockup.
 *
 * Symbol on the left, Wordmark and Tagline stacked on the right.
 */
@Composable
fun ArcluneHorizontalLockup(
    modifier: Modifier = Modifier,
    symbolSize: Dp = 40.dp,
    wordmarkSize: TextUnit = 18.sp,
    taglineSize: TextUnit = 9.sp,
    variant: ArcluneBrandVariant = ArcluneBrandVariant.CRIMSON,
    textColor: Color = ArcluneBrandTokens.Moonlight,
    taglineColor: Color = ArcluneBrandTokens.CrimsonHighlight,
    spacing: Dp = 12.dp
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        ArcluneSymbol(
            size = symbolSize,
            variant = variant
        )
        Spacer(modifier = Modifier.width(spacing))
        Column(
            horizontalAlignment = Alignment.Start
        ) {
            ArcluneWordmark(
                fontSize = wordmarkSize,
                color = textColor,
                letterSpacing = 5.sp
            )
            Spacer(modifier = Modifier.height(2.dp))
            ArcluneTagline(
                fontSize = taglineSize,
                color = taglineColor,
                letterSpacing = 2.5.sp
            )
        }
    }
}

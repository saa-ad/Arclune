package com.arclune.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.QueueMusic
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arclune.ui.theme.AeroAqua
import com.arclune.ui.theme.AeroDarkBorderStrong
import com.arclune.ui.theme.AeroDarkTextPrimary
import com.arclune.ui.theme.AeroDeepSky
import com.arclune.ui.theme.AeroFreshGreen
import com.arclune.ui.theme.AeroGlassBorder
import com.arclune.ui.theme.AeroLeafGreen
import com.arclune.ui.theme.AeroSky
import com.arclune.ui.theme.AeroTextPrimary
import com.arclune.ui.theme.ArcluneSeekBarTokens
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.theme.ArcluneThemeVariant
import com.arclune.ui.theme.PaperCardBackground
import com.arclune.ui.theme.SketchGraphiteDivider
import com.arclune.ui.theme.SketchStroke
import com.arclune.ui.theme.TornEdge
import com.arclune.ui.theme.tornPaperEdge
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

// ── Touch Interaction Modifiers ──────────────────────────────────────────────

/**
 * Spring-based touch compression modifier.
 * Compresses element down to [pressedScale] (default 0.96f) on press,
 * and springs back on release using [ArcluneMotion.springPress].
 * When reduced motion is active, returns Modifier without scale transformation.
 */
@Composable
fun Modifier.arclunePress(
    interactionSource: MutableInteractionSource,
    enabled: Boolean = true,
    pressedScale: Float = 0.96f
): Modifier {
    val isReducedMotion = ArcluneTheme.isReducedMotion
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (enabled && isPressed && !isReducedMotion) pressedScale else 1.0f,
        animationSpec = if (isReducedMotion) snap() else ArcluneTheme.motion.springPress,
        label = "arclunePressScale"
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Desktop-only pointer hover feedback (1.02x over 150ms EaseOutCubic) with a
 * sensible [hoverDelayMillis] debounce so quick cursor sweeps don't flicker.
 * Strictly filters for [PointerType.Mouse] — inert on touchscreens and when
 * reduced motion is active.
 */
@Composable
fun Modifier.arcluneDesktopHover(
    enabled: Boolean = true,
    hoverScale: Float = 1.02f,
    hoverDelayMillis: Long = 60L
): Modifier {
    val isReducedMotion = ArcluneTheme.isReducedMotion
    var pointerHovering by remember { mutableStateOf(false) }
    var hoverActive by remember { mutableStateOf(false) }

    LaunchedEffect(pointerHovering, enabled, isReducedMotion) {
        if (pointerHovering && enabled && !isReducedMotion) {
            if (hoverDelayMillis > 0L) {
                delay(hoverDelayMillis)
            }
            hoverActive = true
        } else {
            hoverActive = false
        }
    }

    val scale by animateFloatAsState(
        targetValue = if (hoverActive) hoverScale else 1.0f,
        animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 150, easing = EaseOutCubic),
        label = "arcluneDesktopHoverScale"
    )

    val hoverInputModifier = if (enabled) {
        Modifier.pointerInput(enabled) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Main)
                    val isMouse = event.changes.any { it.type == PointerType.Mouse }
                    if (isMouse) {
                        when (event.type) {
                            PointerEventType.Enter -> pointerHovering = true
                            PointerEventType.Exit -> pointerHovering = false
                        }
                    } else if (pointerHovering && event.changes.any { it.type == PointerType.Touch }) {
                        pointerHovering = false
                    }
                }
            }
        }
    } else {
        Modifier
    }

    return this
        .then(hoverInputModifier)
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
}

/**
 * Crossfades between icon vectors with a restrained transition blur and
 * EaseOutCubic timing. Collapses to an instant swap when reduced motion is active.
 */
@Composable
fun ArcluneCrossfadeIcon(
    imageVector: ImageVector,
    contentDescription: String?,
    tint: Color,
    modifier: Modifier = Modifier,
    isReducedMotion: Boolean = ArcluneTheme.isReducedMotion
) {
    AnimatedContent(
        targetState = imageVector,
        transitionSpec = {
            if (isReducedMotion) {
                EnterTransition.None togetherWith ExitTransition.None
            } else {
                fadeIn(tween(durationMillis = 160, easing = EaseOutCubic)) togetherWith
                    fadeOut(tween(durationMillis = 120, easing = EaseOutCubic))
            }
        },
        label = "arcluneCrossfadeIcon"
    ) { targetIcon ->
        val blurRadius by animateDpAsState(
            targetValue = if (transition.isRunning && !isReducedMotion) 1.5.dp else 0.dp,
            animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 140, easing = EaseOutCubic),
            label = "arcluneCrossfadeIconBlur"
        )
        val blurModifier = if (blurRadius > 0.05.dp) {
            Modifier.blur(radius = blurRadius, edgeTreatment = BlurredEdgeTreatment.Unbounded)
        } else {
            Modifier
        }
        Icon(
            imageVector = targetIcon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = modifier.then(blurModifier)
        )
    }
}

/**
 * Restrained vertical mask reveal for artwork containers (180ms EaseOutCubic).
 * Collapses to an immediate full reveal when reduced motion is active.
 */
@Composable
fun Modifier.arcluneMaskReveal(
    key: Any? = Unit,
    isReducedMotion: Boolean = ArcluneTheme.isReducedMotion
): Modifier {
    if (isReducedMotion) return this
    val progress = remember(key) { Animatable(0f) }
    LaunchedEffect(key) {
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 180, easing = EaseOutCubic)
        )
    }
    return this
        .clipToBounds()
        .drawWithContent {
            val fraction = 0.86f + 0.14f * progress.value
            val insetY = size.height * (1f - fraction) * 0.5f
            clipRect(
                left = 0f,
                top = insetY,
                right = size.width,
                bottom = size.height - insetY
            ) {
                this@drawWithContent.drawContent()
            }
        }
        .graphicsLayer {
            alpha = 0.72f + 0.28f * progress.value
        }
}

/**
 * Backward compatibility alias for [arclunePress].
 */
@Deprecated(
    message = "Use Modifier.arclunePress instead.",
    replaceWith = ReplaceWith("arclunePress(interactionSource, enabled, pressedScale)")
)
@Composable
fun Modifier.crimsonPress(
    interactionSource: MutableInteractionSource,
    enabled: Boolean = true,
    pressedScale: Float = 0.96f
): Modifier = arclunePress(
    interactionSource = interactionSource,
    enabled = enabled,
    pressedScale = pressedScale
)

// ── ArcluneCard ──────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArcluneCard(
    modifier: Modifier = Modifier,
    variant: CardVariant = CardVariant.ELEVATED,
    shape: Shape? = null,
    elevation: Dp? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val isSketch = ArcluneTheme.config.variant == ArcluneThemeVariant.SKETCH
    val effectiveShape = shape ?: (if (isSketch) ArcluneTheme.shapes.organicMedium else ArcluneTheme.shapes.medium)

    val bgColor: Color
    val borderColor: Color
    val usePaperBg: Boolean
    when (variant) {
        CardVariant.ELEVATED -> {
            bgColor = ArcluneTheme.colors.elevatedSurface
            borderColor = ArcluneTheme.colors.border
            usePaperBg = false
        }
        CardVariant.OUTLINE -> {
            bgColor = ArcluneTheme.colors.secondaryBg
            borderColor = ArcluneTheme.colors.border
            usePaperBg = false
        }
        CardVariant.FILLED -> {
            bgColor = ArcluneTheme.colors.secondaryBg
            borderColor = Color.Transparent
            usePaperBg = false
        }
        CardVariant.PAPER -> {
            bgColor = ArcluneTheme.colors.elevatedSurface
            borderColor = ArcluneTheme.colors.borderStrong
            usePaperBg = true
        }
        CardVariant.TORN_PAPER -> {
            bgColor = ArcluneTheme.colors.elevatedSurface
            borderColor = ArcluneTheme.colors.borderStrong
            usePaperBg = true
        }
    }

    val clickAction = onClick
    val pressInteraction = remember(clickAction) { MutableInteractionSource() }
    val isPressed by pressInteraction.collectIsPressedAsState()
    val pressFeedbackEnabled = clickAction != null && !(usePaperBg && isSketch)
    val pressScale by animateFloatAsState(
        targetValue = if (pressFeedbackEnabled && isPressed) 0.98f else 1f,
        animationSpec = if (ArcluneTheme.isReducedMotion) tween(0)
        else ArcluneTheme.motion.fast,
        label = "arcluneCardPress"
    )

    val shadowElevation = elevation ?: if (variant == CardVariant.ELEVATED) ArcluneTheme.shadows.cardElevation else 0.dp

    val baseModifier = modifier
        .fillMaxWidth()
        .then(if (shadowElevation > 0.dp && !isSketch) Modifier.shadow(shadowElevation, effectiveShape) else Modifier)
        .clip(effectiveShape)
        .graphicsLayer {
            scaleX = pressScale
            scaleY = pressScale
        }
        .let {
            if (clickAction != null) {
                it.clickable(
                    interactionSource = pressInteraction,
                    indication = LocalIndication.current,
                    role = Role.Button,
                    onClick = clickAction
                )
            } else it
        }

    if (usePaperBg && isSketch) {
        val paperModifier = baseModifier
            .then(PaperCardBackground(elevation = 2, paperColor = bgColor))
            .then(
                if (variant == CardVariant.TORN_PAPER) Modifier.tornPaperEdge(edge = TornEdge.BOTTOM)
                else Modifier
            )
        Box(modifier = paperModifier, contentAlignment = Alignment.TopStart) {
            content()
        }
    } else {
        baseModifier
            .background(bgColor, shape = effectiveShape)
            .border(if (borderColor != Color.Transparent) 1.dp else 0.dp, borderColor, effectiveShape)
            .let { Box(modifier = it, contentAlignment = Alignment.TopStart) { content() } }
    }
}

enum class CardVariant { ELEVATED, OUTLINE, FILLED, PAPER, TORN_PAPER }

// ── ArcluneQueueCard ──────────────────────────────────────────────────────────

/**
 * Theme-aware queue preview card.
 *
 * In Crimson: Clean elevated surface with subtle border, 10dp rounded corners, and accent queue details.
 * In Aero: Glassmorphic card surface with queue icon, aqua/sky tint, and bold uppercase header.
 * In Sketch: Paper card with organic geometry and ink border.
 *
 * Guarantees accessible 48dp minimum touch bounds and click action opening the queue sheet.
 */
@Composable
fun ArcluneQueueCard(
    queueInfo: String?,
    title: String?,
    artist: String?,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val isAero = ArcluneTheme.config.variant == ArcluneThemeVariant.AERO
    val isSketch = ArcluneTheme.config.variant == ArcluneThemeVariant.SKETCH

    val cardShape = when {
        isSketch -> ArcluneTheme.shapes.organicMedium
        isAero -> RoundedCornerShape(12.dp)
        else -> RoundedCornerShape(10.dp)
    }

    val trackDesc = if (!artist.isNullOrBlank()) "$title by $artist" else (title ?: "No track")
    val queueDesc = if (!queueInfo.isNullOrBlank()) "$queueInfo: $trackDesc" else "Up next: $trackDesc"

    val cardModifier = modifier
        .fillMaxWidth()
        .defaultMinSize(minHeight = 48.dp)
        .semantics(mergeDescendants = true) {
            this.contentDescription = queueDesc
            if (onClick != null) {
                this.role = Role.Button
            }
        }

    if (isAero) {
        AeroCard(
            modifier = cardModifier,
            shape = cardShape,
            elevation = 3.dp,
            onClick = onClick
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.QueueMusic,
                            contentDescription = null,
                            tint = ArcluneTheme.colors.accent,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "UP NEXT",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                letterSpacing = 1.0.sp
                            ),
                            color = ArcluneTheme.colors.textMuted,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (!queueInfo.isNullOrBlank()) {
                        Text(
                            text = queueInfo,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = ArcluneTheme.colors.accent,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = title ?: "No track",
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = ArcluneTheme.colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!artist.isNullOrBlank()) {
                    Text(
                        text = artist,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                        color = ArcluneTheme.colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    } else {
        ArcluneCard(
            modifier = cardModifier,
            variant = if (isSketch) CardVariant.PAPER else CardVariant.ELEVATED,
            shape = cardShape,
            onClick = onClick
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "UP NEXT",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                letterSpacing = 0.8.sp
                            ),
                            color = ArcluneTheme.colors.textMuted,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (onClick != null) {
                            Text(
                                text = "• Tap to view queue",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                color = ArcluneTheme.colors.accent.copy(alpha = 0.85f)
                            )
                        }
                    }
                    if (!queueInfo.isNullOrBlank()) {
                        Text(
                            text = queueInfo,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = ArcluneTheme.colors.accent
                        )
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = title ?: "No track",
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    color = ArcluneTheme.colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!artist.isNullOrBlank()) {
                    Text(
                        text = artist,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                        color = ArcluneTheme.colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

// ── ArcluneButton ────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArcluneButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: ButtonVariant = ButtonVariant.PRIMARY,
    size: ButtonSize = ButtonSize.MEDIUM,
    shape: Shape? = null,
    contentPadding: PaddingValues? = null,
    icon: ImageVector? = null,
    iconPosition: IconPosition = IconPosition.START,
    enabled: Boolean = true,
    fullWidth: Boolean = false
) {
    val isAero = ArcluneTheme.config.variant == ArcluneThemeVariant.AERO
    val isSketch = ArcluneTheme.config.variant == ArcluneThemeVariant.SKETCH
    val isDark = ArcluneTheme.config.darkTheme

    val horizontalPadding: Dp
    val verticalPadding: Dp
    val textStyle: androidx.compose.ui.text.TextStyle
    val iconSize: Dp
    when (size) {
        ButtonSize.SMALL -> {
            horizontalPadding = 12.dp
            verticalPadding = 6.dp
            textStyle = MaterialTheme.typography.labelMedium
            iconSize = 16.dp
        }
        ButtonSize.MEDIUM -> {
            horizontalPadding = 16.dp
            verticalPadding = 10.dp
            textStyle = MaterialTheme.typography.labelLarge
            iconSize = 18.dp
        }
        ButtonSize.LARGE -> {
            horizontalPadding = 24.dp
            verticalPadding = 14.dp
            textStyle = MaterialTheme.typography.titleMedium
            iconSize = 20.dp
        }
        ButtonSize.HERO -> {
            horizontalPadding = 32.dp
            verticalPadding = 18.dp
            textStyle = MaterialTheme.typography.headlineSmall
            iconSize = 24.dp
        }
    }

    val resolvedShape = shape ?: when {
        isSketch -> ArcluneTheme.shapes.organicMedium
        isAero -> RoundedCornerShape(24.dp)
        else -> ArcluneTheme.shapes.medium
    }

    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }

    if (isAero) {
        val backgroundBrush = when (variant) {
            ButtonVariant.PRIMARY -> Brush.verticalGradient(listOf(AeroAqua, AeroDeepSky))
            ButtonVariant.ACCENT -> Brush.verticalGradient(listOf(AeroFreshGreen, AeroLeafGreen))
            ButtonVariant.SECONDARY -> Brush.verticalGradient(
                listOf(
                    if (isDark) Color(0x331AA6C8) else Color(0xEEFFFFFF),
                    if (isDark) Color(0x22111822) else Color(0xD9E9FAFF)
                )
            )
            ButtonVariant.DESTRUCTIVE -> Brush.verticalGradient(
                listOf(Color(0xFFE53935), Color(0xFFB71C1C))
            )
            ButtonVariant.OUTLINE, ButtonVariant.GHOST -> null
        }

        val contentColor = when (variant) {
            ButtonVariant.PRIMARY, ButtonVariant.ACCENT, ButtonVariant.DESTRUCTIVE -> Color.White
            ButtonVariant.SECONDARY -> if (isDark) AeroSky else AeroTextPrimary
            ButtonVariant.OUTLINE -> if (isDark) AeroAqua else AeroDeepSky
            ButtonVariant.GHOST -> if (isDark) AeroDarkTextPrimary else AeroTextPrimary
        }

        val borderColor = when (variant) {
            ButtonVariant.PRIMARY, ButtonVariant.ACCENT, ButtonVariant.DESTRUCTIVE -> Color(0x80FFFFFF)
            ButtonVariant.SECONDARY -> if (isDark) AeroDarkBorderStrong else AeroGlassBorder
            ButtonVariant.OUTLINE -> if (isDark) AeroDarkBorderStrong else AeroGlassBorder
            ButtonVariant.GHOST -> Color.Transparent
        }

        val shadowElevation = when (variant) {
            ButtonVariant.ACCENT -> 6.dp
            ButtonVariant.PRIMARY, ButtonVariant.DESTRUCTIVE -> 4.dp
            ButtonVariant.SECONDARY -> 2.dp
            ButtonVariant.OUTLINE, ButtonVariant.GHOST -> 0.dp
        }

        val aeroPadding = contentPadding ?: PaddingValues(horizontal = horizontalPadding, vertical = verticalPadding)

        Box(
            modifier = modifier
                .then(if (fullWidth) Modifier.fillMaxWidth() else Modifier)
                .sizeIn(minHeight = 48.dp)
                .arclunePress(interactionSource = interactionSource, enabled = enabled, pressedScale = 0.96f)
                .then(
                    if (shadowElevation > 0.dp && enabled) {
                        Modifier.shadow(
                            elevation = shadowElevation,
                            shape = resolvedShape,
                            ambientColor = AeroAqua.copy(alpha = 0.3f),
                            spotColor = AeroDeepSky.copy(alpha = 0.4f)
                        )
                    } else Modifier
                )
                .clip(resolvedShape)
                .then(
                    if (backgroundBrush != null) {
                        Modifier.background(backgroundBrush)
                    } else Modifier
                )
                .then(
                    if (borderColor != Color.Transparent) {
                        Modifier.border(1.dp, borderColor, resolvedShape)
                    } else Modifier
                )
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    enabled = enabled,
                    role = Role.Button,
                    onClick = {
                        if (enabled) {
                            ArcluneHaptics.click(haptic)
                            onClick()
                        }
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Row(
                modifier = Modifier.padding(aeroPadding),
                horizontalArrangement = if (icon == null) Arrangement.Center else Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (icon != null && iconPosition == IconPosition.START) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = contentColor.copy(alpha = if (enabled) 1f else 0.4f),
                        modifier = Modifier.size(iconSize)
                    )
                }
                Text(
                    text = text,
                    style = textStyle,
                    color = contentColor.copy(alpha = if (enabled) 1f else 0.4f),
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (icon != null && iconPosition == IconPosition.END) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = contentColor.copy(alpha = if (enabled) 1f else 0.4f),
                        modifier = Modifier.size(iconSize)
                    )
                }
            }
        }
    } else {
        val containerColor: Color
        val contentColor: Color
        val borderColor: Color
        val shadowElevation: Dp
        when (variant) {
            ButtonVariant.PRIMARY, ButtonVariant.ACCENT -> {
                containerColor = ArcluneTheme.colors.accent
                contentColor = Color.White
                borderColor = Color.Transparent
                shadowElevation = 2.dp
            }
            ButtonVariant.SECONDARY -> {
                containerColor = ArcluneTheme.colors.elevatedSurface
                contentColor = ArcluneTheme.colors.accent
                borderColor = ArcluneTheme.colors.accent
                shadowElevation = 1.dp
            }
            ButtonVariant.OUTLINE -> {
                containerColor = Color.Transparent
                contentColor = ArcluneTheme.colors.accent
                borderColor = ArcluneTheme.colors.accent
                shadowElevation = 0.dp
            }
            ButtonVariant.GHOST -> {
                containerColor = Color.Transparent
                contentColor = ArcluneTheme.colors.textPrimary
                borderColor = Color.Transparent
                shadowElevation = 0.dp
            }
            ButtonVariant.DESTRUCTIVE -> {
                containerColor = ArcluneTheme.colors.error.copy(alpha = 0.15f)
                contentColor = ArcluneTheme.colors.error
                borderColor = ArcluneTheme.colors.error
                shadowElevation = 1.dp
            }
        }

        val paddingValues = contentPadding ?: PaddingValues(horizontal = horizontalPadding, vertical = verticalPadding)

        Surface(
            modifier = modifier
                .then(if (fullWidth) Modifier.fillMaxWidth() else Modifier)
                .sizeIn(minHeight = 48.dp)
                .arclunePress(interactionSource = interactionSource, enabled = enabled, pressedScale = 0.96f)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                enabled = enabled,
                role = Role.Button,
                onClick = {
                    if (enabled) {
                        ArcluneHaptics.click(haptic)
                        onClick()
                    }
                }
            )
            .then(
                if (isSketch && variant != ButtonVariant.GHOST) {
                    SketchStroke(
                        color = if (borderColor != Color.Transparent) borderColor else ArcluneTheme.colors.ink
                    )
                } else {
                    Modifier
                }
            ),
        shape = resolvedShape,
        color = if (enabled) containerColor else containerColor.copy(alpha = 0.4f),
        border = if (borderColor != Color.Transparent)
            BorderStroke(1.5.dp, if (enabled) borderColor else borderColor.copy(alpha = 0.4f))
        else null,
        shadowElevation = shadowElevation
    ) {
        Box(
            modifier = Modifier
                .padding(paddingValues),
            contentAlignment = Alignment.Center
        ) {
            Row(
                modifier = if (fullWidth) Modifier.fillMaxWidth() else Modifier,
                horizontalArrangement = if (icon == null) Arrangement.Center else Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (icon != null && iconPosition == IconPosition.START) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = contentColor.copy(alpha = if (enabled) 1f else 0.4f),
                        modifier = Modifier.size(iconSize)
                    )
                }
                Text(
                    text = text,
                    style = textStyle,
                    color = contentColor.copy(alpha = if (enabled) 1f else 0.4f),
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (icon != null && iconPosition == IconPosition.END) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = contentColor.copy(alpha = if (enabled) 1f else 0.4f),
                        modifier = Modifier.size(iconSize)
                    )
                }
            }
        }
    }
    }
}

enum class ButtonVariant { PRIMARY, SECONDARY, OUTLINE, GHOST, DESTRUCTIVE, ACCENT }
enum class ButtonSize { SMALL, MEDIUM, LARGE, HERO }
enum class IconPosition { START, END }

// ── ArcluneIconButton ────────────────────────────────────────────────────────

enum class IconButtonVariant {
    STANDARD,
    ACCENT,
    GHOST,
    HERO_PRIMARY,
    TRANSPARENT,
    FAVORITE_ACTIVE
}

enum class IconButtonSize(val buttonSize: Dp, val iconSize: Dp) {
    SMALL(32.dp, 18.dp),
    MEDIUM(40.dp, 22.dp),
    LARGE(48.dp, 26.dp),
    HERO(64.dp, 32.dp)
}

/**
 * Authoritative, accessible, theme-aware icon button primitive with custom composable content.
 * Guarantees a minimum 48dp x 48dp interactive touch target while permitting
 * independent visual button and icon sizes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArcluneIconButton(
    onClick: () -> Unit,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    variant: IconButtonVariant = IconButtonVariant.STANDARD,
    size: IconButtonSize = IconButtonSize.MEDIUM,
    customButtonSize: Dp? = null,
    containerColor: Color? = null,
    shape: Shape? = null,
    enabled: Boolean = true,
    content: @Composable () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }

    val resolvedButtonSize = customButtonSize ?: when (variant) {
        IconButtonVariant.HERO_PRIMARY -> 64.dp
        else -> size.buttonSize
    }

    val isAero = ArcluneTheme.config.variant == ArcluneThemeVariant.AERO
    val isSketch = ArcluneTheme.config.variant == ArcluneThemeVariant.SKETCH
    val isDark = ArcluneTheme.config.darkTheme
    val resolvedShape = shape ?: (if (isSketch) ArcluneTheme.shapes.organicSmall else CircleShape)

    Box(
        modifier = modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .arclunePress(interactionSource = interactionSource, enabled = enabled, pressedScale = 0.94f)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = {
                    if (enabled) {
                        ArcluneHaptics.click(haptic)
                        onClick()
                    }
                }
            )
            .semantics(mergeDescendants = true) {
                if (contentDescription != null) {
                    this.contentDescription = contentDescription
                }
                this.role = Role.Button
            },
        contentAlignment = Alignment.Center
    ) {
        if (isAero) {
            val isAeroPrimary = variant == IconButtonVariant.HERO_PRIMARY ||
                    variant == IconButtonVariant.ACCENT ||
                    variant == IconButtonVariant.FAVORITE_ACTIVE

            val isGhost = variant == IconButtonVariant.GHOST || variant == IconButtonVariant.TRANSPARENT

            val backgroundBrush = when {
                containerColor != null -> SolidColor(containerColor)
                isGhost -> null
                isAeroPrimary -> Brush.verticalGradient(listOf(AeroFreshGreen, AeroLeafGreen))
                else -> Brush.verticalGradient(
                    listOf(
                        if (isDark) Color(0x401AA6C8) else Color(0xEEFFFFFF),
                        if (isDark) Color(0x20111822) else Color(0xD9E9FAFF)
                    )
                )
            }

            val borderColor = when {
                isGhost -> Color.Transparent
                isAeroPrimary -> Color(0x80FFFFFF)
                isDark -> AeroDarkBorderStrong
                else -> AeroGlassBorder
            }

            val shadowElevation = when {
                isGhost -> 0.dp
                isAeroPrimary -> 6.dp
                else -> 2.dp
            }

            Box(
                modifier = Modifier
                    .size(resolvedButtonSize)
                    .then(
                        if (shadowElevation > 0.dp && enabled) {
                            Modifier.shadow(
                                elevation = shadowElevation,
                                shape = resolvedShape,
                                ambientColor = AeroAqua.copy(alpha = 0.3f),
                                spotColor = AeroDeepSky.copy(alpha = 0.4f)
                            )
                        } else Modifier
                    )
                    .clip(resolvedShape)
                    .then(
                        if (backgroundBrush != null) {
                            Modifier.background(backgroundBrush)
                        } else Modifier
                    )
                    .then(
                        if (borderColor != Color.Transparent) {
                            Modifier.border(
                                1.dp,
                                borderColor.copy(alpha = if (enabled) 1f else 0.4f),
                                resolvedShape
                            )
                        } else Modifier
                    )
                    .then(
                        if (!isGhost) {
                            Modifier.drawWithContent {
                                drawContent()
                                // Top gloss highlight
                                drawCircle(
                                    brush = Brush.verticalGradient(
                                        colors = listOf(
                                            Color.White.copy(alpha = if (isAeroPrimary) 0.5f else 0.35f),
                                            Color.Transparent
                                        ),
                                        startY = 0f,
                                        endY = this.size.height * 0.5f
                                    ),
                                    radius = this.size.minDimension / 2f
                                )
                            }
                        } else Modifier
                    ),
                contentAlignment = Alignment.Center
            ) {
                content()
            }
        } else {
            val (defaultBg, _, defaultBorder) = when (variant) {
                IconButtonVariant.STANDARD -> Triple(
                    ArcluneTheme.colors.elevatedSurface,
                    ArcluneTheme.colors.textPrimary,
                    ArcluneTheme.colors.border.copy(alpha = 0.7f)
                )
                IconButtonVariant.ACCENT -> Triple(
                    ArcluneTheme.colors.accent.copy(alpha = 0.15f),
                    ArcluneTheme.colors.accent,
                    ArcluneTheme.colors.accent.copy(alpha = 0.3f)
                )
                IconButtonVariant.GHOST, IconButtonVariant.TRANSPARENT -> Triple(
                    Color.Transparent,
                    ArcluneTheme.colors.textSecondary,
                    Color.Transparent
                )
                IconButtonVariant.HERO_PRIMARY -> Triple(
                    ArcluneTheme.colors.accent,
                    Color.White,
                    Color.Transparent
                )
                IconButtonVariant.FAVORITE_ACTIVE -> Triple(
                    ArcluneTheme.colors.accent.copy(alpha = 0.15f),
                    ArcluneTheme.colors.accent,
                    ArcluneTheme.colors.accent.copy(alpha = 0.3f)
                )
            }

            val effectiveBg = containerColor ?: defaultBg

            Box(
                modifier = Modifier
                    .size(resolvedButtonSize)
                    .clip(resolvedShape)
                    .background(effectiveBg.copy(alpha = if (enabled) 1f else 0.4f))
                    .then(
                        if (defaultBorder != Color.Transparent) {
                            Modifier.border(
                                1.dp,
                                defaultBorder.copy(alpha = if (enabled) 0.7f else 0.3f),
                                resolvedShape
                            )
                        } else if (isSketch && variant != IconButtonVariant.GHOST && variant != IconButtonVariant.TRANSPARENT) {
                            Modifier.then(SketchStroke(color = ArcluneTheme.colors.ink))
                        } else Modifier
                    ),
                contentAlignment = Alignment.Center
            ) {
                content()
            }
        }
    }
}

/**
 * Authoritative, accessible, theme-aware icon button primitive accepting an [ImageVector].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArcluneIconButton(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    variant: IconButtonVariant = IconButtonVariant.STANDARD,
    size: IconButtonSize = IconButtonSize.MEDIUM,
    customButtonSize: Dp? = null,
    customIconSize: Dp? = null,
    tint: Color? = null,
    containerColor: Color? = null,
    shape: Shape? = null,
    enabled: Boolean = true
) {
    val isAero = ArcluneTheme.config.variant == ArcluneThemeVariant.AERO
    val isDark = ArcluneTheme.config.darkTheme
    val resolvedIconSize = customIconSize ?: when (variant) {
        IconButtonVariant.HERO_PRIMARY -> 32.dp
        else -> size.iconSize
    }

    val effectiveTint = tint ?: when {
        isAero -> when (variant) {
            IconButtonVariant.HERO_PRIMARY, IconButtonVariant.ACCENT, IconButtonVariant.FAVORITE_ACTIVE -> Color.White
            else -> if (isDark) AeroAqua else AeroDeepSky
        }
        variant == IconButtonVariant.HERO_PRIMARY -> Color.White
        variant == IconButtonVariant.ACCENT || variant == IconButtonVariant.FAVORITE_ACTIVE -> ArcluneTheme.colors.accent
        variant == IconButtonVariant.GHOST || variant == IconButtonVariant.TRANSPARENT -> ArcluneTheme.colors.textSecondary
        else -> ArcluneTheme.colors.textPrimary
    }

    ArcluneIconButton(
        onClick = onClick,
        contentDescription = contentDescription,
        modifier = modifier,
        variant = variant,
        size = size,
        customButtonSize = customButtonSize,
        containerColor = containerColor,
        shape = shape,
        enabled = enabled
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = effectiveTint.copy(alpha = if (enabled) 1f else 0.4f),
            modifier = Modifier.size(resolvedIconSize)
        )
    }
}

/**
 * Backward compatibility overload supporting (onClick, modifier, icon, contentDescription).
 */
@Composable
fun ArcluneIconButton(
    onClick: () -> Unit,
    modifier: Modifier,
    icon: ImageVector,
    contentDescription: String?,
    variant: IconButtonVariant = IconButtonVariant.STANDARD,
    size: IconButtonSize = IconButtonSize.MEDIUM,
    tint: Color? = null,
    enabled: Boolean = true
) {
    ArcluneIconButton(
        onClick = onClick,
        icon = icon,
        contentDescription = contentDescription,
        modifier = modifier,
        variant = variant,
        size = size,
        customButtonSize = null,
        customIconSize = null,
        tint = tint,
        containerColor = null,
        shape = null,
        enabled = enabled
    )
}

// ── ArcluneSeekBar ───────────────────────────────────────────────────────────

/**
 * High-performance, Canvas-rendered seek bar consolidating Crimson and Aero styling.
 * Guarantees accessible 48dp touch bounds, TalkBack range info, and haptics without
 * triggering full-tree recompositions during 20 Hz position observation.
 */
@Composable
fun ArcluneSeekBar(
    fraction: Float,
    onSeekStart: () -> Unit = {},
    onSeek: (Float) -> Unit = {},
    onSeekEnd: (Float) -> Unit = {},
    modifier: Modifier = Modifier,
    contentDescriptionText: String? = null,
    enabled: Boolean = true,
    tokens: ArcluneSeekBarTokens = ArcluneTheme.seekBar
) {
    ArcluneSeekBar(
        fractionProvider = { fraction },
        onSeekStart = onSeekStart,
        onSeek = onSeek,
        onSeekEnd = onSeekEnd,
        modifier = modifier,
        contentDescriptionText = contentDescriptionText,
        enabled = enabled,
        tokens = tokens
    )
}

/**
 * High-performance, Canvas-rendered seek bar accepting a [fractionProvider] lambda.
 * Isolates rapid 20 Hz position observation from composition and layout invalidation
 * by reading the changing state strictly in the Canvas draw phase.
 */
@Composable
fun ArcluneSeekBar(
    fractionProvider: () -> Float,
    onSeekStart: () -> Unit = {},
    onSeek: (Float) -> Unit = {},
    onSeekEnd: (Float) -> Unit = {},
    modifier: Modifier = Modifier,
    contentDescriptionText: String? = null,
    enabled: Boolean = true,
    tokens: ArcluneSeekBarTokens = ArcluneTheme.seekBar
) {
    val isDraggingState = remember { mutableStateOf(false) }
    val dragFractionState = remember { mutableFloatStateOf(0f) }

    val currentOnSeekStart by rememberUpdatedState(onSeekStart)
    val currentOnSeek by rememberUpdatedState(onSeek)
    val currentOnSeekEnd by rememberUpdatedState(onSeekEnd)
    val currentFractionProvider by rememberUpdatedState(fractionProvider)
    val haptic = LocalHapticFeedback.current

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .then(
                if (enabled) {
                    Modifier.pointerInput(enabled) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()
                            val widthPx = size.width.toFloat().coerceAtLeast(1f)
                            fun calcFraction(x: Float): Float = (x / widthPx).coerceIn(0f, 1f)

                            var currentFraction = calcFraction(down.position.x)
                            isDraggingState.value = true
                            dragFractionState.floatValue = currentFraction

                            currentOnSeekStart()
                            ArcluneHaptics.click(haptic)
                            currentOnSeek(currentFraction)

                            var completed = false
                            var lastStep = (currentFraction * 10).toInt()
                            try {
                                val pointerId = down.id
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == pointerId }
                                    if (change == null || !change.pressed) {
                                        change?.consume()
                                        completed = true
                                        currentOnSeekEnd(currentFraction)
                                        break
                                    }
                                    change.consume()
                                    currentFraction = calcFraction(change.position.x)
                                    dragFractionState.floatValue = currentFraction
                                    val step = (currentFraction * 10).toInt()
                                    if (step != lastStep) {
                                        lastStep = step
                                        ArcluneHaptics.tick(haptic)
                                    }
                                    currentOnSeek(currentFraction)
                                }
                            } finally {
                                isDraggingState.value = false
                                if (!completed) {
                                    currentOnSeekEnd(currentFraction)
                                }
                            }
                        }
                    }
                } else Modifier
            )
            .semantics(mergeDescendants = true) {
                if (contentDescriptionText != null) contentDescription = contentDescriptionText
                val semanticFraction = if (isDraggingState.value) {
                    dragFractionState.floatValue
                } else {
                    currentFractionProvider().coerceIn(0f, 1f)
                }
                progressBarRangeInfo = ProgressBarRangeInfo(current = semanticFraction, range = 0f..1f)
                if (enabled) {
                    setProgress { targetValue ->
                        val clamped = targetValue.coerceIn(0f, 1f)
                        currentOnSeekStart()
                        currentOnSeek(clamped)
                        currentOnSeekEnd(clamped)
                        true
                    }
                }
            },
        contentAlignment = Alignment.CenterStart
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
        ) {
            val centerY = size.height / 2f
            val trackHeightPx = tokens.trackHeight.toPx()
            val thumbRadiusPx = tokens.thumbDiameter.toPx() / 2f
            val trackRadius = trackHeightPx / 2f

            // Read rapid fraction state strictly during the draw phase:
            val fraction = (if (isDraggingState.value) {
                dragFractionState.floatValue
            } else {
                currentFractionProvider()
            }).coerceIn(0f, 1f)

            // 1. Inactive background track with rounded caps
            val trackStartX = trackRadius
            val trackEndX = size.width - trackRadius
            if (trackEndX > trackStartX) {
                drawLine(
                    brush = tokens.inactiveTrackBrush,
                    start = Offset(trackStartX, centerY),
                    end = Offset(trackEndX, centerY),
                    strokeWidth = trackHeightPx,
                    cap = StrokeCap.Round
                )
            }

            // 2. Active progress track with rounded caps
            val travel = (size.width - 2 * thumbRadiusPx).coerceAtLeast(0f)
            val thumbCenterX = thumbRadiusPx + fraction * travel

            if (fraction > 0f && trackEndX > trackStartX) {
                val activeEnd = (trackStartX + fraction * (trackEndX - trackStartX)).coerceIn(trackStartX, trackEndX)
                drawLine(
                    brush = tokens.activeTrackBrush,
                    start = Offset(trackStartX, centerY),
                    end = Offset(activeEnd, centerY),
                    strokeWidth = trackHeightPx,
                    cap = StrokeCap.Round
                )
            }

            // 3. Scrubbing thumb (glow, fill, border)
            if (size.width > 0f) {
                // Ambient glow / spot shadow if configured
                if (tokens.thumbGlowRadius > 0.dp && tokens.thumbGlowColor != Color.Transparent) {
                    val glowRadiusPx = tokens.thumbGlowRadius.toPx()
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(tokens.thumbGlowColor.copy(alpha = 0.45f), Color.Transparent),
                            center = Offset(thumbCenterX, centerY),
                            radius = thumbRadiusPx + glowRadiusPx
                        ),
                        center = Offset(thumbCenterX, centerY),
                        radius = thumbRadiusPx + glowRadiusPx
                    )
                }

                // Thumb body
                drawCircle(
                    color = tokens.thumbColor,
                    radius = thumbRadiusPx,
                    center = Offset(thumbCenterX, centerY)
                )

                // Thumb border
                if (tokens.thumbBorderWidth > 0.dp && tokens.thumbBorderColor != Color.Transparent) {
                    val borderWidthPx = tokens.thumbBorderWidth.toPx()
                    drawCircle(
                        color = tokens.thumbBorderColor,
                        radius = (thumbRadiusPx - borderWidthPx / 2f).coerceAtLeast(0f),
                        center = Offset(thumbCenterX, centerY),
                        style = Stroke(width = borderWidthPx)
                    )
                }
            }
        }
    }
}

// ── ArcluneFavoriteButton ────────────────────────────────────────────────────

/**
 * Animated favorite micro-interaction button with spring bounce, particle burst ring,
 * contextual haptics, and accessible 48dp x 48dp bounds.
 */
@Composable
fun ArcluneFavoriteButton(
    isFavorite: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    iconSize: Dp = 22.dp,
    contentDescription: String? = null,
    enabled: Boolean = true
) {
    val isAero = ArcluneTheme.config.variant == ArcluneThemeVariant.AERO
    if (isAero) {
        ArcluneIconButton(
            onClick = onToggle,
            icon = if (isFavorite) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
            contentDescription = contentDescription
                ?: (if (isFavorite) "Remove bookmark" else "Bookmark"),
            variant = if (isFavorite) IconButtonVariant.FAVORITE_ACTIVE else IconButtonVariant.STANDARD,
            customButtonSize = 38.dp,
            customIconSize = iconSize,
            enabled = enabled,
            modifier = modifier
        )
        return
    }

    val haptic = LocalHapticFeedback.current
    val isReducedMotion = ArcluneTheme.isReducedMotion
    val motion = ArcluneTheme.motion
    val interactionSource = remember { MutableInteractionSource() }

    val scaleAnim = remember { Animatable(1.0f) }
    val burstRadius = remember { Animatable(0.4f) }
    val burstAlpha = remember { Animatable(0f) }

    var isInitialComposition by remember { mutableStateOf(true) }

    LaunchedEffect(isFavorite) {
        if (isInitialComposition) {
            isInitialComposition = false
            return@LaunchedEffect
        }
        if (!isReducedMotion) {
            if (isFavorite) {
                launch {
                    scaleAnim.snapTo(0.82f)
                    scaleAnim.animateTo(
                        targetValue = 1.0f,
                        animationSpec = motion.springBounce
                    )
                }
                launch {
                    burstRadius.snapTo(0.4f)
                    burstAlpha.snapTo(0.7f)
                    launch {
                        burstRadius.animateTo(
                            targetValue = 1.5f,
                            animationSpec = tween(durationMillis = 350, easing = FastOutSlowInEasing)
                        )
                    }
                    launch {
                        burstAlpha.animateTo(
                            targetValue = 0f,
                            animationSpec = tween(durationMillis = 350, easing = FastOutSlowInEasing)
                        )
                    }
                }
            } else {
                scaleAnim.snapTo(0.88f)
                scaleAnim.animateTo(1.0f, animationSpec = motion.fast)
            }
        } else {
            scaleAnim.snapTo(1.0f)
        }
    }

    Box(
        modifier = modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .arclunePress(interactionSource = interactionSource, enabled = enabled, pressedScale = 0.90f)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = {
                    if (enabled) {
                        ArcluneHaptics.confirm(haptic)
                        onToggle()
                    }
                }
            )
            .semantics {
                this.contentDescription = contentDescription
                    ?: (if (isFavorite) "Remove bookmark" else "Bookmark")
                this.role = Role.Button
            },
        contentAlignment = Alignment.Center
    ) {
        if (!isReducedMotion && burstAlpha.value > 0.01f) {
            Box(
                modifier = Modifier
                    .size(iconSize * 1.8f)
                    .graphicsLayer {
                        scaleX = burstRadius.value
                        scaleY = burstRadius.value
                        alpha = burstAlpha.value
                    }
                    .border(
                        width = 1.5.dp,
                        color = ArcluneTheme.colors.accent,
                        shape = CircleShape
                    )
            )
        }

        ArcluneCrossfadeIcon(
            imageVector = if (isFavorite) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
            contentDescription = null,
            tint = if (isFavorite) ArcluneTheme.colors.accent else ArcluneTheme.colors.textMuted,
            modifier = Modifier
                .size(iconSize)
                .graphicsLayer {
                    scaleX = scaleAnim.value
                    scaleY = scaleAnim.value
                },
            isReducedMotion = isReducedMotion
        )
    }
}

// ── ArcluneChip ──────────────────────────────────────────────────────────────

/**
 * Filter / category chip primitive supporting selectable states, spring touch feedback,
 * accessible 48dp bounds, and semantic theme styling.
 */
@Composable
fun ArcluneChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    enabled: Boolean = true
) {
    val shape = RoundedCornerShape(20.dp)
    val bg = if (selected) ArcluneTheme.colors.accent else ArcluneTheme.colors.cardSurface
    val textColor = if (selected) Color.White else ArcluneTheme.colors.textSecondary
    val borderStroke = if (selected) {
        BorderStroke(1.dp, ArcluneTheme.colors.accentBright.copy(alpha = 0.5f))
    } else {
        BorderStroke(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.5f))
    }
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .arclunePress(interactionSource = interactionSource, enabled = enabled, pressedScale = 0.94f)
            .clip(shape)
            .background(bg.copy(alpha = if (enabled) 1f else 0.4f))
            .border(borderStroke, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Tab,
                onClick = {
                    if (enabled) {
                        ArcluneHaptics.click(haptic)
                        onClick()
                    }
                }
            )
            .semantics {
                this.selected = selected
                this.role = Role.Tab
            }
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (leadingContent != null) {
                leadingContent()
            } else if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = textColor.copy(alpha = if (enabled) 1f else 0.4f),
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                color = textColor.copy(alpha = if (enabled) 1f else 0.4f)
            )
        }
    }
}

// ── Layout Components ────────────────────────────────────────────────────────

@Composable
fun ArcluneSectionHeader(
    title: String,
    subtitle: String? = null,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isSketch = ArcluneTheme.config.variant == ArcluneThemeVariant.SKETCH
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = title,
                    style = ArcluneTheme.typography.headlineSmall,
                    color = ArcluneTheme.colors.textPrimary,
                    fontWeight = FontWeight.Medium
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = ArcluneTheme.typography.bodySmall,
                        color = ArcluneTheme.colors.mutedText
                    )
                }
            }
            if (actionText != null && onAction != null) {
                ArcluneButton(
                    text = actionText,
                    onClick = onAction,
                    variant = ButtonVariant.GHOST,
                    size = ButtonSize.SMALL
                )
            }
        }
        if (isSketch) {
            Spacer(modifier = Modifier.height(4.dp))
            SketchGraphiteDivider(modifier = Modifier.fillMaxWidth())
        } else {
            Spacer(modifier = Modifier.height(4.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(ArcluneTheme.colors.border.copy(alpha = 0.5f))
            )
        }
    }
}

@Composable
fun ArcluneEmptyState(
    icon: ImageVector,
    title: String,
    description: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isSketch = ArcluneTheme.config.variant == ArcluneThemeVariant.SKETCH
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(ArcluneTheme.spacing.large),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (isSketch) ArcluneTheme.colors.ink else ArcluneTheme.colors.textMuted,
            modifier = Modifier.size((ArcluneTheme.dimensions.iconHero.value * 1.5).dp)
        )

        Spacer(modifier = Modifier.height(ArcluneTheme.spacing.large))

        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = ArcluneTheme.colors.textPrimary,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            fontWeight = if (isSketch) FontWeight.Normal else FontWeight.Medium
        )

        if (!description.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(ArcluneTheme.spacing.medium))
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = ArcluneTheme.colors.textSecondary,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }

        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.height(ArcluneTheme.spacing.large))
            ArcluneButton(
                text = actionLabel,
                onClick = onAction,
                variant = ButtonVariant.PRIMARY,
                size = ButtonSize.MEDIUM
            )
        }
    }
}

@Composable
fun ArcluneDivider(modifier: Modifier = Modifier) {
    val isSketch = ArcluneTheme.config.variant == ArcluneThemeVariant.SKETCH
    if (isSketch) {
        SketchGraphiteDivider(modifier = modifier)
    } else {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(ArcluneTheme.colors.border.copy(alpha = 0.5f))
        )
    }
}

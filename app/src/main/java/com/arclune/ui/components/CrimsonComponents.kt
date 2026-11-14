package com.arclune.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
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
import com.arclune.ui.navigation.Screen
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.theme.ArcluneThemeVariant
import com.arclune.ui.theme.AeroAqua
import com.arclune.ui.theme.AeroDarkBorderStrong
import com.arclune.ui.theme.AeroDeepSky
import com.arclune.ui.theme.AeroGlassBorder
import com.arclune.ui.theme.isAero
import com.arclune.ui.theme.SketchGraphiteDivider
import com.arclune.ui.theme.SketchStroke
import com.arclune.ui.theme.tabLabel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

// ── P5-008 / P5-003: Contextual Haptic Feedback Helper ────────────────────────
object ArcluneHaptics {
    fun click(haptic: HapticFeedback?) {
        try {
            haptic?.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        } catch (_: Throwable) {}
    }

    fun confirm(haptic: HapticFeedback?) {
        try {
            haptic?.performHapticFeedback(HapticFeedbackType.LongPress)
        } catch (_: Throwable) {}
    }

    fun tick(haptic: HapticFeedback?) {
        try {
            haptic?.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        } catch (_: Throwable) {}
    }
}

// ── P5-001 / P5-004: Spring Touch Compression Modifier ───────────────────────
/**
 * P5-001: Spring-based touch compression modifier.
 * Compresses element down to [pressedScale] (default 0.96f) on press,
 * and springs back on release using [ArcluneMotion.springPress].
 * When reduced motion is active, returns Modifier without scale transformation.
 */
@Composable
fun Modifier.crimsonPress(
    interactionSource: MutableInteractionSource,
    enabled: Boolean = true,
    pressedScale: Float = 0.96f
): Modifier {
    val isReducedMotion = ArcluneTheme.isReducedMotion
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (enabled && isPressed && !isReducedMotion) pressedScale else 1.0f,
        animationSpec = if (isReducedMotion) snap() else ArcluneTheme.motion.springPress,
        label = "crimsonPressScale"
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

// ── P5-002: Animated Favorite Micro-interaction Button ────────────────────────
/**
 * P5-002: Animated favorite micro-interaction with spring bounce, color burst,
 * and contextual haptics (P5-003).
 *
 * Micro-interaction:
 * - On favorite toggle, spring bounce overshoots before settling back to 1.0x.
 * - Subtle radial crimson burst ring expands and fades out when transitioning to favorite.
 * - Haptic bump confirmation on favorite toggle.
 * - Reduced motion: instant icon swap, zero bounce, zero particle ring.
 * - Guaranteed minimum 48dp x 48dp touch target bounds.
 */
@Composable
fun CrimsonFavoriteButton(
    isFavorite: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    iconSize: Dp = 22.dp,
    contentDescription: String? = null
) {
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
            .crimsonPress(interactionSource = interactionSource, enabled = true, pressedScale = 0.90f)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = {
                    ArcluneHaptics.confirm(haptic)
                    onToggle()
                }
            )
            .semantics {
                this.contentDescription = contentDescription ?: (if (isFavorite) "Remove from favorites" else "Add to favorites")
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

        Icon(
            imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
            contentDescription = null,
            tint = if (isFavorite) ArcluneTheme.colors.accent else ArcluneTheme.colors.textMuted,
            modifier = Modifier
                .size(iconSize)
                .graphicsLayer {
                    scaleX = scaleAnim.value
                    scaleY = scaleAnim.value
                }
        )
    }
}

// ── Crimson thin seek bar (design-sheet track component) ─────────────────────
// Thin inactive track, crimson active track, small crimson thumb.
// Custom implementation (not the oversized default Material slider).
@Composable
fun CrimsonSeekBar(
    fraction: Float,
    onSeekStart: () -> Unit = {},
    onSeek: (Float) -> Unit = {},
    onSeekEnd: (Float) -> Unit = {},
    contentDescriptionText: String? = null,
    modifier: Modifier = Modifier
) {
    val safeFraction = fraction.coerceIn(0f, 1f)
    var barWidthPx by remember { mutableStateOf(0) }
    val isSketchSeek = ArcluneTheme.config.variant == ArcluneThemeVariant.SKETCH
    val thumbDiameter = 12.dp
    // Sketch slider (design sheet): thin graphite line with a hand-drawn
    // ring thumb. Touch area (24dp) and semantics are unchanged.
    val trackHeight = if (isSketchSeek) 2.dp else 3.dp
    val density = androidx.compose.ui.platform.LocalDensity.current

    val currentOnSeekStart by rememberUpdatedState(onSeekStart)
    val currentOnSeek by rememberUpdatedState(onSeek)
    val currentOnSeekEnd by rememberUpdatedState(onSeekEnd)
    val haptic = LocalHapticFeedback.current

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .onSizeChanged { barWidthPx = it.width }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    val widthPx = if (size.width > 0) size.width.toFloat() else if (barWidthPx > 0) barWidthPx.toFloat() else 1f
                    fun calcFraction(x: Float): Float = (x / widthPx).coerceIn(0f, 1f)

                    var currentFraction = calcFraction(down.position.x)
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
                            val step = (currentFraction * 10).toInt()
                            if (step != lastStep) {
                                lastStep = step
                                ArcluneHaptics.tick(haptic)
                            }
                            currentOnSeek(currentFraction)
                        }
                    } finally {
                        if (!completed) {
                            currentOnSeekEnd(currentFraction)
                        }
                    }
                }
            }
            .semantics(mergeDescendants = true) {
                if (contentDescriptionText != null) contentDescription = contentDescriptionText
                progressBarRangeInfo = ProgressBarRangeInfo(current = safeFraction, range = 0f..1f)
                setProgress { targetValue ->
                    val clamped = targetValue.coerceIn(0f, 1f)
                    currentOnSeek(clamped)
                    currentOnSeekEnd(clamped)
                    true
                }
            },
        contentAlignment = Alignment.CenterStart
    ) {
        // Inactive track
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeight)
                .clip(RoundedCornerShape(trackHeight))
                .background(ArcluneTheme.colors.secondaryBg)
        )
        // Active (crimson) track
        Box(
            modifier = Modifier
                .fillMaxWidth(safeFraction)
                .height(trackHeight)
                .clip(RoundedCornerShape(trackHeight))
                .background(ArcluneTheme.colors.accent)
        )
        // Thumb
        Box(
            modifier = Modifier
                .offset {
                    val thumbPx = with(density) { thumbDiameter.toPx() }
                    val travel = (barWidthPx - thumbPx).coerceAtLeast(0f)
                    IntOffset((safeFraction * travel).roundToInt(), 0)
                }
                .size(thumbDiameter)
                .clip(CircleShape)
                .then(
                    if (isSketchSeek) {
                        Modifier
                            .background(ArcluneTheme.colors.elevatedSurface)
                            .border(
                                1.5.dp,
                                ArcluneTheme.colors.ink,
                                CircleShape
                            )
                    } else {
                        Modifier.background(ArcluneTheme.colors.accent)
                    }
                )
        )
    }
}

// ── Crimson toggle (design-sheet switch) ─────────────────────────────────────
// Compact dark track; crimson track + white thumb when checked.
@Composable
fun CrimsonToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    contentDescriptionText: String? = null,
    enabled: Boolean = true
) {
    val trackWidth = 38.dp
    val trackHeight = 22.dp
    val thumbSize = 16.dp
    // Pass 0: explicit Micro tween (120ms, no bounce) for thumb travel only.
    // Track/border/alpha remain instant by design.
    // Pass 6: reduced motion snaps the thumb via the centralized policy;
    // checked state still changes immediately.
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) trackWidth - thumbSize - 3.dp else 3.dp,
        animationSpec = if (ArcluneTheme.isReducedMotion) tween(0)
        else ArcluneTheme.motion.toggleThumb,
        label = "crimsonToggleThumb"
    )
    val isAero = ArcluneTheme.isAero()
    val isDark = ArcluneTheme.config.darkTheme
    val alpha = if (enabled) 1f else 0.4f

    val backgroundModifier = if (isAero) {
        if (checked) {
            Modifier.background(Brush.horizontalGradient(listOf(AeroAqua, AeroDeepSky)))
        } else {
            Modifier.background(
                Brush.verticalGradient(
                    listOf(
                        if (isDark) Color(0x33111822) else Color(0x338ED8F8),
                        if (isDark) Color(0x22111822) else Color(0x228ED8F8)
                    )
                )
            )
        }
    } else {
        if (checked) Modifier.background(ArcluneTheme.colors.accent.copy(alpha = alpha))
        else Modifier.background(ArcluneTheme.colors.elevatedSurface.copy(alpha = alpha))
    }

    val borderModifier = if (isAero) {
        Modifier.border(
            1.dp,
            if (checked) Color(0x80FFFFFF) else if (isDark) AeroDarkBorderStrong else AeroGlassBorder,
            RoundedCornerShape(trackHeight)
        )
    } else {
        Modifier.border(
            1.dp,
            if (checked) ArcluneTheme.colors.accentBright.copy(alpha = 0.6f * alpha)
            else ArcluneTheme.colors.border.copy(alpha = alpha),
            RoundedCornerShape(trackHeight)
        )
    }

    Box(
        modifier = modifier
            .size(trackWidth, trackHeight)
            .clip(RoundedCornerShape(trackHeight))
            .then(backgroundModifier)
            .then(borderModifier)
            .clickable(enabled = enabled, role = Role.Switch, onClick = { onCheckedChange(!checked) })
            .semantics {
                if (contentDescriptionText != null) contentDescription = contentDescriptionText
            },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(thumbSize)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = alpha))
        )
    }
}

// ── Crimson compact icon button (design-sheet icon button) ───────────────────
// Small circular dark button with subtle border, spring press feedback, and guaranteed 48dp minimum touch target.
@Composable
fun CrimsonIconButton(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = ArcluneTheme.colors.textPrimary,
    containerColor: Color = ArcluneTheme.colors.elevatedSurface,
    size: Dp = 36.dp,
    iconSize: Dp = 18.dp,
    enabled: Boolean = true
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .crimsonPress(interactionSource = interactionSource, enabled = enabled, pressedScale = 0.94f)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = {
                    ArcluneHaptics.click(haptic)
                    onClick()
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(containerColor.copy(alpha = if (enabled) 1f else 0.4f))
                .border(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.7f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint.copy(alpha = if (enabled) 1f else 0.4f),
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

// ── Crimson full-width action row (Playlist/Add, Download rows) ──────────────
@Composable
fun CrimsonActionRow(
    onClick: () -> Unit,
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    trailingText: String? = null
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .crimsonPress(interactionSource = interactionSource, pressedScale = 0.98f)
            .clip(RoundedCornerShape(10.dp))
            .background(ArcluneTheme.colors.elevatedSurface)
            .border(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    ArcluneHaptics.click(haptic)
                    onClick()
                }
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = ArcluneTheme.colors.accent,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
            color = ArcluneTheme.colors.textPrimary,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (trailingText != null) {
            Text(
                text = trailingText,
                style = MaterialTheme.typography.labelSmall,
                color = ArcluneTheme.colors.accent
            )
            Spacer(modifier = Modifier.width(4.dp))
        }
        Icon(
            imageVector = Icons.Outlined.ChevronRight,
            contentDescription = null,
            tint = ArcluneTheme.colors.textMuted,
            modifier = Modifier.size(18.dp)
        )
    }
}

// ── Crimson rail section header (compact title + See all) ────────────────────
@Composable
fun CrimsonRailHeader(
    title: String,
    actionText: String = "See all",
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
            color = ArcluneTheme.colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (onAction != null) {
            Text(
                text = actionText,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = ArcluneTheme.colors.textMuted,
                modifier = Modifier.clickable(onClick = onAction)
            )
        }
    }
}

// ── Crimson Navigation Pill & Bar (Home / Discover / Library / Activity) ────────
data class CrimsonNavItem(val route: String, val label: String, val icon: ImageVector)

val crimsonBottomNavItems = listOf(
    CrimsonNavItem(route = Screen.Home.route, label = "Home", icon = Icons.Outlined.Home),
    CrimsonNavItem(route = Screen.Discover.route, label = "Discover", icon = Icons.Outlined.Explore),
    CrimsonNavItem(route = Screen.Library.route, label = "Library", icon = Icons.Outlined.LibraryMusic),
    CrimsonNavItem(route = Screen.Activity.route, label = "Activity", icon = Icons.Outlined.BarChart)
)

/**
 * Phase 2 — Authoritative Floating Rounded Glass Navigation Pill (P2-002, P2-003).
 *
 * Implements the 4-destination navigation architecture:
 * 1. Home, 2. Discover, 3. Library, 4. Search.
 *
 * Visual & Interaction Specification:
 * - Premium Crimson identity with dark Graphite translucent backdrop.
 * - Floating rounded pill silhouette (32dp corner radius) centered horizontally.
 * - Restrained hairline border (#3A2228 / frostedBorder) and soft elevation.
 * - Active-only destination labels: selected destination reveals icon + text label with
 *   subtle Crimson badge and animated horizontal expansion; inactive tabs show icons only.
 * - Accessible TalkBack semantics: contentDescription and role = Role.Tab preserved on
 *   all items regardless of whether the visual text is collapsed.
 * - Guaranteed minimum 48dp x 48dp touch targets on all interactive items.
 * - Respects Android reduced motion preferences via snap transitions.
 */
@Composable
fun CrimsonFloatingNavBar(
    currentRoute: String?,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier,
    items: List<CrimsonNavItem> = crimsonBottomNavItems
) {
    val isReducedMotion = ArcluneTheme.isReducedMotion
    val pillShape = RoundedCornerShape(32.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .wrapContentWidth(Alignment.CenterHorizontally),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .shadow(
                    elevation = 8.dp,
                    shape = pillShape,
                    spotColor = Color(0x66000000),
                    ambientColor = Color(0x33000000)
                ),
            shape = pillShape,
            color = ArcluneTheme.colors.cardSurface.copy(alpha = 0.92f),
            border = BorderStroke(1.dp, ArcluneTheme.colors.frostedBorder)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 60.dp)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceAround
            ) {
                items.forEach { item ->
                    val selected = currentRoute == item.route
                    CrimsonFloatingNavCell(
                        item = item,
                        selected = selected,
                        isReducedMotion = isReducedMotion,
                        onClick = { onNavigate(item.route) }
                    )
                }
            }
        }
    }
}

@Composable
private fun CrimsonFloatingNavCell(
    item: CrimsonNavItem,
    selected: Boolean,
    isReducedMotion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accentColor = ArcluneTheme.colors.accent
    val inactiveColor = ArcluneTheme.colors.textMuted
    val cellColor = if (selected) accentColor else inactiveColor
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }

    // Refined spring-based active icon scale (1.10x) (Phase 6.5)
    val iconScale by animateFloatAsState(
        targetValue = if (selected) 1.10f else 1.0f,
        animationSpec = if (isReducedMotion) snap() else spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "NavIconScale_${item.label}"
    )

    // Touch target is guaranteed at least 48dp x 48dp with tactile spring feedback
    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .crimsonPress(interactionSource = interactionSource, pressedScale = 0.94f)
            .clip(RoundedCornerShape(24.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Tab,
                onClick = {
                    ArcluneHaptics.click(haptic)
                    onClick()
                }
            )
            .semantics {
                this.role = Role.Tab
                this.selected = selected
                this.contentDescription = item.label
            },
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .then(
                    if (selected) {
                        Modifier
                            .background(
                                color = accentColor.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(20.dp)
                            )
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    } else {
                        Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    }
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = item.icon,
                contentDescription = null, // handled by parent semantics contentDescription
                tint = cellColor,
                modifier = Modifier
                    .size(22.dp)
                    .graphicsLayer {
                        scaleX = iconScale
                        scaleY = iconScale
                    }
            )

            // Active-only destination label with spring physics (Phase 6.5)
            AnimatedVisibility(
                visible = selected,
                enter = if (isReducedMotion) {
                    fadeIn(snap())
                } else {
                    fadeIn(spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)) +
                        expandHorizontally(spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium))
                },
                exit = if (isReducedMotion) {
                    fadeOut(snap())
                } else {
                    fadeOut(spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)) +
                        shrinkHorizontally(spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium))
                }
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = item.label,
                        style = ArcluneTheme.typography.tabLabel,
                        color = accentColor,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
fun CrimsonBottomBar(
    currentRoute: String?,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier,
    items: List<CrimsonNavItem> = crimsonBottomNavItems
) {
    Column(modifier = modifier.fillMaxWidth()) {
        // Sketch navigation: approved graphite-divider raster instead of the
        // hairline; the bar surface itself is paper through the theme
        // background. Other themes keep the hairline below.
        if (ArcluneTheme.config.variant == ArcluneThemeVariant.SKETCH) {
            SketchGraphiteDivider(modifier = Modifier.fillMaxWidth())
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(ArcluneTheme.colors.border.copy(alpha = 0.6f))
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ArcluneTheme.colors.primaryBg)
                .height(62.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEach { item ->
                CrimsonNavCell(
                    item = item,
                    selected = currentRoute == item.route,
                    onClick = { onNavigate(item.route) }
                )
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.CrimsonNavCell(
    item: CrimsonNavItem,
    selected: Boolean,
    onClick: () -> Unit
) {
    val color = if (selected) ArcluneTheme.colors.accent else ArcluneTheme.colors.textMuted
    val isSketchNav = ArcluneTheme.config.variant == ArcluneThemeVariant.SKETCH
    Box(
        modifier = Modifier
            .weight(1f)
            .fillMaxSize()
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Column(
            // Selected destination gets a sketched pill outline in Sketch
            // (cached stroke); other themes keep the plain color treatment.
            modifier = Modifier.then(
                if (isSketchNav && selected) {
                    Modifier
                        .padding(horizontal = 14.dp, vertical = 4.dp)
                        .then(
                            SketchStroke(
                                color = ArcluneTheme.colors.accent,
                                strokeWidth = 1.5f
                            )
                        )
                } else {
                    Modifier
                }
            ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = item.icon,
                contentDescription = item.label,
                tint = color,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = item.label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = color,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
            )
        }
    }
}

// ── Crimson queue card (full-player bottom card) ─────────────────────────────
// Display-only context card: queue position + current track. No navigation
// exists for a queue screen, so this card carries no click action.
@Composable
fun CrimsonQueueCard(
    queueInfo: String?,
    title: String?,
    artist: String?,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val clickableModifier = if (onClick != null) {
        Modifier.clickable(onClick = onClick)
    } else {
        Modifier
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .then(clickableModifier)
            .background(ArcluneTheme.colors.elevatedSurface)
            .border(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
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
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, letterSpacing = 0.8.sp),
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
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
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

// ── Crimson dense settings group ─────────────────────────────────────────────
@Composable
fun CrimsonGroupCard(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val isAero = ArcluneTheme.isAero()
    val isDark = ArcluneTheme.config.darkTheme
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = if (isAero) title.uppercase() else title,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.sp,
                letterSpacing = if (isAero) 1.0.sp else 0.8.sp,
                fontWeight = FontWeight.Bold
            ),
            color = if (isAero) (if (isDark) AeroAqua else AeroDeepSky) else ArcluneTheme.colors.textMuted,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(if (isAero) 16.dp else 12.dp))
                .background(
                    if (isAero) {
                        if (isDark) Color(0xD9111822) else Color(0xCCFFFFFF)
                    } else {
                        ArcluneTheme.colors.secondaryBg.copy(alpha = 0.6f)
                    }
                )
                .border(
                    1.dp,
                    if (isAero) {
                        if (isDark) AeroDarkBorderStrong else AeroGlassBorder
                    } else {
                        ArcluneTheme.colors.border.copy(alpha = 0.6f)
                    },
                    RoundedCornerShape(if (isAero) 16.dp else 12.dp)
                )
                .padding(horizontal = 14.dp, vertical = 6.dp)
        ) {
            content()
        }
    }
}

@Composable
fun CrimsonSettingRow(
    label: String,
    modifier: Modifier = Modifier,
    description: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null
) {
    val clickableModifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(clickableModifier)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                color = ArcluneTheme.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!description.isNullOrBlank()) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                    color = ArcluneTheme.colors.textMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (trailing != null) {
            Spacer(modifier = Modifier.width(8.dp))
            trailing()
        }
    }
}

// ── Shared Arclune popup surface ─────────────────────────────────────────────
// ONE reusable popup for player song options, provider dropdowns, and other
// contextual menus. Controls shape/surface/gradient/border/shadow/padding;
// callers provide their own content rows. Genuinely rounded 16dp surface,
// dark Crimson fill, accent border, real elevation — no default grey
// Material box and no fake transparent-border trick.
@Composable
fun ArcluneDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    widthMin: Dp = 200.dp,
    widthMax: Dp = 280.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val isAero = ArcluneTheme.isAero()
    val isDark = ArcluneTheme.config.darkTheme
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier.widthIn(min = widthMin, max = widthMax),
        shape = RoundedCornerShape(if (isAero) 18.dp else 16.dp),
        containerColor = if (isAero) (if (isDark) Color(0xF2111822) else Color(0xF8FFFFFF)) else ArcluneTheme.colors.elevatedSurface,
        tonalElevation = 0.dp,
        shadowElevation = 12.dp,
        border = BorderStroke(
            1.dp,
            if (isAero) (if (isDark) AeroDarkBorderStrong else AeroGlassBorder)
            else ArcluneTheme.colors.accent.copy(alpha = 0.35f)
        ),
        content = {
            // Top wash: genuine surface treatment on the real shape.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(
                        Brush.horizontalGradient(
                            colors = if (isAero) {
                                listOf(AeroAqua, AeroDeepSky, Color.Transparent)
                            } else {
                                listOf(
                                    ArcluneTheme.colors.accent,
                                    ArcluneTheme.colors.accent.copy(alpha = 0.25f),
                                    Color.Transparent
                                )
                            }
                        )
                    )
            )
            content()
        }
    )
}

// ── Shared Crimson dialog shell ──────────────────────────────────────────────
// ONE reusable dialog surface for context menus, rename inputs, and
// confirmations. Genuinely rounded 16dp Surface, dark Crimson fill, accent
// border, real elevation, crimson top wash. Callers provide title + content.
//
// Pass 1: single shared open/close spec — fade + 0.96→1.0 scale on Short
// (medium 200ms) enter, fade + scale on Micro (fast 120ms) exit.
// Reduced motion: instant fade, no scale. ALL dismiss paths (outside tap,
// back, label, content actions via `dismiss`) route through the animated
// exit; the real `onDismissRequest` fires after the exit completes. Callers
// must not null their dialog state in confirm handlers — the delayed
// `onDismissRequest` does that.
@Composable
fun CrimsonDialogShell(
    onDismissRequest: () -> Unit,
    title: String,
    onDismissLabel: String? = null,
    onDismiss: (() -> Unit)? = null,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.(dismiss: () -> Unit) -> Unit
) {
    val motion = ArcluneTheme.motion
    val isReducedMotion = ArcluneTheme.isReducedMotion
    var contentVisible by remember { mutableStateOf(false) }
    var dismissPending by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { contentVisible = true }

    fun animatedDismiss() {
        if (dismissPending) return
        dismissPending = true
        contentVisible = false
        scope.launch {
            // Must match the exit spec below (ArcluneMotion.fast = 120ms).
            delay(if (isReducedMotion) 0 else 120)
            onDismissRequest()
        }
    }

    val isAero = ArcluneTheme.isAero()
    val isDark = ArcluneTheme.config.darkTheme

    androidx.compose.ui.window.Dialog(onDismissRequest = { animatedDismiss() }) {
        AnimatedVisibility(
            visible = contentVisible,
            enter = fadeIn(animationSpec = if (isReducedMotion) tween(0) else motion.medium) +
                scaleIn(
                    initialScale = if (isReducedMotion) 1f else 0.96f,
                    animationSpec = if (isReducedMotion) tween(0) else motion.medium
                ),
            exit = fadeOut(animationSpec = if (isReducedMotion) tween(0) else motion.fast) +
                scaleOut(
                    targetScale = if (isReducedMotion) 1f else 0.96f,
                    animationSpec = if (isReducedMotion) tween(0) else motion.fast
                )
        ) {
            androidx.compose.material3.Surface(
            shape = RoundedCornerShape(if (isAero) 20.dp else 16.dp),
            color = if (isAero) (if (isDark) Color(0xF2111822) else Color(0xF8FFFFFF)) else ArcluneTheme.colors.elevatedSurface,
            tonalElevation = 0.dp,
            shadowElevation = 14.dp,
            border = BorderStroke(
                1.dp,
                if (isAero) (if (isDark) AeroDarkBorderStrong else AeroGlassBorder)
                else ArcluneTheme.colors.accent.copy(alpha = 0.35f)
            )
        ) {
            Column(modifier = Modifier.fillMaxWidth().imePadding()) {
                // Top wash: genuine surface treatment on the real shape.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(
                            Brush.horizontalGradient(
                                colors = if (isAero) {
                                    listOf(AeroAqua, AeroDeepSky, Color.Transparent)
                                } else {
                                    listOf(
                                        ArcluneTheme.colors.accent,
                                        ArcluneTheme.colors.accent.copy(alpha = 0.25f),
                                        Color.Transparent
                                    )
                                }
                            )
                        )
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = ArcluneTheme.colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                )
                content { animatedDismiss() }
                if (onDismissLabel != null && onDismiss != null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.End)
                            .clickable(onClick = {
                                onDismiss()
                                animatedDismiss()
                            })
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Text(
                            text = onDismissLabel,
                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                            color = ArcluneTheme.colors.textMuted,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
        }
    }
}

// ── Reusable Crimson Design Primitives (Phase 1 Foundations) ────────────────

/**
 * Reusable surface container for frosted/graphite surfaces with subtle hairline borders.
 */
@Composable
fun CrimsonSurface(
    modifier: Modifier = Modifier,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(16.dp),
    backgroundColor: Color = ArcluneTheme.colors.cardSurface,
    borderColor: Color = ArcluneTheme.colors.border,
    borderWidth: Dp = 1.dp,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .clip(shape)
            .background(backgroundColor)
            .border(borderWidth, borderColor, shape),
        content = content
    )
}

/**
 * Foundational Crimson card with Graphite backing, subtle hairline border,
 * and spring press compression.
 */
@Composable
fun CrimsonCard(
    modifier: Modifier = Modifier,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(14.dp),
    backgroundColor: Color = ArcluneTheme.colors.cardSurface,
    borderColor: Color = ArcluneTheme.colors.border.copy(alpha = 0.6f),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val clickModifier = if (onClick != null) {
        Modifier
            .crimsonPress(interactionSource = interactionSource, pressedScale = 0.97f)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = {
                    ArcluneHaptics.click(haptic)
                    onClick()
                }
            )
    } else {
        Modifier
    }

    Column(
        modifier = modifier
            .then(clickModifier)
            .clip(shape)
            .background(backgroundColor)
            .border(1.dp, borderColor, shape)
            .padding(14.dp),
        content = content
    )
}

/**
 * Subtle hairline divider using the Crimson border token.
 */
@Composable
fun CrimsonHairline(
    modifier: Modifier = Modifier,
    color: Color = ArcluneTheme.colors.border.copy(alpha = 0.6f),
    thickness: Dp = 1.dp
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(thickness)
            .background(color)
    )
}

enum class CrimsonButtonVariant {
    PRIMARY,
    SECONDARY,
    OUTLINE
}

/**
 * Standard pill button supporting Primary (Crimson #C2183A), Secondary (Graphite),
 * and Outline variants with guaranteed 48dp minimum touch bounds and spring compression.
 */
@Composable
fun CrimsonButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: CrimsonButtonVariant = CrimsonButtonVariant.PRIMARY,
    icon: ImageVector? = null,
    enabled: Boolean = true
) {
    val alpha = if (enabled) 1f else 0.4f
    val shape = RoundedCornerShape(24.dp)
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }

    val (bg, textColor, borderStroke) = when (variant) {
        CrimsonButtonVariant.PRIMARY -> Triple(
            ArcluneTheme.colors.accent.copy(alpha = alpha),
            Color.White.copy(alpha = alpha),
            BorderStroke(1.dp, ArcluneTheme.colors.accentBright.copy(alpha = 0.5f * alpha))
        )
        CrimsonButtonVariant.SECONDARY -> Triple(
            ArcluneTheme.colors.elevatedSurface.copy(alpha = alpha),
            ArcluneTheme.colors.textPrimary.copy(alpha = alpha),
            BorderStroke(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.6f * alpha))
        )
        CrimsonButtonVariant.OUTLINE -> Triple(
            Color.Transparent,
            ArcluneTheme.colors.accent.copy(alpha = alpha),
            BorderStroke(1.dp, ArcluneTheme.colors.accent.copy(alpha = 0.7f * alpha))
        )
    }

    Box(
        modifier = modifier
            .sizeIn(minHeight = 48.dp)
            .crimsonPress(interactionSource = interactionSource, enabled = enabled, pressedScale = 0.95f)
            .clip(shape)
            .background(bg)
            .border(borderStroke, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = {
                    ArcluneHaptics.click(haptic)
                    onClick()
                }
            )
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = textColor,
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                color = textColor
            )
        }
    }
}

/**
 * Minimalist pill badge for format tags, indicators, and audio metrics.
 */
@Composable
fun CrimsonBadge(
    text: String,
    modifier: Modifier = Modifier,
    tint: Color = ArcluneTheme.colors.accent,
    containerColor: Color = ArcluneTheme.colors.accent.copy(alpha = 0.15f)
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(containerColor)
            .border(0.5.dp, tint.copy(alpha = 0.4f), RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.5.sp),
            color = tint
        )
    }
}

/**
 * iOS-style filter/category chip in the Crimson design system with tactile compression.
 * Active: Crimson background (#C2183A) with white text.
 * Inactive: Elevated graphite surface with subtle border and muted/secondary text.
 */
@Composable
fun CrimsonChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    leadingContent: (@Composable () -> Unit)? = null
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
            .sizeIn(minHeight = 36.dp)
            .crimsonPress(interactionSource = interactionSource, pressedScale = 0.94f)
            .clip(shape)
            .background(bg)
            .border(borderStroke, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Tab,
                onClick = {
                    ArcluneHaptics.click(haptic)
                    onClick()
                }
            )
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
                    tint = textColor,
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                color = textColor
            )
        }
    }
}

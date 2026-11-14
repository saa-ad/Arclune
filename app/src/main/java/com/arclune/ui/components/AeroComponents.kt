package com.arclune.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.arclune.ui.navigation.Screen
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.arclune.ui.theme.AeroAqua
import com.arclune.ui.theme.AeroCloud
import com.arclune.ui.theme.AeroDarkBase
import com.arclune.ui.theme.AeroDarkBorder
import com.arclune.ui.theme.AeroDarkBorderStrong
import com.arclune.ui.theme.AeroDarkSurface
import com.arclune.ui.theme.AeroDarkSurfaceElevated
import com.arclune.ui.theme.AeroDarkTextMuted
import com.arclune.ui.theme.AeroDarkTextPrimary
import com.arclune.ui.theme.AeroDarkTextSecondary
import com.arclune.ui.theme.AeroDeepSky
import com.arclune.ui.theme.AeroFoam
import com.arclune.ui.theme.AeroFreshGreen
import com.arclune.ui.theme.AeroGlassBorder
import com.arclune.ui.theme.AeroGlassWhite
import com.arclune.ui.theme.AeroGlassWhiteStrong
import com.arclune.ui.theme.AeroLeafGreen
import com.arclune.ui.theme.AeroSky
import com.arclune.ui.theme.AeroTextMuted
import com.arclune.ui.theme.AeroTextPrimary
import com.arclune.ui.theme.AeroTextSecondary
import com.arclune.ui.theme.AeroWater
import com.arclune.ui.theme.ArcluneTheme
import kotlin.math.roundToInt

// ========================================================================
// FRUTIGER AERO REUSABLE DESIGN SYSTEM COMPONENTS
// Source of truth: frutiger_aero_design_sheet.png
// ========================================================================

/**
 * AeroSurface: Translucent glossy surface container with subtle border and top specular sheen.
 */
@Composable
fun AeroSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(12.dp),
    backgroundColor: Color? = null,
    borderColor: Color? = null,
    elevation: Dp = 4.dp,
    showGlossHighlight: Boolean = true,
    content: @Composable () -> Unit
) {
    val isDark = ArcluneTheme.config.darkTheme
    val resolvedBg = backgroundColor ?: if (isDark) {
        Color(0xCC111822)
    } else {
        Color(0xD9FFFFFF)
    }
    val resolvedBorder = borderColor ?: if (isDark) {
        AeroDarkBorder
    } else {
        AeroGlassBorder
    }

    Box(
        modifier = modifier
            .shadow(
                elevation = elevation,
                shape = shape,
                ambientColor = if (isDark) AeroAqua.copy(alpha = 0.15f) else Color(0x20168DCC),
                spotColor = if (isDark) AeroDeepSky.copy(alpha = 0.25f) else Color(0x30168DCC)
            )
            .clip(shape)
            .background(resolvedBg)
            .border(1.dp, resolvedBorder, shape)
            .drawWithContent {
                drawContent()
                if (showGlossHighlight) {
                    // Specular gloss reflection along upper half
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = if (isDark) 0.12f else 0.40f),
                                Color.White.copy(alpha = if (isDark) 0.02f else 0.08f),
                                Color.Transparent
                            ),
                            startY = 0f,
                            endY = size.height * 0.45f
                        )
                    )
                }
            }
    ) {
        content()
    }
}

/**
 * AeroCard: Interactive or display card matching Section 4 of Design Sheet.
 */
@Composable
fun AeroCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(12.dp),
    backgroundColor: Color? = null,
    borderColor: Color? = null,
    elevation: Dp = 4.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (onClick != null && isPressed) 0.98f else 1f,
        animationSpec = tween(durationMillis = 120),
        label = "aeroCardScale"
    )

    AeroSurface(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onClick
                    )
                } else Modifier
            ),
        shape = shape,
        backgroundColor = backgroundColor,
        borderColor = borderColor,
        elevation = elevation,
        content = content
    )
}

/**
 * AeroButtonVariant: Primary (gradient glossy), Secondary (frosted glass), Destructive
 */
enum class AeroButtonVariant {
    PRIMARY,
    SECONDARY,
    ACCENT_GREEN,
    DESTRUCTIVE
}

/**
 * AeroButton: Glossy pill button matching Section 4 of Design Sheet.
 */
@Composable
fun AeroButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: AeroButtonVariant = AeroButtonVariant.PRIMARY,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    fullWidth: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp, vertical = 12.dp)
) {
    val isDark = ArcluneTheme.config.darkTheme
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) 0.96f else 1f,
        animationSpec = tween(durationMillis = 100),
        label = "aeroButtonScale"
    )

    val shape = RoundedCornerShape(24.dp)
    val backgroundBrush = when (variant) {
        AeroButtonVariant.PRIMARY -> Brush.verticalGradient(
            colors = listOf(
                AeroAqua,
                AeroDeepSky
            )
        )
        AeroButtonVariant.ACCENT_GREEN -> Brush.verticalGradient(
            colors = listOf(
                AeroFreshGreen,
                AeroLeafGreen
            )
        )
        AeroButtonVariant.SECONDARY -> Brush.verticalGradient(
            colors = listOf(
                if (isDark) Color(0x331AA6C8) else Color(0xEEFFFFFF),
                if (isDark) Color(0x22111822) else Color(0xD9E9FAFF)
            )
        )
        AeroButtonVariant.DESTRUCTIVE -> Brush.verticalGradient(
            colors = listOf(
                Color(0xFFE53935),
                Color(0xFFB71C1C)
            )
        )
    }

    val contentColor = when (variant) {
        AeroButtonVariant.PRIMARY, AeroButtonVariant.ACCENT_GREEN, AeroButtonVariant.DESTRUCTIVE -> Color.White
        AeroButtonVariant.SECONDARY -> if (isDark) AeroSky else AeroTextPrimary
    }

    val borderColor = when (variant) {
        AeroButtonVariant.PRIMARY -> Color(0x80FFFFFF)
        AeroButtonVariant.ACCENT_GREEN -> Color(0x80FFFFFF)
        AeroButtonVariant.SECONDARY -> if (isDark) AeroDarkBorderStrong else AeroGlassBorder
        AeroButtonVariant.DESTRUCTIVE -> Color(0x80FFFFFF)
    }

    Box(
        modifier = modifier
            .then(if (fullWidth) Modifier.fillMaxWidth() else Modifier)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.5f
            }
            .shadow(
                elevation = if (variant == AeroButtonVariant.PRIMARY) 6.dp else 2.dp,
                shape = shape,
                ambientColor = AeroAqua.copy(alpha = 0.3f),
                spotColor = AeroDeepSky.copy(alpha = 0.4f)
            )
            .clip(shape)
            .background(backgroundBrush)
            .border(1.dp, borderColor, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = onClick
            )
            .drawWithContent {
                drawContent()
                // Gloss specular highlight over top half
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.45f),
                            Color.White.copy(alpha = 0.10f),
                            Color.Transparent
                        ),
                        startY = 0f,
                        endY = size.height * 0.5f
                    )
                )
            }
            .padding(contentPadding),
        contentAlignment = Alignment.Center
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    letterSpacing = 0.3.sp
                ),
                color = contentColor
            )
        }
    }
}

/**
 * AeroIconButton: Glossy circular button for media controls and navigation.
 */
@Composable
fun AeroIconButton(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    iconSize: Dp = 22.dp,
    tint: Color? = null,
    isPrimary: Boolean = false,
    enabled: Boolean = true
) {
    val isDark = ArcluneTheme.config.darkTheme
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) 0.92f else 1f,
        animationSpec = tween(durationMillis = 100),
        label = "aeroIconBtnScale"
    )

    val backgroundBrush = if (isPrimary) {
        Brush.verticalGradient(listOf(AeroFreshGreen, AeroLeafGreen))
    } else {
        Brush.verticalGradient(
            listOf(
                if (isDark) Color(0x401AA6C8) else Color(0xEEFFFFFF),
                if (isDark) Color(0x20111822) else Color(0xD9E9FAFF)
            )
        )
    }

    val resolvedTint = tint ?: if (isPrimary) {
        Color.White
    } else {
        if (isDark) AeroAqua else AeroDeepSky
    }

    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.4f
            }
            .shadow(
                elevation = if (isPrimary) 6.dp else 2.dp,
                shape = CircleShape,
                ambientColor = AeroAqua.copy(alpha = 0.3f),
                spotColor = AeroDeepSky.copy(alpha = 0.4f)
            )
            .clip(CircleShape)
            .background(backgroundBrush)
            .border(
                1.dp,
                if (isPrimary) Color(0x80FFFFFF) else if (isDark) AeroDarkBorderStrong else AeroGlassBorder,
                CircleShape
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = onClick
            )
            .drawWithContent {
                drawContent()
                // Gloss highlight
                drawCircle(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = if (isPrimary) 0.5f else 0.35f),
                            Color.Transparent
                        ),
                        startY = 0f,
                        endY = this.size.height * 0.5f
                    ),
                    radius = this.size.minDimension / 2f
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = resolvedTint,
            modifier = Modifier.size(iconSize)
        )
    }
}

/**
 * AeroChip: Rounded category filter chip (Section 4).
 */
@Composable
fun AeroChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null
) {
    val isDark = ArcluneTheme.config.darkTheme
    val shape = RoundedCornerShape(20.dp)

    val backgroundBrush = if (selected) {
        Brush.horizontalGradient(listOf(AeroAqua, AeroDeepSky))
    } else {
        Brush.verticalGradient(
            listOf(
                if (isDark) Color(0x33111822) else Color(0xCCFFFFFF),
                if (isDark) Color(0x22181C2A) else Color(0xB3E9FAFF)
            )
        )
    }

    val contentColor = if (selected) {
        Color.White
    } else {
        if (isDark) AeroDarkTextSecondary else AeroTextSecondary
    }

    val border = if (selected) {
        BorderStroke(1.dp, Color(0x80FFFFFF))
    } else {
        BorderStroke(1.dp, if (isDark) AeroDarkBorder else AeroGlassBorder)
    }

    Surface(
        modifier = modifier
            .clip(shape)
            .clickable(onClick = onClick),
        shape = shape,
        color = Color.Transparent,
        border = border,
        shadowElevation = if (selected) 4.dp else 1.dp
    ) {
        Box(
            modifier = Modifier
                .background(backgroundBrush)
                .drawWithContent {
                    drawContent()
                    if (selected) {
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(Color.White.copy(alpha = 0.35f), Color.Transparent),
                                startY = 0f,
                                endY = size.height * 0.5f
                            )
                        )
                    }
                }
                .padding(horizontal = 16.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                    ),
                    color = contentColor
                )
            }
        }
    }
}

/**
 * AeroSearchBar: Frosted glass search bar pill (Section 4).
 */
@Composable
fun AeroSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Search artists, albums, songs...",
    onSearch: () -> Unit = {},
    trailingAction: (@Composable () -> Unit)? = null
) {
    val isDark = ArcluneTheme.config.darkTheme
    val shape = RoundedCornerShape(24.dp)

    AeroSurface(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp),
        shape = shape,
        backgroundColor = if (isDark) Color(0xD9111822) else Color(0xCCFFFFFF),
        borderColor = if (isDark) AeroDarkBorderStrong else AeroGlassBorder,
        elevation = 2.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = "Search",
                tint = if (isDark) AeroAqua else AeroDeepSky,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                        color = if (isDark) AeroDarkTextMuted else AeroTextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = TextStyle(
                        color = if (isDark) AeroDarkTextPrimary else AeroTextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    cursorBrush = SolidColor(if (isDark) AeroAqua else AeroDeepSky),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (query.isNotEmpty()) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "Clear",
                    tint = if (isDark) AeroDarkTextSecondary else AeroTextSecondary,
                    modifier = Modifier
                        .size(18.dp)
                        .clickable { onQueryChange("") }
                )
            }
            if (trailingAction != null) {
                trailingAction()
            }
        }
    }
}

/**
 * AeroSeekBar: Thin glowing seek bar (Section 4 & Section 7).
 */
@Composable
fun AeroSeekBar(
    fraction: Float,
    onSeekStart: () -> Unit = {},
    onSeek: (Float) -> Unit = {},
    onSeekEnd: (Float) -> Unit = {},
    modifier: Modifier = Modifier,
    contentDescriptionText: String? = null
) {
    val isDark = ArcluneTheme.config.darkTheme
    val safeFraction = fraction.coerceIn(0f, 1f)
    var barWidthPx by remember { mutableIntStateOf(0) }
    val thumbDiameter = 14.dp
    val trackHeight = 4.dp
    val density = androidx.compose.ui.platform.LocalDensity.current

    val currentOnSeekStart by rememberUpdatedState(onSeekStart)
    val currentOnSeek by rememberUpdatedState(onSeek)
    val currentOnSeekEnd by rememberUpdatedState(onSeekEnd)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(28.dp)
            .onSizeChanged { barWidthPx = it.width }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    val widthPx = if (size.width > 0) size.width.toFloat() else if (barWidthPx > 0) barWidthPx.toFloat() else 1f
                    fun calcFraction(x: Float): Float = (x / widthPx).coerceIn(0f, 1f)

                    var currentFraction = calcFraction(down.position.x)
                    currentOnSeekStart()
                    currentOnSeek(currentFraction)

                    var completed = false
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
                            currentOnSeek(currentFraction)
                        }
                    } finally {
                        if (!completed) {
                            currentOnSeekEnd(currentFraction)
                        }
                    }
                }
            }
            .semantics {
                if (contentDescriptionText != null) contentDescription = contentDescriptionText
            },
        contentAlignment = Alignment.CenterStart
    ) {
        // Inactive background track
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeight)
                .clip(RoundedCornerShape(trackHeight))
                .background(if (isDark) Color(0x3339D6D0) else Color(0x33168DCC))
        )
        // Active glowing progress track (Aqua -> DeepSky -> FreshGreen)
        Box(
            modifier = Modifier
                .fillMaxWidth(safeFraction)
                .height(trackHeight)
                .clip(RoundedCornerShape(trackHeight))
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            AeroDeepSky,
                            AeroAqua,
                            AeroFreshGreen
                        )
                    )
                )
        )
        // Glossy thumb
        val thumbPx = with(density) { thumbDiameter.toPx() }
        val travel = (barWidthPx - thumbPx).coerceAtLeast(0f)
        val xOffset = (safeFraction * travel).roundToInt()

        Box(
            modifier = Modifier
                .offset { IntOffset(xOffset, 0) }
                .size(thumbDiameter)
                .shadow(elevation = 3.dp, shape = CircleShape, spotColor = AeroAqua)
                .clip(CircleShape)
                .background(Color.White)
                .border(2.5.dp, AeroAqua, CircleShape)
        )
    }
}

/**
 * AeroNavItem: Navigation item representation.
 */
data class AeroNavItem(
    val route: String,
    val label: String,
    val icon: ImageVector
)

val defaultAeroNavItems = listOf(
    AeroNavItem(route = Screen.Home.route, label = "Home", icon = Icons.Outlined.Home),
    AeroNavItem(route = Screen.Discover.route, label = "Search", icon = Icons.Outlined.Search),
    AeroNavItem(route = Screen.Library.route, label = "Library", icon = Icons.Outlined.LibraryMusic),
    AeroNavItem(route = Screen.Downloads.route, label = "Downloads", icon = Icons.Outlined.CloudDownload)
)

/**
 * AeroNavigationBar: Floating translucent pill navigation bar (Section 8).
 */
@Composable
fun AeroNavigationBar(
    currentRoute: String?,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier,
    items: List<AeroNavItem> = defaultAeroNavItems
) {
    val isDark = ArcluneTheme.config.darkTheme
    val pillShape = RoundedCornerShape(32.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        AeroSurface(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp),
            shape = pillShape,
            backgroundColor = if (isDark) Color(0xE6111822) else Color(0xE6FFFFFF),
            borderColor = if (isDark) AeroDarkBorderStrong else AeroGlassBorder,
            elevation = 8.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items.forEach { item ->
                    val isSearchOrDiscover = (item.route == Screen.Discover.route || item.route == Screen.Search.route) &&
                            (currentRoute == Screen.Discover.route || currentRoute == Screen.Search.route)
                    val selected = currentRoute == item.route || isSearchOrDiscover
                    AeroNavCell(
                        item = item,
                        selected = selected,
                        isDark = isDark,
                        onClick = { onNavigate(item.route) }
                    )
                }
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.AeroNavCell(
    item: AeroNavItem,
    selected: Boolean,
    isDark: Boolean,
    onClick: () -> Unit
) {
    val activeColor = if (isDark) AeroAqua else AeroDeepSky
    val inactiveColor = if (isDark) AeroDarkTextMuted else AeroTextSecondary

    Box(
        modifier = Modifier
            .weight(1f)
            .fillMaxSize()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier.size(32.dp),
                contentAlignment = Alignment.Center
            ) {
                if (selected) {
                    // Glowing circular halo behind active icon
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        AeroAqua.copy(alpha = if (isDark) 0.5f else 0.35f),
                                        Color.Transparent
                                    )
                                )
                            )
                    )
                }
                Icon(
                    imageVector = item.icon,
                    contentDescription = item.label,
                    tint = if (selected) activeColor else inactiveColor,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = item.label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                ),
                color = if (selected) activeColor else inactiveColor
            )
        }
    }
}

/**
 * AeroDialog: Frosted translucent modal dialog (Section 4).
 */
@Composable
fun AeroDialog(
    onDismissRequest: () -> Unit,
    title: String,
    message: String? = null,
    confirmText: String = "OK",
    onConfirm: () -> Unit = onDismissRequest,
    dismissText: String? = "Cancel",
    onDismiss: (() -> Unit)? = onDismissRequest,
    content: (@Composable () -> Unit)? = null
) {
    val isDark = ArcluneTheme.config.darkTheme

    Dialog(onDismissRequest = onDismissRequest) {
        AeroSurface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            shape = RoundedCornerShape(16.dp),
            backgroundColor = if (isDark) Color(0xF2111822) else Color(0xF2FFFFFF),
            borderColor = if (isDark) AeroDarkBorderStrong else AeroGlassBorder,
            elevation = 12.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    ),
                    color = if (isDark) AeroDarkTextPrimary else AeroTextPrimary
                )
                if (!message.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                        color = if (isDark) AeroDarkTextSecondary else AeroTextSecondary
                    )
                }
                if (content != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    content()
                }
                Spacer(modifier = Modifier.height(20.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (dismissText != null && onDismiss != null) {
                        AeroButton(
                            text = dismissText,
                            onClick = onDismiss,
                            variant = AeroButtonVariant.SECONDARY
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                    }
                    AeroButton(
                        text = confirmText,
                        onClick = onConfirm,
                        variant = AeroButtonVariant.PRIMARY
                    )
                }
            }
        }
    }
}

/**
 * AeroBubble: Vector Frutiger Aero bubble with specular reflection highlight.
 */
@Composable
fun AeroBubble(
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
    alpha: Float = 0.85f
) {
    Canvas(modifier = modifier.size(size)) {
        val radius = this.size.minDimension / 2f
        val center = Offset(radius, radius)

        // 1. Base sphere translucent radial glow
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.15f * alpha),
                    AeroAqua.copy(alpha = 0.25f * alpha),
                    AeroDeepSky.copy(alpha = 0.40f * alpha),
                    Color.White.copy(alpha = 0.60f * alpha)
                ),
                center = center,
                radius = radius
            ),
            radius = radius,
            center = center
        )

        // 2. Outer rim stroke
        drawCircle(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.8f * alpha),
                    AeroAqua.copy(alpha = 0.5f * alpha)
                )
            ),
            radius = radius - 0.75f,
            center = center,
            style = Stroke(width = 1.5f)
        )

        // 3. Specular reflection arc (top-left)
        val highlightPath = Path().apply {
            moveTo(radius * 0.45f, radius * 0.25f)
            cubicTo(
                radius * 0.75f, radius * 0.20f,
                radius * 0.95f, radius * 0.35f,
                radius * 1.15f, radius * 0.55f
            )
            cubicTo(
                radius * 0.90f, radius * 0.45f,
                radius * 0.65f, radius * 0.35f,
                radius * 0.45f, radius * 0.25f
            )
            close()
        }
        drawPath(
            path = highlightPath,
            color = Color.White.copy(alpha = 0.85f * alpha)
        )

        // 4. Subtle bottom-right inner reflection
        drawCircle(
            color = Color.White.copy(alpha = 0.35f * alpha),
            radius = radius * 0.15f,
            center = Offset(radius * 1.45f, radius * 1.45f)
        )
    }
}

/**
 * AeroMood: Environmental presets from Section 5.
 */
enum class AeroMood {
    SKY,       // Home: sunny sky, clouds, bottom nature green
    AQUA,      // Library: crystal cyan water
    NATURE,    // Album/Artist: sunlit foliage & bokeh
    WATER,     // Player: deep rippling crystal water
    NIGHT      // Dark Mode: midnight sky & cyan aurora
}

/**
 * AeroBackground: Reusable environmental background system (Section 5).
 */
@Composable
fun AeroBackground(
    modifier: Modifier = Modifier,
    mood: AeroMood = AeroMood.SKY,
    content: @Composable () -> Unit
) {
    val isDark = ArcluneTheme.config.darkTheme
    val effectiveMood = if (isDark) AeroMood.NIGHT else mood

    Box(modifier = modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val width = size.width
            val height = size.height

            when (effectiveMood) {
                AeroMood.SKY -> {
                    // Sky gradient: brilliant sky blue to foam cloud
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                AeroSky,
                                AeroSky.copy(alpha = 0.75f),
                                AeroCloud,
                                AeroFoam
                            ),
                            startY = 0f,
                            endY = height
                        )
                    )
                    // Soft sunny cloud glow in upper portion
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.7f),
                                Color.White.copy(alpha = 0.2f),
                                Color.Transparent
                            ),
                            center = Offset(width * 0.85f, height * 0.18f),
                            radius = width * 0.65f
                        )
                    )
                    // Bottom nature hill / green wash
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                AeroFreshGreen.copy(alpha = 0.12f),
                                AeroFreshGreen.copy(alpha = 0.28f)
                            ),
                            startY = height * 0.65f,
                            endY = height
                        )
                    )
                }

                AeroMood.AQUA -> {
                    // Aquatic cyan gradient
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                AeroDeepSky,
                                AeroWater,
                                AeroAqua.copy(alpha = 0.7f),
                                AeroFoam
                            ),
                            startY = 0f,
                            endY = height
                        )
                    )
                    // Ambient light rays
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.45f),
                                Color.Transparent
                            ),
                            center = Offset(width * 0.5f, 0f),
                            radius = height * 0.6f
                        )
                    )
                }

                AeroMood.NATURE -> {
                    // Sunlit nature foliage greens & sky
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                AeroSky.copy(alpha = 0.6f),
                                AeroCloud,
                                AeroFreshGreen.copy(alpha = 0.4f),
                                AeroLeafGreen.copy(alpha = 0.7f)
                            ),
                            startY = 0f,
                            endY = height
                        )
                    )
                    // Warm sun bokeh
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0x60FFF9C4),
                                Color.Transparent
                            ),
                            center = Offset(width * 0.25f, height * 0.25f),
                            radius = width * 0.5f
                        )
                    )
                }

                AeroMood.WATER -> {
                    // Deep rippling crystal water (Hero Player view)
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFF0D3F66),
                                AeroDeepSky,
                                AeroWater,
                                Color(0xFF0F4770)
                            ),
                            startY = 0f,
                            endY = height
                        )
                    )
                    // Concentric ripple water rings
                    val rippleCenter = Offset(width * 0.5f, height * 0.45f)
                    val maxRipple = width * 0.75f
                    for (i in 1..4) {
                        val r = maxRipple * (i / 4f)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.15f / i),
                                    Color.Transparent
                                ),
                                center = rippleCenter,
                                radius = r
                            ),
                            center = rippleCenter,
                            radius = r,
                            style = Stroke(width = 1.5f)
                        )
                    }
                    // Ambient center glow
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                AeroAqua.copy(alpha = 0.35f),
                                Color.Transparent
                            ),
                            center = rippleCenter,
                            radius = maxRipple
                        )
                    )
                }

                AeroMood.NIGHT -> {
                    // Dark Aero / Night Sky
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                AeroDarkBase,
                                Color(0xFF0E1A29),
                                AeroDarkSurface,
                                AeroDarkBase
                            ),
                            startY = 0f,
                            endY = height
                        )
                    )
                    // Cyan aurora wave
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                AeroAqua.copy(alpha = 0.25f),
                                AeroDeepSky.copy(alpha = 0.12f),
                                Color.Transparent
                            ),
                            center = Offset(width * 0.7f, height * 0.3f),
                            radius = width * 0.8f
                        )
                    )
                }
            }
        }
        content()
    }
}

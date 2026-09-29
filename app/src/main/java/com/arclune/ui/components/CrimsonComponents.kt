package com.arclune.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arclune.ui.theme.ArcluneTheme
import kotlin.math.roundToInt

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
    val thumbDiameter = 12.dp
    val trackHeight = 3.dp
    val density = androidx.compose.ui.platform.LocalDensity.current

    fun fractionFor(xPx: Float): Float {
        if (barWidthPx <= 0) return safeFraction
        return (xPx / barWidthPx.toFloat()).coerceIn(0f, 1f)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(24.dp)
            .onSizeChanged { barWidthPx = it.width }
            .pointerInput(barWidthPx) {
                detectTapGestures { offset ->
                    val f = fractionFor(offset.x)
                    onSeekStart()
                    onSeek(f)
                    onSeekEnd(f)
                }
            }
            .pointerInput(barWidthPx) {
                detectHorizontalDragGestures(
                    onDragStart = { onSeekStart() },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        onSeek(fractionFor(change.position.x))
                    },
                    onDragEnd = { onSeekEnd(safeFraction) },
                    onDragCancel = { onSeekEnd(safeFraction) }
                )
            }
            .semantics {
                if (contentDescriptionText != null) contentDescription = contentDescriptionText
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
                .background(ArcluneTheme.colors.accent)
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
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) trackWidth - thumbSize - 3.dp else 3.dp,
        label = "crimsonToggleThumb"
    )
    val alpha = if (enabled) 1f else 0.4f
    Box(
        modifier = modifier
            .size(trackWidth, trackHeight)
            .clip(RoundedCornerShape(trackHeight))
            .background(
                if (checked) ArcluneTheme.colors.accent.copy(alpha = alpha)
                else ArcluneTheme.colors.elevatedSurface.copy(alpha = alpha)
            )
            .border(
                1.dp,
                if (checked) ArcluneTheme.colors.accentBright.copy(alpha = 0.6f * alpha)
                else ArcluneTheme.colors.border.copy(alpha = alpha),
                RoundedCornerShape(trackHeight)
            )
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
// Small circular dark button with subtle border.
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
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(containerColor.copy(alpha = if (enabled) 1f else 0.4f))
            .border(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.7f), CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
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

// ── Crimson full-width action row (Playlist/Add, Download rows) ──────────────
@Composable
fun CrimsonActionRow(
    onClick: () -> Unit,
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    trailingText: String? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(ArcluneTheme.colors.elevatedSurface)
            .border(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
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

// ── Crimson compact bottom bar (Home / Discover / Library) ───────────────────
data class CrimsonNavItem(val route: String, val label: String, val icon: ImageVector)

val crimsonBottomNavItems = listOf(
    CrimsonNavItem(route = "home", label = "Home", icon = Icons.Outlined.Home),
    CrimsonNavItem(route = "discover", label = "Discover", icon = Icons.Outlined.Explore),
    CrimsonNavItem(route = "library", label = "Library", icon = Icons.Outlined.LibraryMusic)
)

@Composable
fun CrimsonBottomBar(
    currentRoute: String?,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier,
    items: List<CrimsonNavItem> = crimsonBottomNavItems
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(ArcluneTheme.colors.border.copy(alpha = 0.6f))
        )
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
    Box(
        modifier = Modifier
            .weight(1f)
            .fillMaxSize()
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Column(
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
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(ArcluneTheme.colors.elevatedSurface)
            .border(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Queue",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, letterSpacing = 0.8.sp),
                color = ArcluneTheme.colors.textMuted,
                fontWeight = FontWeight.SemiBold
            )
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
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.sp,
                letterSpacing = 0.8.sp,
                fontWeight = FontWeight.SemiBold
            ),
            color = ArcluneTheme.colors.textMuted,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(ArcluneTheme.colors.secondaryBg.copy(alpha = 0.6f))
                .border(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 4.dp)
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
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier.widthIn(min = widthMin, max = widthMax),
        shape = RoundedCornerShape(16.dp),
        containerColor = ArcluneTheme.colors.elevatedSurface,
        tonalElevation = 0.dp,
        shadowElevation = 12.dp,
        border = BorderStroke(1.dp, ArcluneTheme.colors.accent.copy(alpha = 0.35f)),
        content = {
            // Crimson top wash: genuine surface treatment on the real shape.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                ArcluneTheme.colors.accent,
                                ArcluneTheme.colors.accent.copy(alpha = 0.25f),
                                Color.Transparent
                            )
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
@Composable
fun CrimsonDialogShell(
    onDismissRequest: () -> Unit,
    title: String,
    onDismissLabel: String? = null,
    onDismiss: (() -> Unit)? = null,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismissRequest) {
        androidx.compose.material3.Surface(
            shape = RoundedCornerShape(16.dp),
            color = ArcluneTheme.colors.elevatedSurface,
            tonalElevation = 0.dp,
            shadowElevation = 12.dp,
            border = BorderStroke(1.dp, ArcluneTheme.colors.accent.copy(alpha = 0.35f))
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Crimson top wash: genuine surface treatment on the real shape.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    ArcluneTheme.colors.accent,
                                    ArcluneTheme.colors.accent.copy(alpha = 0.25f),
                                    Color.Transparent
                                )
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
                content()
                if (onDismissLabel != null && onDismiss != null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.End)
                            .clickable(onClick = onDismiss)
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

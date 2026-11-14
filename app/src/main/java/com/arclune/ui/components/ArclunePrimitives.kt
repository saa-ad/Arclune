package com.arclune.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.theme.ArcluneThemeVariant
import com.arclune.ui.theme.PaperCardBackground
import com.arclune.ui.theme.SketchGraphiteDivider
import com.arclune.ui.theme.SketchStroke
import com.arclune.ui.theme.TornEdge
import com.arclune.ui.theme.tornPaperEdge

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArcluneCard(
    modifier: Modifier = Modifier,
    variant: CardVariant = CardVariant.ELEVATED,
    shape: androidx.compose.ui.graphics.Shape? = null,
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

    // Pass 5: subtle pressed feedback (1.0 → 0.98, Micro 120ms) on
    // pressable cards, same pattern as the playlist long-press rows.
    // GPU-layer scale only; layout and hitbox unchanged; default ripple
    // preserved. Sketch paper rows keep scale 1.0 so press feedback
    // never stacks on the hand-drawn tilt transform.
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

    val baseModifier = modifier
        .fillMaxWidth()
        .clip(effectiveShape)
        .graphicsLayer {
            scaleX = pressScale
            scaleY = pressScale
        }
        .let {
            if (clickAction != null) it.clickable(
                interactionSource = pressInteraction,
                indication = LocalIndication.current,
                onClick = clickAction
            ) else it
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArcluneButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: ButtonVariant = ButtonVariant.PRIMARY,
    size: ButtonSize = ButtonSize.MEDIUM,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    iconPosition: IconPosition = IconPosition.START,
    enabled: Boolean = true,
    fullWidth: Boolean = false
) {
    val isSketch = ArcluneTheme.config.variant == ArcluneThemeVariant.SKETCH
    val containerColor: Color
    val contentColor: Color
    val borderColor: Color
    val shadowElevation: androidx.compose.ui.unit.Dp
    when (variant) {
        ButtonVariant.PRIMARY -> {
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

    val horizontalPadding: androidx.compose.ui.unit.Dp
    val verticalPadding: androidx.compose.ui.unit.Dp
    val textStyle: androidx.compose.ui.text.TextStyle
    val iconSize: androidx.compose.ui.unit.Dp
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

    val shape = if (isSketch) ArcluneTheme.shapes.organicMedium else ArcluneTheme.shapes.medium

    Surface(
        modifier = modifier
            .then(if (fullWidth) Modifier.fillMaxWidth() else Modifier)
            .clickable(enabled, onClick = onClick)
            .padding(horizontal = horizontalPadding, vertical = verticalPadding)
            .then(
                if (isSketch && variant != ButtonVariant.GHOST) {
                    SketchStroke(
                        color = if (borderColor != Color.Transparent) borderColor else ArcluneTheme.colors.ink
                    )
                } else {
                    Modifier
                }
            ),
        shape = shape,
        color = if (enabled) containerColor else containerColor.copy(alpha = 0.4f),
        border = if (borderColor != Color.Transparent)
            androidx.compose.foundation.BorderStroke(1.5.dp, if (enabled) borderColor else borderColor.copy(alpha = 0.4f))
        else null,
        shadowElevation = shadowElevation
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = if (icon == null) Arrangement.Center else Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null && iconPosition == IconPosition.START) {
                Icon(imageVector = icon, contentDescription = null, tint = contentColor.copy(alpha = if (enabled) 1f else 0.4f), modifier = Modifier.size(iconSize))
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
                Icon(imageVector = icon, contentDescription = null, tint = contentColor.copy(alpha = if (enabled) 1f else 0.4f), modifier = Modifier.size(iconSize))
            }
        }
    }
}

enum class ButtonVariant { PRIMARY, SECONDARY, OUTLINE, GHOST, DESTRUCTIVE }
enum class ButtonSize { SMALL, MEDIUM, LARGE, HERO }
enum class IconPosition { START, END }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArcluneIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    variant: IconButtonVariant = IconButtonVariant.STANDARD,
    size: IconButtonSize = IconButtonSize.MEDIUM,
    tint: Color? = null,
    enabled: Boolean = true
) {
    val isSketch = ArcluneTheme.config.variant == ArcluneThemeVariant.SKETCH
    val containerColor: Color
    val defaultTint: Color
    val borderColor: Color
    when (variant) {
        IconButtonVariant.STANDARD -> {
            containerColor = ArcluneTheme.colors.elevatedSurface
            defaultTint = ArcluneTheme.colors.textPrimary
            borderColor = ArcluneTheme.colors.border
        }
        IconButtonVariant.ACCENT -> {
            containerColor = ArcluneTheme.colors.accent.copy(alpha = 0.15f)
            defaultTint = ArcluneTheme.colors.accent
            borderColor = ArcluneTheme.colors.accent.copy(alpha = 0.3f)
        }
        IconButtonVariant.TRANSPARENT -> {
            containerColor = Color.Transparent
            defaultTint = ArcluneTheme.colors.textSecondary
            borderColor = Color.Transparent
        }
        IconButtonVariant.FAVORITE_ACTIVE -> {
            containerColor = ArcluneTheme.colors.accent.copy(alpha = 0.15f)
            defaultTint = ArcluneTheme.colors.accent
            borderColor = ArcluneTheme.colors.accent.copy(alpha = 0.3f)
        }
    }

    val buttonSize: androidx.compose.ui.unit.Dp
    val iconSize: androidx.compose.ui.unit.Dp
    when (size) {
        IconButtonSize.SMALL -> {
            buttonSize = 32.dp
            iconSize = 18.dp
        }
        IconButtonSize.MEDIUM -> {
            buttonSize = 40.dp
            iconSize = 22.dp
        }
        IconButtonSize.LARGE -> {
            buttonSize = 48.dp
            iconSize = 26.dp
        }
        IconButtonSize.HERO -> {
            buttonSize = 64.dp
            iconSize = 32.dp
        }
    }

    val shape = if (isSketch) ArcluneTheme.shapes.organicSmall else ArcluneTheme.shapes.small

    Surface(
        modifier = modifier
            .size(buttonSize)
            .clickable(enabled, onClick = onClick)
            .then(
                if (isSketch && variant != IconButtonVariant.TRANSPARENT) {
                    SketchStroke(
                        color = if (borderColor != Color.Transparent) borderColor else ArcluneTheme.colors.ink
                    )
                } else {
                    Modifier
                }
            ),
        shape = shape,
        color = if (enabled) containerColor else containerColor.copy(alpha = 0.4f),
        border = if (borderColor != Color.Transparent)
            androidx.compose.foundation.BorderStroke(1.dp, if (enabled) borderColor else borderColor.copy(alpha = 0.4f))
        else null
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = (tint ?: defaultTint).copy(alpha = if (enabled) 1f else 0.4f),
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

enum class IconButtonVariant { STANDARD, ACCENT, TRANSPARENT, FAVORITE_ACTIVE }
enum class IconButtonSize { SMALL, MEDIUM, LARGE, HERO }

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
            // Approved graphite-divider raster for section separation.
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
    icon: androidx.compose.ui.graphics.vector.ImageVector,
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
        // Approved graphite-divider raster (never stretched: cropped to a
        // fixed height inside the asset composable).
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
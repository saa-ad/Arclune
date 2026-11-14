package com.arclune.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arclune.ui.theme.AeroAqua
import com.arclune.ui.theme.AeroDeepSky
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.theme.ArcluneThemeVariant
import com.arclune.ui.theme.isAero
import com.arclune.ui.components.ArcluneButton
import com.arclune.ui.components.ButtonVariant
import com.arclune.ui.components.ButtonSize
import com.arclune.ui.components.AeroButton
import com.arclune.ui.components.AeroButtonVariant

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    description: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    decorative: Boolean = true
) {
    val isAero = ArcluneTheme.isAero()
    val isDark = ArcluneTheme.config.darkTheme
    val isSketch = ArcluneTheme.config.variant == ArcluneThemeVariant.SKETCH
    val isMidnight = ArcluneTheme.config.variant == ArcluneThemeVariant.MIDNIGHT

    val iconSize = (ArcluneTheme.dimensions.iconHero.value * 1.5).dp

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(ArcluneTheme.spacing.large),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        if (isAero) {
            // Luminous Aero Icon Bubble
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .shadow(8.dp, CircleShape, spotColor = AeroAqua)
                    .clip(CircleShape)
                    .background(
                        if (isDark) {
                            Brush.verticalGradient(
                                listOf(
                                    Color(0x5539D6D0),
                                    Color(0x33168DCC)
                                )
                            )
                        } else {
                            Brush.verticalGradient(
                                listOf(
                                    Color(0xE6FFFFFF),
                                    Color(0xCCE0F7FE)
                                )
                            )
                        }
                    )
                    .border(
                        1.5.dp,
                        if (isDark) Color(0x6639D6D0) else Color(0x99FFFFFF),
                        CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (isDark) AeroAqua else AeroDeepSky,
                    modifier = Modifier.size(36.dp)
                )
            }
        } else {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isSketch) ArcluneTheme.colors.ink else ArcluneTheme.colors.textMuted,
                modifier = Modifier.size(iconSize)
            )
        }

        Spacer(modifier = Modifier.height(ArcluneTheme.spacing.large))

        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = ArcluneTheme.colors.textPrimary,
            textAlign = TextAlign.Center,
            fontWeight = if (isSketch) androidx.compose.ui.text.font.FontWeight.Normal else androidx.compose.ui.text.font.FontWeight.SemiBold
        )

        if (!description.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(ArcluneTheme.spacing.medium))
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = ArcluneTheme.colors.textSecondary,
                textAlign = TextAlign.Center
            )
        }

        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.height(ArcluneTheme.spacing.large))
            if (isAero) {
                AeroButton(
                    text = actionLabel,
                    onClick = onAction,
                    variant = AeroButtonVariant.PRIMARY
                )
            } else {
                ArcluneButton(
                    text = actionLabel,
                    onClick = onAction,
                    variant = ButtonVariant.PRIMARY,
                    size = ButtonSize.MEDIUM
                )
            }
        }
    }
}
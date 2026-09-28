package com.arclune.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.theme.ArcluneThemeVariant
import com.arclune.ui.components.ArcluneButton
import com.arclune.ui.components.ButtonVariant
import com.arclune.ui.components.ButtonSize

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
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (isSketch) ArcluneTheme.colors.ink else ArcluneTheme.colors.textMuted,
            modifier = Modifier.size(iconSize)
        )

        Spacer(modifier = Modifier.height(ArcluneTheme.spacing.large))

        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = ArcluneTheme.colors.textPrimary,
            textAlign = TextAlign.Center,
            fontWeight = if (isSketch) androidx.compose.ui.text.font.FontWeight.Normal else androidx.compose.ui.text.font.FontWeight.Medium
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
            ArcluneButton(
                text = actionLabel,
                onClick = onAction,
                variant = ButtonVariant.PRIMARY,
                size = ButtonSize.MEDIUM
            )
        }
    }
}
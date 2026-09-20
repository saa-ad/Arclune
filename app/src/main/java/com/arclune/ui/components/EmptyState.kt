package com.arclune.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.dp
import com.arclune.ui.theme.ArcluneTheme

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    description: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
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
            tint = ArcluneTheme.colors.textMuted,
            modifier = Modifier.size(ArcluneTheme.dimensions.iconHero)
        )

        Spacer(modifier = Modifier.height(ArcluneTheme.spacing.medium))

        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = ArcluneTheme.colors.textPrimary,
            textAlign = TextAlign.Center
        )

        if (!description.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(ArcluneTheme.spacing.small))
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = ArcluneTheme.colors.textSecondary,
                textAlign = TextAlign.Center
            )
        }

        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.height(ArcluneTheme.spacing.medium))
            OutlinedButton(
                onClick = onAction,
                shape = RoundedCornerShape(ArcluneTheme.cornerRadius.medium),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = ArcluneTheme.colors.accent
                ),
                border = BorderStroke(1.dp, ArcluneTheme.colors.accent)
            ) {
                Text(
                    text = actionLabel
                )
            }
        }
    }
}

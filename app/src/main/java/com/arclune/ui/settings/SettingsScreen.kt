package com.arclune.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arclune.domain.visualizer.VisualizerMode
import com.arclune.ui.theme.ArcluneTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onNavigateBack: () -> Unit = {},
    onNavigateToAbout: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = ArcluneTheme.colors.primaryBg,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back",
                            tint = ArcluneTheme.colors.textPrimary
                        )
                    }
                },
                title = {
                    Text(
                        text = "Settings",
                        style = MaterialTheme.typography.displayLarge,
                        color = ArcluneTheme.colors.textPrimary,
                        fontWeight = FontWeight.Light
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = ArcluneTheme.colors.primaryBg
                )
            )
        }
    ) { innerPadding ->
        val adaptiveLayout = ArcluneTheme.adaptiveLayout
        val contentModifier = Modifier
            .fillMaxWidth()
            .let { if (adaptiveLayout.contentMaxWidth != Dp.Unspecified) it.widthIn(max = adaptiveLayout.contentMaxWidth) else it }

        Column(
            modifier = contentModifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = adaptiveLayout.horizontalPadding)
        ) {
            Text(
                text = "ARCLUNE Audio Engine",
                style = MaterialTheme.typography.titleMedium,
                color = ArcluneTheme.colors.accent
            )
            Spacer(modifier = Modifier.height(ArcluneTheme.spacing.small))
            Text(
                text = "Version ${uiState.appVersion}",
                style = MaterialTheme.typography.bodyMedium,
                color = ArcluneTheme.colors.textSecondary
            )
            Spacer(modifier = Modifier.height(ArcluneTheme.spacing.large))
            Text(
                text = "Offline-first architecture with real-time audio visualization, synchronized lyrics, and zero advertising.",
                style = MaterialTheme.typography.bodyLarge,
                color = ArcluneTheme.colors.textPrimary
            )
            Spacer(modifier = Modifier.height(ArcluneTheme.spacing.extraLarge))

            // Visualizer Mode Selector
            VisualizerModeSelector(
                currentMode = uiState.visualizerMode,
                onModeChange = viewModel::setVisualizerMode
            )

            Spacer(modifier = Modifier.height(ArcluneTheme.spacing.extraLarge))

            TextButton(onClick = onNavigateToAbout) {
                Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = null,
                    tint = ArcluneTheme.colors.accent
                )
                Text(
                    text = "About ARCLUNE",
                    color = ArcluneTheme.colors.accent,
                    modifier = Modifier.padding(start = ArcluneTheme.spacing.small)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VisualizerModeSelector(
    currentMode: VisualizerMode,
    onModeChange: (VisualizerMode) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = "Visualizer Mode",
            style = MaterialTheme.typography.titleMedium,
            color = ArcluneTheme.colors.textPrimary
        )
        Spacer(modifier = Modifier.height(ArcluneTheme.spacing.small))
        Text(
            text = "Choose how audio is visualized during playback",
            style = MaterialTheme.typography.bodySmall,
            color = ArcluneTheme.colors.textMuted
        )
        Spacer(modifier = Modifier.height(ArcluneTheme.spacing.medium))
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(ArcluneTheme.spacing.small)
        ) {
            VisualizerMode.values().forEach { mode ->
                ModeOptionCard(
                    mode = mode,
                    isSelected = mode == currentMode,
                    onClick = { onModeChange(mode) }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModeOptionCard(
    mode: VisualizerMode,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = CardDefaults.cardColors(
        containerColor = if (isSelected)
            ArcluneTheme.colors.accent.copy(alpha = 0.18f)
        else
            ArcluneTheme.colors.secondaryBg.copy(alpha = 0.6f),
        contentColor = if (isSelected) ArcluneTheme.colors.accent else ArcluneTheme.colors.textPrimary
    )

    Card(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = ArcluneTheme.spacing.small),
        colors = colors,
        shape = RoundedCornerShape(ArcluneTheme.cornerRadius.medium)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(ArcluneTheme.spacing.medium),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = mode.displayName,
                style = MaterialTheme.typography.bodyLarge,
                color = if (isSelected) ArcluneTheme.colors.accent else ArcluneTheme.colors.textPrimary,
                fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal
            )
            if (isSelected) {
                Icon(
                    imageVector = Icons.Outlined.Check,
                    contentDescription = "Selected",
                    tint = ArcluneTheme.colors.accent,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

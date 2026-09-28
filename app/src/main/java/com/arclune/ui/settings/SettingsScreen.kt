package com.arclune.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ColorLens
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Radio
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arclune.domain.visualizer.VisualizerMode
import com.arclune.ui.theme.ArcluneTheme
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onNavigateBack: () -> Unit = {},
    onNavigateToAbout: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val scrollState = rememberScrollState()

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
                        style = MaterialTheme.typography.titleLarge,
                        color = ArcluneTheme.colors.textPrimary,
                        fontWeight = FontWeight.Medium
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
                .verticalScroll(scrollState)
                .padding(horizontal = adaptiveLayout.horizontalPadding, vertical = ArcluneTheme.spacing.medium),
            verticalArrangement = Arrangement.spacedBy(ArcluneTheme.spacing.large)
        ) {
            // ── 1. Appearance Card ──────────────────────────────────────────────
            SettingsSectionCard(
                title = "Appearance",
                icon = Icons.Outlined.ColorLens
            ) {
                Text(
                    text = "Theme Mode",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ArcluneTheme.colors.textPrimary,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(ArcluneTheme.spacing.small))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(ArcluneTheme.spacing.small)
                ) {
                    ThemeOptionChip(
                        label = "System Default",
                        isSelected = uiState.themeMode == "SYSTEM",
                        onClick = { viewModel.setThemeMode("SYSTEM") },
                        modifier = Modifier.weight(1f)
                    )
                    ThemeOptionChip(
                        label = "Dark",
                        isSelected = uiState.themeMode == "DARK",
                        onClick = { viewModel.setThemeMode("DARK") },
                        modifier = Modifier.weight(1f)
                    )
                    ThemeOptionChip(
                        label = "Light",
                        isSelected = uiState.themeMode == "LIGHT",
                        onClick = { viewModel.setThemeMode("LIGHT") },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // ── 2. Visualizer Card ──────────────────────────────────────────────
            SettingsSectionCard(
                title = "Visualizer",
                icon = Icons.Outlined.GraphicEq
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Enable Audio Visualizer",
                            style = MaterialTheme.typography.bodyMedium,
                            color = ArcluneTheme.colors.textPrimary,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = if (uiState.isVisualizerEnabled) "Real-time FFT audio spectrum active" else "Audio capture & rendering halted to save battery",
                            style = MaterialTheme.typography.bodySmall,
                            color = ArcluneTheme.colors.textMuted
                        )
                    }
                    Switch(
                        checked = uiState.isVisualizerEnabled,
                        onCheckedChange = { viewModel.setVisualizerEnabled(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = ArcluneTheme.colors.primaryBg,
                            checkedTrackColor = ArcluneTheme.colors.accent,
                            uncheckedThumbColor = ArcluneTheme.colors.textMuted,
                            uncheckedTrackColor = ArcluneTheme.colors.secondaryBg
                        )
                    )
                }

                if (uiState.isVisualizerEnabled) {
                    Spacer(modifier = Modifier.height(ArcluneTheme.spacing.medium))
                    Text(
                        text = "Visualizer Mode",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ArcluneTheme.colors.textPrimary,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(ArcluneTheme.spacing.small))
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(ArcluneTheme.spacing.extraSmall)
                    ) {
                        VisualizerMode.values().forEach { mode ->
                            ModeOptionRow(
                                mode = mode,
                                isSelected = mode == uiState.visualizerMode,
                                onClick = { viewModel.setVisualizerMode(mode) }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(ArcluneTheme.spacing.medium))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Sensitivity",
                            style = MaterialTheme.typography.bodyMedium,
                            color = ArcluneTheme.colors.textPrimary
                        )
                        Text(
                            text = String.format(Locale.US, "%.1fx", uiState.visualizerSensitivity),
                            style = MaterialTheme.typography.bodySmall,
                            color = ArcluneTheme.colors.accent,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Slider(
                        value = uiState.visualizerSensitivity,
                        onValueChange = { viewModel.setVisualizerSensitivity(it) },
                        valueRange = 0.2f..2.0f,
                        colors = SliderDefaults.colors(
                            thumbColor = ArcluneTheme.colors.accent,
                            activeTrackColor = ArcluneTheme.colors.accent,
                            inactiveTrackColor = ArcluneTheme.colors.secondaryBg
                        )
                    )
                }
            }

            // ── 3. Playback Engine Card ─────────────────────────────────────────
            SettingsSectionCard(
                title = "Playback Engine",
                icon = Icons.Outlined.MusicNote
            ) {
                EngineDetailRow(label = "Engine", value = "AndroidX Media3 / ExoPlayer")
                EngineDetailRow(label = "Tee Processor", value = "Zero-allocation PCM Sink")
                EngineDetailRow(label = "Gapless Playback", value = "Supported (Native Buffer Pre-caching)")
                EngineDetailRow(label = "Audio Processing", value = "Hardware Bit-perfect Offline")
            }

            // ── 4. Downloads & Storage Card ─────────────────────────────────────
            SettingsSectionCard(
                title = "Downloads & Offline Storage",
                icon = Icons.Outlined.CloudDownload
            ) {
                Text(
                    text = "Storage Directory",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ArcluneTheme.colors.textPrimary,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = uiState.downloadPath,
                    style = MaterialTheme.typography.bodySmall,
                    color = ArcluneTheme.colors.textMuted
                )
                Spacer(modifier = Modifier.height(ArcluneTheme.spacing.small))
                Text(
                    text = "Downloads are managed by Media3 DownloadManager and indexed seamlessly with your device library.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ArcluneTheme.colors.textSecondary
                )
            }

            // ── 5. Active Providers Card ────────────────────────────────────────
            SettingsSectionCard(
                title = "Active Music Providers",
                icon = Icons.Outlined.Radio
            ) {
                Text(
                    text = "Search & stream directly from open, native, and community catalogs:",
                    style = MaterialTheme.typography.bodySmall,
                    color = ArcluneTheme.colors.textSecondary
                )
                Spacer(modifier = Modifier.height(ArcluneTheme.spacing.small))

                val providers = listOf(
                    "JioSaavn Native" to "Decrypted 320kbps CDN streaming & downloads",
                    "Jamendo" to "Full-length Creative Commons catalog",
                    "iTunes" to "30-second official audio previews",
                    "Internet Archive" to "Historical and public domain live audio",
                    "Musopen" to "Classical music and public domain recordings",
                    "ccMixter" to "Community remixes and vocal samples",
                    "Openverse" to "Creative Commons open music index"
                )

                providers.forEach { (name, desc) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Check,
                            contentDescription = null,
                            tint = ArcluneTheme.colors.accent,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.size(8.dp))
                        Column {
                            Text(
                                text = name,
                                style = MaterialTheme.typography.bodyMedium,
                                color = ArcluneTheme.colors.textPrimary,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = desc,
                                style = MaterialTheme.typography.labelSmall,
                                color = ArcluneTheme.colors.textMuted
                            )
                        }
                    }
                }
            }

            // ── 6. About Card ───────────────────────────────────────────────────
            SettingsSectionCard(
                title = "About",
                icon = Icons.Outlined.Info
            ) {
                EngineDetailRow(label = "Application", value = "ARCLUNE")
                EngineDetailRow(label = "Version", value = uiState.appVersion)
                EngineDetailRow(label = "Build", value = uiState.buildNumber)
                EngineDetailRow(label = "Developer", value = "0.omni_man.0")
                EngineDetailRow(label = "Designer", value = "Saaaaad")
                EngineDetailRow(label = "License", value = "Open Source / Community")

                Spacer(modifier = Modifier.height(ArcluneTheme.spacing.small))
                TextButton(
                    onClick = onNavigateToAbout,
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text(
                        text = "View Credits & Licenses",
                        color = ArcluneTheme.colors.accent
                    )
                }
            }

            Spacer(modifier = Modifier.height(ArcluneTheme.spacing.large))
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(ArcluneTheme.cornerRadius.medium),
        colors = CardDefaults.cardColors(
            containerColor = ArcluneTheme.colors.secondaryBg.copy(alpha = 0.7f)
        ),
        border = BorderStroke(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.6f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(ArcluneTheme.spacing.large)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(bottom = ArcluneTheme.spacing.medium)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = ArcluneTheme.colors.accent,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.size(ArcluneTheme.spacing.small))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = ArcluneTheme.colors.textPrimary,
                    fontWeight = FontWeight.SemiBold
                )
            }
            content()
        }
    }
}

@Composable
private fun ThemeOptionChip(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor = if (isSelected) ArcluneTheme.colors.accent.copy(alpha = 0.2f) else ArcluneTheme.colors.primaryBg
    val borderColor = if (isSelected) ArcluneTheme.colors.accent else ArcluneTheme.colors.border

    Card(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(ArcluneTheme.cornerRadius.pill),
        colors = CardDefaults.cardColors(containerColor = bgColor),
        border = BorderStroke(1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp, horizontal = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isSelected) {
                Icon(
                    imageVector = Icons.Outlined.Check,
                    contentDescription = null,
                    tint = ArcluneTheme.colors.accent,
                    modifier = Modifier
                        .size(16.dp)
                        .padding(end = 4.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (isSelected) ArcluneTheme.colors.accent else ArcluneTheme.colors.textPrimary,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
            )
        }
    }
}

@Composable
private fun ModeOptionRow(
    mode: VisualizerMode,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = mode.displayName,
            style = MaterialTheme.typography.bodyMedium,
            color = if (isSelected) ArcluneTheme.colors.accent else ArcluneTheme.colors.textPrimary,
            fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal
        )
        if (isSelected) {
            Icon(
                imageVector = Icons.Outlined.Check,
                contentDescription = "Selected",
                tint = ArcluneTheme.colors.accent,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun EngineDetailRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = ArcluneTheme.colors.textMuted
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = ArcluneTheme.colors.textPrimary,
            fontWeight = FontWeight.Medium
        )
    }
}

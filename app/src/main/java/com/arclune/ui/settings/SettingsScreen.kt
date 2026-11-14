package com.arclune.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arclune.domain.visualizer.VisualizerMode
import com.arclune.ui.components.CrimsonGroupCard
import com.arclune.ui.components.CrimsonIconButton
import com.arclune.ui.components.CrimsonSeekBar
import com.arclune.ui.components.CrimsonSettingRow
import com.arclune.ui.components.CrimsonToggle
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.arclune.ui.components.AeroCard
import com.arclune.ui.components.AeroIconButton
import com.arclune.ui.components.AeroSeekBar
import com.arclune.ui.theme.AeroAqua
import com.arclune.ui.theme.AeroDeepSky
import com.arclune.ui.theme.AeroWater
import com.arclune.ui.theme.isAero
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.theme.ArcluneThemeVariant
import java.util.Locale

/**
 * Crimson Settings screen (design-sheet phone 6).
 *
 * Dense grouped sections: Theme / Playback / Visualizer / Lyrics /
 * Download / About. Toggle controls use the crimson switch;
 * the theme selector exposes the three Arclune variants with a checkmark.
 * All rows reuse the existing ViewModel persistence (theme, visualizer,
 * downloads); the Lyrics group is informational (no fabricated settings).
 */
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onNavigateBack: () -> Unit = {},
    onNavigateToAbout: () -> Unit = {},
    onNavigateToDownloads: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val scrollState = rememberScrollState()

    Scaffold(
        modifier = modifier.fillMaxSize(),
        // Transparent: shared atmospheric background (NavGraph root) shows through.
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        topBar = {
            val isAero = ArcluneTheme.isAero()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .height(52.dp)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isAero) {
                    AeroIconButton(
                        onClick = onNavigateBack,
                        icon = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Back",
                        size = 38.dp,
                        iconSize = 20.dp
                    )
                } else {
                    CrimsonIconButton(
                        onClick = onNavigateBack,
                        icon = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Back",
                        size = 36.dp,
                        iconSize = 18.dp
                    )
                }
                Text(
                    text = "SETTINGS",
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontSize = 15.sp,
                        letterSpacing = 1.2.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = ArcluneTheme.colors.textPrimary,
                    modifier = Modifier.weight(1f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    maxLines = 1
                )
                Spacer(modifier = Modifier.size(38.dp))
            }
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
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // ── User Profile (Frutiger Aero Hero Card) ───────────────────
            if (ArcluneTheme.isAero()) {
                val isDark = ArcluneTheme.config.darkTheme
                AeroCard(
                    modifier = Modifier.fillMaxWidth(),
                    elevation = 3.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .shadow(4.dp, CircleShape, spotColor = AeroAqua)
                                .clip(CircleShape)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(
                                            AeroAqua,
                                            AeroDeepSky,
                                            AeroWater
                                        )
                                    )
                                )
                                .border(2.dp, Color.White.copy(alpha = 0.8f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "S",
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.ExtraBold
                                ),
                                color = Color.White
                            )
                        }

                        Spacer(modifier = Modifier.width(14.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Saad",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = ArcluneTheme.colors.textPrimary
                            )
                            Text(
                                text = "@saad • Lossless Audio Enthusiast",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Normal
                                ),
                                color = if (isDark) AeroAqua else AeroDeepSky
                            )
                        }
                    }
                }
            }
            // ── Appearance ───────────────────────────────────────────────
            CrimsonGroupCard(title = "Appearance") {
                CrimsonSettingRow(
                    label = "Theme",
                    description = "Premium Crimson (Dark-first)",
                    trailing = {
                        Icon(
                            imageVector = Icons.Outlined.Check,
                            contentDescription = "Active theme",
                            tint = ArcluneTheme.colors.accent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                )
            }

            // ── Playback ─────────────────────────────────────────────────
            CrimsonGroupCard(title = "Playback") {
                CrimsonSettingRow(label = "Engine", description = "AndroidX Media3 / ExoPlayer")
                CrimsonSettingRow(label = "Gapless playback", description = "Native buffer pre-caching")
                CrimsonSettingRow(label = "Audio pipeline", description = "Zero-allocation PCM sink")
            }

            // ── Visualizer ───────────────────────────────────────────────
            CrimsonGroupCard(title = "Visualizer") {
                CrimsonSettingRow(
                    label = "Enable visualizer",
                    description = if (uiState.isVisualizerEnabled) "Real-time FFT spectrum" else "Halted to save battery",
                    trailing = {
                        CrimsonToggle(
                            checked = uiState.isVisualizerEnabled,
                            onCheckedChange = { viewModel.setVisualizerEnabled(it) },
                            contentDescriptionText = "Enable visualizer"
                        )
                    }
                )
                if (uiState.isVisualizerEnabled) {
                    VisualizerMode.values().forEach { mode ->
                        CrimsonSettingRow(
                            label = mode.displayName,
                            onClick = { viewModel.setVisualizerMode(mode) },
                            trailing = {
                                if (mode == uiState.visualizerMode) {
                                    Icon(
                                        imageVector = Icons.Outlined.Check,
                                        contentDescription = "Selected",
                                        tint = ArcluneTheme.colors.accent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        )
                    }
                    SensitivityRow(
                        value = uiState.visualizerSensitivity,
                        onCommit = { viewModel.setVisualizerSensitivity(it) }
                    )
                }
            }

            // ── Lyrics (informational; no fabricated settings) ──────────
            CrimsonGroupCard(title = "Lyrics") {
                CrimsonSettingRow(
                    label = "Synced lyrics",
                    description = "Line and word synchronization where available"
                )
                CrimsonSettingRow(
                    label = "Sources",
                    description = "Embedded tags and downloaded lyric files"
                )
            }

            // ── Download ─────────────────────────────────────────────────
            CrimsonGroupCard(title = "Download") {
                CrimsonSettingRow(
                    label = "Storage",
                    description = uiState.downloadPath
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onNavigateToDownloads)
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Open Downloads",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        color = ArcluneTheme.colors.accent,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = Icons.Outlined.ChevronRight,
                        contentDescription = null,
                        tint = ArcluneTheme.colors.accent,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // ── About ────────────────────────────────────────────────────
            // Provider information lives under About (Providers + legal),
            // not as a standalone section here.
            CrimsonGroupCard(title = "About") {
                CrimsonSettingRow(label = "Application", description = "ARCLUNE")
                CrimsonSettingRow(label = "Version", description = "${uiState.appVersion} (${uiState.buildNumber})")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onNavigateToAbout)
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "View Credits & Licenses",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        color = ArcluneTheme.colors.accent,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = Icons.Outlined.ChevronRight,
                        contentDescription = null,
                        tint = ArcluneTheme.colors.accent,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun ThemeVariantRow(
    variant: ArcluneThemeVariant,
    selected: Boolean,
    onClick: () -> Unit
) {
    val description = when (variant) {
        ArcluneThemeVariant.AERO -> "Frutiger Aero (Nature × Technology)"
        ArcluneThemeVariant.CRIMSON -> "Deep wine dark"
        ArcluneThemeVariant.MIDNIGHT -> "Indigo night"
        ArcluneThemeVariant.SKETCH -> "Hand-drawn paper"
    }
    val dotColor = when (variant) {
        ArcluneThemeVariant.AERO -> com.arclune.ui.theme.AeroAqua
        ArcluneThemeVariant.CRIMSON -> ArcluneTheme.colors.accent
        ArcluneThemeVariant.MIDNIGHT -> ArcluneTheme.colors.tealAccent
        ArcluneThemeVariant.SKETCH -> ArcluneTheme.colors.accentWarm
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Column(modifier = Modifier
            .weight(1f)
            .padding(horizontal = 10.dp)) {
            Text(
                text = variant.displayName,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 13.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = if (selected) ArcluneTheme.colors.accent else ArcluneTheme.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                color = ArcluneTheme.colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (selected) {
            Icon(
                imageVector = Icons.Outlined.Check,
                contentDescription = "Selected",
                tint = ArcluneTheme.colors.accent,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/**
 * Visualizer sensitivity row driven by the thin crimson seek bar.
 * Commits to persistence on release (not on every drag tick).
 */
@Composable
private fun SensitivityRow(
    value: Float,
    onCommit: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    val restFraction = ((value - 0.2f) / 1.8f).coerceIn(0f, 1f)
    val displayFraction = if (dragging) dragFraction else restFraction
    val displayValue = 0.2f + displayFraction * 1.8f

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Sensitivity",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                color = ArcluneTheme.colors.textPrimary
            )
            Text(
                text = String.format(Locale.US, "%.1fx", displayValue),
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                color = ArcluneTheme.colors.accent,
                fontWeight = FontWeight.SemiBold
            )
        }
        if (ArcluneTheme.isAero()) {
            AeroSeekBar(
                fraction = displayFraction,
                onSeekStart = {
                    dragging = true
                },
                onSeek = { dragFraction = it },
                onSeekEnd = {
                    dragging = false
                    onCommit((0.2f + it * 1.8f).coerceIn(0.2f, 2.0f))
                },
                contentDescriptionText = "Visualizer sensitivity"
            )
        } else {
            CrimsonSeekBar(
                fraction = displayFraction,
                onSeekStart = {
                    dragging = true
                },
                onSeek = { dragFraction = it },
                onSeekEnd = {
                    dragging = false
                    onCommit((0.2f + it * 1.8f).coerceIn(0.2f, 2.0f))
                },
                contentDescriptionText = "Visualizer sensitivity"
            )
        }
    }
}

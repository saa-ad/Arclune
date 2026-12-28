package com.arclune.ui.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arclune.domain.visualizer.VisualizerMode
import com.arclune.ui.components.AeroCard
import com.arclune.ui.components.ArcluneIconButton
import com.arclune.ui.components.ArcluneSeekBar
import com.arclune.ui.components.CrimsonGroupCard
import com.arclune.ui.components.CrimsonSettingRow
import com.arclune.ui.components.CrimsonToggle
import com.arclune.ui.components.TopEdgeFadeScrim
import com.arclune.ui.theme.AeroAqua
import com.arclune.ui.theme.AeroDeepSky
import com.arclune.ui.theme.AeroWater
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.theme.ArcluneThemeVariant
import com.arclune.ui.theme.isAero
import java.util.Locale

/**
 * Determines whether Settings sections render as paired side-by-side panels
 * or a single mobile-first vertical stack.
 */
internal fun shouldUsePairedSettingsLayout(screenWidthDp: Int, isLandscape: Boolean): Boolean =
    screenWidthDp >= 600 || (isLandscape && screenWidthDp >= 560)

/**
 * ARCLUNE Settings screen.
 *
 * Adaptive layout:
 * - Standard / narrow portrait phones (< 600dp): clean single-column stacked groups
 *   with generous touch targets so controls and descriptions stay legible.
 * - Wider screens / tablets / landscape (>= 600dp, or landscape >= 560dp): related
 *   groups arranged side by side in balanced paired cards (`Appearance | Playback`,
 *   `Visualizer | Lyrics + Download`, `About`).
 *
 * All controls reuse existing [SettingsViewModel] persistence and state.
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
    val adaptiveLayout = ArcluneTheme.adaptiveLayout
    val configuration = LocalConfiguration.current
    val usePairedLayout = shouldUsePairedSettingsLayout(
        screenWidthDp = configuration.screenWidthDp,
        isLandscape = adaptiveLayout.isLandscape
    )
    val isReducedMotion = ArcluneTheme.isReducedMotion
    val isScrolled by remember(scrollState) {
        derivedStateOf { scrollState.value > 20 }
    }
    val topScrimAlpha by animateFloatAsState(
        targetValue = if (isScrolled) 0.90f else 0f,
        animationSpec = if (isReducedMotion) tween(0) else tween(180),
        label = "settingsTopScrimAlpha"
    )

    Box(modifier = modifier.fillMaxSize()) {
        // Subtle atmospheric top gradient matching Home / Search / Activity
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp)
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to ArcluneTheme.colors.deep.copy(alpha = 0.34f),
                            0.55f to ArcluneTheme.colors.atmosphere.copy(alpha = 0.14f),
                            1.0f to Color.Transparent
                        )
                    )
                )
        )

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                val isAero = ArcluneTheme.isAero()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .height(56.dp)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ArcluneIconButton(
                        onClick = onNavigateBack,
                        icon = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Back",
                        customButtonSize = if (isAero) 44.dp else 44.dp,
                        customIconSize = if (isAero) 20.dp else 18.dp
                    )
                    Text(
                        text = "SETTINGS",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontSize = 15.sp,
                            letterSpacing = 1.4.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = ArcluneTheme.colors.textPrimary,
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        maxLines = 1
                    )
                    Spacer(modifier = Modifier.size(44.dp))
                }
            }
        ) { innerPadding ->
            val maxContentWidth = when {
                usePairedLayout && configuration.screenWidthDp >= 960 -> 920.dp
                usePairedLayout -> 840.dp
                adaptiveLayout.contentMaxWidth != Dp.Unspecified -> adaptiveLayout.contentMaxWidth
                else -> Dp.Unspecified
            }
            val contentModifier = if (maxContentWidth != Dp.Unspecified) {
                Modifier.widthIn(max = maxContentWidth)
            } else {
                Modifier
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.TopCenter
            ) {
                Column(
                    modifier = contentModifier
                        .fillMaxWidth()
                        .verticalScroll(scrollState)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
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
                                                listOf(AeroAqua, AeroDeepSky, AeroWater)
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
                                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                                        color = if (isDark) AeroAqua else AeroDeepSky
                                    )
                                }
                            }
                        }
                    }

                    if (usePairedLayout) {
                        // Wide / tablet / landscape: related settings organized side by side
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            AppearanceSectionCard(modifier = Modifier.weight(1f))
                            PlaybackSectionCard(modifier = Modifier.weight(1f))
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            VisualizerSectionCard(
                                uiState = uiState,
                                onToggleEnabled = viewModel::setVisualizerEnabled,
                                onSelectMode = viewModel::setVisualizerMode,
                                onCommitSensitivity = viewModel::setVisualizerSensitivity,
                                modifier = Modifier.weight(1f)
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                LyricsSectionCard()
                                DownloadSectionCard(
                                    downloadPath = uiState.downloadPath,
                                    onNavigateToDownloads = onNavigateToDownloads
                                )
                            }
                        }

                        AboutSectionCard(
                            appVersion = uiState.appVersion,
                            buildNumber = uiState.buildNumber,
                            onNavigateToAbout = onNavigateToAbout,
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        // Standard portrait phones: clean single-column layout with full readability
                        AppearanceSectionCard()
                        PlaybackSectionCard()
                        VisualizerSectionCard(
                            uiState = uiState,
                            onToggleEnabled = viewModel::setVisualizerEnabled,
                            onSelectMode = viewModel::setVisualizerMode,
                            onCommitSensitivity = viewModel::setVisualizerSensitivity
                        )
                        LyricsSectionCard()
                        DownloadSectionCard(
                            downloadPath = uiState.downloadPath,
                            onNavigateToDownloads = onNavigateToDownloads
                        )
                        AboutSectionCard(
                            appVersion = uiState.appVersion,
                            buildNumber = uiState.buildNumber,
                            onNavigateToAbout = onNavigateToAbout
                        )
                    }

                    Spacer(modifier = Modifier.height(24.dp))
                }

                if (topScrimAlpha > 0.01f) {
                    TopEdgeFadeScrim(
                        modifier = Modifier.align(Alignment.TopCenter),
                        height = 18.dp,
                        topAlpha = topScrimAlpha
                    )
                }
            }
        }
    }
}

@Composable
private fun AppearanceSectionCard(modifier: Modifier = Modifier) {
    CrimsonGroupCard(title = "Appearance", modifier = modifier) {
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
}

@Composable
private fun PlaybackSectionCard(modifier: Modifier = Modifier) {
    CrimsonGroupCard(title = "Playback", modifier = modifier) {
        CrimsonSettingRow(label = "Engine", description = "AndroidX Media3 / ExoPlayer")
        CrimsonSettingRow(label = "Gapless playback", description = "Native buffer pre-caching")
        CrimsonSettingRow(label = "Audio pipeline", description = "Zero-allocation PCM sink")
    }
}

@Composable
private fun VisualizerSectionCard(
    uiState: SettingsUiState,
    onToggleEnabled: (Boolean) -> Unit,
    onSelectMode: (VisualizerMode) -> Unit,
    onCommitSensitivity: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    CrimsonGroupCard(title = "Visualizer", modifier = modifier) {
        CrimsonSettingRow(
            label = "Enable visualizer",
            description = if (uiState.isVisualizerEnabled) "Real-time FFT spectrum" else "Halted to save battery",
            trailing = {
                CrimsonToggle(
                    checked = uiState.isVisualizerEnabled,
                    onCheckedChange = onToggleEnabled,
                    contentDescriptionText = "Enable visualizer"
                )
            }
        )
        if (uiState.isVisualizerEnabled) {
            VisualizerMode.entries.forEach { mode ->
                CrimsonSettingRow(
                    label = mode.displayName,
                    onClick = { onSelectMode(mode) },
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
                onCommit = onCommitSensitivity
            )
        }
    }
}

@Composable
private fun LyricsSectionCard(modifier: Modifier = Modifier) {
    CrimsonGroupCard(title = "Lyrics", modifier = modifier) {
        CrimsonSettingRow(
            label = "Synced lyrics",
            description = "Line and word synchronization where available"
        )
        CrimsonSettingRow(
            label = "Sources",
            description = "Embedded tags and downloaded lyric files"
        )
    }
}

@Composable
private fun DownloadSectionCard(
    downloadPath: String,
    onNavigateToDownloads: () -> Unit,
    modifier: Modifier = Modifier
) {
    CrimsonGroupCard(title = "Download", modifier = modifier) {
        CrimsonSettingRow(
            label = "Storage",
            description = downloadPath
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .clickable(role = Role.Button, onClick = onNavigateToDownloads)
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
}

@Composable
private fun AboutSectionCard(
    appVersion: String,
    buildNumber: String,
    onNavigateToAbout: () -> Unit,
    modifier: Modifier = Modifier
) {
    CrimsonGroupCard(title = "About", modifier = modifier) {
        CrimsonSettingRow(label = "Application", description = "ARCLUNE")
        CrimsonSettingRow(label = "Version", description = "$appVersion ($buildNumber)")
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .clickable(role = Role.Button, onClick = onNavigateToAbout)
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
        ArcluneThemeVariant.AERO -> AeroAqua
        ArcluneThemeVariant.CRIMSON -> ArcluneTheme.colors.accent
        ArcluneThemeVariant.MIDNIGHT -> ArcluneTheme.colors.tealAccent
        ArcluneThemeVariant.SKETCH -> ArcluneTheme.colors.accentWarm
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 10.dp)
        ) {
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
        ArcluneSeekBar(
            fraction = displayFraction,
            onSeekStart = { dragging = true },
            onSeek = { dragFraction = it },
            onSeekEnd = {
                dragging = false
                onCommit((0.2f + it * 1.8f).coerceIn(0.2f, 2.0f))
            },
            contentDescriptionText = "Visualizer sensitivity"
        )
    }
}

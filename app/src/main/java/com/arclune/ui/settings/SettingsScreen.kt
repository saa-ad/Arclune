package com.arclune.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.outlined.Animation
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arclune.domain.visualizer.VisualizerMode
import com.arclune.ui.branding.ArcluneBrandVariant
import com.arclune.ui.branding.ArcluneSymbol
import com.arclune.ui.components.ArcluneChip
import com.arclune.ui.components.ArcluneIconButton
import com.arclune.ui.components.ArcluneSeekBar
import com.arclune.ui.components.CrimsonToggle
import com.arclune.ui.components.TopEdgeFadeScrim
import com.arclune.ui.theme.ArcluneTheme
import java.util.Locale

/**
 * Determines whether Settings sections render as paired side-by-side panels
 * or a single mobile-first vertical stack.
 */
internal fun shouldUsePairedSettingsLayout(screenWidthDp: Int, isLandscape: Boolean): Boolean =
    screenWidthDp >= 600 || (isLandscape && screenWidthDp >= 560)

/**
 * Redesigned ARCLUNE Settings hub.
 *
 * Built strictly around real, working application capabilities (no fake toggles):
 * - Brand summary hero with live library/playlist/bookmark/download counts
 * - Prominent persistent "Learn ARCLUNE" feature guide entry
 * - Appearance & Motion (Crimson dark-first theme + real Reduced Motion toggle)
 * - Playback & Queue (real Auto-Queue Similar toggle + visualizer toggle/mode/sensitivity)
 * - Library & Playlists (Import Playlist, Manage Playlists, Bookmarks)
 * - Downloads & Storage (real download path, real storage & stream cache sizes, Clear Cache)
 * - Privacy & Local Data (Clear Search History & Clear Listening History with confirmation)
 * - Sources & Diagnostics (discreet transparency & troubleshooting subpage)
 * - About & Credits (BuildConfig-sourced version & legal attribution)
 */
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onNavigateBack: () -> Unit = {},
    onNavigateToAbout: () -> Unit = {},
    onNavigateToDownloads: () -> Unit = {},
    onNavigateToHelpCenter: () -> Unit = {},
    onNavigateToImportPlaylist: () -> Unit = {},
    onNavigateToPlaylists: () -> Unit = {},
    onNavigateToBookmarks: () -> Unit = {},
    onNavigateToSources: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val scrollState = rememberScrollState()
    val snackbarHostState = remember { SnackbarHostState() }
    var feedbackKind by remember { mutableStateOf(com.arclune.ui.components.ArcluneFeedbackKind.INFO) }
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

    var showClearCacheConfirm by remember { mutableStateOf(false) }
    var showClearSearchConfirm by remember { mutableStateOf(false) }
    var showClearHistoryConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.refreshStorageMetrics()
    }

    LaunchedEffect(uiState.statusMessage) {
        val msg = uiState.statusMessage ?: return@LaunchedEffect
        feedbackKind = if (msg.startsWith("Couldn't", ignoreCase = true)) {
            com.arclune.ui.components.ArcluneFeedbackKind.ERROR
        } else {
            com.arclune.ui.components.ArcluneFeedbackKind.SUCCESS
        }
        snackbarHostState.showSnackbar(msg)
        viewModel.clearStatusMessage()
    }

    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(260.dp)
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to ArcluneTheme.colors.deep.copy(alpha = 0.42f),
                            0.55f to ArcluneTheme.colors.atmosphere.copy(alpha = 0.16f),
                            1.0f to Color.Transparent
                        )
                    )
                )
        )

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            snackbarHost = {
                com.arclune.ui.components.ArcluneSnackbarHost(
                    hostState = snackbarHostState,
                    kind = feedbackKind
                )
            },
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ArcluneTheme.colors.secondaryBg.copy(alpha = topScrimAlpha))
                ) {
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
                            customButtonSize = 44.dp,
                            customIconSize = 20.dp
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "SETTINGS",
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontSize = 15.sp,
                                letterSpacing = 1.6.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = ArcluneTheme.colors.textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        ) { innerPadding ->
            val maxContentWidth = when {
                usePairedLayout && configuration.screenWidthDp >= 960 -> 960.dp
                usePairedLayout -> 860.dp
                adaptiveLayout.contentMaxWidth != Dp.Unspecified -> adaptiveLayout.contentMaxWidth
                else -> Dp.Unspecified
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.TopCenter
            ) {
                Column(
                    modifier = Modifier
                        .let { if (maxContentWidth != Dp.Unspecified) it.widthIn(max = maxContentWidth) else it }
                        .fillMaxWidth()
                        .verticalScroll(scrollState)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    SettingsHeroHeader(uiState = uiState)

                    LearnArcluneSpotlightRow(onClick = onNavigateToHelpCenter)

                    if (usePairedLayout) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                AppearanceSection(
                                    reducedMotionEnabled = uiState.reducedMotionEnabled,
                                    onToggleReducedMotion = viewModel::setReducedMotionEnabled
                                )
                                LibrarySection(
                                    playlistCount = uiState.playlistCount,
                                    bookmarkCount = uiState.bookmarkCount,
                                    onImportPlaylist = onNavigateToImportPlaylist,
                                    onManagePlaylists = onNavigateToPlaylists,
                                    onOpenBookmarks = onNavigateToBookmarks
                                )
                                PrivacyDataSection(
                                    onRequestClearSearch = { showClearSearchConfirm = true },
                                    onRequestClearHistory = { showClearHistoryConfirm = true }
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                PlaybackAndVisualizerSection(
                                    uiState = uiState,
                                    onToggleAutoQueue = viewModel::setAutoQueueSimilarEnabled,
                                    onToggleVisualizer = viewModel::setVisualizerEnabled,
                                    onSelectMode = viewModel::setVisualizerMode,
                                    onCommitSensitivity = viewModel::setVisualizerSensitivity
                                )
                                StorageSection(
                                    uiState = uiState,
                                    onOpenDownloads = onNavigateToDownloads,
                                    onRequestClearCache = { showClearCacheConfirm = true }
                                )
                                SourcesAndAboutSection(
                                    appVersion = uiState.appVersion,
                                    buildNumber = uiState.buildNumber,
                                    onOpenSources = onNavigateToSources,
                                    onOpenAbout = onNavigateToAbout
                                )
                            }
                        }
                    } else {
                        AppearanceSection(
                            reducedMotionEnabled = uiState.reducedMotionEnabled,
                            onToggleReducedMotion = viewModel::setReducedMotionEnabled
                        )
                        PlaybackAndVisualizerSection(
                            uiState = uiState,
                            onToggleAutoQueue = viewModel::setAutoQueueSimilarEnabled,
                            onToggleVisualizer = viewModel::setVisualizerEnabled,
                            onSelectMode = viewModel::setVisualizerMode,
                            onCommitSensitivity = viewModel::setVisualizerSensitivity
                        )
                        LibrarySection(
                            playlistCount = uiState.playlistCount,
                            bookmarkCount = uiState.bookmarkCount,
                            onImportPlaylist = onNavigateToImportPlaylist,
                            onManagePlaylists = onNavigateToPlaylists,
                            onOpenBookmarks = onNavigateToBookmarks
                        )
                        StorageSection(
                            uiState = uiState,
                            onOpenDownloads = onNavigateToDownloads,
                            onRequestClearCache = { showClearCacheConfirm = true }
                        )
                        PrivacyDataSection(
                            onRequestClearSearch = { showClearSearchConfirm = true },
                            onRequestClearHistory = { showClearHistoryConfirm = true }
                        )
                        SourcesAndAboutSection(
                            appVersion = uiState.appVersion,
                            buildNumber = uiState.buildNumber,
                            onOpenSources = onNavigateToSources,
                            onOpenAbout = onNavigateToAbout
                        )
                    }

                    Spacer(modifier = Modifier.height(28.dp))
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

    if (showClearCacheConfirm) {
        ConfirmDestructiveDialog(
            title = "Clear playback cache?",
            body = "Removes temporary buffered stream files (${SettingsViewModel.formatStorageBytes(uiState.streamCacheBytes)}). Your downloads, bookmarks, and playlists stay untouched.",
            confirmLabel = "Clear cache",
            onConfirm = {
                showClearCacheConfirm = false
                viewModel.clearPlaybackStreamCache()
            },
            onDismiss = { showClearCacheConfirm = false }
        )
    }
    if (showClearSearchConfirm) {
        ConfirmDestructiveDialog(
            title = "Clear search history?",
            body = "Removes all saved recent search queries from this device.",
            confirmLabel = "Clear searches",
            onConfirm = {
                showClearSearchConfirm = false
                viewModel.clearSearchHistory()
            },
            onDismiss = { showClearSearchConfirm = false }
        )
    }
    if (showClearHistoryConfirm) {
        ConfirmDestructiveDialog(
            title = "Clear listening history?",
            body = "Clears your local Recently Played history list. Playlists, bookmarks, and downloaded files remain safe.",
            confirmLabel = "Clear history",
            onConfirm = {
                showClearHistoryConfirm = false
                viewModel.clearListeningHistory()
            },
            onDismiss = { showClearHistoryConfirm = false }
        )
    }
}

@Composable
private fun SettingsHeroHeader(uiState: SettingsUiState) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = ArcluneTheme.colors.cardSurface.copy(alpha = 0.80f),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            ArcluneTheme.colors.deep.copy(alpha = 0.35f),
                            Color.Transparent
                        )
                    )
                )
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(ArcluneTheme.colors.accent.copy(alpha = 0.16f))
                    .border(1.dp, ArcluneTheme.colors.accent.copy(alpha = 0.4f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                ArcluneSymbol(size = 30.dp, variant = ArcluneBrandVariant.CRIMSON)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "ARCLUNE",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 2.6.sp
                    ),
                    color = ArcluneTheme.colors.textPrimary
                )
                Text(
                    text = "v${uiState.appVersion} • Offline-first music player",
                    style = MaterialTheme.typography.bodySmall,
                    color = ArcluneTheme.colors.textSecondary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "${uiState.libraryTrackCount} tracks • ${uiState.playlistCount} playlists • ${uiState.bookmarkCount} saved",
                    style = MaterialTheme.typography.labelSmall,
                    color = ArcluneTheme.colors.accent
                )
            }
        }
    }
}

@Composable
private fun LearnArcluneSpotlightRow(onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ArcluneTheme.colors.accent.copy(alpha = 0.14f),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, ArcluneTheme.colors.accent.copy(alpha = 0.42f), RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 60.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.HelpOutline,
                contentDescription = null,
                tint = ArcluneTheme.colors.accent,
                modifier = Modifier.size(24.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Learn ARCLUNE",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = ArcluneTheme.colors.textPrimary
                )
                Text(
                    text = "Feature guide for queue, drag reorder, import & more",
                    style = MaterialTheme.typography.bodySmall,
                    color = ArcluneTheme.colors.textSecondary
                )
            }
            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = ArcluneTheme.colors.accent
            )
        }
    }
}

@Composable
private fun AppearanceSection(
    reducedMotionEnabled: Boolean,
    onToggleReducedMotion: (Boolean) -> Unit
) {
    SettingsSectionBlock(title = "APPEARANCE & MOTION") {
        SettingsInfoRow(
            icon = Icons.Outlined.Palette,
            title = "Theme",
            subtitle = "Premium Crimson (Dark-first)",
            trailing = {
                Icon(
                    imageVector = Icons.Outlined.Check,
                    contentDescription = "Active theme",
                    tint = ArcluneTheme.colors.accent,
                    modifier = Modifier.size(18.dp)
                )
            }
        )
        SettingsDivider()
        SettingsInfoRow(
            icon = Icons.Outlined.Animation,
            title = "Reduced motion",
            subtitle = if (reducedMotionEnabled) "Instant cuts enabled" else "Smooth transitions active",
            trailing = {
                CrimsonToggle(
                    checked = reducedMotionEnabled,
                    onCheckedChange = onToggleReducedMotion,
                    contentDescriptionText = "Reduced motion"
                )
            }
        )
    }
}

@Composable
private fun PlaybackAndVisualizerSection(
    uiState: SettingsUiState,
    onToggleAutoQueue: (Boolean) -> Unit,
    onToggleVisualizer: (Boolean) -> Unit,
    onSelectMode: (VisualizerMode) -> Unit,
    onCommitSensitivity: (Float) -> Unit
) {
    val isReducedMotion = ArcluneTheme.isReducedMotion
    SettingsSectionBlock(title = "PLAYBACK & QUEUE") {
        SettingsInfoRow(
            icon = Icons.Outlined.PlayCircleOutline,
            title = "Auto-queue similar songs",
            subtitle = "Queue matching tracks when playing a single song",
            trailing = {
                CrimsonToggle(
                    checked = uiState.autoQueueSimilarEnabled,
                    onCheckedChange = onToggleAutoQueue,
                    contentDescriptionText = "Auto-queue similar songs"
                )
            }
        )
        SettingsDivider()
        SettingsInfoRow(
            icon = Icons.Outlined.GraphicEq,
            title = "Real-time visualizer",
            subtitle = if (uiState.isVisualizerEnabled) "Active (${uiState.visualizerMode.displayName})" else "Off to conserve battery",
            trailing = {
                CrimsonToggle(
                    checked = uiState.isVisualizerEnabled,
                    onCheckedChange = onToggleVisualizer,
                    contentDescriptionText = "Enable visualizer"
                )
            }
        )
        AnimatedVisibility(
            visible = uiState.isVisualizerEnabled,
            enter = if (isReducedMotion) fadeIn(tween(0)) else fadeIn(tween(150)) + expandVertically(tween(180)),
            exit = if (isReducedMotion) fadeOut(tween(0)) else fadeOut(tween(120)) + shrinkVertically(tween(150))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    VisualizerMode.entries.forEach { mode ->
                        ArcluneChip(
                            text = mode.displayName,
                            selected = mode == uiState.visualizerMode,
                            onClick = { onSelectMode(mode) }
                        )
                    }
                }
                SensitivityRow(
                    value = uiState.visualizerSensitivity,
                    onCommit = onCommitSensitivity
                )
            }
        }
        SettingsDivider()
        SettingsInfoRow(
            icon = Icons.Outlined.Info,
            title = "Audio engine",
            subtitle = "Media3 / ExoPlayer • Gapless buffering & PCM sink"
        )
    }
}

@Composable
private fun LibrarySection(
    playlistCount: Int,
    bookmarkCount: Int,
    onImportPlaylist: () -> Unit,
    onManagePlaylists: () -> Unit,
    onOpenBookmarks: () -> Unit
) {
    SettingsSectionBlock(title = "LIBRARY & PLAYLISTS") {
        SettingsNavRow(
            icon = Icons.AutoMirrored.Outlined.PlaylistAdd,
            title = "Import playlist",
            subtitle = "Public Spotify / Apple Music links or pasted tracklist",
            onClick = onImportPlaylist
        )
        SettingsDivider()
        SettingsNavRow(
            icon = Icons.AutoMirrored.Outlined.QueueMusic,
            title = "Playlists",
            subtitle = "$playlistCount playlists • Hold handle to drag & reorder",
            onClick = onManagePlaylists
        )
        SettingsDivider()
        SettingsNavRow(
            icon = Icons.Outlined.Bookmark,
            title = "Bookmarks",
            subtitle = "$bookmarkCount saved songs, albums, artists & playlists",
            onClick = onOpenBookmarks
        )
    }
}

@Composable
private fun StorageSection(
    uiState: SettingsUiState,
    onOpenDownloads: () -> Unit,
    onRequestClearCache: () -> Unit
) {
    SettingsSectionBlock(title = "DOWNLOADS & STORAGE") {
        SettingsNavRow(
            icon = Icons.Outlined.CloudDownload,
            title = "Downloads manager",
            subtitle = "${uiState.downloadCount} items • ${SettingsViewModel.formatStorageBytes(uiState.downloadedBytes)}",
            onClick = onOpenDownloads
        )
        SettingsDivider()
        SettingsInfoRow(
            icon = Icons.Outlined.Storage,
            title = "Download location",
            subtitle = uiState.downloadPath
        )
        SettingsDivider()
        SettingsNavRow(
            icon = Icons.Outlined.CleaningServices,
            title = "Clear playback stream cache",
            subtitle = "Temporary audio cache: ${SettingsViewModel.formatStorageBytes(uiState.streamCacheBytes)}",
            onClick = onRequestClearCache
        )
    }
}

@Composable
private fun PrivacyDataSection(
    onRequestClearSearch: () -> Unit,
    onRequestClearHistory: () -> Unit
) {
    SettingsSectionBlock(title = "PRIVACY & LOCAL DATA") {
        SettingsNavRow(
            icon = Icons.Outlined.SearchOff,
            title = "Clear search history",
            subtitle = "Remove recent queries stored on this device",
            onClick = onRequestClearSearch
        )
        SettingsDivider()
        SettingsNavRow(
            icon = Icons.Outlined.History,
            title = "Clear listening history",
            subtitle = "Reset Recently Played without removing playlists",
            onClick = onRequestClearHistory
        )
    }
}

@Composable
private fun SourcesAndAboutSection(
    appVersion: String,
    buildNumber: String,
    onOpenSources: () -> Unit,
    onOpenAbout: () -> Unit
) {
    SettingsSectionBlock(title = "SOURCES, DIAGNOSTICS & ABOUT") {
        SettingsNavRow(
            icon = Icons.Outlined.Hub,
            title = "Sources & diagnostics",
            subtitle = "Integrated services, build info & troubleshooting",
            onClick = onOpenSources
        )
        SettingsDivider()
        SettingsNavRow(
            icon = Icons.Outlined.Info,
            title = "About ARCLUNE",
            subtitle = "Version $appVersion (Build $buildNumber) • Credits & licenses",
            onClick = onOpenAbout
        )
    }
}

@Composable
private fun SettingsSectionBlock(
    title: String,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                letterSpacing = 1.5.sp,
                fontWeight = FontWeight.Bold
            ),
            color = ArcluneTheme.colors.accent,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = ArcluneTheme.colors.cardSurface.copy(alpha = 0.72f),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.42f), RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                content()
            }
        }
    }
}

@Composable
private fun SettingsInfoRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = ArcluneTheme.colors.textSecondary,
            modifier = Modifier.size(20.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = ArcluneTheme.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = ArcluneTheme.colors.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        trailing?.invoke()
    }
}

@Composable
private fun SettingsNavRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = ArcluneTheme.colors.accent,
            modifier = Modifier.size(20.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = ArcluneTheme.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = ArcluneTheme.colors.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = Icons.Outlined.ChevronRight,
            contentDescription = null,
            tint = ArcluneTheme.colors.textMuted,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        color = ArcluneTheme.colors.border.copy(alpha = 0.28f),
        thickness = 0.5.dp,
        modifier = Modifier.padding(horizontal = 14.dp)
    )
}

@Composable
private fun ConfirmDestructiveDialog(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    com.arclune.ui.components.CrimsonDialogShell(
        onDismissRequest = onDismiss,
        title = title,
        onDismissLabel = "Cancel",
        onDismiss = onDismiss
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = null,
                    tint = ArcluneTheme.colors.error,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = body,
                    color = ArcluneTheme.colors.textSecondary,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            com.arclune.ui.components.ArcluneButton(
                text = confirmLabel,
                onClick = onConfirm,
                variant = com.arclune.ui.components.ButtonVariant.DESTRUCTIVE,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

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
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = ArcluneTheme.colors.textSecondary
            )
            Text(
                text = String.format(Locale.US, "%.1fx", displayValue),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = ArcluneTheme.colors.accent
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

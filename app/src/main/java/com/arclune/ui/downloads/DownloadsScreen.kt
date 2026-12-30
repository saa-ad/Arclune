package com.arclune.ui.downloads

import android.net.Uri
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Cached
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.PauseCircle
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arclune.domain.model.Download
import com.arclune.domain.model.DownloadStatus
import com.arclune.ui.components.ArcluneArtwork
import com.arclune.ui.components.ArcluneChip
import com.arclune.ui.components.ArcluneIconButton
import com.arclune.ui.components.ArclunePullToRefreshBox
import com.arclune.ui.components.CrimsonIconButton
import com.arclune.ui.components.EmptyState
import com.arclune.ui.components.SongListSkeleton
import com.arclune.ui.components.TopEdgeFadeScrim
import com.arclune.ui.components.arclunePress
import com.arclune.ui.settings.SettingsViewModel
import com.arclune.ui.theme.ArcluneTheme
import java.io.File

/**
 * Downloads & Offline Storage Manager.
 *
 * Uses the unified ARCLUNE Settings/Secondary visual language and strictly
 * separates persistent offline downloads (`filesDir/downloads`) from
 * temporary playback stream cache (`cacheDir/playback_stream_cache`).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsScreen(
    viewModel: DownloadsViewModel,
    onNavigateBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val isReducedMotion = ArcluneTheme.isReducedMotion
    val isScrolled by remember(listState) {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 20
        }
    }
    val topBarScrimAlpha by animateFloatAsState(
        targetValue = if (isScrolled) 0.92f else 0f,
        animationSpec = if (isReducedMotion) tween(0) else tween(160),
        label = "downloadsTopBarScrim"
    )
    val adaptiveLayout = ArcluneTheme.adaptiveLayout
    val maxWidthModifier = if (adaptiveLayout.contentMaxWidth != Dp.Unspecified) {
        Modifier.widthIn(max = adaptiveLayout.contentMaxWidth)
    } else {
        Modifier
    }

    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            ArcluneTheme.colors.deep.copy(alpha = 0.36f),
                            ArcluneTheme.colors.atmosphere.copy(alpha = 0.14f),
                            Color.Transparent
                        )
                    )
                )
        )

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ArcluneTheme.colors.secondaryBg.copy(alpha = topBarScrimAlpha))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .height(56.dp)
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (onNavigateBack != null) {
                            ArcluneIconButton(
                                onClick = onNavigateBack,
                                icon = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = "Back",
                                customButtonSize = 44.dp,
                                customIconSize = 20.dp
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                        } else {
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text(
                            text = "DOWNLOADS",
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontSize = 15.sp,
                                letterSpacing = 1.5.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = ArcluneTheme.colors.textPrimary,
                            maxLines = 1
                        )
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.TopCenter
            ) {
                ArclunePullToRefreshBox(
                    isRefreshing = uiState.isRefreshing,
                    onRefresh = viewModel::refresh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(maxWidthModifier)
                        .fillMaxSize()
                ) {
                    when {
                        uiState.isLoading -> {
                            SongListSkeleton(
                                count = 5,
                                modifier = Modifier.padding(top = 16.dp)
                            )
                        }
                        uiState.errorMessage != null && uiState.downloads.isEmpty() -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.Center
                            ) {
                                EmptyState(
                                    icon = Icons.Outlined.ErrorOutline,
                                    title = "Couldn't load downloads",
                                    description = uiState.errorMessage ?: "Please try again.",
                                    actionLabel = "Retry",
                                    onAction = viewModel::refresh
                                )
                            }
                        }
                        else -> {
                            val visible = uiState.visibleDownloads
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = 10.dp,
                                    bottom = 28.dp
                                ),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                item(key = "storage_summary") {
                                    DownloadsStorageSummaryCard(
                                        downloadedBytes = uiState.totalDownloadedBytes,
                                        downloadedCount = uiState.downloadedCount,
                                        activeCount = uiState.activeCount,
                                        queuedCount = uiState.queuedCount,
                                        failedCount = uiState.failedCount,
                                        streamCacheBytes = uiState.streamCacheBytes
                                    )
                                }

                                if (uiState.downloads.isNotEmpty()) {
                                    item(key = "download_filters") {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .horizontalScroll(rememberScrollState())
                                                .padding(vertical = 2.dp),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            DownloadsFilter.entries.forEach { filter ->
                                                val count = when (filter) {
                                                    DownloadsFilter.ALL -> uiState.downloads.size
                                                    DownloadsFilter.DOWNLOADED -> uiState.downloadedCount
                                                    DownloadsFilter.ACTIVE -> uiState.activeCount
                                                    DownloadsFilter.QUEUED -> uiState.queuedCount
                                                    DownloadsFilter.FAILED -> uiState.failedCount
                                                }
                                                val label = if (filter == DownloadsFilter.ALL || count == 0) {
                                                    filter.label
                                                } else {
                                                    "${filter.label} · $count"
                                                }
                                                ArcluneChip(
                                                    text = label,
                                                    selected = uiState.selectedFilter == filter,
                                                    onClick = { viewModel.selectFilter(filter) }
                                                )
                                            }
                                        }
                                    }
                                }

                                if (visible.isEmpty()) {
                                    item(key = "downloads_empty") {
                                        val isFilteredEmpty = uiState.downloads.isNotEmpty()
                                        EmptyState(
                                            icon = Icons.Outlined.CloudDownload,
                                            title = if (isFilteredEmpty) {
                                                "No ${uiState.selectedFilter.label.lowercase()} downloads"
                                            } else {
                                                "No offline downloads yet"
                                            },
                                            description = if (isFilteredEmpty) {
                                                "Switch filters to see your other downloads."
                                            } else {
                                                "Downloaded tracks are stored permanently on this device and play offline without using the temporary stream cache."
                                            },
                                            modifier = Modifier.padding(top = 18.dp)
                                        )
                                    }
                                } else {
                                    items(items = visible, key = { it.id }) { download ->
                                        DownloadItemCard(
                                            download = download,
                                            isReducedMotion = isReducedMotion,
                                            onPlay = { viewModel.playDownload(download.id) },
                                            onPause = { viewModel.pause(download.id) },
                                            onCancel = { viewModel.cancel(download.id) },
                                            onRetry = { viewModel.retry(download.id) },
                                            onRemove = { viewModel.remove(download.id) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (isScrolled) {
                        TopEdgeFadeScrim(
                            modifier = Modifier.align(Alignment.TopCenter),
                            height = 16.dp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DownloadsStorageSummaryCard(
    downloadedBytes: Long,
    downloadedCount: Int,
    activeCount: Int,
    queuedCount: Int,
    failedCount: Int,
    streamCacheBytes: Long
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ArcluneTheme.colors.cardSurface.copy(alpha = 0.78f),
        border = BorderStroke(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "STORAGE OVERVIEW",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    letterSpacing = 1.5.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = ArcluneTheme.colors.accent
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StorageStatBox(
                    icon = Icons.Outlined.Folder,
                    title = "Offline Downloads",
                    sizeText = SettingsViewModel.formatStorageBytes(downloadedBytes),
                    detail = buildString {
                        append(if (downloadedCount == 1) "1 track offline" else "$downloadedCount tracks offline")
                        if (activeCount > 0) append(" · $activeCount active")
                        if (queuedCount > 0) append(" · $queuedCount queued")
                        if (failedCount > 0) append(" · $failedCount failed")
                    },
                    accent = ArcluneTheme.colors.success,
                    modifier = Modifier.weight(1f)
                )
                StorageStatBox(
                    icon = Icons.Outlined.Cached,
                    title = "Stream Cache",
                    sizeText = SettingsViewModel.formatStorageBytes(streamCacheBytes),
                    detail = "Temporary audio · separate from downloads",
                    accent = ArcluneTheme.colors.accent,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun StorageStatBox(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    sizeText: String,
    detail: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = ArcluneTheme.colors.elevatedSurface.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.35f)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = ArcluneTheme.colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = sizeText,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = ArcluneTheme.colors.textPrimary,
                maxLines = 1
            )
            Text(
                text = detail,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = ArcluneTheme.colors.textMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DownloadItemCard(
    download: Download,
    isReducedMotion: Boolean,
    onPlay: () -> Unit,
    onPause: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ArcluneTheme.colors.cardSurface.copy(alpha = 0.74f),
        border = BorderStroke(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.45f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val context = LocalContext.current
                val artworkUri = remember(
                    download.localArtworkUri,
                    download.provider,
                    download.providerItemId,
                    download.artworkUrl
                ) {
                    download.localArtworkUri?.let { Uri.parse(it) }
                        ?: com.arclune.data.download.DownloadIntegrity.resolveExistingCoverFile(
                            coversDir = File(context.filesDir, "covers"),
                            providerId = download.provider,
                            providerItemId = download.providerItemId
                        )?.let { Uri.fromFile(it) }
                        ?: download.artworkUrl?.let { Uri.parse(it) }
                }

                ArcluneArtwork(
                    artworkUri = artworkUri,
                    contentDescription = "${download.title} artwork",
                    modifier = Modifier.size(48.dp),
                    shape = RoundedCornerShape(8.dp)
                )

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = download.title,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        color = ArcluneTheme.colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = download.artist + if (!download.album.isNullOrBlank()) " • ${download.album}" else "",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                        color = ArcluneTheme.colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = when (download.status) {
                                DownloadStatus.COMPLETED -> Icons.Outlined.CheckCircle
                                DownloadStatus.FAILED -> Icons.Outlined.ErrorOutline
                                DownloadStatus.PAUSED -> Icons.Outlined.PauseCircle
                                else -> Icons.Outlined.CloudDownload
                            },
                            contentDescription = null,
                            tint = when (download.status) {
                                DownloadStatus.COMPLETED -> ArcluneTheme.colors.success
                                DownloadStatus.FAILED -> ArcluneTheme.colors.error
                                else -> ArcluneTheme.colors.accent
                            },
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        val sizePart = when {
                            download.status == DownloadStatus.COMPLETED && download.downloadedBytes > 0L ->
                                " · ${SettingsViewModel.formatStorageBytes(download.downloadedBytes)}"
                            download.status == DownloadStatus.DOWNLOADING && download.totalBytes != null && download.totalBytes > 0L ->
                                " · ${SettingsViewModel.formatStorageBytes(download.downloadedBytes)} / ${SettingsViewModel.formatStorageBytes(download.totalBytes)}"
                            download.status == DownloadStatus.DOWNLOADING && download.downloadedBytes > 0L ->
                                " · ${SettingsViewModel.formatStorageBytes(download.downloadedBytes)}"
                            else -> ""
                        }
                        val baseStatus = when (download.status) {
                            DownloadStatus.QUEUED -> "Queued for download"
                            DownloadStatus.DOWNLOADING -> if (download.progress >= 0) {
                                "Downloading ${download.progress}%$sizePart"
                            } else {
                                "Downloading$sizePart"
                            }
                            DownloadStatus.PAUSED -> "Paused$sizePart"
                            DownloadStatus.COMPLETED -> "Offline ready$sizePart"
                            DownloadStatus.FAILED -> download.errorMessage?.takeIf { it.isNotBlank() }
                                ?: "Download failed"
                            DownloadStatus.CANCELLED -> "Cancelled"
                        }
                        val sourceSuffix = if (download.isFallbackSource) " · alternate source" else ""
                        Text(
                            text = baseStatus + sourceSuffix,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                            color = if (download.status == DownloadStatus.FAILED) {
                                ArcluneTheme.colors.error.copy(alpha = 0.9f)
                            } else {
                                ArcluneTheme.colors.textMuted
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (download.status == DownloadStatus.COMPLETED) {
                    CrimsonIconButton(
                        onClick = onPlay,
                        icon = Icons.Filled.PlayArrow,
                        contentDescription = "Play ${download.title}",
                        tint = ArcluneTheme.colors.accent,
                        size = 44.dp,
                        iconSize = 20.dp
                    )
                }
            }

            if (download.status == DownloadStatus.DOWNLOADING) {
                Spacer(modifier = Modifier.height(10.dp))
                if (download.progress >= 0) {
                    LinearProgressIndicator(
                        progress = { (download.progress / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = ArcluneTheme.colors.accent,
                        trackColor = ArcluneTheme.colors.secondaryBg
                    )
                } else if (isReducedMotion) {
                    LinearProgressIndicator(
                        progress = { 0.35f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = ArcluneTheme.colors.accent,
                        trackColor = ArcluneTheme.colors.secondaryBg
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = ArcluneTheme.colors.accent,
                        trackColor = ArcluneTheme.colors.secondaryBg
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                when (download.status) {
                    DownloadStatus.QUEUED -> {
                        DownloadTextAction(label = "Cancel", onClick = onCancel)
                    }
                    DownloadStatus.DOWNLOADING -> {
                        DownloadTextAction(label = "Pause", accent = true, onClick = onPause)
                        DownloadTextAction(label = "Cancel", onClick = onCancel)
                    }
                    DownloadStatus.FAILED -> {
                        DownloadTextAction(label = "Retry", accent = true, onClick = onRetry)
                        DownloadTextAction(label = "Delete", onClick = onRemove)
                    }
                    DownloadStatus.COMPLETED -> {
                        DownloadTextAction(label = "Delete", onClick = onRemove)
                    }
                    DownloadStatus.CANCELLED -> {
                        DownloadTextAction(label = "Retry", accent = true, onClick = onRetry)
                        DownloadTextAction(label = "Delete", onClick = onRemove)
                    }
                    DownloadStatus.PAUSED -> {
                        DownloadTextAction(label = "Resume", accent = true, onClick = onRetry)
                        DownloadTextAction(label = "Cancel", onClick = onCancel)
                    }
                }
            }
        }
    }
}

@Composable
private fun DownloadTextAction(
    label: String,
    onClick: () -> Unit,
    accent: Boolean = false,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Box(
        modifier = modifier
            .sizeIn(minWidth = 48.dp, minHeight = 40.dp)
            .arclunePress(interactionSource = interactionSource, pressedScale = 0.96f)
            .clip(RoundedCornerShape(8.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.foundation.LocalIndication.current,
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
            color = if (accent) ArcluneTheme.colors.accent else ArcluneTheme.colors.textMuted,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

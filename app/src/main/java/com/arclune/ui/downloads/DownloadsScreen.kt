package com.arclune.ui.downloads

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.PauseCircle
import androidx.compose.material.icons.filled.PlayArrow
import com.arclune.ui.components.SongListSkeleton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.File
import com.arclune.domain.model.Download
import com.arclune.domain.model.DownloadStatus
import com.arclune.ui.components.ArcluneArtwork
import com.arclune.ui.components.CrimsonIconButton
import com.arclune.ui.components.EmptyState
import com.arclune.ui.theme.ArcluneTheme

/**
 * Crimson Downloads screen.
 *
 * Visual rebuild only — the download backend (Worker, Reconciler, Room
 * state, provider behavior, file verification, persistence) is untouched.
 * All actions reuse the existing DownloadsViewModel callbacks.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsScreen(
    viewModel: DownloadsViewModel,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        modifier = modifier.fillMaxSize(),
        // Transparent: shared atmospheric background (NavGraph root) shows through.
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        topBar = {
            // Compact centered DOWNLOADS header (Crimson density) with status-bar inset protection
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .height(48.dp)
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "DOWNLOADS",
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontSize = 15.sp,
                        letterSpacing = 1.2.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = ArcluneTheme.colors.textPrimary,
                    textAlign = TextAlign.Center,
                    maxLines = 1
                )
            }
        }
    ) { innerPadding ->
        com.arclune.ui.components.ArclunePullToRefreshBox(
            isRefreshing = uiState.isRefreshing,
            onRefresh = viewModel::refresh,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when {
                uiState.isLoading -> {
                    SongListSkeleton(
                        count = 5,
                        modifier = Modifier.padding(top = 16.dp)
                    )
                }
                uiState.errorMessage != null -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(uiState.errorMessage ?: "Error", color = ArcluneTheme.colors.textMuted)
                    }
                }
                uiState.downloads.isEmpty() -> {
                    Column(
                        modifier = Modifier.fillMaxSize()
                    ) {
                        EmptyState(
                            icon = Icons.Outlined.CloudDownload,
                            title = "No downloads",
                            description = "Authorized downloads from the Discover catalog will appear here. Your local library remains fully offline."
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(items = uiState.downloads, key = { it.id }) { download ->
                            DownloadItemCard(
                                download = download,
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
            com.arclune.ui.components.TopEdgeFadeScrim(
                modifier = Modifier.align(Alignment.TopCenter),
                height = 16.dp
            )
        }
    }
}

@Composable
private fun DownloadItemCard(
    download: Download,
    onPlay: () -> Unit,
    onPause: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(ArcluneTheme.colors.elevatedSurface)
            .border(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
            .padding(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val context = LocalContext.current
            // File probe runs once per download identity, not on every
            // progress-tick recomposition.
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

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = download.title,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    color = ArcluneTheme.colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = download.artist + if (!download.album.isNullOrBlank()) " • ${download.album}" else "",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                    color = ArcluneTheme.colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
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
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    val baseStatus = when (download.status) {
                        DownloadStatus.QUEUED -> "Queued"
                        DownloadStatus.DOWNLOADING -> if (download.progress >= 0) "Downloading ${download.progress}%" else "Downloading"
                        DownloadStatus.PAUSED -> "Paused"
                        DownloadStatus.COMPLETED -> "ARCLUNE DOWNLOAD"
                        DownloadStatus.FAILED -> "Failed: ${download.errorMessage ?: "Unknown"}"
                        DownloadStatus.CANCELLED -> "Cancelled"
                    }
                    val sourceSuffix = if (download.isFallbackSource) {
                        " • via ${com.arclune.domain.provider.ProviderFormatter.format(download.sourceProvider)}"
                    } else {
                        ""
                    }
                    Text(
                        text = baseStatus + sourceSuffix,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = ArcluneTheme.colors.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Completed tracks get the Crimson play control
            if (download.status == DownloadStatus.COMPLETED) {
                CrimsonIconButton(
                    onClick = onPlay,
                    icon = Icons.Filled.PlayArrow,
                    contentDescription = "Play ${download.title}",
                    tint = ArcluneTheme.colors.accent,
                    size = 36.dp,
                    iconSize = 18.dp
                )
            }
        }

        if (download.status == DownloadStatus.DOWNLOADING) {
            Spacer(modifier = Modifier.height(8.dp))
            if (download.progress >= 0) {
                LinearProgressIndicator(
                    progress = { download.progress / 100f },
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
            modifier = Modifier.fillMaxWidth(),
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

/**
 * Compact Crimson text action (replaces default Material TextButtons).
 */
@Composable
private fun DownloadTextAction(
    label: String,
    onClick: () -> Unit,
    accent: Boolean = false,
    modifier: Modifier = Modifier
) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
        color = if (accent) ArcluneTheme.colors.accent else ArcluneTheme.colors.textMuted,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    )
}

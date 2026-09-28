package com.arclune.ui.downloads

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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.net.Uri
import androidx.compose.ui.platform.LocalContext
import java.io.File
import com.arclune.domain.model.Download
import com.arclune.domain.model.DownloadStatus
import com.arclune.ui.components.ArcluneArtwork
import com.arclune.ui.components.EmptyState
import com.arclune.ui.theme.ArcluneTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsScreen(
    viewModel: DownloadsViewModel,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = ArcluneTheme.colors.primaryBg,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Downloads",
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
        when {
            uiState.isLoading -> {
                Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = ArcluneTheme.colors.accent, strokeWidth = 2.dp, modifier = Modifier.size(32.dp))
                }
            }
            uiState.errorMessage != null -> {
                Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                    Text(uiState.errorMessage ?: "Error", color = ArcluneTheme.colors.textMuted)
                }
            }
            uiState.downloads.isEmpty() -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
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
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentPadding = PaddingValues(horizontal = ArcluneTheme.spacing.medium, vertical = ArcluneTheme.spacing.small),
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(ArcluneTheme.spacing.small)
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
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(ArcluneTheme.cornerRadius.medium),
        colors = CardDefaults.cardColors(containerColor = ArcluneTheme.colors.secondaryBg),
        border = androidx.compose.foundation.BorderStroke(0.5.dp, ArcluneTheme.colors.border)
    ) {
        Column(modifier = Modifier.padding(ArcluneTheme.spacing.medium)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val context = LocalContext.current
                val artworkUri = download.localArtworkUri?.let { Uri.parse(it) }
                    ?: run {
                        val file = File(context.filesDir, "covers/${download.providerItemId}.jpg")
                        if (file.exists() && file.isFile && file.length() > 0) Uri.fromFile(file) else null
                    }
                    ?: download.artworkUrl?.let { Uri.parse(it) }

                ArcluneArtwork(
                    artworkUri = artworkUri,
                    contentDescription = "${download.title} artwork",
                    modifier = Modifier.size(ArcluneTheme.dimensions.artworkThumbnailSmall)
                )

                Spacer(modifier = Modifier.width(ArcluneTheme.spacing.medium))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = download.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = ArcluneTheme.colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = download.artist + if (!download.album.isNullOrBlank()) " • ${download.album}" else "",
                        style = MaterialTheme.typography.bodySmall,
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
                        Text(
                            text = when (download.status) {
                                DownloadStatus.QUEUED -> "Queued • ${download.provider}"
                                DownloadStatus.DOWNLOADING -> if (download.progress >= 0) "Downloading ${download.progress}% • ${download.provider}" else "Downloading • ${download.provider}"
                                DownloadStatus.PAUSED -> "Paused • ${download.provider}"
                                DownloadStatus.COMPLETED -> "ARCLUNE DOWNLOAD"
                                DownloadStatus.FAILED -> "Failed: ${download.errorMessage ?: "Unknown"}"
                                DownloadStatus.CANCELLED -> "Cancelled"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = ArcluneTheme.colors.textMuted
                        )
                    }
                }
            }

            if (download.status == DownloadStatus.DOWNLOADING) {
                Spacer(modifier = Modifier.height(ArcluneTheme.spacing.small))
                if (download.progress >= 0) {
                    LinearProgressIndicator(
                        progress = { download.progress / 100f },
                        modifier = Modifier.fillMaxWidth(),
                        color = ArcluneTheme.colors.accent,
                        trackColor = ArcluneTheme.colors.border
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = ArcluneTheme.colors.accent,
                        trackColor = ArcluneTheme.colors.border
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End
            ) {
                when (download.status) {
                    DownloadStatus.QUEUED -> {
                        TextButton(onClick = onCancel) { Text("Cancel", color = ArcluneTheme.colors.textMuted) }
                    }
                    DownloadStatus.DOWNLOADING -> {
                        TextButton(onClick = onPause) { Text("Pause", color = ArcluneTheme.colors.accent) }
                        TextButton(onClick = onCancel) { Text("Cancel", color = ArcluneTheme.colors.textMuted) }
                    }
                    DownloadStatus.FAILED -> {
                        TextButton(onClick = onRetry) { Text("Retry", color = ArcluneTheme.colors.accent) }
                        TextButton(onClick = onRemove) { Text("Delete", color = ArcluneTheme.colors.textMuted) }
                    }
                    DownloadStatus.COMPLETED -> {
                        TextButton(onClick = onPlay) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = "Play",
                                tint = ArcluneTheme.colors.accent,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("Play", color = ArcluneTheme.colors.accent)
                        }
                        TextButton(onClick = onRemove) { Text("Delete", color = ArcluneTheme.colors.textMuted) }
                    }
                    DownloadStatus.CANCELLED -> {
                        TextButton(onClick = onRetry) { Text("Retry", color = ArcluneTheme.colors.accent) }
                        TextButton(onClick = onRemove) { Text("Delete", color = ArcluneTheme.colors.textMuted) }
                    }
                    DownloadStatus.PAUSED -> {
                        TextButton(onClick = onRetry) { Text("Resume", color = ArcluneTheme.colors.accent) }
                        TextButton(onClick = onCancel) { Text("Cancel", color = ArcluneTheme.colors.textMuted) }
                    }
                }
            }
        }
    }
}

package com.arclune.ui.downloads

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.PauseCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arclune.domain.model.Download
import com.arclune.domain.model.DownloadStatus
import com.arclune.ui.theme.ArcluneTheme

data class DownloadActivitySummary(
    val primaryDownload: Download,
    val activeCount: Int,
    val label: String,
    val progressFraction: Float?,
    val isPausedOnly: Boolean
)

/**
 * Computes a compact, truthful summary of queued/active/paused downloads from
 * canonical Room state. Returns null when nothing is queued, downloading, or paused.
 */
fun computeDownloadActivitySummary(downloads: List<Download>): DownloadActivitySummary? {
    val active = downloads.filter {
        it.status == DownloadStatus.DOWNLOADING ||
            it.status == DownloadStatus.QUEUED ||
            it.status == DownloadStatus.PAUSED
    }
    if (active.isEmpty()) return null

    val primary = active.firstOrNull { it.status == DownloadStatus.DOWNLOADING }
        ?: active.firstOrNull { it.status == DownloadStatus.QUEUED }
        ?: active.first()

    val othersCount = (active.size - 1).coerceAtLeast(0)
    val othersSuffix = if (othersCount > 0) " + $othersCount other${if (othersCount == 1) "" else "s"}" else ""
    val isPausedOnly = active.all { it.status == DownloadStatus.PAUSED }

    val title = primary.title.ifBlank { "Track" }
    val label = when {
        primary.status == DownloadStatus.DOWNLOADING -> "Downloading $title$othersSuffix"
        primary.status == DownloadStatus.QUEUED -> "Queued $title$othersSuffix"
        else -> "Paused $title$othersSuffix"
    }

    val progressFraction = if (primary.status == DownloadStatus.DOWNLOADING && primary.progress in 0..100) {
        (primary.progress / 100f).coerceIn(0f, 1f)
    } else if (primary.status == DownloadStatus.PAUSED && primary.progress in 0..100) {
        (primary.progress / 100f).coerceIn(0f, 1f)
    } else {
        null
    }

    return DownloadActivitySummary(
        primaryDownload = primary,
        activeCount = active.size,
        label = label,
        progressFraction = progressFraction,
        isPausedOnly = isPausedOnly
    )
}

@Composable
fun DownloadActivityBanner(
    summary: DownloadActivitySummary?,
    onOpenDownloads: () -> Unit,
    onCancelPrimary: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = summary != null,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
    ) {
        val current = summary ?: return@AnimatedVisibility
        val shape = RoundedCornerShape(14.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(shape)
                .background(ArcluneTheme.colors.elevatedSurface.copy(alpha = 0.96f))
                .border(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.7f), shape)
                .clickable(onClick = onOpenDownloads)
                .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (current.isPausedOnly) Icons.Outlined.PauseCircle else Icons.Outlined.CloudDownload,
                    contentDescription = null,
                    tint = ArcluneTheme.colors.accent,
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = current.label,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        color = ArcluneTheme.colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    val frac = current.progressFraction
                    if (frac != null) {
                        LinearProgressIndicator(
                            progress = { frac },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(RoundedCornerShape(2.dp)),
                            color = ArcluneTheme.colors.accent,
                            trackColor = ArcluneTheme.colors.border.copy(alpha = 0.4f)
                        )
                    } else if (!current.isPausedOnly) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(RoundedCornerShape(2.dp)),
                            color = ArcluneTheme.colors.accent,
                            trackColor = ArcluneTheme.colors.border.copy(alpha = 0.4f)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(4.dp))
                IconButton(
                    onClick = { onCancelPrimary(current.primaryDownload.id) },
                    modifier = Modifier.sizeIn(minWidth = 40.dp, minHeight = 40.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Cancel download ${current.primaryDownload.title}",
                        tint = ArcluneTheme.colors.textSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

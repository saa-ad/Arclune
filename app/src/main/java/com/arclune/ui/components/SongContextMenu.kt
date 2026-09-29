package com.arclune.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.arclune.core.util.TimeUtils
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.ui.theme.ArcluneTheme

/**
 * Shared song context menu (long-press surfaces).
 *
 * Single metadata/context implementation reused by Library and Home:
 * Play + Favorite toggle + Details. Screens with more capabilities
 * (Library's Add-to-Playlist/Delete rows) keep their own extended menu
 * and delegate the Details view to [SongDataDialog] below.
 */
@Composable
fun SongContextMenuDialog(
    song: Song,
    isFavorite: Boolean,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onToggleFavorite: () -> Unit,
    onViewData: () -> Unit,
    modifier: Modifier = Modifier
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ArcluneTheme.colors.secondaryBg,
        title = {
            Column {
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = ArcluneTheme.colors.textPrimary,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
                Text(
                    text = song.artist,
                    style = MaterialTheme.typography.bodyMedium,
                    color = ArcluneTheme.colors.textSecondary,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                SongContextRow(
                    icon = Icons.Outlined.PlayArrow,
                    label = "Play",
                    tint = ArcluneTheme.colors.accent,
                    onClick = {
                        onPlay()
                        onDismiss()
                    }
                )
                SongContextRow(
                    icon = if (isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                    label = if (isFavorite) "Remove from Favorites" else "Add to Favorites",
                    tint = if (isFavorite) ArcluneTheme.colors.accent else ArcluneTheme.colors.textMuted,
                    onClick = {
                        onToggleFavorite()
                        onDismiss()
                    }
                )
                SongContextRow(
                    icon = Icons.Outlined.Info,
                    label = "View Data",
                    tint = ArcluneTheme.colors.textSecondary,
                    onClick = {
                        onViewData()
                    }
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = ArcluneTheme.colors.accent)
            }
        },
        modifier = modifier
    )
}

@Composable
private fun SongContextRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(24.dp)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = ArcluneTheme.colors.textPrimary
        )
    }
}

/**
 * Shared song metadata display. Same fields everywhere (title, artist,
 * album, source/provider, URI, duration, file size).
 */
@Composable
fun SongDataDialog(
    song: Song,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val sourceLabel = when {
        song.providerId != null -> "${song.source.name} (${song.providerId})"
        song.source == SongSource.DEVICE -> "Device Storage (Local)"
        song.source == SongSource.ARCLUNE_DOWNLOAD -> "Arclune Download (Local)"
        else -> song.source.name
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ArcluneTheme.colors.secondaryBg,
        title = {
            Text(
                "Song Metadata",
                color = ArcluneTheme.colors.textPrimary,
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SongDataField(label = "Title", value = song.title)
                SongDataField(label = "Artist", value = song.artist)
                SongDataField(label = "Album", value = song.album.ifBlank { "Unknown Album" })
                SongDataField(label = "Source / Provider", value = sourceLabel)
                SongDataField(label = "File Path / URI", value = song.uri.toString().ifBlank { song.id.value })
                SongDataField(label = "Duration", value = TimeUtils.formatDuration(song.durationMs))
                if (song.sizeBytes > 0) {
                    SongDataField(
                        label = "File Size",
                        value = String.format(java.util.Locale.US, "%.2f MB", song.sizeBytes / (1024.0 * 1024.0))
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = ArcluneTheme.colors.accent)
            }
        },
        modifier = modifier
    )
}

@Composable
private fun SongDataField(label: String, value: String) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = ArcluneTheme.colors.textMuted)
        Text(text = value, style = MaterialTheme.typography.bodyMedium, color = ArcluneTheme.colors.textPrimary)
    }
}

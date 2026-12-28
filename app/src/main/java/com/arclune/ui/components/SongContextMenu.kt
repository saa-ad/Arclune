package com.arclune.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.arclune.core.util.TimeUtils
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongDownloadMenuState
import com.arclune.domain.model.SongSource
import com.arclune.domain.provider.ProviderFormatter
import com.arclune.ui.theme.ArcluneTheme

/**
 * Shared song context menu (long-press surfaces).
 *
 * Single metadata/context implementation reused by Library and Home:
 * Play + Favorite toggle + Details. Screens with more capabilities
 * (Library's Add-to-Playlist/Delete rows) keep their own extended menu
 * and delegate the Details view to [SongDataDialog] below.
 *
 * Screens that want playlist membership from this menu (e.g. Search) pass
 * [onAddToPlaylist]; when null the row is omitted (e.g. Home).
 *
 * Screens that want the download affordance pass [downloadMenuState] with
 * [onDownloadClick]. State comes from the canonical downloads flow via
 * SongDownloadHelper: Ready offers "Download Song" (kept open so the row
 * flips reactively), Busy shows progress without duplicating, Done shows
 * the downloaded state, Hidden omits the row.
 */
@Composable
fun SongContextMenuDialog(
    song: Song,
    isFavorite: Boolean,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onToggleFavorite: (() -> Unit)? = null,
    onViewData: () -> Unit,
    onAddToPlaylist: (() -> Unit)? = null,
    downloadMenuState: SongDownloadMenuState = SongDownloadMenuState.Hidden,
    onDownloadClick: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    CrimsonDialogShell(
        onDismissRequest = onDismiss,
        title = song.title,
        onDismissLabel = "Cancel",
        onDismiss = {}
    ) { dismiss ->
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = song.artist,
                style = MaterialTheme.typography.bodyMedium,
                color = ArcluneTheme.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 6.dp)
            )
            SongContextRow(
                icon = Icons.Outlined.PlayArrow,
                label = "Play",
                tint = ArcluneTheme.colors.accent,
                onClick = {
                    onPlay()
                    dismiss()
                }
            )
            if (onAddToPlaylist != null) {
                SongContextRow(
                    icon = Icons.AutoMirrored.Outlined.PlaylistAdd,
                    label = "Add to Playlist",
                    tint = ArcluneTheme.colors.accent,
                    onClick = {
                        onAddToPlaylist()
                        dismiss()
                    }
                )
            }
            if (onToggleFavorite != null) {
                SongContextRow(
                    icon = if (isFavorite) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                    label = if (isFavorite) "Remove Bookmark" else "Bookmark",
                    tint = if (isFavorite) ArcluneTheme.colors.accent else ArcluneTheme.colors.textMuted,
                    onClick = {
                        onToggleFavorite()
                        dismiss()
                    }
                )
            }
            if (onDownloadClick != null) {
                when (downloadMenuState) {
                    is SongDownloadMenuState.Ready -> SongContextRow(
                        icon = Icons.Outlined.Download,
                        label = "Download Song",
                        tint = ArcluneTheme.colors.accent,
                        onClick = { onDownloadClick() }
                    )
                    is SongDownloadMenuState.Busy -> SongContextRow(
                        icon = Icons.Outlined.CloudDownload,
                        label = "Downloading…",
                        tint = ArcluneTheme.colors.textMuted,
                        onClick = { }
                    )
                    is SongDownloadMenuState.Done -> SongContextRow(
                        icon = Icons.Outlined.Check,
                        label = "Downloaded",
                        tint = ArcluneTheme.colors.textMuted,
                        onClick = { dismiss() }
                    )
                    is SongDownloadMenuState.Hidden -> Unit
                }
            }
            if (onDelete != null) {
                SongContextRow(
                    icon = Icons.Outlined.Delete,
                    label = "Delete Song",
                    tint = ArcluneTheme.colors.error,
                    labelColor = ArcluneTheme.colors.error,
                    onClick = {
                        onDelete()
                        dismiss()
                    }
                )
            }
            SongContextRow(
                icon = Icons.Outlined.Info,
                label = "View Data",
                tint = ArcluneTheme.colors.textSecondary,
                onClick = {
                    onViewData()
                    dismiss()
                }
            )
        }
    }
}

@Composable
private fun SongContextRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
    labelColor: androidx.compose.ui.graphics.Color = ArcluneTheme.colors.textPrimary
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 16.dp),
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
            color = labelColor
        )
    }
}

/**
 * Shared song metadata display. Same fields everywhere (title, artist,
 * album, source, provider, URI, duration, file size).
 */
fun resolveSongSourceLabel(song: Song): String = when {
    song.source == SongSource.DEVICE -> "Device Storage (Local)"
    song.source == SongSource.ARCLUNE_DOWNLOAD -> "Arclune Download (Local)"
    song.source == SongSource.PREVIEW || song.providerId != null -> "Online Track"
    else -> song.source.name
}

fun resolveSongProviderLabel(song: Song): String = ProviderFormatter.format(song.providerId)

@Composable
fun SongDataDialog(
    song: Song,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val sourceLabel = resolveSongSourceLabel(song)
    val providerLabel = resolveSongProviderLabel(song)
    CrimsonDialogShell(
        onDismissRequest = onDismiss,
        title = "Song Metadata",
        onDismissLabel = "Close",
        onDismiss = {}
    ) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SongDataField(label = "Title", value = song.title)
            SongDataField(label = "Artist", value = song.artist)
            SongDataField(label = "Album", value = song.album.ifBlank { "Unknown Album" })
            SongDataField(label = "Source", value = sourceLabel)
            SongDataField(label = "Provider", value = providerLabel)
            SongDataField(label = "File Path / URI", value = song.uri.toString().ifBlank { song.id.value })
            SongDataField(label = "Duration", value = TimeUtils.formatDuration(song.durationMs))
            if (song.sizeBytes > 0) {
                SongDataField(
                    label = "File Size",
                    value = String.format(java.util.Locale.US, "%.2f MB", song.sizeBytes / (1024.0 * 1024.0))
                )
            }
        }
    }
}

@Composable
private fun SongDataField(label: String, value: String) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = ArcluneTheme.colors.textMuted)
        Text(text = value, style = MaterialTheme.typography.bodyMedium, color = ArcluneTheme.colors.textPrimary)
    }
}

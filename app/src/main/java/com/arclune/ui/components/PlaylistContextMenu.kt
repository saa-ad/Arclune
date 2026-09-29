package com.arclune.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.QueueMusic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arclune.domain.model.Playlist
import com.arclune.ui.theme.ArcluneTheme

/**
 * Shared playlist context menu (long-press surfaces).
 *
 * Crimson counterpart to [SongContextMenuDialog]: playlist name header
 * with Open / Rename / Delete rows on the shared [CrimsonDialogShell].
 * All operations delegate to existing ViewModel/repository callbacks.
 */
@Composable
fun PlaylistContextMenuDialog(
    playlist: Playlist,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    CrimsonDialogShell(
        onDismissRequest = onDismiss,
        title = playlist.name
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = if (playlist.songCount == 1) "1 track • Playlist" else "${playlist.songCount} tracks • Playlist",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = ArcluneTheme.colors.textMuted,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            Spacer(modifier = Modifier.size(4.dp))
            PlaylistContextRow(
                icon = Icons.Outlined.QueueMusic,
                label = "Open Playlist",
                onClick = {
                    onOpen()
                    onDismiss()
                }
            )
            PlaylistContextRow(
                icon = Icons.Outlined.Edit,
                label = "Rename",
                onClick = {
                    onRename()
                    onDismiss()
                }
            )
            PlaylistContextRow(
                icon = Icons.Outlined.Delete,
                label = "Delete",
                destructive = true,
                onClick = {
                    onDelete()
                    onDismiss()
                }
            )
            Spacer(modifier = Modifier.size(8.dp))
        }
    }
}

@Composable
private fun PlaylistContextRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    destructive: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (destructive) ArcluneTheme.colors.error else ArcluneTheme.colors.accent,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(14.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
            color = ArcluneTheme.colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Crimson rename dialog. Name pre-populated; confirms through the existing
 * rename callback ([PlaylistsViewModel.renamePlaylist]).
 */
@Composable
fun CrimsonRenamePlaylistDialog(
    currentName: String,
    name: String,
    onNameChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    CrimsonDialogShell(
        onDismissRequest = onDismiss,
        title = "Rename playlist"
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = name,
                onValueChange = onNameChange,
                label = { Text("Name") },
                singleLine = true,
                placeholder = { Text(currentName) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = ArcluneTheme.colors.secondaryBg,
                    unfocusedContainerColor = ArcluneTheme.colors.secondaryBg,
                    focusedBorderColor = ArcluneTheme.colors.accent,
                    unfocusedBorderColor = ArcluneTheme.colors.border,
                    focusedTextColor = ArcluneTheme.colors.textPrimary,
                    unfocusedTextColor = ArcluneTheme.colors.textPrimary,
                    cursorColor = ArcluneTheme.colors.accent,
                    focusedLabelColor = ArcluneTheme.colors.accent,
                    unfocusedLabelColor = ArcluneTheme.colors.textMuted
                ),
                shape = androidx.compose.foundation.shape.RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            )
            Spacer(modifier = Modifier.size(4.dp))
            androidx.compose.foundation.layout.Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                PlaylistDialogAction(label = "Cancel", onClick = onDismiss)
                PlaylistDialogAction(label = "Rename", accent = true, onClick = onConfirm)
                Spacer(modifier = Modifier.width(8.dp))
            }
            Spacer(modifier = Modifier.size(8.dp))
        }
    }
}

/**
 * Crimson delete confirmation. Uses the existing deletion path; only the
 * playlist is removed, never library tracks.
 */
@Composable
fun CrimsonDeletePlaylistDialog(
    playlistName: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    CrimsonDialogShell(
        onDismissRequest = onDismiss,
        title = "Delete playlist?"
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "\"$playlistName\" will be deleted. Tracks stay in your library.",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                color = ArcluneTheme.colors.textSecondary,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            Spacer(modifier = Modifier.size(4.dp))
            androidx.compose.foundation.layout.Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                PlaylistDialogAction(label = "Cancel", onClick = onDismiss)
                PlaylistDialogAction(label = "Delete", destructive = true, onClick = onConfirm)
                Spacer(modifier = Modifier.width(8.dp))
            }
            Spacer(modifier = Modifier.size(8.dp))
        }
    }
}

/**
 * Crimson create-playlist dialog on the shared shell. Same existing
 * creation callback ([PlaylistsViewModel.createPlaylist]).
 */
@Composable
fun CrimsonCreatePlaylistDialog(
    name: String,
    onNameChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    CrimsonDialogShell(
        onDismissRequest = onDismiss,
        title = "New playlist"
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = name,
                onValueChange = onNameChange,
                label = { Text("Name") },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = ArcluneTheme.colors.secondaryBg,
                    unfocusedContainerColor = ArcluneTheme.colors.secondaryBg,
                    focusedBorderColor = ArcluneTheme.colors.accent,
                    unfocusedBorderColor = ArcluneTheme.colors.border,
                    focusedTextColor = ArcluneTheme.colors.textPrimary,
                    unfocusedTextColor = ArcluneTheme.colors.textPrimary,
                    cursorColor = ArcluneTheme.colors.accent,
                    focusedLabelColor = ArcluneTheme.colors.accent,
                    unfocusedLabelColor = ArcluneTheme.colors.textMuted
                ),
                shape = androidx.compose.foundation.shape.RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            )
            Spacer(modifier = Modifier.size(4.dp))
            androidx.compose.foundation.layout.Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                PlaylistDialogAction(label = "Cancel", onClick = onDismiss)
                PlaylistDialogAction(label = "Create", accent = true, onClick = onConfirm)
                Spacer(modifier = Modifier.width(8.dp))
            }
            Spacer(modifier = Modifier.size(8.dp))
        }
    }
}

@Composable
private fun PlaylistDialogAction(
    label: String,
    onClick: () -> Unit,
    accent: Boolean = false,
    destructive: Boolean = false
) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
        color = when {
            destructive -> ArcluneTheme.colors.error
            accent -> ArcluneTheme.colors.accent
            else -> ArcluneTheme.colors.textMuted
        },
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    )
}


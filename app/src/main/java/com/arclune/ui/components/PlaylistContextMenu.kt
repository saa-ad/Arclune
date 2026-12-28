package com.arclune.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.QueueMusic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
 * with Open / Rename / Change cover / Delete rows on the shared
 * [CrimsonDialogShell]. All operations delegate to existing ViewModel/
 * repository callbacks. [onChangeCover] is optional so existing callers
 * without a cover picker keep working unchanged.
 */
@Composable
fun PlaylistContextMenuDialog(
    playlist: Playlist,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onChangeCover: (() -> Unit)? = null,
    isBookmarked: Boolean = false,
    onToggleBookmark: (() -> Unit)? = null
) {
    CrimsonDialogShell(
        onDismissRequest = onDismiss,
        title = playlist.name
    ) { dismiss ->
        Column(modifier = Modifier.fillMaxWidth()) {
            val contextSubtitle = if (!playlist.subtitle.isNullOrBlank()) {
                "${playlist.subtitle} • ${playlist.songCount} tracks"
            } else if (playlist.songCount == 1) {
                "1 track • Playlist"
            } else {
                "${playlist.songCount} tracks • Playlist"
            }
            Text(
                text = contextSubtitle,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = if (playlist.isCurated) ArcluneTheme.colors.accent else ArcluneTheme.colors.textMuted,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            Spacer(modifier = Modifier.size(4.dp))
            PlaylistContextRow(
                icon = Icons.Outlined.QueueMusic,
                label = "Open Playlist",
                onClick = {
                    onOpen()
                    dismiss()
                }
            )
            if (onToggleBookmark != null) {
                PlaylistContextRow(
                    icon = if (isBookmarked) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                    label = if (isBookmarked) "Remove Bookmark" else "Bookmark Playlist",
                    onClick = {
                        onToggleBookmark()
                        dismiss()
                    }
                )
            }
            if (!playlist.isCurated) {
                PlaylistContextRow(
                    icon = Icons.Outlined.Edit,
                    label = "Rename",
                    onClick = {
                        onRename()
                        dismiss()
                    }
                )
                if (onChangeCover != null) {
                    PlaylistContextRow(
                        icon = Icons.Outlined.Image,
                        label = "Change cover",
                        onClick = {
                            onChangeCover()
                            dismiss()
                        }
                    )
                }
                PlaylistContextRow(
                    icon = Icons.Outlined.Delete,
                    label = "Delete",
                    destructive = true,
                    onClick = {
                        onDelete()
                        dismiss()
                    }
                )
            }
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
    // Pass 1: single-fire guard — the shell exit keeps the dialog composed
    // for ~120ms, so a second tap must not re-fire navigation/actions.
    var fired by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clickable(onClick = {
                if (!fired) {
                    fired = true
                    onClick()
                }
            })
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
    ) { dismiss ->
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
                PlaylistDialogAction(label = "Cancel", onClick = { dismiss() })
                PlaylistDialogAction(
                    label = "Rename",
                    accent = true,
                    onClick = {
                        onConfirm()
                        dismiss()
                    }
                )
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
    ) { dismiss ->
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
                PlaylistDialogAction(label = "Cancel", onClick = { dismiss() })
                PlaylistDialogAction(
                    label = "Delete",
                    destructive = true,
                    onClick = {
                        onConfirm()
                        dismiss()
                    }
                )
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
    ) { dismiss ->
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
                PlaylistDialogAction(label = "Cancel", onClick = { dismiss() })
                PlaylistDialogAction(
                    label = "Create",
                    accent = true,
                    onClick = {
                        onConfirm()
                        dismiss()
                    }
                )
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
    // Pass 1: single-fire guard — the shell exit keeps the dialog composed
    // for ~120ms, so a second tap must not re-fire create/rename/delete.
    var fired by remember { mutableStateOf(false) }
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
            .clickable(onClick = {
                if (!fired) {
                    fired = true
                    onClick()
                }
            })
            .padding(horizontal = 12.dp, vertical = 10.dp)
    )
}


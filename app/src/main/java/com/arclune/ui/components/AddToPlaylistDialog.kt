package com.arclune.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.outlined.Add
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.arclune.domain.model.Playlist
import com.arclune.ui.theme.ArcluneTheme

/**
 * Shared Add-to-Playlist chooser (Library, Search, Discover).
 *
 * Single chooser implementation: the permanent Favorites system entry first
 * (backed by the Favorites store — available even with zero custom playlists),
 * then user-created playlists, then the create-playlist action. Playlist
 * membership never requires a download; insertion succeeds immediately for
 * streamed-only and downloaded tracks alike.
 */
@Composable
fun AddToPlaylistDialog(
    playlists: List<Playlist>,
    onPickFavorites: () -> Unit,
    onPickPlaylist: (Long) -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showCreate by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }

    CrimsonDialogShell(
        onDismissRequest = onDismiss,
        title = "Add to Playlist",
        onDismissLabel = "Cancel",
        onDismiss = {}
    ) { dismiss ->
        Column(
            modifier = modifier
                .fillMaxWidth()
                .imePadding()
                .padding(horizontal = 16.dp)
        ) {
            // Permanent Bookmarks unified library entry — always available.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clickable(onClick = {
                        onPickFavorites()
                        dismiss()
                    })
                    .padding(vertical = 10.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.Bookmark,
                    contentDescription = null,
                    tint = ArcluneTheme.colors.accent,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = "Bookmarks",
                        style = MaterialTheme.typography.bodyLarge,
                        color = ArcluneTheme.colors.textPrimary,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "Saved library • always available",
                        style = MaterialTheme.typography.labelSmall,
                        color = ArcluneTheme.colors.textMuted
                    )
                }
            }

            // Create New Playlist option (expands inline rather than swapping dialog)
            val isReducedMotion = ArcluneTheme.isReducedMotion
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clickable(role = Role.Button) { showCreate = !showCreate }
                    .padding(vertical = 10.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.Add,
                    contentDescription = null,
                    tint = ArcluneTheme.colors.accent,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = if (showCreate) "New Playlist" else "New Playlist…",
                    style = MaterialTheme.typography.bodyLarge,
                    color = ArcluneTheme.colors.accent,
                    fontWeight = FontWeight.Medium
                )
            }

            AnimatedVisibility(
                visible = showCreate,
                enter = if (isReducedMotion) {
                    EnterTransition.None
                } else {
                    expandVertically(tween(200, easing = EaseOutCubic)) +
                        fadeIn(tween(180, easing = EaseOutCubic))
                },
                exit = if (isReducedMotion) {
                    ExitTransition.None
                } else {
                    shrinkVertically(tween(150, easing = EaseOutCubic)) +
                        fadeOut(tween(120, easing = EaseOutCubic))
                }
            ) {
                val canCreate = newPlaylistName.trim().isNotEmpty()
                Column(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = newPlaylistName,
                        onValueChange = { newPlaylistName = it },
                        label = { Text("Playlist Name") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                if (canCreate) {
                                    onCreatePlaylist(newPlaylistName.trim())
                                    showCreate = false
                                    newPlaylistName = ""
                                    dismiss()
                                }
                            }
                        ),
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
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Box(
                            modifier = Modifier
                                .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                .clickable(role = Role.Button) {
                                    showCreate = false
                                    newPlaylistName = ""
                                }
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Cancel",
                                style = MaterialTheme.typography.labelLarge,
                                color = ArcluneTheme.colors.textMuted
                            )
                        }
                        Box(
                            modifier = Modifier
                                .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                .clickable(enabled = canCreate, role = Role.Button) {
                                    onCreatePlaylist(newPlaylistName.trim())
                                    showCreate = false
                                    newPlaylistName = ""
                                    dismiss()
                                }
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Create & Add",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (canCreate) ArcluneTheme.colors.accent else ArcluneTheme.colors.textMuted,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            val userCustomPlaylists = playlists.filter { !it.isCurated }
            if (userCustomPlaylists.isNotEmpty()) {
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 240.dp)) {
                    items(userCustomPlaylists, key = { it.id }) { pl ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clickable {
                                    onPickPlaylist(pl.id)
                                    dismiss()
                                }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.QueueMusic,
                                contentDescription = null,
                                tint = ArcluneTheme.colors.textMuted,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = pl.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = ArcluneTheme.colors.textPrimary
                                )
                                Text(
                                    text = if (pl.songCount == 1) "1 track" else "${pl.songCount} tracks",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ArcluneTheme.colors.textMuted
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

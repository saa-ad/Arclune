package com.arclune.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.QueueMusic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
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

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ArcluneTheme.colors.secondaryBg,
        title = { Text("Add to Playlist", color = ArcluneTheme.colors.textPrimary) },
        text = {
            Column(modifier = Modifier.fillMaxWidth().imePadding()) {
                // Permanent Favorites system entry — always available.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clickable(onClick = onPickFavorites)
                        .padding(vertical = 10.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Favorite,
                        contentDescription = null,
                        tint = ArcluneTheme.colors.accent,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "Favorites",
                            style = MaterialTheme.typography.bodyLarge,
                            color = ArcluneTheme.colors.textPrimary,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "System playlist • always available",
                            style = MaterialTheme.typography.labelSmall,
                            color = ArcluneTheme.colors.textMuted
                        )
                    }
                }

                // Create New Playlist option
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clickable { showCreate = true }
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
                        text = "New Playlist…",
                        style = MaterialTheme.typography.bodyLarge,
                        color = ArcluneTheme.colors.accent,
                        fontWeight = FontWeight.Medium
                    )
                }

                if (showCreate) {
                    OutlinedTextField(
                        value = newPlaylistName,
                        onValueChange = { newPlaylistName = it },
                        label = { Text("Playlist Name") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    )
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Spacer(modifier = Modifier.weight(1f))
                        TextButton(onClick = { showCreate = false; newPlaylistName = "" }) {
                            Text("Cancel", color = ArcluneTheme.colors.textMuted)
                        }
                        TextButton(
                            onClick = {
                                onCreatePlaylist(newPlaylistName)
                                showCreate = false
                                newPlaylistName = ""
                            }
                        ) {
                            Text("Create & Add", color = ArcluneTheme.colors.accent)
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
                                    .clickable { onPickPlaylist(pl.id) }
                                    .padding(vertical = 8.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.QueueMusic,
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
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = ArcluneTheme.colors.accent)
            }
        },
        modifier = modifier
    )
}

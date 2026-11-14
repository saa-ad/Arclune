package com.arclune.ui.search

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import com.arclune.ui.components.SongListSkeleton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.provider.ProviderFormatter
import com.arclune.ui.components.AddToPlaylistDialog
import com.arclune.ui.components.ArcluneArtwork
import com.arclune.ui.components.CrimsonChip
import com.arclune.ui.components.CrimsonIconButton
import com.arclune.ui.components.EmptyState
import com.arclune.ui.components.PlaylistItemRow
import com.arclune.ui.components.SongContextMenuDialog
import com.arclune.ui.components.SongDataDialog
import com.arclune.ui.components.SongItemRow
import com.arclune.ui.theme.ArcluneTheme

enum class SearchCategory(val title: String) {
    ALL("All"),
    SONGS("Songs"),
    ALBUMS("Albums"),
    ARTISTS("Artists"),
    PLAYLISTS("Playlists")
}

@Composable
fun SearchScreen(
    viewModel: SearchViewModel,
    currentPlayingSongId: String?,
    isPlaying: Boolean,
    onNavigateBack: () -> Unit = {},
    onNavigateToPlaylist: ((Long) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val favoriteSongIds by viewModel.favoriteSongIds.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current

    var contextMenuSong by remember { mutableStateOf<Song?>(null) }
    var songForPlaylistPicker by remember { mutableStateOf<Song?>(null) }
    var songForDataDialog by remember { mutableStateOf<Song?>(null) }
    var selectedCategory by remember { mutableStateOf(SearchCategory.ALL) }

    val quickQueries = remember {
        listOf(
            "Favorites",
            "Recently Added",
            "Rock",
            "Lo-Fi",
            "Electronic",
            "Jazz",
            "Classical",
            "Acoustic",
            "Ambient"
        )
    }

    val matchingPlaylists = remember(playlists, uiState.query) {
        if (uiState.query.isBlank()) emptyList()
        else playlists.filter { it.name.contains(uiState.query, ignoreCase = true) }
    }

    val filteredResults = remember(uiState.results, selectedCategory, uiState.query) {
        when (selectedCategory) {
            SearchCategory.ALL -> uiState.results
            SearchCategory.SONGS -> uiState.results.filter { it.title.contains(uiState.query, ignoreCase = true) }
            SearchCategory.ARTISTS -> uiState.results.filter { it.artist.contains(uiState.query, ignoreCase = true) }
            SearchCategory.ALBUMS -> uiState.results.filter { it.album.contains(uiState.query, ignoreCase = true) }
            SearchCategory.PLAYLISTS -> emptyList()
        }
    }

    // P6-010: Predictive back handling — dismiss query before navigating away
    BackHandler(enabled = uiState.query.isNotEmpty()) {
        viewModel.clearQuery()
    }

    val adaptiveLayout = ArcluneTheme.adaptiveLayout
    val contentModifier = Modifier
        .fillMaxWidth()
        .let { if (adaptiveLayout.contentMaxWidth != Dp.Unspecified) it.widthIn(max = adaptiveLayout.contentMaxWidth) else it }

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .imePadding()
            .then(contentModifier)
    ) {
        // iOS-style Top Search Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CrimsonIconButton(
                onClick = onNavigateBack,
                icon = Icons.AutoMirrored.Outlined.ArrowBack,
                contentDescription = "Back",
                size = 48.dp,
                iconSize = 22.dp
            )
            Spacer(modifier = Modifier.width(8.dp))
            OutlinedTextField(
                value = uiState.query,
                onValueChange = viewModel::updateQuery,
                placeholder = {
                    Text(
                        text = "Search title, artist, album, playlist…",
                        color = ArcluneTheme.colors.textMuted,
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = null,
                        tint = ArcluneTheme.colors.textSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                },
                trailingIcon = {
                    if (uiState.query.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                viewModel.clearQuery()
                                focusManager.clearFocus()
                            },
                            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Clear search",
                                tint = ArcluneTheme.colors.textSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = ArcluneTheme.colors.cardSurface,
                    unfocusedContainerColor = ArcluneTheme.colors.cardSurface,
                    focusedBorderColor = ArcluneTheme.colors.accent,
                    unfocusedBorderColor = ArcluneTheme.colors.border.copy(alpha = 0.5f),
                    focusedTextColor = ArcluneTheme.colors.textPrimary,
                    unfocusedTextColor = ArcluneTheme.colors.textPrimary,
                    cursorColor = ArcluneTheme.colors.accent
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp)
            )
        }

        // Filter chips row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SearchCategory.entries.forEach { category ->
                CrimsonChip(
                    text = category.title,
                    selected = selectedCategory == category,
                    onClick = { selectedCategory = category }
                )
            }
        }

        // Main content area
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = adaptiveLayout.horizontalPadding)
        ) {
            when {
                uiState.isSearching -> {
                    SongListSkeleton(
                        count = 6,
                        modifier = Modifier.padding(top = 12.dp)
                    )
                }

                uiState.query.isBlank() -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        Column {
                            Text(
                                text = "Quick Search",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = ArcluneTheme.colors.textPrimary
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Tap a suggestion to quickly search your local library",
                                style = MaterialTheme.typography.bodySmall,
                                color = ArcluneTheme.colors.textSecondary
                            )
                        }

                        // Flow of suggestion chips
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            quickQueries.take(5).forEach { tag ->
                                CrimsonChip(
                                    text = tag,
                                    selected = false,
                                    onClick = { viewModel.updateQuery(tag) }
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            quickQueries.drop(5).forEach { tag ->
                                CrimsonChip(
                                    text = tag,
                                    selected = false,
                                    onClick = { viewModel.updateQuery(tag) }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.weight(1f))

                        EmptyState(
                            icon = Icons.Outlined.Search,
                            title = "Search your music",
                            description = "Find tracks by song title, artist, album, or playlist."
                        )

                        Spacer(modifier = Modifier.weight(1f))
                    }
                }

                selectedCategory == SearchCategory.PLAYLISTS && matchingPlaylists.isEmpty() -> {
                    EmptyState(
                        icon = Icons.Outlined.SearchOff,
                        title = "No playlists found",
                        description = "No playlists matched \"${uiState.query}\"."
                    )
                }

                selectedCategory != SearchCategory.PLAYLISTS && filteredResults.isEmpty() && matchingPlaylists.isEmpty() && uiState.onlineResults.isEmpty() && !uiState.isSearchingOnline -> {
                    EmptyState(
                        icon = Icons.Outlined.SearchOff,
                        title = "No results found",
                        description = "No music matched \"${uiState.query}\"."
                    )
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = ArcluneTheme.spacing.large, top = 8.dp)
                    ) {
                        // Playlists section if category is ALL or PLAYLISTS
                        if ((selectedCategory == SearchCategory.ALL || selectedCategory == SearchCategory.PLAYLISTS) && matchingPlaylists.isNotEmpty()) {
                            item(key = "section_playlists_header") {
                                Text(
                                    text = "Playlists (${matchingPlaylists.size})",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = ArcluneTheme.colors.textPrimary,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                )
                            }
                            items(items = matchingPlaylists, key = { "pl_${it.id}" }) { playlist ->
                                PlaylistItemRow(
                                    playlist = playlist,
                                    onClick = { onNavigateToPlaylist?.invoke(playlist.id) }
                                )
                            }
                        }

                        // Local Songs section ("On This Device")
                        if (selectedCategory != SearchCategory.PLAYLISTS && filteredResults.isNotEmpty()) {
                            item(key = "section_local_songs_header") {
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "On This Device (${filteredResults.size})",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = ArcluneTheme.colors.textPrimary,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                )
                            }

                            items(
                                items = filteredResults,
                                key = { it.id.value }
                            ) { song ->
                                SongItemRow(
                                    song = song,
                                    onClick = { viewModel.playSong(song) },
                                    onLongClick = { contextMenuSong = song },
                                    isPlaying = isPlaying && currentPlayingSongId == song.id.value,
                                    isDownloaded = song.isDownloaded
                                )
                            }
                        }

                        // Online Catalog section
                        if (selectedCategory == SearchCategory.ALL || selectedCategory == SearchCategory.SONGS) {
                            if (uiState.onlineResults.isNotEmpty() || uiState.isSearchingOnline) {
                                item(key = "section_online_header") {
                                    Spacer(modifier = Modifier.height(14.dp))
                                    Text(
                                        text = "Online Catalog (${uiState.onlineResults.size})",
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = ArcluneTheme.colors.textPrimary,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                    )
                                }

                                if (uiState.isSearchingOnline && uiState.onlineResults.isEmpty()) {
                                    item(key = "online_skeleton") {
                                        SongListSkeleton(count = 3, modifier = Modifier.padding(horizontal = 16.dp))
                                    }
                                }

                                items(
                                    items = uiState.onlineResults,
                                    key = { "online_${it.provider}_${it.providerItemId}" }
                                ) { item ->
                                    OnlineSearchResultRow(
                                        item = item,
                                        onClick = { viewModel.playDiscoveryItem(item) },
                                        onDownloadClick = { viewModel.downloadDiscoveryItem(item) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Context dialogs
    if (contextMenuSong != null) {
        val song = contextMenuSong!!
        SongContextMenuDialog(
            song = song,
            isFavorite = favoriteSongIds.contains(song.id),
            onDismiss = { contextMenuSong = null },
            onPlay = { viewModel.playSong(song) },
            onToggleFavorite = { viewModel.toggleFavorite(song.id) },
            onViewData = { songForDataDialog = song; contextMenuSong = null },
            onAddToPlaylist = { songForPlaylistPicker = song; contextMenuSong = null },
            downloadMenuState = viewModel.downloadMenuState(song),
            onDownloadClick = { viewModel.downloadSong(song) }
        )
    }

    if (songForPlaylistPicker != null) {
        val song = songForPlaylistPicker!!
        AddToPlaylistDialog(
            playlists = playlists,
            onPickFavorites = {
                viewModel.toggleFavorite(song.id)
                songForPlaylistPicker = null
            },
            onPickPlaylist = { playlistId ->
                viewModel.addSongToPlaylist(playlistId, song.id)
                songForPlaylistPicker = null
            },
            onCreatePlaylist = { name ->
                viewModel.createPlaylistAndAddSong(name, song.id)
                songForPlaylistPicker = null
            },
            onDismiss = { songForPlaylistPicker = null }
        )
    }

    if (songForDataDialog != null) {
        SongDataDialog(
            song = songForDataDialog!!,
            onDismiss = { songForDataDialog = null }
        )
    }
}

@Composable
private fun OnlineSearchResultRow(
    item: DiscoveryItem,
    onClick: () -> Unit,
    onDownloadClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ArcluneArtwork(
            artworkUri = item.artworkUrl?.let { android.net.Uri.parse(it) },
            contentDescription = null,
            modifier = Modifier.size(48.dp)
        )

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = ArcluneTheme.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = item.artist + if (!item.album.isNullOrBlank()) " • ${item.album}" else "",
                style = MaterialTheme.typography.bodyMedium,
                color = ArcluneTheme.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(top = 2.dp)
            ) {
                // Provider source badge
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(ArcluneTheme.colors.accent.copy(alpha = 0.15f))
                        .border(1.dp, ArcluneTheme.colors.accent.copy(alpha = 0.35f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 6.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = ProviderFormatter.format(item.provider),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = ArcluneTheme.colors.accent
                    )
                }
                if (item.durationMs > 0) {
                    Text(
                        text = "• ${com.arclune.core.util.TimeUtils.formatDuration(item.durationMs)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = ArcluneTheme.colors.textMuted
                    )
                }
            }
        }

        IconButton(
            onClick = onDownloadClick,
            modifier = Modifier.size(40.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Download,
                contentDescription = "Download ${item.title}",
                tint = ArcluneTheme.colors.textMuted,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

package com.arclune.ui.discover

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.BookmarkAdded
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.PlaylistAdd
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.key
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.arclune.core.util.TimeUtils
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.provider.ProviderFormatter
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import com.arclune.ui.components.CrimsonCard
import com.arclune.ui.components.CrimsonChip
import com.arclune.ui.components.AddToPlaylistDialog
import com.arclune.ui.components.AlbumItemRow
import com.arclune.ui.components.ArtistItemRow
import com.arclune.ui.components.CrimsonActionRow
import com.arclune.ui.components.CrimsonIconButton
import com.arclune.ui.components.EmptyState
import com.arclune.ui.components.PlaylistItemRow
import com.arclune.ui.components.SongItemRow
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.theme.ArcluneThemeVariant
import com.arclune.ui.theme.SketchAlbumHeroFrame

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverScreen(
    viewModel: DiscoverViewModel,
    modifier: Modifier = Modifier,
    currentPlayingSongId: String? = null,
    isPlaying: Boolean = false,
    onNavigateToPlaylistDetail: ((Long) -> Unit)? = null
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    var itemForDataDialog by remember { mutableStateOf<DiscoveryItem?>(null) }
    var playlistPickerItem by remember { mutableStateOf<DiscoveryItem?>(null) }
    val searchFocus = remember { FocusRequester() }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        // Transparent: shared atmospheric background (NavGraph root) shows through.
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        topBar = {
            // Compact centered DISCOVER header (design-sheet phone 2)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .height(48.dp)
                    .padding(horizontal = ArcluneTheme.spacing.medium),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Spacer(modifier = Modifier.size(36.dp))
                Text(
                    text = "DISCOVER",
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontSize = 15.sp,
                        letterSpacing = 1.2.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = ArcluneTheme.colors.textPrimary,
                    modifier = Modifier.weight(1f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    maxLines = 1
                )
                Spacer(modifier = Modifier.size(36.dp))
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .padding(innerPadding)
        ) {
            // Search input
            OutlinedTextField(
                value = uiState.query,
                onValueChange = viewModel::onQueryChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(searchFocus)
                    .padding(horizontal = ArcluneTheme.spacing.medium, vertical = ArcluneTheme.spacing.small),
                placeholder = {
                    Text(
                        text = "Search music",
                        color = ArcluneTheme.colors.textMuted,
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = null,
                        tint = ArcluneTheme.colors.textMuted
                    )
                },
                trailingIcon = {
                    if (uiState.query.isNotBlank()) {
                        IconButton(onClick = { viewModel.clearSearch() }) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Clear search",
                                tint = ArcluneTheme.colors.textMuted
                            )
                        }
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { viewModel.search() }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = ArcluneTheme.colors.secondaryBg,
                    unfocusedContainerColor = ArcluneTheme.colors.secondaryBg,
                    focusedBorderColor = ArcluneTheme.colors.accent,
                    unfocusedBorderColor = ArcluneTheme.colors.border,
                    focusedTextColor = ArcluneTheme.colors.textPrimary,
                    unfocusedTextColor = ArcluneTheme.colors.textPrimary,
                    cursorColor = ArcluneTheme.colors.accent
                ),
                shape = RoundedCornerShape(ArcluneTheme.cornerRadius.medium)
            )

            // Category filter chips row when searching or query entered
            if (uiState.hasSearched || uiState.query.isNotBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = ArcluneTheme.spacing.medium, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DiscoverCategoryFilter.entries.forEach { category ->
                        CrimsonChip(
                            text = category.label,
                            selected = uiState.selectedCategory == category,
                            onClick = { viewModel.selectCategory(category) }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(ArcluneTheme.spacing.small))

            // States
            when {
                uiState.isLoading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        DiscoverSearchLoading(
                            message = uiState.loadingMessage
                                ?: SearchLoadingMessages.MESSAGES.first(),
                            modifier = Modifier.padding(horizontal = ArcluneTheme.spacing.large)
                        )
                    }
                }

                uiState.errorMessage != null -> {
                    EmptyState(
                        icon = if (uiState.isOffline) Icons.Outlined.WifiOff else Icons.Outlined.Explore,
                        title = if (uiState.isOffline) "Offline" else "Something went wrong",
                        description = uiState.errorMessage ?: "Please try again.",
                        actionLabel = "Retry",
                        onAction = viewModel::retry
                    )
                }

                uiState.isEmpty -> {
                    EmptyState(
                        icon = Icons.Outlined.MusicNote,
                        title = "No results for \"${uiState.query.trim()}\"",
                        description = "Try a different search term or category. Results include your local library and online catalog."
                    )
                }

                uiState.isSuccess -> {
                    // Sheet hero: the currently previewing/featured item renders as the
                    // large artwork presentation above the result list.
                    val heroItem = uiState.previewingId?.let { previewing ->
                        uiState.visibleItems.find { it.identityKey == previewing }
                    }
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = ArcluneTheme.spacing.large),
                        verticalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
                        if (uiState.isOffline) {
                            item(key = "offline_banner") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 8.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(ArcluneTheme.colors.cardSurface)
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.WifiOff,
                                        contentDescription = null,
                                        tint = ArcluneTheme.colors.accent,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Offline Mode — displaying local library results",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = ArcluneTheme.colors.textSecondary
                                    )
                                }
                            }
                        }

                        // 1. In Your Library (Local Songs)
                        if (uiState.visibleLocalSongs.isNotEmpty()) {
                            item(key = "header_local_songs") {
                                SectionHeader(title = "IN YOUR LIBRARY", count = uiState.visibleLocalSongs.size)
                            }
                            items(
                                items = uiState.visibleLocalSongs,
                                key = { "local_song_${it.id.value}" }
                            ) { song ->
                                SongItemRow(
                                    song = song,
                                    onClick = { viewModel.playLocalSong(song) },
                                    isPlaying = isPlaying && currentPlayingSongId == song.id.value,
                                    isDownloaded = song.isDownloaded
                                )
                            }
                        }

                        // 2. Albums
                        if (uiState.visibleAlbums.isNotEmpty()) {
                            item(key = "header_albums") {
                                SectionHeader(title = "ALBUMS", count = uiState.visibleAlbums.size)
                            }
                            items(
                                items = uiState.visibleAlbums,
                                key = { "album_${it.id.value}" }
                            ) { album ->
                                AlbumItemRow(
                                    album = album,
                                    onClick = {}
                                )
                            }
                        }

                        // 3. Artists
                        if (uiState.visibleArtists.isNotEmpty()) {
                            item(key = "header_artists") {
                                SectionHeader(title = "ARTISTS", count = uiState.visibleArtists.size)
                            }
                            items(
                                items = uiState.visibleArtists,
                                key = { "artist_${it.id.value}" }
                            ) { artist ->
                                ArtistItemRow(
                                    artist = artist,
                                    onClick = {}
                                )
                            }
                        }

                        // 4. Playlists
                        if (uiState.visiblePlaylists.isNotEmpty()) {
                            item(key = "header_playlists") {
                                SectionHeader(title = "PLAYLISTS", count = uiState.visiblePlaylists.size)
                            }
                            items(
                                items = uiState.visiblePlaylists,
                                key = { "playlist_${it.id}" }
                            ) { playlist ->
                                PlaylistItemRow(
                                    playlist = playlist,
                                    onClick = { onNavigateToPlaylistDetail?.invoke(playlist.id) }
                                )
                            }
                        }

                        // 5. Online Catalog
                        if (uiState.visibleItems.isNotEmpty()) {
                            item(key = "header_online_catalog") {
                                SectionHeader(title = "ONLINE CATALOG", count = uiState.visibleItems.size)
                            }

                            if (heroItem != null) {
                                val heroKey = heroItem.identityKey
                                item(key = "hero:$heroKey") {
                                    DiscoverHero(
                                        item = heroItem,
                                        isSaved = uiState.savedIds.contains(heroKey) || uiState.savedIds.contains(heroItem.providerItemId),
                                        canSave = uiState.saveableIds.contains(heroKey),
                                        isDownloadable = uiState.downloadableIds.contains(heroKey),
                                        isEnqueued = uiState.enqueuedIds.contains(heroKey),
                                        hasFullPlayback = uiState.fullPlaybackIds.contains(heroKey),
                                        isPreviewing = true,
                                        onSaveClick = {
                                            if (uiState.savedIds.contains(heroKey) || uiState.savedIds.contains(heroItem.providerItemId)) {
                                                viewModel.removeSavedTrack(heroItem)
                                            } else {
                                                viewModel.saveTrack(heroItem)
                                            }
                                        },
                                        onPlayClick = {
                                            if (uiState.fullPlaybackIds.contains(heroKey)) {
                                                viewModel.playFull(heroItem)
                                            } else {
                                                viewModel.togglePreview(heroItem)
                                            }
                                        },
                                        onAddToPlaylistClick = { playlistPickerItem = heroItem },
                                        onDownloadClick = { viewModel.enqueue(heroItem) }
                                    )
                                }
                            }

                            items(items = uiState.visibleItems, key = { "${it.provider.lowercase()}:${it.providerItemId}" }) { item ->
                                val itemKey = item.identityKey
                                val isDownloadable = uiState.downloadableIds.contains(itemKey)
                                val isEnqueued = uiState.enqueuedIds.contains(itemKey)
                                val isPreviewing = uiState.previewingId == itemKey
                                val hasFullPlayback = uiState.fullPlaybackIds.contains(itemKey)
                                val isSaved = uiState.savedIds.contains(itemKey)
                                val canSave = uiState.saveableIds.contains(itemKey)
                                DiscoveryItemRow(
                                    item = item,
                                    isDownloadable = isDownloadable,
                                    isEnqueued = isEnqueued,
                                    isPreviewing = isPreviewing,
                                    hasFullPlayback = hasFullPlayback,
                                    isSaved = isSaved,
                                    canSave = canSave,
                                    onDownloadClick = { viewModel.enqueue(item) },
                                    onPreviewClick = { viewModel.togglePreview(item) },
                                    onFullPlayClick = { viewModel.playFull(item) },
                                    onSaveClick = { if (isSaved) viewModel.removeSavedTrack(item) else viewModel.saveTrack(item) },
                                    onAddToPlaylistClick = { playlistPickerItem = item },
                                    onLongClick = { itemForDataDialog = item }
                                )
                            }
                        }
                    }
                }


                uiState.isInitial -> {
                    DiscoverEditorialLanding(
                        onSelectCategory = { category ->
                            viewModel.onQueryChange(category)
                            viewModel.search()
                        }
                    )
                }
            }
        }

        if (playlistPickerItem != null) {
            val item = playlistPickerItem!!
            AddToPlaylistDialog(
                playlists = playlists,
                onPickFavorites = {
                    viewModel.favoriteTrack(item)
                    playlistPickerItem = null
                },
                onPickPlaylist = { playlistId ->
                    viewModel.addToPlaylist(playlistId, item)
                    playlistPickerItem = null
                },
                onCreatePlaylist = { name ->
                    viewModel.createPlaylistAndAdd(name, item)
                    playlistPickerItem = null
                },
                onDismiss = { playlistPickerItem = null }
            )
        }

        if (itemForDataDialog != null) {
            val item = itemForDataDialog!!
            AlertDialog(
                onDismissRequest = { itemForDataDialog = null },
                containerColor = ArcluneTheme.colors.secondaryBg,
                title = { Text("Track Details", color = ArcluneTheme.colors.textPrimary, style = MaterialTheme.typography.titleLarge) },
                text = {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DiscoveryDetailField("Title", item.title)
                        DiscoveryDetailField("Artist", item.artist)
                        DiscoveryDetailField("Album", item.album ?: "Unknown Album")
                        DiscoveryDetailField("Source", resolveDiscoveryItemSourceLabel(item))
                        DiscoveryDetailField("Provider", resolveDiscoveryItemProviderLabel(item))
                        DiscoveryDetailField("Duration", TimeUtils.formatDuration(item.durationMs))
                        if (!item.previewUrl.isNullOrBlank()) {
                            DiscoveryDetailField("Preview URL", item.previewUrl)
                        }
                        if (!item.licenseUrl.isNullOrBlank()) {
                            DiscoveryDetailField("License", item.licenseUrl)
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { itemForDataDialog = null }) {
                        Text("Close", color = ArcluneTheme.colors.accent)
                    }
                }
            )
        }
    }
}

fun resolveDiscoveryItemSourceLabel(item: DiscoveryItem): String = "Online Track"

fun resolveDiscoveryItemProviderLabel(item: DiscoveryItem): String = ProviderFormatter.format(item.provider)

@Composable
private fun DiscoveryDetailField(label: String, value: String) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = ArcluneTheme.colors.textMuted)
        Text(text = value, style = MaterialTheme.typography.bodyMedium, color = ArcluneTheme.colors.textPrimary)
    }
}

@Composable
private fun SectionHeader(title: String, count: Int) {
    Text(
        text = "$title ($count)",
        style = MaterialTheme.typography.labelMedium.copy(
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.1.sp
        ),
        color = ArcluneTheme.colors.accent,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
    )
}

/**
 * Editorial Discover Landing: Curated genre browsing and open discovery collections.
 */
@Composable
private fun DiscoverEditorialLanding(
    onSelectCategory: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val genres: List<Pair<String, Color>> = remember {
        listOf(
            "Lo-Fi" to Color(0xFF6B3A44),
            "Electronic" to Color(0xFF2C3E50),
            "Classical" to Color(0xFF4A3B32),
            "Ambient" to Color(0xFF2E4057),
            "Jazz" to Color(0xFF5D4037),
            "Hip-Hop" to Color(0xFF3E2723),
            "Rock" to Color(0xFF5C2C35),
            "Indie" to Color(0xFF34495E),
            "Piano" to Color(0xFF37474F),
            "Synthwave" to Color(0xFF4A235A)
        )
    }

    val collections = remember {
        listOf(
            "Jamendo Spotlight" to "Independent and open-licensed discoveries",
            "Archive.org Classics" to "Historical audio & live community archives",
            "ccMixter Remixes" to "Collaborative remix community gems"
        )
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item(key = "landing_header") {
            Column {
                Text(
                    text = "Explore Music",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = ArcluneTheme.colors.textPrimary
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Search across open-music providers and discover curated soundscapes.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ArcluneTheme.colors.textSecondary
                )
            }
        }

        item(key = "genres_header") {
            Text(
                text = "Browse by Genre",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = ArcluneTheme.colors.textPrimary
            )
        }

        item(key = "genres_grid") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                genres.chunked(2).forEach { rowPair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowPair.forEach { (genre, baseColor) ->
                            CrimsonCard(
                                onClick = { onSelectCategory(genre) },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(72.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.horizontalGradient(
                                                listOf(
                                                    baseColor.copy(alpha = 0.5f),
                                                    ArcluneTheme.colors.cardSurface
                                                )
                                            )
                                        )
                                        .padding(14.dp),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    Text(
                                        text = genre,
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        color = ArcluneTheme.colors.textPrimary
                                    )
                                }
                            }
                        }
                        if (rowPair.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        item(key = "collections_header") {
            Text(
                text = "Curated Collections",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = ArcluneTheme.colors.textPrimary
            )
        }

        items(collections, key = { it.first }) { (title, subtitle) ->
            CrimsonCard(
                onClick = { onSelectCategory(title) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = ArcluneTheme.colors.textPrimary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = ArcluneTheme.colors.textSecondary
                        )
                    }
                    Icon(
                        imageVector = Icons.Outlined.Explore,
                        contentDescription = null,
                        tint = ArcluneTheme.colors.accent,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DiscoveryItemRow(
    item: DiscoveryItem,
    isDownloadable: Boolean = false,
    isEnqueued: Boolean = false,
    isPreviewing: Boolean = false,
    hasFullPlayback: Boolean = false,
    isSaved: Boolean = false,
    canSave: Boolean = true,
    onDownloadClick: () -> Unit = {},
    onPreviewClick: () -> Unit = {},
    onFullPlayClick: () -> Unit = {},
    onSaveClick: () -> Unit = {},
    onAddToPlaylistClick: () -> Unit = {},
    onLongClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = {
                    if (hasFullPlayback) onFullPlayClick() else onPreviewClick()
                },
                onLongClick = onLongClick
            )
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Animated artwork thumbnail with scroll reveal
        DiscoverArtworkThumbnail(item = item)

        Spacer(modifier = Modifier.width(ArcluneTheme.spacing.medium))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleMedium,
                color = if (isPreviewing) ArcluneTheme.colors.accent else ArcluneTheme.colors.textPrimary,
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
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Online badge — capability distinction only, no provider names:
                // ▶ PLAY for authorized full-track playback,
                // ▶ PREVIEW for preview-only items.
                val badgeText = when {
                    isPreviewing -> "▶ PREVIEW"
                    hasFullPlayback -> "▶ PLAY"
                    item.previewUrl != null -> "▶ PREVIEW"
                    else -> "ONLINE"
                }
                Surface(
                    shape = RoundedCornerShape(ArcluneTheme.cornerRadius.pill),
                    color = if (isPreviewing) ArcluneTheme.colors.accent.copy(alpha = 0.12f) else ArcluneTheme.colors.secondaryBg,
                    border = BorderStroke(0.5.dp, if (isPreviewing) ArcluneTheme.colors.accent.copy(alpha = 0.4f) else ArcluneTheme.colors.border)
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.sp),
                        color = if (isPreviewing) ArcluneTheme.colors.accent else ArcluneTheme.colors.textMuted,
                        letterSpacing = 0.8.sp,
                        fontWeight = if (isPreviewing) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                if (item.durationMs > 0) {
                    Text(
                        text = TimeUtils.formatDuration(item.durationMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = ArcluneTheme.colors.textMuted
                    )
                }
            }
        }

// Action buttons — full play (if authorized), preview (if previewUrl available), download (if authorized), and save
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // Full playback button — authorized full track
                if (hasFullPlayback) {
                    IconButton(
                        onClick = onFullPlayClick,
                        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PlayArrow,
                            contentDescription = "Play ${item.title}",
                            tint = ArcluneTheme.colors.accent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // Preview play/stop button — iTunes 30s authorized preview
                if (item.previewUrl != null && !hasFullPlayback) {
                    IconButton(
                        onClick = onPreviewClick,
                        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).size(36.dp)
                    ) {
                        Icon(
                            imageVector = if (isPreviewing) Icons.Outlined.Stop else Icons.Outlined.PlayArrow,
                            contentDescription = if (isPreviewing) "Stop preview of ${item.title}" else "Preview ${item.title}",
                            tint = if (isPreviewing) ArcluneTheme.colors.accent else ArcluneTheme.colors.textSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // Download affordance — only if authorized
                if (isDownloadable) {
                    if (isEnqueued) {
                        Text(
                            text = "Queued",
                            style = MaterialTheme.typography.labelSmall,
                            color = ArcluneTheme.colors.accent,
                            modifier = Modifier.padding(start = 8.dp)
                        )
                    } else {
                        IconButton(
                            onClick = onDownloadClick,
                            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CloudDownload,
                                contentDescription = "Download ${item.title}",
                                tint = ArcluneTheme.colors.accent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                // Save/Unsave button — only for items a registered provider can persist
                if (canSave) {
                    IconButton(
                        onClick = onSaveClick,
                        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).size(36.dp)
                    ) {
                        Icon(
                            imageVector = if (isSaved) Icons.Outlined.BookmarkAdded else Icons.Outlined.Bookmark,
                            contentDescription = if (isSaved) "Remove ${item.title} from library" else "Save ${item.title} to library",
                            tint = if (isSaved) ArcluneTheme.colors.accent else ArcluneTheme.colors.textSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    // Add to Playlist — persists the item (stable provider identity)
                    // and inserts into the chosen playlist/Favorites. No download required.
                    IconButton(
                        onClick = onAddToPlaylistClick,
                        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PlaylistAdd,
                            contentDescription = "Add ${item.title} to playlist",
                            tint = ArcluneTheme.colors.textSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
    }
}

/**
 * Shared, provider-neutral animated artwork thumbnail for Discover item rows.
 *
 * Implements the universal artwork scroll reveal animation:
 * - Subtle scale & alpha reveal as items enter the viewport during scrolling.
 * - Keyed on [item.providerItemId] so scrolling back and forth does not re-trigger or flicker.
 * - Respects [ArcluneTheme.isReducedMotion] (static appearance when reduced motion is requested).
 * - Rendered inside [Modifier.graphicsLayer] to execute strictly in the draw phase, preventing
 *   unnecessary recompositions or list scroll jank.
 * - Graceful fallback to [Icons.Outlined.MusicNote] on loading, network error, or missing artwork.
 */
@Composable
fun DiscoverArtworkThumbnail(
    item: DiscoveryItem,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isReduced = ArcluneTheme.isReducedMotion
    val itemIdentityKey = "${item.provider.lowercase()}:${item.providerItemId}"
    var entered by remember(itemIdentityKey) { mutableStateOf(isReduced) }

    LaunchedEffect(itemIdentityKey) {
        if (!isReduced) {
            entered = true
        }
    }

    val alpha by animateFloatAsState(
        targetValue = if (entered || isReduced) 1f else 0f,
        animationSpec = if (isReduced) tween(0) else ArcluneTheme.motion.enter,
        label = "discoverArtworkAlpha"
    )

    val scale by animateFloatAsState(
        targetValue = if (entered || isReduced) 1f else 0.88f,
        animationSpec = if (isReduced) tween(0) else ArcluneTheme.motion.springArtwork,
        label = "discoverArtworkScale"
    )

    val artworkModel: Any? = remember(item.provider.lowercase(), item.providerItemId, item.artworkUrl) {
        val rawUrl = item.artworkUrl?.takeIf { it.isNotBlank() }
        if (rawUrl != null) {
            rawUrl
        } else {
            val localCover = java.io.File(context.filesDir, "covers/${item.providerItemId}.jpg")
            if (localCover.exists() && localCover.isFile && localCover.length() > 0) {
                localCover
            } else {
                null
            }
        }
    }

    val imageKey = "${item.provider.lowercase()}:${item.providerItemId}:${item.artworkUrl.orEmpty()}"

    Box(
        modifier = modifier
            .size(48.dp)
            .graphicsLayer {
                this.alpha = alpha
                scaleX = scale
                scaleY = scale
                shape = RoundedCornerShape(8.dp)
                clip = true
            }
            .background(ArcluneTheme.colors.secondaryBg),
        contentAlignment = Alignment.Center
    ) {
        key(imageKey) {
            if (artworkModel != null) {
                SubcomposeAsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(artworkModel)
                        .memoryCacheKey(imageKey)
                        .diskCacheKey(imageKey)
                        .crossfade(200)
                        .build(),
                    contentDescription = "${item.title} artwork",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    loading = {
                        Icon(
                            imageVector = Icons.Outlined.MusicNote,
                            contentDescription = null,
                            tint = ArcluneTheme.colors.textMuted,
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    error = {
                        Icon(
                            imageVector = Icons.Outlined.MusicNote,
                            contentDescription = null,
                            tint = ArcluneTheme.colors.textMuted,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                )
            } else {
                Icon(
                    imageVector = Icons.Outlined.MusicNote,
                    contentDescription = null,
                    tint = ArcluneTheme.colors.textMuted,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

/**
 * Design-sheet Discover hero (phone 2): large centered artwork, title/artist,
 * compact favorite/play/download actions, provider identity caption, and the
 * full-width Playlist/Add + Download rows. All actions reuse the existing
 * ViewModel callbacks (save, preview/full play, enqueue download).
 */
@Composable
private fun DiscoverHero(
    item: DiscoveryItem,
    isSaved: Boolean,
    canSave: Boolean,
    isDownloadable: Boolean,
    isEnqueued: Boolean,
    hasFullPlayback: Boolean,
    isPreviewing: Boolean,
    onSaveClick: () -> Unit,
    onPlayClick: () -> Unit,
    onDownloadClick: () -> Unit,
    onAddToPlaylistClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Hero artwork (capped so results stay usable while previewing).
        // Sketch mounts the print in the approved torn-paper raster (paper
        // carries its own edges: no clip, no tonal wash behind it).
        val isSketchHero = ArcluneTheme.config.variant == ArcluneThemeVariant.SKETCH
        Box(
            modifier = Modifier
                .fillMaxWidth(0.62f)
                .aspectRatio(1f)
                .then(
                    if (isSketchHero) Modifier
                    else Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(ArcluneTheme.colors.secondaryBg)
                ),
            contentAlignment = Alignment.Center
        ) {
            val context = LocalContext.current
            val artworkModel: Any? = remember(item.provider.lowercase(), item.providerItemId, item.artworkUrl) {
                val rawUrl = item.artworkUrl?.takeIf { it.isNotBlank() }
                if (rawUrl != null) {
                    rawUrl
                } else {
                    val localCover = java.io.File(context.filesDir, "covers/${item.providerItemId}.jpg")
                    if (localCover.exists() && localCover.isFile && localCover.length() > 0) {
                        localCover
                    } else {
                        null
                    }
                }
            }
            val heroImageKey = "${item.provider.lowercase()}:${item.providerItemId}:${item.artworkUrl.orEmpty()}"
            key(heroImageKey) {
                if (artworkModel != null) {
                    if (isSketchHero) {
                        // Mounted print: artwork shows through the transparent
                        // opening of the approved torn-paper raster.
                        SketchAlbumHeroFrame(
                            modifier = Modifier.fillMaxSize()
                        ) {
                            SubcomposeAsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(artworkModel)
                                    .memoryCacheKey(heroImageKey)
                                    .diskCacheKey(heroImageKey)
                                    .crossfade(true)
                                    .build(),
                                contentDescription = "${item.title} artwork",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                                loading = {
                                    Icon(
                                        imageVector = Icons.Outlined.MusicNote,
                                        contentDescription = null,
                                        tint = ArcluneTheme.colors.textMuted,
                                        modifier = Modifier.size(40.dp)
                                    )
                                },
                                error = {
                                    Icon(
                                        imageVector = Icons.Outlined.MusicNote,
                                        contentDescription = null,
                                        tint = ArcluneTheme.colors.textMuted,
                                        modifier = Modifier.size(40.dp)
                                    )
                                }
                            )
                        }
                    } else {
                        SubcomposeAsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(artworkModel)
                                .memoryCacheKey(heroImageKey)
                                .diskCacheKey(heroImageKey)
                                .crossfade(true)
                                .build(),
                            contentDescription = "${item.title} artwork",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                            loading = {
                                Icon(
                                    imageVector = Icons.Outlined.MusicNote,
                                    contentDescription = null,
                                    tint = ArcluneTheme.colors.textMuted,
                                    modifier = Modifier.size(40.dp)
                                )
                            },
                            error = {
                                Icon(
                                    imageVector = Icons.Outlined.MusicNote,
                                    contentDescription = null,
                                    tint = ArcluneTheme.colors.textMuted,
                                    modifier = Modifier.size(40.dp)
                                )
                            }
                        )
                    }
                } else {
                    Icon(
                        imageVector = Icons.Outlined.MusicNote,
                        contentDescription = null,
                        tint = ArcluneTheme.colors.textMuted,
                        modifier = Modifier.size(40.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = item.title,
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold),
            color = ArcluneTheme.colors.textPrimary,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = item.artist,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
            color = ArcluneTheme.colors.textSecondary,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        // Capability caption — what the user can do, not who provides it.
        val capability = when {
            hasFullPlayback -> "FULL PLAYBACK"
            item.previewUrl != null -> "PREVIEW"
            else -> "ONLINE"
        }
        Text(
            text = capability,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, letterSpacing = 0.8.sp),
            color = ArcluneTheme.colors.textMuted,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Compact action row: favorite / play / download
        Row(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (canSave) {
                CrimsonIconButton(
                    onClick = onSaveClick,
                    icon = if (isSaved) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                    contentDescription = if (isSaved) "Remove from library" else "Save to library",
                    tint = if (isSaved) ArcluneTheme.colors.accent else ArcluneTheme.colors.textPrimary,
                    size = 40.dp,
                    iconSize = 20.dp
                )
            }
            CrimsonIconButton(
                onClick = onPlayClick,
                icon = if (isPreviewing && !hasFullPlayback) Icons.Outlined.Stop else Icons.Outlined.PlayArrow,
                contentDescription = "Play",
                tint = ArcluneTheme.colors.accent,
                size = 44.dp,
                iconSize = 22.dp
            )
            if (isDownloadable) {
                if (isEnqueued) {
                    Text(
                        text = "Queued",
                        style = MaterialTheme.typography.labelSmall,
                        color = ArcluneTheme.colors.accent
                    )
                } else {
                    CrimsonIconButton(
                        onClick = onDownloadClick,
                        icon = Icons.Outlined.CloudDownload,
                        contentDescription = "Download",
                        tint = ArcluneTheme.colors.textPrimary,
                        size = 40.dp,
                        iconSize = 20.dp
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Playlist/Add row — opens the shared chooser (Favorites + user
        // playlists + create). Real playlist membership; no download required.
        // Library-save (bookmark) remains on the compact favorite action above.
        CrimsonActionRow(
            onClick = onAddToPlaylistClick,
            icon = Icons.Outlined.PlaylistAdd,
            label = "Playlist/Add",
            trailingText = if (isSaved) "Saved" else null
        )

        Spacer(modifier = Modifier.height(8.dp))

        // Download row — real enqueue behavior; shown only when authorized.
        if (isDownloadable) {
            CrimsonActionRow(
                onClick = onDownloadClick,
                icon = Icons.Outlined.CloudDownload,
                label = "Download",
                trailingText = if (isEnqueued) "Queued" else null
            )
        }
    }
}

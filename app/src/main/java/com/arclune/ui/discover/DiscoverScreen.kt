package com.arclune.ui.discover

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.BookmarkAdded
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.PlaylistAdd
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import com.arclune.ui.components.ArcluneDropdownMenu
import com.arclune.ui.components.CrimsonActionRow
import com.arclune.ui.components.CrimsonIconButton
import com.arclune.ui.components.EmptyState
import com.arclune.ui.theme.ArcluneTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverScreen(
    viewModel: DiscoverViewModel,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var itemForDataDialog by remember { mutableStateOf<DiscoveryItem?>(null) }
    val searchFocus = remember { FocusRequester() }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = ArcluneTheme.colors.primaryBg,
        topBar = {
            // Compact centered DISCOVER header (design-sheet phone 2)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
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
                        text = "Search online catalog",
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

            // Provider filter — applied locally against the composite result set.
            var providerFilterExpanded by remember { mutableStateOf(false) }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = ArcluneTheme.spacing.medium, vertical = ArcluneTheme.spacing.small),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(ArcluneTheme.spacing.small)
            ) {
                Box {
                    Surface(
                        onClick = { providerFilterExpanded = true },
                        shape = RoundedCornerShape(ArcluneTheme.cornerRadius.pill),
                        color = ArcluneTheme.colors.secondaryBg,
                        border = BorderStroke(0.5.dp, ArcluneTheme.colors.border),
                        modifier = Modifier.semantics {
                            contentDescription = "Provider filter: ${uiState.selectedProvider.label}"
                        }
                    ) {
                        Row(
                            modifier = Modifier.padding(
                                horizontal = ArcluneTheme.spacing.medium,
                                vertical = 6.dp
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ArrowDropDown,
                                contentDescription = null,
                                tint = ArcluneTheme.colors.accent,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = uiState.selectedProvider.label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 9.sp,
                                    letterSpacing = 0.8.sp
                                ),
                                color = ArcluneTheme.colors.textPrimary
                            )
                        }
                    }
                    ArcluneDropdownMenu(
                        expanded = providerFilterExpanded,
                        onDismissRequest = { providerFilterExpanded = false },
                        widthMin = 180.dp,
                        widthMax = 280.dp
                    ) {
                        viewModel.providerFilters.forEach { filter ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = filter.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (filter == uiState.selectedProvider) ArcluneTheme.colors.accent else ArcluneTheme.colors.textPrimary,
                                        fontWeight = if (filter == uiState.selectedProvider) FontWeight.Medium else FontWeight.Normal
                                    )
                                },
                                onClick = {
                                    viewModel.onProviderFilterChange(filter)
                                    providerFilterExpanded = false
                                },
                                leadingIcon = {
                                    if (filter == uiState.selectedProvider) {
                                        Icon(
                                            imageVector = Icons.Outlined.Check,
                                            contentDescription = "Selected",
                                            tint = ArcluneTheme.colors.accent,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            )
                        }
                    }
                }
            }

            // Provider badge
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = ArcluneTheme.spacing.medium),
                horizontalArrangement = Arrangement.End
            ) {
                Text(
                    text = "All authorized catalogs • JioSaavn · Jamendo · iTunes · Internet Archive · Musopen · ccMixter · Openverse",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                    color = ArcluneTheme.colors.textMuted,
                    letterSpacing = 0.8.sp
                )
            }

            Spacer(modifier = Modifier.height(ArcluneTheme.spacing.small))

            // States
            when {
                uiState.isLoading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(
                                color = ArcluneTheme.colors.accent,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(32.dp)
                            )
                            Spacer(modifier = Modifier.height(ArcluneTheme.spacing.small))
                            Text(
                                text = "Searching \"${uiState.query.trim()}\"…",
                                style = MaterialTheme.typography.bodySmall,
                                color = ArcluneTheme.colors.textMuted
                            )
                        }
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
                    val activeFilter = uiState.selectedProvider
                    val filterPrefix =
                        if (activeFilter.providerId == null) "" else " ${activeFilter.label} "
                    EmptyState(
                        icon = Icons.Outlined.MusicNote,
                        title = "No$filterPrefix results for \"${uiState.query.trim()}\"",
                        description = "Try a different term or provider. Results are from an authorized online provider and are not yet in your local library."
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
                                    onDownloadClick = { viewModel.enqueue(heroItem) }
                                )
                            }
                        }
                        items(items = uiState.visibleItems, key = { "${it.provider}:${it.providerItemId}" }) { item ->
                            val itemKey = "${item.provider}:${item.providerItemId}"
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
                                onLongClick = { itemForDataDialog = item }
                            )
                        }
                    }
                }


                uiState.isInitial -> {
                    // Landing state: real provider catalogs as browsable entry
                    // points (no fabricated popularity). Tapping a provider
                    // scopes the existing filter and focuses the search field.
                    DiscoverLanding(
                        filters = viewModel.providerFilters.filter { it.providerId != null },
                        selectedProvider = uiState.selectedProvider,
                        onProviderSelect = { filter ->
                            viewModel.onProviderFilterChange(filter)
                            searchFocus.requestFocus()
                        }
                    )
                }
            }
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
                        DiscoveryDetailField("Source / Provider", item.provider.uppercase())
                        DiscoveryDetailField("Provider Item ID", item.providerItemId)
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

@Composable
private fun DiscoveryDetailField(label: String, value: String) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = ArcluneTheme.colors.textMuted)
        Text(text = value, style = MaterialTheme.typography.bodyMedium, color = ArcluneTheme.colors.textPrimary)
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
        // Artwork with Coil, fallback to placeholder
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(ArcluneTheme.colors.secondaryBg),
            contentAlignment = Alignment.Center
        ) {
            val context = LocalContext.current
            val localCover = java.io.File(context.filesDir, "covers/${item.providerItemId}.jpg")
            val artworkModel: Any? = if (localCover.exists() && localCover.isFile && localCover.length() > 0) {
                localCover
            } else {
                item.artworkUrl
            }
            if (artworkModel != null) {
                SubcomposeAsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(artworkModel)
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
                // Online badge — keeps capability distinction visible:
                // ▶ PLAY for authorized full-track playback (e.g. Jamendo),
                // ▶ PREVIEW for preview-only items (e.g. iTunes).
                val badgeText = when {
                    isPreviewing -> "▶ PREVIEW"
                    hasFullPlayback -> "▶ PLAY • ${item.provider.uppercase()}"
                    item.previewUrl != null -> "▶ PREVIEW • ${item.provider.uppercase()}"
                    else -> "ONLINE • ${item.provider.uppercase()}"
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
                        modifier = Modifier.size(36.dp)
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
                        modifier = Modifier.size(36.dp)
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
                            modifier = Modifier.size(36.dp)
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
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = if (isSaved) Icons.Outlined.BookmarkAdded else Icons.Outlined.Bookmark,
                            contentDescription = if (isSaved) "Remove ${item.title} from library" else "Save ${item.title} to library",
                            tint = if (isSaved) ArcluneTheme.colors.accent else ArcluneTheme.colors.textSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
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
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Hero artwork (capped so results stay usable while previewing)
        Box(
            modifier = Modifier
                .fillMaxWidth(0.62f)
                .aspectRatio(1f)
                .clip(RoundedCornerShape(16.dp))
                .background(ArcluneTheme.colors.secondaryBg),
            contentAlignment = Alignment.Center
        ) {
            val context = LocalContext.current
            val localCover = java.io.File(context.filesDir, "covers/${item.providerItemId}.jpg")
            val artworkModel: Any? = if (localCover.exists() && localCover.isFile && localCover.length() > 0) {
                localCover
            } else {
                item.artworkUrl
            }
            if (artworkModel != null) {
                SubcomposeAsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(artworkModel)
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
            } else {
                Icon(
                    imageVector = Icons.Outlined.MusicNote,
                    contentDescription = null,
                    tint = ArcluneTheme.colors.textMuted,
                    modifier = Modifier.size(40.dp)
                )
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

        // Provider identity caption
        val capability = when {
            hasFullPlayback -> "FULL PLAYBACK"
            item.previewUrl != null -> "PREVIEW"
            else -> "ONLINE"
        }
        Text(
            text = "${item.provider.uppercase()} • $capability",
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

        // Playlist/Add row — persists the item into the library (Bookmarks).
        CrimsonActionRow(
            onClick = onSaveClick,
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

/**
 * Discover landing / idle state (no fabricated popularity).
 *
 * Sections are built only from real data: the registered provider
 * catalogs ([DiscoverViewModel.providerFilters]) as actionable chips
 * that scope the existing search filter, plus an honest explainer.
 * "Popular" / "Recent searches" are intentionally absent — that data
 * does not exist in the codebase and will not be invented.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DiscoverLanding(
    filters: List<DiscoverProviderFilter>,
    selectedProvider: DiscoverProviderFilter,
    onProviderSelect: (DiscoverProviderFilter) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Browse providers",
            style = MaterialTheme.typography.titleSmall.copy(
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            ),
            color = ArcluneTheme.colors.textPrimary
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            filters.forEach { filter ->
                val selected = filter == selectedProvider
                val bgColor = if (selected) ArcluneTheme.colors.accent.copy(alpha = 0.2f)
                else ArcluneTheme.colors.secondaryBg
                val borderColor = if (selected) ArcluneTheme.colors.accent
                else ArcluneTheme.colors.border
                androidx.compose.material3.Surface(
                    onClick = { onProviderSelect(filter) },
                    shape = RoundedCornerShape(20.dp),
                    color = bgColor,
                    border = BorderStroke(1.dp, borderColor)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (selected) {
                            Icon(
                                imageVector = Icons.Outlined.Check,
                                contentDescription = null,
                                tint = ArcluneTheme.colors.accent,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        Text(
                            text = filter.label,
                            style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
                            color = if (selected) ArcluneTheme.colors.accent else ArcluneTheme.colors.textPrimary,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                        )
                    }
                }
            }
        }
        Text(
            text = "Pick a catalog to scope your search, then type above. Results are online previews from authorized catalogs — your local library stays fully offline.",
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
            color = ArcluneTheme.colors.textMuted
        )
    }
}

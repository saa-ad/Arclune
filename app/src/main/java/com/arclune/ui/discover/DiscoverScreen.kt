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
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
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

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = ArcluneTheme.colors.primaryBg,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Discover",
                        style = MaterialTheme.typography.displayLarge,
                        color = ArcluneTheme.colors.textPrimary,
                        fontWeight = FontWeight.Light
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = ArcluneTheme.colors.primaryBg
                )
            )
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
                    DropdownMenu(
                        expanded = providerFilterExpanded,
                        onDismissRequest = { providerFilterExpanded = false },
                        modifier = Modifier.widthIn(min = 180.dp)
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
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = ArcluneTheme.spacing.large),
                        verticalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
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
                    EmptyState(
                        icon = Icons.Outlined.Explore,
                        title = "Discover Music",
                        description = "Search an authorized online catalog. Results are online previews — your local library remains fully offline. Tap search to begin.",
                        actionLabel = null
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
            .padding(horizontal = ArcluneTheme.spacing.medium, vertical = ArcluneTheme.spacing.small),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Artwork with Coil, fallback to placeholder
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(ArcluneTheme.cornerRadius.medium))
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

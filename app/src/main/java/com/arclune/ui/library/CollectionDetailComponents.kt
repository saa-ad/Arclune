package com.arclune.ui.library

import android.net.Uri
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import coil.size.Scale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.ui.components.AddToPlaylistDialog
import com.arclune.ui.components.ArcluneButton
import com.arclune.ui.components.ButtonSize
import com.arclune.ui.components.ButtonVariant
import com.arclune.ui.components.CrimsonDialogShell
import com.arclune.ui.components.CrimsonHairline
import com.arclune.ui.components.CrimsonIconButton
import com.arclune.ui.components.SongContextMenuDialog
import com.arclune.ui.components.SongDataDialog
import com.arclune.ui.components.SongListSkeleton
import com.arclune.ui.components.crimsonShimmer
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.theme.ReducedMotionPolicy

@Immutable
internal data class CollectionDetailLayoutMetrics(
    val effectiveMaxWidth: Dp,
    val horizontalPadding: Dp,
    val useHorizontalHero: Boolean,
    val compactButtons: Boolean,
    val albumArtworkSize: Dp,
    val artistAvatarSize: Dp,
    val albumShelfCardWidth: Dp
)

@Composable
internal fun rememberCollectionDetailLayoutMetrics(): CollectionDetailLayoutMetrics {
    val adaptiveLayout = ArcluneTheme.adaptiveLayout
    val configuration = LocalConfiguration.current
    val screenWidthDp = configuration.screenWidthDp
    val screenHeightDp = configuration.screenHeightDp

    return remember(adaptiveLayout, screenWidthDp, screenHeightDp) {
        val effectiveMaxWidth = when {
            adaptiveLayout.contentMaxWidth != Dp.Unspecified -> adaptiveLayout.contentMaxWidth
            screenWidthDp >= 840 -> 720.dp
            screenWidthDp >= 600 -> 560.dp
            else -> Dp.Unspecified
        }
        val useHorizontalHero = adaptiveLayout.isLandscape || adaptiveLayout.isTablet || screenWidthDp >= 600
        val isCompactLandscape = adaptiveLayout.isLandscape && screenHeightDp < 500
        val isTabletWidth = screenWidthDp >= 840
        val albumArtworkSize = when {
            !useHorizontalHero -> 232.dp
            isCompactLandscape -> 120.dp
            isTabletWidth -> 216.dp
            else -> 180.dp
        }
        val artistAvatarSize = when {
            !useHorizontalHero -> 156.dp
            isCompactLandscape -> 104.dp
            isTabletWidth -> 168.dp
            else -> 140.dp
        }
        val albumShelfCardWidth = if (isTabletWidth) 164.dp else 148.dp

        CollectionDetailLayoutMetrics(
            effectiveMaxWidth = effectiveMaxWidth,
            horizontalPadding = adaptiveLayout.horizontalPadding,
            useHorizontalHero = useHorizontalHero,
            compactButtons = isCompactLandscape,
            albumArtworkSize = albumArtworkSize,
            artistAvatarSize = artistAvatarSize,
            albumShelfCardWidth = albumShelfCardWidth
        )
    }
}

internal fun Modifier.collectionDetailMaxWidth(maxWidth: Dp): Modifier =
    if (maxWidth != Dp.Unspecified) widthIn(max = maxWidth) else this

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CollectionDetailTopBar(
    title: String,
    showTitle: Boolean,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    collapseProgress: Float = if (showTitle) 1f else 0f,
    collapseMotionProvider: (() -> ReducedMotionPolicy.HeroCollapseMotionState)? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val isReducedMotion = ArcluneTheme.isReducedMotion
    val barSurfaceColor = ArcluneTheme.colors.primaryBg
    val hairlineColor = ArcluneTheme.colors.border

    if (collapseMotionProvider != null) {
        // Draw-phase / graphicsLayer path: zero recompositions per scroll pixel.
        fun resolveBarAlpha(): Float {
            val state = collapseMotionProvider()
            return if (isReducedMotion) {
                if (state.showStickyBar) 1f else 0f
            } else {
                ((state.progress.coerceIn(0f, 1f) - 0.50f) / 0.42f).coerceIn(0f, 1f)
            }
        }
        fun resolveTitleAlpha(): Float {
            val state = collapseMotionProvider()
            return if (isReducedMotion) {
                if (state.showStickyBar) 1f else 0f
            } else {
                ((state.progress.coerceIn(0f, 1f) - 0.68f) / 0.28f).coerceIn(0f, 1f)
            }
        }
        Column(
            modifier = modifier
                .fillMaxWidth()
                .drawBehind {
                    val alpha = resolveBarAlpha()
                    if (alpha > 0.01f) {
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    barSurfaceColor.copy(alpha = 0.90f * alpha),
                                    barSurfaceColor.copy(alpha = 0.72f * alpha),
                                    Color.Transparent
                                )
                            )
                        )
                        val strokePx = 1.dp.toPx()
                        drawRect(
                            color = hairlineColor.copy(alpha = 0.26f * alpha),
                            topLeft = Offset(0f, size.height - strokePx),
                            size = Size(size.width, strokePx)
                        )
                    }
                }
        ) {
            TopAppBar(
                title = {
                    if (title.isNotBlank()) {
                        Text(
                            text = title,
                            color = ArcluneTheme.colors.textPrimary,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.graphicsLayer { alpha = resolveTitleAlpha() }
                        )
                    }
                },
                navigationIcon = {
                    CrimsonIconButton(
                        onClick = onBack,
                        icon = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Back",
                        size = 48.dp,
                        iconSize = 22.dp,
                        modifier = Modifier.padding(start = 4.dp)
                    )
                },
                actions = actions,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent
                )
            )
        }
        return
    }

    val clampedProgress = collapseProgress.coerceIn(0f, 1f)
    // Smooth progressive transition coupled directly to hero collapse so the top bar
    // emerges organically out of the artwork backdrop with no hard color seam or snap.
    val targetBarAlpha = when {
        isReducedMotion -> if (showTitle) 1f else 0f
        else -> ((clampedProgress - 0.50f) / 0.42f).coerceIn(0f, 1f)
    }
    val targetTitleAlpha = when {
        isReducedMotion -> if (showTitle) 1f else 0f
        else -> ((clampedProgress - 0.68f) / 0.28f).coerceIn(0f, 1f)
    }
    val barAlpha by animateFloatAsState(
        targetValue = targetBarAlpha,
        animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 80, easing = FastOutSlowInEasing),
        label = "collectionTopBarAlpha"
    )
    val titleAlpha by animateFloatAsState(
        targetValue = targetTitleAlpha,
        animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 80, easing = FastOutSlowInEasing),
        label = "collectionTopBarTitleAlpha"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        barSurfaceColor.copy(alpha = 0.94f * barAlpha),
                        barSurfaceColor.copy(alpha = 0.86f * barAlpha)
                    )
                )
            )
    ) {
        TopAppBar(
            title = {
                if (title.isNotBlank() && (showTitle || titleAlpha > 0.02f)) {
                    Text(
                        text = title,
                        color = ArcluneTheme.colors.textPrimary,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.graphicsLayer { alpha = titleAlpha }
                    )
                }
            },
            navigationIcon = {
                CrimsonIconButton(
                    onClick = onBack,
                    icon = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "Back",
                    size = 48.dp,
                    iconSize = 22.dp,
                    modifier = Modifier.padding(start = 4.dp)
                )
            },
            actions = actions,
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = Color.Transparent
            )
        )
        if (barAlpha > 0.04f) {
            CrimsonHairline(
                color = hairlineColor.copy(alpha = 0.35f * barAlpha)
            )
        }
    }
}

@Composable
internal fun CollectionDetailCenteredBox(
    paddingValues: PaddingValues,
    maxWidth: Dp,
    modifier: Modifier = Modifier,
    applyTopPadding: Boolean = true,
    content: @Composable () -> Unit
) {
    val appliedPadding = if (applyTopPadding) {
        paddingValues
    } else {
        PaddingValues(bottom = paddingValues.calculateBottomPadding())
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(appliedPadding),
        contentAlignment = Alignment.TopCenter
    ) {
        Box(
            modifier = Modifier
                .collectionDetailMaxWidth(maxWidth)
                .fillMaxSize()
        ) {
            content()
        }
    }
}

@Composable
internal fun CollectionDetailPlayShuffleRow(
    enabled: Boolean,
    compact: Boolean,
    onPlayAll: () -> Unit,
    onShuffleAll: () -> Unit,
    modifier: Modifier = Modifier,
    centered: Boolean = false
) {
    val buttonSize = if (compact) ButtonSize.SMALL else ButtonSize.MEDIUM
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = if (centered) {
            Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)
        } else {
            Arrangement.spacedBy(12.dp, Alignment.Start)
        },
        verticalAlignment = Alignment.CenterVertically
    ) {
        ArcluneButton(
            text = "Play",
            onClick = onPlayAll,
            variant = ButtonVariant.PRIMARY,
            size = buttonSize,
            shape = shape,
            icon = Icons.Filled.PlayArrow,
            enabled = enabled,
            modifier = Modifier
                .widthIn(min = if (compact) 112.dp else 132.dp)
                .sizeIn(minHeight = 48.dp)
        )
        ArcluneButton(
            text = "Shuffle",
            onClick = onShuffleAll,
            variant = ButtonVariant.SECONDARY,
            size = buttonSize,
            shape = shape,
            icon = Icons.Outlined.Shuffle,
            enabled = enabled,
            modifier = Modifier
                .widthIn(min = if (compact) 112.dp else 132.dp)
                .sizeIn(minHeight = 48.dp)
        )
    }
}

@Composable
internal fun CollectionDetailSectionHeader(
    title: String,
    trailing: String? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 16.dp, bottom = 6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.2.sp
                ),
                color = ArcluneTheme.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!trailing.isNullOrBlank()) {
                Text(
                    text = trailing,
                    style = MaterialTheme.typography.labelMedium,
                    color = ArcluneTheme.colors.textMuted,
                    maxLines = 1
                )
            }
        }
        CrimsonHairline(color = ArcluneTheme.colors.border.copy(alpha = 0.55f))
    }
}

private const val COLLECTION_AMBIENCE_ARTWORK_PX = 480

@Composable
internal fun CollectionAtmosphericBackdrop(
    topColor: Color,
    accentColor: Color,
    height: Dp,
    modifier: Modifier = Modifier,
    artworkUri: Uri? = null,
    isReducedMotion: Boolean = ArcluneTheme.isReducedMotion,
    blendIntoParentBackdrop: Boolean = false,
    collapseMotionProvider: (() -> ReducedMotionPolicy.HeroCollapseMotionState)? = null
) {
    val baseBg = ArcluneTheme.colors.primaryBg
    val context = LocalContext.current
    val artworkFadeMask = remember {
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.92f),
            0.34f to Color.White.copy(alpha = 0.62f),
            0.66f to Color.White.copy(alpha = 0.20f),
            0.88f to Color.White.copy(alpha = 0.03f),
            1f to Color.Transparent
        )
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
    ) {
        if (artworkUri != null) {
            val request = remember(artworkUri, isReducedMotion) {
                ImageRequest.Builder(context)
                    .data(artworkUri)
                    .size(COLLECTION_AMBIENCE_ARTWORK_PX, COLLECTION_AMBIENCE_ARTWORK_PX)
                    .scale(Scale.FILL)
                    .crossfade(if (isReducedMotion) 0 else 280)
                    .build()
            }
            val artworkModifier = Modifier
                .fillMaxSize()
                .then(
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        // Light 8.dp RenderEffect softens sharp edges while keeping artwork shapes recognizable.
                        Modifier.blur(8.dp, edgeTreatment = BlurredEdgeTreatment.Rectangle)
                    } else {
                        Modifier
                    }
                )
                .graphicsLayer {
                    val motionState = collapseMotionProvider?.invoke()
                    val baseAlpha = motionState?.artworkAmbienceAlpha ?: if (isReducedMotion) 0.48f else 0.56f
                    alpha = if (blendIntoParentBackdrop) (baseAlpha * 0.72f).coerceIn(0f, 0.42f) else baseAlpha
                    if (motionState != null) {
                        translationY = motionState.backdropTranslationPx * if (blendIntoParentBackdrop) 0.55f else 0.7f
                    }
                    if (blendIntoParentBackdrop) {
                        // Dissolve the artwork itself to true transparency so the real screen backdrop shows through.
                        compositingStrategy = CompositingStrategy.Offscreen
                    }
                }
                .then(
                    if (blendIntoParentBackdrop) {
                        Modifier.drawWithContent {
                            drawContent()
                            drawRect(brush = artworkFadeMask, blendMode = BlendMode.DstIn)
                        }
                    } else {
                        Modifier
                    }
                )
            SubcomposeAsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                modifier = artworkModifier
            )
        }

        // Chromatic wash: when blendIntoParentBackdrop is true, fade strictly to Color.Transparent
        // so there is never an opaque baseBg horizontal seam over ArcluneAtmosphericBackground.
        val gradientBrush = remember(topColor, accentColor, baseBg, artworkUri != null, blendIntoParentBackdrop) {
            if (blendIntoParentBackdrop) {
                Brush.verticalGradient(
                    0f to topColor.copy(alpha = if (artworkUri != null) 0.34f else 0.48f),
                    0.36f to accentColor.copy(alpha = if (artworkUri != null) 0.16f else 0.18f),
                    0.70f to accentColor.copy(alpha = 0.04f),
                    1f to Color.Transparent
                )
            } else {
                Brush.verticalGradient(
                    0f to topColor.copy(alpha = if (artworkUri != null) 0.36f else 0.84f),
                    0.38f to accentColor.copy(alpha = if (artworkUri != null) 0.22f else 0.24f),
                    0.72f to baseBg.copy(alpha = 0.78f),
                    1f to baseBg
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val motionState = collapseMotionProvider?.invoke()
                    if (motionState != null) {
                        translationY = motionState.backdropTranslationPx
                        alpha = motionState.backdropAlpha
                    }
                }
                .background(gradientBrush)
        )
    }
}

@Composable
internal fun CollectionDetailSkeleton(
    isCircularHero: Boolean,
    contentDescription: String,
    modifier: Modifier = Modifier,
    isReducedMotion: Boolean = ArcluneTheme.isReducedMotion
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(ArcluneTheme.spacing.medium)
            .semantics { this.contentDescription = contentDescription },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(
            modifier = Modifier
                .size(if (isCircularHero) 152.dp else 188.dp)
                .crimsonShimmer(
                    isReducedMotion = isReducedMotion,
                    shape = if (isCircularHero) CircleShape else RoundedCornerShape(16.dp)
                )
        )
        Box(
            modifier = Modifier
                .width(180.dp)
                .height(22.dp)
                .crimsonShimmer(isReducedMotion = isReducedMotion, shape = RoundedCornerShape(4.dp))
        )
        Box(
            modifier = Modifier
                .width(120.dp)
                .height(14.dp)
                .crimsonShimmer(isReducedMotion = isReducedMotion, shape = RoundedCornerShape(4.dp))
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .crimsonShimmer(isReducedMotion = isReducedMotion, shape = RoundedCornerShape(14.dp))
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .crimsonShimmer(isReducedMotion = isReducedMotion, shape = RoundedCornerShape(14.dp))
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        SongListSkeleton(count = 5, isReducedMotion = isReducedMotion)
    }
}

@Composable
internal fun CollectionDetailSongDialogs(
    contextMenuSong: Song?,
    onDismissContextMenu: () -> Unit,
    actionHost: CollectionDetailSongActionHost
) {
    val favoriteSongIds by actionHost.favoriteSongIds.collectAsStateWithLifecycle()
    val playlists by actionHost.playlists.collectAsStateWithLifecycle()
    // Collected so download state updates reactively while the context menu is open.
    actionHost.songDownloads.collectAsStateWithLifecycle()

    var songForPlaylistPicker by remember { mutableStateOf<Song?>(null) }
    var songForDataDialog by remember { mutableStateOf<Song?>(null) }
    var songToDeleteConfirm by remember { mutableStateOf<Song?>(null) }

    contextMenuSong?.let { song ->
        val observedFav by remember(song.id.value) {
            actionHost.observeIsFavorite(song.id)
        }.collectAsStateWithLifecycle(initialValue = false)
        val isFav = observedFav || song.matchesFavoriteIds(favoriteSongIds)
        val downloadState = actionHost.downloadMenuState(song)
        val isLocalFile = song.isDownloaded || song.source == SongSource.DEVICE || song.uri.scheme == "file"

        SongContextMenuDialog(
            song = song,
            isFavorite = isFav,
            downloadMenuState = downloadState,
            onDismiss = onDismissContextMenu,
            onPlay = { actionHost.playSong(song) },
            onToggleFavorite = if (song.isPreviewOnly) null else {
                { actionHost.toggleFavorite(song) }
            },
            onAddToPlaylist = if (song.isPreviewOnly) null else {
                {
                    songForPlaylistPicker = song
                    onDismissContextMenu()
                }
            },
            onDownloadClick = { actionHost.downloadSong(song) },
            onDelete = if (isLocalFile) {
                {
                    songToDeleteConfirm = song
                    onDismissContextMenu()
                }
            } else null,
            onViewData = {
                songForDataDialog = song
                onDismissContextMenu()
            }
        )
    }

    songForPlaylistPicker?.let { song ->
        AddToPlaylistDialog(
            playlists = playlists,
            onPickFavorites = {
                actionHost.toggleFavorite(song)
                songForPlaylistPicker = null
            },
            onPickPlaylist = { playlistId ->
                actionHost.addSongToPlaylist(playlistId, song)
                songForPlaylistPicker = null
            },
            onCreatePlaylist = { name ->
                actionHost.createPlaylistAndAddSong(name, song)
                songForPlaylistPicker = null
            },
            onDismiss = { songForPlaylistPicker = null }
        )
    }

    songToDeleteConfirm?.let { song ->
        CrimsonDialogShell(
            onDismissRequest = { songToDeleteConfirm = null },
            title = "Delete Song"
        ) { dismiss ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                Text(
                    text = "Are you sure you want to delete \"${song.title}\"? The physical audio file and its metadata will be permanently deleted from your device.",
                    color = ArcluneTheme.colors.textSecondary,
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            .clickable(role = Role.Button) { dismiss() }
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
                            .clickable(role = Role.Button) {
                                actionHost.deleteLocalSong(song)
                                dismiss()
                            }
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Delete",
                            style = MaterialTheme.typography.labelLarge,
                            color = ArcluneTheme.colors.error,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }

    songForDataDialog?.let { song ->
        SongDataDialog(
            song = song,
            onDismiss = { songForDataDialog = null }
        )
    }
}

@Composable
internal fun CollectionMetadataLine(
    text: String,
    modifier: Modifier = Modifier,
    textAlign: androidx.compose.ui.text.style.TextAlign = androidx.compose.ui.text.style.TextAlign.Start
) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = ArcluneTheme.colors.textSecondary,
        textAlign = textAlign,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
    )
}

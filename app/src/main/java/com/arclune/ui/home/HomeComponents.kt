package com.arclune.ui.home

import android.net.Uri
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import coil.size.Scale
import com.arclune.domain.model.Album
import com.arclune.domain.model.Artist
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.ui.branding.ArcluneBrandVariant
import com.arclune.ui.branding.ArcluneSymbol
import com.arclune.ui.branding.ArcluneWordmark
import com.arclune.ui.components.ARTWORK_BACKGROUND_SIZE_PX
import com.arclune.ui.components.ARTWORK_CAROUSEL_SIZE_PX
import com.arclune.ui.components.ARTWORK_THUMBNAIL_SIZE_PX
import com.arclune.ui.components.ArcluneArtwork
import com.arclune.ui.components.ArcluneButton
import com.arclune.ui.components.ArcluneHaptics
import com.arclune.ui.components.ArcluneIconButton
import com.arclune.ui.components.ArtworkVariant
import com.arclune.ui.components.ButtonSize
import com.arclune.ui.components.ButtonVariant
import com.arclune.ui.components.PlaylistCoverArt
import com.arclune.ui.components.arcluneDesktopHover
import com.arclune.ui.components.arcluneMaskReveal
import com.arclune.ui.components.arclunePress
import com.arclune.ui.components.artworkMemoryCacheKey
import com.arclune.ui.components.artworkPlaceholderMemoryCacheKey
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.theme.ArtworkPalette
import com.arclune.ui.theme.rememberArtworkPalette
import java.util.Calendar

@Immutable
internal data class HomeLayoutMetrics(
    val effectiveMaxWidth: Dp,
    val horizontalPadding: Dp,
    val useSplitSpotlight: Boolean,
    val compactLandscape: Boolean,
    val jumpBackInColumns: Int,
    val shelfCardSize: Dp,
    val trackCardSize: Dp,
    val artistAvatarSize: Dp,
    val backdropHeight: Dp
)

@Composable
internal fun rememberHomeLayoutMetrics(): HomeLayoutMetrics {
    val adaptiveLayout = ArcluneTheme.adaptiveLayout
    val config = LocalConfiguration.current
    val screenWidthDp = config.screenWidthDp
    val screenHeightDp = config.screenHeightDp

    return remember(adaptiveLayout, screenWidthDp, screenHeightDp) {
        val compactLandscape = adaptiveLayout.isLandscape && screenHeightDp < 500
        val isWide = adaptiveLayout.isTablet || screenWidthDp >= 600
        val effectiveMaxWidth = when {
            screenWidthDp >= 840 -> 780.dp
            adaptiveLayout.contentMaxWidth != Dp.Unspecified -> adaptiveLayout.contentMaxWidth
            screenWidthDp >= 600 -> 560.dp
            else -> Dp.Unspecified
        }
        val jumpBackInColumns = when {
            screenWidthDp >= 840 || (adaptiveLayout.isLandscape && screenWidthDp >= 600) -> 3
            else -> 2
        }
        val shelfCardSize = when {
            screenWidthDp >= 840 -> 158.dp
            compactLandscape -> 136.dp
            isWide -> 150.dp
            else -> 144.dp
        }
        val trackCardSize = when {
            screenWidthDp >= 840 -> 144.dp
            compactLandscape -> 126.dp
            isWide -> 138.dp
            else -> 132.dp
        }
        val artistAvatarSize = when {
            screenWidthDp >= 840 -> 96.dp
            compactLandscape -> 82.dp
            else -> 88.dp
        }
        val backdropHeight = when {
            screenWidthDp >= 840 -> 380.dp
            compactLandscape -> 250.dp
            else -> 320.dp
        }

        HomeLayoutMetrics(
            effectiveMaxWidth = effectiveMaxWidth,
            horizontalPadding = adaptiveLayout.horizontalPadding,
            useSplitSpotlight = adaptiveLayout.isLandscape || isWide,
            compactLandscape = compactLandscape,
            jumpBackInColumns = jumpBackInColumns,
            shelfCardSize = shelfCardSize,
            trackCardSize = trackCardSize,
            artistAvatarSize = artistAvatarSize,
            backdropHeight = backdropHeight
        )
    }
}

/**
 * Deterministic time-of-day greeting derived from local device hour [0..23].
 */
internal fun resolveTimeGreeting(
    hourOfDay: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
): String {
    return when (hourOfDay) {
        in 5..11 -> "Good morning."
        in 12..16 -> "Good afternoon."
        else -> "Good evening."
    }
}

/**
 * Artwork-palette-driven atmospheric backdrop for Home, echoing the Full Player's
 * [CinematicBackground] tonal recognizability and [CollectionAtmosphericBackdrop]'s
 * controlled gradient fade into the Graphite & Crimson foundation.
 */
@Composable
internal fun HomeAtmosphere(
    ambientArtworkUri: Uri?,
    backdropHeight: Dp,
    modifier: Modifier = Modifier
) {
    val palette: ArtworkPalette = rememberArtworkPalette(ambientArtworkUri)
    val isReducedMotion = ArcluneTheme.isReducedMotion
    val context = LocalContext.current

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(backdropHeight)
    ) {
        if (ambientArtworkUri != null) {
            Crossfade(
                targetState = ambientArtworkUri,
                animationSpec = if (isReducedMotion) tween(0) else tween(durationMillis = 400),
                label = "homeAtmosphereArtwork"
            ) { uri ->
                val cacheKey = remember(uri) { artworkMemoryCacheKey(uri, ARTWORK_BACKGROUND_SIZE_PX) }
                val placeholderKey = remember(uri) { artworkPlaceholderMemoryCacheKey(uri, ARTWORK_BACKGROUND_SIZE_PX) }
                val request = remember(uri, isReducedMotion) {
                    ImageRequest.Builder(context)
                        .data(uri)
                        .memoryCacheKey(cacheKey)
                        .apply {
                            if (placeholderKey != null) {
                                placeholderMemoryCacheKey(placeholderKey)
                            }
                        }
                        .size(ARTWORK_BACKGROUND_SIZE_PX, ARTWORK_BACKGROUND_SIZE_PX)
                        .scale(Scale.FILL)
                        .crossfade(if (isReducedMotion) 0 else 280)
                        .build()
                }
                SubcomposeAsyncImage(
                    model = request,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .blur(22.dp)
                        .graphicsLayer {
                            alpha = 0.26f
                            compositingStrategy = CompositingStrategy.Offscreen
                        }
                        .drawWithContent {
                            drawContent()
                            drawRect(
                                brush = Brush.verticalGradient(
                                    colorStops = arrayOf(
                                        0.0f to Color.Black,
                                        0.55f to Color.Black.copy(alpha = 0.55f),
                                        1.0f to Color.Transparent
                                    )
                                ),
                                blendMode = BlendMode.DstIn
                            )
                        }
                )
            }
        }

        // Controlled artwork-derived chromatic wash merging cleanly into the root foundation.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to palette.gradientTop.copy(alpha = 0.68f),
                            0.48f to palette.dominantColor.copy(alpha = 0.16f),
                            1.0f to Color.Transparent
                        )
                    )
                )
        )

        // Subtle radial focus behind the upper opening & spotlight zone.
        val deepGlowColor = ArcluneTheme.colors.deep
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithContent {
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                deepGlowColor.copy(alpha = 0.24f),
                                Color.Transparent
                            ),
                            center = Offset(size.width * 0.22f, size.height * 0.18f),
                            radius = size.maxDimension * 0.78f
                        )
                    )
                    drawContent()
                }
        )
    }
}

/**
 * Scroll-integrated editorial opening: compact brand lockup, utility actions with
 * guaranteed 48dp touch targets, and deterministic time-of-day greeting.
 */
@Composable
internal fun HomeEditorialOpening(
    greeting: String,
    horizontalPadding: Dp,
    onNavigateToSearch: () -> Unit,
    onNavigateToSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = horizontalPadding)
            .padding(top = 8.dp, bottom = 4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                ArcluneSymbol(
                    size = 24.dp,
                    variant = ArcluneBrandVariant.CRIMSON
                )
                Spacer(modifier = Modifier.width(10.dp))
                ArcluneWordmark(
                    fontSize = 15.sp,
                    letterSpacing = 3.2.sp,
                    color = ArcluneTheme.colors.textPrimary,
                    fontWeight = FontWeight.Bold
                )
            }

            ArcluneIconButton(
                onClick = onNavigateToSearch,
                icon = Icons.Outlined.Search,
                contentDescription = "Search",
                customButtonSize = 40.dp,
                customIconSize = 20.dp
            )
            Spacer(modifier = Modifier.width(4.dp))
            ArcluneIconButton(
                onClick = onNavigateToSettings,
                icon = Icons.Outlined.Settings,
                contentDescription = "Settings",
                customButtonSize = 40.dp,
                customIconSize = 20.dp
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = greeting,
            style = MaterialTheme.typography.displayMedium.copy(
                fontSize = 28.sp,
                lineHeight = 34.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.3).sp
            ),
            color = ArcluneTheme.colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun HomeSectionHeader(
    title: String,
    horizontalPadding: Dp,
    subtitle: String? = null,
    actionText: String = "See All",
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding)
            .padding(top = 4.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f, fill = false)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.1).sp
                ),
                color = ArcluneTheme.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = ArcluneTheme.colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (onAction != null) {
            Box(
                modifier = Modifier
                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(
                        role = Role.Button,
                        onClickLabel = "$actionText $title",
                        onClick = {
                            ArcluneHaptics.click(haptic)
                            onAction()
                        }
                    )
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.CenterEnd
            ) {
                Text(
                    text = actionText,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = ArcluneTheme.colors.accent
                )
            }
        }
    }
}

/**
 * Compact quick-resume tile used in Jump Back In (>= 4 recent tracks).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun JumpBackInTile(
    song: Song,
    isCurrentSong: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(12.dp)
    val bgColor = if (isCurrentSong) {
        ArcluneTheme.colors.accent.copy(alpha = 0.14f)
    } else {
        ArcluneTheme.colors.elevatedSurface.copy(alpha = 0.68f)
    }
    val borderColor = if (isCurrentSong) {
        ArcluneTheme.colors.accent.copy(alpha = 0.55f)
    } else {
        ArcluneTheme.colors.border.copy(alpha = 0.40f)
    }

    Row(
        modifier = modifier
            .sizeIn(minHeight = 58.dp)
            .arcluneDesktopHover(hoverScale = 1.015f)
            .arclunePress(interactionSource = interactionSource, pressedScale = 0.97f)
            .clip(shape)
            .background(bgColor, shape)
            .border(1.dp, borderColor, shape)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClickLabel = if (isCurrentSong && isPlaying) "Pause ${song.title}" else "Play ${song.title}",
                onClick = {
                    ArcluneHaptics.click(haptic)
                    onClick()
                },
                onLongClickLabel = "Track options for ${song.title}",
                onLongClick = {
                    ArcluneHaptics.confirm(haptic)
                    onLongClick()
                }
            )
            .semantics {
                if (isCurrentSong) {
                    stateDescription = if (isPlaying) "Playing" else "Paused"
                }
            }
            .padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        ArcluneArtwork(
            artworkUri = song.artworkUri,
            contentDescription = null,
            modifier = Modifier.size(46.dp),
            shape = RoundedCornerShape(8.dp),
            targetSize = ARTWORK_THUMBNAIL_SIZE_PX,
            variant = ArtworkVariant.STANDARD
        )

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 13.sp,
                    fontWeight = if (isCurrentSong) FontWeight.Bold else FontWeight.SemiBold
                ),
                color = if (isCurrentSong) ArcluneTheme.colors.accent else ArcluneTheme.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = song.artist,
                style = MaterialTheme.typography.labelSmall,
                color = ArcluneTheme.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (isCurrentSong) {
            Icon(
                imageVector = if (isPlaying) Icons.Filled.GraphicEq else Icons.Filled.PlayArrow,
                contentDescription = if (isPlaying) "Currently playing" else "Paused",
                tint = ArcluneTheme.colors.accent,
                modifier = Modifier
                    .padding(end = 4.dp)
                    .size(16.dp)
            )
        }
    }
}

/**
 * Dominant Cinematic + Editorial hero spotlight using genuine collection metadata.
 */
@Composable
internal fun FeaturedSpotlightHero(
    spotlight: FeaturedSpotlight,
    useSplitLayout: Boolean,
    compactLandscape: Boolean,
    isActiveCollectionPlaying: Boolean,
    onPlayClick: () -> Unit,
    onOpenClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(20.dp)
    val palette = rememberArtworkPalette(spotlight.artworkUri)
    val trackCountText = when (spotlight) {
        is FeaturedSpotlight.PlaylistSpotlight ->
            if (spotlight.trackCount == 1) "1 track" else "${spotlight.trackCount} tracks"
        is FeaturedSpotlight.AlbumSpotlight -> null
    }

    if (useSplitLayout) {
        val artworkSize = if (compactLandscape) 144.dp else 184.dp
        Surface(
            modifier = modifier
                .fillMaxWidth()
                .arcluneDesktopHover(hoverScale = 1.01f)
                .arclunePress(interactionSource = interactionSource, pressedScale = 0.985f)
                .clip(shape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onClickLabel = "Open ${spotlight.title}",
                    onClick = {
                        ArcluneHaptics.click(haptic)
                        onOpenClick()
                    }
                ),
            shape = shape,
            color = palette.surfaceTint.copy(alpha = 0.78f),
            border = BorderStroke(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.50f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                palette.gradientTop.copy(alpha = 0.35f),
                                Color.Transparent
                            )
                        )
                    )
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                SpotlightArtworkFrame(
                    spotlight = spotlight,
                    modifier = Modifier.size(artworkSize),
                    shape = RoundedCornerShape(14.dp)
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(if (compactLandscape) 4.dp else 6.dp)
                ) {
                    Text(
                        text = spotlight.kicker,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            letterSpacing = 1.8.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = ArcluneTheme.colors.accent
                    )
                    Text(
                        text = spotlight.title,
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontSize = if (compactLandscape) 20.sp else 24.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = ArcluneTheme.colors.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val supporting = buildSpotlightCopy(spotlight.description, trackCountText)
                    if (!supporting.isNullOrBlank()) {
                        Text(
                            text = supporting,
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                            color = ArcluneTheme.colors.textSecondary,
                            maxLines = if (compactLandscape) 1 else 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    SpotlightActionRow(
                        isPlaying = isActiveCollectionPlaying,
                        compact = compactLandscape,
                        onPlayClick = onPlayClick,
                        onOpenClick = onOpenClick
                    )
                }
            }
        }
    } else {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(240.dp)
                .arcluneDesktopHover(hoverScale = 1.01f)
                .arclunePress(interactionSource = interactionSource, pressedScale = 0.985f)
                .clip(shape)
                .border(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.45f), shape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onClickLabel = "Open ${spotlight.title}",
                    onClick = {
                        ArcluneHaptics.click(haptic)
                        onOpenClick()
                    }
                )
        ) {
            SpotlightArtworkFrame(
                spotlight = spotlight,
                modifier = Modifier.fillMaxSize(),
                shape = shape
            )

            // Multi-stop scrim preserving upper artwork while ensuring crisp typography legibility.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to Color.Black.copy(alpha = 0.12f),
                                0.35f to palette.gradientTop.copy(alpha = 0.38f),
                                0.68f to Color(0xCC0D0D0F),
                                1.0f to Color(0xF50D0D0F)
                            )
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = spotlight.kicker,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        letterSpacing = 1.8.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = ArcluneTheme.colors.accentBright
                )
                Text(
                    text = spotlight.title,
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = Color(0xFFF7F2F3),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val supporting = buildSpotlightCopy(spotlight.description, trackCountText)
                if (!supporting.isNullOrBlank()) {
                    Text(
                        text = supporting,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                        color = Color(0xFFD2C8CA),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                SpotlightActionRow(
                    isPlaying = isActiveCollectionPlaying,
                    compact = false,
                    onPlayClick = onPlayClick,
                    onOpenClick = onOpenClick
                )
            }
        }
    }
}

@Composable
private fun SpotlightArtworkFrame(
    spotlight: FeaturedSpotlight,
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape
) {
    when (spotlight) {
        is FeaturedSpotlight.PlaylistSpotlight -> {
            Box(
                modifier = modifier
                    .clip(shape)
                    .background(ArcluneTheme.colors.cardSurface),
                contentAlignment = Alignment.Center
            ) {
                PlaylistCoverArt(
                    coverPath = spotlight.playlist.coverPath,
                    collageArtworks = spotlight.collageArtworks,
                    contentDescription = "${spotlight.title} artwork",
                    modifier = Modifier.fillMaxSize(),
                    fallback = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.QueueMusic,
                            contentDescription = null,
                            tint = ArcluneTheme.colors.accent,
                            modifier = Modifier.size(48.dp)
                        )
                    }
                )
            }
        }
        is FeaturedSpotlight.AlbumSpotlight -> {
            ArcluneArtwork(
                artworkUri = spotlight.artworkUri,
                contentDescription = "${spotlight.title} artwork",
                modifier = modifier,
                shape = shape,
                targetSize = ARTWORK_CAROUSEL_SIZE_PX,
                variant = ArtworkVariant.CAROUSEL
            )
        }
    }
}

@Composable
private fun SpotlightActionRow(
    isPlaying: Boolean,
    compact: Boolean,
    onPlayClick: () -> Unit,
    onOpenClick: () -> Unit
) {
    val buttonSize = if (compact) ButtonSize.SMALL else ButtonSize.MEDIUM
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ArcluneButton(
            text = if (isPlaying) "Pause" else "Play",
            onClick = onPlayClick,
            variant = ButtonVariant.PRIMARY,
            size = buttonSize,
            shape = RoundedCornerShape(12.dp),
            icon = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow
        )
        ArcluneButton(
            text = "Open",
            onClick = onOpenClick,
            variant = ButtonVariant.SECONDARY,
            size = buttonSize,
            shape = RoundedCornerShape(12.dp)
        )
    }
}

internal fun buildSpotlightCopy(description: String?, trackCountText: String?): String? {
    val cleanDesc = description?.trim()?.takeIf { it.isNotBlank() }
    val cleanCount = trackCountText?.trim()?.takeIf { it.isNotBlank() }
    return when {
        cleanDesc != null && cleanCount != null -> "$cleanDesc • $cleanCount"
        cleanDesc != null -> cleanDesc
        else -> cleanCount
    }
}

/**
 * Shared editorial track card used for horizontal Jump Back In (1..3 items)
 * and Picked for You rails.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun EditorialTrackCard(
    song: Song,
    cardSize: Dp,
    isCurrentSong: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitleText: String = song.artist
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val artShape = RoundedCornerShape(14.dp)

    Column(
        modifier = modifier
            .width(cardSize)
            .arcluneDesktopHover()
            .arclunePress(interactionSource = interactionSource, pressedScale = 0.97f)
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClickLabel = if (isCurrentSong && isPlaying) "Pause ${song.title}" else "Play ${song.title}",
                onClick = {
                    ArcluneHaptics.click(haptic)
                    onClick()
                },
                onLongClickLabel = "Track options for ${song.title}",
                onLongClick = {
                    ArcluneHaptics.confirm(haptic)
                    onLongClick()
                }
            )
            .padding(bottom = 4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(cardSize)
                .clip(artShape)
                .border(
                    width = if (isCurrentSong) 1.5.dp else 1.dp,
                    color = if (isCurrentSong) {
                        ArcluneTheme.colors.accent
                    } else {
                        ArcluneTheme.colors.border.copy(alpha = 0.30f)
                    },
                    shape = artShape
                )
        ) {
            ArcluneArtwork(
                artworkUri = song.artworkUri,
                contentDescription = song.title,
                modifier = Modifier.fillMaxSize(),
                shape = artShape,
                targetSize = ARTWORK_CAROUSEL_SIZE_PX,
                variant = ArtworkVariant.CAROUSEL
            )
            if (isCurrentSong) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(ArcluneTheme.colors.accent),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Filled.GraphicEq else Icons.Filled.PlayArrow,
                        contentDescription = if (isPlaying) "Playing" else "Paused",
                        tint = Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = song.title,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 13.sp,
                fontWeight = if (isCurrentSong) FontWeight.Bold else FontWeight.SemiBold
            ),
            color = if (isCurrentSong) ArcluneTheme.colors.accent else ArcluneTheme.colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = subtitleText,
            style = MaterialTheme.typography.labelSmall,
            color = ArcluneTheme.colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Editorial playlist card reusing [PlaylistCoverArt] and thumbnail cache keys,
 * displaying clean track metadata without developer-facing subtitles.
 */
@Composable
internal fun HomePlaylistCard(
    playlist: Playlist,
    collageArtworks: List<Uri>,
    cardSize: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val coverShape = RoundedCornerShape(14.dp)

    Column(
        modifier = modifier
            .width(cardSize)
            .arcluneDesktopHover()
            .arclunePress(interactionSource = interactionSource, pressedScale = 0.97f)
            .clip(coverShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClickLabel = "Open ${playlist.name}",
                onClick = {
                    ArcluneHaptics.click(haptic)
                    onClick()
                }
            )
            .padding(bottom = 4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(cardSize)
                .clip(coverShape)
                .arcluneMaskReveal(key = playlist.id)
                .background(ArcluneTheme.colors.cardSurface)
                .border(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.30f), coverShape),
            contentAlignment = Alignment.Center
        ) {
            PlaylistCoverArt(
                coverPath = playlist.coverPath,
                collageArtworks = collageArtworks,
                contentDescription = "${playlist.name} cover",
                modifier = Modifier.fillMaxSize(),
                fallback = {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.QueueMusic,
                        contentDescription = null,
                        tint = ArcluneTheme.colors.accent,
                        modifier = Modifier.size(36.dp)
                    )
                }
            )
        }

        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = playlist.name,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            ),
            color = ArcluneTheme.colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        val countLabel = if (playlist.songCount == 1) "1 track" else "${playlist.songCount} tracks"
        Text(
            text = countLabel,
            style = MaterialTheme.typography.labelSmall,
            color = if (playlist.isCurated) ArcluneTheme.colors.accent else ArcluneTheme.colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun HomeAlbumCard(
    album: Album,
    cardSize: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    subtitleOverride: String? = null
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val artShape = RoundedCornerShape(14.dp)
    val countLabel = if (album.songCount == 1) "1 track" else "${album.songCount} tracks"
    val subtitle = subtitleOverride ?: if (album.year > 0) "${album.artist} • ${album.year}" else "${album.artist} • $countLabel"

    val cardModifier = if (enabled) {
        modifier
            .width(cardSize)
            .arcluneDesktopHover()
            .arclunePress(interactionSource = interactionSource, pressedScale = 0.97f)
            .clip(artShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClickLabel = "Open ${album.title}",
                onClick = {
                    ArcluneHaptics.click(haptic)
                    onClick()
                }
            )
            .padding(bottom = 4.dp)
    } else {
        modifier
            .width(cardSize)
            .clip(artShape)
            .padding(bottom = 4.dp)
    }

    Column(
        modifier = cardModifier
    ) {
        ArcluneArtwork(
            artworkUri = album.artworkUri,
            contentDescription = "${album.title} artwork",
            modifier = Modifier
                .size(cardSize)
                .arcluneMaskReveal(key = album.id.value)
                .border(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.30f), artShape),
            shape = artShape,
            targetSize = ARTWORK_CAROUSEL_SIZE_PX,
            variant = ArtworkVariant.CAROUSEL
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = album.title,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            ),
            color = ArcluneTheme.colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = ArcluneTheme.colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun HomeArtistCard(
    artist: Artist,
    artworkUri: Uri?,
    avatarSize: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    subtitleOverride: String? = null
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val tracksText = subtitleOverride ?: if (artist.songCount == 1) "1 track" else "${artist.songCount} tracks"

    val cardModifier = if (enabled) {
        modifier
            .width(avatarSize + 12.dp)
            .sizeIn(minHeight = 48.dp)
            .arcluneDesktopHover()
            .arclunePress(interactionSource = interactionSource, pressedScale = 0.96f)
            .clip(RoundedCornerShape(14.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClickLabel = "Open ${artist.name}",
                onClick = {
                    ArcluneHaptics.click(haptic)
                    onClick()
                }
            )
            .padding(vertical = 4.dp)
    } else {
        modifier
            .width(avatarSize + 12.dp)
            .sizeIn(minHeight = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .padding(vertical = 4.dp)
    }

    Column(
        modifier = cardModifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        HomeArtistAvatar(
            artistName = artist.name,
            artworkUri = artworkUri,
            size = avatarSize
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = artist.name,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            ),
            color = ArcluneTheme.colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
        Text(
            text = tracksText,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
            color = ArcluneTheme.colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

/**
 * Circular artist portrait matching Library's [ArtistAvatarBadge] language:
 * displays real song artwork when available, falling back to an initial monogram.
 */
@Composable
internal fun HomeArtistAvatar(
    artistName: String,
    artworkUri: Uri?,
    size: Dp,
    modifier: Modifier = Modifier
) {
    if (artworkUri != null) {
        ArcluneArtwork(
            artworkUri = artworkUri,
            contentDescription = "$artistName artwork",
            modifier = modifier
                .size(size)
                .border(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.35f), CircleShape),
            shape = CircleShape,
            targetSize = ARTWORK_THUMBNAIL_SIZE_PX
        )
    } else {
        val initial = remember(artistName) {
            artistName.trim().firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString()
        }
        Box(
            modifier = modifier
                .size(size)
                .clip(CircleShape)
                .background(ArcluneTheme.colors.deep.copy(alpha = 0.55f))
                .border(1.dp, ArcluneTheme.colors.accent.copy(alpha = 0.35f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (initial != null) {
                Text(
                    text = initial,
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = ArcluneTheme.colors.textPrimary
                )
            } else {
                Icon(
                    imageVector = Icons.Outlined.Person,
                    contentDescription = artistName,
                    tint = ArcluneTheme.colors.accent,
                    modifier = Modifier.size(30.dp)
                )
            }
        }
    }
}

@Composable
internal fun HomeLocalLibraryNoticeCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String,
    actionLabel: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(ArcluneTheme.colors.elevatedSurface.copy(alpha = 0.72f), shape)
            .border(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.40f), shape)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = ArcluneTheme.colors.accent,
            modifier = Modifier.size(28.dp)
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = ArcluneTheme.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = ArcluneTheme.colors.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        ArcluneButton(
            text = actionLabel,
            onClick = onAction,
            variant = ButtonVariant.SECONDARY,
            size = ButtonSize.SMALL
        )
    }
}

@Composable
internal fun HomeRemoteStatusBanner(
    message: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(ArcluneTheme.colors.elevatedSurface.copy(alpha = 0.56f), shape)
            .border(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.35f), shape)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = ArcluneTheme.colors.textSecondary,
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (!actionLabel.isNullOrBlank() && onAction != null) {
            Spacer(modifier = Modifier.width(10.dp))
            ArcluneButton(
                text = actionLabel,
                onClick = onAction,
                variant = ButtonVariant.SECONDARY,
                size = ButtonSize.SMALL
            )
        }
    }
}

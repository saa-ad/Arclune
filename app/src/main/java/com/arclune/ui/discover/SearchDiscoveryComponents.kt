package com.arclune.ui.discover

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.BookmarkAdded
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ElectricBolt
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Nightlight
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Piano
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Spa
import androidx.compose.material.icons.outlined.Waves
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arclune.core.util.TimeUtils
import com.arclune.domain.model.Album
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.provider.ProviderFormatter
import com.arclune.ui.components.ARTWORK_CAROUSEL_SIZE_PX
import com.arclune.ui.components.ARTWORK_THUMBNAIL_SIZE_PX
import com.arclune.ui.components.ArcluneArtwork
import com.arclune.ui.components.ArcluneHaptics
import com.arclune.ui.components.ArcluneIconButton
import com.arclune.ui.components.ArtworkVariant
import com.arclune.ui.components.PlaylistCoverArt
import com.arclune.ui.components.arcluneDesktopHover
import com.arclune.ui.components.arclunePress
import com.arclune.ui.home.JumpBackInTile
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.theme.rememberArtworkPalette

/**
 * Intentional, static curated genre and mood browsing definitions.
 * Uses only real category queries — zero fabricated popularity or chart claims.
 */
@Immutable
internal data class SearchCategoryTileSpec(
    val query: String,
    val label: String,
    val subtitle: String,
    val primaryColor: Color,
    val secondaryColor: Color,
    val icon: ImageVector,
    val isMood: Boolean = false
)

internal object SearchCategoryCatalog {
    val genres: List<SearchCategoryTileSpec> = listOf(
        SearchCategoryTileSpec(
            query = "Lo-Fi",
            label = "Lo-Fi",
            subtitle = "Warm beats & tape",
            primaryColor = Color(0xFF6B2838),
            secondaryColor = Color(0xFF281920),
            icon = Icons.Outlined.Headphones
        ),
        SearchCategoryTileSpec(
            query = "Electronic",
            label = "Electronic",
            subtitle = "Synths & pulse",
            primaryColor = Color(0xFF1F3D58),
            secondaryColor = Color(0xFF141D29),
            icon = Icons.Outlined.ElectricBolt
        ),
        SearchCategoryTileSpec(
            query = "Indie",
            label = "Indie",
            subtitle = "Alt & raw voices",
            primaryColor = Color(0xFF473352),
            secondaryColor = Color(0xFF1C1824),
            icon = Icons.Outlined.Explore
        ),
        SearchCategoryTileSpec(
            query = "Jazz",
            label = "Jazz",
            subtitle = "Brass & midnight",
            primaryColor = Color(0xFF61402B),
            secondaryColor = Color(0xFF241B17),
            icon = Icons.Outlined.GraphicEq
        ),
        SearchCategoryTileSpec(
            query = "Hip-Hop",
            label = "Hip-Hop",
            subtitle = "Rhythm & flow",
            primaryColor = Color(0xFF5A2527),
            secondaryColor = Color(0xFF221617),
            icon = Icons.Outlined.Mic
        ),
        SearchCategoryTileSpec(
            query = "Rock",
            label = "Rock",
            subtitle = "Guitars & drive",
            primaryColor = Color(0xFF6E2133),
            secondaryColor = Color(0xFF221418),
            icon = Icons.Outlined.MusicNote
        ),
        SearchCategoryTileSpec(
            query = "Classical",
            label = "Classical",
            subtitle = "Strings & scores",
            primaryColor = Color(0xFF4B3D32),
            secondaryColor = Color(0xFF1F1B18),
            icon = Icons.AutoMirrored.Outlined.QueueMusic
        ),
        SearchCategoryTileSpec(
            query = "Synthwave",
            label = "Synthwave",
            subtitle = "Retro night glow",
            primaryColor = Color(0xFF51245E),
            secondaryColor = Color(0xFF1E1426),
            icon = Icons.Outlined.Waves
        )
    )

    val moods: List<SearchCategoryTileSpec> = listOf(
        SearchCategoryTileSpec(
            query = "Ambient",
            label = "Ambient",
            subtitle = "Space & drift",
            primaryColor = Color(0xFF214252),
            secondaryColor = Color(0xFF131D24),
            icon = Icons.Outlined.Spa,
            isMood = true
        ),
        SearchCategoryTileSpec(
            query = "Acoustic",
            label = "Acoustic",
            subtitle = "Unplugged warmth",
            primaryColor = Color(0xFF5B3B2E),
            secondaryColor = Color(0xFF211A17),
            icon = Icons.Outlined.MusicNote,
            isMood = true
        ),
        SearchCategoryTileSpec(
            query = "Piano",
            label = "Piano",
            subtitle = "Keys & quiet focus",
            primaryColor = Color(0xFF33434E),
            secondaryColor = Color(0xFF171D22),
            icon = Icons.Outlined.Piano,
            isMood = true
        ),
        SearchCategoryTileSpec(
            query = "Chill",
            label = "Late Night",
            subtitle = "Slow & atmospheric",
            primaryColor = Color(0xFF441A2C),
            secondaryColor = Color(0xFF1A1419),
            icon = Icons.Outlined.Nightlight,
            isMood = true
        )
    )
}

/**
 * Lightweight atmospheric backdrop for the upper Search & Discover canvas.
 * Pure gradient draw (no full-screen blur or offscreen compositing), keeping
 * low-end Android scrolling smooth while echoing Home & Full Player depth.
 */
@Composable
internal fun SearchAtmosphereBackdrop(
    ambientArtworkUri: Uri?,
    height: Dp = 280.dp,
    modifier: Modifier = Modifier
) {
    val palette = rememberArtworkPalette(ambientArtworkUri)
    val colors = ArcluneTheme.colors
    val tintTop = if (ambientArtworkUri != null) {
        palette.gradientTop.copy(alpha = 0.58f)
    } else {
        colors.deep.copy(alpha = 0.42f)
    }
    val tintGlow = if (ambientArtworkUri != null) {
        palette.dominantColor.copy(alpha = 0.16f)
    } else {
        colors.accent.copy(alpha = 0.12f)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.0f to tintTop,
                        0.52f to colors.atmosphere.copy(alpha = 0.18f),
                        1.0f to Color.Transparent
                    )
                )
            )
            .drawWithContent {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(tintGlow, Color.Transparent),
                        center = Offset(size.width * 0.82f, size.height * 0.16f),
                        radius = size.maxDimension * 0.72f
                    )
                )
                drawContent()
            }
    )
}

/**
 * Polished ARCLUNE Search header integrating naturally with edge-to-edge status bars.
 *
 * - Landing mode: compact header row with "Search" title and integrated Search icon trigger.
 * - Expanded / Results mode: smoothly reveals the balanced glass input pill without forcing
 *   a permanently tall top section over the scrollable discovery feed.
 */
@Composable
internal fun SearchHeader(
    query: String,
    isResultsMode: Boolean,
    showPendingEditHint: Boolean,
    showScreenBackButton: Boolean,
    isSearchFocused: Boolean,
    focusRequester: FocusRequester,
    onQueryChange: (String) -> Unit,
    onFocusChange: (Boolean) -> Unit,
    onSubmit: () -> Unit,
    onClear: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    isSearchBarExpanded: Boolean = true,
    topScrimAlpha: Float = 0f,
    onExpandSearch: () -> Unit = {},
    onCollapseSearch: () -> Unit = {}
) {
    val colors = ArcluneTheme.colors
    val isReducedMotion = ArcluneTheme.isReducedMotion
    val showInput = isSearchBarExpanded || isResultsMode || query.isNotBlank()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = ArcluneTheme.spacing.medium)
            .padding(top = 8.dp, bottom = 6.dp)
    ) {
        if (!isResultsMode) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    if (showScreenBackButton) {
                        ArcluneIconButton(
                            onClick = onBack,
                            icon = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back",
                            customButtonSize = 44.dp,
                            customIconSize = 20.dp
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(
                        text = "Search",
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontSize = 24.sp,
                            lineHeight = 28.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.3).sp
                        ),
                        color = colors.textPrimary,
                        maxLines = 1
                    )
                }

                ArcluneIconButton(
                    onClick = { if (showInput) onCollapseSearch() else onExpandSearch() },
                    icon = if (showInput) Icons.Outlined.Close else Icons.Outlined.Search,
                    contentDescription = if (showInput) "Close search bar" else "Open search",
                    customButtonSize = 44.dp,
                    customIconSize = 20.dp,
                    tint = if (showInput) colors.textSecondary else colors.accent
                )
            }
        }

        AnimatedVisibility(
            visible = showInput,
            enter = if (isReducedMotion) fadeIn(tween(0)) else fadeIn(tween(150)) + androidx.compose.animation.expandVertically(tween(180)),
            exit = if (isReducedMotion) fadeOut(tween(0)) else fadeOut(tween(120)) + androidx.compose.animation.shrinkVertically(tween(150))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = if (isResultsMode) 0.dp else 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isResultsMode) {
                    ArcluneIconButton(
                        onClick = onBack,
                        icon = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Back to search",
                        customButtonSize = 44.dp,
                        customIconSize = 20.dp
                    )
                }

                SearchGlassInputPill(
                    query = query,
                    isFocused = isSearchFocused,
                    highlightSubmit = showPendingEditHint,
                    focusRequester = focusRequester,
                    onQueryChange = onQueryChange,
                    onFocusChange = onFocusChange,
                    onSubmit = onSubmit,
                    onClear = onClear,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        AnimatedVisibility(
            visible = showInput && showPendingEditHint,
            enter = if (isReducedMotion) fadeIn(tween(0)) else fadeIn(tween(150)),
            exit = if (isReducedMotion) fadeOut(tween(0)) else fadeOut(tween(120))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, start = if (isResultsMode) 52.dp else 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Tap Search to update results",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary
                )
                Text(
                    text = "Search now",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.accent,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button, onClick = onSubmit)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun SearchGlassInputPill(
    query: String,
    isFocused: Boolean,
    highlightSubmit: Boolean,
    focusRequester: FocusRequester,
    onQueryChange: (String) -> Unit,
    onFocusChange: (Boolean) -> Unit,
    onSubmit: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ArcluneTheme.colors
    val shape = RoundedCornerShape(14.dp)
    val borderColor = if (isFocused || highlightSubmit) {
        colors.accent.copy(alpha = 0.85f)
    } else {
        colors.border.copy(alpha = 0.65f)
    }
    val containerColor = if (isFocused) {
        colors.cardSurface.copy(alpha = 0.96f)
    } else {
        colors.elevatedSurface.copy(alpha = 0.86f)
    }

    Row(
        modifier = modifier
            .heightIn(min = 50.dp)
            .clip(shape)
            .background(containerColor, shape)
            .border(1.dp, borderColor, shape)
            .padding(start = 14.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Outlined.Search,
            contentDescription = null,
            tint = if (isFocused) colors.accent else colors.textSecondary,
            modifier = Modifier.size(19.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))

        Box(
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 10.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            if (query.isEmpty()) {
                Text(
                    text = "Songs, artists, albums, or moods",
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 15.sp,
                        lineHeight = 20.sp
                    ),
                    color = colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    color = colors.textPrimary,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Medium
                ),
                cursorBrush = SolidColor(colors.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .onFocusChanged { onFocusChange(it.isFocused) }
                    .semantics {
                        contentDescription = "Search music"
                    }
            )
        }

        if (query.isNotBlank()) {
            IconButton(
                onClick = onClear,
                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "Clear search",
                    tint = colors.textSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(
                        if (highlightSubmit) colors.accent else colors.accent.copy(alpha = 0.16f)
                    )
                    .clickable(role = Role.Button, onClick = onSubmit)
                    .semantics { contentDescription = "Submit search" },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = null,
                    tint = if (highlightSubmit) Color.White else colors.accent,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

/**
 * Editorial section header matching Home's typographic rhythm.
 */
@Composable
internal fun SearchSectionHeader(
    title: String,
    subtitle: String? = null,
    count: Int? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = ArcluneTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = ArcluneTheme.spacing.medium),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f, fill = false)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.1).sp
                    ),
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (count != null && count > 0) {
                    Text(
                        text = "$count",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = colors.accent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.accent.copy(alpha = 0.14f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (actionLabel != null && onAction != null) {
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.accent,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button, onClick = onAction)
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            )
        }
    }
}

/**
 * Refined floating suggestions panel displayed while typing with a non-empty query.
 * Shows genuine Room history prefix matches plus an explicit submit row.
 */
@Composable
internal fun SearchTypingSuggestionsOverlay(
    query: String,
    suggestions: List<String>,
    artworkByQuery: Map<String, Uri>,
    onSubmitCurrent: () -> Unit,
    onSelectSuggestion: (String) -> Unit,
    onDeleteSuggestion: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ArcluneTheme.colors
    val cleanQuery = query.trim()
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = ArcluneTheme.spacing.medium),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardSurface.copy(alpha = 0.96f),
        shadowElevation = 10.dp,
        border = BorderStroke(1.dp, colors.border.copy(alpha = 0.7f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClick = onSubmitCurrent)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(colors.accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Search for \"$cleanQuery\"",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Search your library & online catalog",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textMuted,
                        maxLines = 1
                    )
                }
                Icon(
                    imageVector = Icons.Outlined.ChevronRight,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(18.dp)
                )
            }

            if (suggestions.isNotEmpty()) {
                HorizontalDivider(
                    color = colors.border.copy(alpha = 0.4f),
                    thickness = 0.5.dp,
                    modifier = Modifier.padding(horizontal = 14.dp)
                )
                suggestions.take(5).forEach { entry ->
                    val art = artworkByQuery[entry.trim().lowercase()]
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(role = Role.Button) { onSelectSuggestion(entry) }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (art != null) {
                            ArcluneArtwork(
                                artworkUri = art,
                                contentDescription = null,
                                modifier = Modifier.size(34.dp),
                                shape = RoundedCornerShape(8.dp),
                                targetSize = ARTWORK_THUMBNAIL_SIZE_PX
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(colors.elevatedSurface),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.History,
                                    contentDescription = null,
                                    tint = colors.textMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Text(
                            text = entry,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { onDeleteSuggestion(entry) },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Remove $entry from search history",
                                tint = colors.textMuted,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Refined landing-screen Recent Searches section backed strictly by Room search_history.
 * Uses genuine local artwork when a query matches an existing library item; clean icon badge otherwise.
 */
@Composable
internal fun SearchLandingRecentSection(
    history: List<String>,
    artworkByQuery: Map<String, Uri>,
    onSelectQuery: (String) -> Unit,
    onDeleteQuery: (String) -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ArcluneTheme.colors
    val deduped = remember(history) {
        history.map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
            .take(5)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SearchSectionHeader(
            title = "Recent Searches",
            actionLabel = if (deduped.isNotEmpty()) "Clear" else null,
            onAction = if (deduped.isNotEmpty()) onClearAll else null
        )

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ArcluneTheme.spacing.medium),
            shape = RoundedCornerShape(16.dp),
            color = colors.elevatedSurface.copy(alpha = 0.70f),
            border = BorderStroke(1.dp, colors.border.copy(alpha = 0.45f))
        ) {
            if (deduped.isEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.History,
                        contentDescription = null,
                        tint = colors.textMuted,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Your recent searches will appear here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textMuted
                    )
                }
            } else {
                Column(modifier = Modifier.fillMaxWidth()) {
                    deduped.forEachIndexed { index, query ->
                        val art = artworkByQuery[query.lowercase()]
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .sizeIn(minHeight = 52.dp)
                                .clickable(role = Role.Button) { onSelectQuery(query) }
                                .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (art != null) {
                                ArcluneArtwork(
                                    artworkUri = art,
                                    contentDescription = null,
                                    modifier = Modifier.size(38.dp),
                                    shape = RoundedCornerShape(8.dp),
                                    targetSize = ARTWORK_THUMBNAIL_SIZE_PX
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(colors.cardSurface),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.History,
                                        contentDescription = null,
                                        tint = colors.textSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = query,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = FontWeight.Medium
                                    ),
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Recent search",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.textMuted,
                                    maxLines = 1
                                )
                            }
                            IconButton(
                                onClick = { onDeleteQuery(query) },
                                modifier = Modifier.size(44.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = "Remove $query from search history",
                                    tint = colors.textMuted,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        if (index < deduped.lastIndex) {
                            HorizontalDivider(
                                color = colors.border.copy(alpha = 0.35f),
                                thickness = 0.5.dp,
                                modifier = Modifier.padding(start = 62.dp, end = 12.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Jump Back In section reusing Home's quick-resume tile language.
 */
@Composable
internal fun SearchJumpBackInSection(
    songs: List<Song>,
    currentPlayingSongId: String?,
    isPlaying: Boolean,
    onSongClick: (Song) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SearchSectionHeader(
            title = "Jump Back In",
            subtitle = "Recently played on your device"
        )
        if (songs.size >= 4) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = ArcluneTheme.spacing.medium),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                songs.take(4).chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        pair.forEach { song ->
                            val isCurrent = currentPlayingSongId == song.id.value
                            JumpBackInTile(
                                song = song,
                                isCurrentSong = isCurrent,
                                isPlaying = isPlaying && isCurrent,
                                onClick = { onSongClick(song) },
                                onLongClick = {},
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (pair.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        } else {
            SearchLibraryTrackRail(
                songs = songs,
                currentPlayingSongId = currentPlayingSongId,
                isPlaying = isPlaying,
                onSongClick = onSongClick
            )
        }
    }
}

/**
 * Horizontal artwork card rail for personal library tracks (Favorites / Suggestions).
 */
@Composable
internal fun SearchLibraryTrackSection(
    title: String,
    subtitle: String,
    songs: List<Song>,
    currentPlayingSongId: String?,
    isPlaying: Boolean,
    onSongClick: (Song) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SearchSectionHeader(title = title, subtitle = subtitle)
        SearchLibraryTrackRail(
            songs = songs,
            currentPlayingSongId = currentPlayingSongId,
            isPlaying = isPlaying,
            onSongClick = onSongClick
        )
    }
}

@Composable
private fun SearchLibraryTrackRail(
    songs: List<Song>,
    currentPlayingSongId: String?,
    isPlaying: Boolean,
    onSongClick: (Song) -> Unit
) {
    val colors = ArcluneTheme.colors
    val railState = rememberLazyListState()
    val haptic = LocalHapticFeedback.current
    LazyRow(
        state = railState,
        flingBehavior = rememberSnapFlingBehavior(lazyListState = railState),
        contentPadding = PaddingValues(horizontal = ArcluneTheme.spacing.medium),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(items = songs, key = { "lib_trk_${it.id.value}" }) { song ->
            val isCurrent = currentPlayingSongId == song.id.value
            val interactionSource = remember { MutableInteractionSource() }
            Column(
                modifier = Modifier
                    .width(128.dp)
                    .arcluneDesktopHover(hoverScale = 1.02f)
                    .arclunePress(interactionSource = interactionSource, pressedScale = 0.96f)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        role = Role.Button,
                        onClick = {
                            ArcluneHaptics.click(haptic)
                            onSongClick(song)
                        }
                    )
            ) {
                Box(
                    modifier = Modifier
                        .size(128.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.elevatedSurface)
                ) {
                    ArcluneArtwork(
                        artworkUri = song.artworkUri,
                        contentDescription = "${song.title} artwork",
                        modifier = Modifier.fillMaxSize(),
                        shape = RoundedCornerShape(12.dp),
                        targetSize = ARTWORK_CAROUSEL_SIZE_PX,
                        variant = ArtworkVariant.CAROUSEL
                    )
                    if (isCurrent) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(8.dp)
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(colors.accent.copy(alpha = 0.94f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Filled.GraphicEq else Icons.Filled.PlayArrow,
                                contentDescription = if (isPlaying) "Playing" else "Paused",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = if (isCurrent) colors.accent else colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = song.artist,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Artwork-led playlist shelf using genuine PlaylistCoverArt / 4-tile collages.
 * Never labels personal user playlists as editorially curated collections.
 */
@Composable
internal fun SearchCuratedCollectionsShelf(
    collections: List<Playlist>,
    coversByPlaylistId: Map<Long, List<Uri>>,
    onOpenPlaylist: (Long) -> Unit,
    modifier: Modifier = Modifier,
    sectionTitle: String = "Playlists",
    sectionSubtitle: String = "Your playlists",
    showCuratedBadge: Boolean = false
) {
    val colors = ArcluneTheme.colors
    val railState = rememberLazyListState()
    val haptic = LocalHapticFeedback.current

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SearchSectionHeader(
            title = sectionTitle,
            subtitle = sectionSubtitle
        )
        LazyRow(
            state = railState,
            flingBehavior = rememberSnapFlingBehavior(lazyListState = railState),
            contentPadding = PaddingValues(horizontal = ArcluneTheme.spacing.medium),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(items = collections, key = { "playlist_card_${it.id}" }) { playlist ->
                val interactionSource = remember { MutableInteractionSource() }
                val shape = RoundedCornerShape(16.dp)
                Box(
                    modifier = Modifier
                        .width(146.dp)
                        .height(142.dp)
                        .arcluneDesktopHover(hoverScale = 1.02f)
                        .arclunePress(interactionSource = interactionSource, pressedScale = 0.97f)
                        .clip(shape)
                        .background(colors.cardSurface, shape)
                        .border(1.dp, colors.border.copy(alpha = 0.45f), shape)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            role = Role.Button,
                            onClick = {
                                ArcluneHaptics.click(haptic)
                                onOpenPlaylist(playlist.id)
                            }
                        )
                ) {
                    PlaylistCoverArt(
                        coverPath = playlist.coverPath,
                        collageArtworks = coversByPlaylistId[playlist.id].orEmpty(),
                        contentDescription = "${playlist.name} artwork",
                        modifier = Modifier.fillMaxSize(),
                        fallback = {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.linearGradient(
                                            listOf(
                                                colors.deep.copy(alpha = 0.72f),
                                                colors.cardSurface
                                            )
                                        )
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.QueueMusic,
                                    contentDescription = null,
                                    tint = colors.accent.copy(alpha = 0.85f),
                                    modifier = Modifier.size(38.dp)
                                )
                            }
                        }
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colorStops = arrayOf(
                                        0.0f to Color.Black.copy(alpha = 0.08f),
                                        0.48f to Color(0x660D0D0F),
                                        1.0f to Color(0xEB0D0D0F)
                                    )
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        if (showCuratedBadge && playlist.isCurated) {
                            Text(
                                text = "CURATED",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 9.sp,
                                    letterSpacing = 1.2.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = colors.accentBright
                            )
                        }
                        Text(
                            text = playlist.name,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = Color(0xFFF7F2F3),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (playlist.songCount == 1) "1 track" else "${playlist.songCount} tracks",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFD2C8CA),
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/**
 * Editorial Genres & Moods browsing grid.
 * Crafted multi-stop tonal gradients + corner sheen + subtle rotated icon motif.
 */
@Composable
internal fun SearchExploreCategoriesSection(
    onSelectCategory: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SearchSectionHeader(
                title = "Explore Music",
                subtitle = "Browse by genre"
            )
            CategoryTileGrid(
                tiles = SearchCategoryCatalog.genres,
                onSelectCategory = onSelectCategory
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SearchSectionHeader(
                title = "Moods & Focus",
                subtitle = "Find a sound that fits the moment"
            )
            CategoryTileGrid(
                tiles = SearchCategoryCatalog.moods,
                onSelectCategory = onSelectCategory
            )
        }
    }
}

@Composable
private fun CategoryTileGrid(
    tiles: List<SearchCategoryTileSpec>,
    onSelectCategory: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ArcluneTheme.spacing.medium),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        tiles.chunked(2).forEach { rowPair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                rowPair.forEach { spec ->
                    EditorialCategoryTile(
                        spec = spec,
                        onClick = { onSelectCategory(spec.query) },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (rowPair.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun EditorialCategoryTile(
    spec: SearchCategoryTileSpec,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(14.dp)

    Box(
        modifier = modifier
            .height(68.dp)
            .arcluneDesktopHover(hoverScale = 1.02f)
            .arclunePress(interactionSource = interactionSource, pressedScale = 0.96f)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(spec.primaryColor, spec.secondaryColor),
                    start = Offset.Zero,
                    end = Offset(400f, 200f)
                )
            )
            .border(1.dp, Color.White.copy(alpha = 0.10f), shape)
            .drawWithContent {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.12f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.88f, size.height * 0.15f),
                        radius = size.maxDimension * 0.72f
                    )
                )
                drawContent()
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = {
                    ArcluneHaptics.click(haptic)
                    onClick()
                }
            )
            .semantics {
                role = Role.Button
                contentDescription = "${spec.label}, ${spec.subtitle}"
            }
    ) {
        Icon(
            imageVector = spec.icon,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.18f),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = 8.dp, y = 8.dp)
                .size(54.dp)
                .rotate(-14f)
        )

        Column(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = spec.label,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = Color(0xFFF7F2F3),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = spec.subtitle,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = Color(0xFFDCD3D5),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Compact editorial offline/empty hint shown on landing when no personal library items
 * or live feed tracks are available (while genre/mood tiles stay immediately usable).
 */
@Composable
internal fun SearchLandingEmptyNote(
    hasError: Boolean,
    errorMessage: String?,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ArcluneTheme.colors
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = ArcluneTheme.spacing.medium),
        shape = RoundedCornerShape(14.dp),
        color = colors.elevatedSurface.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, colors.border.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(colors.accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (hasError) Icons.Outlined.WifiOff else Icons.Outlined.LibraryMusic,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (hasError) "Online discovery unavailable" else "Ready to explore",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.textPrimary,
                    maxLines = 1
                )
                Text(
                    text = errorMessage
                        ?: "Type a song, artist, or tap any mood below to start searching.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (hasError) {
                Text(
                    text = "Retry",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.accent,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button, onClick = onRetry)
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                )
            }
        }
    }
}

/**
 * Glassmorphic Top Result card giving the best matching track clear visual priority on "All".
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SearchTopResultDiscoveryCard(
    item: DiscoveryItem,
    hasFullPlayback: Boolean,
    isPreviewing: Boolean,
    isSaved: Boolean,
    canSave: Boolean,
    onPlayClick: () -> Unit,
    onSaveClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ArcluneTheme.colors
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(18.dp)
    val palette = rememberArtworkPalette(item.artworkUrl?.let(Uri::parse))
    val isItunes = ProviderFormatter.canonicalProviderId(item.provider) == "itunes"
    val effectiveFullPlayback = hasFullPlayback && !isItunes
    val isPreviewOnly = !effectiveFullPlayback &&
        com.arclune.domain.search.SearchPlayabilityFilter.isPlayableHttpUrl(item.previewUrl)
    val canTriggerPlay = effectiveFullPlayback || isPreviewOnly

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SearchSectionHeader(title = "Top Result")
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ArcluneTheme.spacing.medium)
                .arcluneDesktopHover(hoverScale = 1.01f)
                .arclunePress(interactionSource = interactionSource, pressedScale = 0.98f)
                .clip(shape)
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            palette.gradientTop.copy(alpha = 0.72f),
                            colors.cardSurface.copy(alpha = 0.92f)
                        )
                    ),
                    shape
                )
                .border(1.dp, colors.border.copy(alpha = 0.6f), shape)
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = null,
                    enabled = canTriggerPlay,
                    role = Role.Button,
                    onClick = {
                        ArcluneHaptics.click(haptic)
                        onPlayClick()
                    },
                    onLongClick = {
                        ArcluneHaptics.confirm(haptic)
                        onLongClick()
                    }
                )
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                ArcluneArtwork(
                    artworkUri = item.artworkUrl?.let(Uri::parse),
                    contentDescription = "${item.title} artwork",
                    modifier = Modifier.size(72.dp),
                    shape = RoundedCornerShape(12.dp),
                    targetSize = ARTWORK_CAROUSEL_SIZE_PX,
                    variant = ArtworkVariant.CAROUSEL
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = item.artist + if (!item.album.isNullOrBlank()) " • ${item.album}" else "",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SearchCapabilityBadge(
                            isPreviewing = isPreviewing,
                            hasFullPlayback = effectiveFullPlayback,
                            isPreviewOnly = isPreviewOnly
                        )
                        if (item.durationMs > 0) {
                            Text(
                                text = TimeUtils.formatDuration(item.durationMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textMuted
                            )
                        }
                    }
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (canTriggerPlay) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .background(colors.accent)
                                .clickable(role = Role.Button, onClick = onPlayClick)
                                .semantics {
                                    contentDescription = when {
                                        isPreviewing && !effectiveFullPlayback -> "Stop preview of ${item.title}"
                                        isPreviewOnly -> "Preview ${item.title}"
                                        else -> "Play ${item.title}"
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isPreviewing && !effectiveFullPlayback) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                    if (canSave) {
                        IconButton(
                            onClick = onSaveClick,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = if (isSaved) Icons.Outlined.BookmarkAdded else Icons.Outlined.Bookmark,
                                contentDescription = if (isSaved) "Remove ${item.title} from library" else "Save ${item.title} to library",
                                tint = if (isSaved) colors.accent else colors.textSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SearchTopResultLocalCard(
    song: Song,
    isPlaying: Boolean,
    onPlayClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ArcluneTheme.colors
    val shape = RoundedCornerShape(18.dp)
    val palette = rememberArtworkPalette(song.artworkUri)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SearchSectionHeader(title = "Top Result")
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ArcluneTheme.spacing.medium)
                .clip(shape)
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            palette.gradientTop.copy(alpha = 0.72f),
                            colors.cardSurface.copy(alpha = 0.92f)
                        )
                    ),
                    shape
                )
                .border(1.dp, colors.border.copy(alpha = 0.6f), shape)
                .clickable(role = Role.Button, onClick = onPlayClick)
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            ArcluneArtwork(
                artworkUri = song.artworkUri,
                contentDescription = "${song.title} artwork",
                modifier = Modifier.size(72.dp),
                shape = RoundedCornerShape(12.dp),
                targetSize = ARTWORK_CAROUSEL_SIZE_PX,
                variant = ArtworkVariant.CAROUSEL
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = song.artist + if (song.album.isNotBlank()) " • ${song.album}" else "",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Surface(
                    shape = RoundedCornerShape(ArcluneTheme.cornerRadius.pill),
                    color = colors.accent.copy(alpha = 0.14f),
                    border = BorderStroke(0.5.dp, colors.accent.copy(alpha = 0.4f))
                ) {
                    Text(
                        text = if (song.isDownloaded) "IN LIBRARY • OFFLINE" else "IN LIBRARY",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 8.sp,
                            letterSpacing = 0.8.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = colors.accent,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(colors.accent),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Filled.GraphicEq else Icons.Filled.PlayArrow,
                    contentDescription = if (isPlaying) "Playing ${song.title}" else "Play ${song.title}",
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

/**
 * Capability badge keeping full-track vs 30s preview distinction unmistakable.
 */
@Composable
internal fun SearchCapabilityBadge(
    isPreviewing: Boolean,
    hasFullPlayback: Boolean,
    isPreviewOnly: Boolean,
    modifier: Modifier = Modifier
) {
    val colors = ArcluneTheme.colors
    val label = when {
        isPreviewing -> "PLAYING PREVIEW"
        hasFullPlayback -> "FULL PLAY"
        isPreviewOnly -> "PREVIEW"
        else -> "ONLINE"
    }
    val bg = when {
        isPreviewing -> colors.accent.copy(alpha = 0.18f)
        hasFullPlayback -> colors.accent.copy(alpha = 0.12f)
        isPreviewOnly -> colors.elevatedSurface
        else -> colors.secondaryBg
    }
    val stroke = when {
        isPreviewing -> colors.accent.copy(alpha = 0.55f)
        hasFullPlayback -> colors.accent.copy(alpha = 0.35f)
        else -> colors.border.copy(alpha = 0.7f)
    }
    val fg = when {
        isPreviewing || hasFullPlayback -> colors.accent
        isPreviewOnly -> colors.textSecondary
        else -> colors.textMuted
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(ArcluneTheme.cornerRadius.pill),
        color = bg,
        border = BorderStroke(0.5.dp, stroke)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 8.sp,
                letterSpacing = 0.7.sp,
                fontWeight = FontWeight.SemiBold
            ),
            color = fg,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

/**
 * Cover-led album card shelf for the "All" results tab.
 */
@Composable
internal fun SearchResultsAlbumShelf(
    localAlbums: List<Album>,
    remoteAlbums: List<DiscoverRemoteAlbumResult>,
    onAlbumClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ArcluneTheme.colors
    val railState = rememberLazyListState()
    LazyRow(
        state = railState,
        flingBehavior = rememberSnapFlingBehavior(lazyListState = railState),
        contentPadding = PaddingValues(horizontal = ArcluneTheme.spacing.medium),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
    ) {
        items(items = localAlbums, key = { "res_loc_alb_${it.id.value}" }) { album ->
            AlbumResultCard(
                title = album.title,
                subtitle = "${album.artist} • Library",
                artworkUri = album.artworkUri,
                enabled = true,
                onClick = { onAlbumClick(album.id.value) }
            )
        }
        items(
            items = remoteAlbums,
            key = { "res_rem_alb_${it.album.providerId}:${it.album.providerAlbumId}" }
        ) { remote ->
            val routeId = remote.routeId
            AlbumResultCard(
                title = remote.album.title,
                subtitle = remote.album.artist,
                artworkUri = remote.album.artworkUrl?.let(Uri::parse),
                enabled = !routeId.isNullOrBlank(),
                onClick = { routeId?.let(onAlbumClick) }
            )
        }
    }
}

@Composable
private fun AlbumResultCard(
    title: String,
    subtitle: String,
    artworkUri: Uri?,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val colors = ArcluneTheme.colors
    Column(
        modifier = Modifier
            .width(132.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .size(132.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(colors.elevatedSurface),
            contentAlignment = Alignment.Center
        ) {
            if (artworkUri != null) {
                ArcluneArtwork(
                    artworkUri = artworkUri,
                    contentDescription = "$title artwork",
                    modifier = Modifier.fillMaxSize(),
                    shape = RoundedCornerShape(12.dp),
                    targetSize = ARTWORK_CAROUSEL_SIZE_PX
                )
            } else {
                Icon(
                    imageVector = Icons.Outlined.Album,
                    contentDescription = null,
                    tint = colors.accent.copy(alpha = 0.7f),
                    modifier = Modifier.size(34.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            ),
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Profile-style artist row with larger circular portrait and clear navigability affordance.
 */
@Composable
internal fun SearchResultsArtistRow(
    name: String,
    subtitle: String,
    artworkUri: Uri?,
    navigable: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ArcluneTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(enabled = navigable, role = Role.Button, onClick = onClick)
            .padding(horizontal = ArcluneTheme.spacing.medium, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (artworkUri != null) {
            ArcluneArtwork(
                artworkUri = artworkUri,
                contentDescription = "$name portrait",
                modifier = Modifier.size(54.dp),
                shape = CircleShape,
                targetSize = ARTWORK_THUMBNAIL_SIZE_PX
            )
        } else {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(CircleShape)
                    .background(colors.cardSurface)
                    .border(1.dp, colors.border.copy(alpha = 0.55f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Person,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = name,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (navigable) {
            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = "Open artist $name",
                tint = colors.textMuted,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * Structured album row for the dedicated "Albums" results tab.
 */
@Composable
internal fun SearchResultsAlbumRow(
    title: String,
    subtitle: String,
    artworkUri: Uri?,
    navigable: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ArcluneTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(enabled = navigable, role = Role.Button, onClick = onClick)
            .padding(horizontal = ArcluneTheme.spacing.medium, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (artworkUri != null) {
            ArcluneArtwork(
                artworkUri = artworkUri,
                contentDescription = "$title artwork",
                modifier = Modifier.size(56.dp),
                shape = RoundedCornerShape(10.dp),
                targetSize = ARTWORK_THUMBNAIL_SIZE_PX
            )
        } else {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.cardSurface)
                    .border(1.dp, colors.border.copy(alpha = 0.55f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Album,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (navigable) {
            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = "Open album $title",
                tint = colors.textMuted,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

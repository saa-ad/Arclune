package com.arclune.ui.library

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arclune.domain.model.Album
import com.arclune.ui.components.ARTWORK_CAROUSEL_SIZE_PX
import com.arclune.ui.components.ArcluneArtwork
import com.arclune.ui.components.ArcluneButton
import com.arclune.ui.components.ArcluneHaptics
import com.arclune.ui.components.ArtworkVariant
import com.arclune.ui.components.ButtonSize
import com.arclune.ui.components.ButtonVariant
import com.arclune.ui.components.CrimsonHairline
import com.arclune.ui.components.arclunePress
import com.arclune.ui.navigation.collectionSharedArtwork
import com.arclune.ui.theme.ArcluneTheme
import kotlinx.coroutines.launch

@Immutable
internal data class CollectionMetadataFact(
    val label: String,
    val value: String
)

@Immutable
internal data class ArtistSectionAnchor(
    val key: String,
    val label: String,
    val listIndex: Int
)

/**
 * Asymmetric primary CTA group: Classic Crimson Play button, Graphite Shuffle button
 * (with M6 directional 18 deg tilt kick), and persisted Save/Follow micro-interaction button.
 */
@Composable
internal fun CollectionActionGroup(
    enabled: Boolean,
    compact: Boolean,
    onPlayAll: () -> Unit,
    onShuffleAll: () -> Unit,
    saveFollowState: Boolean? = null,
    isSaveFollowBusy: Boolean = false,
    onToggleSaveFollow: (() -> Unit)? = null,
    saveFollowActiveIcon: ImageVector = Icons.Filled.Bookmark,
    saveFollowInactiveIcon: ImageVector = Icons.Outlined.BookmarkBorder,
    saveFollowActiveLabel: String = "Saved",
    saveFollowInactiveLabel: String = "Save",
    centered: Boolean = false,
    modifier: Modifier = Modifier
) {
    val isReducedMotion = ArcluneTheme.isReducedMotion
    val haptic = LocalHapticFeedback.current
    val buttonSize = if (compact) ButtonSize.SMALL else ButtonSize.MEDIUM
    val shape = RoundedCornerShape(12.dp)

    var shuffleTrigger by remember { mutableIntStateOf(0) }
    val shuffleRotation = remember { Animatable(0f) }
    LaunchedEffect(shuffleTrigger) {
        if (shuffleTrigger > 0 && !isReducedMotion) {
            shuffleRotation.snapTo(0f)
            shuffleRotation.animateTo(
                targetValue = 18f,
                animationSpec = tween(durationMillis = 80, easing = EaseOutCubic)
            )
            shuffleRotation.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 100, easing = EaseOutCubic)
            )
        } else {
            shuffleRotation.snapTo(0f)
        }
    }

    val playInteraction = remember { MutableInteractionSource() }
    val shuffleInteraction = remember { MutableInteractionSource() }

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = if (centered) {
            Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)
        } else {
            Arrangement.spacedBy(10.dp, Alignment.Start)
        },
        verticalAlignment = Alignment.CenterVertically
    ) {
        ArcluneButton(
            text = "Play",
            onClick = {
                ArcluneHaptics.click(haptic)
                onPlayAll()
            },
            variant = ButtonVariant.PRIMARY,
            size = buttonSize,
            shape = shape,
            icon = Icons.Filled.PlayArrow,
            enabled = enabled,
            modifier = Modifier
                .widthIn(min = if (compact) 108.dp else 132.dp)
                .sizeIn(minHeight = 48.dp)
                .arclunePress(interactionSource = playInteraction, enabled = enabled, pressedScale = 0.96f)
        )

        val shuffleBg = if (enabled) ArcluneTheme.colors.elevatedSurface else ArcluneTheme.colors.elevatedSurface.copy(alpha = 0.5f)
        val shuffleContent = if (enabled) ArcluneTheme.colors.textPrimary else ArcluneTheme.colors.textMuted
        Box(
            modifier = Modifier
                .widthIn(min = if (compact) 104.dp else 124.dp)
                .height(48.dp)
                .arclunePress(interactionSource = shuffleInteraction, enabled = enabled, pressedScale = 0.96f)
                .clip(shape)
                .background(shuffleBg, shape)
                .border(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.55f), shape)
                .clickable(
                    interactionSource = shuffleInteraction,
                    indication = null,
                    enabled = enabled,
                    role = Role.Button,
                    onClick = {
                        shuffleTrigger++
                        ArcluneHaptics.click(haptic)
                        onShuffleAll()
                    }
                )
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Shuffle,
                    contentDescription = null,
                    tint = shuffleContent,
                    modifier = Modifier
                        .size(18.dp)
                        .graphicsLayer { rotationZ = shuffleRotation.value }
                )
                Text(
                    text = "Shuffle",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = shuffleContent,
                    maxLines = 1
                )
            }
        }

        if (saveFollowState != null && onToggleSaveFollow != null) {
            CollectionSaveFollowButton(
                isActive = saveFollowState,
                isBusy = isSaveFollowBusy,
                activeIcon = saveFollowActiveIcon,
                inactiveIcon = saveFollowInactiveIcon,
                activeLabel = saveFollowActiveLabel,
                inactiveLabel = saveFollowInactiveLabel,
                onToggle = onToggleSaveFollow
            )
        }
    }
}

/**
 * M6 persisted Save Album / Follow Artist micro-interaction button.
 * Animations run ONLY when [isActive] commits from the backing repository/Room stream.
 */
@Composable
internal fun CollectionSaveFollowButton(
    isActive: Boolean,
    isBusy: Boolean,
    activeIcon: ImageVector,
    inactiveIcon: ImageVector,
    activeLabel: String,
    inactiveLabel: String,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val isReducedMotion = ArcluneTheme.isReducedMotion
    val motion = ArcluneTheme.motion
    val interactionSource = remember { MutableInteractionSource() }

    val scaleAnim = remember { Animatable(1.0f) }
    val burstRadius = remember { Animatable(0.4f) }
    val burstAlpha = remember { Animatable(0f) }
    var isFirst by remember { mutableStateOf(true) }

    LaunchedEffect(isActive) {
        if (isFirst) {
            isFirst = false
            return@LaunchedEffect
        }
        if (isReducedMotion) {
            scaleAnim.snapTo(1f)
            burstAlpha.snapTo(0f)
            return@LaunchedEffect
        }
        if (isActive) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            launch {
                scaleAnim.snapTo(0.82f)
                scaleAnim.animateTo(targetValue = 1.0f, animationSpec = motion.springBounce)
            }
            launch {
                burstRadius.snapTo(0.4f)
                burstAlpha.snapTo(0.7f)
                launch {
                    burstRadius.animateTo(
                        targetValue = 1.5f,
                        animationSpec = tween(durationMillis = 350, easing = FastOutSlowInEasing)
                    )
                }
                launch {
                    burstAlpha.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(durationMillis = 350, easing = FastOutSlowInEasing)
                    )
                }
            }
        } else {
            scaleAnim.snapTo(0.88f)
            scaleAnim.animateTo(targetValue = 1.0f, animationSpec = motion.fast)
        }
    }

    val containerBg by animateColorAsState(
        targetValue = if (isActive) {
            ArcluneTheme.colors.accent.copy(alpha = 0.18f)
        } else {
            ArcluneTheme.colors.elevatedSurface
        },
        animationSpec = if (isReducedMotion) snap() else tween(160, easing = FastOutSlowInEasing),
        label = "saveFollowBg"
    )
    val borderTint by animateColorAsState(
        targetValue = if (isActive) {
            ArcluneTheme.colors.accent.copy(alpha = 0.72f)
        } else {
            ArcluneTheme.colors.border.copy(alpha = 0.55f)
        },
        animationSpec = if (isReducedMotion) snap() else tween(160, easing = FastOutSlowInEasing),
        label = "saveFollowBorder"
    )
    val accent = ArcluneTheme.colors.accent
    val iconTint = if (isActive) ArcluneTheme.colors.accentBright else ArcluneTheme.colors.textPrimary
    val labelText = if (isActive) activeLabel else inactiveLabel

    Box(
        modifier = modifier
            .size(48.dp)
            .arclunePress(interactionSource = interactionSource, enabled = !isBusy, pressedScale = 0.90f)
            .clip(CircleShape)
            .background(containerBg, CircleShape)
            .border(1.dp, borderTint, CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = !isBusy,
                role = Role.Button,
                onClick = {
                    ArcluneHaptics.click(haptic)
                    onToggle()
                }
            )
            .semantics(mergeDescendants = true) {
                contentDescription = labelText
                stateDescription = if (isActive) activeLabel else inactiveLabel
                selected = isActive
                role = Role.Button
            },
        contentAlignment = Alignment.Center
    ) {
        if (burstAlpha.value > 0.01f) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val r = (size.minDimension / 2f) * burstRadius.value
                drawCircle(
                    color = accent.copy(alpha = burstAlpha.value),
                    radius = r,
                    style = Stroke(width = 2.dp.toPx())
                )
            }
        }
        if (isBusy) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = ArcluneTheme.colors.accent
            )
        } else {
            AnimatedContent(
                targetState = isActive,
                transitionSpec = {
                    if (isReducedMotion) {
                        androidx.compose.animation.EnterTransition.None togetherWith androidx.compose.animation.ExitTransition.None
                    } else {
                        fadeIn(tween(150, easing = EaseOutCubic)) togetherWith
                            fadeOut(tween(110, easing = EaseOutCubic))
                    }
                },
                label = "saveFollowIcon"
            ) { saved ->
                Icon(
                    imageVector = if (saved) activeIcon else inactiveIcon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier
                        .size(21.dp)
                        .graphicsLayer {
                            scaleX = scaleAnim.value
                            scaleY = scaleAnim.value
                        }
                )
            }
        }
    }
}

/**
 * Progressive section anchor strip shown on ArtistDetailScreen when >= 2 sections exist.
 */
@Composable
internal fun CategoryJumpStrip(
    anchors: List<ArtistSectionAnchor>,
    activeKey: String?,
    onSelect: (ArtistSectionAnchor) -> Unit,
    modifier: Modifier = Modifier
) {
    if (anchors.size < 2) return
    val isReducedMotion = ArcluneTheme.isReducedMotion
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        anchors.forEach { anchor ->
            val isSelected = anchor.key == activeKey
            val pillShape = RoundedCornerShape(999.dp)
            val container by animateColorAsState(
                targetValue = if (isSelected) ArcluneTheme.colors.accent else ArcluneTheme.colors.elevatedSurface,
                animationSpec = if (isReducedMotion) snap() else tween(120, easing = FastOutSlowInEasing),
                label = "jumpPillBg"
            )
            val textColor by animateColorAsState(
                targetValue = if (isSelected) Color.White else ArcluneTheme.colors.textSecondary,
                animationSpec = if (isReducedMotion) snap() else tween(120, easing = FastOutSlowInEasing),
                label = "jumpPillText"
            )
            val interactionSource = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                    .arclunePress(interactionSource = interactionSource, pressedScale = 0.96f)
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        role = Role.Button,
                        onClick = { onSelect(anchor) }
                    )
                    .semantics(mergeDescendants = true) {
                        contentDescription = "Jump to ${anchor.label}"
                        selected = isSelected
                    },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .height(34.dp)
                        .clip(pillShape)
                        .background(container, pillShape)
                        .then(
                            if (isSelected) Modifier
                            else Modifier.border(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.5f), pillShape)
                        )
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = anchor.label,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = textColor,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/**
 * Clean editorial release tile (zero redundant outer card borders).
 */
@Composable
internal fun DiscographyCard(
    album: Album,
    subtitle: String,
    cardWidth: Dp,
    clickable: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val artworkShape = RoundedCornerShape(12.dp)

    val clickMod = if (clickable) {
        Modifier
            .arclunePress(interactionSource = interactionSource, pressedScale = 0.97f)
            .clip(artworkShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = {
                    ArcluneHaptics.click(haptic)
                    onClick()
                }
            )
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = "${album.title}, $subtitle"
            }
    } else {
        Modifier
            .clip(artworkShape)
            .semantics(mergeDescendants = true) {
                contentDescription = "${album.title}, $subtitle"
            }
    }

    Column(
        modifier = modifier
            .width(cardWidth)
            .sizeIn(minHeight = 48.dp)
            .then(clickMod)
            .padding(bottom = 4.dp)
    ) {
        ArcluneArtwork(
            artworkUri = album.artworkUri,
            contentDescription = null,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .collectionSharedArtwork(
                    kind = "album",
                    artworkKey = album.artworkUri?.let { "${album.id.value}|$it" },
                    shape = artworkShape
                )
                .border(1.dp, Color.White.copy(alpha = 0.12f), artworkShape),
            shape = artworkShape,
            targetSize = ARTWORK_CAROUSEL_SIZE_PX,
            variant = ArtworkVariant.STANDARD
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = album.title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = ArcluneTheme.colors.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (subtitle.isNotBlank()) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelMedium,
                color = ArcluneTheme.colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun DiscSectionHeader(
    discNumber: Int,
    trackCount: Int,
    modifier: Modifier = Modifier
) {
    val countText = if (trackCount == 1) "1 track" else "$trackCount tracks"
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 16.dp, bottom = 6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Album,
                    contentDescription = null,
                    tint = ArcluneTheme.colors.textMuted,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Disc $discNumber",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = ArcluneTheme.colors.textPrimary
                )
            }
            Text(
                text = countText,
                style = MaterialTheme.typography.labelMedium,
                color = ArcluneTheme.colors.textMuted
            )
        }
        CrimsonHairline(color = ArcluneTheme.colors.border.copy(alpha = 0.45f))
    }
}

/**
 * Calm recessed Graphite editorial block (#18171A) hosting verified Bio (if available)
 * and key-value facts/provenance. Omits all empty/absent data cleanly.
 */
@Composable
internal fun EditorialMetadataBlock(
    title: String,
    bio: String?,
    facts: List<CollectionMetadataFact>,
    modifier: Modifier = Modifier
) {
    val cleanBio = bio?.trim()?.takeIf { it.isNotBlank() }
    val validFacts = facts.filter { it.label.isNotBlank() && it.value.isNotBlank() }
    if (cleanBio == null && validFacts.isEmpty()) return

    val isReducedMotion = ArcluneTheme.isReducedMotion
    val motion = ArcluneTheme.motion
    var bioExpanded by remember(cleanBio) { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 20.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(ArcluneTheme.colors.secondaryBg, RoundedCornerShape(14.dp))
            .border(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
            .padding(16.dp)
            .then(
                if (isReducedMotion) Modifier
                else Modifier.animateContentSize(animationSpec = motion.expandShort)
            ),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp
            ),
            color = ArcluneTheme.colors.textMuted
        )

        if (cleanBio != null) {
            var bioTruncated by remember(cleanBio) { mutableStateOf(false) }
            Text(
                text = cleanBio,
                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
                color = ArcluneTheme.colors.textSecondary,
                maxLines = if (bioExpanded) Int.MAX_VALUE else 4,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { result ->
                    if (!bioExpanded) {
                        bioTruncated = result.hasVisualOverflow
                    }
                }
            )
            if (bioTruncated || bioExpanded) {
                Box(
                    modifier = Modifier
                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .clickable(role = Role.Button) { bioExpanded = !bioExpanded },
                    contentAlignment = Alignment.CenterStart
                ) {
                    Text(
                        text = if (bioExpanded) "Show less" else "Read more",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = ArcluneTheme.colors.accentBright
                    )
                }
            }
            if (validFacts.isNotEmpty()) {
                CrimsonHairline(color = ArcluneTheme.colors.border.copy(alpha = 0.35f))
            }
        }

        validFacts.forEach { fact ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    text = fact.label,
                    style = MaterialTheme.typography.bodySmall,
                    color = ArcluneTheme.colors.textMuted,
                    modifier = Modifier.padding(end = 16.dp)
                )
                Text(
                    text = fact.value,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = ArcluneTheme.colors.textPrimary,
                    textAlign = TextAlign.End,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
            }
        }
    }
}

/**
 * Compact Retry/Status strip with single 360-deg icon spin kick on explicit retry (M6).
 */
@Composable
internal fun CollectionSectionStatusStrip(
    message: String,
    onRetry: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val isReducedMotion = ArcluneTheme.isReducedMotion
    var retryKickCount by remember { mutableIntStateOf(0) }
    val retryRotation = remember { Animatable(0f) }

    LaunchedEffect(retryKickCount) {
        if (retryKickCount > 0 && !isReducedMotion) {
            retryRotation.snapTo(0f)
            retryRotation.animateTo(
                targetValue = 360f,
                animationSpec = tween(durationMillis = 320, easing = EaseOutCubic)
            )
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(ArcluneTheme.colors.elevatedSurface.copy(alpha = 0.6f))
            .border(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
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
        if (onRetry != null) {
            Spacer(modifier = Modifier.width(12.dp))
            Box(
                modifier = Modifier
                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(ArcluneTheme.colors.secondaryBg, RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button) {
                        retryKickCount++
                        onRetry()
                    }
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = null,
                        tint = ArcluneTheme.colors.accentBright,
                        modifier = Modifier
                            .size(16.dp)
                            .graphicsLayer { rotationZ = retryRotation.value }
                    )
                    Text(
                        text = "Retry",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = ArcluneTheme.colors.accentBright
                    )
                }
            }
        }
    }
}

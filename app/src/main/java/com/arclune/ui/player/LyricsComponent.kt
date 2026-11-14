package com.arclune.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arclune.domain.lyrics.LyricsSynchronizer
import com.arclune.domain.model.LyricsLine
import com.arclune.domain.model.LyricsState
import com.arclune.domain.model.SyncedLine
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.theme.ArcluneThemeVariant
import com.arclune.ui.theme.SketchPencilUnderline
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Top-level screen composable that binds [MainPlayerViewModel] to [LyricsComponent].
 */
@Composable
fun LyricsScreen(
    viewModel: MainPlayerViewModel,
    modifier: Modifier = Modifier,
    onLineClick: ((SyncedLine) -> Unit)? = null
) {
    val lyricsState by viewModel.lyricsState.collectAsStateWithLifecycle()
    val syncOffsetMs by viewModel.syncOffsetMs.collectAsStateWithLifecycle()

    LyricsComponent(
        lyricsState = lyricsState,
        currentPlaybackPositionMs = { viewModel.currentPlaybackPositionMs.value },
        syncOffsetMs = syncOffsetMs,
        onOffsetChange = { viewModel.setSyncOffsetMs(it) },
        onRefreshLyrics = { viewModel.refreshLyrics() },
        isMaximized = true,
        modifier = modifier,
        onLineClick = onLineClick ?: { line ->
            viewModel.playbackController.seekTo(line.timeMs)
        }
    )
}

/**
 * Reusable Jetpack Compose component that renders lyrics according to [LyricsState].
 * Completely unboxed: displays lyrics directly on the screen without enclosing cards or borders.
 *
 * Supports progressive karaoke word highlighting, centered auto-scrolling, manual scroll override,
 * and a floating "Sync to Song" action.
 */
@Composable
fun LyricsComponent(
    lyricsState: LyricsState,
    currentPlaybackPositionMs: () -> Long,
    modifier: Modifier = Modifier,
    syncOffsetMs: Long = 0L,
    onOffsetChange: ((Long) -> Unit)? = null,
    onRefreshLyrics: (() -> Unit)? = null,
    isMaximized: Boolean = false,
    onLineClick: ((SyncedLine) -> Unit)? = null
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        when (lyricsState) {
            is LyricsState.Searching -> {
                LyricsSearchingView(message = lyricsState.message)
            }

            is LyricsState.TryingAnotherSource -> {
                LyricsSearchingView(message = lyricsState.message)
            }

            is LyricsState.TemporarilyUnavailable -> {
                LyricsTemporarilyUnavailableView(
                    message = lyricsState.message,
                    onRetry = onRefreshLyrics
                )
            }

            is LyricsState.Unavailable,
            is LyricsState.NotFound -> {
                LyricsUnavailableView(onRefresh = onRefreshLyrics)
            }

            is LyricsState.Plain -> {
                LyricsPlainView(
                    text = lyricsState.text,
                    isMaximized = isMaximized
                )
            }

            is LyricsState.Synced -> {
                val effectiveOffset = if (onOffsetChange != null) syncOffsetMs else lyricsState.offsetMs
                LyricsSyncedView(
                    lines = lyricsState.lines,
                    currentPlaybackPositionMs = currentPlaybackPositionMs,
                    offsetMs = effectiveOffset,
                    onOffsetChange = onOffsetChange,
                    isMaximized = isMaximized,
                    onLineClick = onLineClick
                )
            }
        }
    }
}

/**
 * Overload of [LyricsComponent] accepting a static/direct position value.
 */
@Composable
fun LyricsComponent(
    lyricsState: LyricsState,
    currentPlaybackPositionMs: Long,
    modifier: Modifier = Modifier,
    syncOffsetMs: Long = 0L,
    onOffsetChange: ((Long) -> Unit)? = null,
    onRefreshLyrics: (() -> Unit)? = null,
    isMaximized: Boolean = false,
    onLineClick: ((SyncedLine) -> Unit)? = null
) = LyricsComponent(
    lyricsState = lyricsState,
    currentPlaybackPositionMs = { currentPlaybackPositionMs },
    syncOffsetMs = syncOffsetMs,
    onOffsetChange = onOffsetChange,
    onRefreshLyrics = onRefreshLyrics,
    isMaximized = isMaximized,
    modifier = modifier,
    onLineClick = onLineClick
)

/**
 * Active search state displaying transparent progress messages ("Searching for lyrics...", "Trying NetEase...").
 */
@Composable
private fun LyricsSearchingView(
    message: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(ArcluneTheme.spacing.large),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        CircularProgressIndicator(
            color = ArcluneTheme.colors.accent,
            strokeWidth = 2.dp,
            modifier = Modifier.size(28.dp)
        )
        Spacer(modifier = Modifier.height(ArcluneTheme.spacing.medium))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.4.sp
            ),
            color = ArcluneTheme.colors.textMuted,
            textAlign = TextAlign.Center
        )
    }
}

/**
 * Temporary network or timeout state with clear retry prompt.
 */
@Composable
private fun LyricsTemporarilyUnavailableView(
    message: String,
    onRetry: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(ArcluneTheme.spacing.large),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Default.Refresh,
            contentDescription = null,
            tint = ArcluneTheme.colors.accent.copy(alpha = 0.8f),
            modifier = Modifier.size(36.dp)
        )
        Spacer(modifier = Modifier.height(ArcluneTheme.spacing.small))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = ArcluneTheme.colors.textMuted,
            textAlign = TextAlign.Center
        )
        if (onRetry != null) {
            Spacer(modifier = Modifier.height(ArcluneTheme.spacing.small))
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(ArcluneTheme.colors.accent.copy(alpha = 0.15f))
                    .clickable { onRetry() }
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Tap to retry",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        color = ArcluneTheme.colors.accent
                    )
                )
            }
        }
    }
}

/**
 * Fallback when all applicable providers have been exhausted and no lyrics were found.
 */
@Composable
private fun LyricsUnavailableView(
    onRefresh: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(ArcluneTheme.spacing.large),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Default.MusicOff,
            contentDescription = null,
            tint = ArcluneTheme.colors.textMuted.copy(alpha = 0.45f),
            modifier = Modifier.size(40.dp)
        )
        Spacer(modifier = Modifier.height(ArcluneTheme.spacing.small))
        Text(
            text = "Lyrics not available for this track",
            style = MaterialTheme.typography.bodyMedium,
            color = ArcluneTheme.colors.textMuted,
            textAlign = TextAlign.Center
        )
        if (onRefresh != null) {
            Spacer(modifier = Modifier.height(ArcluneTheme.spacing.small))
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(ArcluneTheme.colors.elevatedSurface.copy(alpha = 0.6f))
                    .clickable { onRefresh() }
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = null,
                    tint = ArcluneTheme.colors.accent,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "Search again",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Medium,
                        color = ArcluneTheme.colors.accent
                    )
                )
            }
        }
    }
}

/**
 * Scrollable text block for plain unsynchronized lyrics without truncation.
 */
@Composable
private fun LyricsPlainView(
    text: String,
    isMaximized: Boolean = false,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(
                horizontal = if (isMaximized) ArcluneTheme.spacing.large else ArcluneTheme.spacing.medium,
                vertical = if (isMaximized) 40.dp else 12.dp
            ),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFFE5A93C).copy(alpha = 0.15f))
                .border(1.dp, Color(0xFFE5A93C).copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "UNSYNCHRONIZED LYRICS",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                ),
                color = Color(0xFFE5A93C)
            )
        }
        Spacer(modifier = Modifier.height(ArcluneTheme.spacing.medium))

        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontSize = if (isMaximized) 17.sp else 15.sp,
                lineHeight = if (isMaximized) 32.sp else 26.sp,
                letterSpacing = 0.3.sp
            ),
            color = ArcluneTheme.colors.textPrimary.copy(alpha = 0.9f),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/**
 * Synchronized lyrics with:
 * - Unboxed layout directly integrated into screen.
 * - Progressive karaoke word-level highlighting with vibrant crimson glow.
 * - Deep crimson active line emphasis.
 * - Multiline verse expansion with zero ellipsis truncation.
 * - Centered auto-scrolling with manual scroll override.
 * - Floating "Sync to Song" button when auto-scroll is suspended.
 */
@Composable
private fun LyricsSyncedView(
    lines: List<SyncedLine>,
    currentPlaybackPositionMs: () -> Long,
    offsetMs: Long,
    onOffsetChange: ((Long) -> Unit)?,
    isMaximized: Boolean,
    modifier: Modifier = Modifier,
    onLineClick: ((SyncedLine) -> Unit)? = null
) {
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()

    // Local position state updated at 40ms interval for smooth syllable karaoke animation
    var rawPositionMs by remember { mutableLongStateOf(currentPlaybackPositionMs()) }

    LaunchedEffect(Unit) {
        while (isActive) {
            rawPositionMs = currentPlaybackPositionMs()
            delay(40L)
        }
    }

    val effectivePositionMs = rawPositionMs + offsetMs

    // Active line index resolved via binary search without gap flushes
    val activeIndex by remember(lines, effectivePositionMs) {
        derivedStateOf {
            findActiveLineIndex(lines, effectivePositionMs)
        }
    }

    // Manual scroll suspension and "Sync to Song" button
    val isUserDragging by listState.interactionSource.collectIsDraggedAsState()
    var isAutoScrollSuspended by remember { mutableStateOf(false) }

    LaunchedEffect(isUserDragging) {
        if (isUserDragging) {
            isAutoScrollSuspended = true
        }
    }

    // Reset suspension when lines list changes (e.g. song change)
    LaunchedEffect(lines) {
        isAutoScrollSuspended = false
    }

    val syncedReducedMotion = ArcluneTheme.isReducedMotion

    // Centered auto-scrolling when auto-scroll is active
    LaunchedEffect(activeIndex, isAutoScrollSuspended) {
        if (isAutoScrollSuspended) return@LaunchedEffect
        if (activeIndex !in lines.indices) return@LaunchedEffect

        val viewportHeight = listState.layoutInfo.viewportSize.height
        val targetOffset = if (viewportHeight > 0) {
            if (isMaximized) -(viewportHeight / 3) else -(viewportHeight / 4)
        } else 0

        if (syncedReducedMotion) {
            listState.scrollToItem(
                index = activeIndex,
                scrollOffset = targetOffset
            )
        } else {
            listState.animateScrollToItem(
                index = activeIndex,
                scrollOffset = targetOffset
            )
        }
    }

    var isOffsetSliderExpanded by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            contentPadding = PaddingValues(
                top = if (isMaximized) 180.dp else 40.dp,
                bottom = if (isMaximized) 220.dp else 44.dp,
                start = if (isMaximized) ArcluneTheme.spacing.medium else ArcluneTheme.spacing.small,
                end = if (isMaximized) ArcluneTheme.spacing.medium else ArcluneTheme.spacing.small
            )
        ) {
            itemsIndexed(
                items = lines,
                key = { index, line -> "${line.timeMs}_$index" }
            ) { index, line ->
                val isActive = index == activeIndex
                val distance = kotlin.math.abs(index - activeIndex)
                SyncedLyricLineRow(
                    line = line,
                    isActive = isActive,
                    distance = distance,
                    isMaximized = isMaximized,
                    effectivePositionMs = if (isActive) effectivePositionMs else Long.MIN_VALUE,
                    onClick = onLineClick?.let { { it(line) } }
                )
            }
        }

        // Floating "Sync to Song" button when user manually scrolls
        AnimatedVisibility(
            visible = isAutoScrollSuspended && activeIndex in lines.indices,
            enter = fadeIn(animationSpec = ArcluneTheme.motion.medium),
            exit = fadeOut(animationSpec = ArcluneTheme.motion.medium),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = if (isMaximized) 72.dp else 8.dp)
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(ArcluneTheme.colors.accent)
                    .clickable {
                        isAutoScrollSuspended = false
                        coroutineScope.launch {
                            val viewportHeight = listState.layoutInfo.viewportSize.height
                            val targetOffset = if (viewportHeight > 0) -(viewportHeight / 3) else 0
                            listState.animateScrollToItem(
                                index = activeIndex.coerceIn(0, lines.lastIndex),
                                scrollOffset = targetOffset
                            )
                        }
                    }
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Sync,
                    contentDescription = "Sync to Song",
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Sync to Song",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.5.sp
                    ),
                    color = Color.White
                )
            }
        }

        // Lyrics Sync Offset Slider Control (Fine-tuning)
        if (onOffsetChange != null && isMaximized) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                AnimatedVisibility(
                    visible = isOffsetSliderExpanded,
                    enter = if (syncedReducedMotion) EnterTransition.None
                    else fadeIn(animationSpec = ArcluneTheme.motion.medium),
                    exit = if (syncedReducedMotion) ExitTransition.None
                    else fadeOut(animationSpec = ArcluneTheme.motion.medium)
                ) {
                    Row(
                        modifier = Modifier
                            .background(
                                color = ArcluneTheme.colors.elevatedSurface.copy(alpha = 0.95f),
                                shape = RoundedCornerShape(24.dp)
                            )
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { onOffsetChange(0L) },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.RestartAlt,
                                contentDescription = "Reset offset",
                                tint = ArcluneTheme.colors.accent,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(6.dp))

                        Text(
                            text = "${if (offsetMs > 0) "+" else ""}${offsetMs}ms",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = ArcluneTheme.colors.textPrimary,
                            modifier = Modifier.width(64.dp),
                            textAlign = TextAlign.Center
                        )

                        Slider(
                            value = offsetMs.toFloat(),
                            onValueChange = { onOffsetChange(it.toLong()) },
                            valueRange = -5000f..5000f,
                            colors = SliderDefaults.colors(
                                thumbColor = ArcluneTheme.colors.accent,
                                activeTrackColor = ArcluneTheme.colors.accent,
                                inactiveTrackColor = ArcluneTheme.colors.accent.copy(alpha = 0.25f)
                            ),
                            modifier = Modifier.width(160.dp)
                        )

                        Spacer(modifier = Modifier.width(4.dp))

                        IconButton(
                            onClick = { isOffsetSliderExpanded = false },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Tune,
                                contentDescription = "Close sync slider",
                                tint = ArcluneTheme.colors.accent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                AnimatedVisibility(
                    visible = !isOffsetSliderExpanded,
                    enter = if (syncedReducedMotion) EnterTransition.None
                    else fadeIn(animationSpec = ArcluneTheme.motion.medium),
                    exit = if (syncedReducedMotion) ExitTransition.None
                    else fadeOut(animationSpec = ArcluneTheme.motion.medium)
                ) {
                    Row(
                        modifier = Modifier
                            .background(
                                color = ArcluneTheme.colors.elevatedSurface.copy(alpha = 0.85f),
                                shape = RoundedCornerShape(20.dp)
                            )
                            .clickable { isOffsetSliderExpanded = true }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = "Open lyrics sync slider",
                            tint = if (offsetMs != 0L) ArcluneTheme.colors.accent else ArcluneTheme.colors.textMuted,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (offsetMs != 0L) "Sync: ${if (offsetMs > 0) "+" else ""}${offsetMs}ms" else "Lyrics Sync",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = if (offsetMs != 0L) ArcluneTheme.colors.accent else ArcluneTheme.colors.textMuted
                        )
                    }
                }
            }
        }
    }
}

/**
 * Single synchronized lyric line row:
 * - Never truncates with ellipses; multiline verses naturally expand in height.
 * - Word-level progressive karaoke synchronization with vibrant crimson glow on active word.
 * - Deep crimson emphasis for active line; soft distance fading for context lines.
 */
@Composable
private fun SyncedLyricLineRow(
    line: SyncedLine,
    isActive: Boolean,
    distance: Int,
    isMaximized: Boolean,
    effectivePositionMs: Long,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isReducedMotion = ArcluneTheme.isReducedMotion

    val targetAlpha = when {
        isActive -> 1.0f
        distance == 1 -> if (isMaximized) 0.65f else 0.55f
        distance == 2 -> if (isMaximized) 0.45f else 0.35f
        else -> if (isMaximized) 0.25f else 0.20f
    }

    val textAlpha by animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = if (isReducedMotion) tween(0) else ArcluneTheme.motion.medium,
        label = "lyric_line_alpha"
    )

    val targetFontSize = when {
        isMaximized && isActive -> 22f
        isMaximized -> 16f
        isActive -> 17f
        else -> 13f
    }

    val fontSize by animateFloatAsState(
        targetValue = targetFontSize,
        animationSpec = if (isReducedMotion) tween(0) else ArcluneTheme.motion.medium,
        label = "lyric_line_size"
    )

    val textColor by animateColorAsState(
        targetValue = if (isActive) ArcluneTheme.colors.accent else ArcluneTheme.colors.textMuted,
        animationSpec = if (isReducedMotion) tween(0) else ArcluneTheme.motion.colorMedium,
        label = "lyric_line_color"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onClick
                    )
                } else Modifier
            )
            .padding(vertical = if (isMaximized) 8.dp else 4.dp, horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        if (line.words.isNotEmpty()) {
            // Progressive Word-Level Karaoke Synchronization
            val activeWordGlow = Shadow(
                color = ArcluneTheme.colors.accent.copy(alpha = 0.85f),
                blurRadius = 14f
            )

            val annotatedString = buildAnnotatedString {
                for (i in line.words.indices) {
                    val word = line.words[i]
                    val isPast = isActive && effectivePositionMs >= word.endMs
                    val isCurrentlySinging = isActive && effectivePositionMs in word.startMs..word.endMs

                    val spanStyle = when {
                        !isActive -> {
                            SpanStyle(
                                color = textColor.copy(alpha = textAlpha),
                                fontWeight = FontWeight.Normal
                            )
                        }
                        isCurrentlySinging -> {
                            // Current word: vibrant crimson illumination + glowing shadow
                            SpanStyle(
                                color = ArcluneTheme.colors.accent,
                                fontWeight = FontWeight.Black,
                                shadow = activeWordGlow
                            )
                        }
                        isPast -> {
                            // Completed sung words: solid crimson bold
                            SpanStyle(
                                color = ArcluneTheme.colors.accent,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        else -> {
                            // Upcoming words in active line: semi-muted
                            SpanStyle(
                                color = ArcluneTheme.colors.textMuted.copy(alpha = 0.55f),
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    withStyle(spanStyle) {
                        append(word.text)
                    }
                    if (i < line.words.lastIndex) {
                        append(" ")
                    }
                }
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = annotatedString,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = fontSize.sp,
                        lineHeight = (fontSize * 1.55f).sp
                    ),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                if (isActive && ArcluneTheme.config.variant == ArcluneThemeVariant.SKETCH) {
                    SketchPencilUnderline()
                }
            }
        } else {
            // Standard line-level highlight fallback (clean multiline expansion)
            val lineShadow = if (isActive) Shadow(
                color = ArcluneTheme.colors.accent.copy(alpha = 0.5f),
                blurRadius = 10f
            ) else null

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = line.text,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                        fontSize = fontSize.sp,
                        lineHeight = (fontSize * 1.55f).sp,
                        shadow = lineShadow
                    ),
                    color = textColor.copy(alpha = textAlpha),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                if (isActive && ArcluneTheme.config.variant == ArcluneThemeVariant.SKETCH) {
                    SketchPencilUnderline()
                }
            }
        }
    }
}

/**
 * Calculates the active lyric line index using binary search O(log N).
 * The line remains active until the next line starts.
 */
internal fun findActiveLineIndex(lines: List<SyncedLine>, positionMs: Long): Int {
    if (lines.isEmpty() || positionMs < lines[0].timeMs) return -1
    var low = 0
    var high = lines.lastIndex
    var result = 0
    while (low <= high) {
        val mid = (low + high) ushr 1
        if (lines[mid].timeMs <= positionMs) {
            result = mid
            low = mid + 1
        } else {
            high = mid - 1
        }
    }
    return result
}

package com.arclune.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Tune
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arclune.domain.model.LyricsState
import com.arclune.domain.model.SyncedLine
import com.arclune.ui.theme.ArcluneTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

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
        modifier = modifier,
        onLineClick = onLineClick ?: { line ->
            viewModel.playbackController.seekTo(line.timeMs)
        }
    )
}

/**
 * Reusable Jetpack Compose component that renders lyrics according to [LyricsState].
 *
 * Performance guarantee: [currentPlaybackPositionMs] is passed as a lambda provider to
 * isolate high-frequency position ticks strictly to the lyrics component and active line
 * calculation without triggering unnecessary parent recompositions.
 */
@Composable
fun LyricsComponent(
    lyricsState: LyricsState,
    currentPlaybackPositionMs: () -> Long,
    modifier: Modifier = Modifier,
    syncOffsetMs: Long = 0L,
    onOffsetChange: ((Long) -> Unit)? = null,
    onLineClick: ((SyncedLine) -> Unit)? = null
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        when (lyricsState) {
            is LyricsState.Unavailable,
            is LyricsState.NotFound -> {
                LyricsUnavailableView()
            }

            is LyricsState.Plain -> {
                LyricsPlainView(text = lyricsState.text)
            }

            is LyricsState.Synced -> {
                val effectiveOffset = if (onOffsetChange != null) syncOffsetMs else lyricsState.offsetMs
                LyricsSyncedView(
                    lines = lyricsState.lines,
                    currentPlaybackPositionMs = currentPlaybackPositionMs,
                    offsetMs = effectiveOffset,
                    onOffsetChange = onOffsetChange,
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
    onLineClick: ((SyncedLine) -> Unit)? = null
) = LyricsComponent(
    lyricsState = lyricsState,
    currentPlaybackPositionMs = { currentPlaybackPositionMs },
    syncOffsetMs = syncOffsetMs,
    onOffsetChange = onOffsetChange,
    modifier = modifier,
    onLineClick = onLineClick
)

/**
 * SCENARIO 1: Subtle, aesthetically pleasing fallback when lyrics are unavailable.
 */
@Composable
private fun LyricsUnavailableView(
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
            tint = ArcluneTheme.colors.textMuted.copy(alpha = 0.5f),
            modifier = Modifier.size(44.dp)
        )
        Spacer(modifier = Modifier.height(ArcluneTheme.spacing.medium))
        Text(
            text = "Lyrics not available for this track",
            style = MaterialTheme.typography.bodyMedium,
            color = ArcluneTheme.colors.textMuted,
            textAlign = TextAlign.Center
        )
    }
}

/**
 * SCENARIO 2: Vertically scrollable text block for plain lyrics.
 */
@Composable
private fun LyricsPlainView(
    text: String,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()

    Box(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(
                horizontal = ArcluneTheme.spacing.large,
                vertical = ArcluneTheme.spacing.extraLarge
            ),
        contentAlignment = Alignment.TopCenter
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontSize = 16.sp,
                lineHeight = 30.sp,
                letterSpacing = 0.3.sp
            ),
            color = ArcluneTheme.colors.textPrimary.copy(alpha = 0.9f),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/**
 * SCENARIO 3: Synchronized lyrics with active line/word highlighting, smooth auto-scroll,
 * manual scroll override, and a lyrics sync offset slider (-5000ms to +5000ms).
 */
@Composable
private fun LyricsSyncedView(
    lines: List<SyncedLine>,
    currentPlaybackPositionMs: () -> Long,
    offsetMs: Long,
    onOffsetChange: ((Long) -> Unit)?,
    modifier: Modifier = Modifier,
    onLineClick: ((SyncedLine) -> Unit)? = null
) {
    val listState = rememberLazyListState()

    // Local position state updated on high-frequency tick without recomposing parents
    var rawPositionMs by remember { mutableLongStateOf(currentPlaybackPositionMs()) }

    LaunchedEffect(Unit) {
        while (isActive) {
            rawPositionMs = currentPlaybackPositionMs()
            delay(50L) // 50ms tick ensures smooth syllable-level gradient animation
        }
    }

    // Effective position with user-defined drift offset applied
    val effectivePositionMs = rawPositionMs + offsetMs

    // Active line index resolved via efficient binary search
    val activeIndex by remember(lines, effectivePositionMs) {
        derivedStateOf {
            findActiveLineIndex(lines, effectivePositionMs)
        }
    }

    // Manual override tracking: pause auto-scrolling when user drags, resume after inactivity
    val isUserDragging by listState.interactionSource.collectIsDraggedAsState()
    var userScrolledTimeMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(isUserDragging) {
        if (isUserDragging) {
            userScrolledTimeMs = System.currentTimeMillis()
        }
    }

    // Smooth Auto-scroll with manual override pause
    LaunchedEffect(activeIndex, userScrolledTimeMs) {
        if (activeIndex < 0 || activeIndex >= lines.size) return@LaunchedEffect

        val elapsed = System.currentTimeMillis() - userScrolledTimeMs
        val pauseDurationMs = 3000L
        if (elapsed < pauseDurationMs) {
            delay(pauseDurationMs - elapsed)
        }

        // Center the active line in the viewport
        val viewportHeight = listState.layoutInfo.viewportSize.height
        val targetOffset = if (viewportHeight > 0) -(viewportHeight / 3) else 0

        listState.animateScrollToItem(
            index = activeIndex,
            scrollOffset = targetOffset
        )
    }

    var isOffsetSliderExpanded by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            contentPadding = PaddingValues(
                top = 180.dp,
                bottom = 220.dp,
                start = ArcluneTheme.spacing.medium,
                end = ArcluneTheme.spacing.medium
            )
        ) {
            itemsIndexed(
                items = lines,
                key = { index, line -> "${line.timeMs}_$index" }
            ) { index, line ->
                val isActive = index == activeIndex
                SyncedLyricLineRow(
                    line = line,
                    isActive = isActive,
                    effectivePositionMs = effectivePositionMs,
                    onClick = onLineClick?.let { { it(line) } }
                )
            }
        }

        // Lyrics Sync Offset Slider Control (Task 2)
        if (onOffsetChange != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                AnimatedVisibility(
                    visible = isOffsetSliderExpanded,
                    enter = fadeIn(),
                    exit = fadeOut()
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
                    enter = fadeIn(),
                    exit = fadeOut()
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
 * Line item for synchronized lyrics.
 * - Word-level syllable synchronization with animating gradient mask or color tint (Task 3).
 * - Standard line-level highlight fallback when syllable data is absent.
 */
@Composable
private fun SyncedLyricLineRow(
    line: SyncedLine,
    isActive: Boolean,
    effectivePositionMs: Long,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val textColor by animateColorAsState(
        targetValue = if (isActive) ArcluneTheme.colors.accent else ArcluneTheme.colors.textMuted,
        animationSpec = tween(durationMillis = 300),
        label = "lyric_row_color"
    )
    val textAlpha by animateFloatAsState(
        targetValue = if (isActive) 1.0f else 0.45f,
        animationSpec = tween(durationMillis = 300),
        label = "lyric_row_alpha"
    )
    val fontSize by animateFloatAsState(
        targetValue = if (isActive) 19f else 15f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "lyric_row_size"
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
            .padding(vertical = 10.dp, horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        if (line.words.isNotEmpty()) {
            // Task 3: Word-level (Syllable) Synchronization
            val annotatedString = buildAnnotatedString {
                for (i in line.words.indices) {
                    val word = line.words[i]
                    val duration = maxOf(1L, word.endMs - word.startMs)
                    val wordProgress = when {
                        effectivePositionMs <= word.startMs -> 0f
                        effectivePositionMs >= word.endMs -> 1f
                        else -> ((effectivePositionMs - word.startMs).toFloat() / duration.toFloat()).coerceIn(0f, 1f)
                    }

                    val spanStyle = if (!isActive) {
                        SpanStyle(color = ArcluneTheme.colors.textMuted.copy(alpha = 0.45f))
                    } else if (wordProgress >= 1f) {
                        SpanStyle(
                            color = ArcluneTheme.colors.accent,
                            fontWeight = FontWeight.Bold
                        )
                    } else if (wordProgress <= 0f) {
                        SpanStyle(
                            color = ArcluneTheme.colors.textMuted.copy(alpha = 0.6f),
                            fontWeight = FontWeight.Medium
                        )
                    } else {
                        // Animating gradient mask for active syllable in progress
                        SpanStyle(
                            brush = Brush.horizontalGradient(
                                0.0f to ArcluneTheme.colors.accent,
                                wordProgress to ArcluneTheme.colors.accent,
                                (wordProgress + 0.06f).coerceAtMost(1f) to ArcluneTheme.colors.textMuted.copy(alpha = 0.6f),
                                1.0f to ArcluneTheme.colors.textMuted.copy(alpha = 0.6f)
                            ),
                            fontWeight = FontWeight.Bold
                        )
                    }

                    withStyle(spanStyle) {
                        append(word.text)
                    }
                    if (i < line.words.lastIndex) {
                        append(" ")
                    }
                }
            }

            Text(
                text = annotatedString,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = fontSize.sp,
                    lineHeight = (fontSize * 1.55f).sp
                ),
                textAlign = TextAlign.Center
            )
        } else {
            // Standard line-level highlight fallback
            Text(
                text = line.text,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                    fontSize = fontSize.sp,
                    lineHeight = (fontSize * 1.55f).sp
                ),
                color = textColor.copy(alpha = textAlpha),
                textAlign = TextAlign.Center
            )
        }
    }
}

/**
 * Calculates the active lyric line index using binary search O(log N).
 * Returns -1 if playback position is before the first timestamp.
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

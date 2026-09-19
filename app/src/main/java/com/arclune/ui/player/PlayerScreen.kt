package com.arclune.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.RepeatOne
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arclune.core.util.TimeUtils
import com.arclune.domain.model.RepeatMode
import com.arclune.domain.model.ShuffleState
import com.arclune.ui.components.ArcluneArtwork
import com.arclune.ui.components.EmptyState
import com.arclune.ui.theme.ArcluneTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(
    viewModel: MainPlayerViewModel,
    onNavigateBack: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val playbackState by viewModel.playbackController.playbackState.collectAsStateWithLifecycle()
    val song = playbackState.currentSong

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = ArcluneTheme.colors.primaryBg,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back",
                            tint = ArcluneTheme.colors.textPrimary
                        )
                    }
                },
                title = {
                    Text(
                        text = "Now Playing",
                        style = MaterialTheme.typography.titleMedium,
                        color = ArcluneTheme.colors.textPrimary
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = ArcluneTheme.colors.primaryBg
                )
            )
        }
    ) { innerPadding ->
        if (song == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                EmptyState(
                    icon = Icons.Outlined.GraphicEq,
                    title = "No Track Playing",
                    description = "Select a track from your library to start listening."
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = ArcluneTheme.spacing.large),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Spacer(modifier = Modifier.height(ArcluneTheme.spacing.small))

                ArcluneArtwork(
                    artworkUri = song.artworkUri,
                    contentDescription = "${song.title} artwork",
                    shape = RoundedCornerShape(ArcluneTheme.cornerRadius.large),
                    iconSize = 64.dp,
                    modifier = Modifier
                        .fillMaxWidth(0.85f)
                        .aspectRatio(1f)
                )

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = song.title,
                        style = MaterialTheme.typography.displayLarge,
                        color = ArcluneTheme.colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(ArcluneTheme.spacing.extraSmall))

                    Text(
                        text = song.artist,
                        style = MaterialTheme.typography.bodyLarge,
                        color = ArcluneTheme.colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )

                    if (song.album.isNotBlank() && song.album != "Unknown Album") {
                        Text(
                            text = song.album,
                            style = MaterialTheme.typography.bodyMedium,
                            color = ArcluneTheme.colors.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                // Progress Slider & Timestamps
                Column(modifier = Modifier.fillMaxWidth()) {
                    val duration = if (playbackState.durationMs > 0) playbackState.durationMs else 1L
                    val position = playbackState.currentPositionMs.coerceIn(0L, duration)

                    Slider(
                        value = position.toFloat(),
                        onValueChange = { newPosition ->
                            viewModel.playbackController.seekTo(newPosition.toLong())
                        },
                        valueRange = 0f..duration.toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = ArcluneTheme.colors.accent,
                            activeTrackColor = ArcluneTheme.colors.accent,
                            inactiveTrackColor = ArcluneTheme.colors.secondaryBg
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = TimeUtils.formatDuration(position),
                            style = MaterialTheme.typography.labelSmall,
                            color = ArcluneTheme.colors.textMuted
                        )
                        Text(
                            text = TimeUtils.formatDuration(duration),
                            style = MaterialTheme.typography.labelSmall,
                            color = ArcluneTheme.colors.textMuted
                        )
                    }
                }

                // Playback Control Buttons
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = ArcluneTheme.spacing.large),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Shuffle Button
                    val isShuffleOn = playbackState.shuffleState == ShuffleState.ON
                    IconButton(onClick = viewModel.playbackController::toggleShuffle) {
                        Icon(
                            imageVector = Icons.Outlined.Shuffle,
                            contentDescription = "Shuffle",
                            tint = if (isShuffleOn) ArcluneTheme.colors.accent else ArcluneTheme.colors.textMuted
                        )
                    }

                    // Previous Button
                    IconButton(onClick = viewModel.playbackController::skipPrevious) {
                        Icon(
                            imageVector = Icons.Outlined.SkipPrevious,
                            contentDescription = "Previous",
                            tint = ArcluneTheme.colors.textPrimary,
                            modifier = Modifier.size(32.dp)
                        )
                    }

                    // Play/Pause Button
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(ArcluneTheme.colors.accent),
                        contentAlignment = Alignment.Center
                    ) {
                        IconButton(
                            onClick = {
                                if (playbackState.isPlaying) {
                                    viewModel.playbackController.pause()
                                } else {
                                    viewModel.playbackController.resume()
                                }
                            }
                        ) {
                            Icon(
                                imageVector = if (playbackState.isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                                contentDescription = if (playbackState.isPlaying) "Pause" else "Play",
                                tint = Color.Black,
                                modifier = Modifier.size(36.dp)
                            )
                        }
                    }

                    // Next Button
                    IconButton(onClick = viewModel.playbackController::skipNext) {
                        Icon(
                            imageVector = Icons.Outlined.SkipNext,
                            contentDescription = "Next",
                            tint = ArcluneTheme.colors.textPrimary,
                            modifier = Modifier.size(32.dp)
                        )
                    }

                    // Repeat Button
                    val isRepeatOn = playbackState.repeatMode != RepeatMode.OFF
                    IconButton(onClick = viewModel.playbackController::cycleRepeatMode) {
                        Icon(
                            imageVector = if (playbackState.repeatMode == RepeatMode.REPEAT_ONE) {
                                Icons.Outlined.RepeatOne
                            } else {
                                Icons.Outlined.Repeat
                            },
                            contentDescription = "Repeat",
                            tint = if (isRepeatOn) ArcluneTheme.colors.accent else ArcluneTheme.colors.textMuted
                        )
                    }
                }
            }
        }
    }
}

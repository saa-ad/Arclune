package com.arclune.ui.favorites

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FavoriteBorder
import com.arclune.ui.components.SongListSkeleton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arclune.core.model.MediaId
import com.arclune.core.util.TimeUtils
import com.arclune.domain.model.Song
import com.arclune.ui.components.EmptyState
import com.arclune.ui.components.SongItemRow
import com.arclune.ui.theme.ArcluneTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FavoritesScreen(
    viewModel: FavoritesViewModel,
    currentPlayingSongId: String?,
    isPlaying: Boolean,
    onNavigateBack: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // Count + total from canonical hydrated metadata (downloaded and
    // streamed-only favorites alike; unknown durations skipped gracefully).
    val favoritesSubtitle = remember(uiState.songs) {
        val count = uiState.songs.size
        val countText = if (count == 1) "1 track" else "$count tracks"
        val total = TimeUtils.formatTotalDuration(
            TimeUtils.sumKnownDurationsMs(uiState.songs.map { it.durationMs })
        )
        if (total.isNotBlank()) "$countText • $total" else countText
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        // Transparent: shared atmospheric background (NavGraph root) shows through.
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        topBar = {
            TopAppBar(
                title = {
                    androidx.compose.foundation.layout.Column {
                        Text("Favorites", color = ArcluneTheme.colors.textPrimary, style = MaterialTheme.typography.titleLarge)
                        if (!uiState.isLoading && uiState.error == null) {
                            Text(
                                favoritesSubtitle,
                                color = ArcluneTheme.colors.textSecondary,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = ArcluneTheme.colors.primaryBg)
            )
        }
    ) { innerPadding ->
        val adaptiveLayout = ArcluneTheme.adaptiveLayout
        val contentModifier = Modifier
            .fillMaxWidth()
            .let { if (adaptiveLayout.contentMaxWidth != Dp.Unspecified) it.widthIn(max = adaptiveLayout.contentMaxWidth) else it }

        when {
            uiState.isLoading -> {
                SongListSkeleton(
                    count = 5,
                    modifier = Modifier.padding(innerPadding).padding(top = 16.dp)
                )
            }
            uiState.error != null -> {
                Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                    Text(uiState.error ?: "Error", color = ArcluneTheme.colors.textMuted)
                }
            }
            uiState.songs.isEmpty() -> {
                Box(Modifier.fillMaxSize().padding(innerPadding)) {
                    EmptyState(
                        icon = Icons.Outlined.FavoriteBorder,
                        title = "No favorites yet",
                        description = "Tap the heart on any song or in the player to save it here. Favorites persist offline."
                    )
                }
            }
            else -> {
                LazyColumn(
                    modifier = contentModifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(horizontal = adaptiveLayout.horizontalPadding),
                    contentPadding = PaddingValues(bottom = ArcluneTheme.spacing.large)
                ) {
                    items(items = uiState.songs, key = { it.id.value }) { song ->
                        SongItemRow(
                            song = song,
                            onClick = { viewModel.playSong(song) },
                            showFavorite = true,
                            isPlaying = isPlaying && currentPlayingSongId == song.id.value,
                            isDownloaded = song.isDownloaded
                        )
                    }
                }
            }
        }
    }
}

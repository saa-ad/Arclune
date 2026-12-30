package com.arclune.ui.playlists

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arclune.domain.importer.ImportMatchStatus
import com.arclune.domain.importer.ImportedTrackMatch
import com.arclune.domain.model.Song
import com.arclune.ui.components.ArcluneChip
import com.arclune.ui.components.ArcluneIconButton
import com.arclune.ui.theme.ArcluneTheme

@Composable
fun ImportPlaylistScreen(
    viewModel: ImportPlaylistViewModel,
    onNavigateBack: () -> Unit,
    onOpenImportedPlaylist: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var ambiguousPickerIndex by remember { mutableStateOf<Int?>(null) }

    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            ArcluneTheme.colors.deep.copy(alpha = 0.36f),
                            ArcluneTheme.colors.atmosphere.copy(alpha = 0.14f),
                            Color.Transparent
                        )
                    )
                )
        )

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .height(56.dp)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ArcluneIconButton(
                        onClick = onNavigateBack,
                        icon = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Back",
                        customButtonSize = 44.dp,
                        customIconSize = 20.dp
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "IMPORT PLAYLIST",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontSize = 15.sp,
                            letterSpacing = 1.4.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = ArcluneTheme.colors.textPrimary,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        ) { innerPadding ->
            val result = uiState.result
            val review = uiState.review

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when {
                    result != null -> {
                        item(key = "import_complete") {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = ArcluneTheme.colors.cardSurface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, ArcluneTheme.colors.accent.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                            ) {
                                Column(
                                    modifier = Modifier.padding(18.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.CheckCircle,
                                            contentDescription = null,
                                            tint = ArcluneTheme.colors.accent,
                                            modifier = Modifier.size(24.dp)
                                        )
                                        Text(
                                            text = "Playlist Imported",
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                            color = ArcluneTheme.colors.textPrimary
                                        )
                                    }
                                    Text(
                                        text = "\"${result.playlistName}\" saved with ${result.importedTotal} of ${result.totalRequested} tracks.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = ArcluneTheme.colors.textSecondary
                                    )
                                    Text(
                                        text = buildString {
                                            append("${result.importedLocalCount} on device")
                                            append(" • ${result.importedFullCount} full tracks")
                                            if (result.importedPreviewCount > 0) append(" • ${result.importedPreviewCount} previews")
                                            if (result.skippedCount > 0) append(" • ${result.skippedCount} skipped")
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = ArcluneTheme.colors.textMuted
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Button(
                                            onClick = { onOpenImportedPlaylist(result.playlistId) },
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = ArcluneTheme.colors.accent,
                                                contentColor = Color.White
                                            ),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text("Open Playlist")
                                        }
                                        TextButton(
                                            onClick = viewModel::reset,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text("Import Another", color = ArcluneTheme.colors.textPrimary)
                                        }
                                    }
                                }
                            }
                        }
                        if (result.unmatchedTitles.isNotEmpty()) {
                            item(key = "unmatched_summary") {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = ArcluneTheme.colors.elevatedSurface.copy(alpha = 0.7f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = "Not imported (${result.unmatchedTitles.size})",
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                            color = ArcluneTheme.colors.textPrimary
                                        )
                                        result.unmatchedTitles.take(15).forEach { line ->
                                            Text(
                                                text = "• $line",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = ArcluneTheme.colors.textMuted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    else -> {
                        item(key = "import_intro") {
                            Text(
                                text = "Bring playlists into ARCLUNE using public links or a pasted tracklist. Tracks are matched locally first, then against playable online sources.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = ArcluneTheme.colors.textSecondary
                            )
                        }

                        item(key = "import_mode_chips") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ImportInputMode.entries.forEach { mode ->
                                    ArcluneChip(
                                        text = mode.label,
                                        selected = uiState.inputMode == mode,
                                        onClick = { viewModel.selectMode(mode) }
                                    )
                                }
                            }
                        }

                        item(key = "import_inputs") {
                            val fieldShape = RoundedCornerShape(14.dp)
                            val fieldColors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = ArcluneTheme.colors.accent,
                                unfocusedBorderColor = ArcluneTheme.colors.border.copy(alpha = 0.65f),
                                focusedContainerColor = ArcluneTheme.colors.cardSurface.copy(alpha = 0.92f),
                                unfocusedContainerColor = ArcluneTheme.colors.elevatedSurface.copy(alpha = 0.72f),
                                cursorColor = ArcluneTheme.colors.accent,
                                focusedTextColor = ArcluneTheme.colors.textPrimary,
                                unfocusedTextColor = ArcluneTheme.colors.textPrimary,
                                focusedLabelColor = ArcluneTheme.colors.accent,
                                unfocusedLabelColor = ArcluneTheme.colors.textMuted
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                OutlinedTextField(
                                    value = uiState.rawInput,
                                    onValueChange = viewModel::updateInput,
                                    shape = fieldShape,
                                    textStyle = MaterialTheme.typography.bodyMedium,
                                    label = {
                                        Text(
                                            if (uiState.inputMode == ImportInputMode.URL) {
                                                "Public Spotify or Apple Music playlist URL"
                                            } else {
                                                "One song per line (Artist - Title or M3U)"
                                            },
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    },
                                    minLines = if (uiState.inputMode == ImportInputMode.URL) 1 else 5,
                                    maxLines = if (uiState.inputMode == ImportInputMode.URL) 2 else 10,
                                    colors = fieldColors,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = uiState.playlistTitleOverride,
                                    onValueChange = viewModel::updateTitleOverride,
                                    shape = fieldShape,
                                    textStyle = MaterialTheme.typography.bodyMedium,
                                    label = {
                                        Text(
                                            "Playlist name (optional)",
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    },
                                    singleLine = true,
                                    colors = fieldColors,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Text(
                                    text = "Private or restricted playlists cannot be accessed without official authorization. For those, copy the tracklist and switch to Paste Tracklist.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ArcluneTheme.colors.textMuted
                                )
                                Button(
                                    onClick = viewModel::startImportPreview,
                                    enabled = !uiState.isParsing && !uiState.isMatching && !uiState.isCommitting,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = ArcluneTheme.colors.accent,
                                        contentColor = Color.White
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .sizeIn(minHeight = 48.dp)
                                ) {
                                    if (uiState.isParsing || uiState.isMatching) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp,
                                            color = Color.White
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            if (uiState.isParsing) "Reading playlist..."
                                            else "Matching ${uiState.matchedCount}/${uiState.totalToMatch}..."
                                        )
                                    } else {
                                        Icon(Icons.Outlined.LibraryMusic, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Find Matching Tracks")
                                    }
                                }
                                if (uiState.isMatching && uiState.totalToMatch > 0) {
                                    LinearProgressIndicator(
                                        progress = { (uiState.matchedCount.toFloat() / uiState.totalToMatch).coerceIn(0f, 1f) },
                                        color = ArcluneTheme.colors.accent,
                                        trackColor = ArcluneTheme.colors.border.copy(alpha = 0.35f),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }

                        uiState.errorMessage?.let { err ->
                            item(key = "import_error") {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = ArcluneTheme.colors.error.copy(alpha = 0.14f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            Icons.Outlined.ErrorOutline,
                                            contentDescription = null,
                                            tint = ArcluneTheme.colors.error,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = err,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = ArcluneTheme.colors.textPrimary
                                        )
                                    }
                                }
                            }
                        }

                        if (review != null) {
                            val summary = review.summary
                            item(key = "review_summary") {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = ArcluneTheme.colors.cardSurface,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = uiState.playlistTitleOverride.ifBlank { review.draft.title },
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                            color = ArcluneTheme.colors.textPrimary
                                        )
                                        Text(
                                            text = "${summary.localMatched} local • ${summary.fullMatched} full • ${summary.previewOnly} previews • ${summary.ambiguous} ambiguous • ${summary.duplicates} dupes • ${summary.unavailableOrUnmatched} unmatched",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = ArcluneTheme.colors.textSecondary
                                        )
                                        review.draft.warnings.forEach { warning ->
                                            Text(
                                                text = warning,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = ArcluneTheme.colors.accent
                                            )
                                        }
                                        Button(
                                            onClick = viewModel::commitImport,
                                            enabled = summary.selectedToImport > 0 && !uiState.isCommitting,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = ArcluneTheme.colors.accent,
                                                contentColor = Color.White
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .sizeIn(minHeight = 48.dp)
                                        ) {
                                            if (uiState.isCommitting) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(18.dp),
                                                    strokeWidth = 2.dp,
                                                    color = Color.White
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text("Saving playlist...")
                                            } else {
                                                Text("Import ${summary.selectedToImport} tracks")
                                            }
                                        }
                                    }
                                }
                            }

                            itemsIndexed(
                                items = review.matches,
                                key = { idx, item -> "import_match_${idx}_${item.input.title}_${item.input.artist}" }
                            ) { index, match ->
                                ImportMatchRow(
                                    match = match,
                                    onToggleInclude = { viewModel.toggleTrackIncluded(index) },
                                    onPickCandidate = { ambiguousPickerIndex = index }
                                )
                            }
                        }
                    }
                }

                item(key = "import_bottom_spacer") {
                    Spacer(modifier = Modifier.height(28.dp))
                }
            }
        }
    }

    ambiguousPickerIndex?.let { index ->
        val match = uiState.review?.matches?.getOrNull(index)
        if (match != null && match.candidateSongs.isNotEmpty()) {
            com.arclune.ui.components.CrimsonDialogShell(
                onDismissRequest = { ambiguousPickerIndex = null },
                title = "Choose version for \"${match.input.title}\"",
                onDismissLabel = "Close",
                onDismiss = { ambiguousPickerIndex = null }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    match.candidateSongs.forEach { candidate: Song ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ArcluneTheme.colors.elevatedSurface,
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                ArcluneTheme.colors.border.copy(alpha = 0.4f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.chooseCandidate(index, candidate)
                                    ambiguousPickerIndex = null
                                }
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = candidate.title,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = ArcluneTheme.colors.textPrimary
                                )
                                Text(
                                    text = buildString {
                                        append(candidate.artist)
                                        if (candidate.album.isNotBlank()) append(" • ${candidate.album}")
                                        if (candidate.isPreviewOnly) append(" • 30s preview")
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ArcluneTheme.colors.textSecondary
                                )
                            }
                        }
                    }
                }
            }
        } else {
            ambiguousPickerIndex = null
        }
    }
}

@Composable
private fun ImportMatchRow(
    match: ImportedTrackMatch,
    onToggleInclude: () -> Unit,
    onPickCandidate: () -> Unit
) {
    val badgeColor = when (match.status) {
        ImportMatchStatus.MATCHED_LOCAL,
        ImportMatchStatus.MATCHED_FULL -> ArcluneTheme.colors.accent
        ImportMatchStatus.PREVIEW_ONLY -> ArcluneTheme.colors.textSecondary
        ImportMatchStatus.AMBIGUOUS -> ArcluneTheme.colors.accentBright
        ImportMatchStatus.DUPLICATE,
        ImportMatchStatus.UNAVAILABLE,
        ImportMatchStatus.UNMATCHED -> ArcluneTheme.colors.textMuted
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = ArcluneTheme.colors.elevatedSurface.copy(alpha = 0.65f),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = match.includeInImport,
                onCheckedChange = { onToggleInclude() },
                enabled = match.matchedSong != null,
                colors = CheckboxDefaults.colors(checkedColor = ArcluneTheme.colors.accent)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = match.input.title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = ArcluneTheme.colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = match.input.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = ArcluneTheme.colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                match.note?.let { note ->
                    Text(
                        text = note,
                        style = MaterialTheme.typography.labelSmall,
                        color = ArcluneTheme.colors.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.width(6.dp))
            Column(horizontalAlignment = Alignment.End) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(badgeColor.copy(alpha = 0.16f))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = match.status.label,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = badgeColor
                    )
                }
                if (match.status == ImportMatchStatus.AMBIGUOUS && match.candidateSongs.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .sizeIn(minWidth = 48.dp, minHeight = 40.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onPickCandidate)
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Choose",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = ArcluneTheme.colors.accent
                        )
                    }
                }
            }
        }
    }
}
